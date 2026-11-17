package com.hmtt.media.image;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Base64;
import java.util.zip.CRC32;

/** 在内存中构造可解码图片，不访问磁盘或对象存储。 */
final class ImageFixtures {
    private ImageFixtures() { }

    /** JPEG、PNG 使用 JDK 编码，WebP 为完整的两像素宽无损图片。 */
    static byte[] image(String format) throws IOException {
        if ("webp".equals(format)) {
            return Base64.getDecoder().decode("UklGRhwAAABXRUJQVlA4TA8AAAAvAUAAAAcQ/Y/+ByKi/wEA");
        }
        BufferedImage image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ImageIO.write(image, format, out)) throw new IOException("测试图片编码器不可用");
        return out.toByteArray();
    }

    /** 修改有效 IHDR 和校验和，避免为了超大尺寸测试实际分配像素。 */
    static byte[] oversizedDimensions() throws IOException {
        byte[] png = image("png");
        ByteBuffer.wrap(png).putInt(16, 8000).putInt(20, 2001);
        CRC32 crc = new CRC32();
        crc.update(png, 12, 17);
        ByteBuffer.wrap(png).putInt(29, (int) crc.getValue());
        return png;
    }
}
