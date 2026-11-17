package com.hmtt.article.image;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

/** 只转发已发布文章引用的私有图片。 */
@RestController
@RequestMapping("/api/v1/articles/images")
public class ArticleImageController {
    private static final long MAX_SIZE = 5L * 1024 * 1024;
    private final ArticleImageService images;
    /** 注入已发布关联校验服务。 */
    public ArticleImageController(ArticleImageService images) { this.images = images; }

    /** 在同一请求内打开、分块输出和关闭，避免异步排队造成连接泄漏。 */
    @GetMapping("/{imageId}")
    public void read(@PathVariable("imageId") Long imageId, HttpServletResponse response) throws IOException {
        ArticleImageStream stream = images.openPublished(imageId);
        try (stream) {
            if (stream.size() < 1 || stream.size() > MAX_SIZE) throw new ArticleImageUnavailableException();
            response.setContentType(stream.contentType());
            response.setContentLengthLong(stream.size());
            response.setHeader("Cache-Control", "max-age=300");
            response.setHeader("Content-Disposition", "inline");
            response.setHeader("X-Content-Type-Options", "nosniff");
            byte[] buffer = new byte[8192];
            long total = 0;
            int count;
            while ((count = stream.body().read(buffer)) != -1) {
                // 超过声明长度的整块不得写出；声明长度已受 5 MiB 上限约束。
                total += count;
                if (total > stream.size()) throw new IOException("图片长度与声明不符");
                response.getOutputStream().write(buffer, 0, count);
            }
            // 正常 EOF 也可能提前到达，空流或短流不能作为成功响应返回。
            if (total != stream.size()) throw new IOException("图片长度与声明不符");
        } catch (IOException | RuntimeException exception) {
            if (response.isCommitted()) throw new IOException("图片传输中断");
            response.reset();
            throw new ArticleImageUnavailableException();
        }
    }
}
