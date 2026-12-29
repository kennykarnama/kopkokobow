-- V14: Fix leftover migrated angsuran_ke labels on two KMP-CO-16 payments
-- (BKK-KMP-202608-0875: 24 -> 15, BKK-KMP-202609-0973: 25 -> 16) so KMP-CO-16 reads 8X..16X cleanly.
-- Compatible with both H2 (MODE=PostgreSQL) and CockroachDB; guarded and idempotent.

UPDATE komparador_payments
SET angsuran_ke = 15
WHERE tranche_id = (SELECT id FROM komparador_tranches WHERE kode_tranche = 'KMP-CO-16')
  AND journal_id IN (SELECT id FROM journals WHERE voucher_no = 'BKK-KMP-202608-0875')
  AND angsuran_ke = 24;

UPDATE komparador_payments
SET angsuran_ke = 16
WHERE tranche_id = (SELECT id FROM komparador_tranches WHERE kode_tranche = 'KMP-CO-16')
  AND journal_id IN (SELECT id FROM journals WHERE voucher_no = 'BKK-KMP-202609-0973')
  AND angsuran_ke = 25;
