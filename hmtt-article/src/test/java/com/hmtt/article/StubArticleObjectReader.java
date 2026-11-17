package com.hmtt.article;

import com.hmtt.article.image.ArticleObjectReader;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.io.InputStream;

@Component
@Profile("test")
public class StubArticleObjectReader implements ArticleObjectReader {
    @Override public InputStream open(String key) {
        throw new UnsupportedOperationException("OSS is disabled in tests");
    }
}
