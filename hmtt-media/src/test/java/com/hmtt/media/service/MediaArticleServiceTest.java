package com.hmtt.media.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.hmtt.media.domain.MediaArticleStatus;
import com.hmtt.media.domain.dto.CreateMediaArticleCommand;
import com.hmtt.media.domain.dto.UpdateMediaArticleCommand;
import com.hmtt.media.domain.entity.MediaArticle;
import com.hmtt.media.domain.entity.MediaAuditRecord;
import com.hmtt.media.domain.entity.MediaSensitiveWord;
import com.hmtt.media.domain.vo.MediaArticleDetailVO;
import com.hmtt.media.domain.vo.MediaArticlePageVO;
import com.hmtt.media.exception.MediaArticleException;
import com.hmtt.media.mapper.MediaAuditRecordMapper;
import com.hmtt.media.mapper.MediaArticleMapper;
import com.hmtt.media.mapper.MediaSensitiveWordMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

/**
 * 使用本地 MySQL 验证稿件状态和作者归属规则。
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.cloud.nacos.config.enabled=false",
                "spring.cloud.nacos.discovery.enabled=false",
                "spring.datasource.url=jdbc:mysql://localhost:3306/hmtt_media?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true",
                "spring.datasource.username=hmtt",
                "spring.datasource.password=hmtt123456"
        }
)
class MediaArticleServiceTest {

    private static final Long AUTHOR_ID = 2000000000000000001L;
    private static final Long OTHER_AUTHOR_ID = 2000000000000000002L;

    @Autowired(required = false)
    private MediaArticleService mediaArticleService;

    @Autowired
    private MediaArticleMapper mediaArticleMapper;

    @Autowired
    private MediaSensitiveWordMapper mediaSensitiveWordMapper;

    @Autowired
    private MediaAuditRecordMapper mediaAuditRecordMapper;

    private final List<Long> testArticleIds = new ArrayList<>();
    private final List<Long> testSensitiveWordIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        if (!testArticleIds.isEmpty()) {
            mediaAuditRecordMapper.delete(
                    new LambdaQueryWrapper<MediaAuditRecord>()
                            .in(MediaAuditRecord::getMediaArticleId, testArticleIds)
            );
            mediaArticleMapper.deleteByIds(testArticleIds);
        }
        if (!testSensitiveWordIds.isEmpty()) {
            mediaSensitiveWordMapper.deleteByIds(testSensitiveWordIds);
        }
        mediaArticleMapper.delete(
                new LambdaQueryWrapper<MediaArticle>()
                        .in(MediaArticle::getAuthorId, AUTHOR_ID, OTHER_AUTHOR_ID)
        );
    }

    @Test
    void shouldCreateDraftForCurrentAuthor() {
        assertThat(mediaArticleService).isNotNull();

        MediaArticle article = mediaArticleService.createDraft(AUTHOR_ID, createCommand());
        testArticleIds.add(article.getId());

        assertThat(article.getId()).isNotNull();
        assertThat(article.getAuthorId()).isEqualTo(AUTHOR_ID);
        assertThat(article.getStatus()).isEqualTo(MediaArticleStatus.DRAFT.name());
        assertThat(mediaArticleMapper.selectById(article.getId()).getTitle()).isEqualTo("第一篇草稿");
    }

    @Test
    void shouldRejectDraftUpdateByAnotherAuthor() {
        assertThat(mediaArticleService).isNotNull();
        MediaArticle article = persistArticle(AUTHOR_ID, MediaArticleStatus.DRAFT);

        assertThatThrownBy(() -> mediaArticleService.updateDraft(OTHER_AUTHOR_ID, article.getId(), updateCommand()))
                .isInstanceOf(MediaArticleException.class)
                .hasMessage("无权操作该稿件");
    }

    @Test
    void shouldAllowRejectedDraftToBeEditedByAuthor() {
        assertThat(mediaArticleService).isNotNull();
        MediaArticle article = persistArticle(AUTHOR_ID, MediaArticleStatus.REJECTED);

        mediaArticleService.updateDraft(AUTHOR_ID, article.getId(), updateCommand());

        MediaArticle updatedArticle = mediaArticleMapper.selectById(article.getId());
        assertThat(updatedArticle.getTitle()).isEqualTo("修改后的标题");
        assertThat(updatedArticle.getStatus()).isEqualTo(MediaArticleStatus.REJECTED.name());
    }

    @Test
    void shouldRejectPendingDraftEdit() {
        assertThat(mediaArticleService).isNotNull();
        MediaArticle article = persistArticle(AUTHOR_ID, MediaArticleStatus.PENDING);

        assertThatThrownBy(() -> mediaArticleService.updateDraft(AUTHOR_ID, article.getId(), updateCommand()))
                .isInstanceOf(MediaArticleException.class)
                .hasMessage("当前稿件状态不允许修改");
    }

    @Test
    void shouldMoveDraftToPendingWhenAuthorSubmitsForReview() {
        assertThat(mediaArticleService).isNotNull();
        MediaArticle article = persistArticle(AUTHOR_ID, MediaArticleStatus.DRAFT);

        mediaArticleService.submitForReview(AUTHOR_ID, article.getId());

        MediaArticle submittedArticle = mediaArticleMapper.selectById(article.getId());
        assertThat(submittedArticle.getStatus()).isEqualTo(MediaArticleStatus.PENDING.name());
        assertThat(submittedArticle.getSubmitTime()).isNotNull();
    }

    @Test
    void shouldRejectSubmissionContainingPhoneNumberAndRecordReason() {
        assertThat(mediaArticleService).isNotNull();
        MediaArticle article = persistArticle(AUTHOR_ID, MediaArticleStatus.DRAFT);
        article.setContent("请拨打 13900002001 获取更多内容。");
        mediaArticleMapper.updateById(article);

        mediaArticleService.submitForReview(AUTHOR_ID, article.getId());

        MediaArticle rejectedArticle = mediaArticleMapper.selectById(article.getId());
        assertThat(rejectedArticle.getStatus()).isEqualTo(MediaArticleStatus.REJECTED.name());
        assertThat(rejectedArticle.getAuditReason()).contains("联系方式");
        assertThat(mediaAuditRecordMapper.selectCount(
                new LambdaQueryWrapper<MediaAuditRecord>()
                        .eq(MediaAuditRecord::getMediaArticleId, article.getId())
                        .eq(MediaAuditRecord::getAuditResult, MediaArticleStatus.REJECTED.name())
        )).isEqualTo(1L);
    }

    @Test
    void shouldRejectSubmissionContainingEnabledBlockingSensitiveWord() {
        assertThat(mediaArticleService).isNotNull();
        MediaArticle article = persistArticle(AUTHOR_ID, MediaArticleStatus.DRAFT);
        article.setTitle("包含测试违禁词的标题");
        mediaArticleMapper.updateById(article);
        createBlockingSensitiveWord("测试违禁词");

        mediaArticleService.submitForReview(AUTHOR_ID, article.getId());

        MediaArticle rejectedArticle = mediaArticleMapper.selectById(article.getId());
        assertThat(rejectedArticle.getStatus()).isEqualTo(MediaArticleStatus.REJECTED.name());
        assertThat(rejectedArticle.getAuditReason()).contains("测试违禁词");
    }

    @Test
    void shouldListOnlyArticlesOwnedByCurrentAuthor() {
        assertThat(mediaArticleService).isNotNull();
        MediaArticle ownArticle = persistArticle(AUTHOR_ID, MediaArticleStatus.DRAFT);
        persistArticle(OTHER_AUTHOR_ID, MediaArticleStatus.REJECTED);

        MediaArticlePageVO page = mediaArticleService.listMine(AUTHOR_ID, 1, 20, null);

        assertThat(page.records()).singleElement().satisfies(article -> {
            assertThat(article.id()).isEqualTo(ownArticle.getId());
            assertThat(article.status()).isEqualTo(MediaArticleStatus.DRAFT.name());
        });
        assertThat(page.total()).isEqualTo(1);
    }

    @Test
    void shouldRejectReadingArticleOwnedByAnotherAuthor() {
        MediaArticle article = persistArticle(AUTHOR_ID, MediaArticleStatus.DRAFT);

        assertThatThrownBy(() -> mediaArticleService.getMineDetail(OTHER_AUTHOR_ID, article.getId()))
                .isInstanceOf(MediaArticleException.class)
                .hasMessage("无权操作该稿件");
    }

    private MediaArticle persistArticle(Long authorId, MediaArticleStatus status) {
        MediaArticle article = new MediaArticle();
        article.setId(IdWorker.getId());
        article.setAuthorId(authorId);
        article.setChannelId(1L);
        article.setTitle("测试稿件");
        article.setContent("用于验证状态机的正文内容。");
        article.setStatus(status.name());
        article.setVersion(0);
        article.setDeleted(0);
        mediaArticleMapper.insert(article);
        testArticleIds.add(article.getId());
        return article;
    }

    private void createBlockingSensitiveWord(String word) {
        MediaSensitiveWord sensitiveWord = new MediaSensitiveWord();
        sensitiveWord.setId(IdWorker.getId());
        sensitiveWord.setWord(word);
        sensitiveWord.setMatchLevel(2);
        sensitiveWord.setEnabled(1);
        mediaSensitiveWordMapper.insert(sensitiveWord);
        testSensitiveWordIds.add(sensitiveWord.getId());
    }

    private CreateMediaArticleCommand createCommand() {
        CreateMediaArticleCommand command = new CreateMediaArticleCommand();
        command.setChannelId(1L);
        command.setTitle("第一篇草稿");
        command.setContent("这是作者创建的第一篇草稿正文。");
        return command;
    }

    private UpdateMediaArticleCommand updateCommand() {
        UpdateMediaArticleCommand command = new UpdateMediaArticleCommand();
        command.setChannelId(2L);
        command.setTitle("修改后的标题");
        command.setContent("修改后的稿件正文。");
        return command;
    }
}
