'use strict';

/**
 * DevTools are strictly disabled in packaged builds — even if KOPDS_DEV_MODE=1 is set.
 * Allowed only during local development when explicitly opted in via KOPDS_DEV_MODE=1.
 */
function isDevToolsAllowed({ isPackaged, env } = {}) {
  if (Boolean(isPackaged)) {
    return false;
  }
  const runtimeEnv = env || process.env;
  return runtimeEnv.KOPDS_DEV_MODE === '1';
}

/**
 * Returns true if the given Electron before-input-event input object
 * represents a DevTools shortcut that should be blocked in locked-down builds.
 */
function isBlockedDevToolsShortcut(input, platform = process.platform) {
  if (!input || typeof input !== 'object') {
    return false;
  }
  const key = String(input.key || '');
  const code = String(input.code || '');
  const lowerKey = key.toLowerCase();

  if (key === 'F12' || code === 'F12') {
    return true;
  }

  const isDevKey = lowerKey === 'i' || lowerKey === 'j' || lowerKey === 'c';
  if (!isDevKey) {
    return false;
  }

  if (platform === 'darwin' && input.meta && input.alt) {
    return true;
  }
  if (input.control && input.shift) {
    return true;
  }

  return false;
}

module.exports = {
  isDevToolsAllowed,
  isBlockedDevToolsShortcut,
};
