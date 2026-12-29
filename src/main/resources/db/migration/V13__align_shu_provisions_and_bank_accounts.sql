-- V13: Align SHU RAT default ratios with Koperasi DHS policy, add pre-SHU provision
-- & bank interest/admin accounts, and fix mis-attributed KMP-CO-16 / KMP-CO-09 payments.
-- Compatible with both H2 (MODE=PostgreSQL) and CockroachDB.

-- 1. Add 4 new COA accounts (idempotent)
INSERT INTO accounts (code, name, type, normal_side, excel_column, sort_order)
SELECT '2307', 'Penyisihan Insentif P & BP (Tahun Berjalan)', 'RESERVE', 'CREDIT', 'Penyisihan Insentif PP', 237
WHERE NOT EXISTS (SELECT 1 FROM accounts WHERE code = '2307');

INSERT INTO accounts (code, name, type, normal_side, excel_column, sort_order)
SELECT '4104', 'Pendapatan Bunga Bank', 'REVENUE', 'CREDIT', 'Bunga Bank', 415
WHERE NOT EXISTS (SELECT 1 FROM accounts WHERE code = '4104');

INSERT INTO accounts (code, name, type, normal_side, excel_column, sort_order)
SELECT '5104', 'Pajak & Administrasi Bank', 'EXPENSE', 'DEBIT', 'Pajak / Admin Bank', 525
WHERE NOT EXISTS (SELECT 1 FROM accounts WHERE code = '5104');

INSERT INTO accounts (code, name, type, normal_side, excel_column, sort_order)
SELECT '5105', 'Beban Penyisihan Insentif Pengurus & Pengawas', 'EXPENSE', 'DEBIT', 'Insentif PP 0,3%', 535
WHERE NOT EXISTS (SELECT 1 FROM accounts WHERE code = '5105');

-- 2. Align default SHU RAT ratios to Koperasi DHS policy ONLY if still at old V4 unedited defaults
UPDATE app_settings
SET setting_value = '20.0', updated_at = '2026-12-29T00:00:00'
WHERE setting_key = 'shu.jasa_modal'
  AND EXISTS (SELECT 1 FROM app_settings WHERE setting_key = 'shu.dana_cadangan' AND setting_value = '15.0')
  AND EXISTS (SELECT 1 FROM app_settings WHERE setting_key = 'shu.jasa_modal' AND setting_value = '35.0');

UPDATE app_settings
SET setting_value = '20.0', updated_at = '2026-12-29T00:00:00'
WHERE setting_key = 'shu.jasa_anggota'
  AND EXISTS (SELECT 1 FROM app_settings WHERE setting_key = 'shu.dana_cadangan' AND setting_value = '15.0')
  AND setting_value = '25.0';

UPDATE app_settings
SET setting_value = '5.0', updated_at = '2026-12-29T00:00:00'
WHERE setting_key = 'shu.dana_pengurus'
  AND EXISTS (SELECT 1 FROM app_settings WHERE setting_key = 'shu.dana_cadangan' AND setting_value = '15.0')
  AND setting_value = '7.5';

UPDATE app_settings
SET setting_value = '5.0', updated_at = '2026-12-29T00:00:00'
WHERE setting_key = 'shu.dana_karyawan'
  AND EXISTS (SELECT 1 FROM app_settings WHERE setting_key = 'shu.dana_cadangan' AND setting_value = '15.0')
  AND setting_value = '2.5';

UPDATE app_settings
SET setting_value = '5.0', updated_at = '2026-12-29T00:00:00'
WHERE setting_key = 'shu.dana_pendidikan'
  AND EXISTS (SELECT 1 FROM app_settings WHERE setting_key = 'shu.dana_cadangan' AND setting_value = '15.0')
  AND setting_value = '5.0';

UPDATE app_settings
SET setting_value = '2.5', updated_at = '2026-12-29T00:00:00'
WHERE setting_key = 'shu.dana_sosial'
  AND EXISTS (SELECT 1 FROM app_settings WHERE setting_key = 'shu.dana_cadangan' AND setting_value = '15.0')
  AND setting_value = '5.0';

UPDATE app_settings
SET setting_value = '2.5', updated_at = '2026-12-29T00:00:00'
WHERE setting_key = 'shu.dana_pembangunan_daerah'
  AND EXISTS (SELECT 1 FROM app_settings WHERE setting_key = 'shu.dana_cadangan' AND setting_value = '15.0')
  AND setting_value = '2.5';

UPDATE app_settings
SET setting_value = '0.0', updated_at = '2026-12-29T00:00:00'
WHERE setting_key = 'shu.penyisihan_insentif'
  AND EXISTS (SELECT 1 FROM app_settings WHERE setting_key = 'shu.dana_cadangan' AND setting_value = '15.0')
  AND setting_value = '2.5';

-- Update shu.dana_cadangan last because the guards above check its old value '15.0'
UPDATE app_settings
SET setting_value = '40.0', updated_at = '2026-12-29T00:00:00'
WHERE setting_key = 'shu.dana_cadangan'
  AND setting_value = '15.0'
  AND EXISTS (SELECT 1 FROM app_settings WHERE setting_key = 'shu.jasa_modal' AND setting_value = '20.0')
  AND EXISTS (SELECT 1 FROM app_settings WHERE setting_key = 'shu.penyisihan_insentif' AND setting_value = '0.0');

