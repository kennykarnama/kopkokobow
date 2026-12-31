'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const http = require('node:http');
const net = require('node:net');
const os = require('node:os');
const path = require('node:path');

const {
  unescapePropertiesValue,
  readJdbcUrl,
  hasConfiguredJdbcUrl,
  saveJdbcUrl,
  maskJdbcUrl,
} = require('../src/config-store');

const {
  findAvailablePort,
  resolveJavaExecutable,
  resolveJarPath,
} = require('../src/backend-manager');

const {
  isDevToolsAllowed,
  isBlockedDevToolsShortcut,
} = require('../src/security-policy');

const {
  getManifestFilename,
  supportsNativeAutoUpdate,
  parseLatestYml,
  isNewerVersion,
  selectPreferredAssetPath,
  buildDownloadUrl,
  UpdateManager,
} = require('../src/updater');

test('unescapePropertiesValue parses Java Properties.store() escaped JDBC URLs', () => {
  const escaped = 'jdbc\\:postgresql\\://host.example.com\\:26257/kopdsdev?sslmode\\=verify-full&user\\=kenny&password\\=p@ss\\=word';
  assert.equal(
    unescapePropertiesValue(escaped),
    'jdbc:postgresql://host.example.com:26257/kopdsdev?sslmode=verify-full&user=kenny&password=p@ss=word'
  );
});

