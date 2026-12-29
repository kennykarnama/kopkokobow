package id.kopds.kopkokobow.reporting.infrastructure;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/**
 * Shared compositor for official Koperasi DHS digital signatures + logo stamp.
 * Produces cached high-resolution transparent PNG bytes for 80mm PDF export
 * and Floyd-Steinberg dithered GS v 0 raster bytes for 80mm ESC/POS thermal printers.
 */
public final class ReceiptSignatureStampHelper {

    private static final Logger log = LoggerFactory.getLogger(ReceiptSignatureStampHelper.class);

    public static final String LOGO_PATH = "/META-INF/resources/images/koperasi-dhs-logo.png";
    public static final String SIG_BENDAHARA_PATH = "/META-INF/resources/images/ttd-bendahara-dewa-yoga.png";
    public static final String SIG_KETUA_PATH = "/META-INF/resources/images/ttd-ketua-gede-suweca.png";

    private static final int KM_PDF_W = 448;
    private static final int KM_PDF_H = 192;
    private static final int KK_PDF_W = 768;
    private static final int KK_PDF_H = 208;

    private static final int KM_ESC_W = 224; // 28 bytes wide (distinct from 160x160 header logo)
    private static final int KM_ESC_H = 96;
    private static final int KK_ESC_W = 384; // 48 bytes wide
    private static final int KK_ESC_H = 104;

    private static volatile byte[] cachedKmPdfPng;
    private static volatile byte[] cachedKkPdfPng;
    private static volatile byte[] cachedKmEscPos;
    private static volatile byte[] cachedKkEscPos;

    private ReceiptSignatureStampHelper() {
    }

    public static byte[] getKmSigStampPdfPng() {
        byte[] cached = cachedKmPdfPng;
        if (cached != null) return cached;
        synchronized (ReceiptSignatureStampHelper.class) {
            if (cachedKmPdfPng == null) {
                cachedKmPdfPng = encodePng(renderBendaharaStampedImage(KM_PDF_W, KM_PDF_H, true, 0.34f));
            }
            return cachedKmPdfPng;
        }
    }

    public static byte[] getKkSigStampPdfPng() {
        byte[] cached = cachedKkPdfPng;
        if (cached != null) return cached;
        synchronized (ReceiptSignatureStampHelper.class) {
            if (cachedKkPdfPng == null) {
                cachedKkPdfPng = encodePng(renderKetuaBendaharaStampedImage(KK_PDF_W, KK_PDF_H, true, 0.34f));
            }
            return cachedKkPdfPng;
        }
    }

    public static byte[] getKmSigStampEscPos() {
        byte[] cached = cachedKmEscPos;
        if (cached != null) return cached;
        synchronized (ReceiptSignatureStampHelper.class) {
            if (cachedKmEscPos == null) {
                BufferedImage img = renderBendaharaStampedImage(KM_ESC_W, KM_ESC_H, false, 0.42f);
                cachedKmEscPos = encodeRasterEscPos(img);
            }
            return cachedKmEscPos;
        }
    }

    public static byte[] getKkSigStampEscPos() {
        byte[] cached = cachedKkEscPos;
        if (cached != null) return cached;
        synchronized (ReceiptSignatureStampHelper.class) {
            if (cachedKkEscPos == null) {
                BufferedImage img = renderKetuaBendaharaStampedImage(KK_ESC_W, KK_ESC_H, false, 0.42f);
                cachedKkEscPos = encodeRasterEscPos(img);
            }
            return cachedKkEscPos;
        }
    }

    /**
     * Renders MODEL: KM (Bendahara Dewa Yoga signature + Koperasi logo stamp slightly left of center).
     */
    public static BufferedImage renderBendaharaStampedImage(
            int widthPx, int heightPx, boolean transparentBg, float stampAlpha
    ) {
        BufferedImage logo = loadImage(LOGO_PATH);
        BufferedImage sigBend = loadImage(SIG_BENDAHARA_PATH);
        if (logo == null && sigBend == null) {
            return null;
        }

        BufferedImage canvas = new BufferedImage(
                widthPx, heightPx, transparentBg ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB
        );
        Graphics2D g = canvas.createGraphics();
        try {
            if (!transparentBg) {
                g.setColor(Color.WHITE);
                g.fillRect(0, 0, widthPx, heightPx);
            }
            enableQualityHints(g);

            // Logo stamp slightly left of center
            if (logo != null) {
                int stampSize = (int) Math.round(heightPx * 0.88);
                int stampX = (int) Math.round(widthPx * 0.24 - stampSize * 0.22);
                int stampY = (heightPx - stampSize) / 2;
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, clampAlpha(stampAlpha)));
                g.drawImage(logo, stampX, stampY, stampSize, stampSize, null);
            }

