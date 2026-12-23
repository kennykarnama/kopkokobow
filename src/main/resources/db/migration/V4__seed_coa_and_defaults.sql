INSERT INTO accounts (code, name, type, normal_side, excel_column, sort_order) VALUES
    ('1101', 'Kas Tunai Bendahara', 'ASSET', 'DEBIT', 'Kas', 10),
    ('1102', 'Bank BRI Koperasi', 'ASSET', 'DEBIT', 'Bank', 20),
    ('1201', 'Piutang Simpan Pinjam (SP)', 'ASSET', 'DEBIT', 'Piutang SP / Kredit SP', 30),

    ('2101', 'Simpanan Sukarela Anggota', 'LIABILITY', 'CREDIT', 'Simpanan Sukarela', 110),
    ('2102', 'Hutang Pihak Ketiga (Komparador)', 'LIABILITY', 'CREDIT', 'Pinjaman Pihak Ketiga', 120),
    ('2103', 'Hutang Pajak PPh', 'LIABILITY', 'CREDIT', 'Pajak PPh', 130),

    ('2201', 'Cadangan Risiko Jiwa (CRPJAK / APJAK / DAUK)', 'RESERVE', 'CREDIT', 'APJAK / DAUK', 210),
    ('2202', 'Cadangan Risiko Pinjaman (CRPPU / APPU)', 'RESERVE', 'CREDIT', 'CRPPU / Cad Resiko', 220),

    ('2301', 'Dana Pengurus', 'RESERVE', 'CREDIT', 'Dana pengurus', 231),
    ('2302', 'Dana Karyawan', 'RESERVE', 'CREDIT', 'Dana karyawan', 232),
    ('2303', 'Dana Pendidikan', 'RESERVE', 'CREDIT', 'Dana pendidikan', 233),
    ('2304', 'Dana Sosial', 'RESERVE', 'CREDIT', 'Dana sosial', 234),
    ('2305', 'Dana Pembangunan Daerah Kerja', 'RESERVE', 'CREDIT', 'Dana pembangunan daerah kerja', 235),
    ('2306', 'Penyisihan Insentif P & BP', 'RESERVE', 'CREDIT', 'Penyisihan Insentif P & BP', 236),

    ('3101', 'Simpanan Pokok', 'EQUITY', 'CREDIT', 'Simpanan Pokok', 310),
    ('3102', 'Simpanan Wajib', 'EQUITY', 'CREDIT', 'Simpanan Wajib', 320),
    ('3103', 'Simpanan Wajib Khusus (SWK)', 'EQUITY', 'CREDIT', 'SWK', 330),
    ('3201', 'Dana Cadangan Koperasi', 'EQUITY', 'CREDIT', 'Dana Cadangan', 340),
    ('3301', 'SHU Tahun Berjalan', 'EQUITY', 'CREDIT', 'SHU', 350),

    ('4101', 'Pendapatan Jasa / Bunga SP', 'REVENUE', 'CREDIT', 'Pendapatan Jasa SP', 410),
    ('4102', 'Pendapatan Administrasi SP', 'REVENUE', 'CREDIT', 'Pendapatan Adm. SP', 420),
    ('4103', 'Pendapatan Lain-Lain', 'REVENUE', 'CREDIT', 'Lain-lain', 430),

    ('5101', 'Beban Bunga Pinjaman Non-Anggota', 'EXPENSE', 'DEBIT', 'Bunga Pinj.Non Anggota', 510),
    ('5102', 'Biaya Organisasi & Biaya Usaha (BO & BU)', 'EXPENSE', 'DEBIT', 'BO & BU', 520),
    ('5103', 'Beban Pajak (PPh Final / PPh Badan / PPh SHU)', 'EXPENSE', 'DEBIT', 'PPH Final / PPh Badan', 530);

INSERT INTO fiscal_years (fiscal_year, status) VALUES (2026, 'OPEN');

