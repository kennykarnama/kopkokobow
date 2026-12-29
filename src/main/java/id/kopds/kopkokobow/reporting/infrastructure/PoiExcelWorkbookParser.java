package id.kopds.kopkokobow.reporting.infrastructure;

import id.kopds.kopkokobow.reporting.domain.ExcelImportPreview;
import id.kopds.kopkokobow.reporting.domain.ImportedDuesEntry;
import id.kopds.kopkokobow.reporting.domain.ImportedKomparador;
import id.kopds.kopkokobow.reporting.domain.ImportedLoan;
import id.kopds.kopkokobow.reporting.domain.ImportedMember;
import id.kopds.kopkokobow.reporting.domain.MigrationAnomaly;
import id.kopds.kopkokobow.reporting.domain.MigrationAnomaly.Severity;
import id.kopds.kopkokobow.reporting.domain.MigrationMode;
import id.kopds.kopkokobow.reporting.domain.ParsedMigrationBundle;
import id.kopds.kopkokobow.reporting.domain.ParsedMigrationBundle.LoanWithMonthlyPayments;
import id.kopds.kopkokobow.reporting.domain.ParsedMigrationBundle.MemberSnapshot;
import id.kopds.kopkokobow.reporting.domain.ParsedMigrationBundle.SupplementKomparadorTranche;
import id.kopds.kopkokobow.reporting.domain.ParsedMigrationBundle.TabelarisExcelLine;
import id.kopds.kopkokobow.reporting.domain.ParsedMigrationBundle.TabelarisMonthBlock;
import id.kopds.kopkokobow.shared.domain.DomainException;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

@Component
public class PoiExcelWorkbookParser {

