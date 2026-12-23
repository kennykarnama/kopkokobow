package id.kopds.kopkokobow.reporting.infrastructure;

import id.kopds.kopkokobow.reporting.domain.ExcelImportPreview;
import id.kopds.kopkokobow.reporting.domain.ImportedDuesEntry;
import id.kopds.kopkokobow.reporting.domain.ImportedKomparador;
import id.kopds.kopkokobow.reporting.domain.ImportedLoan;
import id.kopds.kopkokobow.reporting.domain.ImportedMember;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class PoiExcelWorkbookParser {

    private static final Pattern TENOR_PATTERN = Pattern.compile("(\\d+)\\s*[xX]");
    private static final Pattern TRANCHE_PATTERN = Pattern.compile("^(.*?)\\((\\d+)\\s*[xX]\\)(.*)$");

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
                ? loadKontrolNameToMemberNo(kontrolFile)
                : Map.of();

        List<ImportedMember> members = parseSimpanan(simpananFile, kontrolMemberNoByName, warnings);
        Set<Integer> knownMemberNos = new HashSet<>();
        for (ImportedMember m : members) {
            knownMemberNos.add(m.noAnggota());
        }

        List<ImportedDuesEntry> dues = Files.exists(kontrolFile)
                ? parseKontrol(kontrolFile, knownMemberNos, warnings)
                : List.of();
        if (!Files.exists(kontrolFile)) {
            warnings.add("File Kontrol Simpanan Wajib & CRPJAK.xlsx tidak ditemukan — dilewati.");
        }

        List<ImportedLoan> carryoverLoans = new ArrayList<>();
        List<ImportedLoan> new2026Loans = new ArrayList<>();
        if (Files.exists(utangFile)) {
            parseUtang(utangFile, knownMemberNos, carryoverLoans, new2026Loans, warnings);
        } else {
            warnings.add("File Nominatif Utang Anggota.xlsx tidak ditemukan — dilewati.");
        }

        List<ImportedKomparador> komparador = Files.exists(kasKeluarFile)
                ? parseKomparador(kasKeluarFile, warnings)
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

    private Map<String, Integer> loadKontrolNameToMemberNo(Path kontrolFile) {
        Map<String, Integer> map = new HashMap<>();
        try (InputStream in = Files.newInputStream(kontrolFile); Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = wb.getSheet("TA 2026");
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
            // handled in parseKontrol
        }
        return map;
    }

    private List<ImportedMember> parseSimpanan(Path file, Map<String, Integer> kontrolNoByName, List<String> warnings) {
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

        // Reconcile any +/- Rp 1 rounding delta on CRPJAK pool share against exact Excel total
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

    private List<ImportedDuesEntry> parseKontrol(Path file, Set<Integer> knownMembers, List<String> warnings) {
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

    private void parseUtang(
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

            // Section 1: Carryover loans per 31 Des 2025 -> stop at "Jumlah seluruhnya" or Section 2 header
            // Section 2: New 2026 loans -> start after "pencairan Januari", stop at "Jumlah seluruhnya" or row 290
            int section = 1;
            int seq1 = 0;
            int seq2 = 0;

            for (int r = 5; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                String c0Text = getString(row, 0).toLowerCase(Locale.ROOT);

                // Strictly stop before Section 3 (2025 archive copy around row 291)
                if (r >= 240 || (section == 2 && c0Text.contains("31 desember 2024"))) {
                    break;
                }
                if (section == 1 && (c0Text.contains("pencairan januari") || c0Text.contains("jumlah seluruhnya"))) {
                    if (c0Text.contains("pencairan januari")) {
                        section = 2;
                    } else {
                        section = 0; // wait until Section 2 starts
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

                // Note: No. Urt (col 0) can be blank on paginated rows; identify loans by numeric No. Agt (col 1) + non-numeric Nama (col 2) + real Pokok (col 4)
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

    private List<ImportedKomparador> parseKomparador(Path file, List<String> warnings) {
        Map<String, ImportedKomparador> tranches = new LinkedHashMap<>();
        Map<String, Long> bungaMap = new HashMap<>();

        try (InputStream in = Files.newInputStream(file); Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = wb.getSheet("2026");
            if (sheet == null) {
                warnings.add("Sheet '2026' tidak ditemukan di Tabelaris Kas Keluar.xlsx.");
                return List.of();
            }

            // First pass: capture Bunga Pinj. Non Anggota (col 13) by normalized name
            for (int r = 7; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                String uraian = getString(row, 1).trim();
                long bunga = Math.round(getDouble(row, 13));
                if (!uraian.isBlank() && bunga > 0 && !uraian.equalsIgnoreCase("jumlah")) {
                    String key = normalizeTrancheKey(uraian);
                    bungaMap.putIfAbsent(key, bunga);
                }
            }

            // Second pass: capture unique principal repayments (col 15) — keep earliest/latest state per lender+sequence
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
                String key = normalizeTrancheKey(uraian);
                long bunga = bungaMap.getOrDefault(key, 0L);

                // Group by lender + monthly installment amount as simple tranche code to avoid duplicates across Jan-Apr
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

    private String normalizeTrancheKey(String uraian) {
        return uraian.toLowerCase(Locale.ROOT).replace("lunas", "").replaceAll("\\s+", " ").trim();
    }

    private int parseTenor(String text) {
        if (text == null || text.isBlank()) return 20;
        Matcher m = TENOR_PATTERN.matcher(text);
        if (m.find()) {
            return Integer.parseInt(m.group(1));
        }
        String digits = text.replaceAll("[^0-9]", "");
        return digits.isBlank() ? 20 : Integer.parseInt(digits);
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
        if (type == CellType.NUMERIC) {
            return (int) Math.round(cell.getNumericCellValue());
        }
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
        if (type == CellType.NUMERIC) {
            return cell.getNumericCellValue();
        }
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
        Cell cell = row.getCell(col);
        if (cell == null) return null;
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        if (type == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            LocalDate ld = cell.getLocalDateTimeCellValue().toLocalDate();
            return ld.toString();
        }
        String s = getString(row, col);
        return s.isBlank() ? null : s;
    }
}
