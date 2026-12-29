'use strict';

const http = require('node:http');
const https = require('node:https');
const semver = require('semver');
const yaml = require('js-yaml');

const DEFAULT_UPDATE_BASE_URL = 'https://storage.googleapis.com/kennyf/koperasi-dhs/releases';
const MANIFEST_TIMEOUT_MS = 10_000;

function resolveUpdateBaseUrl(env) {
  const runtimeEnv = env || process.env;
  const raw = runtimeEnv.KOPDS_UPDATE_URL && runtimeEnv.KOPDS_UPDATE_URL.trim();
  const base = raw || DEFAULT_UPDATE_BASE_URL;
  return base.replace(/\/+$/, '');
}

function getManifestFilename(platform = process.platform) {
  return platform === 'darwin' ? 'latest-mac.yml' : 'latest.yml';
}

function supportsNativeAutoUpdate({ isPackaged, platform, env } = {}) {
  if (!Boolean(isPackaged)) return false;
  if ((platform || process.platform) !== 'win32') return false;
  const runtimeEnv = env || process.env;
  if (runtimeEnv.PORTABLE_EXECUTABLE_DIR) return false;
  return true;
}

function parseLatestYml(yamlText) {
  if (typeof yamlText !== 'string' || !yamlText.trim()) {
    throw new Error('Metadata pembaruan kosong.');
  }
  const doc = yaml.load(yamlText);
  if (!doc || typeof doc !== 'object') {
    throw new Error('Format metadata pembaruan tidak valid.');
  }
  const coerced = semver.coerce(String(doc.version || ''));
  if (!coerced) {
    throw new Error('Versi pada metadata pembaruan tidak valid.');
  }
  const files = Array.isArray(doc.files)
    ? doc.files
        .filter((f) => f && typeof f.url === 'string')
        .map((f) => ({
          url: f.url,
          sha512: typeof f.sha512 === 'string' ? f.sha512 : null,
          size: typeof f.size === 'number' ? f.size : null,
        }))
    : [];

  let releaseNotes = null;
  if (typeof doc.releaseNotes === 'string' && doc.releaseNotes.trim()) {
    releaseNotes = doc.releaseNotes.trim();
  } else if (Array.isArray(doc.releaseNotes)) {
    const joined = doc.releaseNotes
      .map((item) => (typeof item === 'string' ? item : item && item.note ? item.note : ''))
      .filter(Boolean)
      .join('\n');
    releaseNotes = joined || null;
  }

  return {
    version: String(doc.version).trim(),
    path: typeof doc.path === 'string' ? doc.path.trim() : (files[0] ? files[0].url : ''),
    sha512: typeof doc.sha512 === 'string' ? doc.sha512 : (files[0] ? files[0].sha512 : null),
    releaseDate: doc.releaseDate ? String(doc.releaseDate) : null,
    releaseNotes,
    files,
  };
}

function isNewerVersion(remoteVersion, currentVersion) {
  const remote = semver.coerce(String(remoteVersion || ''));
  const current = semver.coerce(String(currentVersion || ''));
  if (!remote || !current) return false;
  return semver.gt(remote, current);
}

function selectPreferredAssetPath(manifest, platform = process.platform, arch = process.arch) {
  if (!manifest || typeof manifest !== 'object') return '';
  const files = Array.isArray(manifest.files) ? manifest.files : [];
  if (platform === 'darwin') {
    const dmgs = files.filter((f) => f.url && f.url.toLowerCase().endsWith('.dmg'));
    if (dmgs.length > 0) {
      if (arch === 'arm64') {
        const armDmg = dmgs.find((f) => f.url.toLowerCase().includes('-arm64'));
        if (armDmg) return armDmg.url;
      } else if (arch === 'x64') {
        const x64Dmg = dmgs.find((f) => f.url.toLowerCase().includes('-x64'));
        if (x64Dmg) return x64Dmg.url;
        const nonArmDmg = dmgs.find((f) => !f.url.toLowerCase().includes('-arm64'));
        if (nonArmDmg) return nonArmDmg.url;
      }
      return dmgs[0].url;
    }
  }
  if (platform === 'win32') {
    const exe = files.find((f) => f.url && f.url.toLowerCase().endsWith('.exe'));
    if (exe) return exe.url;
  }
  return manifest.path || (files[0] ? files[0].url : '');
}

function buildDownloadUrl(baseUrl, assetPath) {
  if (!baseUrl || !assetPath) return '';
  const cleanBase = baseUrl.replace(/\/+$/, '');
  const cleanAsset = assetPath.replace(/^\/+/, '');
  return `${cleanBase}/${encodeURI(cleanAsset)}`;
}

