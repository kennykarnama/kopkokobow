package id.kopds.kopkokobow.settings.domain;

import java.time.Instant;
import java.time.LocalDate;

public record LicenseState(
        LicenseStatus status,
        String licenseId,
        String organization,
        LocalDate expiresAt,
        int maxDevices,
        int activeDevices,
        int offlineGraceHours,
        String message,
        Instant lastVerifiedAt,
        boolean usingOfflineGrace
) {
    public boolean isAllowed() {
        return status == LicenseStatus.VALID || status == LicenseStatus.EXPIRING_SOON;
    }

    public enum LicenseStatus {
        VALID("Aktif"),
        EXPIRING_SOON("Segera Berakhir"),
        MISSING_KEY("Belum Diaktifkan"),
        REVOKED("Lisensi Dinonaktifkan"),
        DEVICE_REVOKED("Perangkat Dinonaktifkan"),
        EXPIRED("Lisensi Kedaluwarsa"),
        DEVICE_LIMIT_EXCEEDED("Batas Perangkat Terlampaui"),
        INVALID_SIGNATURE("Tanda Tangan Lisensi Tidak Valid"),
        UNREACHABLE_EXPIRED("Gagal Verifikasi Lisensi");

        private final String label;

        LicenseStatus(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public record RegisteredDevice(
            String deviceId,
            String deviceLabel,
            String hostname,
            String osName,
            String appVersion,
            String status,
            String firstSeenAt,
            String lastSeenAt
    ) {
        public boolean isActive() {
            return "ACTIVE".equalsIgnoreCase(status);
        }
    }
}
