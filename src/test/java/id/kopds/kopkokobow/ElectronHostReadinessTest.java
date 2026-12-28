package id.kopds.kopkokobow;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "kopkokobow.jdbc-url=jdbc:h2:mem:kopkokobow_electron_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1"
})
class ElectronHostReadinessTest {

    @LocalServerPort
    private int port;

    private final HttpClient client = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    @Test
    void actuatorHealthIsPublicWithoutDetails() throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/actuator/health"))
                .GET()
                .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, resp.statusCode(), "Health endpoint harus dapat diakses tanpa login untuk Electron polling");
        assertTrue(resp.body().contains("\"UP\""), "Status health harus UP, got: " + resp.body());
        assertFalse(resp.body().contains("\"components\""), "Detail komponen health harus disembunyikan");
        assertFalse(resp.body().contains("\"details\""), "Detail health harus disembunyikan");
    }

    @Test
    void actuatorInfoIsPublic() throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/actuator/info"))
                .GET()
                .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, resp.statusCode());
    }

    @Test
    void rootRouteStillRedirectsToLogin() throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/"))
                .GET()
                .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());

        assertTrue(resp.statusCode() == 302 || resp.statusCode() == 303,
                "Route root harus redirect ke /login, got: " + resp.statusCode());
        String location = resp.headers().firstValue("Location").orElse("");
        assertTrue(location.contains("/login"), "Redirect Location harus ke /login, got: " + location);
    }

    @Test
    void parentWatchdogFlagDetection() {
        assertFalse(KopkokobowApplication.isParentWatchdogEnabled(new String[]{}));
        assertTrue(KopkokobowApplication.isParentWatchdogEnabled(new String[]{"--kopkokobow.desktop.parent-watchdog=true"}));
        assertFalse(KopkokobowApplication.isParentWatchdogEnabled(new String[]{"--kopkokobow.desktop.parent-watchdog=false"}));
    }
}
