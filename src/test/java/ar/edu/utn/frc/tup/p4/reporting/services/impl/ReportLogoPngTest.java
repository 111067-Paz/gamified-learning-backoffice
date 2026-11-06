package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests of the redrawing of the organization logo as PNG. */
@Tag("unit")
@DisplayName("ReportLogoPng")
class ReportLogoPngTest {

    private static final String PNG_PREFIX = "data:image/png;base64,";

    private static final String SVG = "<svg xmlns='http://www.w3.org/2000/svg' width='40' height='20'>"
            + "<rect width='40' height='20' fill='#c00'/></svg>";

    private static String dataUrl(final String type, final byte[] bytes) {
        return "data:image/" + type + ";base64," + Base64.getEncoder().encodeToString(bytes);
    }

    private static BufferedImage decode(final String pngDataUrl) throws IOException {
        assertTrue(pngDataUrl.startsWith(PNG_PREFIX));
        return ImageIO.read(new ByteArrayInputStream(
                Base64.getDecoder().decode(pngDataUrl.substring(PNG_PREFIX.length()))));
    }

    @Test
    @DisplayName("A PNG stays as it is")
    void toPngDataUrl_png_returnsSameValue() throws IOException {
        // GIVEN
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB), "png", out);
        final String png = dataUrl("png", out.toByteArray());
        // WHEN / THEN
        assertSame(png, ReportLogoPng.toPngDataUrl(png));
    }

    @Test
    @DisplayName("An SVG is redrawn as PNG keeping its proportion")
    void toPngDataUrl_svg_returnsPngWithSameRatio() throws IOException {
        // GIVEN
        final String svg = dataUrl("svg+xml", SVG.getBytes(StandardCharsets.UTF_8));
        // WHEN
        final BufferedImage image = decode(ReportLogoPng.toPngDataUrl(svg));
        // THEN
        assertNotNull(image);
        assertEquals(2, image.getWidth() / image.getHeight());
    }

    @Test
    @DisplayName("An SVG does not read files outside of it")
    void toPngDataUrl_svgWithExternalImage_doesNotFail() {
        // GIVEN
        final String svg = "<svg xmlns='http://www.w3.org/2000/svg' "
                + "xmlns:xlink='http://www.w3.org/1999/xlink' width='10' height='10'>"
                + "<image xlink:href='file:///etc/passwd' width='10' height='10'/></svg>";
        // WHEN / THEN: a PNG or null, never an exception
        ReportLogoPng.toPngDataUrl(dataUrl("svg+xml", svg.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    @DisplayName("A broken SVG, a broken WebP and anything else give null")
    void toPngDataUrl_unreadableOrUnknown_returnsNull() {
        // GIVEN / WHEN / THEN
        assertNull(ReportLogoPng.toPngDataUrl(dataUrl("svg+xml", "no xml".getBytes(StandardCharsets.UTF_8))));
        assertNull(ReportLogoPng.toPngDataUrl(dataUrl("webp", new byte[] {1, 2, 3})));
        assertNull(ReportLogoPng.toPngDataUrl("not a data url"));
        assertNull(ReportLogoPng.toPngDataUrl(null));
    }

    @Test
    @DisplayName("A JPEG is redrawn as PNG")
    void toPngDataUrl_jpeg_returnsPng() throws IOException {
        // GIVEN
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(8, 4, BufferedImage.TYPE_INT_RGB), "jpg", out);
        // WHEN
        final BufferedImage image = decode(ReportLogoPng.toPngDataUrl(dataUrl("jpeg", out.toByteArray())));
        // THEN
        assertEquals(8, image.getWidth());
    }
}
