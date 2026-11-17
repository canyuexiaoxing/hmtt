package com.hmtt.media.exception;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 上传解析阶段的超限错误也必须使用统一的 Result 响应。 */
class GlobalExceptionHandlerTest {
    @Test
    void shouldReturnUnifiedPayloadForOversizeUpload() throws Exception {
        MockMvcBuilders.standaloneSetup(new OversizeController())
                .setControllerAdvice(new GlobalExceptionHandler()).build()
                .perform(post("/oversize").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value(413))
                .andExpect(jsonPath("$.message").value("图片文件或上传请求超过大小限制"));
    }

    @RestController
    static class OversizeController {
        @PostMapping("/oversize")
        void upload() {
            throw new MaxUploadSizeExceededException(5L * 1024 * 1024);
        }
    }
}
