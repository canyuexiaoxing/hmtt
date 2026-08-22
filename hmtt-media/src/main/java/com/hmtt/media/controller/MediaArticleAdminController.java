package com.hmtt.media.controller;

import com.hmtt.common.web.Result;
import com.hmtt.media.controller.request.RejectMediaArticleRequest;
import com.hmtt.media.domain.dto.ReviewMediaArticleCommand;
import com.hmtt.media.security.CurrentPrincipal;
import com.hmtt.media.security.CurrentPrincipalResolver;
import com.hmtt.media.service.MediaArticleReviewService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 仅允许审核员调用的稿件人工审核 HTTP 接口。
 */
@RestController
@RequestMapping("/api/v1/media/admin/articles")
public class MediaArticleAdminController {

    private final MediaArticleReviewService mediaArticleReviewService;
    private final CurrentPrincipalResolver currentPrincipalResolver;

    public MediaArticleAdminController(MediaArticleReviewService mediaArticleReviewService,
                                       CurrentPrincipalResolver currentPrincipalResolver) {
        this.mediaArticleReviewService = mediaArticleReviewService;
        this.currentPrincipalResolver = currentPrincipalResolver;
    }

    /**
     * 由当前审核员通过一篇待审核稿件。
     */
    @PostMapping("/{articleId}/approve")
    public Result<Void> approve(@PathVariable("articleId") Long articleId,
                                HttpServletRequest servletRequest) {
        CurrentPrincipal principal = currentPrincipalResolver.resolve(servletRequest);
        principal.requireAuditor();
        mediaArticleReviewService.approve(principal.userId(), articleId);
        return Result.success(null);
    }

    /**
     * 由当前审核员驳回一篇待审核稿件，并保存驳回原因。
     */
    @PostMapping("/{articleId}/reject")
    public Result<Void> reject(@PathVariable("articleId") Long articleId,
                               @RequestBody RejectMediaArticleRequest request,
                               HttpServletRequest servletRequest) {
        CurrentPrincipal principal = currentPrincipalResolver.resolve(servletRequest);
        principal.requireAuditor();
        mediaArticleReviewService.reject(principal.userId(), articleId, toReviewCommand(request));
        return Result.success(null);
    }

    private ReviewMediaArticleCommand toReviewCommand(RejectMediaArticleRequest request) {
        ReviewMediaArticleCommand command = new ReviewMediaArticleCommand();
        command.setReason(request.getReason());
        return command;
    }
}
