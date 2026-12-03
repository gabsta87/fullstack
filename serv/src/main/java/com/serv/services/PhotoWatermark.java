package com.serv.services;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

/**
 * The site logo, faint and centered, drawn on the public photos of the advertisers: a copied photo shows where it
 * comes from (sites that copy whole galleries), while the photo stays easy to see. Announced in the advertisers'
 * terms (WORKER_TERMS, photos). Certification photos are private: never marked. Videos get the same logo when
 * they are re-encoded (FfmpegVideoTranscoder).
 */
public final class PhotoWatermark {

    /** Logo with a transparent background (resources/watermark). */
    public static final String LOGO = "/watermark/venus-logo.png";
    /** Opacity of the logo: visible on a copy, light enough not to hide the photo. */
    public static final float OPACITY = 0.22f;
    /** Size of the logo: this share of the shorter side of the photo. */
    public static final double SIZE = 0.45;

    private PhotoWatermark() {
    }

    /** Loaded once, at the first photo. */
    private static final class Logo {
        static final BufferedImage IMAGE = load();

        private static BufferedImage load() {
            try (InputStream in = PhotoWatermark.class.getResourceAsStream(LOGO)) {
                if (in == null) throw new IllegalStateException("Watermark logo missing: " + LOGO);
                return ImageIO.read(in);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    /** A copy of the photo (RGB, ready for JPEG) with the logo in its center; the photo given is not changed. */
    public static BufferedImage apply(BufferedImage photo) {
        int width = photo.getWidth();
        int height = photo.getHeight();
        BufferedImage marked = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = marked.createGraphics();
        try {
            // JPEG has no alpha channel: a transparent photo is flattened onto white
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, width, height);
            g.drawImage(photo, 0, 0, null);

            BufferedImage logo = Logo.IMAGE;
            int side = (int) Math.round(Math.min(width, height) * SIZE);
            int logoWidth = Math.max(1, side);
            int logoHeight = Math.max(1, (int) Math.round((double) logo.getHeight() * logoWidth / logo.getWidth()));
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, OPACITY));
            g.drawImage(logo, (width - logoWidth) / 2, (height - logoHeight) / 2, logoWidth, logoHeight, null);
        } finally {
            g.dispose();
        }
        return marked;
    }
}
