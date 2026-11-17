package com.hmtt.media.content;

import com.hmtt.media.exception.MediaArticleException;
import com.hmtt.media.image.MediaImageService;
import com.hmtt.model.event.PublishedImage;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.safety.Safelist;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 清理富文本并生成规范化、归属已验证的图片引用。 */
@Service
public class RichContentService {
    private static final Safelist ALLOWED = new Safelist()
            .addTags("p", "br", "strong", "em", "b", "i", "u", "h2", "h3", "ul", "ol", "li", "blockquote", "a", "img")
            .addAttributes("a", "href")
            .addProtocols("a", "href", "http", "https")
            .addAttributes("img", "data-hmtt-image-id");

    private final MediaImageService images;
    /** 注入图片归属校验服务。 */
    public RichContentService(MediaImageService images) { this.images = images; }

    /** 保存和提审共用相同的规范化与长度规则。 */
    public PreparedContent prepare(Long ownerId, String format, String input) {
        String normalized = format == null ? "PLAIN_TEXT" : format;
        if (!"PLAIN_TEXT".equals(normalized) && !"RICH_HTML".equals(normalized)) {
            throw new MediaArticleException("不支持的正文格式");
        }
        if (input == null) throw new MediaArticleException("正文不能为空");
        if (input.length() > 50_000) throw new MediaArticleException("正文长度不能超过50000个字符");
        if ("PLAIN_TEXT".equals(normalized)) return new PreparedContent(input, input, List.of(), 0);
        Document source = Jsoup.parseBodyFragment(input);
        for (Element img : source.select("img")) {
            if (!img.hasAttr("data-hmtt-image-id")) throw new MediaArticleException("图片必须先上传");
        }
        String clean = Jsoup.clean(input, "", ALLOWED, new Document.OutputSettings().prettyPrint(false));
        Document parsed = Jsoup.parseBodyFragment(clean);
        parsed.outputSettings().prettyPrint(false);
        Map<Long, PublishedImage> referenced = new LinkedHashMap<>();
        for (Element img : parsed.select("img")) {
            try {
                Long id = Long.parseLong(img.attr("data-hmtt-image-id"));
                if (id <= 0) throw new NumberFormatException();
                img.attr("data-hmtt-image-id", Long.toString(id));
                referenced.computeIfAbsent(id, key -> images.requireOwnedReady(ownerId, key));
            } catch (NumberFormatException exception) {
                throw new MediaArticleException("图片 ID 不正确");
            }
        }
        int externalLinks = parsed.select("a[href^=http://],a[href^=https://]").size();
        String canonicalContent = parsed.body().html();
        if (canonicalContent.length() > 50_000) throw new MediaArticleException("正文长度不能超过50000个字符");
        return new PreparedContent(canonicalContent, parsed.body().text(),
                List.copyOf(referenced.values()), externalLinks);
    }
}
