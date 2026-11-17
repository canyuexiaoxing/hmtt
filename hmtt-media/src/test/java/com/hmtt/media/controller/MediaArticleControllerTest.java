package com.hmtt.media.controller;

import com.hmtt.media.domain.entity.MediaArticle;
import com.hmtt.media.domain.vo.MediaArticleDetailVO;
import com.hmtt.media.domain.vo.MediaArticlePageVO;
import com.hmtt.media.exception.MediaArticleException;
import com.hmtt.media.mapper.MediaArticleMapper;
import com.hmtt.media.mapper.MediaAuditRecordMapper;
import com.hmtt.media.mapper.MediaOutboxEventMapper;
import com.hmtt.media.mapper.MediaSensitiveWordMapper;
import com.hmtt.media.mapper.MediaImageMapper;
import com.hmtt.media.service.MediaArticleService;
import com.hmtt.media.service.MediaArticleReviewService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 验证作者稿件接口只从网关注入的身份头读取调用人。
 */
@WebMvcTest(controllers = MediaArticleController.class,
        properties = "spring.cloud.nacos.config.import-check.enabled=false")
@Import(com.hmtt.media.security.CurrentPrincipalResolver.class)
class MediaArticleControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MediaArticleService mediaArticleService;

    @MockitoBean
    private MediaArticleReviewService mediaArticleReviewService;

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
    void shouldCreateDraftForCurrentUserFromTrustedHeaders() throws Exception {
        MediaArticle article = new MediaArticle();
        article.setId(1001L);
        when(mediaArticleService.createDraft(eq(2001L), any())).thenReturn(article);

        mockMvc.perform(post("/api/v1/media/articles")
                        .header("X-User-Id", "2001")
                        .header("X-User-Role", "USER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channelId\":1,\"title\":\"标题\",\"content\":\"正文\"}"))
                .andExpect(status().isOk());

        verify(mediaArticleService).createDraft(eq(2001L), any());
    }

    @Test
    void shouldRejectCreateDraftWhenTrustedIdentityHeadersAreMissing() throws Exception {
        mockMvc.perform(post("/api/v1/media/articles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channelId\":1,\"title\":\"标题\",\"content\":\"正文\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldPassCurrentUserToDraftUpdateAndSubmit() throws Exception {
        mockMvc.perform(put("/api/v1/media/articles/{articleId}", 1001L)
                        .header("X-User-Id", "2001")
                        .header("X-User-Role", "USER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channelId\":2,\"title\":\"新标题\",\"content\":\"新正文\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/media/articles/{articleId}/submit", 1001L)
                        .header("X-User-Id", "2001")
                        .header("X-User-Role", "USER"))
                .andExpect(status().isOk());

        verify(mediaArticleService).updateDraft(eq(2001L), eq(1001L), any());
        verify(mediaArticleService).submitForReview(2001L, 1001L);
    }

    @Test
    void shouldListOnlyCurrentUsersArticles() throws Exception {
        when(mediaArticleService.listMine(2001L, 1, 20, null))
                .thenReturn(new MediaArticlePageVO(1, 20, 0, java.util.List.of()));

        mockMvc.perform(get("/api/v1/media/articles")
                        .header("X-User-Id", "2001")
                        .header("X-User-Role", "USER"))
                .andExpect(status().isOk());

        verify(mediaArticleService).listMine(2001L, 1, 20, null);
    }

    @Test
    void shouldReadArticleDetailAsCurrentUser() throws Exception {
        when(mediaArticleService.getMineDetail(2001L, 1001L))
                .thenReturn(new MediaArticleDetailVO(1001L, 1L, "标题", "正文", "DRAFT",
                        null, null, null, 0, null, null));

        mockMvc.perform(get("/api/v1/media/articles/{articleId}", 1001L)
                        .header("X-User-Id", "2001")
                        .header("X-User-Role", "USER"))
                .andExpect(status().isOk());

        verify(mediaArticleService).getMineDetail(2001L, 1001L);
    }

    @Test
    void shouldRejectInvalidPaginationParameters() throws Exception {
        mockMvc.perform(get("/api/v1/media/articles?page=0&size=20")
                        .header("X-User-Id", "2001")
                        .header("X-User-Role", "USER"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldReturnBadRequestWhenDraftOperationViolatesBusinessRule() throws Exception {
        doThrow(new MediaArticleException("无权操作该稿件"))
                .when(mediaArticleService).submitForReview(2001L, 1001L);

        mockMvc.perform(post("/api/v1/media/articles/{articleId}/submit", 1001L)
                        .header("X-User-Id", "2001")
                        .header("X-User-Role", "USER"))
                .andExpect(status().isBadRequest());
    }
}
