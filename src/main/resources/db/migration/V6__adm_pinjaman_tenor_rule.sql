INSERT INTO app_settings (setting_key, setting_value, category, description, updated_at) VALUES
    ('pinjaman.adm_per_bulan_persen', '0.1', 'PINJAMAN', 'Tarif Administrasi Pinjaman per bulan tenor (%, tenor dibagi 10)', '2026-01-01T00:00:00'),
    ('pinjaman.adm_min_persen', '1.0', 'PINJAMAN', 'Batas minimum Administrasi Pinjaman (%)', '2026-01-01T00:00:00'),
    ('pinjaman.adm_max_persen', '4.0', 'PINJAMAN', 'Batas maksimum Administrasi Pinjaman (%)', '2026-01-01T00:00:00');

UPDATE app_settings SET setting_value = '1.0' WHERE setting_key = 'pinjaman.adm_persen';