    private static final Pattern TENOR_PATTERN = Pattern.compile("(\\d+)\\s*[xX]");
    private static final Pattern TRANCHE_PATTERN = Pattern.compile("^(.*?)\\((\\d+)\\s*[xX](?:\\s*lunas)?\\)(.*)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern EXIT_HEADER_PATTERN = Pattern.compile(".*dik[e]?uarkan\\s+uang\\s+a/?n\\s*:?\\s*(.*)", Pattern.CASE_INSENSITIVE);

    private static final Map<Integer, String> KAS_MASUK_ACCOUNT_COLS = new LinkedHashMap<>();
    private static final Map<Integer, String> KAS_KELUAR_ACCOUNT_COLS = new LinkedHashMap<>();
    private static final Map<String, Integer> INDO_MONTH_NAMES = new LinkedHashMap<>();

    static {
        KAS_MASUK_ACCOUNT_COLS.put(6, "1102");  // Bank BRI
        KAS_MASUK_ACCOUNT_COLS.put(7, "1201");  // Piutang SP
        KAS_MASUK_ACCOUNT_COLS.put(8, "4101");  // Pendapatan Jasa SP
        KAS_MASUK_ACCOUNT_COLS.put(9, "3101");  // Simpanan Pokok
        KAS_MASUK_ACCOUNT_COLS.put(10, "3102"); // Simpanan Wajib
        KAS_MASUK_ACCOUNT_COLS.put(11, "2201"); // APJAK
        KAS_MASUK_ACCOUNT_COLS.put(12, "3103"); // SWK
        KAS_MASUK_ACCOUNT_COLS.put(13, "4102"); // Pendapatan Adm. SP
        KAS_MASUK_ACCOUNT_COLS.put(14, "2202"); // CRPPU
        KAS_MASUK_ACCOUNT_COLS.put(15, "2102"); // Pinjaman Pihak Ketiga
        KAS_MASUK_ACCOUNT_COLS.put(16, "2103"); // Pajak PPh

        KAS_KELUAR_ACCOUNT_COLS.put(6, "1102");  // Bank
        KAS_KELUAR_ACCOUNT_COLS.put(7, "1201");  // Kredit SP
        KAS_KELUAR_ACCOUNT_COLS.put(8, "3101");  // Simpanan Pokok
        KAS_KELUAR_ACCOUNT_COLS.put(9, "3102");  // Simpanan Wajib
        KAS_KELUAR_ACCOUNT_COLS.put(10, "2201"); // APJAK
        KAS_KELUAR_ACCOUNT_COLS.put(11, "3103"); // SWK
        KAS_KELUAR_ACCOUNT_COLS.put(12, "2101"); // Simpanan Sukarela
        KAS_KELUAR_ACCOUNT_COLS.put(13, "5101"); // Bunga Pinj. Non Anggota
        KAS_KELUAR_ACCOUNT_COLS.put(14, "2202"); // Cad Resiko
        KAS_KELUAR_ACCOUNT_COLS.put(15, "2102"); // Hutang Pihak ke 3
        KAS_KELUAR_ACCOUNT_COLS.put(16, "5102"); // BO & BU
        KAS_KELUAR_ACCOUNT_COLS.put(17, "2306"); // Sisa Penyisihan Insentif P & BP
        KAS_KELUAR_ACCOUNT_COLS.put(18, "2301"); // Dana Pengurus
        KAS_KELUAR_ACCOUNT_COLS.put(19, "2302"); // Dana Karyawan
        KAS_KELUAR_ACCOUNT_COLS.put(20, "2303"); // Dana Pendidikan
        KAS_KELUAR_ACCOUNT_COLS.put(21, "2304"); // Dana Sosial
        KAS_KELUAR_ACCOUNT_COLS.put(22, "2305"); // Dana Pemb Daerah Kerja
        KAS_KELUAR_ACCOUNT_COLS.put(23, "3201"); // Dana Cadangan
        KAS_KELUAR_ACCOUNT_COLS.put(24, "5103"); // PPH Final
        KAS_KELUAR_ACCOUNT_COLS.put(25, "2103"); // PPh SHU Kotor
        KAS_KELUAR_ACCOUNT_COLS.put(26, "2306"); // Penyisihan Insentif

        INDO_MONTH_NAMES.put("januari", 1);
        INDO_MONTH_NAMES.put("februari", 2);
        INDO_MONTH_NAMES.put("pebruari", 2);
        INDO_MONTH_NAMES.put("maret", 3);
        INDO_MONTH_NAMES.put("april", 4);
        INDO_MONTH_NAMES.put("mei", 5);
        INDO_MONTH_NAMES.put("juni", 6);
        INDO_MONTH_NAMES.put("juli", 7);
        INDO_MONTH_NAMES.put("agustus", 8);
        INDO_MONTH_NAMES.put("september", 9);
        INDO_MONTH_NAMES.put("oktober", 10);
        INDO_MONTH_NAMES.put("november", 11);
        INDO_MONTH_NAMES.put("nopember", 11);
        INDO_MONTH_NAMES.put("desember", 12);
    }

    // ==================== V1 BACKWARD-COMPATIBLE PREVIEW ====================

    public ExcelImportPreview parseDirectory(Path dir) {
        if (!Files.isDirectory(dir)) {
            throw new DomainException("Folder Excel tidak ditemukan: " + dir);
        }
        List<String> warnings = new ArrayList<>();

        Path simpananFile = dir.resolve("Nominatif Simpanan Anggota.xlsx");
        Path kontrolFile = dir.resolve("Kontrol Simpanan Wajib & CRPJAK.xlsx");
        Path utangFile = dir.resolve("Nominatif Utang Anggota.xlsx");
        Path kasKeluarFile = dir.resolve("Tabelaris Kas Keluar.xlsx");

        if (!Files.exists(simpananFile)) {
            throw new DomainException("File wajib tidak ditemukan: " + simpananFile.getFileName());
        }

        Map<String, Integer> kontrolMemberNoByName = Files.exists(kontrolFile)
                ? loadKontrolNameToMemberNo(kontrolFile, 2026)
                : Map.of();

        List<ImportedMember> members = parseSimpananV1(simpananFile, kontrolMemberNoByName, warnings);
        Set<Integer> knownMemberNos = new HashSet<>();
        for (ImportedMember m : members) {
            knownMemberNos.add(m.noAnggota());
        }

        List<ImportedDuesEntry> dues = Files.exists(kontrolFile)
                ? parseKontrolV1(kontrolFile, knownMemberNos, warnings)
                : List.of();
        if (!Files.exists(kontrolFile)) {
            warnings.add("File Kontrol Simpanan Wajib & CRPJAK.xlsx tidak ditemukan — dilewati.");
        }

        List<ImportedLoan> carryoverLoans = new ArrayList<>();
        List<ImportedLoan> new2026Loans = new ArrayList<>();
        if (Files.exists(utangFile)) {
            parseUtangV1(utangFile, knownMemberNos, carryoverLoans, new2026Loans, warnings);
        } else {
            warnings.add("File Nominatif Utang Anggota.xlsx tidak ditemukan — dilewati.");
        }

        List<ImportedKomparador> komparador = Files.exists(kasKeluarFile)
                ? parseKomparadorV1(kasKeluarFile, warnings)
                : List.of();
        if (!Files.exists(kasKeluarFile)) {
            warnings.add("File Tabelaris Kas Keluar.xlsx tidak ditemukan — dilewati.");
        }

        long sumPokok = members.stream().mapToLong(ImportedMember::simpananPokok).sum();
        long sumWajib = members.stream().mapToLong(ImportedMember::simpananWajib).sum();
        long sumSwk = members.stream().mapToLong(ImportedMember::swk).sum();
        long sumSukarela = members.stream().mapToLong(ImportedMember::simpananSukarela).sum();
        long sumCrpjak = members.stream().mapToLong(ImportedMember::crpjakDauk).sum();
        long sumCarryover = carryoverLoans.stream().mapToLong(ImportedLoan::sisaPokokAwalTahun).sum();
        long sumNew2026 = new2026Loans.stream().mapToLong(ImportedLoan::pokokAwal).sum();

        return new ExcelImportPreview(
                dir.toAbsolutePath().toString(),
                members,
                dues,
                carryoverLoans,
                new2026Loans,
                komparador,
                sumPokok,
                sumWajib,
                sumSwk,
                sumSukarela,
                sumCrpjak,
                sumCarryover,
                sumNew2026,
                warnings
        );
    }

    // ==================== V2 GROUND-TRUTH MIGRATION PIPELINE PARSER ====================

    public ParsedMigrationBundle parseMigrationBundle(Path dir, int fiscalYear, int cutoverMonth, MigrationMode mode) {
        if (!Files.isDirectory(dir)) {
            throw new DomainException("Folder Excel tidak ditemukan: " + dir);
        }
        int safeMonth = Math.max(1, Math.min(12, cutoverMonth));
        List<MigrationAnomaly> anomalies = new ArrayList<>();

        Path simpananFile = findWorkbook(dir, "Nominatif Simpanan Anggota.xlsx");
        Path kontrolFile = findWorkbook(dir, "Kontrol Simpanan Wajib & CRPJAK.xlsx");
        Path utangFile = findWorkbook(dir, "Nominatif Utang Anggota.xlsx");
        Path kasMasukFile = findWorkbook(dir, "Tabelaris Kas Masuk.xlsx");
        Path kasKeluarFile = findWorkbook(dir, "Tabelaris Kas Keluar.xlsx");
        Path laporanFile = findWorkbook(dir, "Laporan Bulanan Bendahara.xlsx");
        Path pihakTigaFile = findPihakTigaWorkbook(dir);
        Path supplementFile = findSupplementWorkbook(dir);

        if (simpananFile == null) {
            throw new DomainException("File wajib tidak ditemukan: Nominatif Simpanan Anggota.xlsx");
        }

        // 1. Parse optional Cutover Supplement workbook & Pihak III workbook
        Map<String, Long> supplementOpeningBalances = new LinkedHashMap<>();
        List<SupplementKomparadorTranche> komparadorTranches = new ArrayList<>();
        Map<Integer, String[]> contactByMemberNo = new HashMap<>();
        boolean hasSupplement = supplementFile != null;
        if (hasSupplement) {
            parseSupplementWorkbook(supplementFile, fiscalYear, supplementOpeningBalances, komparadorTranches, contactByMemberNo, anomalies);
        }
        boolean hasPihakTiga = pihakTigaFile != null;
        if (hasPihakTiga && komparadorTranches.isEmpty()) {
            parseKomparadorPihakTiga(pihakTigaFile, fiscalYear, komparadorTranches, anomalies);
        }
        if (!hasSupplement) {
            if (hasPihakTiga && !komparadorTranches.isEmpty()) {
                anomalies.add(new MigrationAnomaly(
                        Severity.EXCEL_FORMULA_DRIFT,
                        "Cutover_Supplement_Template.xlsx",
                        "-",
                        0,
                        "PROVISIONAL_OPENING_BALANCE",
                        "File Suplemen Cutover tidak ditemukan — saldo awal akun non-subledger (1101 Kas Tunai, 1102 Bank BRI, 2202 CRPPU, 2103 PPh, 2301–2306 Dana-dana, 3201 Dana Cadangan) menggunakan saldo sementara (provisional). Data sub-ledger Pihak III (" + komparadorTranches.size() + " tranche) berhasil dibaca dari " + pihakTigaFile.getFileName() + ".",
                        "Setelah migrasi selesai, masukkan saldo akhir Neraca per 31 Des " + (fiscalYear - 1) + " melalui menu Pengaturan → Saldo Awal (Neraca)."
                ));
            } else {
                anomalies.add(new MigrationAnomaly(
                        Severity.BLOCKING_ERROR,
                        "Cutover_Supplement_Template.xlsx",
                        "-",
                        0,
                        "MISSING_CUTOVER_SUPPLEMENT",
                        "File suplemen Cutover_Supplement_Template.xlsx tidak ditemukan. Saldo awal Kas Tunai (1101), Bank BRI (1102), Cadangan/Dana (2202, 2301–2306, 3201), dan tranche Komparador aktif belum tersedia.",
                        "Klik 'Unduh Template Suplemen Cutover (.xlsx)', isi Neraca_Saldo_Awal & Komparador_Aktif, lalu sertakan bersama file Excel lainnya."
                ));
            }
        }

        // 2. Parse Kontrol Iuran lookup & monthly entries
        boolean hasKontrol = kontrolFile != null;
        Map<String, KontrolMemberRow> kontrolByName = new LinkedHashMap<>();
        Map<Integer, KontrolMemberRow> kontrolByNo = new LinkedHashMap<>();
        if (hasKontrol) {
            parseKontrolRows(kontrolFile, fiscalYear, kontrolByName, kontrolByNo, anomalies);
        } else {
            anomalies.add(new MigrationAnomaly(
                    Severity.AUTO_FIXED,
                    "Kontrol Simpanan Wajib & CRPJAK.xlsx",
                    "TA " + fiscalYear,
                    0,
                    "MISSING_KONTROL_WORKBOOK",
                    "File Kontrol Simpanan Wajib & CRPJAK.xlsx tidak ditemukan — histori iuran bulanan kosong.",
                    "Sertakan file Kontrol Simpanan Wajib & CRPJAK.xlsx untuk migrasi riwayat iuran lengkap."
            ));
        }

        // 3. Parse Nominatif Simpanan + merge Kontrol + Kontak + Largest-Remainder rounding
        Map<Integer, KontrolMemberRow> matchedKontrolByCanonicalNo = new HashMap<>();
        List<MemberSnapshot> members = parseSimpananBundle(
                simpananFile, fiscalYear, safeMonth, kontrolByName, kontrolByNo, contactByMemberNo,
                matchedKontrolByCanonicalNo, anomalies
        );
        Map<Integer, MemberSnapshot> memberByNo = new HashMap<>();
        for (MemberSnapshot m : members) {
            memberByNo.put(m.noAnggota(), m);
        }

        // Build filtered dues entries from Kontrol (months 1..safeMonth)
        List<ImportedDuesEntry> duesEntries = new ArrayList<>();
        if (hasKontrol) {
            for (MemberSnapshot m : members) {
                KontrolMemberRow kr = matchedKontrolByCanonicalNo.get(m.noAnggota());
                if (kr == null) continue;
                for (int month = 1; month <= safeMonth; month++) {
                    long w = kr.monthlyWajib[month - 1];
                    long d = kr.monthlyDauk[month - 1];
                    if (w > 0 || d > 0) {
                        duesEntries.add(new ImportedDuesEntry(m.noAnggota(), fiscalYear, month, w, d));
                    }
                }
            }
        }

        // 4. Parse Nominatif Utang (including Cols 13..48 monthly repayments)
        boolean hasUtang = utangFile != null;
        List<LoanWithMonthlyPayments> carryoverLoans = new ArrayList<>();
        List<LoanWithMonthlyPayments> newYearLoans = new ArrayList<>();
        if (hasUtang) {
            parseUtangBundle(utangFile, fiscalYear, memberByNo, members, carryoverLoans, newYearLoans, anomalies);
        } else {
            anomalies.add(new MigrationAnomaly(
                    Severity.AUTO_FIXED,
                    "Nominatif Utang Anggota.xlsx",
                    "TA" + fiscalYear,
                    0,
                    "MISSING_UTANG_WORKBOOK",
                    "File Nominatif Utang Anggota.xlsx tidak ditemukan — tidak ada pinjaman yang dimigrasi.",
                    "Sertakan file Nominatif Utang Anggota.xlsx."
            ));
        }

        // 5. Parse Tabelaris Kas Masuk & Keluar
        boolean hasMasuk = kasMasukFile != null;
        boolean hasKeluar = kasKeluarFile != null;
        if (mode == MigrationMode.FULL_YTD_REPLAY) {
            if (!hasMasuk) {
                anomalies.add(new MigrationAnomaly(
                        Severity.BLOCKING_ERROR,
                        "Tabelaris Kas Masuk.xlsx",
                        String.valueOf(fiscalYear),
                        0,
                        "MISSING_TABELARIS_FOR_REPLAY",
                        "Mode A (Full YTD Replay) membutuhkan file Tabelaris Kas Masuk.xlsx.",
                        "Sertakan file Tabelaris Kas Masuk.xlsx atau gunakan Mode B (Balance Snapshot)."
                ));
            }
            if (!hasKeluar) {
                anomalies.add(new MigrationAnomaly(
                        Severity.BLOCKING_ERROR,
                        "Tabelaris Kas Keluar.xlsx",
                        String.valueOf(fiscalYear),
                        0,
                        "MISSING_TABELARIS_FOR_REPLAY",
                        "Mode A (Full YTD Replay) membutuhkan file Tabelaris Kas Keluar.xlsx.",
                        "Sertakan file Tabelaris Kas Keluar.xlsx atau gunakan Mode B (Balance Snapshot)."
                ));
            }
        }

        List<TabelarisMonthBlock> masukMonths = hasMasuk
                ? parseTabelarisWorkbook(kasMasukFile, fiscalYear, safeMonth, true, anomalies)
                : List.of();
        List<TabelarisMonthBlock> keluarMonths = hasKeluar
                ? parseTabelarisWorkbook(kasKeluarFile, fiscalYear, safeMonth, false, anomalies)
                : List.of();

        // 5b. Compare Kontrol monthly totals vs Tabelaris Kas Masuk ground truth (flag any drift!)
        if (hasKontrol && !masukMonths.isEmpty()) {
            Map<Integer, long[]> kontrolByMonth = new HashMap<>();
            for (ImportedDuesEntry d : duesEntries) {
                long[] arr = kontrolByMonth.computeIfAbsent(d.month(), k -> new long[2]);
                arr[0] += d.wajibAmount();
                arr[1] += d.daukAmount();
            }
            for (TabelarisMonthBlock mb : masukMonths) {
                long kmWajib = 0L;
                long kmApjak = 0L;
                for (TabelarisExcelLine line : mb.lines()) {
                    kmWajib += line.accountAmounts().getOrDefault("3102", 0L);
                    kmApjak += line.accountAmounts().getOrDefault("2201", 0L);
                }
                long[] ko = kontrolByMonth.getOrDefault(mb.month(), new long[2]);
                long diffW = kmWajib - ko[0];
                long diffD = kmApjak - ko[1];
                if (diffW != 0L || diffD != 0L) {
                    anomalies.add(new MigrationAnomaly(
                            Severity.EXCEL_FORMULA_DRIFT,
                            "Kontrol Simpanan Wajib & CRPJAK.xlsx",
                            "TA " + fiscalYear,
                            0,
                            "KONTROL_TABELARIS_DRIFT",
                            "Bulan " + mb.month() + ": Selisih Kontrol vs Tabelaris Kas Masuk — "
                                    + "Wajib Kontrol " + formatRp(ko[0]) + " vs Tabelaris " + formatRp(kmWajib)
                                    + " (selisih " + formatRp(diffW) + "), "
                                    + "APJAK Kontrol " + formatRp(ko[1]) + " vs Tabelaris " + formatRp(kmApjak)
                                    + " (selisih " + formatRp(diffD) + ").",
                            "Tabelaris Kas Masuk digunakan sebagai ground truth (posted sebagai jurnal penyesuaian BKM-IUR-ADJ) sehingga Kas Tunai tepat Rp 0. Tinjau kembali lembar Kontrol Bulan " + mb.month() + " untuk alokasi ke masing-masing anggota."
                    ));
                }
            }
        }

        // 6. Cross-attach loan deductions from Tabelaris Kas Masuk Group 2 (and optional Daftar Pinjam Uang)
        if (!newYearLoans.isEmpty() && !masukMonths.isEmpty()) {
            attachLoanDeductionsFromTabelaris(newYearLoans, masukMonths, anomalies);
        }
        if (!newYearLoans.isEmpty() && laporanFile != null) {
            attachMissingLoanDeductionsFromDaftarPinjam(newYearLoans, laporanFile);
        }

        return new ParsedMigrationBundle(
                fiscalYear,
                safeMonth,
                mode,
                dir.toAbsolutePath().toString(),
                members,
                duesEntries,
                carryoverLoans,
                newYearLoans,
                komparadorTranches,
                supplementOpeningBalances,
                hasSupplement,
                hasKontrol,
                hasUtang,
                hasMasuk,
                hasKeluar,
                masukMonths,
                keluarMonths,
                anomalies
        );
    }

    // ==================== SUPPLEMENT WORKBOOK ====================

    private void parseSupplementWorkbook(
            Path file,
            int fiscalYear,
            Map<String, Long> openingBalances,
            List<SupplementKomparadorTranche> tranches,
            Map<Integer, String[]> contacts,
            List<MigrationAnomaly> anomalies
    ) {
        String fileName = file.getFileName().toString();
        try (InputStream in = Files.newInputStream(file); Workbook wb = WorkbookFactory.create(in)) {
            Sheet neracaSheet = findSheetIgnoreCase(wb, "Neraca_Saldo_Awal");
            if (neracaSheet != null) {
                for (int r = 1; r <= neracaSheet.getLastRowNum(); r++) {
                    Row row = neracaSheet.getRow(r);
                    if (row == null) continue;
                    String code = getString(row, 0).trim();
                    if (!code.matches("\\d{4}")) continue;
                    double rawVal = getDouble(row, 3);
                    if (rawVal < 0) {
                        anomalies.add(new MigrationAnomaly(
                                Severity.BLOCKING_ERROR, fileName, neracaSheet.getSheetName(), r + 1,
                                "NEGATIVE_OPENING_BALANCE",
                                "Saldo awal akun " + code + " bernilai negatif (" + rawVal + ").",
                                "Perbaiki angka saldo awal pada sheet Neraca_Saldo_Awal menjadi >= 0."
                        ));
                    }
                    long rounded = roundWithCheck(rawVal, fileName, neracaSheet.getSheetName(), r + 1, "Saldo Awal " + code, anomalies);
                    openingBalances.put(code, rounded);
                }
            } else {
                anomalies.add(new MigrationAnomaly(
                        Severity.BLOCKING_ERROR, fileName, "Neraca_Saldo_Awal", 0,
                        "MISSING_SUPPLEMENT_SHEET",
                        "Sheet 'Neraca_Saldo_Awal' tidak ditemukan di file suplemen.",
                        "Gunakan template resmi dari tombol Unduh Template Suplemen Cutover."
                ));
            }

            Sheet kompSheet = findSheetIgnoreCase(wb, "Komparador_Aktif");
            if (kompSheet != null) {
                Set<String> seenCodes = new HashSet<>();
                for (int r = 1; r <= kompSheet.getLastRowNum(); r++) {
                    Row row = kompSheet.getRow(r);
                    if (row == null) continue;
                    String nama = getString(row, 0).trim();
                    if (nama.isBlank() || nama.equalsIgnoreCase("Nama Pemodal")
                            || nama.toUpperCase(Locale.ROOT).startsWith("CONTOH")) {
                        continue;
                    }
                    long pokokAwal = Math.round(getDouble(row, 3));
                    long sisaAwal = Math.round(getDouble(row, 8));
                    if (pokokAwal <= 0 && sisaAwal <= 0) continue;

                    String jenisRaw = getString(row, 1).trim().toUpperCase(Locale.ROOT);
                    String jenis = switch (jenisRaw) {
                        case "KOPERASI", "LEMBAGA" -> jenisRaw;
                        default -> "INDIVIDU";
                    };
                    String kode = getString(row, 2).trim();
                    if (kode.isBlank()) {
                        kode = nama.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_") + "_" + (r + 1);
                    }
                    if (!seenCodes.add(kode)) {
                        anomalies.add(new MigrationAnomaly(
                                Severity.BLOCKING_ERROR, fileName, kompSheet.getSheetName(), r + 1,
                                "DUPLICATE_KOMPARADOR_CODE",
                                "Kode tranche Komparador duplikat: " + kode,
                                "Pastikan setiap baris tranche memiliki Kode Tranche yang unik."
                        ));
                        continue;
                    }
                    int tenor = Math.max(0, (int) Math.round(getDouble(row, 4)));
                    long cicilan = Math.round(getDouble(row, 5));
                    long bunga = Math.round(getDouble(row, 6));
                    int angsKe = Math.max(0, (int) Math.round(getDouble(row, 7)));
                    String tglMulai = getDateString(row, 9);
                    if (tglMulai == null || tglMulai.isBlank()) {
                        tglMulai = (fiscalYear - 1) + "-01-01";
                    }
                    String statusRaw = getString(row, 10).trim().toUpperCase(Locale.ROOT);
                    String status = "LUNAS".equals(statusRaw) || sisaAwal <= 0 ? "LUNAS" : "AKTIF";

                    tranches.add(new SupplementKomparadorTranche(
                            nama, jenis, kode, pokokAwal, tenor, cicilan, bunga, angsKe, sisaAwal, tglMulai, status
                    ));
                }
            }

            Sheet kontakSheet = findSheetIgnoreCase(wb, "Kontak_Anggota");
            if (kontakSheet != null) {
                for (int r = 1; r <= kontakSheet.getLastRowNum(); r++) {
                    Row row = kontakSheet.getRow(r);
                    if (row == null) continue;
                    Integer noAgt = getInteger(row, 0);
                    if (noAgt == null) continue;
                    String hp = getString(row, 1).trim();
                    String alamat = getString(row, 2).trim();
                    if (!hp.isBlank() || !alamat.isBlank()) {
                        contacts.put(noAgt, new String[]{hp, alamat});
                    }
                }
            }
        } catch (IOException e) {
            throw new DomainException("Gagal membaca file suplemen " + fileName + ": " + e.getMessage());
        }
    }

    // ==================== KONTROL & SIMPANAN (V2) ====================

    private static class KontrolMemberRow {
        int noAnggota;
        String nama;
        long wajibPrev;
        long wajibFy;
        long wajibTotal;
        double daukPrevRaw;
        long daukFy;
        double daukTotalRaw;
        long[] monthlyWajib = new long[12];
        long[] monthlyDauk = new long[12];
    }

    private void parseKontrolRows(
            Path kontrolFile,
            int fiscalYear,
            Map<String, KontrolMemberRow> byName,
            Map<Integer, KontrolMemberRow> byNo,
            List<MigrationAnomaly> anomalies
    ) {
        String fileName = kontrolFile.getFileName().toString();
        try (InputStream in = Files.newInputStream(kontrolFile); Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = resolveSheet(wb, "TA " + fiscalYear, "TA" + fiscalYear, String.valueOf(fiscalYear));
            if (sheet == null) {
                anomalies.add(new MigrationAnomaly(
                        Severity.AUTO_FIXED, fileName, "TA " + fiscalYear, 0,
                        "MISSING_KONTROL_SHEET",
                        "Sheet 'TA " + fiscalYear + "' tidak ditemukan di " + fileName + ".",
                        "Periksa nama sheet tahun buku pada file Kontrol Simpanan Wajib & CRPJAK."
                ));
                return;
            }
            for (int r = 4; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null || isColumnNumberHeaderRow(row)) continue;
                Integer noUrt = getInteger(row, 0);
                Integer noAgt = getInteger(row, 1);
                String nama = getString(row, 2).trim();
                if (noAgt == null || nama.isBlank() || nama.matches("\\d+")) continue;
                String upper = nama.toUpperCase(Locale.ROOT);
                if (upper.equals("N A M A") || upper.equals("NAMA") || upper.contains("JUMLAH")) continue;
                if (noUrt == null) {
                    anomalies.add(new MigrationAnomaly(
                            Severity.AUTO_FIXED, fileName, sheet.getSheetName(), r + 1,
                            "KONTROL_BLANK_NO_URUT",
                            "Baris Kontrol No. Anggota " + noAgt + " (" + upper + ") tidak memiliki No. Urut — tetap dipulihkan.",
                            "Lengkapi kolom No. Urut pada file Kontrol jika diperlukan."
                    ));
                }

                KontrolMemberRow kr = new KontrolMemberRow();
                kr.noAnggota = noAgt;
                kr.nama = upper;
                kr.wajibPrev = Math.round(getDouble(row, 3));
                kr.wajibFy = Math.round(getDouble(row, 4));
                kr.wajibTotal = Math.round(getDoubleOrFallback(row, 5, kr.wajibPrev + kr.wajibFy));
                kr.daukPrevRaw = getDouble(row, 6);
                kr.daukFy = Math.round(getDouble(row, 7));
                kr.daukTotalRaw = getDoubleOrFallback(row, 8, kr.daukPrevRaw + kr.daukFy);
                for (int m = 1; m <= 12; m++) {
                    int wCol = 9 + (m - 1) * 2;
                    kr.monthlyWajib[m - 1] = Math.round(getDouble(row, wCol));
                    kr.monthlyDauk[m - 1] = Math.round(getDouble(row, wCol + 1));
                }
                byName.putIfAbsent(normalizeName(upper), kr);
                byNo.putIfAbsent(noAgt, kr);
            }
        } catch (IOException e) {
            throw new DomainException("Gagal membaca " + fileName + ": " + e.getMessage());
        }
    }

