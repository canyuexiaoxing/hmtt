package com.hmtt.article.image;

import com.hmtt.article.exception.ArticleNotFoundException;
import com.hmtt.article.mapper.ArticleImageMapper;
import org.junit.jupiter.api.Test;
import java.io.ByteArrayInputStream;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArticleImageServiceTest {
    private final ArticleImageMapper mapper = mock(ArticleImageMapper.class);
    private final ArticleObjectReader reader = mock(ArticleObjectReader.class);
    private final ArticleImageService service = new ArticleImageService(mapper, reader);

    @Test void missingOrUnpublishedAssociationCannotOpenOss() {
        assertThatThrownBy(() -> service.openPublished(42L)).isInstanceOf(ArticleNotFoundException.class);
        verifyNoInteractions(reader);
    }

    @Test void publishedAssociationUsesStoredKey() throws Exception {
        ArticleImage row = new ArticleImage();
        row.setImageId(42L); row.setObjectKey("media/1/42"); row.setContentType("image/png"); row.setSizeBytes(8L);
        when(mapper.findPublished(42L)).thenReturn(row);
        when(reader.open("media/1/42")).thenReturn(new ByteArrayInputStream(new byte[8]));
        try (ArticleImageStream stream = service.openPublished(42L)) {
            assertThat(stream.contentType()).isEqualTo("image/png");
            assertThat(stream.body().readAllBytes()).hasSize(8);
        }
    }
}
