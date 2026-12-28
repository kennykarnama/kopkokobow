package id.kopds.kopkokobow.shared.application;

import id.kopds.kopkokobow.accounting.application.AuditLogService;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.ProfilePhoto;
import id.kopds.kopkokobow.shared.domain.ProfilePhoto.OwnerType;
import id.kopds.kopkokobow.shared.domain.ProfilePhotoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

@Service
public class ProfilePhotoService {

    public static final long MAX_RAW_BYTES = 5L * 1024 * 1024;
    public static final long MAX_STORED_BYTES = 512L * 1024;
    public static final int AVATAR_SIZE_PX = 256;
    private static final float JPEG_QUALITY = 0.85f;
    private static final int AVATAR_COLOR_COUNT = 7;

    private static final Set<String> ALLOWED_MIME = Set.of(
            "image/jpeg", "image/png", "image/webp"
    );

    private final ProfilePhotoRepository repository;
    private final AuditLogService auditLogService;

    public ProfilePhotoService(
            ProfilePhotoRepository repository,
            AuditLogService auditLogService
    ) {
        this.repository = repository;
        this.auditLogService = auditLogService;
    }

    @Transactional
    public String saveMemberPhoto(Long memberId, String fileName, String contentType, byte[] rawBytes, String actor) {
        return savePhoto(OwnerType.MEMBER, memberId, fileName, contentType, rawBytes, actor);
    }

    @Transactional
    public String saveUserPhoto(Long userId, String fileName, String contentType, byte[] rawBytes, String actor) {
        return savePhoto(OwnerType.USER, userId, fileName, contentType, rawBytes, actor);
    }

    @Transactional
    public void removeMemberPhoto(Long memberId, String actor) {
        removePhoto(OwnerType.MEMBER, memberId, actor);
    }

    @Transactional
    public void removeUserPhoto(Long userId, String actor) {
        removePhoto(OwnerType.USER, userId, actor);
    }

    public Optional<ProfilePhoto> loadPhoto(OwnerType ownerType, Long ownerId) {
        return repository.findByOwner(ownerType, ownerId);
    }

    private String savePhoto(OwnerType ownerType, Long ownerId, String fileName, String contentType, byte[] rawBytes, String actor) {
        if (ownerId == null || ownerId <= 0) {
            throw new DomainException("Pemilik foto profil tidak valid.");
        }
        if (rawBytes == null || rawBytes.length == 0) {
            throw new DomainException("File foto kosong atau tidak terbaca.");
        }
        if (rawBytes.length > MAX_RAW_BYTES) {
            throw new DomainException("Ukuran foto profil maksimal 5 MB.");
        }
        String normalizedMime = normalizeContentType(contentType, fileName);
        if (!ALLOWED_MIME.contains(normalizedMime)) {
            throw new DomainException("Format foto tidak didukung. Gunakan JPG, PNG, atau WebP.");
        }

        NormalizedAvatar normalized = normalizeAvatarImage(normalizedMime, rawBytes);
        if (normalized.bytes().length > MAX_STORED_BYTES) {
            throw new DomainException("Ukuran foto profil setelah diproses melebihi batas 512 KB.");
        }

        String updatedAt = Instant.now().toString();
        String safeActor = (actor == null || actor.isBlank()) ? "system" : actor.trim();
        repository.upsert(ownerType, ownerId, normalized.contentType(), normalized.bytes(), updatedAt, safeActor);

        String action = ownerType == OwnerType.MEMBER ? "MEMBER_PHOTO_UPDATED" : "USER_PHOTO_UPDATED";
        String entityType = ownerType == OwnerType.MEMBER ? "MEMBER" : "USER";
        long kb = Math.max(1L, Math.round(normalized.bytes().length / 1024.0));
        auditLogService.record(safeActor, action, entityType, String.valueOf(ownerId),
                "Unggah foto profil (" + normalized.contentType() + ", " + kb + " KB)");
        return updatedAt;
    }

