package com.hmtt.media.domain.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 稿件每次产生明确审核结论时留下的可追踪记录。
 */
@TableName("media_audit_record")
public class MediaAuditRecord {

    @TableId
    private Long id;
    private Long mediaArticleId;
    private String auditResult;
    private String auditReason;
    private Long auditorId;

    /** 获取审核记录 ID。 */
    public Long getId() { return id; }
    /** 设置审核记录 ID。 */
    public void setId(Long id) { this.id = id; }
    /** 获取被审核的稿件 ID。 */
    public Long getMediaArticleId() { return mediaArticleId; }
    /** 设置被审核的稿件 ID。 */
    public void setMediaArticleId(Long mediaArticleId) { this.mediaArticleId = mediaArticleId; }
    /** 获取审核结论。 */
    public String getAuditResult() { return auditResult; }
    /** 设置审核结论。 */
    public void setAuditResult(String auditResult) { this.auditResult = auditResult; }
    /** 获取审核原因或说明。 */
    public String getAuditReason() { return auditReason; }
    /** 设置审核原因或说明。 */
    public void setAuditReason(String auditReason) { this.auditReason = auditReason; }
    /** 获取审核人用户 ID。 */
    public Long getAuditorId() { return auditorId; }
    /** 设置审核人用户 ID。 */
    public void setAuditorId(Long auditorId) { this.auditorId = auditorId; }
}
