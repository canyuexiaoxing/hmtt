package com.hmtt.article.image;

import com.hmtt.article.exception.ArticleNotFoundException;
import com.hmtt.article.mapper.ArticleImageMapper;
import org.springframework.stereotype.Service;

/** 先验证图片已被公开文章引用，再打开私有对象，隔离底层存储异常。 */
@Service
public class ArticleImageService {
    private static final long MAX_SIZE = 5L * 1024 * 1024;
    private final ArticleImageMapper mapper;
    private final ArticleObjectReader reader;

    public ArticleImageService(ArticleImageMapper mapper, ArticleObjectReader reader) {
        this.mapper = mapper;
        this.reader = reader;
    }

    /** 返回调用方必须关闭的图片流；未发布返回 404，存储故障返回 503。 */
    public ArticleImageStream openPublished(Long imageId) {
        ArticleImage image = mapper.findPublished(imageId);
        if (image == null) throw new ArticleNotFoundException("图片不存在或暂不可阅读");
        if (image.getSizeBytes() == null || image.getSizeBytes() < 1 || image.getSizeBytes() > MAX_SIZE
                || !("image/jpeg".equals(image.getContentType()) || "image/png".equals(image.getContentType())
                || "image/webp".equals(image.getContentType()))) {
            throw new ArticleImageUnavailableException();
        }
        try {
            return new ArticleImageStream(reader.open(image.getObjectKey()), image.getContentType(), image.getSizeBytes());
        } catch (Exception exception) {
            throw new ArticleImageUnavailableException();
        }
    }
}
