package id.kopds.kopkokobow.reporting.domain;

public record MigrationAnomaly(
        Severity severity,
        String fileName,
        String sheetName,
        int rowNumber,
        String code,
        String message,
        String suggestedFix
) {
    public enum Severity {
        BLOCKING_ERROR("Error Pemblokir"),
        EXCEL_FORMULA_DRIFT("Selisih Rumus Excel"),
        AUTO_FIXED("Koreksi Otomatis");

        private final String label;

        Severity(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }
}
