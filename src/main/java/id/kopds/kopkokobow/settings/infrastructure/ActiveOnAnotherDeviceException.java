package id.kopds.kopkokobow.settings.infrastructure;

import org.springframework.security.authentication.AccountStatusException;

/**
 * Thrown when a user attempts to sign in while the same username already has a fresh
 * active session on another device.
 */
public class ActiveOnAnotherDeviceException extends AccountStatusException {

    private final String activeDeviceLabel;

    public ActiveOnAnotherDeviceException(String activeDeviceLabel) {
        super("Akun sedang aktif di perangkat lain: " + safeLabel(activeDeviceLabel));
        this.activeDeviceLabel = safeLabel(activeDeviceLabel);
    }

    public String getActiveDeviceLabel() {
        return activeDeviceLabel;
    }

    private static String safeLabel(String raw) {
        return (raw == null || raw.isBlank()) ? "Perangkat lain" : raw.trim();
    }
}
