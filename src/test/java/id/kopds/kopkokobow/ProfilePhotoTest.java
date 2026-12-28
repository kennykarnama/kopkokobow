package id.kopds.kopkokobow;

import id.kopds.kopkokobow.membership.application.MembershipService;
import id.kopds.kopkokobow.membership.application.MembershipService.RegisterMemberCmd;
import id.kopds.kopkokobow.membership.domain.Member;
import id.kopds.kopkokobow.settings.application.DatabaseBackupService;
import id.kopds.kopkokobow.settings.domain.AppUser;
import id.kopds.kopkokobow.settings.domain.UserRepository;
import id.kopds.kopkokobow.shared.application.ProfilePhotoService;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.shared.domain.ProfilePhoto;
import id.kopds.kopkokobow.shared.domain.ProfilePhoto.OwnerType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "kopkokobow.jdbc-url=jdbc:h2:mem:kopkokobow_photo_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1"
})
class ProfilePhotoTest {

    @LocalServerPort
    private int port;

    @Autowired
    private MembershipService membershipService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ProfilePhotoService profilePhotoService;

    @Autowired
    private DatabaseBackupService databaseBackupService;

    @Test
    void computeInitialsHandlesIndonesianAndBalineseNames() {
        assertEquals("IS", ProfilePhotoService.computeInitials("I Gede Suweca"));
        assertEquals("IS", ProfilePhotoService.computeInitials("I Ketut Sumadiarta, SH"));
        assertEquals("NP", ProfilePhotoService.computeInitials("Ni Gusti Ayu Patmawati"));
        assertEquals("SL", ProfilePhotoService.computeInitials("Staf Kasir & Loket"));
        assertEquals("BU", ProfilePhotoService.computeInitials("Budi"));
        assertEquals("A", ProfilePhotoService.computeInitials("A"));
        assertEquals("?", ProfilePhotoService.computeInitials("   "));
        assertEquals("?", ProfilePhotoService.computeInitials(null));
    }

    @Test
    void memberProfilePhotoSaveResizeAndRemoveFallsBackToInitials() throws Exception {
        int noAgt = membershipService.getNextNumbers().nextNoAnggota();
        var reg = membershipService.registerMember(new RegisterMemberCmd(
                noAgt, noAgt, "I Made Foto Test", "081234567890", "Denpasar",
                LocalDate.of(2026, 2, 1),
                Money.of(100_000), Money.of(50_000), Money.of(10_000), Money.ZERO,
                "1101", "Test profile photo"
        ), "bendahara");

        Member before = membershipService.getMemberDetail(reg.member().id());
        assertFalse(before.hasProfilePhoto());
        assertNull(before.avatarUrl());

        byte[] largePng = createSyntheticPng(600, 400);
        profilePhotoService.saveMemberPhoto(before.id(), "avatar.png", "image/png", largePng, "bendahara");

        Member afterSave = membershipService.getMemberDetail(before.id());
        assertTrue(afterSave.hasProfilePhoto());
        assertNotNull(afterSave.avatarUrl());
        assertTrue(afterSave.avatarUrl().startsWith("/api/avatars/members/" + before.id() + "?v="));

        ProfilePhoto stored = profilePhotoService.loadPhoto(OwnerType.MEMBER, before.id()).orElseThrow();
        assertEquals("image/jpeg", stored.contentType());
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(stored.content()));
        assertNotNull(decoded);
        assertEquals(ProfilePhotoService.AVATAR_SIZE_PX, decoded.getWidth());
        assertEquals(ProfilePhotoService.AVATAR_SIZE_PX, decoded.getHeight());

        profilePhotoService.removeMemberPhoto(before.id(), "bendahara");
        Member afterRemove = membershipService.getMemberDetail(before.id());
        assertFalse(afterRemove.hasProfilePhoto());
        assertNull(afterRemove.avatarUrl());
    }

    @Test
    void userProfilePhotoLifecycleWorksAndPersistsOnAppUser() throws Exception {
        AppUser user = userRepository.findByUsername("bendahara").orElseThrow();
        assertFalse(user.hasProfilePhoto());
        assertNull(user.avatarUrl());

        byte[] png = createSyntheticPng(300, 300);
        profilePhotoService.saveUserPhoto(user.id(), "bendahara.png", "image/png", png, "bendahara");

        AppUser withPhoto = userRepository.findByUsername("bendahara").orElseThrow();
        assertTrue(withPhoto.hasProfilePhoto());
        assertNotNull(withPhoto.avatarUrl());
        assertTrue(withPhoto.avatarUrl().startsWith("/api/avatars/users/" + user.id() + "?v="));

        profilePhotoService.removeUserPhoto(user.id(), "bendahara");
        AppUser afterRemove = userRepository.findByUsername("bendahara").orElseThrow();
        assertFalse(afterRemove.hasProfilePhoto());
        assertNull(afterRemove.avatarUrl());
    }

    @Test
    void invalidUploadsRejectedAndAvatarEndpointRequiresAuthAndBackupStaysLean() throws Exception {
        AppUser user = userRepository.findByUsername("kasir").orElseThrow();
        assertThrows(DomainException.class, () ->
                profilePhotoService.saveUserPhoto(user.id(), "empty.png", "image/png", new byte[0], "kasir"));
        assertThrows(DomainException.class, () ->
                profilePhotoService.saveUserPhoto(user.id(), "doc.pdf", "application/pdf", new byte[]{1, 2, 3}, "kasir"));
        assertThrows(DomainException.class, () ->
                profilePhotoService.saveUserPhoto(user.id(), "broken.png", "image/png", "not-an-image".getBytes(StandardCharsets.UTF_8), "kasir"));

        HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/api/avatars/users/" + user.id()))
                .GET()
                .build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
        assertTrue(resp.statusCode() == 302 || resp.statusCode() == 303,
                "Avatar endpoint harus tetap dilindungi autentikasi, got: " + resp.statusCode());

        String backupJson = new String(databaseBackupService.createJsonSnapshotBytes(), StandardCharsets.UTF_8);
        assertFalse(backupJson.contains("\"profile_photos\""),
                "Backup JSON transaksi tidak boleh membengkak oleh byte foto profil");
    }

    private byte[] createSyntheticPng(int w, int h) throws Exception {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setColor(new Color(29, 78, 216));
            g.fillRect(0, 0, w, h);
            g.setColor(Color.WHITE);
            g.fillOval(w / 4, h / 4, w / 2, h / 2);
        } finally {
            g.dispose();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }
}
