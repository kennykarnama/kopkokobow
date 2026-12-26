UPDATE app_settings
SET setting_value = '1.0',
    description   = 'Potongan Administrasi Pinjaman Reguler (%) — default 1%'
WHERE setting_key = 'pinjaman.adm_persen';

UPDATE app_settings
SET setting_value = '1.0',
    description   = 'Potongan Simpanan Wajib Khusus / SWK Reguler (%) — default 1%'
WHERE setting_key = 'pinjaman.swk_persen';

UPDATE app_settings
SET setting_value = '0.1',
    description   = 'Asuransi Perlindungan P.U.K per bulan tenor (%, tenor dibagi 10)'
WHERE setting_key = 'pinjaman.crppu_per_bulan_persen';

UPDATE app_settings
SET setting_value = '1.0',
    description   = 'Asuransi Perlindungan P.U.K minimum (%)'
WHERE setting_key = 'pinjaman.crppu_min_persen';

UPDATE app_settings
SET setting_value = '6.0',
    description   = 'Asuransi Perlindungan P.U.K maksimum (%)'
WHERE setting_key = 'pinjaman.crppu_max_persen';
