package com.hmtt.article.content;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class ArticleContentRendererTest {
    private final ArticleContentRenderer renderer = new ArticleContentRenderer();

    @Test void usesStableInternalImagePath() {
        String rendered = renderer.render("RICH_HTML", "<p>Hi<img data-hmtt-image-id='42'></p>");
        assertThat(rendered).contains("src=\"/api/v1/articles/images/42\"").doesNotContain("aliyuncs.com");
    }

    @Test void keepsPlainTextNonExecutableAndSummarizesVisibleText() {
        assertThat(renderer.render(null, "<script>x</script>")).doesNotContain("<script>");
        assertThat(renderer.summary("RICH_HTML", "<h2>Title</h2><p>Body</p>", 120))
                .isEqualTo("Title Body");
    }
}
