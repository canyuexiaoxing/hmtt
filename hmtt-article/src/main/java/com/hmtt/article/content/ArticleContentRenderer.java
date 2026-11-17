package com.hmtt.article.content;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Entities;
import org.jsoup.safety.Safelist;
import org.springframework.stereotype.Component;

/** 输出安全的公开正文与纯文本摘要，只为受限图片节点生成站内地址。 */
@Component
public class ArticleContentRenderer {
    private static final Safelist ALLOWED = new Safelist()
            .addTags("p", "br", "strong", "em", "b", "i", "u", "h2", "h3", "ul", "ol", "li", "blockquote", "a", "img")
            .addAttributes("a", "href")
            .addProtocols("a", "href", "http", "https")
            .addAttributes("img", "data-hmtt-image-id");

    /** 保持旧纯文本语义，富文本经白名单清理后生成稳定图片地址。 */
    public String render(String format, String storedContent) {
        if (!"RICH_HTML".equals(format)) {
            return Entities.escape(storedContent == null ? "" : storedContent);
        }
        String clean = Jsoup.clean(storedContent == null ? "" : storedContent, "", ALLOWED,
                new Document.OutputSettings().prettyPrint(false));
        Document document = Jsoup.parseBodyFragment(clean);
        document.outputSettings().prettyPrint(false);
        for (Element image : document.select("img[data-hmtt-image-id]")) {
            String id = image.attr("data-hmtt-image-id");
            if (id.matches("[1-9][0-9]*")) image.attr("src", "/api/v1/articles/images/" + id);
            else image.remove();
        }
        document.select("img:not([data-hmtt-image-id])").remove();
        return document.body().html();
    }

    /** 提取可见文字并按长度截断，列表中不返回 HTML 标签。 */
    public String summary(String format, String storedContent, int limit) {
        String visible = "RICH_HTML".equals(format)
                ? Jsoup.parseBodyFragment(storedContent == null ? "" : storedContent).text()
                : storedContent == null ? "" : storedContent;
        return visible.length() <= limit ? visible : visible.substring(0, limit) + "...";
    }
}