-- 3. Add pre-SHU year-end provision rate settings (idempotent)
INSERT INTO app_settings (setting_key, setting_value, category, description, updated_at)
SELECT 'shu.pph_final_persen', '0.5', 'SHU', 'Tarif PPh Final UMKM dari omzet bruto (%)', '2026-12-29T00:00:00'
WHERE NOT EXISTS (SELECT 1 FROM app_settings WHERE setting_key = 'shu.pph_final_persen');

INSERT INTO app_settings (setting_key, setting_value, category, description, updated_at)
SELECT 'shu.insentif_pp_persen', '0.3', 'SHU', 'Tarif Penyisihan Insentif Pengurus & Pengawas dari total kas masuk (%)', '2026-12-29T00:00:00'
WHERE NOT EXISTS (SELECT 1 FROM app_settings WHERE setting_key = 'shu.insentif_pp_persen');

-- 4. Guarded, idempotent fix for live Komparador KMP-CO-16 / KMP-CO-09 mis-attribution.
-- No-op on test DBs because it requires KMP-CO-16 with status='LUNAS' and sisa_pokok=36000000.
UPDATE komparador_payments
SET tranche_id = (SELECT id FROM komparador_tranches WHERE kode_tranche = 'KMP-CO-16'),
    angsuran_ke = 11
WHERE journal_id IN (SELECT id FROM journals WHERE voucher_no = 'BKK-KMP-202604-0408')
  AND EXISTS (SELECT 1 FROM komparador_tranches WHERE kode_tranche = 'KMP-CO-16' AND status = 'LUNAS' AND sisa_pokok = 36000000);

UPDATE komparador_payments
SET tranche_id = (SELECT id FROM komparador_tranches WHERE kode_tranche = 'KMP-CO-16'),
    angsuran_ke = 12
WHERE journal_id IN (SELECT id FROM journals WHERE voucher_no = 'BKK-KMP-202605-0533')
  AND EXISTS (SELECT 1 FROM komparador_tranches WHERE kode_tranche = 'KMP-CO-16' AND status = 'LUNAS' AND sisa_pokok = 36000000);

UPDATE komparador_payments
SET tranche_id = (SELECT id FROM komparador_tranches WHERE kode_tranche = 'KMP-CO-16'),
    angsuran_ke = 13
WHERE journal_id IN (SELECT id FROM journals WHERE voucher_no = 'BKK-KMP-202606-0659')
  AND EXISTS (SELECT 1 FROM komparador_tranches WHERE kode_tranche = 'KMP-CO-16' AND status = 'LUNAS' AND sisa_pokok = 36000000);

UPDATE komparador_payments
SET tranche_id = (SELECT id FROM komparador_tranches WHERE kode_tranche = 'KMP-CO-09'),
    angsuran_ke = 23
WHERE journal_id IN (SELECT id FROM journals WHERE voucher_no = 'BKK-KMP-202607-0756')
  AND EXISTS (SELECT 1 FROM komparador_tranches WHERE kode_tranche = 'KMP-CO-16' AND status = 'LUNAS' AND sisa_pokok = 36000000);

UPDATE komparador_payments
SET tranche_id = (SELECT id FROM komparador_tranches WHERE kode_tranche = 'KMP-CO-09'),
    angsuran_ke = 24
WHERE journal_id IN (SELECT id FROM journals WHERE voucher_no = 'BKK-KMP-202608-0876')
  AND EXISTS (SELECT 1 FROM komparador_tranches WHERE kode_tranche = 'KMP-CO-16' AND status = 'LUNAS' AND sisa_pokok = 36000000);

UPDATE komparador_payments
SET tranche_id = (SELECT id FROM komparador_tranches WHERE kode_tranche = 'KMP-CO-09'),
    angsuran_ke = 25
WHERE journal_id IN (SELECT id FROM journals WHERE voucher_no = 'BKK-KMP-202609-0974')
  AND EXISTS (SELECT 1 FROM komparador_tranches WHERE kode_tranche = 'KMP-CO-16' AND status = 'LUNAS' AND sisa_pokok = 36000000);

UPDATE journals
SET reference_id = 'KMP-CO-16'
WHERE voucher_no IN ('BKK-KMP-202604-0408', 'BKK-KMP-202605-0533', 'BKK-KMP-202606-0659')
  AND EXISTS (SELECT 1 FROM komparador_tranches WHERE kode_tranche = 'KMP-CO-16' AND status = 'LUNAS' AND sisa_pokok = 36000000);

UPDATE journals
SET reference_id = 'KMP-CO-09'
WHERE voucher_no IN ('BKK-KMP-202607-0756', 'BKK-KMP-202608-0876', 'BKK-KMP-202609-0974')
  AND EXISTS (SELECT 1 FROM komparador_tranches WHERE kode_tranche = 'KMP-CO-16' AND status = 'LUNAS' AND sisa_pokok = 36000000);

UPDATE komparador_tranches
SET angsuran_ke = 16,
    status = 'AKTIF'
WHERE kode_tranche = 'KMP-CO-16'
  AND status = 'LUNAS'
  AND sisa_pokok = 36000000;
