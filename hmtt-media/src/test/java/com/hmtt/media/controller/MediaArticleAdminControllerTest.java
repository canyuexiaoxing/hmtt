package com.hmtt.media.controller;

import com.hmtt.media.service.MediaArticleReviewService;
import com.hmtt.media.service.MediaArticleService;
import com.hmtt.media.mapper.MediaArticleMapper;
import com.hmtt.media.mapper.MediaAuditRecordMapper;
import com.hmtt.media.mapper.MediaOutboxEventMapper;
import com.hmtt.media.mapper.MediaSensitiveWordMapper;
import com.hmtt.media.mapper.MediaImageMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 验证只有审核员可以调用人工审核接口。
 */
@WebMvcTest(controllers = MediaArticleAdminController.class,
        properties = "spring.cloud.nacos.config.import-check.enabled=false")
@Import(com.hmtt.media.security.CurrentPrincipalResolver.class)
class MediaArticleAdminControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MediaArticleReviewService mediaArticleReviewService;

    @MockitoBean
    private MediaArticleService mediaArticleService;

    @MockitoBean
    private MediaArticleMapper mediaArticleMapper;

    @MockitoBean
    private MediaAuditRecordMapper mediaAuditRecordMapper;

    @MockitoBean
    private MediaOutboxEventMapper mediaOutboxEventMapper;

    @MockitoBean
    private MediaSensitiveWordMapper mediaSensitiveWordMapper;

    @MockitoBean
    private MediaImageMapper mediaImageMapper;

    @Test
    void shouldRejectApproveRequestFromNormalUser() throws Exception {
        mockMvc.perform(post("/api/v1/media/admin/articles/{articleId}/approve", 1001L)
                        .header("X-User-Id", "2001")
                        .header("X-User-Role", "USER"))
                .andExpect(status().isForbidden());
    }

    @Test
    void shouldAllowAuditorToApproveArticle() throws Exception {
        mockMvc.perform(post("/api/v1/media/admin/articles/{articleId}/approve", 1001L)
                        .header("X-User-Id", "2002")
                        .header("X-User-Role", "AUDITOR"))
                .andExpect(status().isOk());

        verify(mediaArticleReviewService).approve(eq(2002L), eq(1001L));
    }

    @Test
    void shouldPassRejectReasonFromRequestBodyToReviewService() throws Exception {
        mockMvc.perform(post("/api/v1/media/admin/articles/{articleId}/reject", 1001L)
                        .header("X-User-Id", "2002")
                        .header("X-User-Role", "AUDITOR")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"内容不符合发布规范\"}"))
                .andExpect(status().isOk());

        verify(mediaArticleReviewService).reject(eq(2002L), eq(1001L),
                argThat(command -> "内容不符合发布规范".equals(command.getReason())));
    }
}
