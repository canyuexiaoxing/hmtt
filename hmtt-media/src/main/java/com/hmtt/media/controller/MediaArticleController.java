package com.hmtt.media.controller;

import com.hmtt.common.web.Result;
import com.hmtt.media.controller.request.CreateMediaArticleRequest;
import com.hmtt.media.controller.request.UpdateMediaArticleRequest;
import com.hmtt.media.domain.dto.CreateMediaArticleCommand;
import com.hmtt.media.domain.dto.UpdateMediaArticleCommand;
import com.hmtt.media.domain.entity.MediaArticle;
import com.hmtt.media.security.CurrentPrincipal;
import com.hmtt.media.security.CurrentPrincipalResolver;
import com.hmtt.media.service.MediaArticleService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 作者创建、编辑和提交稿件的 HTTP 接口。
 */
@RestController
@RequestMapping("/api/v1/media/articles")
public class MediaArticleController {

    private final MediaArticleService mediaArticleService;
    private final CurrentPrincipalResolver currentPrincipalResolver;

    public MediaArticleController(MediaArticleService mediaArticleService,
                                  CurrentPrincipalResolver currentPrincipalResolver) {
        this.mediaArticleService = mediaArticleService;
        this.currentPrincipalResolver = currentPrincipalResolver;
    }

    /**
     * 使用当前网关认证用户创建一篇草稿。
     */
    @PostMapping
    public Result<MediaArticle> createDraft(@RequestBody CreateMediaArticleRequest request,
                                            HttpServletRequest servletRequest) {
        CurrentPrincipal principal = currentPrincipalResolver.resolve(servletRequest);
        MediaArticle article = mediaArticleService.createDraft(principal.userId(), toCreateCommand(request));
        return Result.success(article);
    }

    /**
     * 修改当前用户归属且仍可编辑的稿件。
     */
    @PutMapping("/{articleId}")
    public Result<Void> updateDraft(@PathVariable("articleId") Long articleId,
                                    @RequestBody UpdateMediaArticleRequest request,
                                    HttpServletRequest servletRequest) {
        CurrentPrincipal principal = currentPrincipalResolver.resolve(servletRequest);
        mediaArticleService.updateDraft(principal.userId(), articleId, toUpdateCommand(request));
        return Result.success(null);
    }

    /**
     * 将当前用户归属的可编辑稿件提交审核。
     */
    @PostMapping("/{articleId}/submit")
    public Result<Void> submitForReview(@PathVariable("articleId") Long articleId,
                                        HttpServletRequest servletRequest) {
        CurrentPrincipal principal = currentPrincipalResolver.resolve(servletRequest);
        mediaArticleService.submitForReview(principal.userId(), articleId);
        return Result.success(null);
    }

    private CreateMediaArticleCommand toCreateCommand(CreateMediaArticleRequest request) {
        CreateMediaArticleCommand command = new CreateMediaArticleCommand();
        command.setChannelId(request.getChannelId());
        command.setTitle(request.getTitle());
        command.setContent(request.getContent());
        return command;
    }

    private UpdateMediaArticleCommand toUpdateCommand(UpdateMediaArticleRequest request) {
        UpdateMediaArticleCommand command = new UpdateMediaArticleCommand();
        command.setChannelId(request.getChannelId());
        command.setTitle(request.getTitle());
        command.setContent(request.getContent());
        return command;
    }
}
