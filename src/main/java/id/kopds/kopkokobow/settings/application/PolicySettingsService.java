package id.kopds.kopkokobow.settings.application;

import id.kopds.kopkokobow.settings.domain.KoperasiPolicy;
import id.kopds.kopkokobow.settings.domain.SettingsRepository;
import id.kopds.kopkokobow.shared.domain.Money;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class PolicySettingsService {

    private final SettingsRepository settingsRepository;

    public PolicySettingsService(SettingsRepository settingsRepository) {
        this.settingsRepository = settingsRepository;
    }

    public KoperasiPolicy loadPolicy() {
        Map<String, String> m = settingsRepository.findAll();
        return new KoperasiPolicy(
                Money.of(getLong(m, "iuran.simpanan_pokok", 100_000L)),
                Money.of(getLong(m, "iuran.wajib_bulanan", 15_000L)),
                Money.of(getLong(m, "iuran.dauk_bulanan", 15_000L)),
                Money.of(getLong(m, "iuran.min_saldo_sukarela", 50_000L)),
                Money.of(getLong(m, "iuran.adm_penarikan_sukarela", 0L)),
                m.getOrDefault("iuran.crpjak_mode", "EQUAL_POOL_SHARE"),

                getDouble(m, "pinjaman.bunga_reguler_persen", 1.5),
                getDouble(m, "pinjaman.bunga_jangka_pendek_persen", 3.0),
                m.getOrDefault("pinjaman.metode_bunga", "FLAT"),
                getDouble(m, "pinjaman.adm_persen", 1.0),
                getDouble(m, "pinjaman.swk_persen", 1.0),
                getDouble(m, "pinjaman.asuransi_persen", 1.0),
                getDouble(m, "pinjaman.adm_per_bulan_persen", 0.1),
                getDouble(m, "pinjaman.adm_min_persen", 1.0),
                getDouble(m, "pinjaman.adm_max_persen", 4.0),
                getDouble(m, "pinjaman.crppu_per_bulan_persen", 0.1),
                getDouble(m, "pinjaman.crppu_min_persen", 1.0),
                getDouble(m, "pinjaman.crppu_max_persen", 6.0),
                Money.of(getLong(m, "kas.batas_acc_ketua", 5_000_000L)),

                getDouble(m, "shu.jasa_modal", 20.0),
                getDouble(m, "shu.jasa_anggota", 20.0),
                getDouble(m, "shu.dana_cadangan", 40.0),
                getDouble(m, "shu.dana_pengurus", 5.0),
                getDouble(m, "shu.dana_karyawan", 5.0),
                getDouble(m, "shu.dana_pendidikan", 5.0),
                getDouble(m, "shu.dana_sosial", 2.5),
                getDouble(m, "shu.dana_pembangunan_daerah", 2.5),
                getDouble(m, "shu.penyisihan_insentif", 0.0),

                getDouble(m, "shu.pph_final_persen", 0.5),
                getDouble(m, "shu.insentif_pp_persen", 0.3)
        );
    }

    @Transactional
    public void savePolicy(KoperasiPolicy policy) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("iuran.simpanan_pokok", String.valueOf(policy.simpananPokok().rupiah()));
        values.put("iuran.wajib_bulanan", String.valueOf(policy.wajibBulanan().rupiah()));
        values.put("iuran.dauk_bulanan", String.valueOf(policy.daukBulanan().rupiah()));
        values.put("iuran.min_saldo_sukarela", String.valueOf(policy.minSaldoSukarela().rupiah()));
        values.put("iuran.adm_penarikan_sukarela", String.valueOf(policy.admPenarikanSukarela().rupiah()));
        values.put("iuran.crpjak_mode", policy.crpjakMode());

        values.put("pinjaman.bunga_reguler_persen", String.valueOf(policy.bungaRegulerPersen()));
        values.put("pinjaman.bunga_jangka_pendek_persen", String.valueOf(policy.bungaJangkaPendekPersen()));
        values.put("pinjaman.metode_bunga", policy.metodeBunga());
        values.put("pinjaman.adm_persen", String.valueOf(policy.admPinjamanPersen()));
        values.put("pinjaman.swk_persen", String.valueOf(policy.swkPinjamanPersen()));
        values.put("pinjaman.asuransi_persen", String.valueOf(policy.asuransiPinjamanPersen()));
        values.put("pinjaman.adm_per_bulan_persen", String.valueOf(policy.admPerBulanPersen()));
        values.put("pinjaman.adm_min_persen", String.valueOf(policy.admMinPersen()));
        values.put("pinjaman.adm_max_persen", String.valueOf(policy.admMaxPersen()));
        values.put("pinjaman.crppu_per_bulan_persen", String.valueOf(policy.crppuPerBulanPersen()));
        values.put("pinjaman.crppu_min_persen", String.valueOf(policy.crppuMinPersen()));
        values.put("pinjaman.crppu_max_persen", String.valueOf(policy.crppuMaxPersen()));
        values.put("kas.batas_acc_ketua", String.valueOf(policy.batasAccKetua().rupiah()));

        values.put("shu.jasa_modal", String.valueOf(policy.shuJasaModal()));
        values.put("shu.jasa_anggota", String.valueOf(policy.shuJasaAnggota()));
        values.put("shu.dana_cadangan", String.valueOf(policy.shuDanaCadangan()));
        values.put("shu.dana_pengurus", String.valueOf(policy.shuDanaPengurus()));
        values.put("shu.dana_karyawan", String.valueOf(policy.shuDanaKaryawan()));
        values.put("shu.dana_pendidikan", String.valueOf(policy.shuDanaPendidikan()));
        values.put("shu.dana_sosial", String.valueOf(policy.shuDanaSosial()));
        values.put("shu.dana_pembangunan_daerah", String.valueOf(policy.shuDanaPembDaerah()));
        values.put("shu.penyisihan_insentif", String.valueOf(policy.shuPenyisihanInsentif()));
        values.put("shu.pph_final_persen", String.valueOf(policy.shuPphFinalPersen()));
        values.put("shu.insentif_pp_persen", String.valueOf(policy.shuInsentifPpPersen()));
        settingsRepository.saveAll(values);
    }

    private long getLong(Map<String, String> m, String key, long def) {
        String v = m.get(key);
        if (v == null || v.isBlank()) return def;
        return Long.parseLong(v.trim());
    }

    private double getDouble(Map<String, String> m, String key, double def) {
        String v = m.get(key);
        if (v == null || v.isBlank()) return def;
        return Double.parseDouble(v.trim());
    }
}
