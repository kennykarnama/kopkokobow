ALTER TABLE loans ADD COLUMN IF NOT EXISTS adm_persen DOUBLE PRECISION NOT NULL DEFAULT 0;
ALTER TABLE loans ADD COLUMN IF NOT EXISTS swk_persen DOUBLE PRECISION NOT NULL DEFAULT 0;
ALTER TABLE loans ADD COLUMN IF NOT EXISTS potongan_sukarela BIGINT NOT NULL DEFAULT 0;
ALTER TABLE loans ADD COLUMN IF NOT EXISTS sukarela_persen DOUBLE PRECISION NOT NULL DEFAULT 0;
ALTER TABLE loans ADD COLUMN IF NOT EXISTS tgl_pengajuan TEXT;
ALTER TABLE loans ADD COLUMN IF NOT EXISTS requested_by TEXT;
ALTER TABLE loans ADD COLUMN IF NOT EXISTS approved_by TEXT;
ALTER TABLE loans ADD COLUMN IF NOT EXISTS tgl_acc TEXT;
ALTER TABLE loans ADD COLUMN IF NOT EXISTS catatan TEXT;
ALTER TABLE loans ADD COLUMN IF NOT EXISTS cash_account_code TEXT;
ALTER TABLE loans ADD COLUMN IF NOT EXISTS disbursement_journal_id BIGINT REFERENCES journals(id);
ALTER TABLE loans ADD COLUMN IF NOT EXISTS deduction_journal_id BIGINT REFERENCES journals(id);
ALTER TABLE loans ADD COLUMN IF NOT EXISTS topup_payoff_pokok BIGINT NOT NULL DEFAULT 0;
ALTER TABLE loans ADD COLUMN IF NOT EXISTS topup_payoff_bunga BIGINT NOT NULL DEFAULT 0;

INSERT INTO app_settings (setting_key, setting_value, category, description, updated_at) VALUES
    ('pinjaman.asuransi_persen', '1.0', 'PINJAMAN', 'Potongan Asuransi Perlindungan Pinj. Uang / APPU (%)', '2026-01-01T00:00:00'),
    ('pinjaman.sukarela_per_bulan_persen', '0.1', 'PINJAMAN', 'Tarif Simpanan Sukarela Pinjaman per bulan tenor (%, tenor dibagi 10)', '2026-01-01T00:00:00'),
    ('pinjaman.sukarela_min_persen', '1.0', 'PINJAMAN', 'Batas minimum potongan Simpanan Sukarela Pinjaman (%)', '2026-01-01T00:00:00'),
    ('pinjaman.sukarela_max_persen', '4.0', 'PINJAMAN', 'Batas maksimum potongan Simpanan Sukarela Pinjaman (%)', '2026-01-01T00:00:00');

UPDATE app_settings SET setting_value = '0.0' WHERE setting_key = 'pinjaman.adm_persen';
