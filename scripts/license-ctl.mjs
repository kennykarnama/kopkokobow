#!/usr/bin/env node
import crypto from 'node:crypto';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { execFileSync } from 'node:child_process';
import { pathToFileURL } from 'node:url';

const DEFAULT_VENDOR_DIR = path.join(os.homedir(), '.kopkokobow-vendor');
const DEFAULT_PRIVATE_KEY_FILE = path.join(DEFAULT_VENDOR_DIR, 'license-private.pem');
const DEFAULT_PUBLIC_KEY_FILE = path.join(DEFAULT_VENDOR_DIR, 'license-public.b64');
const DEFAULT_ISSUED_DIR = path.join(DEFAULT_VENDOR_DIR, 'issued');
const DEFAULT_GCS_PREFIX = 'gs://kennyf/koperasi-dhs/licenses';
const DEFAULT_PROJECT = 'kennyx-500614';

export function hashLicenseKey(licenseKey) {
  return crypto.createHash('sha256').update(String(licenseKey || '').trim(), 'utf8').digest('hex');
}

export function generateLicenseKey() {
  const bytes = crypto.randomBytes(10).toString('hex').toUpperCase();
  return `KOPDS-${bytes.slice(0, 4)}-${bytes.slice(4, 8)}-${bytes.slice(8, 12)}-${bytes.slice(12, 16)}`;
}

export function canonicalPayload(doc) {
  const revokedDeviceIds = [...new Set((doc.revokedDeviceIds || []).map((id) => String(id).trim()).filter(Boolean))].sort();
  return JSON.stringify({
    licenseId: String(doc.licenseId),
    organization: String(doc.organization),
    status: String(doc.status).toUpperCase(),
    expiresAt: String(doc.expiresAt),
    maxDevices: Number(doc.maxDevices),
    revokedDeviceIds,
    offlineGraceHours: Number(doc.offlineGraceHours),
    message: String(doc.message || ''),
    issuedAt: String(doc.issuedAt),
  });
}

export function signLicense(doc, privateKeyPem) {
  const normalized = {
    licenseId: String(doc.licenseId),
    organization: String(doc.organization),
    status: String(doc.status || 'ACTIVE').toUpperCase(),
    expiresAt: String(doc.expiresAt),
    maxDevices: Number(doc.maxDevices),
    revokedDeviceIds: [...new Set((doc.revokedDeviceIds || []).map((id) => String(id).trim()).filter(Boolean))].sort(),
    offlineGraceHours: Number(doc.offlineGraceHours ?? 24),
    message: String(doc.message || ''),
    issuedAt: String(doc.issuedAt || new Date().toISOString()),
  };
  const payloadStr = canonicalPayload(normalized);
  const sig = crypto.sign(null, Buffer.from(payloadStr, 'utf8'), privateKeyPem);
  return {
    ...normalized,
    signature: sig.toString('base64'),
  };
}

export function verifyLicense(signedDoc, publicKeyBase64Spki) {
  if (!signedDoc || typeof signedDoc !== 'object' || !signedDoc.signature) {
    return false;
  }
  const pubKeyDer = Buffer.from(String(publicKeyBase64Spki).trim(), 'base64');
  const pubKey = crypto.createPublicKey({ key: pubKeyDer, format: 'der', type: 'spki' });
  const payloadStr = canonicalPayload(signedDoc);
  const sig = Buffer.from(String(signedDoc.signature).trim(), 'base64');
  return crypto.verify(null, Buffer.from(payloadStr, 'utf8'), pubKey, sig);
}

function parseArgs(argv) {
  const cmd = argv[0];
  const flags = {};
  for (let i = 1; i < argv.length; i += 1) {
    const token = argv[i];
    if (!token.startsWith('--')) continue;
    const eq = token.indexOf('=');
    if (eq > 0) {
      flags[token.slice(2, eq)] = token.slice(eq + 1);
    } else if (i + 1 < argv.length && !argv[i + 1].startsWith('--')) {
      flags[token.slice(2)] = argv[i + 1];
      i += 1;
    } else {
      flags[token.slice(2)] = true;
    }
  }
  return { cmd, flags };
}

function privateKeyPath(flags) {
  return String(flags['key-file'] || process.env.KOPDS_LICENSE_PRIVATE_KEY || DEFAULT_PRIVATE_KEY_FILE);
}

function readPrivateKey(flags) {
  const p = privateKeyPath(flags);
  if (!fs.existsSync(p)) {
    throw new Error(`Private key not found: ${p}. Run "node scripts/license-ctl.mjs keygen" first.`);
  }
  return fs.readFileSync(p, 'utf8');
}

function ensureIssuedDir() {
  fs.mkdirSync(DEFAULT_ISSUED_DIR, { recursive: true, mode: 0o700 });
}

