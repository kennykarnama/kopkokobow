-- V17: Align default Pinjaman Sementara (Jangka Pendek) monthly interest rate to 3.0%
-- Compatible with both H2 (MODE=PostgreSQL) and CockroachDB.
UPDATE app_settings
SET setting_value = '3.0',
    description   = 'Suku bunga bulanan pinjaman sementara / jangka pendek (%)',
    updated_at    = '2026-12-31T00:00:00'
WHERE setting_key = 'pinjaman.bunga_jangka_pendek_persen'
  AND setting_value IN ('1.5', '1.50');