test('readJdbcUrl handles files written by Java Properties.store()', () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'kopds-cfg-'));
  try {
    const file = path.join(dir, 'config.properties');
    fs.writeFileSync(
      file,
      '# Koperasi DHS\n#Mon Dec 28 18:00:00 WITA 2026\njdbc.url=jdbc\\:postgresql\\://db.internal\\:26257/kopds?sslmode\\=verify-full&password\\=secret\\:123\n',
      'utf8'
    );
    assert.equal(
      readJdbcUrl(file),
      'jdbc:postgresql://db.internal:26257/kopds?sslmode=verify-full&password=secret:123'
    );
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test('saveJdbcUrl and readJdbcUrl round-trip preserves query params and rejects invalid URLs', () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'kopds-cfg-'));
  try {
    const file = path.join(dir, '.kopkokobow', 'config.properties');
    const url = 'jdbc:postgresql://host.example.com:26257/kopdsdev?sslmode=verify-full&user=kenny&password=p@ss=word&x=1';
    saveJdbcUrl(url, file);
    assert.equal(readJdbcUrl(file), url);
    assert.equal(hasConfiguredJdbcUrl(file, {}), true);

    assert.throws(() => saveJdbcUrl('', file));
    assert.throws(() => saveJdbcUrl('jdbc:mysql://localhost/db', file));
    assert.throws(() => saveJdbcUrl('jdbc:postgresql://host/db\nbad=1', file));
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test('hasConfiguredJdbcUrl honors JDBC_DATABASE_URL env override', () => {
  const missingFile = path.join(os.tmpdir(), 'kopds-nonexistent-' + Date.now(), 'config.properties');
  assert.equal(hasConfiguredJdbcUrl(missingFile, {}), false);
  assert.equal(
    hasConfiguredJdbcUrl(missingFile, { JDBC_DATABASE_URL: 'jdbc:postgresql://host/db' }),
    true
  );
});

test('maskJdbcUrl hides password query parameter', () => {
  const masked = maskJdbcUrl('jdbc:postgresql://host:26257/db?user=kenny&password=SuperSecret99&sslmode=verify-full');
  assert.equal(masked, 'jdbc:postgresql://host:26257/db?user=kenny&password=****&sslmode=verify-full');
  assert.ok(!masked.includes('SuperSecret99'));
});

test('findAvailablePort returns preferred port when free and falls back when occupied', async () => {
  const server = net.createServer();
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const occupiedPort = server.address().port;

  try {
    const fallbackPort = await findAvailablePort(occupiedPort, '127.0.0.1');
    assert.notEqual(fallbackPort, occupiedPort);
    assert.ok(fallbackPort > 0 && fallbackPort <= 65535);
  } finally {
    await new Promise((resolve) => server.close(resolve));
  }

  const freePort = await findAvailablePort(occupiedPort, '127.0.0.1');
  assert.equal(freePort, occupiedPort);
});

test('resolveJavaExecutable and resolveJarPath handle dev and packaged layouts', () => {
  assert.equal(
    resolveJavaExecutable({ isPackaged: false, env: {} }),
    'java'
  );
  assert.equal(
    resolveJavaExecutable({ isPackaged: false, env: { KOPDS_JAVA_BIN: '/custom/java' } }),
    '/custom/java'
  );
  assert.equal(
    resolveJavaExecutable({ isPackaged: true, resourcesPath: 'C:\\App\\resources', platform: 'win32', env: {} }),
    path.join('C:\\App\\resources', 'jre', 'bin', 'java.exe')
  );
  assert.equal(
    resolveJavaExecutable({ isPackaged: true, resourcesPath: '/Applications/Koperasi.app/Contents/Resources', platform: 'darwin', env: {} }),
    path.join('/Applications/Koperasi.app/Contents/Resources', 'jre', 'bin', 'java')
  );
  assert.equal(
    resolveJarPath({ isPackaged: true, resourcesPath: '/opt/app/resources', env: {} }),
    path.join('/opt/app/resources', 'backend', 'kopkokobow.jar')
  );
  assert.equal(
    resolveJarPath({ isPackaged: false, appRoot: '/repo/desktop', env: {} }),
    path.resolve('/repo/desktop', '..', 'target', 'kopkokobow-0.1.0-SNAPSHOT.jar')
  );
});

test('isDevToolsAllowed strictly blocks packaged builds even with KOPDS_DEV_MODE=1', () => {
  assert.equal(isDevToolsAllowed({ isPackaged: true, env: { KOPDS_DEV_MODE: '1' } }), false);
  assert.equal(isDevToolsAllowed({ isPackaged: true, env: {} }), false);
  assert.equal(isDevToolsAllowed({ isPackaged: false, env: {} }), false);
  assert.equal(isDevToolsAllowed({ isPackaged: false, env: { KOPDS_DEV_MODE: '1' } }), true);
});

test('isBlockedDevToolsShortcut blocks DevTools shortcuts and allows normal keys', () => {
  assert.equal(isBlockedDevToolsShortcut({ key: 'F12', code: 'F12' }, 'win32'), true);
  assert.equal(isBlockedDevToolsShortcut({ key: 'I', control: true, shift: true }, 'win32'), true);
  assert.equal(isBlockedDevToolsShortcut({ key: 'J', control: true, shift: true }, 'linux'), true);
  assert.equal(isBlockedDevToolsShortcut({ key: 'I', meta: true, alt: true }, 'darwin'), true);
  assert.equal(isBlockedDevToolsShortcut({ key: 'C', meta: true, alt: true }, 'darwin'), true);
  assert.equal(isBlockedDevToolsShortcut({ key: 'r', meta: true }, 'darwin'), false);
  assert.equal(isBlockedDevToolsShortcut({ key: 'c', control: true }, 'win32'), false);
});

test('updater parses latest.yml / latest-mac.yml and compares SemVer accurately', () => {
  const macYaml = [
    'version: 1.2.0',
    'files:',
    '  - url: Koperasi-DHS-1.2.0-arm64-mac.zip',
    '    sha512: aaa==',
    '    size: 123',
    '  - url: Koperasi-DHS-1.2.0-arm64.dmg',
    '    sha512: bbb==',
    '    size: 456',
    'path: Koperasi-DHS-1.2.0-arm64-mac.zip',
    'sha512: aaa==',
    'releaseDate: 2026-12-28T10:00:00.000Z',
    'releaseNotes: Perbaikan laporan dan performa',
  ].join('\n');

  const manifest = parseLatestYml(macYaml);
  assert.equal(manifest.version, '1.2.0');
  assert.equal(manifest.releaseNotes, 'Perbaikan laporan dan performa');
  assert.equal(selectPreferredAssetPath(manifest, 'darwin', 'arm64'), 'Koperasi-DHS-1.2.0-arm64.dmg');

  const dualArchMacYaml = [
    'version: 1.5.0',
    'files:',
    '  - url: Koperasi DHS-1.5.0-arm64-mac.zip',
    '    sha512: aaa==',
    '    size: 123',
    '  - url: Koperasi DHS-1.5.0-arm64.dmg',
    '    sha512: bbb==',
    '    size: 456',
    '  - url: Koperasi DHS-1.5.0-x64-mac.zip',
    '    sha512: ccc==',
    '    size: 789',
    '  - url: Koperasi DHS-1.5.0-x64.dmg',
    '    sha512: ddd==',
    '    size: 1011',
    'path: Koperasi DHS-1.5.0-x64-mac.zip',
    'sha512: ccc==',
    'releaseDate: 2026-12-29T13:45:00.000Z',
  ].join('\n');
  const dualManifest = parseLatestYml(dualArchMacYaml);
  assert.equal(selectPreferredAssetPath(dualManifest, 'darwin', 'arm64'), 'Koperasi DHS-1.5.0-arm64.dmg');
  assert.equal(selectPreferredAssetPath(dualManifest, 'darwin', 'x64'), 'Koperasi DHS-1.5.0-x64.dmg');
  assert.equal(isNewerVersion('1.2.0', '1.0.0'), true);
  assert.equal(isNewerVersion('1.0.0', '1.0.0'), false);
  assert.equal(isNewerVersion('0.9.9', '1.0.0'), false);
  // Verify publish-electron-gcs.sh target manifest filenames match electron-builder output
  assert.equal(getManifestFilename('darwin'), 'latest-mac.yml');
  assert.equal(getManifestFilename('win32'), 'latest.yml');
  assert.equal(
    buildDownloadUrl('https://storage.googleapis.com/kennyf/koperasi-dhs/releases/', 'Koperasi DHS Setup 1.2.0.exe'),
    'https://storage.googleapis.com/kennyf/koperasi-dhs/releases/Koperasi%20DHS%20Setup%201.2.0.exe'
  );
  assert.equal(supportsNativeAutoUpdate({ isPackaged: true, platform: 'win32', env: {} }), true);
  assert.equal(supportsNativeAutoUpdate({ isPackaged: true, platform: 'win32', env: { PORTABLE_EXECUTABLE_DIR: 'C:\\tmp' } }), false);
  assert.equal(supportsNativeAutoUpdate({ isPackaged: true, platform: 'darwin', env: {} }), false);
  assert.equal(supportsNativeAutoUpdate({ isPackaged: false, platform: 'win32', env: {} }), false);
});

test('UpdateManager checks mock GCS manifest for available, up-to-date, and error states', async () => {
  let currentBody = [
    'version: 1.5.0',
    'path: Koperasi DHS Setup 1.5.0.exe',
    'sha512: xyz==',
    'releaseDate: 2026-12-28T12:00:00.000Z',
  ].join('\n');
  let statusCode = 200;

  const srv = http.createServer((req, res) => {
    if (req.url === '/latest.yml' && statusCode === 200) {
      res.writeHead(200, { 'Content-Type': 'text/yaml' });
      res.end(currentBody);
      return;
    }
    res.writeHead(statusCode === 200 ? 404 : statusCode);
    res.end('Not found');
  });
  await new Promise((resolve) => srv.listen(0, '127.0.0.1', resolve));
  const baseUrl = `http://127.0.0.1:${srv.address().port}`;

  try {
    const mgr = new UpdateManager({
      appVersion: '1.0.0',
      isPackaged: false,
      platform: 'win32',
      updateUrl: baseUrl,
    });
    const avail = await mgr.checkForUpdates({ manual: true });
    assert.equal(avail.status, 'available');
    assert.equal(avail.latestVersion, '1.5.0');
    assert.equal(avail.downloadUrl, `${baseUrl}/Koperasi%20DHS%20Setup%201.5.0.exe`);

    const dl = await mgr.downloadUpdate();
    assert.equal(dl.ok, true);
    assert.equal(dl.openUrl, avail.downloadUrl);

    currentBody = 'version: 1.0.0\npath: Koperasi DHS Setup 1.0.0.exe\nsha512: abc==\n';
    const same = await mgr.checkForUpdates({ manual: true });
    assert.equal(same.status, 'not-available');

    statusCode = 500;
    const errManual = await mgr.checkForUpdates({ manual: true });
    assert.equal(errManual.status, 'error');

    const errSilent = await mgr.checkForUpdates({ manual: false });
    assert.equal(errSilent.status, 'idle');
  } finally {
    await new Promise((resolve) => srv.close(resolve));
  }
});

test('splash screen includes Kenny Karnama credit and B&W Che Guevara portrait asset', () => {
  const splashPath = path.resolve(__dirname, '..', 'src', 'splash.html');
  const assetPath = path.resolve(__dirname, '..', 'assets', 'che-guevara-bw.png');

  assert.equal(fs.existsSync(assetPath), true, 'che-guevara-bw.png asset should exist');
  assert.ok(fs.statSync(assetPath).size > 0, 'che-guevara-bw.png asset should be non-empty');

  const html = fs.readFileSync(splashPath, 'utf8');
  assert.ok(html.includes('../assets/che-guevara-bw.png'), 'splash.html should reference che-guevara-bw.png');
  assert.ok(html.includes('Kenny Karnama'), 'splash.html should display Kenny Karnama');
});

test('config-store encrypts JDBC URL with cryptoAdapter and migrates legacy plaintext', () => {
  const { migratePlaintextJdbcUrlIfNeeded } = require('../src/config-store');
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'kopds-cfg-enc-'));
  const cfgPath = path.join(tmpDir, 'config.properties');
  const secretUrl = 'jdbc:postgresql://db.example.com:26257/kopds?sslmode=verify-full&user=admin&password=SuperSecretValue123';

  const mockCrypto = {
    isAvailable: () => true,
    encryptString: (str) => Buffer.from(Buffer.from(str, 'utf8').toString('hex'), 'utf8'),
    decryptString: (buf) => Buffer.from(buf.toString('utf8'), 'hex').toString('utf8'),
  };

  try {
    // Direct encrypted save must not store plaintext password
    saveJdbcUrl(secretUrl, cfgPath, mockCrypto);
    const rawEncFile = fs.readFileSync(cfgPath, 'utf8');
    assert.ok(rawEncFile.includes('jdbc.url.enc='), 'expected jdbc.url.enc key');
    assert.ok(!rawEncFile.includes('SuperSecretValue123'), 'plaintext password must not appear in file');
    assert.equal(readJdbcUrl(cfgPath, mockCrypto), secretUrl);
    assert.equal(hasConfiguredJdbcUrl(cfgPath, {}, mockCrypto), true);

    // Legacy plaintext migration converts file in place
    saveJdbcUrl(secretUrl, cfgPath);
    assert.ok(fs.readFileSync(cfgPath, 'utf8').includes('SuperSecretValue123'));
    assert.equal(migratePlaintextJdbcUrlIfNeeded(cfgPath, mockCrypto), true);
    const afterMigrate = fs.readFileSync(cfgPath, 'utf8');
    assert.ok(afterMigrate.includes('jdbc.url.enc='));
    assert.ok(!afterMigrate.includes('SuperSecretValue123'));
    assert.equal(readJdbcUrl(cfgPath, mockCrypto), secretUrl);
    assert.equal(migratePlaintextJdbcUrlIfNeeded(cfgPath, mockCrypto), false);
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

test('license-ctl signs and verifies Ed25519 licenses and rejects tampering', async () => {
  const crypto = require('node:crypto');
  const { pathToFileURL } = require('node:url');
  const modPath = path.resolve(__dirname, '..', '..', 'scripts', 'license-ctl.mjs');
  const { signLicense, verifyLicense, hashLicenseKey } = await import(pathToFileURL(modPath).href);

  const { publicKey, privateKey } = crypto.generateKeyPairSync('ed25519');
  const privPem = privateKey.export({ type: 'pkcs8', format: 'pem' });
  const pubB64 = publicKey.export({ type: 'spki', format: 'der' }).toString('base64');

  const signed = signLicense({
    licenseId: 'LIC-UNIT-001',
    organization: 'Koperasi Unit',
    status: 'ACTIVE',
    expiresAt: '2027-12-31',
    maxDevices: 3,
    revokedDeviceIds: ['b', 'a'],
    offlineGraceHours: 24,
    message: '',
    issuedAt: '2026-12-31T00:00:00.000Z',
  }, privPem);

  assert.equal(verifyLicense(signed, pubB64), true);
  assert.deepEqual(signed.revokedDeviceIds, ['a', 'b']);
  assert.equal(verifyLicense({ ...signed, status: 'REVOKED' }, pubB64), false);
  assert.equal(hashLicenseKey('KOPDS-1234').length, 64);
});
