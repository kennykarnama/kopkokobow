'use strict';

const { spawn } = require('node:child_process');
const fs = require('node:fs');
const http = require('node:http');
const net = require('node:net');
const path = require('node:path');

const DEFAULT_PORT = 18080;
const DEFAULT_HOST = '127.0.0.1';
const DEFAULT_HEALTH_TIMEOUT_MS = 45_000;
const DEFAULT_POLL_INTERVAL_MS = 300;
const MAX_LOG_LINES = 200;

function tryBindPort(port, host) {
  return new Promise((resolve, reject) => {
    const server = net.createServer();
    server.unref();
    server.once('error', reject);
    server.listen({ port, host }, () => {
      const addr = server.address();
      const boundPort = typeof addr === 'object' && addr ? addr.port : port;
      server.close(() => resolve(boundPort));
    });
  });
}

async function findAvailablePort(preferredPort = DEFAULT_PORT, host = DEFAULT_HOST) {
  try {
    return await tryBindPort(preferredPort, host);
  } catch (err) {
    if (err && (err.code === 'EADDRINUSE' || err.code === 'EACCES')) {
      return await tryBindPort(0, host);
    }
    throw err;
  }
}

function resolveJavaExecutable({ isPackaged, resourcesPath, platform, env } = {}) {
  const runtimeEnv = env || process.env;
  if (runtimeEnv.KOPDS_JAVA_BIN && runtimeEnv.KOPDS_JAVA_BIN.trim()) {
    return runtimeEnv.KOPDS_JAVA_BIN.trim();
  }
  const osPlatform = platform || process.platform;
  if (isPackaged && resourcesPath) {
    if (osPlatform === 'win32') {
      const javaw = path.join(resourcesPath, 'jre', 'bin', 'javaw.exe');
      if (fs.existsSync(javaw)) return javaw;
      return path.join(resourcesPath, 'jre', 'bin', 'java.exe');
    }
    if (osPlatform === 'darwin') {
      const macJava = path.join(resourcesPath, 'jre', 'Contents', 'Home', 'bin', 'java');
      if (fs.existsSync(macJava)) return macJava;
      return path.join(resourcesPath, 'jre', 'bin', 'java');
    }
    return path.join(resourcesPath, 'jre', 'bin', 'java');
  }
  return 'java';
}

function resolveJarPath({ isPackaged, resourcesPath, appRoot, env } = {}) {
  const runtimeEnv = env || process.env;
  if (runtimeEnv.KOPDS_JAR_PATH && runtimeEnv.KOPDS_JAR_PATH.trim()) {
    return path.resolve(runtimeEnv.KOPDS_JAR_PATH.trim());
  }
  if (isPackaged && resourcesPath) {
    return path.join(resourcesPath, 'backend', 'kopkokobow.jar');
  }
  const root = appRoot || path.resolve(__dirname, '..');
  return path.resolve(root, '..', 'target', 'kopkokobow-0.1.0-SNAPSHOT.jar');
}

function httpGetJson(url, timeoutMs = 1500) {
  return new Promise((resolve, reject) => {
    const req = http.get(url, { timeout: timeoutMs }, (res) => {
      let data = '';
      res.setEncoding('utf8');
      res.on('data', (chunk) => {
        data += chunk;
      });
      res.on('end', () => {
        if (res.statusCode !== 200) {
          reject(new Error(`HTTP ${res.statusCode}`));
          return;
        }
        try {
          resolve(JSON.parse(data));
        } catch (err) {
          reject(err);
        }
      });
    });
    req.once('timeout', () => {
      req.destroy(new Error('Request timeout'));
    });
    req.once('error', reject);
  });
}

