package com.github.adrninistrator.jacgserver.model.entity;

import java.io.Serializable;
import java.util.Date;

/**
 * 兼容性检查执行记录实体类（H2数据库持久化，2026-10-18）
 * <p>
 * 解决执行记录仅保存在内存、服务重启后丢失的问题：重启后可继续轮询执行状态，
 * 重启时中断的执行标记为失败，历史检查记录可查询。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
public class CompatCheckExecutionRecord implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 主键ID（自增）
     */
    private Long id;

    /**
     * 执行ID（毫秒级时间戳）
     */
    private String execId;

    /**
     * 项目ID
     */
    private String projectId;

    /**
     * 是否跳过写库步骤执行
     */
    private Boolean skipWriteDb;

    /**
     * 开始时间
     */
    private Date startTime;

    /**
     * 结束时间（未结束时为null）
     */
    private Date endTime;

    /**
     * 执行状态：running / completed / failed
     */
    private String status;

    /**
     * 类级检查结果目录路径（completed时非空）
     */
    private String resultDirPath;

    /**
     * 方法级检查结果目录路径（执行方法级检查且成功时非空）
     */
    private String methodLevelResultDirPath;

    /**
     * 分析总览摘要（completed时可能非空）
     */
    private String overviewSummary;

    /**
     * 失败原因（failed时非空）
     */
    private String errorMessage;

    /**
     * 方法级检查回退/未执行原因（已回退完整主库、前置条件不满足或堆不足时非空）
     */
    private String methodLevelFallbackReason;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getExecId() {
        return execId;
    }

    public void setExecId(String execId) {
        this.execId = execId;
    }

    public String getProjectId() {
        return projectId;
    }

    public void setProjectId(String projectId) {
        this.projectId = projectId;
    }

    public Boolean getSkipWriteDb() {
        return skipWriteDb;
    }

    public void setSkipWriteDb(Boolean skipWriteDb) {
        this.skipWriteDb = skipWriteDb;
    }

    public Date getStartTime() {
        return startTime;
    }

    public void setStartTime(Date startTime) {
        this.startTime = startTime;
    }

    public Date getEndTime() {
        return endTime;
    }

    public void setEndTime(Date endTime) {
        this.endTime = endTime;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getResultDirPath() {
        return resultDirPath;
    }

    public void setResultDirPath(String resultDirPath) {
        this.resultDirPath = resultDirPath;
    }

    public String getMethodLevelResultDirPath() {
        return methodLevelResultDirPath;
    }

    public void setMethodLevelResultDirPath(String methodLevelResultDirPath) {
        this.methodLevelResultDirPath = methodLevelResultDirPath;
    }

    public String getOverviewSummary() {
        return overviewSummary;
    }

    public void setOverviewSummary(String overviewSummary) {
        this.overviewSummary = overviewSummary;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public String getMethodLevelFallbackReason() {
        return methodLevelFallbackReason;
    }

    public void setMethodLevelFallbackReason(String methodLevelFallbackReason) {
        this.methodLevelFallbackReason = methodLevelFallbackReason;
    }

    public Date getCreateTime() {
        return createTime;
    }

    public void setCreateTime(Date createTime) {
        this.createTime = createTime;
    }

    public Date getUpdateTime() {
        return updateTime;
    }

    public void setUpdateTime(Date updateTime) {
        this.updateTime = updateTime;
    }
}
