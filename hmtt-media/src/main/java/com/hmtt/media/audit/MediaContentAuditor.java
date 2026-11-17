package com.hmtt.media.audit;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.hmtt.media.domain.entity.MediaSensitiveWord;
import com.hmtt.media.mapper.MediaSensitiveWordMapper;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 对待提交稿件执行可确定的规则与敏感词检查。
 *
 * <p>第一期只拦截明确违规内容。需要人工判断的低级别词语和 AI 审核结果后续再扩展。</p>
 */
@Component
public class MediaContentAuditor {

    private static final int MAX_TITLE_LENGTH = 128;
    private static final int MAX_CONTENT_LENGTH = 50_000;
    private static final int MAX_EXTERNAL_LINK_COUNT = 3;
    private static final Pattern PHONE_PATTERN = Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");
    private static final Pattern EXTERNAL_LINK_PATTERN = Pattern.compile("https?://[^\\s]+", Pattern.CASE_INSENSITIVE);

    private final MediaSensitiveWordMapper mediaSensitiveWordMapper;

    /** 注入敏感词数据访问接口。 */
    public MediaContentAuditor(MediaSensitiveWordMapper mediaSensitiveWordMapper) {
        this.mediaSensitiveWordMapper = mediaSensitiveWordMapper;
    }

    /**
     * 返回所有明确违规原因，调用方据此决定直接驳回或进入人工审核。
     */
    public ContentAuditResult audit(String title, String content) {
        List<String> rejectReasons = new ArrayList<>();
        validateBasicRules(title, content, rejectReasons);
        matchBlockingSensitiveWords(title, content, rejectReasons);
        return new ContentAuditResult(List.copyOf(rejectReasons));
    }

    public ContentAuditResult auditVisible(String title, String visibleText, int externalLinks) {
        List<String> reasons = new ArrayList<>();
        validateBasicRules(title, visibleText, reasons);
        if (externalLinks > MAX_EXTERNAL_LINK_COUNT && countExternalLinks(visibleText) <= MAX_EXTERNAL_LINK_COUNT) {
            reasons.add("正文外链数量不能超过" + MAX_EXTERNAL_LINK_COUNT + "个");
        }
        matchBlockingSensitiveWords(title, visibleText, reasons);
        return new ContentAuditResult(List.copyOf(reasons));
    }

    /** 检查标题、正文、联系方式和外链等固定规则。 */
    private void validateBasicRules(String title, String content, List<String> rejectReasons) {
        if (title == null || title.isBlank()) {
            rejectReasons.add("标题不能为空");
        } else if (title.length() > MAX_TITLE_LENGTH) {
            rejectReasons.add("标题长度不能超过" + MAX_TITLE_LENGTH + "个字符");
        }

        if (content == null || content.isBlank()) {
            rejectReasons.add("正文不能为空");
            return;
        }
        if (content.length() > MAX_CONTENT_LENGTH) {
            rejectReasons.add("正文长度不能超过" + MAX_CONTENT_LENGTH + "个字符");
        }
        if (PHONE_PATTERN.matcher(content).find()) {
            rejectReasons.add("正文不能包含联系方式");
        }
        if (countExternalLinks(content) > MAX_EXTERNAL_LINK_COUNT) {
            rejectReasons.add("正文外链数量不能超过" + MAX_EXTERNAL_LINK_COUNT + "个");
        }
    }

    /** 匹配启用且级别为驳回的敏感词。 */
    private void matchBlockingSensitiveWords(String title, String content, List<String> rejectReasons) {
        String fullText = (title == null ? "" : title) + '\n' + (content == null ? "" : content);
        List<MediaSensitiveWord> sensitiveWords = mediaSensitiveWordMapper.selectList(
                new LambdaQueryWrapper<MediaSensitiveWord>()
                        .eq(MediaSensitiveWord::getEnabled, 1)
                        .ge(MediaSensitiveWord::getMatchLevel, 2)
        );
        for (MediaSensitiveWord sensitiveWord : sensitiveWords) {
            if (fullText.contains(sensitiveWord.getWord())) {
                rejectReasons.add("包含敏感词：" + sensitiveWord.getWord());
            }
        }
    }

    /** 统计正文中的 HTTP 或 HTTPS 外链数量。 */
    private int countExternalLinks(String content) {
        int count = 0;
        Matcher matcher = EXTERNAL_LINK_PATTERN.matcher(content);
        while (matcher.find()) {
            count++;
        }
        return count;
    }
}
