package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.batik.bridge.ExternalResourceSecurity;
import org.apache.batik.bridge.NoLoadScriptSecurity;
import org.apache.batik.bridge.ScriptSecurity;
import org.apache.batik.bridge.UserAgent;
import org.apache.batik.transcoder.TranscoderException;
import org.apache.batik.transcoder.TranscoderInput;
import org.apache.batik.transcoder.TranscoderOutput;
import org.apache.batik.transcoder.image.PNGTranscoder;
import org.apache.batik.util.ParsedURL;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Iterator;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the organization logo into a PNG data URL, the only format the PDF
 * and the Excel draw. SYS-07 also allows SVG and WebP, which are redrawn here.
 * A logo that cannot be redrawn gives null, never a failure of the report.
 */
@Slf4j
final class ReportLogoPng {

    /** Side of the box an SVG is redrawn in, in pixels; the ratio is kept. */
    private static final float RASTER_BOX = 640f;

    /** Longest side of any raster that is decoded, in pixels. */
    private static final int MAX_SIDE = 2048;

    /** Most pixels of any raster that is decoded: 4 megapixels, 16 MB as ARGB. */
    private static final long MAX_PIXELS = 4_000_000L;

    /** Kind of image that needs no redrawing. */
    private static final String PNG_KIND = "png";

    /** Kind of image that is redrawn by Batik. */
    private static final String SVG_KIND = "svg+xml";

    /** Prefix of the PNG data URL. */
    private static final String PNG_PREFIX = "data:image/png;base64,";

    /** Logo formats, the same SYS-07 accepts (SystemSettingRules). */
    private static final Pattern LOGO_DATA_URL = Pattern.compile(
            "^data:image/(svg\\+xml|png|webp);base64,([A-Za-z0-9+/=]+)$");

    /** An image a SVG carries inside: its type and its base64 bytes. */
    private static final Pattern EMBEDDED_IMAGE = Pattern.compile(
            "^data:image/(png|jpeg|gif|webp);base64,(.*)$", Pattern.DOTALL);

    /** Group of the pattern that holds the image kind. */
    private static final int KIND_GROUP = 1;

    /** Group of the pattern that holds the base64 bytes. */
    private static final int BYTES_GROUP = 2;

    private ReportLogoPng() {
        // Static pieces only: nothing to build.
    }

    /**
     * The logo as a PNG.
     *
     * @param dataUrl logo as a base64 data URL, or null
     * @param organizationId organization the logo belongs to, for the log
     * @return a PNG data URL, or null when there is no logo or it is unreadable
     */
    static String toPngDataUrl(final String dataUrl, final UUID organizationId) {
        if (dataUrl == null) {
            return null;
        }
        final Matcher matcher = LOGO_DATA_URL.matcher(dataUrl);
        if (!matcher.matches()) {
            log.warn("The logo of organization {} is not an SVG, PNG or WebP data URL: "
                    + "left out of the report", organizationId);
            return null;
        }
        final String kind = matcher.group(KIND_GROUP);
        try {
            final byte[] bytes = Base64.getDecoder().decode(matcher.group(BYTES_GROUP));
            if (PNG_KIND.equals(kind)) {
                requireWithinBudget(bytes);
                return dataUrl;
            }
            final byte[] png = SVG_KIND.equals(kind) ? fromSvg(bytes) : fromWebp(bytes);
            return PNG_PREFIX + Base64.getEncoder().encodeToString(png);
        } catch (IOException | TranscoderException | RuntimeException unreadable) {
            log.warn("The {} logo of organization {} could not be drawn as PNG: "
                    + "left out of the report", kind, organizationId, unreadable);
            return null;
        }
    }

    // A raster is decoded only after its header says it fits: a small, well
    // compressed file can declare an image too big to hold in memory. An image
    // whose header cannot be read is refused too.
    private static void requireWithinBudget(final byte[] bytes) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            final Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new IOException("No reader for the image");
            }
            final ImageReader reader = readers.next();
            try {
                reader.setInput(input);
                final long width = reader.getWidth(0);
                final long height = reader.getHeight(0);
                if (width > MAX_SIDE || height > MAX_SIDE || width * height > MAX_PIXELS) {
                    throw new IOException("Image of " + width + " x " + height
                            + " pixels is over the limit");
                }
            } finally {
                reader.dispose();
            }
        }
    }

    // A WebP, read by ImageIO through the TwelveMonkeys plugin.
    private static byte[] fromWebp(final byte[] bytes) throws IOException {
        requireWithinBudget(bytes);
        final BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
        if (image == null) {
            throw new IOException("No reader for the image");
        }
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, PNG_KIND, out);
        return out.toByteArray();
    }

    // An SVG, redrawn 640 wide and at most 640 high, keeping its ratio.
    // It reads no files or URLs and runs no scripts; an image it carries
    // inside is decoded only when its size was checked first.
    private static byte[] fromSvg(final byte[] bytes) throws TranscoderException {
        final PNGTranscoder transcoder = new SandboxedPngTranscoder();
        transcoder.addTranscodingHint(PNGTranscoder.KEY_WIDTH, RASTER_BOX);
        transcoder.addTranscodingHint(PNGTranscoder.KEY_MAX_HEIGHT, RASTER_BOX);
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        transcoder.transcode(new TranscoderInput(new ByteArrayInputStream(bytes)),
                new TranscoderOutput(out));
        return out.toByteArray();
    }

    /**
     * Lets Batik load an image the SVG carries inside only if it is a raster
     * (PNG, JPEG, GIF or WebP) in base64 whose size fits the budget. Anything
     * else, or anything that cannot be checked, is refused before Batik
     * decodes a single pixel of it.
     */
    private static final class EmbeddedImageSecurity implements ExternalResourceSecurity {

        /** The resource the SVG asks for. */
        private final ParsedURL requested;

        EmbeddedImageSecurity(final ParsedURL resource) {
            this.requested = resource;
        }

        @Override
        public void checkLoadExternalResource() {
            final Matcher matcher = EMBEDDED_IMAGE.matcher(String.valueOf(requested));
            if (!matcher.matches()) {
                throw new SecurityException("Only embedded PNG, JPEG, GIF or WebP images are allowed");
            }
            try {
                requireWithinBudget(Base64.getMimeDecoder().decode(matcher.group(BYTES_GROUP)));
            } catch (IOException | RuntimeException unverified) {
                throw new SecurityException("The embedded image is too large or cannot be checked",
                        unverified);
            }
        }
    }

    /**
     * Batik transcoder that only takes what the SVG carries inside, checked:
     * no files, no network and no scripts.
     */
    private static final class SandboxedPngTranscoder extends PNGTranscoder {

        @Override
        protected UserAgent createUserAgent() {
            return new SVGAbstractTranscoderUserAgent() {
                @Override
                public ExternalResourceSecurity getExternalResourceSecurity(
                        final ParsedURL resource, final ParsedURL document) {
                    return new EmbeddedImageSecurity(resource);
                }

                @Override
                public ScriptSecurity getScriptSecurity(final String type,
                        final ParsedURL script, final ParsedURL document) {
                    return new NoLoadScriptSecurity(type);
                }
            };
        }
    }
}
