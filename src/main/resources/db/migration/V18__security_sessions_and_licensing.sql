-- V18: Single-device active sessions, registered devices, and default DHS license key seed.
-- Compatible with both H2 (MODE=PostgreSQL) and CockroachDB.

CREATE TABLE IF NOT EXISTS user_active_sessions (
    username      TEXT PRIMARY KEY,
    session_token TEXT NOT NULL,
    device_id     TEXT NOT NULL,
    device_label  TEXT NOT NULL,
    logged_in_at  TEXT NOT NULL,
    last_seen_at  TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS registered_devices (
    device_id     TEXT PRIMARY KEY,
    device_label  TEXT NOT NULL,
    hostname      TEXT,
    os_name       TEXT,
    app_version   TEXT,
    status        TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','REVOKED')),
    first_seen_at TEXT NOT NULL,
    last_seen_at  TEXT NOT NULL
);

INSERT INTO app_settings (setting_key, setting_value, category, description, updated_at)
SELECT 'license.key', 'KOPDS-8120-850C-59BD-2D96', 'LICENSE', 'Kunci lisensi aktif Koperasi DHS', '2026-12-31T00:00:00'
WHERE NOT EXISTS (SELECT 1 FROM app_settings WHERE setting_key = 'license.key');
