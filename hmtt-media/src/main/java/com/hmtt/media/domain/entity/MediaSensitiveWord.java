package com.hmtt.media.domain.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 审核词库中的一条启用或停用规则。
 */
@TableName("media_sensitive_word")
public class MediaSensitiveWord {

    @TableId
    private Long id;
    private String word;
    private Integer matchLevel;
    private Integer enabled;

    /** 获取敏感词 ID。 */
    public Long getId() { return id; }
    /** 设置敏感词 ID。 */
    public void setId(Long id) { this.id = id; }
    /** 获取敏感词文本。 */
    public String getWord() { return word; }
    /** 设置敏感词文本。 */
    public void setWord(String word) { this.word = word; }
    /** 获取敏感词匹配级别。 */
    public Integer getMatchLevel() { return matchLevel; }
    /** 设置敏感词匹配级别。 */
    public void setMatchLevel(Integer matchLevel) { this.matchLevel = matchLevel; }
    /** 获取是否启用的标记。 */
    public Integer getEnabled() { return enabled; }
    /** 设置是否启用的标记。 */
    public void setEnabled(Integer enabled) { this.enabled = enabled; }
}