function findIssuedRecord(flags) {
  ensureIssuedDir();
  const idFlag = flags.id ? String(flags.id).trim() : '';
  const keyFlag = flags.key ? String(flags.key).trim() : '';
  if (!idFlag && !keyFlag) {
    throw new Error('Specify --id <LICENSE_ID> or --key <LICENSE_KEY>.');
  }
  if (idFlag) {
    const p = path.join(DEFAULT_ISSUED_DIR, `${idFlag}.json`);
    if (!fs.existsSync(p)) throw new Error(`Issued license record not found: ${p}`);
    return { path: p, record: JSON.parse(fs.readFileSync(p, 'utf8')) };
  }
  const targetHash = hashLicenseKey(keyFlag);
  for (const name of fs.readdirSync(DEFAULT_ISSUED_DIR)) {
    if (!name.endsWith('.json')) continue;
    const p = path.join(DEFAULT_ISSUED_DIR, name);
    const rec = JSON.parse(fs.readFileSync(p, 'utf8'));
    if (rec.licenseKey === keyFlag || rec.keyHash === targetHash) {
      return { path: p, record: rec };
    }
  }
  throw new Error(`No issued license record found matching key hash ${targetHash}`);
}

function saveAndMaybeUpload(signedDoc, licenseKey, flags) {
  const keyHash = hashLicenseKey(licenseKey);
  const gcsPrefix = String(flags['gcs-prefix'] || DEFAULT_GCS_PREFIX).replace(/\/+$/, '');
  const project = String(flags.project || DEFAULT_PROJECT);
  const noUpload = Boolean(flags['no-upload']);

  ensureIssuedDir();
  const recordPath = path.join(DEFAULT_ISSUED_DIR, `${signedDoc.licenseId}.json`);
  fs.writeFileSync(
    recordPath,
    JSON.stringify({ licenseKey, keyHash, document: signedDoc }, null, 2) + '\n',
    { encoding: 'utf8', mode: 0o600 }
  );

  const tmpFile = flags.out
    ? String(flags.out)
    : path.join(os.tmpdir(), `kopds-license-${keyHash}.json`);
  fs.writeFileSync(tmpFile, JSON.stringify(signedDoc, null, 2) + '\n', 'utf8');

  const gcsUri = `${gcsPrefix}/${keyHash}.json`;
  const publicUrl = gcsUri.startsWith('gs://')
    ? `https://storage.googleapis.com/${gcsUri.slice(5)}`
    : gcsUri;

  if (!noUpload) {
    execFileSync(
      'gcloud',
      [
        'storage', 'cp', '--quiet',
        `--project=${project}`,
        '--predefined-acl=publicRead',
        '--cache-control=no-cache, max-age=0',
        tmpFile,
        gcsUri,
      ],
      { stdio: 'inherit' }
    );
    if (!flags.out) {
      fs.unlinkSync(tmpFile);
    }
  }

  return { keyHash, gcsUri, publicUrl, recordPath, outFile: flags.out ? tmpFile : null };
}

