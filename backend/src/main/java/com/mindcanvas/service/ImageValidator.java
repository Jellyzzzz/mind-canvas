package com.mindcanvas.service;

import com.mindcanvas.exception.InvalidRequestException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.Locale;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/**
 * Independent basic validation performed by Spring Boot before a file replaces
 * the current artwork. It never relies on the image service being available and
 * never trusts the filename or the multipart content type.
 */
@Component
public class ImageValidator {

    public static final int MAX_FILE_BYTES = 10 * 1024 * 1024;
    public static final long MAX_PIXELS = 20_000_000L;
    public static final int MIN_DIMENSION = 256;

    public ValidatedImage validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new InvalidRequestException("上传文件为空，字段名必须为 file");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new InvalidRequestException("文件超过 10 MiB 上限");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new InvalidRequestException("无法读取上传文件");
        }
        return validate(bytes, file.getOriginalFilename());
    }

    public ValidatedImage validate(byte[] bytes, String originalFilename) {
        if (bytes == null || bytes.length == 0) {
            throw new InvalidRequestException("上传文件为空，字段名必须为 file");
        }
        if (bytes.length > MAX_FILE_BYTES) {
            throw new InvalidRequestException("文件超过 10 MiB 上限");
        }

        String filename = sanitizeFilename(originalFilename);
        ImageReader reader = null;
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (input == null) {
                throw new InvalidRequestException("文件不是可解码的 JPEG 或 PNG 图片");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new InvalidRequestException("文件不是可解码的 JPEG 或 PNG 图片");
            }
            reader = readers.next();
            reader.setInput(input, false, true);

            String format = reader.getFormatName() == null
                    ? ""
                    : reader.getFormatName().toLowerCase(Locale.ROOT);
            String contentType;
            String extension;
            if (format.equals("jpeg") || format.equals("jpg")) {
                contentType = "image/jpeg";
                extension = "jpg";
            } else if (format.equals("png")) {
                contentType = "image/png";
                extension = "png";
            } else {
                throw new InvalidRequestException("仅接受 JPEG 或 PNG 图片，实际格式: " + format);
            }

            int width = reader.getWidth(0);
            int height = reader.getHeight(0);
            if (width < MIN_DIMENSION || height < MIN_DIMENSION) {
                throw new InvalidRequestException("图片宽高均不得小于 256 px");
            }
            if ((long) width * (long) height > MAX_PIXELS) {
                throw new InvalidRequestException("图片像素总数超过 2000 万上限");
            }
            if (reader.getNumImages(true) > 1) {
                throw new InvalidRequestException("不接受动图");
            }
            if ("png".equals(extension) && pngHasAnimationControlChunk(bytes)) {
                throw new InvalidRequestException("不接受动图");
            }

            // Full decode proves the file is not truncated or corrupted.
            BufferedImage decoded = reader.read(0);
            if (decoded == null || decoded.getWidth() != width || decoded.getHeight() != height) {
                throw new InvalidRequestException("图片无法完整解码");
            }
            return new ValidatedImage(bytes, filename, contentType, extension, width, height);
        } catch (InvalidRequestException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw new InvalidRequestException("图片无法解码或格式不受支持");
        } finally {
            if (reader != null) {
                reader.dispose();
            }
        }
    }

    /**
     * ImageIO's PNG reader does not always expose APNG frames, so look for the
     * acTL chunk that must precede the first IDAT in an animated PNG.
     */
    private boolean pngHasAnimationControlChunk(byte[] data) {
        byte[] signature = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
        if (data.length < signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if (data[i] != signature[i]) {
                return false;
            }
        }
        int position = 8;
        while (position + 8 <= data.length) {
            long length = ((long) (data[position] & 0xFF) << 24)
                    | ((long) (data[position + 1] & 0xFF) << 16)
                    | ((long) (data[position + 2] & 0xFF) << 8)
                    | (data[position + 3] & 0xFF);
            String type = new String(data, position + 4, 4, StandardCharsets.US_ASCII);
            if ("acTL".equals(type)) {
                return true;
            }
            if ("IDAT".equals(type) || "IEND".equals(type)) {
                return false;
            }
            long next = position + 8 + length + 4;
            if (next > data.length) {
                return false;
            }
            position = (int) next;
        }
        return false;
    }

    private String sanitizeFilename(String originalFilename) {
        if (originalFilename == null || originalFilename.isBlank()) {
            return null;
        }
        String base = originalFilename.replace('\\', '/');
        int slash = base.lastIndexOf('/');
        if (slash >= 0) {
            base = base.substring(slash + 1);
        }
        base = base.replaceAll("\\p{Cntrl}", "").trim();
        if (base.isEmpty()) {
            return null;
        }
        return base.length() > 255 ? base.substring(0, 255) : base;
    }
}
