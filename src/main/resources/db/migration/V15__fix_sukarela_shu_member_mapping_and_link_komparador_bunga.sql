-- V15: Fix 21 shifted RAT-SHU-2025-SUKARELA member credit lines (#162-#182) caused by the
-- duplicate no_anggota=162 typo in Nominatif Simpanan Anggota.xlsx (TA 2026), and link the
-- 22 standalone BKK-BNG-* interest-only journals (Rp 26,800,000) into komparador_payments so
-- Nominatif Komparador ties 100% to GL 5101 (Rp 221,200,000).
-- Compatible with both H2 (MODE=PostgreSQL) and CockroachDB; guarded and idempotent.
-- Sum of #162-#182 credits before and after is Rp 6,069,000 (journal total stays Rp 45,150,000).

-- 1. Fix RAT-SHU-2025-SUKARELA credit amounts for #162..#181 (guarded by member #182 existence)
UPDATE journal_lines SET credit = 280000
WHERE journal_id = (SELECT id FROM journals WHERE voucher_no = 'RAT-SHU-2025-SUKARELA')
  AND account_code = '2101'
  AND member_id = (SELECT id FROM members WHERE no_anggota = 162)
  AND EXISTS (SELECT 1 FROM members WHERE no_anggota = 182)
  AND credit = 441000;

UPDATE journal_lines SET credit = 161000
WHERE journal_id = (SELECT id FROM journals WHERE voucher_no = 'RAT-SHU-2025-SUKARELA')
  AND account_code = '2101'
  AND member_id = (SELECT id FROM members WHERE no_anggota = 163)
  AND EXISTS (SELECT 1 FROM members WHERE no_anggota = 182)
  AND credit = 61000;

UPDATE journal_lines SET credit = 61000
WHERE journal_id = (SELECT id FROM journals WHERE voucher_no = 'RAT-SHU-2025-SUKARELA')
  AND account_code = '2101'
  AND member_id = (SELECT id FROM members WHERE no_anggota = 164)
  AND EXISTS (SELECT 1 FROM members WHERE no_anggota = 182)
  AND credit = 70000;

UPDATE journal_lines SET credit = 70000
WHERE journal_id = (SELECT id FROM journals WHERE voucher_no = 'RAT-SHU-2025-SUKARELA')
  AND account_code = '2101'
  AND member_id = (SELECT id FROM members WHERE no_anggota = 165)
  AND EXISTS (SELECT 1 FROM members WHERE no_anggota = 182)
  AND credit = 216000;

UPDATE journal_lines SET credit = 216000
WHERE journal_id = (SELECT id FROM journals WHERE voucher_no = 'RAT-SHU-2025-SUKARELA')
  AND account_code = '2101'
  AND member_id = (SELECT id FROM members WHERE no_anggota = 166)
  AND EXISTS (SELECT 1 FROM members WHERE no_anggota = 182)
  AND credit = 97000;

UPDATE journal_lines SET credit = 97000
WHERE journal_id = (SELECT id FROM journals WHERE voucher_no = 'RAT-SHU-2025-SUKARELA')
  AND account_code = '2101'
  AND member_id = (SELECT id FROM members WHERE no_anggota = 167)
  AND EXISTS (SELECT 1 FROM members WHERE no_anggota = 182)
  AND credit = 140000;

UPDATE journal_lines SET credit = 140000
WHERE journal_id = (SELECT id FROM journals WHERE voucher_no = 'RAT-SHU-2025-SUKARELA')
  AND account_code = '2101'
  AND member_id = (SELECT id FROM members WHERE no_anggota = 168)
  AND EXISTS (SELECT 1 FROM members WHERE no_anggota = 182)
  AND credit = 530000;

UPDATE journal_lines SET credit = 530000
WHERE journal_id = (SELECT id FROM journals WHERE voucher_no = 'RAT-SHU-2025-SUKARELA')
  AND account_code = '2101'
  AND member_id = (SELECT id FROM members WHERE no_anggota = 169)
  AND EXISTS (SELECT 1 FROM members WHERE no_anggota = 182)
  AND credit = 50000;

UPDATE journal_lines SET credit = 50000
WHERE journal_id = (SELECT id FROM journals WHERE voucher_no = 'RAT-SHU-2025-SUKARELA')
  AND account_code = '2101'
  AND member_id = (SELECT id FROM members WHERE no_anggota = 170)
  AND EXISTS (SELECT 1 FROM members WHERE no_anggota = 182)
  AND credit = 43000;

UPDATE journal_lines SET credit = 43000
WHERE journal_id = (SELECT id FROM journals WHERE voucher_no = 'RAT-SHU-2025-SUKARELA')
  AND account_code = '2101'
  AND member_id = (SELECT id FROM members WHERE no_anggota = 171)
  AND EXISTS (SELECT 1 FROM members WHERE no_anggota = 182)
  AND credit = 88000;

UPDATE journal_lines SET credit = 88000
WHERE journal_id = (SELECT id FROM journals WHERE voucher_no = 'RAT-SHU-2025-SUKARELA')
  AND account_code = '2101'
  AND member_id = (SELECT id FROM members WHERE no_anggota = 172)
  AND EXISTS (SELECT 1 FROM members WHERE no_anggota = 182)
  AND credit = 1225000;

UPDATE journal_lines SET credit = 1225000
WHERE journal_id = (SELECT id FROM journals WHERE voucher_no = 'RAT-SHU-2025-SUKARELA')
  AND account_code = '2101'
  AND member_id = (SELECT id FROM members WHERE no_anggota = 173)
  AND EXISTS (SELECT 1 FROM members WHERE no_anggota = 182)
  AND credit = 231000;

UPDATE journal_lines SET credit = 231000
WHERE journal_id = (SELECT id FROM journals WHERE voucher_no = 'RAT-SHU-2025-SUKARELA')
  AND account_code = '2101'
  AND member_id = (SELECT id FROM members WHERE no_anggota = 174)
  AND EXISTS (SELECT 1 FROM members WHERE no_anggota = 182)
  AND credit = 467000;

UPDATE journal_lines SET credit = 467000
WHERE journal_id = (SELECT id FROM journals WHERE voucher_no = 'RAT-SHU-2025-SUKARELA')
  AND account_code = '2101'
  AND member_id = (SELECT id FROM members WHERE no_anggota = 175)
  AND EXISTS (SELECT 1 FROM members WHERE no_anggota = 182)
  AND credit = 77000;

UPDATE journal_lines SET credit = 77000
WHERE journal_id = (SELECT id FROM journals WHERE voucher_no = 'RAT-SHU-2025-SUKARELA')
  AND account_code = '2101'
  AND member_id = (SELECT id FROM members WHERE no_anggota = 176)
  AND EXISTS (SELECT 1 FROM members WHERE no_anggota = 182)
  AND credit = 50000;

UPDATE journal_lines SET credit = 50000
WHERE journal_id = (SELECT id FROM journals WHERE voucher_no = 'RAT-SHU-2025-SUKARELA')
  AND account_code = '2101'
  AND member_id = (SELECT id FROM members WHERE no_anggota = 177)
  AND EXISTS (SELECT 1 FROM members WHERE no_anggota = 182)
  AND credit = 377000;

UPDATE journal_lines SET credit = 377000
WHERE journal_id = (SELECT id FROM journals WHERE voucher_no = 'RAT-SHU-2025-SUKARELA')
  AND account_code = '2101'
  AND member_id = (SELECT id FROM members WHERE no_anggota = 178)
  AND EXISTS (SELECT 1 FROM members WHERE no_anggota = 182)
  AND credit = 345000;

UPDATE journal_lines SET credit = 345000
WHERE journal_id = (SELECT id FROM journals WHERE voucher_no = 'RAT-SHU-2025-SUKARELA')
  AND account_code = '2101'
  AND member_id = (SELECT id FROM members WHERE no_anggota = 179)
  AND EXISTS (SELECT 1 FROM members WHERE no_anggota = 182)
  AND credit = 82000;

UPDATE journal_lines SET credit = 82000
WHERE journal_id = (SELECT id FROM journals WHERE voucher_no = 'RAT-SHU-2025-SUKARELA')
  AND account_code = '2101'
  AND member_id = (SELECT id FROM members WHERE no_anggota = 180)
  AND EXISTS (SELECT 1 FROM members WHERE no_anggota = 182)
  AND credit = 454000;

UPDATE journal_lines SET credit = 454000
WHERE journal_id = (SELECT id FROM journals WHERE voucher_no = 'RAT-SHU-2025-SUKARELA')
  AND account_code = '2101'
  AND member_id = (SELECT id FROM members WHERE no_anggota = 181)
  AND EXISTS (SELECT 1 FROM members WHERE no_anggota = 182)
  AND credit = 54000;

INSERT INTO journal_lines (journal_id, account_code, debit, credit, member_id, memo)
SELECT j.id, '2101', 0, 54000, m.id, 'Kapitalisasi SHU 2025 ke Sukarela #182'
FROM journals j
JOIN members m ON m.no_anggota = 182
WHERE j.voucher_no = 'RAT-SHU-2025-SUKARELA'
  AND NOT EXISTS (
      SELECT 1 FROM journal_lines jl
      WHERE jl.journal_id = j.id AND jl.account_code = '2101' AND jl.member_id = m.id
  );

-- 2. Link the 22 standalone BKK-BNG-* interest journals (Rp 26,800,000) into komparador_payments
INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
SELECT t.id, j.id, j.entry_date, 5, 0, 1000000, 'POSTED'
FROM komparador_tranches t JOIN journals j ON j.voucher_no = 'BKK-BNG-202602-0212'
WHERE t.kode_tranche = 'KMP-CO-19'
  AND NOT EXISTS (SELECT 1 FROM komparador_payments kp WHERE kp.journal_id = j.id);

INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
SELECT t.id, j.id, j.entry_date, 16, 0, 1000000, 'POSTED'
FROM komparador_tranches t JOIN journals j ON j.voucher_no = 'BKK-BNG-202602-0213'
WHERE t.kode_tranche = 'KMP-CO-11'
  AND NOT EXISTS (SELECT 1 FROM komparador_payments kp WHERE kp.journal_id = j.id);

INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
SELECT t.id, j.id, j.entry_date, 8, 0, 1000000, 'POSTED'
FROM komparador_tranches t JOIN journals j ON j.voucher_no = 'BKK-BNG-202605-0547'
WHERE t.kode_tranche = 'KMP-CO-19'
  AND NOT EXISTS (SELECT 1 FROM komparador_payments kp WHERE kp.journal_id = j.id);

INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
SELECT t.id, j.id, j.entry_date, 20, 0, 1000000, 'POSTED'
FROM komparador_tranches t JOIN journals j ON j.voucher_no = 'BKK-BNG-202605-0548'
WHERE t.kode_tranche = 'KMP-CO-11'
  AND NOT EXISTS (SELECT 1 FROM komparador_payments kp WHERE kp.journal_id = j.id);

INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
SELECT t.id, j.id, j.entry_date, 4, 0, 600000, 'POSTED'
FROM komparador_tranches t JOIN journals j ON j.voucher_no = 'BKK-BNG-202605-0549'
WHERE t.kode_tranche = 'KMP-26-22'
  AND NOT EXISTS (SELECT 1 FROM komparador_payments kp WHERE kp.journal_id = j.id);

INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
SELECT t.id, j.id, j.entry_date, 57, 0, 1500000, 'POSTED'
FROM komparador_tranches t JOIN journals j ON j.voucher_no = 'BKK-BNG-202605-0550'
WHERE t.kode_tranche = 'KMP-CO-01'
  AND NOT EXISTS (SELECT 1 FROM komparador_payments kp WHERE kp.journal_id = j.id);

INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
SELECT t.id, j.id, j.entry_date, 9, 0, 600000, 'POSTED'
FROM komparador_tranches t JOIN journals j ON j.voucher_no = 'BKK-BNG-202605-0551'
WHERE t.kode_tranche = 'KMP-CO-17'
  AND NOT EXISTS (SELECT 1 FROM komparador_payments kp WHERE kp.journal_id = j.id);

INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
SELECT t.id, j.id, j.entry_date, 9, 0, 1000000, 'POSTED'
FROM komparador_tranches t JOIN journals j ON j.voucher_no = 'BKK-BNG-202605-0552'
WHERE t.kode_tranche = 'KMP-CO-18'
  AND NOT EXISTS (SELECT 1 FROM komparador_payments kp WHERE kp.journal_id = j.id);

INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
SELECT t.id, j.id, j.entry_date, 34, 0, 1000000, 'POSTED'
FROM komparador_tranches t JOIN journals j ON j.voucher_no = 'BKK-BNG-202605-0553'
WHERE t.kode_tranche = 'KMP-CO-04'
  AND NOT EXISTS (SELECT 1 FROM komparador_payments kp WHERE kp.journal_id = j.id);

INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
SELECT t.id, j.id, j.entry_date, 37, 0, 2000000, 'POSTED'
FROM komparador_tranches t JOIN journals j ON j.voucher_no = 'BKK-BNG-202605-0554'
WHERE t.kode_tranche = 'KMP-CO-03'
  AND NOT EXISTS (SELECT 1 FROM komparador_payments kp WHERE kp.journal_id = j.id);

INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
SELECT t.id, j.id, j.entry_date, 12, 0, 1000000, 'POSTED'
FROM komparador_tranches t JOIN journals j ON j.voucher_no = 'BKK-BNG-202605-0555'
WHERE t.kode_tranche = 'KMP-CO-16'
  AND NOT EXISTS (SELECT 1 FROM komparador_payments kp WHERE kp.journal_id = j.id);

INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
SELECT t.id, j.id, j.entry_date, 23, 0, 1000000, 'POSTED'
FROM komparador_tranches t JOIN journals j ON j.voucher_no = 'BKK-BNG-202605-0556'
WHERE t.kode_tranche = 'KMP-CO-09'
  AND NOT EXISTS (SELECT 1 FROM komparador_payments kp WHERE kp.journal_id = j.id);

INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
SELECT t.id, j.id, j.entry_date, 7, 0, 1000000, 'POSTED'
FROM komparador_tranches t JOIN journals j ON j.voucher_no = 'BKK-BNG-202605-0557'
WHERE t.kode_tranche = 'KMP-CO-20'
  AND NOT EXISTS (SELECT 1 FROM komparador_payments kp WHERE kp.journal_id = j.id);

INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
SELECT t.id, j.id, j.entry_date, 15, 0, 1000000, 'POSTED'
FROM komparador_tranches t JOIN journals j ON j.voucher_no = 'BKK-BNG-202605-0558'
WHERE t.kode_tranche = 'KMP-CO-12'
  AND NOT EXISTS (SELECT 1 FROM komparador_payments kp WHERE kp.journal_id = j.id);

INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
SELECT t.id, j.id, j.entry_date, 21, 0, 1000000, 'POSTED'
FROM komparador_tranches t JOIN journals j ON j.voucher_no = 'BKK-BNG-202605-0559'
WHERE t.kode_tranche = 'KMP-CO-08'
  AND NOT EXISTS (SELECT 1 FROM komparador_payments kp WHERE kp.journal_id = j.id);

INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
SELECT t.id, j.id, j.entry_date, 3, 0, 3000000, 'POSTED'
FROM komparador_tranches t JOIN journals j ON j.voucher_no = 'BKK-BNG-202605-0560'
WHERE t.kode_tranche = 'KMP-26-23'
  AND NOT EXISTS (SELECT 1 FROM komparador_payments kp WHERE kp.journal_id = j.id);

INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
SELECT t.id, j.id, j.entry_date, 27, 0, 1500000, 'POSTED'
FROM komparador_tranches t JOIN journals j ON j.voucher_no = 'BKK-BNG-202605-0561'
WHERE t.kode_tranche = 'KMP-CO-07'
  AND NOT EXISTS (SELECT 1 FROM komparador_payments kp WHERE kp.journal_id = j.id);

INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
SELECT t.id, j.id, j.entry_date, 13, 0, 1000000, 'POSTED'
FROM komparador_tranches t JOIN journals j ON j.voucher_no = 'BKK-BNG-202605-0562'
WHERE t.kode_tranche = 'KMP-CO-15'
  AND NOT EXISTS (SELECT 1 FROM komparador_payments kp WHERE kp.journal_id = j.id);

INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
SELECT t.id, j.id, j.entry_date, 7, 0, 800000, 'POSTED'
FROM komparador_tranches t JOIN journals j ON j.voucher_no = 'BKK-BNG-202605-0563'
WHERE t.kode_tranche = 'KMP-CO-21'
  AND NOT EXISTS (SELECT 1 FROM komparador_payments kp WHERE kp.journal_id = j.id);

INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
SELECT t.id, j.id, j.entry_date, 12, 0, 1500000, 'POSTED'
FROM komparador_tranches t JOIN journals j ON j.voucher_no = 'BKK-BNG-202605-0564'
WHERE t.kode_tranche = 'KMP-CO-14'
  AND NOT EXISTS (SELECT 1 FROM komparador_payments kp WHERE kp.journal_id = j.id);

INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
SELECT t.id, j.id, j.entry_date, 39, 0, 1500000, 'POSTED'
FROM komparador_tranches t JOIN journals j ON j.voucher_no = 'BKK-BNG-202605-0565'
WHERE t.kode_tranche = 'KMP-CO-02'
  AND NOT EXISTS (SELECT 1 FROM komparador_payments kp WHERE kp.journal_id = j.id);

INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
SELECT t.id, j.id, j.entry_date, 2, 0, 1800000, 'POSTED'
FROM komparador_tranches t JOIN journals j ON j.voucher_no = 'BKK-BNG-202605-0566'
WHERE t.kode_tranche = 'KMP-26-24'
  AND NOT EXISTS (SELECT 1 FROM komparador_payments kp WHERE kp.journal_id = j.id);