function delay(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

class BackendManager {
  constructor(options = {}) {
    this.isPackaged = Boolean(options.isPackaged);
    this.resourcesPath = options.resourcesPath || process.resourcesPath || '';
    this.appRoot = options.appRoot || path.resolve(__dirname, '..');
    this.platform = options.platform || process.platform;
    this.env = options.env || process.env;
    this.preferredPort = options.preferredPort || DEFAULT_PORT;
    this.host = options.host || DEFAULT_HOST;
    this.healthTimeoutMs = options.healthTimeoutMs || DEFAULT_HEALTH_TIMEOUT_MS;
    this.onStatus = typeof options.onStatus === 'function' ? options.onStatus : () => {};

    this.child = null;
    this.port = null;
    this.url = null;
    this.externalMode = false;
    this.logLines = [];
    this._stopping = false;
  }

  _recordLog(source, chunk) {
    const text = String(chunk || '');
    for (const line of text.split(/\r?\n/)) {
      if (!line.trim()) continue;
      this.logLines.push(`[${source}] ${line}`);
      if (this.logLines.length > MAX_LOG_LINES) {
        this.logLines.shift();
      }
    }
  }

  getRecentLogs(limit = 40) {
    return this.logLines.slice(-Math.max(1, limit)).join('\n');
  }

  async waitForHealth(baseUrl, timeoutMs, isExitedFn) {
    const healthUrl = `${baseUrl}/actuator/health`;
    const deadline = Date.now() + timeoutMs;
    while (Date.now() < deadline) {
      if (isExitedFn && isExitedFn()) {
        throw new Error('Proses backend Java berhenti sebelum siap.');
      }
      try {
        const body = await httpGetJson(healthUrl, 1500);
        if (body && body.status === 'UP') {
          return true;
        }
      } catch {
        // Still starting up
      }
      await delay(DEFAULT_POLL_INTERVAL_MS);
    }
    throw new Error(`Timeout menunggu backend siap di ${healthUrl} (${Math.round(timeoutMs / 1000)} detik).`);
  }

  async start(extraEnv) {
    this._stopping = false;
    this.logLines = [];

    const devUrl = this.env.KOPDS_DEV_URL && this.env.KOPDS_DEV_URL.trim();
    if (devUrl) {
      this.externalMode = true;
      this.url = devUrl.replace(/\/+$/, '');
      const parsed = new URL(this.url);
      this.port = parsed.port ? Number(parsed.port) : (parsed.protocol === 'https:' ? 443 : 80);
      this.onStatus(`Menghubungkan ke server dev di ${this.url}...`);
      await this.waitForHealth(this.url, this.healthTimeoutMs, () => false);
      return this.url;
    }

    this.externalMode = false;
    const javaBin = resolveJavaExecutable({
      isPackaged: this.isPackaged,
      resourcesPath: this.resourcesPath,
      platform: this.platform,
      env: this.env,
    });
    const jarPath = resolveJarPath({
      isPackaged: this.isPackaged,
      resourcesPath: this.resourcesPath,
      appRoot: this.appRoot,
      env: this.env,
    });

    if (!fs.existsSync(jarPath)) {
      throw new Error(
        `File backend JAR tidak ditemukan: ${jarPath}\nJalankan "mvn package -Pproduction -DskipTests" terlebih dahulu.`
      );
    }

    this.port = await findAvailablePort(this.preferredPort, this.host);
    this.url = `http://${this.host}:${this.port}`;

    const args = [
      '-Xmx512m',
      '-Djava.awt.headless=true',
      '-jar',
      jarPath,
      `--server.address=${this.host}`,
      `--server.port=${this.port}`,
      '--kopkokobow.desktop.auto-open=false',
      '--kopkokobow.desktop.parent-watchdog=true',
    ];

    this.onStatus('Memulai layanan backend Koperasi DHS...');
    let exited = false;
    let exitCode = null;
    let spawnError = null;

    const child = spawn(javaBin, args, {
      stdio: ['pipe', 'pipe', 'pipe'],
      windowsHide: true,
      env: { ...this.env, ...(extraEnv || {}) },
    });
    this.child = child;

    child.stdout.on('data', (chunk) => this._recordLog('OUT', chunk));
    child.stderr.on('data', (chunk) => this._recordLog('ERR', chunk));
    child.once('error', (err) => {
      spawnError = err;
      exited = true;
      this._recordLog('ERR', err.message);
    });
    child.once('exit', (code, signal) => {
      exited = true;
      exitCode = code ?? signal ?? 'unknown';
      this.child = null;
    });

    try {
      this.onStatus('Menunggu koneksi database & layanan siap...');
      await this.waitForHealth(this.url, this.healthTimeoutMs, () => exited);
      return this.url;
    } catch (err) {
      await this.stop(3000);
      const recent = this.getRecentLogs(25);
      const detail = spawnError
        ? `Gagal menjalankan Java (${javaBin}): ${spawnError.message}`
        : `${err.message}${exitCode !== null ? ` (kode keluar: ${exitCode})` : ''}`;
      const enriched = new Error(recent ? `${detail}\n\n${recent}` : detail);
      enriched.recentLogs = recent;
      throw enriched;
    }
  }

  async stop(timeoutMs = 5000) {
    if (this.externalMode || !this.child || this._stopping) {
      return;
    }
    this._stopping = true;
    const child = this.child;

    await new Promise((resolve) => {
      let settled = false;
      const done = () => {
        if (settled) return;
        settled = true;
        clearTimeout(termTimer);
        clearTimeout(killTimer);
        this.child = null;
        resolve();
      };

      child.once('exit', done);

      // Signal stdin EOF so KopkokobowApplication parent-watchdog triggers graceful Spring shutdown
      try {
        if (child.stdin && !child.stdin.destroyed) {
          child.stdin.end();
        }
      } catch {
        // Ignore broken pipe
      }

      const termTimer = setTimeout(() => {
        if (this.platform !== 'win32' && !child.killed) {
          try {
            child.kill('SIGTERM');
          } catch {
            // Ignore
          }
        }
      }, Math.min(2000, Math.floor(timeoutMs / 2)));
      termTimer.unref();

      const killTimer = setTimeout(() => {
        if (!child.killed) {
          try {
            child.kill('SIGKILL');
          } catch {
            // Ignore
          }
        }
        done();
      }, timeoutMs);
      killTimer.unref();
    });
  }
}

module.exports = {
  DEFAULT_PORT,
  DEFAULT_HOST,
  findAvailablePort,
  resolveJavaExecutable,
  resolveJarPath,
  BackendManager,
};
