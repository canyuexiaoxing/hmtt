package com.hmtt.article.controller;

import com.hmtt.article.domain.vo.ArticleDetailVO;
import com.hmtt.article.domain.vo.ArticlePageVO;
import com.hmtt.article.service.ArticleReadService;
import com.hmtt.common.web.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 对外提供已发布文章的匿名读取接口。
 */
@RestController
@RequestMapping("/api/v1/articles")
public class ArticleController {

    private static final long MAX_PAGE_SIZE = 100;

    private final ArticleReadService articleReadService;

    /** 注入公开文章读取服务。 */
    public ArticleController(ArticleReadService articleReadService) {
        this.articleReadService = articleReadService;
    }

    /** 分页查询公开文章列表。 */
    @GetMapping
    public Result<ArticlePageVO> list(
            @RequestParam(name = "page", defaultValue = "1") long page,
            @RequestParam(name = "size", defaultValue = "20") long size,
            @RequestParam(name = "channelId", required = false) Long channelId) {
        validatePage(page, size);
        return Result.success(articleReadService.listPublished(page, size, channelId));
    }

    /** 查询公开文章详情。 */
    @GetMapping("/{id}")
    public Result<ArticleDetailVO> detail(@PathVariable("id") Long id) {
        return Result.success(articleReadService.getPublishedDetail(id));
    }

    /** 校验分页参数，避免无意义的大查询。 */
    private void validatePage(long page, long size) {
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("分页参数不正确");
        }
    }
}