function main() {
  const { cmd, flags } = parseArgs(process.argv.slice(2));

  if (cmd === 'keygen') {
    const privFile = privateKeyPath(flags);
    const pubFile = DEFAULT_PUBLIC_KEY_FILE;
    if (fs.existsSync(privFile) && !flags.force) {
      console.log(`Private key already exists at ${privFile}`);
      if (fs.existsSync(pubFile)) {
        console.log(fs.readFileSync(pubFile, 'utf8').trim());
        return;
      }
      const priv = crypto.createPrivateKey(fs.readFileSync(privFile, 'utf8'));
      const pubDer = crypto.createPublicKey(priv).export({ type: 'spki', format: 'der' });
      const pubB64 = pubDer.toString('base64');
      fs.writeFileSync(pubFile, pubB64 + '\n', 'utf8');
      console.log(pubB64);
      return;
    }

    fs.mkdirSync(path.dirname(privFile), { recursive: true, mode: 0o700 });
    const { publicKey, privateKey } = crypto.generateKeyPairSync('ed25519');
    const privPem = privateKey.export({ type: 'pkcs8', format: 'pem' });
    const pubB64 = publicKey.export({ type: 'spki', format: 'der' }).toString('base64');
    fs.writeFileSync(privFile, privPem, { encoding: 'utf8', mode: 0o600 });
    fs.writeFileSync(pubFile, pubB64 + '\n', 'utf8');
    console.log(JSON.stringify({ privateKeyFile: privFile, publicKeyBase64: pubB64 }, null, 2));
    return;
  }

  if (cmd === 'issue') {
    const privPem = readPrivateKey(flags);
    const licenseId = String(flags.id || '').trim();
    const org = String(flags.org || '').trim();
    const expiresAt = String(flags.expires || '').trim();
    if (!licenseId || !org || !/^\d{4}-\d{2}-\d{2}$/.test(expiresAt)) {
      throw new Error('Usage: issue --id <ID> --org "<ORG>" --expires <YYYY-MM-DD> [--max-devices 5] [--grace-hours 24]');
    }
    const licenseKey = flags.key ? String(flags.key).trim() : generateLicenseKey();
    const signed = signLicense(
      {
        licenseId,
        organization: org,
        status: 'ACTIVE',
        expiresAt,
        maxDevices: Number(flags['max-devices'] ?? 5),
        revokedDeviceIds: [],
        offlineGraceHours: Number(flags['grace-hours'] ?? 24),
        message: '',
        issuedAt: new Date().toISOString(),
      },
      privPem
    );
    const res = saveAndMaybeUpload(signed, licenseKey, flags);
    console.log(JSON.stringify({ licenseKey, keyHash: res.keyHash, publicUrl: res.publicUrl, gcsUri: res.gcsUri, recordPath: res.recordPath }, null, 2));
    return;
  }

  if (cmd === 'revoke') {
    const privPem = readPrivateKey(flags);
    const { record } = findIssuedRecord(flags);
    const reason = String(flags.reason || 'Akses lisensi dinonaktifkan oleh pengelola aplikasi.');
    const signed = signLicense(
      {
        ...record.document,
        status: 'REVOKED',
        message: reason,
        issuedAt: new Date().toISOString(),
      },
      privPem
    );
    const res = saveAndMaybeUpload(signed, record.licenseKey, flags);
    console.log(JSON.stringify({ status: 'REVOKED', licenseId: signed.licenseId, publicUrl: res.publicUrl }, null, 2));
    return;
  }

  if (cmd === 'revoke-device') {
    const privPem = readPrivateKey(flags);
    const deviceId = String(flags['device-id'] || '').trim();
    if (!deviceId) throw new Error('--device-id <UUID> is required.');
    const { record } = findIssuedRecord(flags);
    const revoked = [...(record.document.revokedDeviceIds || []), deviceId];
    const signed = signLicense(
      {
        ...record.document,
        revokedDeviceIds: revoked,
        message: flags.reason ? String(flags.reason) : record.document.message,
        issuedAt: new Date().toISOString(),
      },
      privPem
    );
    const res = saveAndMaybeUpload(signed, record.licenseKey, flags);
    console.log(JSON.stringify({ licenseId: signed.licenseId, revokedDeviceIds: signed.revokedDeviceIds, publicUrl: res.publicUrl }, null, 2));
    return;
  }

  if (cmd === 'activate') {
    const privPem = readPrivateKey(flags);
    const { record } = findIssuedRecord(flags);
    const nextDoc = {
      ...record.document,
      status: 'ACTIVE',
      message: '',
      expiresAt: flags.expires ? String(flags.expires) : record.document.expiresAt,
      maxDevices: flags['max-devices'] !== undefined ? Number(flags['max-devices']) : record.document.maxDevices,
      offlineGraceHours: flags['grace-hours'] !== undefined ? Number(flags['grace-hours']) : record.document.offlineGraceHours,
      revokedDeviceIds: flags['clear-revoked-devices'] ? [] : (record.document.revokedDeviceIds || []),
      issuedAt: new Date().toISOString(),
    };
    const signed = signLicense(nextDoc, privPem);
    const res = saveAndMaybeUpload(signed, record.licenseKey, flags);
    console.log(JSON.stringify({ status: 'ACTIVE', licenseId: signed.licenseId, expiresAt: signed.expiresAt, publicUrl: res.publicUrl }, null, 2));
    return;
  }

  if (cmd === 'verify') {
    const file = String(flags.file || '').trim();
    const pubKey = String(flags['public-key'] || (fs.existsSync(DEFAULT_PUBLIC_KEY_FILE) ? fs.readFileSync(DEFAULT_PUBLIC_KEY_FILE, 'utf8') : '')).trim();
    if (!file || !pubKey) {
      throw new Error('Usage: verify --file <PATH> --public-key <BASE64_SPKI>');
    }
    const doc = JSON.parse(fs.readFileSync(file, 'utf8'));
    const ok = verifyLicense(doc, pubKey);
    console.log(JSON.stringify({ valid: ok, licenseId: doc.licenseId, status: doc.status, expiresAt: doc.expiresAt }));
    if (!ok) process.exit(1);
    return;
  }

  throw new Error('Usage: node scripts/license-ctl.mjs <keygen|issue|revoke|revoke-device|activate|verify> [flags]');
}

if (import.meta.url === pathToFileURL(process.argv[1]).href) {
  try {
    main();
  } catch (err) {
    console.error(`ERROR: ${err && err.message ? err.message : String(err)}`);
    process.exit(1);
  }
}