function fetchText(url, timeoutMs = MANIFEST_TIMEOUT_MS, redirectsLeft = 3) {
  return new Promise((resolve, reject) => {
    let parsed;
    try {
      parsed = new URL(url);
    } catch (err) {
      reject(err);
      return;
    }
    const client = parsed.protocol === 'https:' ? https : http;
    const req = client.get(
      parsed,
      {
        timeout: timeoutMs,
        headers: {
          'Cache-Control': 'no-cache',
          Pragma: 'no-cache',
        },
      },
      (res) => {
        if (
          res.statusCode >= 300 &&
          res.statusCode < 400 &&
          res.headers.location &&
          redirectsLeft > 0
        ) {
          res.resume();
          const nextUrl = new URL(res.headers.location, parsed).toString();
          resolve(fetchText(nextUrl, timeoutMs, redirectsLeft - 1));
          return;
        }
        if (res.statusCode !== 200) {
          res.resume();
          reject(new Error(`HTTP ${res.statusCode}`));
          return;
        }
        let body = '';
        res.setEncoding('utf8');
        res.on('data', (chunk) => {
          body += chunk;
        });
        res.on('end', () => resolve(body));
      }
    );
    req.once('timeout', () => {
      req.destroy(new Error('Koneksi timeout saat memeriksa pembaruan.'));
    });
    req.once('error', reject);
  });
}

class UpdateManager {
  constructor(options = {}) {
    this.appVersion = options.appVersion || '0.0.0';
    this.isPackaged = Boolean(options.isPackaged);
    this.platform = options.platform || process.platform;
    this.arch = options.arch || process.arch;
    this.env = options.env || process.env;
    this.updateUrl = options.updateUrl || resolveUpdateBaseUrl(this.env);
    this.onStateChange = typeof options.onStateChange === 'function' ? options.onStateChange : () => {};
    this.onUpdateAvailableNotify =
      typeof options.onUpdateAvailableNotify === 'function' ? options.onUpdateAvailableNotify : () => {};
    this.stopBackend = typeof options.stopBackend === 'function' ? options.stopBackend : async () => {};

    this.nativeMode = supportsNativeAutoUpdate({
      isPackaged: this.isPackaged,
      platform: this.platform,
      env: this.env,
    });
    this._nativeUpdater = null;
    this._nativeWired = false;
    this._checking = false;
    this._lastCheckManual = false;

    this.state = {
      status: 'idle',
      currentVersion: this.appVersion,
      latestVersion: null,
      releaseDate: null,
      releaseNotes: null,
      downloadUrl: null,
      percent: 0,
      message: '',
      mode: this.nativeMode ? 'electron-updater' : 'manifest',
      updateUrl: this.updateUrl,
    };
  }

  getState() {
    return { ...this.state };
  }

  _setState(patch) {
    this.state = { ...this.state, ...patch };
    this.onStateChange(this.getState());
  }

  _ensureNativeUpdater() {
    if (this._nativeUpdater) {
      return this._nativeUpdater;
    }
    const { autoUpdater } = require('electron-updater');
    autoUpdater.autoDownload = false;
    autoUpdater.autoInstallOnAppQuit = true;
    autoUpdater.setFeedURL({
      provider: 'generic',
      url: this.updateUrl,
    });

    if (!this._nativeWired) {
      this._nativeWired = true;
      autoUpdater.on('checking-for-update', () => {
        this._setState({
          status: 'checking',
          message: 'Memeriksa pembaruan...',
          percent: 0,
        });
      });
      autoUpdater.on('update-available', (info) => {
        const version = info && info.version ? String(info.version) : null;
        const notes =
          info && typeof info.releaseNotes === 'string'
            ? info.releaseNotes
            : null;
        this._setState({
          status: 'available',
          latestVersion: version,
          releaseDate: info && info.releaseDate ? String(info.releaseDate) : null,
          releaseNotes: notes,
          message: version
            ? `Pembaruan tersedia: versi ${version}.`
            : 'Pembaruan baru tersedia.',
        });
        if (!this._lastCheckManual) {
          this.onUpdateAvailableNotify(this.getState());
        }
      });
      autoUpdater.on('update-not-available', () => {
        this._setState({
          status: 'not-available',
          latestVersion: this.appVersion,
          message: `Anda sudah menggunakan versi terbaru (v${this.appVersion}).`,
        });
      });
      autoUpdater.on('download-progress', (progress) => {
        const pct = progress && typeof progress.percent === 'number'
          ? Math.max(0, Math.min(100, Math.round(progress.percent)))
          : 0;
        this._setState({
          status: 'downloading',
          percent: pct,
          message: `Mengunduh pembaruan... ${pct}%`,
        });
      });
      autoUpdater.on('update-downloaded', (info) => {
        const version = info && info.version ? String(info.version) : this.state.latestVersion;
        this._setState({
          status: 'downloaded',
          latestVersion: version,
          percent: 100,
          message: `Pembaruan v${version || ''} siap dipasang. Klik "Pasang & Mulai Ulang".`,
        });
      });
      autoUpdater.on('error', (err) => {
        if (!this._lastCheckManual && this.state.status === 'checking') {
          this._setState({ status: 'idle', message: '' });
          return;
        }
        this._setState({
          status: 'error',
          message: `Gagal memeriksa pembaruan: ${err && err.message ? err.message : String(err)}`,
        });
      });
    }

    this._nativeUpdater = autoUpdater;
    return autoUpdater;
  }