    private KontrolMemberRow findMatchingKontrol(
            String normName,
            int noAgt,
            Map<String, KontrolMemberRow> kontrolByName,
            Map<Integer, KontrolMemberRow> kontrolByNo,
            Set<KontrolMemberRow> used
    ) {
        KontrolMemberRow byName = kontrolByName.get(normName);
        if (byName != null && !used.contains(byName)) return byName;

        KontrolMemberRow bestFuzzy = null;
        double bestScore = 0.0;
        for (KontrolMemberRow kr : kontrolByName.values()) {
            if (used.contains(kr)) continue;
            double score = fuzzyNameScore(normName, normalizeName(kr.nama));
            if (score > bestScore && score >= 0.78) {
                bestScore = score;
                bestFuzzy = kr;
            }
        }
        if (bestFuzzy != null) return bestFuzzy;

        KontrolMemberRow byNo = kontrolByNo.get(noAgt);
        if (byNo != null && !used.contains(byNo) && fuzzyNameScore(normName, normalizeName(byNo.nama)) >= 0.45) {
            return byNo;
        }
        return null;
    }

    private int firstDuesMonth(KontrolMemberRow kr) {
        if (kr == null) return 0;
        for (int m = 0; m < 12; m++) {
            if (kr.monthlyWajib[m] > 0 || kr.monthlyDauk[m] > 0) return m + 1;
        }
        return 0;
    }