    private void removePhoto(OwnerType ownerType, Long ownerId, String actor) {
        if (ownerId == null || ownerId <= 0) {
            throw new DomainException("Pemilik foto profil tidak valid.");
        }
        boolean removed = repository.deleteByOwner(ownerType, ownerId);
        if (removed) {
            String safeActor = (actor == null || actor.isBlank()) ? "system" : actor.trim();
            String action = ownerType == OwnerType.MEMBER ? "MEMBER_PHOTO_REMOVED" : "USER_PHOTO_REMOVED";
            String entityType = ownerType == OwnerType.MEMBER ? "MEMBER" : "USER";
            auditLogService.record(safeActor, action, entityType, String.valueOf(ownerId),
                    "Hapus foto profil (kembali ke gambar inisial)");
        }
    }

    private NormalizedAvatar normalizeAvatarImage(String contentType, byte[] rawBytes) {
        BufferedImage src;
        try {
            src = ImageIO.read(new ByteArrayInputStream(rawBytes));
        } catch (IOException ex) {
            src = null;
        }

        if (src == null) {
            if ("image/webp".equals(contentType) && rawBytes.length <= MAX_STORED_BYTES) {
                return new NormalizedAvatar("image/webp", rawBytes);
            }
            throw new DomainException("File gambar tidak valid atau rusak. Gunakan foto JPG/PNG.");
        }

        int w = src.getWidth();
        int h = src.getHeight();
        int side = Math.min(w, h);
        int cropX = (w - side) / 2;
        int cropY = (h - side) / 2;
        int targetSize = Math.max(1, Math.min(side, AVATAR_SIZE_PX));

        BufferedImage square = new BufferedImage(targetSize, targetSize, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = square.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, targetSize, targetSize);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(src, 0, 0, targetSize, targetSize, cropX, cropY, cropX + side, cropY + side, null);
        } finally {
            g.dispose();
        }

        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            return new NormalizedAvatar(contentType, rawBytes);
        }
        ImageWriter writer = writers.next();
        try (ByteArrayOutputStream out = new ByteArrayOutputStream();
             ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(ios);
            ImageWriteParam param = writer.getDefaultWriteParam();
            if (param.canWriteCompressed()) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(JPEG_QUALITY);
            }
            writer.write(null, new IIOImage(square, null, null), param);
            ios.flush();
            return new NormalizedAvatar("image/jpeg", out.toByteArray());
        } catch (IOException ex) {
            throw new DomainException("Gagal memproses foto profil: " + ex.getMessage());
        } finally {
            writer.dispose();
        }
    }

    private String normalizeContentType(String mime, String fileName) {
        if (mime != null) {
            String m = mime.toLowerCase(Locale.ROOT).trim();
            if ("image/jpg".equals(m)) return "image/jpeg";
            if (ALLOWED_MIME.contains(m)) return m;
        }
        String lower = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT).trim();
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".webp")) return "image/webp";
        return mime == null ? "" : mime.toLowerCase(Locale.ROOT).trim();
    }

    public static String computeInitials(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return "?";
        }
        String withoutTitle = fullName.split(",", 2)[0].trim();
        if (withoutTitle.isEmpty()) {
            withoutTitle = fullName.trim();
        }
        String[] rawTokens = withoutTitle.split("\\s+");
        List<String> tokens = new ArrayList<>();
        for (String tok : rawTokens) {
            if (!tok.isEmpty() && Character.isLetterOrDigit(tok.codePointAt(0))) {
                tokens.add(tok);
            }
        }
        if (tokens.isEmpty()) {
            return "?";
        }
        if (tokens.size() == 1) {
            String word = tokens.getFirst();
            String upper = word.toUpperCase(Locale.ROOT);
            return upper.length() >= 2 ? upper.substring(0, 2) : upper;
        }
        String first = tokens.getFirst().substring(0, 1).toUpperCase(Locale.ROOT);
        String last = tokens.getLast().substring(0, 1).toUpperCase(Locale.ROOT);
        return first + last;
    }

    public static int colorIndexFor(String key) {
        String normalized = key == null ? "" : key.trim().toLowerCase(Locale.ROOT);
        return Math.floorMod(normalized.hashCode(), AVATAR_COLOR_COUNT);
    }

    private record NormalizedAvatar(String contentType, byte[] bytes) {}
}
