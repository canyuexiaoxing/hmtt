package com.hmtt.article.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.hmtt.article.domain.entity.ArticleInfo;
import com.hmtt.article.domain.vo.ArticleDetailVO;
import com.hmtt.article.domain.vo.ArticlePageVO;
import com.hmtt.article.domain.vo.ArticleSummaryVO;
import com.hmtt.article.exception.ArticleNotFoundException;
import com.hmtt.article.mapper.ArticleInfoMapper;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 公开文章读取服务实现。
 */
@Service
public class ArticleReadServiceImpl implements ArticleReadService {

    private static final String PUBLISHED_STATUS = "PUBLISHED";
    private static final int SUMMARY_MAX_LENGTH = 120;

    private final ArticleInfoMapper articleInfoMapper;

    /** 注入公开文章的数据访问接口。 */
    public ArticleReadServiceImpl(ArticleInfoMapper articleInfoMapper) {
        this.articleInfoMapper = articleInfoMapper;
    }

    /** 分页返回已发布文章的轻量摘要。 */
    @Override
    public ArticlePageVO listPublished(long page, long size, Long channelId) {
        Page<ArticleInfo> result = articleInfoMapper.selectPage(
                Page.of(page, size),
                new LambdaQueryWrapper<ArticleInfo>()
                        .eq(ArticleInfo::getStatus, PUBLISHED_STATUS)
                        .eq(channelId != null, ArticleInfo::getChannelId, channelId)
                        .orderByDesc(ArticleInfo::getPublishTime)
                        .orderByDesc(ArticleInfo::getId)
        );
        List<ArticleSummaryVO> records = result.getRecords().stream()
                .map(this::toSummary)
                .toList();
        return new ArticlePageVO(result.getCurrent(), result.getSize(), result.getTotal(), records);
    }

    /** 查询指定 ID 的已发布文章详情。 */
    @Override
    public ArticleDetailVO getPublishedDetail(Long articleId) {
        ArticleInfo article = articleInfoMapper.selectOne(
                new LambdaQueryWrapper<ArticleInfo>()
                        .eq(ArticleInfo::getId, articleId)
                        .eq(ArticleInfo::getStatus, PUBLISHED_STATUS)
        );
        if (article == null) {
            throw new ArticleNotFoundException("文章不存在或暂不可阅读");
        }
        return new ArticleDetailVO(
                article.getId(),
                article.getAuthorId(),
                article.getChannelId(),
                article.getTitle(),
                article.getContent(),
                article.getPublishTime(),
                article.getReadCount() == null ? 0L : article.getReadCount()
        );
    }

    /** 将文章实体转换为列表展示所需的摘要。 */
    private ArticleSummaryVO toSummary(ArticleInfo article) {
        return new ArticleSummaryVO(
                article.getId(),
                article.getChannelId(),
                article.getTitle(),
                summarize(article.getContent()),
                article.getPublishTime(),
                article.getReadCount() == null ? 0L : article.getReadCount()
        );
    }

    /** 截取正文前缀，避免列表接口传输过大的全文字段。 */
    private String summarize(String content) {
        if (content.length() <= SUMMARY_MAX_LENGTH) {
            return content;
        }
        return content.substring(0, SUMMARY_MAX_LENGTH) + "...";
    }
}
