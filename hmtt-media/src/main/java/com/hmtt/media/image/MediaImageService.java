package com.hmtt.media.image;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.hmtt.media.exception.MediaAccessDeniedException;
import com.hmtt.media.exception.MediaArticleException;
import com.hmtt.media.mapper.MediaImageMapper;
import com.hmtt.model.event.PublishedImage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayInputStream;

/** 管理作者图片的校验、上传状态和私有预览。 */
@Service
public class MediaImageService {
    private static final Logger log = LoggerFactory.getLogger(MediaImageService.class);
    private static final long MAX_SIZE = 5L * 1024 * 1024;
    private final MediaImageMapper mapper;
    private final MediaObjectStore store;

    /** 注入元数据访问接口和对象存储。 */
    public MediaImageService(MediaImageMapper mapper, MediaObjectStore store) {
        this.mapper = mapper;
        this.store = store;
    }

    /** 有界读取并验证图片，只有存储成功后才能标记 READY。 */
    public Long upload(Long ownerId, MultipartFile file) {
        if (file == null || file.isEmpty() || file.getSize() > MAX_SIZE) {
            throw new MediaArticleException("图片大小必须在 1 字节至 5 MiB 之间");
        }
        byte[] bytes;
        try (InputStream input = file.getInputStream()) {
            bytes = input.readNBytes((int) MAX_SIZE + 1);
        } catch (IOException exception) {
            throw new MediaArticleException("无法读取图片");
        }
        if (bytes.length == 0 || bytes.length > MAX_SIZE) {
            throw new MediaArticleException("图片大小必须在 1 字节至 5 MiB 之间");
        }
        String type = ImageValidator.validate(bytes, file.getContentType());
        Long id = IdWorker.getId();
        MediaImage image = new MediaImage();
        image.setId(id);
        image.setOwnerId(ownerId);
        image.setObjectKey("media/" + ownerId + "/" + id);
        image.setContentType(type);
        image.setSizeBytes((long) bytes.length);
        image.setStatus("UPLOADING");
        mapper.insert(image);
        String stage = "PUT_OBJECT";
        try (InputStream body = new ByteArrayInputStream(bytes)) {
            store.put(image.getObjectKey(), body, bytes.length, type);
            stage = "MARK_READY";
            setStatus(id, "READY");
            return id;
        } catch (Exception exception) {
            log.warn("Image upload failed: imageId={}, exceptionType={}, stage={}",
                    id, exception.getClass().getName(), stage);
            try { setStatus(id, "FAILED"); }
            catch (RuntimeException statusException) {
                // 仅记录安全元数据，保留 UPLOADING 供排查且不覆盖脱敏响应。
                log.warn("Image upload failed: imageId={}, exceptionType={}, stage={}",
                        id, statusException.getClass().getName(), "MARK_FAILED");
            }
            throw new MediaImageUnavailableException();
        }
    }

    /** 只返回当前作者已上传成功的图片快照。 */
    public PublishedImage requireOwnedReady(Long ownerId, Long imageId) {
        MediaImage image = mapper.selectById(imageId);
        if (image == null || !ownerId.equals(image.getOwnerId()) || !"READY".equals(image.getStatus())) {
            throw new MediaAccessDeniedException("图片不可引用");
        }
        return new PublishedImage(image.getId(), image.getObjectKey(), image.getContentType(), image.getSizeBytes());
    }

    /** 校验归属后打开对象，并把存储异常转换为安全的 503 类型。 */
    public MediaImageStream openOwned(Long ownerId, Long imageId) {
        PublishedImage image = requireOwnedReady(ownerId, imageId);
        try {
            return new MediaImageStream(store.open(image.objectKey()), image.contentType(), image.sizeBytes());
        } catch (RuntimeException exception) {
            throw new MediaImageUnavailableException();
        }
    }

    /** 仅允许从上传中状态结束，避免覆盖已确认状态。 */
    private void setStatus(Long id, String status) {
        if (mapper.finishUpload(id, status) != 1) {
            throw new MediaArticleException("图片状态变更失败");
        }
    }

}
