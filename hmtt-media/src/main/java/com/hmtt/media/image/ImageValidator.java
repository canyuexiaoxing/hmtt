package com.hmtt.media.image;

import com.hmtt.media.exception.MediaArticleException;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** 使用 ImageIO 和纯 Java WebP 插件验证真实像素，避免只检查文件签名。 */
final class ImageValidator {
    private static final long MAX_PIXELS = 16_000_000;

    private ImageValidator() { }

    /** 先检查格式、MIME 和像素上限，再完整解码；输入和像素均有上限。 */
    static String validate(byte[] bytes, String declaredType) {
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw invalidImage();
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                String type = switch (reader.getFormatName().toLowerCase(Locale.ROOT)) {
                    case "jpeg", "jpg" -> "image/jpeg";
                    case "png" -> "image/png";
                    case "webp" -> "image/webp";
                    default -> throw invalidImage();
                };
                if (!type.equals(declaredType)) throw invalidImage();
                validateContainerEnd(bytes, type);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width < 1 || height < 1 || (long) width * height > MAX_PIXELS) {
                    throw new MediaArticleException("图片不能超过1600万像素");
                }
                AtomicBoolean warning = new AtomicBoolean();
                reader.addIIOReadWarningListener((source, message) -> warning.set(true));
                BufferedImage decoded = reader.read(0);
                if (decoded == null) throw invalidImage();
                try {
                    if (warning.get()) throw invalidImage();
                } finally {
                    decoded.flush();
                }
                return type;
            } finally {
                reader.dispose();
            }
        } catch (IOException | IllegalArgumentException exception) {
            throw invalidImage();
        }
    }

    /** 补充宽松解码器可能忽略的容器结尾及 RIFF 长度校验。 */
    private static void validateContainerEnd(byte[] bytes, String type) {
        int size = bytes.length;
        boolean complete = switch (type) {
            case "image/jpeg" -> size >= 2 && (bytes[size - 2] & 0xff) == 0xff && (bytes[size - 1] & 0xff) == 0xd9;
            case "image/png" -> size >= 12 && ByteBuffer.wrap(bytes, size - 12, 12).getInt() == 0
                    && ByteBuffer.wrap(bytes, size - 8, 4).getInt() == 0x49454e44
                    && ByteBuffer.wrap(bytes, size - 4, 4).getInt() == 0xae426082;
            case "image/webp" -> size >= 12 && Integer.toUnsignedLong(
                    ByteBuffer.wrap(bytes, 4, 4).order(ByteOrder.LITTLE_ENDIAN).getInt()) + 8 == size;
            default -> false;
        };
        if (!complete) throw invalidImage();
    }

    /** 校验失败只返回业务错误，不暴露解码器细节。 */
    private static MediaArticleException invalidImage() {
        return new MediaArticleException("图片无效或类型不匹配，仅支持 JPEG、PNG、WebP");
    }
}