            // Bendahara signature crisp on top, centered-right
            if (sigBend != null) {
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0f));
                int maxW = (int) Math.round(widthPx * 0.72);
                int maxH = (int) Math.round(heightPx * 0.78);
                int[] fit = fitAspect(sigBend.getWidth(), sigBend.getHeight(), maxW, maxH);
                int sx = (int) Math.round(widthPx * 0.56 - fit[0] / 2.0);
                int sy = (heightPx - fit[1]) / 2;
                g.drawImage(sigBend, sx, sy, fit[0], fit[1], null);
            }
        } finally {
            g.dispose();
        }
        return canvas;
    }

    /**
     * Renders MODEL: KK (Ketua Gede Suweca left + centered Koperasi logo stamp + Bendahara Dewa Yoga right).
     */
    public static BufferedImage renderKetuaBendaharaStampedImage(
            int widthPx, int heightPx, boolean transparentBg, float stampAlpha
    ) {
        BufferedImage logo = loadImage(LOGO_PATH);
        BufferedImage sigKetua = loadImage(SIG_KETUA_PATH);
        BufferedImage sigBend = loadImage(SIG_BENDAHARA_PATH);
        if (logo == null && sigKetua == null && sigBend == null) {
            return null;
        }

        BufferedImage canvas = new BufferedImage(
                widthPx, heightPx, transparentBg ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB
        );
        Graphics2D g = canvas.createGraphics();
        try {
            if (!transparentBg) {
                g.setColor(Color.WHITE);
                g.fillRect(0, 0, widthPx, heightPx);
            }
            enableQualityHints(g);

            // Centered Koperasi logo stamp overlapping both columns (matching physical blanko)
            if (logo != null) {
                int stampSize = (int) Math.round(heightPx * 0.88);
                int stampX = (widthPx - stampSize) / 2;
                int stampY = (heightPx - stampSize) / 2;
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, clampAlpha(stampAlpha)));
                g.drawImage(logo, stampX, stampY, stampSize, stampSize, null);
            }

            int halfW = widthPx / 2;
            int maxW = (int) Math.round(halfW * 0.86);
            int maxH = (int) Math.round(heightPx * 0.78);
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0f));

            // Ketua (I Gede Suweca) on left half
            if (sigKetua != null) {
                int[] fit = fitAspect(sigKetua.getWidth(), sigKetua.getHeight(), maxW, maxH);
                int kx = (halfW - fit[0]) / 2;
                int ky = (heightPx - fit[1]) / 2;
                g.drawImage(sigKetua, kx, ky, fit[0], fit[1], null);
            }

            // Bendahara (I Dewa Putu Ariyoga) on right half
            if (sigBend != null) {
                int[] fit = fitAspect(sigBend.getWidth(), sigBend.getHeight(), maxW, maxH);
                int bx = halfW + (halfW - fit[0]) / 2;
                int by = (heightPx - fit[1]) / 2;
                g.drawImage(sigBend, bx, by, fit[0], fit[1], null);
            }
        } finally {
            g.dispose();
        }
        return canvas;
    }

    /**
     * Converts a white-background BufferedImage into ESC/POS GS v 0 raster graphics bytes.
     * Width is rounded to a multiple of 8 pixels. Dark signature strokes stay solid black;
     * lighter stamp colors are Floyd-Steinberg dithered.
     */
    public static byte[] encodeRasterEscPos(BufferedImage src) {
        if (src == null || src.getWidth() <= 0 || src.getHeight() <= 0) {
            return new byte[0];
        }
        int width = Math.max(8, (src.getWidth() / 8) * 8);
        int height = src.getHeight();

        BufferedImage img = src;
        if (img.getWidth() != width || img.getType() != BufferedImage.TYPE_INT_RGB) {
            BufferedImage rgb = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = rgb.createGraphics();
            try {
                g.setColor(Color.WHITE);
                g.fillRect(0, 0, width, height);
                enableQualityHints(g);
                g.drawImage(src, 0, 0, width, height, null);
            } finally {
                g.dispose();
            }
            img = rgb;
        }

        double[][] gray = new double[height][width];
        boolean[][] forceBlack = new boolean[height][width];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int rgb = img.getRGB(x, y);
                int r = (rgb >> 16) & 0xFF;
                int gr = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                double luma = 0.299 * r + 0.587 * gr + 0.114 * b;
                if (luma <= 115.0) {
                    gray[y][x] = 0.0;
                    forceBlack[y][x] = true;
                } else if (luma >= 246.0) {
                    gray[y][x] = 255.0;
                } else {
                    gray[y][x] = luma;
                }
            }
        }

        boolean[][] mono = new boolean[height][width];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (forceBlack[y][x]) {
                    mono[y][x] = true;
                    continue;
                }
                double oldVal = gray[y][x];
                double newVal = oldVal < 165.0 ? 0.0 : 255.0;
                mono[y][x] = (newVal == 0.0);
                double err = oldVal - newVal;
                if (x + 1 < width && !forceBlack[y][x + 1]) {
                    gray[y][x + 1] += err * (7.0 / 16.0);
                }
                if (y + 1 < height) {
                    if (x - 1 >= 0 && !forceBlack[y + 1][x - 1]) {
                        gray[y + 1][x - 1] += err * (3.0 / 16.0);
                    }
                    if (!forceBlack[y + 1][x]) {
                        gray[y + 1][x] += err * (5.0 / 16.0);
                    }
                    if (x + 1 < width && !forceBlack[y + 1][x + 1]) {
                        gray[y + 1][x + 1] += err * (1.0 / 16.0);
                    }
                }
            }
        }

        int widthBytes = width / 8;
        ByteArrayOutputStream out = new ByteArrayOutputStream(8 + widthBytes * height + 1);
        out.write(0x1D);
        out.write(0x76);
        out.write(0x30);
        out.write(0x00);
        out.write(widthBytes & 0xFF);
        out.write((widthBytes >> 8) & 0xFF);
        out.write(height & 0xFF);
        out.write((height >> 8) & 0xFF);

        for (int y = 0; y < height; y++) {
            for (int bx = 0; bx < widthBytes; bx++) {
                int b = 0;
                int xBase = bx * 8;
                for (int bit = 0; bit < 8; bit++) {
                    if (mono[y][xBase + bit]) {
                        b |= (1 << (7 - bit));
                    }
                }
                out.write(b);
            }
        }
        out.write(0x0A);
        return out.toByteArray();
    }

    private static byte[] encodePng(BufferedImage img) {
        if (img == null) {
            return new byte[0];
        }
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(img, "PNG", out);
            return out.toByteArray();
        } catch (Throwable t) {
            log.warn("Failed to encode stamped signature PNG: {}", t.getMessage());
            return new byte[0];
        }
    }

    private static BufferedImage loadImage(String resourcePath) {
        try (InputStream in = ReceiptSignatureStampHelper.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                log.warn("Receipt image resource not found: {}", resourcePath);
                return null;
            }
            return ImageIO.read(in);
        } catch (Throwable t) {
            log.warn("Unable to read receipt image {}: {}", resourcePath, t.getMessage());
            return null;
        }
    }

    private static int[] fitAspect(int srcW, int srcH, int maxW, int maxH) {
        if (srcW <= 0 || srcH <= 0) return new int[]{maxW, maxH};
        double scale = Math.min((double) maxW / srcW, (double) maxH / srcH);
        return new int[]{
                Math.max(1, (int) Math.round(srcW * scale)),
                Math.max(1, (int) Math.round(srcH * scale))
        };
    }

    private static float clampAlpha(float alpha) {
        return Math.max(0.05f, Math.min(1.0f, alpha));
    }

    private static void enableQualityHints(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    }
}
