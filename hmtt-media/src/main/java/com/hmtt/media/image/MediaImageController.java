package com.hmtt.media.image;

import com.hmtt.common.web.Result;
import com.hmtt.media.security.CurrentPrincipalResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/** 提供登录作者的图片上传及私有预览。 */
@RestController
@RequestMapping("/api/v1/media/images")
public class MediaImageController {
    private static final long MAX_SIZE = 5L * 1024 * 1024;
    private final MediaImageService images;
    private final CurrentPrincipalResolver principals;

    /** 注入图片服务和可信身份解析器。 */
    public MediaImageController(MediaImageService images, CurrentPrincipalResolver principals) {
        this.images = images;
        this.principals = principals;
    }

    /** 上传图片，所有者只取可信登录身份。 */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<Long> upload(@RequestParam("file") MultipartFile file, HttpServletRequest request) {
        return Result.success(images.upload(principals.resolve(request).userId(), file));
    }

    /** 同步分块转发，保证打开后的流在响应失败或客户端断开时也关闭。 */
    @GetMapping("/{imageId}")
    public void preview(@PathVariable("imageId") Long imageId, HttpServletRequest request,
                        HttpServletResponse response) throws IOException {
        MediaImageStream stream = images.openOwned(principals.resolve(request).userId(), imageId);
        try (stream) {
            if (stream.size() < 1 || stream.size() > MAX_SIZE) throw new MediaImageUnavailableException();
            response.setContentType(stream.contentType());
            response.setContentLengthLong(stream.size());
            response.setHeader("Cache-Control", "private, no-store");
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
            throw new MediaImageUnavailableException();
        }
    }
}
