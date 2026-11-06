package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.batik.bridge.EmbededExternalResourceSecurity;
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

    /** Longest side of a WebP that is decoded, in pixels. */
    private static final int MAX_SIDE = 2048;

    /** Kind of image that needs no redrawing. */
    private static final String PNG_KIND = "png";

    /** Kind of image that is redrawn by Batik. */
    private static final String SVG_KIND = "svg+xml";

    /** Prefix of the PNG data URL. */
    private static final String PNG_PREFIX = "data:image/png;base64,";

    /** Logo formats, the same SYS-07 accepts (SystemSettingRules). */
    private static final Pattern LOGO_DATA_URL = Pattern.compile(
            "^data:image/(svg\\+xml|png|webp);base64,([A-Za-z0-9+/=]+)$");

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
        if (PNG_KIND.equals(kind)) {
            return dataUrl;
        }
        try {
            final byte[] bytes = Base64.getDecoder().decode(matcher.group(BYTES_GROUP));
            final byte[] png = SVG_KIND.equals(kind) ? fromSvg(bytes) : fromWebp(bytes);
            return PNG_PREFIX + Base64.getEncoder().encodeToString(png);
        } catch (IOException | TranscoderException | RuntimeException unreadable) {
            log.warn("The {} logo of organization {} could not be drawn as PNG: "
                    + "left out of the report", kind, organizationId, unreadable);
            return null;
        }
    }

    // A WebP, read by ImageIO through the TwelveMonkeys plugin. Its size is
    // read first: a small file can declare an image too big to decode.
    private static byte[] fromWebp(final byte[] bytes) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            final Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new IOException("No reader for the image");
            }
            final ImageReader reader = readers.next();
            try {
                reader.setInput(input);
                if (reader.getWidth(0) > MAX_SIDE || reader.getHeight(0) > MAX_SIDE) {
                    throw new IOException("Image larger than " + MAX_SIDE + " pixels");
                }
                final BufferedImage image = reader.read(0);
                final ByteArrayOutputStream out = new ByteArrayOutputStream();
                ImageIO.write(image, PNG_KIND, out);
                return out.toByteArray();
            } finally {
                reader.dispose();
            }
        }
    }

    // An SVG, redrawn 640 wide and at most 640 high, keeping its ratio.
    // It reads no files or URLs and runs no scripts.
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
     * Batik transcoder that only takes what the SVG carries inside (data
     * URLs): no files, no network and no scripts.
     */
    private static final class SandboxedPngTranscoder extends PNGTranscoder {

        @Override
        protected UserAgent createUserAgent() {
            return new SVGAbstractTranscoderUserAgent() {
                @Override
                public ExternalResourceSecurity getExternalResourceSecurity(
                        final ParsedURL resource, final ParsedURL document) {
                    return new EmbededExternalResourceSecurity(resource);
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