INSERT INTO app_settings (setting_key, setting_value, category, description, updated_at) VALUES
    ('iuran.simpanan_pokok', '100000', 'IURAN', 'Nominal Simpanan Pokok anggota baru (Rp)', '2026-01-01T00:00:00'),
    ('iuran.wajib_bulanan', '15000', 'IURAN', 'Nominal Simpanan Wajib per bulan (Rp)', '2026-01-01T00:00:00'),
    ('iuran.dauk_bulanan', '15000', 'IURAN', 'Nominal APJAK / DAUK per bulan (Rp)', '2026-01-01T00:00:00'),
    ('iuran.min_saldo_sukarela', '50000', 'IURAN', 'Saldo minimum mengendap Simpanan Sukarela (Rp)', '2026-01-01T00:00:00'),
    ('iuran.adm_penarikan_sukarela', '0', 'IURAN', 'Biaya admin penarikan Simpanan Sukarela (Rp)', '2026-01-01T00:00:00'),
    ('iuran.crpjak_mode', 'EQUAL_POOL_SHARE', 'IURAN', 'Mode perhitungan saldo CRPJAK/DAUK (EQUAL_POOL_SHARE atau AKUMULASI_INDIVIDU)', '2026-01-01T00:00:00'),

    ('pinjaman.bunga_reguler_persen', '1.5', 'PINJAMAN', 'Suku bunga bulanan pinjaman reguler (%)', '2026-01-01T00:00:00'),
    ('pinjaman.bunga_jangka_pendek_persen', '1.5', 'PINJAMAN', 'Suku bunga bulanan pinjaman jangka pendek 3X/6X (%)', '2026-01-01T00:00:00'),
    ('pinjaman.metode_bunga', 'FLAT', 'PINJAMAN', 'Metode bunga pinjaman (FLAT atau MENURUN)', '2026-01-01T00:00:00'),
    ('pinjaman.adm_persen', '1.0', 'PINJAMAN', 'Potongan Administrasi Pinjaman (%)', '2026-01-01T00:00:00'),
    ('pinjaman.swk_persen', '1.0', 'PINJAMAN', 'Potongan Simpanan Wajib Khusus SWK (%)', '2026-01-01T00:00:00'),
    ('pinjaman.crppu_per_bulan_persen', '0.1', 'PINJAMAN', 'Tarif CRPPU per bulan tenor (%)', '2026-01-01T00:00:00'),
    ('pinjaman.crppu_min_persen', '1.0', 'PINJAMAN', 'Batas minimum potongan CRPPU (%)', '2026-01-01T00:00:00'),
    ('pinjaman.crppu_max_persen', '6.0', 'PINJAMAN', 'Batas maksimum potongan CRPPU (%)', '2026-01-01T00:00:00'),
    ('kas.batas_acc_ketua', '5000000', 'KAS', 'Batas nominal pengeluaran wajib persetujuan Ketua (Rp)', '2026-01-01T00:00:00'),

    ('shu.jasa_modal', '35.0', 'SHU', 'Rasio SHU untuk Jasa Modal / Simpanan (%)', '2026-01-01T00:00:00'),
    ('shu.jasa_anggota', '25.0', 'SHU', 'Rasio SHU untuk Jasa Anggota / Pinjaman (%)', '2026-01-01T00:00:00'),
    ('shu.dana_cadangan', '15.0', 'SHU', 'Rasio SHU untuk Dana Cadangan Koperasi (%)', '2026-01-01T00:00:00'),
    ('shu.dana_pengurus', '7.5', 'SHU', 'Rasio SHU untuk Dana Pengurus (%)', '2026-01-01T00:00:00'),
    ('shu.dana_karyawan', '2.5', 'SHU', 'Rasio SHU untuk Dana Karyawan (%)', '2026-01-01T00:00:00'),
    ('shu.dana_pendidikan', '5.0', 'SHU', 'Rasio SHU untuk Dana Pendidikan (%)', '2026-01-01T00:00:00'),
    ('shu.dana_sosial', '5.0', 'SHU', 'Rasio SHU untuk Dana Sosial (%)', '2026-01-01T00:00:00'),
    ('shu.dana_pembangunan_daerah', '2.5', 'SHU', 'Rasio SHU untuk Dana Pembangunan Daerah Kerja (%)', '2026-01-01T00:00:00'),
    ('shu.penyisihan_insentif', '2.5', 'SHU', 'Rasio SHU untuk Penyisihan Insentif P & BP (%)', '2026-01-01T00:00:00');
