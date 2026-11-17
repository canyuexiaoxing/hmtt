package com.hmtt.media.content;

import com.hmtt.model.event.PublishedImage;
import java.util.List;

/** 一次富文本规范化的结果，供保存、规则审核和发布快照共同使用。 */
public record PreparedContent(String content, String visibleText, List<PublishedImage> images, int externalLinks) {
}
