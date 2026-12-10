package com.mindcanvas.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mindcanvas.exception.InvalidRequestException;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class ImageValidatorTest {

    private final ImageValidator validator = new ImageValidator();

    private static byte[] png(int width, int height, boolean drawStroke) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, width, height);
        if (drawStroke) {
            graphics.setColor(Color.BLACK);
            graphics.fillRect(width / 4, height / 4, width / 2, height / 2);
        }
        graphics.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    @Test
    void acceptsDecodablePngRegardlessOfFilename() throws IOException {
        ValidatedImage valid = validator.validate(png(512, 512, true), "looks-like.txt");
        assertThat(valid.contentType()).isEqualTo("image/png");
        assertThat(valid.extension()).isEqualTo("png");
        assertThat(valid.width()).isEqualTo(512);
        assertThat(valid.height()).isEqualTo(512);
        assertThat(valid.originalFilename()).isEqualTo("looks-like.txt");
    }

    @Test
    void rejectsImagesSmallerThan256Pixels() throws IOException {
        assertThatThrownBy(() -> validator.validate(png(128, 128, true), "small.png"))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("256");
    }

    @Test
    void rejectsCorruptAndNonImageContent() {
        assertThatThrownBy(() -> validator.validate("not an image".getBytes(StandardCharsets.UTF_8), "x.png"))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> validator.validate(new byte[] {}, "empty.png"))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void rejectsFilesOverTenMebibytesBeforeDecoding() {
        byte[] tooLarge = new byte[ImageValidator.MAX_FILE_BYTES + 1];
        assertThatThrownBy(() -> validator.validate(tooLarge, "large.png"))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("10 MiB");
    }

    @Test
    void rejectsPixelCountAboveTwentyMillionFromHeader() {
        byte[] pngHeader = pngWithDimensions(6000, 4000);
        assertThatThrownBy(() -> validator.validate(pngHeader, "huge.png"))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("2000 万");
    }

    @Test
    void rejectsPngWithAnimationControlChunk() throws IOException {
        byte[] animated = insertAnimationControlChunk(png(512, 512, true));
        assertThatThrownBy(() -> validator.validate(animated, "animated.png"))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("动图");
    }

    /** Builds a PNG signature + IHDR + IEND; enough for header-only validation. */
    private static byte[] pngWithDimensions(int width, int height) {
        byte[] signature = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
        byte[] ihdrData = new byte[13];
        writeInt(ihdrData, 0, width);
        writeInt(ihdrData, 4, height);
        ihdrData[8] = 8;  // bit depth
        ihdrData[9] = 2;  // truecolour
        byte[] ihdr = chunk("IHDR", ihdrData);
        byte[] iend = chunk("IEND", new byte[0]);

        byte[] result = new byte[signature.length + ihdr.length + iend.length];
        System.arraycopy(signature, 0, result, 0, signature.length);
        System.arraycopy(ihdr, 0, result, signature.length, ihdr.length);
        System.arraycopy(iend, 0, result, signature.length + ihdr.length, iend.length);
        return result;
    }

    private static byte[] insertAnimationControlChunk(byte[] png) {
        int ihdrEnd = 8 + 8 + 13 + 4; // signature + IHDR length/type/data/crc
        byte[] animationData = new byte[8];
        writeInt(animationData, 0, 2); // num_frames
        writeInt(animationData, 4, 0); // num_plays
        byte[] acTL = chunk("acTL", animationData);
        byte[] result = new byte[png.length + acTL.length];
        System.arraycopy(png, 0, result, 0, ihdrEnd);
        System.arraycopy(acTL, 0, result, ihdrEnd, acTL.length);
        System.arraycopy(png, ihdrEnd, result, ihdrEnd + acTL.length, png.length - ihdrEnd);
        return result;
    }

    private static byte[] chunk(String type, byte[] data) {
        byte[] result = new byte[4 + 4 + data.length + 4];
        writeInt(result, 0, data.length);
        byte[] typeBytes = type.getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(typeBytes, 0, result, 4, 4);
        System.arraycopy(data, 0, result, 8, data.length);
        CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        writeInt(result, 8 + data.length, (int) crc.getValue());
        return result;
    }

    private static void writeInt(byte[] target, int offset, int value) {
        target[offset] = (byte) (value >>> 24);
        target[offset + 1] = (byte) (value >>> 16);
        target[offset + 2] = (byte) (value >>> 8);
        target[offset + 3] = (byte) value;
    }
}
