package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.batik.transcoder.TranscoderException;
import org.apache.batik.transcoder.TranscoderInput;
import org.apache.batik.transcoder.TranscoderOutput;
import org.apache.batik.transcoder.image.PNGTranscoder;
import org.apache.batik.bridge.UserAgent;
import org.apache.batik.bridge.NoLoadExternalResourceSecurity;
import org.apache.batik.bridge.NoLoadScriptSecurity;
import org.apache.batik.bridge.ExternalResourceSecurity;
import org.apache.batik.bridge.ScriptSecurity;
import org.apache.batik.util.ParsedURL;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the organization logo into a PNG data URL, the only format the PDF
 * and the Excel draw. SYS-07 also allows SVG and WebP, which are redrawn here.
 * A logo that cannot be redrawn gives null, never a failure of the report.
 */
@Slf4j
final class ReportLogoPng {

    /** Widest the redrawn logo is, in pixels; the height follows the ratio. */
    private static final float RASTER_WIDTH = 640f;

    /** Kind of image that needs no redrawing. */
    private static final String PNG_KIND = "png";

    /** Prefix of the PNG data URL. */
    private static final String PNG_PREFIX = "data:image/png;base64,";

    /** Logo as SYS-07 stores it: a base64 data URL. */
    private static final Pattern LOGO_DATA_URL = Pattern.compile(
            "^data:image/(svg\\+xml|png|webp|jpeg|jpg);base64,([A-Za-z0-9+/=]+)$");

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
     * @return a PNG data URL, or null when there is no logo or it is unreadable
     */
    static String toPngDataUrl(final String dataUrl) {
        if (dataUrl == null) {
            return null;
        }
        final Matcher matcher = LOGO_DATA_URL.matcher(dataUrl);
        if (!matcher.matches()) {
            log.warn("The organization logo is not an image data URL: left out of the report");
            return null;
        }
        final String kind = matcher.group(KIND_GROUP);
        if (PNG_KIND.equals(kind)) {
            return dataUrl;
        }
        try {
            final byte[] bytes = Base64.getDecoder().decode(matcher.group(BYTES_GROUP));
            final byte[] png = switch (kind) {
                case "svg+xml" -> fromSvg(bytes);
                default -> fromRaster(bytes);
            };
            return PNG_PREFIX + Base64.getEncoder().encodeToString(png);
        } catch (IOException | TranscoderException | RuntimeException unreadable) {
            log.warn("The organization logo ({}) could not be drawn as PNG: left out of the report",
                    kind, unreadable);
            return null;
        }
    }

    // A WebP or JPEG, read by ImageIO (WebP through the TwelveMonkeys plugin).
    private static byte[] fromRaster(final byte[] bytes) throws IOException {
        final BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
        if (image == null) {
            throw new IOException("No reader for the image");
        }
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    // An SVG, redrawn without reading files, URLs or running scripts.
    private static byte[] fromSvg(final byte[] bytes) throws TranscoderException {
        final PNGTranscoder transcoder = new SandboxedPngTranscoder();
        transcoder.addTranscodingHint(PNGTranscoder.KEY_WIDTH, RASTER_WIDTH);
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        transcoder.transcode(new TranscoderInput(new ByteArrayInputStream(bytes)),
                new TranscoderOutput(out));
        return out.toByteArray();
    }

    /** Batik transcoder that loads nothing from outside the SVG. */
    private static final class SandboxedPngTranscoder extends PNGTranscoder {

        @Override
        protected UserAgent createUserAgent() {
            return new SVGAbstractTranscoderUserAgent() {
                @Override
                public ExternalResourceSecurity getExternalResourceSecurity(
                        final ParsedURL resource, final ParsedURL document) {
                    return new NoLoadExternalResourceSecurity();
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
