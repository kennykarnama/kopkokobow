package id.kopds.kopkokobow.accounting.domain;

public enum AccountCode {
    KAS_TUNAI("1101"),
    BANK_BRI("1102"),
    PIUTANG_SP("1201"),

    SIMPANAN_SUKARELA("2101"),
    HUTANG_KOMPARADOR("2102"),
    HUTANG_PAJAK_PPH("2103"),

    CADANGAN_CRPJAK_DAUK("2201"),
    CADANGAN_CRPPU("2202"),

    DANA_PENGURUS("2301"),
    DANA_KARYAWAN("2302"),
    DANA_PENDIDIKAN("2303"),
    DANA_SOSIAL("2304"),
    DANA_PEMB_DAERAH("2305"),
    PENYISIHAN_INSENTIF("2306"),
    PENYISIHAN_INSENTIF_BERJALAN("2307"),

    SIMPANAN_POKOK("3101"),
    SIMPANAN_WAJIB("3102"),
    SIMPANAN_SWK("3103"),
    DANA_CADANGAN("3201"),
    SHU_TAHUN_BERJALAN("3301"),

    PENDAPATAN_BUNGA_SP("4101"),
    PENDAPATAN_ADM_SP("4102"),
    PENDAPATAN_LAIN("4103"),
    PENDAPATAN_BUNGA_BANK("4104"),

    BEBAN_BUNGA_NON_ANGGOTA("5101"),
    BEBAN_BO_BU("5102"),
    BEBAN_PAJAK_PPH("5103"),
    BEBAN_PAJAK_ADMIN_BANK("5104"),
    BEBAN_INSENTIF_PP("5105");

    private final String code;

    AccountCode(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }
}