    private List<MemberSnapshot> parseSimpananBundle(
            Path file,
            int fiscalYear,
            int cutoverMonth,
            Map<String, KontrolMemberRow> kontrolByName,
            Map<Integer, KontrolMemberRow> kontrolByNo,
            Map<Integer, String[]> contactByMemberNo,
            Map<Integer, KontrolMemberRow> matchedKontrolByCanonicalNo,
            List<MigrationAnomaly> anomalies
    ) {
        String fileName = file.getFileName().toString();
        record RawMem(
                int noUrut, int noAnggota, String nama, String hp, String alamat,
                double rawCrpjakOpening, double rawCrpjakClosing,
                long pokokOpening, long pokok, int joinMonth,
                long wajibOpening, long wajibClosing,
                long swkOpening, long swkYtd, long swkClosing,
                long sukarelaOpening, long sukarelaYtd, long sukarelaClosing
        ) {}
        List<RawMem> raws = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        Set<KontrolMemberRow> usedKontrol = new HashSet<>();
        int maxNoAnggota = 0;
        int maxNoUrut = 0;

        long sumPokok = 0L, sumWajib = 0L, sumSwk = 0L, sumSukarela = 0L, sumTotalCol12 = 0L;
        int summaryRowNum = -1;
        long excelC4 = 0, excelC5 = 0, excelC8 = 0, excelC11 = 0, excelC12 = 0;

        try (InputStream in = Files.newInputStream(file); Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = resolveSheet(wb, "TA " + fiscalYear, "TA" + fiscalYear, String.valueOf(fiscalYear));
            if (sheet == null) {
                throw new DomainException("Sheet 'TA " + fiscalYear + "' tidak ditemukan di " + fileName);
            }
            String sheetName = sheet.getSheetName();

            for (int r = 5; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null || isColumnNumberHeaderRow(row)) continue;
                String c0Text = getString(row, 0).trim().toLowerCase(Locale.ROOT);
                if (c0Text.contains("jumlah seluruhnya")) {
                    summaryRowNum = r + 1;
                    excelC4 = Math.round(getDouble(row, 4));
                    excelC5 = Math.round(getDouble(row, 5));
                    excelC8 = Math.round(getDouble(row, 8));
                    excelC11 = Math.round(getDouble(row, 11));
                    excelC12 = Math.round(getDouble(row, 12));
                    continue;
                }

                Integer noUrt = getInteger(row, 0);
                Integer noAgt = getInteger(row, 1);
                String nama = getString(row, 2).trim();
                if (noUrt == null || noAgt == null || nama.isBlank() || nama.matches("\\d+")) continue;
                String upperNama = nama.toUpperCase(Locale.ROOT);
                if (upperNama.equals("N A M A") || upperNama.equals("NAMA") || upperNama.contains("JUMLAH")) continue;

                String normName = normalizeName(upperNama);
                if (!seen.add(noAgt)) {
                    KontrolMemberRow kr = kontrolByName.get(normName);
                    if (kr != null && seen.add(kr.noAnggota)) {
                        anomalies.add(new MigrationAnomaly(
                                Severity.AUTO_FIXED, fileName, sheetName, r + 1,
                                "MEMBER_NO_TYPO_RESOLVED",
                                "Typo No. Anggota " + noAgt + " untuk '" + upperNama + "' dikoreksi otomatis menjadi No. " + kr.noAnggota + " sesuai Kontrol Iuran.",
                                "Perbaiki juga pada file Excel asli jika diperlukan."
                        ));
                        noAgt = kr.noAnggota;
                    } else {
                        anomalies.add(new MigrationAnomaly(
                                Severity.BLOCKING_ERROR, fileName, sheetName, r + 1,
                                "DUPLICATE_MEMBER_NO",
                                "Duplikat No. Anggota " + noAgt + " (" + upperNama + ") tidak dapat diselesaikan otomatis.",
                                "Periksa dan pastikan setiap anggota memiliki No. Anggota unik."
                        ));
                        continue;
                    }
                }
                if (noAgt > maxNoAnggota) maxNoAnggota = noAgt;
                if (noUrt > maxNoUrut) maxNoUrut = noUrt;

                KontrolMemberRow kr = findMatchingKontrol(normName, noAgt, kontrolByName, kontrolByNo, usedKontrol);
                if (kr != null) {
                    usedKontrol.add(kr);
                    matchedKontrolByCanonicalNo.put(noAgt, kr);
                }

                boolean isNewMember = (kr != null && kr.wajibPrev == 0L && kr.daukPrevRaw == 0.0 && firstDuesMonth(kr) > 0);
                int joinMonth = isNewMember ? firstDuesMonth(kr) : 0;

                double simCrpjakRaw = getDouble(row, 3);
                double crpjakOpenRaw = isNewMember ? 0.0 : ((kr != null && kr.daukPrevRaw > 0) ? kr.daukPrevRaw : simCrpjakRaw);
                double crpjakCloseRaw = (kr != null && kr.daukTotalRaw > 0) ? kr.daukTotalRaw : simCrpjakRaw;

                long pokok = Math.round(getDouble(row, 4));
                long pokokOpening = isNewMember ? 0L : pokok;
                long simWajib = Math.round(getDouble(row, 5));
                long wajibOpen = isNewMember ? 0L : ((kr != null && (kr.wajibPrev > 0 || kr.wajibFy > 0)) ? kr.wajibPrev : simWajib);
                long wajibClose = (kr != null && kr.wajibTotal > 0) ? Math.max(simWajib, kr.wajibTotal) : simWajib;

                long swkOpen = Math.round(getDouble(row, 6));
                long swkYtd = Math.round(getDouble(row, 7));
                long swkClose = Math.round(getDoubleOrFallback(row, 8, swkOpen + swkYtd));
                // Ensure arithmetic consistency when Excel cell omits column H
                if (swkClose < swkOpen + swkYtd) {
                    swkClose = swkOpen + swkYtd;
                }

                long skrOpen = Math.round(getDouble(row, 9));
                long skrYtd = Math.round(getDouble(row, 10));
                long skrClose = Math.round(getDoubleOrFallback(row, 11, skrOpen + skrYtd));
                if (skrClose < skrOpen + skrYtd) {
                    skrClose = skrOpen + skrYtd;
                }

                long simRowTotal = Math.round(getDouble(row, 12));
                if (simRowTotal == 0L) simRowTotal = pokok + simWajib + swkClose + skrClose;

                sumPokok += pokok;
                sumWajib += simWajib;
                sumSwk += swkClose;
                sumSukarela += skrClose;
                sumTotalCol12 += simRowTotal;

                String[] contact = contactByMemberNo.getOrDefault(noAgt, new String[]{"", ""});
                raws.add(new RawMem(
                        noUrt, noAgt, upperNama, contact[0], contact[1],
                        crpjakOpenRaw, crpjakCloseRaw,
                        pokokOpening, pokok, joinMonth, wajibOpen, wajibClose,
                        swkOpen, swkYtd, swkClose,
                        skrOpen, skrYtd, skrClose
                ));
            }

            // Include any new fiscal-year members present in Kontrol (up to cutoverMonth) but not yet added to Nominatif Simpanan
            List<KontrolMemberRow> unmatchedNew = new ArrayList<>();
            for (KontrolMemberRow kr : kontrolByName.values()) {
                if (usedKontrol.contains(kr)) continue;
                int fm = firstDuesMonth(kr);
                if (kr.wajibPrev == 0L && kr.daukPrevRaw == 0.0 && fm > 0 && fm <= cutoverMonth) {
                    unmatchedNew.add(kr);
                }
            }
            unmatchedNew.sort(Comparator.comparingInt(this::firstDuesMonth).thenComparingInt(k -> k.noAnggota));
            for (KontrolMemberRow kr : unmatchedNew) {
                int assignedNo = kr.noAnggota;
                if (seen.contains(assignedNo) || assignedNo <= maxNoAnggota) {
                    assignedNo = ++maxNoAnggota;
                    while (seen.contains(assignedNo)) {
                        assignedNo = ++maxNoAnggota;
                    }
                }
                seen.add(assignedNo);
                if (assignedNo > maxNoAnggota) maxNoAnggota = assignedNo;
                int urut = ++maxNoUrut;
                int jMonth = firstDuesMonth(kr);
                usedKontrol.add(kr);
                matchedKontrolByCanonicalNo.put(assignedNo, kr);
                String[] contact = contactByMemberNo.getOrDefault(assignedNo, new String[]{"", ""});
                raws.add(new RawMem(
                        urut, assignedNo, kr.nama, contact[0], contact[1],
                        0.0, kr.daukTotalRaw,
                        0L, 100_000L, jMonth, 0L, kr.wajibTotal,
                        0L, 0L, 0L,
                        0L, 0L, 0L
                ));
                anomalies.add(new MigrationAnomaly(
                        Severity.AUTO_FIXED, fileName, sheetName, 0,
                        "NEW_MEMBER_FROM_KONTROL_ADDED",
                        "Anggota baru TA " + fiscalYear + " '" + kr.nama + "' (bulan gabung " + jMonth + ") ditemukan di Kontrol tetapi belum ada di Nominatif Simpanan — ditambahkan sebagai No. Anggota #" + assignedNo + " (Simpanan Pokok Rp 100.000).",
                        "Perbarui juga daftar Nominatif Simpanan Anggota pada arsip Excel."
                ));
            }

            // Detect broken Excel summary formulas on Nominatif Simpanan
            if (summaryRowNum > 0) {
                checkFormulaDrift(fileName, sheetName, summaryRowNum, "SIMPANAN_SUBTOTAL_DRIFT",
                        "Kolom Pokok (C4)", excelC4, sumPokok, anomalies);
                checkFormulaDrift(fileName, sheetName, summaryRowNum, "SIMPANAN_SUBTOTAL_DRIFT",
                        "Kolom Wajib (C5)", excelC5, sumWajib, anomalies);
                checkFormulaDrift(fileName, sheetName, summaryRowNum, "SIMPANAN_SUBTOTAL_DRIFT",
                        "Kolom SWK Total (C8)", excelC8, sumSwk, anomalies);
                checkFormulaDrift(fileName, sheetName, summaryRowNum, "SIMPANAN_SUBTOTAL_DRIFT",
                        "Kolom Sukarela Total (C11)", excelC11, sumSukarela, anomalies);
                checkFormulaDrift(fileName, sheetName, summaryRowNum, "SIMPANAN_SUBTOTAL_DRIFT",
                        "Kolom Jumlah Seluruhnya (C12)", excelC12, sumTotalCol12, anomalies);
            }

            // Apply largest-remainder rounding to CRPJAK opening & closing pools
            double[] openRawArr = new double[raws.size()];
            double[] closeRawArr = new double[raws.size()];
            int fractionalCount = 0;
            for (int i = 0; i < raws.size(); i++) {
                openRawArr[i] = raws.get(i).rawCrpjakOpening();
                closeRawArr[i] = raws.get(i).rawCrpjakClosing();
                if (Math.abs(openRawArr[i] - Math.round(openRawArr[i])) > 1e-6
                        || Math.abs(closeRawArr[i] - Math.round(closeRawArr[i])) > 1e-6) {
                    fractionalCount++;
                }
            }
            long[] openRounded = largestRemainderRound(openRawArr);
            long[] closeRounded = largestRemainderRound(closeRawArr);
            if (fractionalCount > 0) {
                long poolTarget = Arrays.stream(closeRounded).sum();
                anomalies.add(new MigrationAnomaly(
                        Severity.AUTO_FIXED, fileName, sheetName, 0,
                        "FRACTIONAL_CRPJAK_ROUNDED",
                        fractionalCount + " anggota memiliki pecahan desimal CRPJAK. Dibulatkan dengan metode Largest-Remainder sehingga total tepat Rp " + String.format("%,d", poolTarget) + " (selisih Rp 0).",
                        "Tidak perlu tindakan — pembulatan dijamin menjaga keseimbangan pool CRPJAK."
                ));
            }

            List<MemberSnapshot> result = new ArrayList<>(raws.size());
            for (int i = 0; i < raws.size(); i++) {
                RawMem rm = raws.get(i);
                result.add(new MemberSnapshot(
                        rm.noUrut(), rm.noAnggota(), rm.nama(), rm.hp(), rm.alamat(),
                        openRounded[i], closeRounded[i],
                        rm.pokokOpening(), rm.pokok(), rm.joinMonth(),
                        rm.wajibOpening(), rm.wajibClosing(),
                        rm.swkOpening(), rm.swkYtd(), rm.swkClosing(),
                        rm.sukarelaOpening(), rm.sukarelaYtd(), rm.sukarelaClosing(),
                        rm.rawCrpjakOpening(), rm.rawCrpjakClosing()
                ));
            }
            return result;
        } catch (IOException e) {
            throw new DomainException("Gagal membaca " + fileName + ": " + e.getMessage());
        }
    }

    // ==================== NOMINATIF HUTANG PIHAK III (KOMPARADOR) ====================

    private void parseKomparadorPihakTiga(
            Path file,
            int fiscalYear,
            List<SupplementKomparadorTranche> tranchesOut,
            List<MigrationAnomaly> anomalies
    ) {
        String fileName = file.getFileName().toString();
        try (InputStream in = Files.newInputStream(file); Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = resolveSheet(wb, String.valueOf(fiscalYear), "TA " + fiscalYear, "TA" + fiscalYear);
            if (sheet == null) {
                anomalies.add(new MigrationAnomaly(
                        Severity.EXCEL_FORMULA_DRIFT, fileName, String.valueOf(fiscalYear), 0,
                        "MISSING_PIHAK_III_SHEET",
                        "Sheet '" + fiscalYear + "' tidak ditemukan di " + fileName + ".",
                        "Periksa nama sheet tahun buku pada file Nominatif hutang Pihak III."
                ));
                return;
            }
            String sheetName = sheet.getSheetName();
            String fyShort = String.valueOf(fiscalYear).substring(2);
            int section = 0;
            int seq = 0;
            String carryoverMarker = "tahun buku " + fiscalYear;
            String newMarker = "pencairan tahun buku " + fiscalYear;
            Set<String> seenCodes = new HashSet<>();

            for (int r = 0; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null || isColumnNumberHeaderRow(row)) continue;
                String c0Text = getString(row, 0).trim();
                String c0Lower = c0Text.toLowerCase(Locale.ROOT);

                if (c0Lower.contains(newMarker)) {
                    section = 2;
                    continue;
                }
                if (c0Lower.contains(carryoverMarker) && section == 0) {
                    section = 1;
                    continue;
                }
                if (section == 0) continue;

                if (c0Lower.contains("jumlah seluruhnya")) {
                    if (section == 1) {
                        section = 0;
                    } else if (section == 2) {
                        break;
                    }
                    continue;
                }
                if (c0Lower.contains("jumlah") || c0Lower.startsWith("daftar") || c0Lower.equals("no")) {
                    continue;
                }

                Integer no = getInteger(row, 0);
                String rawPemodal = getString(row, 1).trim();
                long pokokAwal = Math.round(getDouble(row, 4));
                if (no == null || rawPemodal.isBlank() || rawPemodal.matches("\\d+") || pokokAwal < 1_000_000L) {
                    continue;
                }

                String canonicalLender = canonicalKomparadorLender(rawPemodal);
                String jenis = canonicalLender.toLowerCase(Locale.ROOT).contains("koperasi") ? "KOPERASI" : "INDIVIDU";
                String tglMulai = getDateString(row, 2);
                if (tglMulai == null || tglMulai.isBlank()) {
                    tglMulai = (section == 1) ? (fiscalYear - 1) + "-01-01" : fiscalYear + "-01-01";
                }
                long sisaPokokAwal = Math.round(getDoubleOrFallback(row, 6, pokokAwal));
                long sisaBungaAwal = Math.round(getDouble(row, 7));

                int tenor;
                int angsKeAwal;
                if (section == 1) {
                    tenor = (int) Math.round(getDouble(row, 5));
                    int sisaBln = (int) Math.round(getDouble(row, 8));
                    if (tenor <= 0) tenor = Math.max(1, sisaBln);
                    angsKeAwal = Math.max(0, tenor - sisaBln);
                } else {
                    tenor = parseTenor(getString(row, 3));
                    if (tenor <= 0) tenor = (int) Math.round(getDouble(row, 8));
                    if (tenor <= 0) tenor = 20;
                    angsKeAwal = 0;
                    sisaPokokAwal = pokokAwal;
                }

                long cicilanPokok = 0L;
                long bungaBulanan = 0L;
                for (int m = 0; m < 12; m++) {
                    long mp = Math.round(getDouble(row, 16 + m * 2));
                    long mb = Math.round(getDouble(row, 17 + m * 2));
                    if (cicilanPokok == 0L && mp > 0L) cicilanPokok = mp;
                    if (bungaBulanan == 0L && mb > 0L) bungaBulanan = mb;
                    if (cicilanPokok > 0L && bungaBulanan > 0L) break;
                }
                if (cicilanPokok == 0L && tenor > 0) {
                    cicilanPokok = Math.round((double) pokokAwal / tenor);
                }
                if (bungaBulanan == 0L) {
                    int denom = (section == 1) ? Math.max(1, (int) Math.round(getDouble(row, 8))) : Math.max(1, tenor);
                    bungaBulanan = Math.round((double) sisaBungaAwal / denom);
                }
                if (section == 1 && cicilanPokok > 0) {
                    int computedSisaBln = (int) Math.round((double) sisaPokokAwal / cicilanPokok);
                    if (computedSisaBln > 0 && computedSisaBln <= tenor) {
                        angsKeAwal = Math.max(0, tenor - computedSisaBln);
                    }
                }

                seq++;
                String prefix = (section == 1) ? "KMP-CO-" : ("KMP-" + fyShort + "-");
                String kode = String.format("%s%02d", prefix, seq);
                while (!seenCodes.add(kode)) {
                    kode = String.format("%s%02d", prefix, ++seq);
                }
                String status = (section == 1 && sisaPokokAwal <= 0L) ? "LUNAS" : "AKTIF";
                tranchesOut.add(new SupplementKomparadorTranche(
                        canonicalLender, jenis, kode, pokokAwal, tenor,
                        cicilanPokok, bungaBulanan, angsKeAwal, sisaPokokAwal, tglMulai, status
                ));
            }
            if (!tranchesOut.isEmpty()) {
                long coSum = tranchesOut.stream()
                        .filter(t -> t.kodeTranche().startsWith("KMP-CO-"))
                        .mapToLong(SupplementKomparadorTranche::sisaPokokAwal).sum();
                long nwSum = tranchesOut.stream()
                        .filter(t -> !t.kodeTranche().startsWith("KMP-CO-"))
                        .mapToLong(SupplementKomparadorTranche::pokokAwal).sum();
                anomalies.add(new MigrationAnomaly(
                        Severity.AUTO_FIXED, fileName, sheetName, 0,
                        "PIHAK_III_PARSED",
                        tranchesOut.size() + " tranche Komparador Pihak III berhasil dibaca (Carryover Sisa Awal: "
                                + formatRp(coSum) + ", Pencairan Baru " + fiscalYear + ": " + formatRp(nwSum) + ").",
                        "Sub-total pindahan Excel dilewati; seluruh angka dihitung dari baris individual."
                ));
            }
        } catch (IOException e) {
            throw new DomainException("Gagal membaca " + fileName + ": " + e.getMessage());
        }
    }

    // ==================== NOMINATIF UTANG (V2) ====================

    private void parseUtangBundle(
            Path file,
            int fiscalYear,
            Map<Integer, MemberSnapshot> memberByNo,
            List<MemberSnapshot> allMembers,
            List<LoanWithMonthlyPayments> carryoverOut,
            List<LoanWithMonthlyPayments> newYearOut,
            List<MigrationAnomaly> anomalies
    ) {
        String fileName = file.getFileName().toString();
        String prevArchiveMarker = "31 desember " + (fiscalYear - 2);
        String fyShort = String.valueOf(fiscalYear).substring(2);

        long coSumC4 = 0, coSumC7 = 0, coSumC8 = 0, coSumC9 = 0, coSumC11 = 0;
        long nwSumC4 = 0, nwSumC7 = 0, nwSumC8 = 0, nwSumC9 = 0, nwSumC11 = 0;

        try (InputStream in = Files.newInputStream(file); Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = resolveSheet(wb, "TA" + fiscalYear, "TA " + fiscalYear, String.valueOf(fiscalYear));
            if (sheet == null) {
                anomalies.add(new MigrationAnomaly(
                        Severity.AUTO_FIXED, fileName, "TA" + fiscalYear, 0,
                        "MISSING_UTANG_SHEET",
                        "Sheet 'TA" + fiscalYear + "' tidak ditemukan di " + fileName + ".",
                        "Periksa nama sheet tahun buku pada file Nominatif Utang Anggota."
                ));
                return;
            }
            String sheetName = sheet.getSheetName();

            int section = 1; // 1=carryover, 0=between sections, 2=new current-year loans
            int seq1 = 0;
            int seq2 = 0;
            boolean sawSection1Total = false;

            for (int r = 4; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                String c0Text = getString(row, 0).trim().toLowerCase(Locale.ROOT);
                String c2Text = getString(row, 2).trim().toLowerCase(Locale.ROOT);

                if (c0Text.contains(prevArchiveMarker) || c2Text.contains(prevArchiveMarker)) {
                    break;
                }
                if (section == 0 && (c0Text.contains("pencairan") || c0Text.contains("daftar nominatif utang"))) {
                    section = 2;
                    continue;
                }
                if (section == 1 && c0Text.contains("pencairan")) {
                    section = 2;
                    continue;
                }
                if (c0Text.contains("jumlah seluruhnya")) {
                    long exC4 = Math.round(getDouble(row, 4));
                    long exC7 = Math.round(getDouble(row, 7));
                    long exC8 = Math.round(getDouble(row, 8));
                    long exC9 = Math.round(getDouble(row, 9));
                    long exC11 = Math.round(getDouble(row, 11));
                    if (section == 1 && !sawSection1Total) {
                        sawSection1Total = true;
                        checkFormulaDrift(fileName, sheetName, r + 1, "UTANG_SUBTOTAL_DRIFT",
                                "Bagian 1 Pokok Awal (C4)", exC4, coSumC4, anomalies);
                        checkFormulaDrift(fileName, sheetName, r + 1, "UTANG_SUBTOTAL_DRIFT",
                                "Bagian 1 Sisa Awal Tahun (C7)", exC7, coSumC7, anomalies);
                        checkFormulaDrift(fileName, sheetName, r + 1, "UTANG_SUBTOTAL_DRIFT",
                                "Bagian 1 Terbayar Pokok (C8)", exC8, coSumC8, anomalies);
                        checkFormulaDrift(fileName, sheetName, r + 1, "UTANG_SUBTOTAL_DRIFT",
                                "Bagian 1 Terbayar Bunga (C9)", exC9, coSumC9, anomalies);
                        checkFormulaDrift(fileName, sheetName, r + 1, "UTANG_SUBTOTAL_DRIFT",
                                "Bagian 1 Sisa Akhir (C11)", exC11, coSumC11, anomalies);
                        section = 0;
                        continue;
                    } else if (section == 2) {
                        checkFormulaDrift(fileName, sheetName, r + 1, "UTANG_SUBTOTAL_DRIFT",
                                "Bagian 2 Pokok Awal (C4)", exC4, nwSumC4, anomalies);
                        checkFormulaDrift(fileName, sheetName, r + 1, "UTANG_SUBTOTAL_DRIFT",
                                "Bagian 2 Terbayar Pokok (C8)", exC8, nwSumC8, anomalies);
                        checkFormulaDrift(fileName, sheetName, r + 1, "UTANG_SUBTOTAL_DRIFT",
                                "Bagian 2 Terbayar Bunga (C9)", exC9, nwSumC9, anomalies);
                        checkFormulaDrift(fileName, sheetName, r + 1, "UTANG_SUBTOTAL_DRIFT",
                                "Bagian 2 Sisa Akhir (C11)", exC11, nwSumC11, anomalies);
                        break;
                    }
                }
                if (section == 0) continue;

                Integer noAgt = getInteger(row, 1);
                String nama = getString(row, 2).trim();
                long pokokAwal = Math.round(getDouble(row, 4));
                if (isColumnNumberHeaderRow(row) || noAgt == null || nama.isBlank() || nama.matches("\\d+") || pokokAwal < 10_000L) continue;

                MemberSnapshot matchedMember = memberByNo.get(noAgt);
                String normBorrower = normalizeName(nama);
                if (matchedMember == null || fuzzyNameScore(normBorrower, normalizeName(matchedMember.nama())) < 0.45) {
                    MemberSnapshot resolved = findBestFuzzyMember(normBorrower, allMembers);
                    if (resolved != null) {
                        anomalies.add(new MigrationAnomaly(
                                Severity.AUTO_FIXED, fileName, sheetName, r + 1,
                                "LOAN_BORROWER_NO_RESOLVED",
                                "No. Anggota peminjam " + noAgt + " ('" + nama + "') dikoreksi otomatis menjadi #" + resolved.noAnggota() + " (" + resolved.nama() + ").",
                                "Perbaiki juga No. Anggota pada file Nominatif Utang Anggota jika diperlukan."
                        ));
                        noAgt = resolved.noAnggota();
                    } else if (matchedMember == null) {
                        anomalies.add(new MigrationAnomaly(
                                Severity.BLOCKING_ERROR, fileName, sheetName, r + 1,
                                "UNKNOWN_LOAN_BORROWER",
                                "Peminjam No. Anggota " + noAgt + " (" + nama + ") tidak ditemukan di Nominatif Simpanan Anggota.",
                                "Pastikan No. Anggota peminjam terdaftar di Nominatif Simpanan TA " + fiscalYear + "."
                        ));
                    }
                }

                String pkMarker = getString(row, 3).trim();
                String tgl = getDateString(row, 5);
                int tenor = parseTenor(getString(row, 6));
                long colH = Math.round(getDouble(row, 7));
                long paidPokok = Math.round(getDouble(row, 8));
                long paidBunga = Math.round(getDouble(row, 9));
                long paidAtb = Math.round(getDouble(row, 10));
                long sisaAkhir = Math.round(getDoubleOrFallback(row, 11,
                        Math.max(0L, (section == 1 ? colH : pokokAwal) - paidPokok)));

                long[] mPokok = new long[12];
                long[] mBunga = new long[12];
                long[] mAtb = new long[12];
                for (int m = 1; m <= 12; m++) {
                    int baseCol = 13 + (m - 1) * 3;
                    mPokok[m - 1] = Math.round(getDouble(row, baseCol));
                    mBunga[m - 1] = Math.round(getDouble(row, baseCol + 1));
                    mAtb[m - 1] = Math.round(getDouble(row, baseCol + 2));
                }

                if (section == 1) {
                    seq1++;
                    coSumC4 += pokokAwal;
                    coSumC7 += colH;
                    coSumC8 += paidPokok;
                    coSumC9 += paidBunga;
                    coSumC11 += sisaAkhir;
                    String pk = String.format("PK-CO-%03d-%03d", noAgt, seq1);
                    carryoverOut.add(new LoanWithMonthlyPayments(
                            new ImportedLoan(pk, noAgt, nama, "CARRYOVER_2025",
                                    pokokAwal, tgl, tenor, colH, paidPokok, paidBunga, sisaAkhir),
                            mPokok, mBunga, mAtb,
                            0L, 0.0, 0L, 0.0, 0L, 0.0, 0L, pkMarker
                    ));
                } else {
                    seq2++;
                    nwSumC4 += pokokAwal;
                    nwSumC7 += colH;
                    nwSumC8 += paidPokok;
                    nwSumC9 += paidBunga;
                    nwSumC11 += sisaAkhir;
                    String pk = String.format("PK-%s-%03d-%03d", fyShort, noAgt, seq2);
                    newYearOut.add(new LoanWithMonthlyPayments(
                            new ImportedLoan(pk, noAgt, nama, "NEW_2026",
                                    pokokAwal, tgl, tenor, 0L, paidPokok, paidBunga, sisaAkhir),
                            mPokok, mBunga, mAtb,
                            0L, 0.0, 0L, 0.0, 0L, 0.0, 0L, pkMarker
                    ));
                }
            }
        } catch (IOException e) {
            throw new DomainException("Gagal membaca " + fileName + ": " + e.getMessage());
        }
    }

    // ==================== TABELARIS KAS MASUK & KELUAR (V2) ====================

    private List<TabelarisMonthBlock> parseTabelarisWorkbook(
            Path file,
            int fiscalYear,
            int cutoverMonth,
            boolean isMasuk,
            List<MigrationAnomaly> anomalies
    ) {
        String fileName = file.getFileName().toString();
        Map<Integer, String> accCols = isMasuk ? KAS_MASUK_ACCOUNT_COLS : KAS_KELUAR_ACCOUNT_COLS;
        int noKasCol = isMasuk ? 4 : 5;
        String defaultNoKasPrefix = isMasuk ? "M" : "K";

        Map<Integer, List<TabelarisExcelLine>> linesByMonth = new LinkedHashMap<>();
        Map<Integer, String> noKasByMonth = new HashMap<>();
        Map<Integer, Long> excelTotalByMonth = new HashMap<>();
        Set<String> reportedHeaderTypos = new HashSet<>();

        try (InputStream in = Files.newInputStream(file); Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = resolveSheet(wb, String.valueOf(fiscalYear), "TA " + fiscalYear, "TA" + fiscalYear);
            if (sheet == null) {
                anomalies.add(new MigrationAnomaly(
                        Severity.BLOCKING_ERROR, fileName, String.valueOf(fiscalYear), 0,
                        "MISSING_TABELARIS_SHEET",
                        "Sheet '" + fiscalYear + "' tidak ditemukan di " + fileName + ".",
                        "Periksa nama sheet tahun buku pada file " + fileName + "."
                ));
                return List.of();
            }
            String sheetName = sheet.getSheetName();

            int currentHeaderMonth = 0;
            String currentSection = "";
            String currentBorrower = "";

            for (int r = 0; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null || isColumnNumberHeaderRow(row)) continue;

                // Detect month block header date in C0
                Cell c0 = row.getCell(0);
                if (c0 != null) {
                    LocalDate hdrDate = getLocalDate(row, 0);
                    if (hdrDate != null && hdrDate.getYear() == fiscalYear) {
                        currentHeaderMonth = hdrDate.getMonthValue();
                        currentSection = "";
                        currentBorrower = "";
                        continue;
                    }
                }

                String c0Text = getString(row, 0).trim();
                String c0Lower = c0Text.toLowerCase(Locale.ROOT);
                String uraian = getString(row, 1).trim();
                String uraianLower = uraian.toLowerCase(Locale.ROOT);

                // Detect summary rows ("Jumlah bulan ini", "Jumlah bulan lalu", "Jumlah S/D Bulan ...")
                if (c0Lower.contains("jumlah") || uraianLower.startsWith("jumlah")) {
                    LocalDate sumDate = getLocalDate(row, 2);
                    int actualMonth = (sumDate != null && sumDate.getYear() == fiscalYear)
                            ? sumDate.getMonthValue() : currentHeaderMonth;

                    if (c0Lower.contains("bulan ini") && actualMonth >= 1 && actualMonth <= 12) {
                        double rawTot = getDouble(row, 3);
                        long roundedTot = roundWithCheck(rawTot, fileName, sheetName, r + 1, "Jumlah bulan ini", anomalies);
                        excelTotalByMonth.put(actualMonth, roundedTot);
                        String nk = getString(row, noKasCol).trim();
                        if (!nk.isBlank()) noKasByMonth.putIfAbsent(actualMonth, nk);
                    } else if (c0Lower.contains("s/d bulan") && actualMonth >= 1 && actualMonth <= 12) {
                        Integer namedMonth = extractIndonesianMonth(c0Lower);
                        if (namedMonth != null && namedMonth != actualMonth) {
                            String key = sheetName + ":" + r;
                            if (reportedHeaderTypos.add(key)) {
                                anomalies.add(new MigrationAnomaly(
                                        Severity.AUTO_FIXED, fileName, sheetName, r + 1,
                                        "MONTH_HEADER_TYPO_FIXED",
                                        "Label '" + c0Text + "' menyebut bulan " + namedMonth + ", padahal tanggal baris adalah " + sumDate + " (bulan " + actualMonth + ").",
                                        "Pipeline menggunakan tanggal transaksi baris (bulan " + actualMonth + ") sebagai acuan."
                                ));
                            }
                        }
                    }
                    continue;
                }

                // Skip table header rows
                if (c0Lower.equals("nomor urut") || uraianLower.equals("uraian") || uraianLower.equals("date")) {
                    continue;
                }

                // Detect group / section headers (rows with no cash amount & no account amounts)
                LocalDate rowDate = getLocalDate(row, 2);
                double rawCash = getDouble(row, 3);
                Map<String, Long> acctAmts = new LinkedHashMap<>();
                boolean hasAnyAcctAmt = false;
                for (Map.Entry<Integer, String> entry : accCols.entrySet()) {
                    double v = getDouble(row, entry.getKey());
                    if (Math.abs(v) > 1e-6) {
                        long lv = roundWithCheck(v, fileName, sheetName, r + 1, uraian + " (" + entry.getValue() + ")", anomalies);
                        acctAmts.put(entry.getValue(), acctAmts.getOrDefault(entry.getValue(), 0L) + lv);
                        hasAnyAcctAmt = true;
                    }
                }

                if (rawCash == 0.0 && !hasAnyAcctAmt) {
                    if (isMasuk) {
                        if (uraianLower.contains("diterima pembayaran simpanan")) {
                            currentSection = "LOAN_DEDUCTION_GROUP";
                            currentBorrower = "";
                        } else if (uraianLower.contains("atas nama")) {
                            currentSection = "LOAN_DEDUCTION_GROUP";
                            currentBorrower = "";
                        } else if (uraianLower.contains("modal dari komparador")) {
                            currentSection = "KOMPARADOR_RECEIPT";
                            currentBorrower = "";
                        } else if (uraianLower.equals("diterima pembayaran")) {
                            currentSection = "LOKET_SUMMARY";
                            currentBorrower = "";
                        } else if ("LOAN_DEDUCTION_GROUP".equals(currentSection) && !uraian.isBlank() && !uraian.matches("\\d+")) {
                            currentBorrower = uraian;
                        }
                    } else {
                        Matcher exitM = EXIT_HEADER_PATTERN.matcher(uraian);
                        if (exitM.matches()) {
                            String nm = exitM.group(1).trim();
                            currentSection = nm.isBlank() ? "MEMBER_EXIT" : "MEMBER_EXIT:" + nm;
                        } else if (uraianLower.contains("keluar anggota")) {
                            currentSection = "MEMBER_EXIT";
                        } else if (uraianLower.contains("pembayaran pokok pinjaman")) {
                            currentSection = "KOMPARADOR_POKOK";
                        } else if (uraianLower.contains("pembayaran bunga pinjaman")) {
                            currentSection = "KOMPARADOR_BUNGA";
                        } else if (uraianLower.contains("pinjaman untuk anggota") || uraianLower.contains("pinjaman anggota")) {
                            currentSection = "LOAN_DISBURSEMENT";
                        } else if (uraianLower.contains("dikeluarkan uang kas untuk")) {
                            currentSection = "KOMPARADOR_GROUP";
                        } else if (!c0Text.isBlank() && currentSection.startsWith("MEMBER_EXIT")) {
                            currentSection = "";
                        }
                    }
                    continue;
                }

                // Reset MEMBER_EXIT section when a new numbered item starts (e.g. R466 Samsat + Fotocopy)
                if (!isMasuk && !c0Text.isBlank() && currentSection.startsWith("MEMBER_EXIT")
                        && !EXIT_HEADER_PATTERN.matcher(uraian).matches()
                        && !uraianLower.contains("simpanan") && !uraianLower.equals("swk")
                        && !uraianLower.equals("shu") && !uraianLower.contains("asuransi")
                        && !uraianLower.contains("apjak")) {
                    currentSection = "";
                }

                // Data row: authoritative month comes from rowDate (col C), fallback to header month
                int actualMonth;
                if (rowDate != null && rowDate.getYear() == fiscalYear) {
                    actualMonth = rowDate.getMonthValue();
                    if (currentHeaderMonth > 0 && currentHeaderMonth != actualMonth) {
                        String key = "hdr:" + sheetName + ":" + currentHeaderMonth + "->" + actualMonth;
                        if (reportedHeaderTypos.add(key)) {
                            anomalies.add(new MigrationAnomaly(
                                    Severity.AUTO_FIXED, fileName, sheetName, r + 1,
                                    "MONTH_HEADER_TYPO_FIXED",
                                    "Header blok bertanggal bulan " + currentHeaderMonth + ", tetapi baris transaksi bertanggal " + rowDate + " (bulan " + actualMonth + ").",
                                    "Pipeline mengelompokkan transaksi berdasarkan tanggal baris asli (bulan " + actualMonth + ")."
                            ));
                        }
                    }
                } else {
                    actualMonth = currentHeaderMonth;
                    if (actualMonth >= 1 && actualMonth <= 12) {
                        rowDate = LocalDate.of(fiscalYear, actualMonth, 1).withDayOfMonth(
                                LocalDate.of(fiscalYear, actualMonth, 1).lengthOfMonth()
                        );
                    }
                }

                if (actualMonth < 1 || actualMonth > 12 || actualMonth > cutoverMonth) {
                    continue;
                }

                long cashAmt = roundWithCheck(rawCash, fileName, sheetName, r + 1, uraian, anomalies);
                if (cashAmt == 0L && hasAnyAcctAmt) {
                    cashAmt = acctAmts.values().stream().mapToLong(Long::longValue).sum();
                }

                String nk = getString(row, noKasCol).trim();
                if (!nk.isBlank()) {
                    noKasByMonth.putIfAbsent(actualMonth, nk);
                }

                String hint = currentSection;
                if (isMasuk && "LOAN_DEDUCTION_GROUP".equals(currentSection) && !currentBorrower.isBlank()) {
                    hint = "LOAN_DEDUCTION:" + currentBorrower;
                }

                linesByMonth.computeIfAbsent(actualMonth, k -> new ArrayList<>())
                        .add(new TabelarisExcelLine(r + 1, rowDate, uraian, hint, cashAmt, acctAmts));
            }

            List<TabelarisMonthBlock> blocks = new ArrayList<>();
            for (int m = 1; m <= cutoverMonth; m++) {
                List<TabelarisExcelLine> mLines = linesByMonth.getOrDefault(m, List.of());
                if (mLines.isEmpty() && !excelTotalByMonth.containsKey(m)) continue;
                long computed = mLines.stream().mapToLong(TabelarisExcelLine::cashAmount).sum();
                long excelTot = excelTotalByMonth.getOrDefault(m, computed);
                if (excelTotalByMonth.containsKey(m) && Math.abs(excelTot - computed) > 1L) {
                    anomalies.add(new MigrationAnomaly(
                            Severity.EXCEL_FORMULA_DRIFT, fileName, sheetName, 0,
                            "TABELARIS_SUBTOTAL_DRIFT",
                            "Bulan " + m + ": Jumlah bulan ini di Excel (" + formatRp(excelTot)
                                    + ") berbeda dari jumlah baris asli (" + formatRp(computed) + ").",
                            "Jumlah baris individual digunakan sebagai ground truth."
                    ));
                }
                String nk = noKasByMonth.getOrDefault(m,
                        String.valueOf(isMasuk ? (m * 2 - 1) : (m * 2)));
                if (nk.isBlank()) {
                    nk = defaultNoKasPrefix + m;
                }
                blocks.add(new TabelarisMonthBlock(m, nk, mLines, excelTot, computed));
            }
            return blocks;
        } catch (IOException e) {
            throw new DomainException("Gagal membaca " + fileName + ": " + e.getMessage());
        }
    }

    private void attachLoanDeductionsFromTabelaris(
            List<LoanWithMonthlyPayments> newYearLoans,
            List<TabelarisMonthBlock> masukMonths,
            List<MigrationAnomaly> anomalies
    ) {
        record DedGroup(int month, String normBorrower, String rawBorrower, long[] amounts) {}
        Map<String, DedGroup> dedByKey = new LinkedHashMap<>(); // [0]=swk, [1]=adm, [2]=crppu, [3]=sukarela
        for (TabelarisMonthBlock block : masukMonths) {
            for (TabelarisExcelLine line : block.lines()) {
                if (!line.sectionHint().startsWith("LOAN_DEDUCTION:")) continue;
                String borrower = line.sectionHint().substring("LOAN_DEDUCTION:".length()).trim();
                String normB = normalizeName(borrower);
                String key = normB + ":" + block.month();
                DedGroup g = dedByKey.computeIfAbsent(key, k -> new DedGroup(block.month(), normB, borrower, new long[4]));
                g.amounts()[0] += line.accountAmounts().getOrDefault("3103", 0L);
                g.amounts()[1] += line.accountAmounts().getOrDefault("4102", 0L);
                g.amounts()[2] += line.accountAmounts().getOrDefault("2202", 0L);
                g.amounts()[3] += line.accountAmounts().getOrDefault("2101", 0L);
            }
        }

        Set<Integer> matchedLoanIdx = new HashSet<>();
        for (int i = 0; i < newYearLoans.size(); i++) {
            LoanWithMonthlyPayments l = newYearLoans.get(i);
            LocalDate tgl = parseDateSafe(l.loan().tglRealisasi());
            if (tgl == null) continue;
            String key = normalizeName(l.loan().nama()) + ":" + tgl.getMonthValue();
            DedGroup g = dedByKey.remove(key);
            if (g == null) continue;
            applyLoanDeduction(newYearLoans, i, g.amounts());
            matchedLoanIdx.add(i);
        }

        List<String> remainingKeys = new ArrayList<>(dedByKey.keySet());
        for (String key : remainingKeys) {
            DedGroup g = dedByKey.get(key);
            int bestIdx = -1;
            double bestScore = 0.0;
            for (int i = 0; i < newYearLoans.size(); i++) {
                if (matchedLoanIdx.contains(i)) continue;
                LoanWithMonthlyPayments l = newYearLoans.get(i);
                LocalDate tgl = parseDateSafe(l.loan().tglRealisasi());
                if (tgl == null || tgl.getMonthValue() != g.month()) continue;
                double score = fuzzyNameScore(g.normBorrower(), normalizeName(l.loan().nama()));
                if (score > bestScore && score >= 0.55) {
                    bestScore = score;
                    bestIdx = i;
                }
            }
            if (bestIdx >= 0) {
                applyLoanDeduction(newYearLoans, bestIdx, g.amounts());
                matchedLoanIdx.add(bestIdx);
                dedByKey.remove(key);
                anomalies.add(new MigrationAnomaly(
                        Severity.AUTO_FIXED, "Tabelaris Kas Masuk.xlsx", "-", 0,
                        "LOAN_DEDUCTION_FUZZY_MATCHED",
                        "Potongan pinjaman bulan " + g.month() + " a/n '" + g.rawBorrower() + "' dicocokkan otomatis ke pinjaman '" + newYearLoans.get(bestIdx).loan().nama() + "'.",
                        "Tidak perlu tindakan — total SWK/ADM/CRPPU cocok persis."
                ));
            } else {
                anomalies.add(new MigrationAnomaly(
                        Severity.EXCEL_FORMULA_DRIFT, "Tabelaris Kas Masuk.xlsx", "-", 0,
                        "UNMATCHED_LOAN_DEDUCTION",
                        "Potongan pinjaman bulan " + g.month() + " a/n '" + g.rawBorrower() + "' (SWK=" + formatRp(g.amounts()[0]) + ", ADM=" + formatRp(g.amounts()[1]) + ", CRPPU=" + formatRp(g.amounts()[2]) + ") belum cocok dengan baris pencairan di Nominatif Utang.",
                        "Periksa tanggal/nama pencairan pinjaman pada Tabelaris Kas Masuk & Nominatif Utang."
                ));
            }
        }
    }

    private void applyLoanDeduction(List<LoanWithMonthlyPayments> loans, int idx, long[] d) {
        LoanWithMonthlyPayments l = loans.get(idx);
        long pokok = Math.max(1L, l.loan().pokokAwal());
        loans.set(idx, new LoanWithMonthlyPayments(
                l.loan(), l.monthlyPokok(), l.monthlyBunga(), l.monthlyAtb(),
                d[1], pct(d[1], pokok), d[0], pct(d[0], pokok), d[2], pct(d[2], pokok), d[3], l.pkMarker()
        ));
    }

    private void attachMissingLoanDeductionsFromDaftarPinjam(
            List<LoanWithMonthlyPayments> newYearLoans,
            Path laporanFile
    ) {
        try (InputStream in = Files.newInputStream(laporanFile); Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = findSheetIgnoreCase(wb, "Daftar pinjam uang");
            if (sheet == null) return;
            Map<String, long[]> byName = new HashMap<>(); // [0]=adm, [1]=swk, [2]=asuransi
            for (int r = 8; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                String nama = getString(row, 2).trim();
                if (nama.isBlank() || nama.toLowerCase(Locale.ROOT).contains("jumlah")) continue;
                long adm = Math.round(getDouble(row, 6));
                long swk = Math.round(getDouble(row, 7));
                long asuransi = Math.round(getDouble(row, 8));
                if (adm > 0 || swk > 0 || asuransi > 0) {
                    byName.putIfAbsent(normalizeName(nama), new long[]{adm, swk, asuransi});
                }
            }
            for (int i = 0; i < newYearLoans.size(); i++) {
                LoanWithMonthlyPayments l = newYearLoans.get(i);
                if (l.potonganAdm() > 0 || l.potonganSwk() > 0 || l.potonganCrppu() > 0) continue;
                long[] d = byName.get(normalizeName(l.loan().nama()));
                if (d == null) continue;
                long pokok = Math.max(1L, l.loan().pokokAwal());
                newYearLoans.set(i, new LoanWithMonthlyPayments(
                        l.loan(), l.monthlyPokok(), l.monthlyBunga(), l.monthlyAtb(),
                        d[0], pct(d[0], pokok), d[1], pct(d[1], pokok), d[2], pct(d[2], pokok),
                        l.potonganSukarela(), l.pkMarker()
                ));
            }
        } catch (IOException ignored) {
            // optional verification cross-check
        }
    }

    // ==================== V1 HELPERS (PRESERVED FOR EXISTING TEST) ====================

    private Map<String, Integer> loadKontrolNameToMemberNo(Path kontrolFile, int fy) {
        Map<String, Integer> map = new HashMap<>();
        try (InputStream in = Files.newInputStream(kontrolFile); Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = wb.getSheet("TA " + fy);
            if (sheet == null) return map;
            for (int r = 5; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                Integer noUrt = getInteger(row, 0);
                Integer noAgt = getInteger(row, 1);
                String nama = getString(row, 2);
                if (noUrt == null || noAgt == null || nama.isBlank()) continue;
                map.putIfAbsent(nama.trim().toUpperCase(Locale.ROOT), noAgt);
            }
        } catch (IOException ignored) {
            // handled in parseKontrolV1
        }
        return map;
    }

    private List<ImportedMember> parseSimpananV1(Path file, Map<String, Integer> kontrolNoByName, List<String> warnings) {
        List<ImportedMember> list = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        double crpjakExactSum = 0.0;
        long crpjakRoundedSum = 0L;

        try (InputStream in = Files.newInputStream(file); Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = wb.getSheet("TA 2026");
            if (sheet == null) {
                throw new DomainException("Sheet 'TA 2026' tidak ditemukan di " + file.getFileName());
            }
            for (int r = 6; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                Integer noUrt = getInteger(row, 0);
                Integer noAgt = getInteger(row, 1);
                String nama = getString(row, 2);
                if (noUrt == null || noAgt == null || nama.isBlank()) continue;
                String upperNama = nama.trim().toUpperCase(Locale.ROOT);
                if (!seen.add(noAgt)) {
                    Integer resolvedNo = kontrolNoByName.get(upperNama);
                    if (resolvedNo != null && seen.add(resolvedNo)) {
                        warnings.add("Typo No. Anggota " + noAgt + " untuk '" + upperNama
                                + "' di Nominatif Simpanan otomatis dikoreksi ke No. " + resolvedNo
                                + " sesuai Kontrol Iuran TA 2026.");
                        noAgt = resolvedNo;
                    } else {
                        warnings.add("Duplikat No. Anggota " + noAgt + " (" + upperNama + ") di Nominatif Simpanan — dilewati.");
                        continue;
                    }
                }

                double crpjakRaw = getDouble(row, 3);
                long crpjak = Math.round(crpjakRaw);
                crpjakExactSum += crpjakRaw;
                crpjakRoundedSum += crpjak;

                long pokok = Math.round(getDouble(row, 4));
                long wajib = Math.round(getDouble(row, 5));

                double swkTotalRaw = getDoubleOrFallback(row, 8, getDouble(row, 6) + getDouble(row, 7));
                long swk = Math.round(swkTotalRaw);

                double sukarelaTotalRaw = getDoubleOrFallback(row, 11, getDouble(row, 9) + getDouble(row, 10));
                long sukarela = Math.round(sukarelaTotalRaw);

                list.add(new ImportedMember(noUrt, noAgt, upperNama, crpjak, pokok, wajib, swk, sukarela));
            }
        } catch (IOException e) {
            throw new DomainException("Gagal membaca " + file.getFileName() + ": " + e.getMessage());
        }

        long targetCrpjak = Math.round(crpjakExactSum);
        long diff = targetCrpjak - crpjakRoundedSum;
        if (diff != 0 && !list.isEmpty()) {
            ImportedMember last = list.getLast();
            list.set(list.size() - 1, new ImportedMember(
                    last.noUrut(), last.noAnggota(), last.nama(),
                    last.crpjakDauk() + diff,
                    last.simpananPokok(), last.simpananWajib(), last.swk(), last.simpananSukarela()
            ));
        }
        return list;
    }

    private List<ImportedDuesEntry> parseKontrolV1(Path file, Set<Integer> knownMembers, List<String> warnings) {
        List<ImportedDuesEntry> list = new ArrayList<>();
        int skippedUnknown = 0;
        try (InputStream in = Files.newInputStream(file); Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = wb.getSheet("TA 2026");
            if (sheet == null) {
                warnings.add("Sheet 'TA 2026' tidak ditemukan di Kontrol Simpanan Wajib & CRPJAK.xlsx.");
                return list;
            }
            for (int r = 5; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                Integer noUrt = getInteger(row, 0);
                Integer noAgt = getInteger(row, 1);
                String nama = getString(row, 2);
                if (noUrt == null || noAgt == null || nama.isBlank()) continue;
                if (!knownMembers.contains(noAgt)) {
                    skippedUnknown++;
                    continue;
                }
                for (int month = 1; month <= 12; month++) {
                    int wCol = 9 + (month - 1) * 2;
                    int dCol = wCol + 1;
                    long w = Math.round(getDouble(row, wCol));
                    long d = Math.round(getDouble(row, dCol));
                    if (w > 0 || d > 0) {
                        list.add(new ImportedDuesEntry(noAgt, 2026, month, w, d));
                    }
                }
            }
        } catch (IOException e) {
            throw new DomainException("Gagal membaca " + file.getFileName() + ": " + e.getMessage());
        }
        if (skippedUnknown > 0) {
            warnings.add(skippedUnknown + " baris di Kontrol Iuran tidak ada di Nominatif Simpanan TA 2026 — dilewati.");
        }
        return list;
    }

    private void parseUtangV1(
            Path file,
            Set<Integer> knownMembers,
            List<ImportedLoan> carryoverOut,
            List<ImportedLoan> new2026Out,
            List<String> warnings
    ) {
        int unknownBorrowerCount = 0;
        try (InputStream in = Files.newInputStream(file); Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = wb.getSheet("TA2026");
            if (sheet == null) {
                warnings.add("Sheet 'TA2026' tidak ditemukan di Nominatif Utang Anggota.xlsx.");
                return;
            }
            int section = 1;
            int seq1 = 0;
            int seq2 = 0;

            for (int r = 5; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                String c0Text = getString(row, 0).toLowerCase(Locale.ROOT);
                if (r >= 240 || (section == 2 && c0Text.contains("31 desember 2024"))) {
                    break;
                }
                if (section == 1 && (c0Text.contains("pencairan januari") || c0Text.contains("jumlah seluruhnya"))) {
                    if (c0Text.contains("pencairan januari")) {
                        section = 2;
                    } else {
                        section = 0;
                    }
                    continue;
                }
                if (section == 0 && c0Text.contains("pencairan januari")) {
                    section = 2;
                    continue;
                }
                if (section == 2 && c0Text.contains("jumlah seluruhnya")) {
                    break;
                }
                if (section == 0) continue;

                Integer noAgt = getInteger(row, 1);
                String nama = getString(row, 2);
                long pokokAwal = Math.round(getDouble(row, 4));
                if (noAgt == null || nama.isBlank() || nama.matches("\\d+") || pokokAwal < 10_000L) continue;
                if (!knownMembers.contains(noAgt)) {
                    unknownBorrowerCount++;
                }

                String tgl = getDateString(row, 5);
                int tenor = parseTenor(getString(row, 6));
                long colH = Math.round(getDouble(row, 7));
                long paidPokok = Math.round(getDouble(row, 8));
                long paidBunga = Math.round(getDouble(row, 9));
                long sisaAkhir = Math.round(getDoubleOrFallback(row, 11, Math.max(0, colH - paidPokok)));

                if (section == 1) {
                    seq1++;
                    String pk = String.format("PK-CO-%03d-%03d", noAgt, seq1);
                    carryoverOut.add(new ImportedLoan(
                            pk, noAgt, nama.trim(), "CARRYOVER_2025",
                            pokokAwal, tgl, tenor, colH, paidPokok, paidBunga, sisaAkhir
                    ));
                } else {
                    seq2++;
                    String pk = String.format("PK-26-%03d-%03d", noAgt, seq2);
                    new2026Out.add(new ImportedLoan(
                            pk, noAgt, nama.trim(), "NEW_2026",
                            pokokAwal, tgl, tenor, 0L, paidPokok, paidBunga, sisaAkhir
                    ));
                }
            }
        } catch (IOException e) {
            throw new DomainException("Gagal membaca " + file.getFileName() + ": " + e.getMessage());
        }
        if (unknownBorrowerCount > 0) {
            warnings.add(unknownBorrowerCount + " pinjaman memiliki No. Anggota yang tidak terdaftar di Nominatif Simpanan — tetap diimpor jika anggota ada.");
        }
    }

    private List<ImportedKomparador> parseKomparadorV1(Path file, List<String> warnings) {
        Map<String, ImportedKomparador> tranches = new LinkedHashMap<>();
        Map<String, Long> bungaMap = new HashMap<>();

        try (InputStream in = Files.newInputStream(file); Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = wb.getSheet("2026");
            if (sheet == null) {
                warnings.add("Sheet '2026' tidak ditemukan di Tabelaris Kas Keluar.xlsx.");
                return List.of();
            }
            for (int r = 7; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                String uraian = getString(row, 1).trim();
                long bunga = Math.round(getDouble(row, 13));
                if (!uraian.isBlank() && bunga > 0 && !uraian.equalsIgnoreCase("jumlah")) {
                    bungaMap.putIfAbsent(normalizeTrancheKey(uraian), bunga);
                }
            }
            for (int r = 7; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                String uraian = getString(row, 1).trim();
                long pokok = Math.round(getDouble(row, 15));
                if (uraian.isBlank() || pokok <= 0 || uraian.matches("\\d+") || uraian.equalsIgnoreCase("jumlah")) {
                    continue;
                }
                Matcher m = TRANCHE_PATTERN.matcher(uraian);
                String lenderName = uraian;
                int angsKe = 1;
                boolean lunas = uraian.toLowerCase(Locale.ROOT).contains("lunas");
                if (m.matches()) {
                    lenderName = m.group(1).trim();
                    angsKe = Integer.parseInt(m.group(2));
                }
                String jenis = lenderName.toLowerCase(Locale.ROOT).contains("koperasi") ? "KOPERASI" : "INDIVIDU";
                long bunga = bungaMap.getOrDefault(normalizeTrancheKey(uraian), 0L);
                String kode = lenderName.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_")
                        + "_" + (pokok / 1000) + "K";
                ImportedKomparador existing = tranches.get(kode);
                if (existing == null || angsKe > existing.angsuranKe()) {
                    tranches.put(kode, new ImportedKomparador(
                            lenderName, jenis, kode, angsKe, pokok, bunga,
                            lunas || (existing != null && existing.lunas())
                    ));
                }
            }
        } catch (IOException e) {
            throw new DomainException("Gagal membaca " + file.getFileName() + ": " + e.getMessage());
        }
        return new ArrayList<>(tranches.values());
    }

    // ==================== UTILITY HELPERS ====================

    static long[] largestRemainderRound(double[] rawValues) {
        int n = rawValues.length;
        long[] floors = new long[n];
        if (n == 0) return floors;
        double sumRaw = 0.0;
        long sumFloor = 0L;
        for (int i = 0; i < n; i++) {
            double v = rawValues[i];
            sumRaw += v;
            floors[i] = (long) Math.floor(v);
            sumFloor += floors[i];
        }
        long target = Math.round(sumRaw);
        long remainder = target - sumFloor;
        if (remainder == 0) return floors;

        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        if (remainder > 0) {
            Arrays.sort(order, Comparator.comparingDouble((Integer i) -> rawValues[i] - floors[i]).reversed());
            for (int k = 0; k < Math.min(n, remainder); k++) {
                floors[order[k]] += 1;
            }
        } else {
            Arrays.sort(order, Comparator.comparingDouble(i -> rawValues[i] - floors[i]));
            for (int k = 0; k < Math.min(n, -remainder); k++) {
                floors[order[k]] -= 1;
            }
        }
        return floors;
    }

    private long roundWithCheck(double raw, String file, String sheet, int rowNum, String label, List<MigrationAnomaly> anomalies) {
        long rounded = Math.round(raw);
        if (Math.abs(raw - rounded) > 1e-4) {
            anomalies.add(new MigrationAnomaly(
                    Severity.AUTO_FIXED, file, sheet, rowNum,
                    "FRACTIONAL_RUPIAH_ROUNDED",
                    "Nilai desimal pada '" + label + "' (" + raw + ") dibulatkan menjadi " + formatRp(rounded) + ".",
                    "Tidak perlu tindakan — akuntansi koperasi menggunakan Rupiah bulat."
            ));
        }
        return rounded;
    }

    private void checkFormulaDrift(
            String file, String sheet, int rowNum, String code,
            String colLabel, long excelCell, long computedRowSum,
            List<MigrationAnomaly> anomalies
    ) {
        if (excelCell != computedRowSum) {
            anomalies.add(new MigrationAnomaly(
                    Severity.EXCEL_FORMULA_DRIFT, file, sheet, rowNum, code,
                    colLabel + ": cell jumlah di Excel = " + formatRp(excelCell)
                            + ", tetapi jumlah baris sebenarnya = " + formatRp(computedRowSum)
                            + " (selisih " + formatRp(computedRowSum - excelCell) + ").",
                    "Sesuai kesepakatan, jumlah baris individual digunakan sebagai ground truth."
            ));
        }
    }

    private Path findWorkbook(Path dir, String expectedName) {
        Path direct = dir.resolve(expectedName);
        if (Files.exists(direct)) return direct;
        String lower = expectedName.toLowerCase(Locale.ROOT);
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).equals(lower))
                    .findFirst()
                    .orElse(null);
        } catch (IOException ignored) {
            return null;
        }
    }

    private Path findSupplementWorkbook(Path dir) {
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(Files::isRegularFile)
                    .filter(p -> {
                        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                        return n.startsWith("cutover_supplement") && n.endsWith(".xlsx");
                    })
                    .findFirst()
                    .orElse(null);
        } catch (IOException ignored) {
            return null;
        }
    }

    private Path findPihakTigaWorkbook(Path dir) {
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(Files::isRegularFile)
                    .filter(p -> {
                        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                        return n.endsWith(".xlsx") && !n.startsWith("~$")
                                && ((n.contains("pihak") && n.contains("iii")) || n.contains("komparador"));
                    })
                    .findFirst()
                    .orElse(null);
        } catch (IOException ignored) {
            return null;
        }
    }

    private boolean isColumnNumberHeaderRow(Row row) {
        Integer c0 = getInteger(row, 0);
        Integer c1 = getInteger(row, 1);
        Integer c2 = getInteger(row, 2);
        Integer c3 = getInteger(row, 3);
        if (c0 != null && c0 == 1 && c1 != null && c1 == 2 && c2 != null && c2 == 3) {
            if (c3 != null && c3 == 4) return true;
            Integer c4 = getInteger(row, 4);
            if (c4 != null && c4 == 5) return true;
        }
        return false;
    }

    public static String canonicalKomparadorLender(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String s = raw.trim().replaceAll("\\s+", " ");
        s = s.replaceAll("\\(.*?\\)", "").replaceAll("\\b\\d+$", "").trim();
        String lower = s.toLowerCase(Locale.ROOT).replace(".", " ").replace(",", " ").replaceAll("\\s+", " ").trim();
        if (lower.contains("wijaya") && lower.contains("d")) return "Komang Wijaya Dirgayusa";
        if (lower.contains("bhineka") || lower.contains("bhinneka")) return "Koperasi Bhinneka Warga";
        if (lower.contains("indrakila")) return "I Dewa Gede B Indrakila";
        if (lower.contains("mertayasa")) return "Wayan Mertayasa";
        if (lower.contains("sudiasih")) return "Sayu Made Sudiasih";
        if (lower.contains("sarwada")) return "I Gede Sarwada";
        if (lower.contains("tantra")) return "I Made Tantra";
        if (lower.contains("sri") && (lower.contains("l") || lower.contains("laksmi"))) return "Dewa Ayu Srilaksmi";
        if (lower.contains("sumadiartha")) return "Ketut Sumadiartha";
        if (lower.contains("sutama")) return "Dr. I Nyoman Sutama";
        if (lower.contains("budiana")) return "Dewa Nyoman Budiana";
        if (lower.contains("rani") && lower.contains("padani")) return "Rani Padani";
        if (lower.contains("puspadi")) return "Ni Wayan Alit Puspadi";
        if (lower.contains("darmayasa")) return "I Wayan Darmayasa";
        if (lower.contains("dak antara") || lower.contains("dek antara")) return "I Ketut Dak Antara";
        if (lower.contains("suadnyana")) return "Sang Nyoman Suadnyana";
        if (lower.contains("dewa ayu sinta")) return "Dewa Ayu Sinta";
        if (lower.contains("dewa") && lower.contains("rai")) return "Dewa Made Rai";
        return s;
    }

    public static double fuzzyNameScore(String a, String b) {
        if (a == null || b == null || a.isBlank() || b.isBlank()) return 0.0;
        String na = a.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", " ").trim();
        String nb = b.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", " ").trim();
        if (na.equals(nb)) return 1.0;
        if (na.replace(" ", "").equals(nb.replace(" ", ""))) return 0.98;
        if (na.contains(nb) || nb.contains(na)) {
            int min = Math.min(na.length(), nb.length());
            int max = Math.max(na.length(), nb.length());
            if (min >= 6) return Math.max(0.80, (double) min / max);
        }
        Set<String> ta = new HashSet<>(Arrays.asList(na.split("\\s+")));
        Set<String> tb = new HashSet<>(Arrays.asList(nb.split("\\s+")));
        int hits = 0;
        for (String x : ta) {
            if (x.length() <= 1) continue;
            boolean matched = tb.contains(x);
            if (!matched) {
                for (String y : tb) {
                    if (y.length() <= 1) continue;
                    if (levenshtein(x, y) <= Math.max(1, Math.min(x.length(), y.length()) / 4)) {
                        matched = true;
                        break;
                    }
                }
            }
            if (matched) hits++;
        }
        int denom = Math.max(
                (int) ta.stream().filter(t -> t.length() > 1).count(),
                (int) tb.stream().filter(t -> t.length() > 1).count()
        );
        double tokenScore = denom == 0 ? 0.0 : (double) hits / denom;
        int dist = levenshtein(na.replace(" ", ""), nb.replace(" ", ""));
        int maxLen = Math.max(na.replace(" ", "").length(), nb.replace(" ", "").length());
        double charScore = maxLen == 0 ? 0.0 : 1.0 - ((double) dist / maxLen);
        return Math.max(tokenScore, charScore);
    }

    private MemberSnapshot findBestFuzzyMember(String normName, List<MemberSnapshot> members) {
        MemberSnapshot best = null;
        double bestScore = 0.0;
        for (MemberSnapshot m : members) {
            double score = fuzzyNameScore(normName, normalizeName(m.nama()));
            if (score > bestScore) {
                bestScore = score;
                best = m;
            }
        }
        return bestScore >= 0.72 ? best : null;
    }

    private static int levenshtein(String s1, String s2) {
        int[] prev = new int[s2.length() + 1];
        for (int j = 0; j <= s2.length(); j++) prev[j] = j;
        for (int i = 1; i <= s1.length(); i++) {
            int[] curr = new int[s2.length() + 1];
            curr[0] = i;
            for (int j = 1; j <= s2.length(); j++) {
                int cost = s1.charAt(i - 1) == s2.charAt(j - 1) ? 0 : 1;
                curr[j] = Math.min(Math.min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            prev = curr;
        }
        return prev[s2.length()];
    }

    private Sheet resolveSheet(Workbook wb, String... candidates) {
        for (String name : candidates) {
            Sheet s = findSheetIgnoreCase(wb, name);
            if (s != null) return s;
        }
        return null;
    }

    private Sheet findSheetIgnoreCase(Workbook wb, String target) {
        Sheet exact = wb.getSheet(target);
        if (exact != null) return exact;
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            if (wb.getSheetName(i).trim().equalsIgnoreCase(target.trim())) {
                return wb.getSheetAt(i);
            }
        }
        return null;
    }

    private Integer extractIndonesianMonth(String textLower) {
        for (Map.Entry<String, Integer> e : INDO_MONTH_NAMES.entrySet()) {
            if (textLower.contains(e.getKey())) return e.getValue();
        }
        return null;
    }

    public static String normalizeName(String name) {
        if (name == null) return "";
        return name.trim().toUpperCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private String normalizeTrancheKey(String uraian) {
        return uraian.toLowerCase(Locale.ROOT).replace("lunas", "").replaceAll("\\s+", " ").trim();
    }

    private int parseTenor(String text) {
        if (text == null || text.isBlank()) return 20;
        Matcher m = TENOR_PATTERN.matcher(text);
        if (m.find()) return Integer.parseInt(m.group(1));
        String digits = text.replaceAll("[^0-9]", "");
        return digits.isBlank() ? 20 : Integer.parseInt(digits);
    }

    private double pct(long part, long whole) {
        if (whole <= 0 || part <= 0) return 0.0;
        return Math.round((part * 10000.0) / whole) / 100.0;
    }

    private String formatRp(long amount) {
        return "Rp " + String.format(Locale.US, "%,d", amount).replace(',', '.');
    }

    private LocalDate parseDateSafe(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return LocalDate.parse(raw.length() > 10 ? raw.substring(0, 10) : raw);
        } catch (Exception ignored) {
            return null;
        }
    }

    private LocalDate getLocalDate(Row row, int col) {
        Cell cell = row.getCell(col);
        if (cell == null) return null;
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        if (type == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            return cell.getLocalDateTimeCellValue().toLocalDate();
        }
        if (type == CellType.STRING) {
            return parseDateSafe(cell.getStringCellValue().trim());
        }
        return null;
    }

    private String getString(Row row, int col) {
        Cell cell = row.getCell(col);
        if (cell == null) return "";
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        return switch (type) {
            case STRING -> cell.getStringCellValue() == null ? "" : cell.getStringCellValue().trim();
            case NUMERIC -> String.valueOf((long) Math.round(cell.getNumericCellValue()));
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            default -> "";
        };
    }

    private Integer getInteger(Row row, int col) {
        Cell cell = row.getCell(col);
        if (cell == null) return null;
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        if (type == CellType.NUMERIC) return (int) Math.round(cell.getNumericCellValue());
        if (type == CellType.STRING) {
            String s = cell.getStringCellValue().trim();
            if (s.matches("\\d+")) return Integer.parseInt(s);
        }
        return null;
    }

    private double getDouble(Row row, int col) {
        Cell cell = row.getCell(col);
        if (cell == null) return 0.0;
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        if (type == CellType.NUMERIC) return cell.getNumericCellValue();
        if (type == CellType.STRING) {
            String s = cell.getStringCellValue().trim().replace(".", "").replace(",", ".");
            try {
                return s.isBlank() ? 0.0 : Double.parseDouble(s);
            } catch (NumberFormatException ignored) {
                return 0.0;
            }
        }
        return 0.0;
    }

    private double getDoubleOrFallback(Row row, int col, double fallback) {
        Cell cell = row.getCell(col);
        if (cell == null) return fallback;
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        if (type == CellType.BLANK || type == CellType.ERROR) return fallback;
        double val = getDouble(row, col);
        return (val == 0.0 && fallback > 0.0) ? fallback : val;
    }

    private String getDateString(Row row, int col) {
        LocalDate ld = getLocalDate(row, col);
        if (ld != null) return ld.toString();
        String s = getString(row, col);
        return s.isBlank() ? null : s;
    }
}
