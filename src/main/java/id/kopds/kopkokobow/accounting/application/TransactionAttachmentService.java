package id.kopds.kopkokobow.accounting.application;

import id.kopds.kopkokobow.accounting.domain.TransactionAttachment;
import id.kopds.kopkokobow.accounting.domain.TransactionAttachmentRepository;
import id.kopds.kopkokobow.shared.domain.DomainException;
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
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Service
public class TransactionAttachmentService {

    public static final long MAX_RAW_BYTES = 10L * 1024 * 1024;
    public static final long MAX_STORED_BYTES = 5L * 1024 * 1024;
    public static final int MAX_IMAGE_DIM = 1600;
    private static final float JPEG_QUALITY = 0.80f;

    private static final Set<String> ALLOWED_MIME = Set.of(
            "image/jpeg", "image/png", "image/webp", "application/pdf"
    );

    private final TransactionAttachmentRepository repository;
    private final PeriodLockGuard periodLockGuard;
    private final AuditLogService auditLogService;

    public TransactionAttachmentService(
            TransactionAttachmentRepository repository,
            PeriodLockGuard periodLockGuard,
            AuditLogService auditLogService
    ) {
        this.repository = repository;
        this.periodLockGuard = periodLockGuard;
        this.auditLogService = auditLogService;
    }

    @Transactional
    public TransactionAttachment attach(Long journalId, Long expenseRequestId, AttachmentUpload upload, String actor) {
        if (journalId == null && expenseRequestId == null) {
            throw new DomainException("Lampiran harus terhubung ke jurnal atau pengeluaran.");
        }
        if (journalId != null) {
            repository.findJournalEntryDateByJournalId(journalId)
                    .ifPresent(periodLockGuard::assertWritable);
        }
        if (upload == null || upload.bytes() == null || upload.bytes().length == 0) {
            throw new DomainException("File bukti kosong atau tidak terbaca.");
        }
        if (upload.bytes().length > MAX_RAW_BYTES) {
            throw new DomainException("Ukuran file bukti maksimal 10 MB sebelum dikompresi.");
        }

        String rawName = (upload.fileName() == null || upload.fileName().isBlank())
                ? "bukti-nota"
                : upload.fileName().trim();
        String contentType = normalizeContentType(upload.contentType(), rawName);
        if (!ALLOWED_MIME.contains(contentType)) {
            throw new DomainException("Format file tidak didukung. Gunakan foto JPG/PNG/WebP atau PDF.");
        }

        String storedName = rawName;
        String storedType = contentType;
        byte[] storedBytes = upload.bytes();

        if ("image/jpeg".equals(contentType) || "image/png".equals(contentType)) {
            CompressedImage compressed = tryCompressImage(upload.bytes());
            if (compressed != null && (compressed.resized() || compressed.bytes().length < upload.bytes().length)) {
                storedBytes = compressed.bytes();
                storedType = "image/jpeg";
                if (rawName.toLowerCase(Locale.ROOT).endsWith(".png")) {
                    storedName = rawName.substring(0, rawName.length() - 4) + ".jpg";
                }
            }
        }

        if (storedBytes.length > MAX_STORED_BYTES) {
            throw new DomainException("Ukuran file bukti setelah dikompresi melebihi batas 5 MB.");
        }

        return repository.insert(journalId, expenseRequestId, storedName, storedType, storedBytes, actor);
    }

    @Transactional
    public void attachAll(Long journalId, Long expenseRequestId, List<AttachmentUpload> uploads, String actor) {
        if (uploads == null || uploads.isEmpty()) return;
        for (AttachmentUpload upload : uploads) {
            attach(journalId, expenseRequestId, upload, actor);
        }
    }

    public List<TransactionAttachment> listForJournal(Long journalId) {
        return repository.findByJournalId(journalId);
    }

    public List<TransactionAttachment> listForExpense(Long expenseRequestId) {
        return repository.findByExpenseRequestId(expenseRequestId);
    }

    public Optional<byte[]> loadContent(Long attachmentId) {
        return repository.findContentById(attachmentId);
    }

    public Map<Long, Integer> countByJournalIds(Collection<Long> journalIds) {
        return repository.countByJournalIds(journalIds);
    }

    public Map<Long, Integer> countByExpenseRequestIds(Collection<Long> expenseRequestIds) {
        return repository.countByExpenseRequestIds(expenseRequestIds);
    }

    @Transactional
    public void linkExpenseAttachmentsToJournal(Long expenseRequestId, Long journalId) {
        repository.linkExpenseAttachmentsToJournal(expenseRequestId, journalId);
    }

    @Transactional
    public void deleteAttachment(Long attachmentId) {
        deleteAttachment(attachmentId, "system", "Dihapus pengguna");
    }

    @Transactional
    public void deleteAttachment(Long attachmentId, String actor, String reason) {
        var entryDateOpt = repository.findJournalEntryDateByAttachmentId(attachmentId);
        entryDateOpt.ifPresent(periodLockGuard::assertWritable);
        repository.softDeleteById(attachmentId, actor, reason);
        String entityId = entryDateOpt.map(PeriodLockGuard::periodKey).orElse("ATT-" + attachmentId);
        auditLogService.record(
                actor,
                "ATTACHMENT_DELETED",
                "ATTACHMENT",
                entityId,
                "Hapus lampiran #" + attachmentId + " (soft-delete) • Alasan: "
                        + (reason == null || reason.isBlank() ? "-" : reason.trim())
        );
    }

    private String normalizeContentType(String mime, String fileName) {
        if (mime != null) {
            String m = mime.toLowerCase(Locale.ROOT).trim();
            if ("image/jpg".equals(m)) return "image/jpeg";
            if (ALLOWED_MIME.contains(m)) return m;
        }
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".pdf")) return "application/pdf";
        return mime == null ? "" : mime.toLowerCase(Locale.ROOT).trim();
    }

    private CompressedImage tryCompressImage(byte[] input) {
        try {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(input));
            if (src == null) return null;

            int w = src.getWidth();
            int h = src.getHeight();
            boolean resized = false;
            int tw = w;
            int th = h;
            if (Math.max(w, h) > MAX_IMAGE_DIM) {
                double scale = (double) MAX_IMAGE_DIM / Math.max(w, h);
                tw = Math.max(1, (int) Math.round(w * scale));
                th = Math.max(1, (int) Math.round(h * scale));
                resized = true;
            }

            BufferedImage rgb = new BufferedImage(tw, th, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = rgb.createGraphics();
            try {
                g.setColor(Color.WHITE);
                g.fillRect(0, 0, tw, th);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                g.drawImage(src, 0, 0, tw, th, null);
            } finally {
                g.dispose();
            }

            Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
            if (!writers.hasNext()) return null;
            ImageWriter writer = writers.next();
            try (ByteArrayOutputStream out = new ByteArrayOutputStream();
                 ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
                writer.setOutput(ios);
                ImageWriteParam param = writer.getDefaultWriteParam();
                if (param.canWriteCompressed()) {
                    param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                    param.setCompressionQuality(JPEG_QUALITY);
                }
                writer.write(null, new IIOImage(rgb, null, null), param);
                ios.flush();
                return new CompressedImage(out.toByteArray(), resized);
            } finally {
                writer.dispose();
            }
        } catch (IOException e) {
            return null;
        }
    }

    private record CompressedImage(byte[] bytes, boolean resized) {}

    public record AttachmentUpload(String fileName, String contentType, byte[] bytes) {}
}
