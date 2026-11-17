package com.hmtt.media.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hmtt.media.image.MediaImage;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/** 保存图片元数据，并用状态条件结束上传，避免覆盖已完成状态。 */
public interface MediaImageMapper extends BaseMapper<MediaImage> {
    @Update("UPDATE media_image SET status = #{status} WHERE id = #{id} AND status = 'UPLOADING'")
    int finishUpload(@Param("id") Long id, @Param("status") String status);
}
