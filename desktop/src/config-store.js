'use strict';

const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');

const PROPERTIES_HEADER = '# Koperasi Dana Hidup Sejahtera (DHS) database configuration';
const JDBC_KEY = 'jdbc.url';

function defaultConfigDir(homeDir) {
  return path.join(homeDir || os.homedir(), '.kopkokobow');
}

function defaultConfigFile(homeDir) {
  return path.join(defaultConfigDir(homeDir), 'config.properties');
}

/**
 * Unescape a value read from a Java java.util.Properties file (written by Properties.store()).
 * Handles \:, \=, \\, \t, \n, \r, \f, \uXXXX, and escaped whitespace/delimiters.
 */
function unescapePropertiesValue(raw) {
  if (typeof raw !== 'string') return '';
  let out = '';
  for (let i = 0; i < raw.length; i += 1) {
    const ch = raw[i];
    if (ch !== '\\') {
      out += ch;
      continue;
    }
    if (i + 1 >= raw.length) {
      out += '\\';
      break;
    }
    i += 1;
    const next = raw[i];
    if (next === 't') out += '\t';
    else if (next === 'n') out += '\n';
    else if (next === 'r') out += '\r';
    else if (next === 'f') out += '\f';
    else if (next === 'u' && i + 4 < raw.length) {
      const hex = raw.slice(i + 1, i + 5);
      if (/^[0-9a-fA-F]{4}$/.test(hex)) {
        out += String.fromCharCode(parseInt(hex, 16));
        i += 4;
      } else {
        out += 'u';
      }
    } else {
      // Java Properties treats \:, \=, \\, \ , \#, \! etc. as the literal character
      out += next;
    }
  }
  return out;
}

/**
 * Escape a value for Java java.util.Properties format so DatabaseConfig.java reads it verbatim.
 */
function escapePropertiesValue(value) {
  if (typeof value !== 'string') return '';
  let out = '';
  for (let i = 0; i < value.length; i += 1) {
    const ch = value[i];
    if (ch === '\\') out += '\\\\';
    else if (ch === ':') out += '\\:';
    else if (ch === '=') out += '\\=';
    else if (ch === '\t') out += '\\t';
    else if (ch === '\r') out += '\\r';
    else if (ch === '\n') out += '\\n';
    else if (ch === ' ' && out.length === 0) out += '\\ ';
    else out += ch;
  }
  return out;
}

function readJdbcUrl(configFile) {
  const filePath = configFile || defaultConfigFile();
  if (!fs.existsSync(filePath)) {
    return '';
  }
  let content;
  try {
    content = fs.readFileSync(filePath, 'utf8');
  } catch {
    return '';
  }
  const lines = content.split(/\r?\n/);
  for (const rawLine of lines) {
    const trimmed = rawLine.trimStart();
    if (!trimmed || trimmed.startsWith('#') || trimmed.startsWith('!')) {
      continue;
    }
    const match = trimmed.match(/^([A-Za-z0-9_.-]+)\s*[=:]\s*(.*)$/);
    if (match && match[1] === JDBC_KEY) {
      return unescapePropertiesValue(match[2]).trim();
    }
  }
  return '';
}

function hasConfiguredJdbcUrl(configFile, env) {
  const runtimeEnv = env || process.env;
  if (runtimeEnv.JDBC_DATABASE_URL && runtimeEnv.JDBC_DATABASE_URL.trim()) {
    return true;
  }
  return readJdbcUrl(configFile).length > 0;
}

function validateJdbcUrl(jdbcUrl) {
  if (typeof jdbcUrl !== 'string' || !jdbcUrl.trim()) {
    throw new Error('JDBC URL tidak boleh kosong.');
  }
  const trimmed = jdbcUrl.trim();
  if (/[\r\n]/.test(trimmed)) {
    throw new Error('JDBC URL tidak boleh mengandung baris baru.');
  }
  if (!trimmed.toLowerCase().startsWith('jdbc:postgresql:')) {
    throw new Error('JDBC URL harus diawali dengan jdbc:postgresql://');
  }
  return trimmed;
}

function saveJdbcUrl(jdbcUrl, configFile) {
  const validated = validateJdbcUrl(jdbcUrl);
  const filePath = configFile || defaultConfigFile();
  const dir = path.dirname(filePath);
  fs.mkdirSync(dir, { recursive: true });

  const body = `${PROPERTIES_HEADER}\n${JDBC_KEY}=${escapePropertiesValue(validated)}\n`;
  fs.writeFileSync(filePath, body, { encoding: 'utf8', mode: 0o600 });

  if (process.platform !== 'win32') {
    try {
      fs.chmodSync(filePath, 0o600);
    } catch {
      // Ignore on filesystems that don't support POSIX modes
    }
  }
  return validated;
}

function maskJdbcUrl(jdbcUrl) {
  if (typeof jdbcUrl !== 'string' || !jdbcUrl) return '';
  return jdbcUrl.replace(/(password=)[^&]+/gi, '$1****');
}

module.exports = {
  defaultConfigDir,
  defaultConfigFile,
  unescapePropertiesValue,
  escapePropertiesValue,
  readJdbcUrl,
  hasConfiguredJdbcUrl,
  validateJdbcUrl,
  saveJdbcUrl,
  maskJdbcUrl,
};