  async checkForUpdates({ manual = false } = {}) {
    if (this._checking) {
      return this.getState();
    }
    this._checking = true;
    this._lastCheckManual = manual;

    try {
      if (this.nativeMode) {
        this._setState({ status: 'checking', message: 'Memeriksa pembaruan...', percent: 0 });
        const updater = this._ensureNativeUpdater();
        await updater.checkForUpdates();
        return this.getState();
      }

      this._setState({ status: 'checking', message: 'Memeriksa pembaruan di GCS...', percent: 0 });
      const manifestUrl = `${this.updateUrl}/${getManifestFilename(this.platform)}`;
      const yamlText = await fetchText(manifestUrl);
      const manifest = parseLatestYml(yamlText);

      if (isNewerVersion(manifest.version, this.appVersion)) {
        const assetPath = selectPreferredAssetPath(manifest, this.platform, this.arch);
        const downloadUrl = buildDownloadUrl(this.updateUrl, assetPath);
        this._setState({
          status: 'available',
          latestVersion: manifest.version,
          releaseDate: manifest.releaseDate,
          releaseNotes: manifest.releaseNotes,
          downloadUrl,
          message: `Pembaruan tersedia: versi ${manifest.version} (saat ini v${this.appVersion}).`,
        });
        if (!manual) {
          this.onUpdateAvailableNotify(this.getState());
        }
      } else {
        this._setState({
          status: 'not-available',
          latestVersion: manifest.version,
          releaseDate: manifest.releaseDate,
          downloadUrl: null,
          message: `Anda sudah menggunakan versi terbaru (v${this.appVersion}).`,
        });
      }
      return this.getState();
    } catch (err) {
      if (!manual) {
        this._setState({ status: 'idle', message: '' });
      } else {
        this._setState({
          status: 'error',
          message: `Tidak dapat memeriksa pembaruan (${err && err.message ? err.message : err}).`,
        });
      }
      return this.getState();
    } finally {
      this._checking = false;
    }
  }

  async downloadUpdate() {
    if (this.nativeMode) {
      if (this.state.status !== 'available') {
        return { ok: false, error: 'Tidak ada pembaruan yang siap diunduh.' };
      }
      try {
        const updater = this._ensureNativeUpdater();
        this._setState({ status: 'downloading', percent: 0, message: 'Memulai unduhan pembaruan...' });
        await updater.downloadUpdate();
        return { ok: true };
      } catch (err) {
        this._setState({
          status: 'error',
          message: `Gagal mengunduh pembaruan: ${err && err.message ? err.message : err}`,
        });
        return { ok: false, error: this.state.message };
      }
    }

    if (!this.state.downloadUrl) {
      return { ok: false, error: 'Tautan unduhan pembaruan tidak tersedia.' };
    }
    return { ok: true, openUrl: this.state.downloadUrl };
  }

  async installUpdate() {
    if (!this.nativeMode || this.state.status !== 'downloaded') {
      return { ok: false, error: 'Pembaruan belum selesai diunduh.' };
    }
    try {
      await this.stopBackend();
      const updater = this._ensureNativeUpdater();
      updater.quitAndInstall(false, true);
      return { ok: true };
    } catch (err) {
      return { ok: false, error: err && err.message ? err.message : String(err) };
    }
  }
}

module.exports = {
  DEFAULT_UPDATE_BASE_URL,
  resolveUpdateBaseUrl,
  getManifestFilename,
  supportsNativeAutoUpdate,
  parseLatestYml,
  isNewerVersion,
  selectPreferredAssetPath,
  buildDownloadUrl,
  UpdateManager,
};
