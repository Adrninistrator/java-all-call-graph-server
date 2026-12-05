package com.github.adrninistrator.jacgserver.model.entity;

import java.io.Serializable;
import java.util.Date;

/**
 * JDK环境库生成任务执行记录实体类（H2数据库持久化，2026-10-18）
 * <p>
 * 解决生成任务记录仅保存在内存、服务重启后丢失的问题（与compat_check_execution_record同模式）。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
public class JdkEnvDbGenRecord implements Serializable {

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
     * 触发生成的项目ID
     */
    private String projectId;

    /**
     * 输入的JDK目录路径
     */
    private String jdkDir;

    /**
     * JDK版本（release文件解析，可能为null）
     */
    private String jdkVersion;

    /**
     * 缓存目录名
     */
    private String cacheDirName;

    /**
     * 解析源目录路径（jmods或jre/lib）
     */
    private String sourceDirPath;

    /**
     * 最终H2文件路径（不含.mv.db扩展名）
     */
    private String envDbPath;

    /**
     * 任务日志文件路径
     */
    private String logFilePath;

    /**
     * 生成模式：true=兼容模式（含方法/字段表），false=仅类模式
     */
    private Boolean compatMode;

    /**
     * 回退使用的jmod程序路径（javacg2优先用Java直接读取jmod）
     */
    private String jmodProgramPath;

    /**
     * 开始时间
     */
    private Date startTime;

    /**
     * 结束时间（未结束时为null）
     */
    private Date endTime;

    /**
     * 任务状态：running / completed / failed
     */
    private String status;

    /**
     * 失败原因（failed时非空）
     */
    private String errorMessage;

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

    public String getJdkDir() {
        return jdkDir;
    }

    public void setJdkDir(String jdkDir) {
        this.jdkDir = jdkDir;
    }

    public String getJdkVersion() {
        return jdkVersion;
    }

    public void setJdkVersion(String jdkVersion) {
        this.jdkVersion = jdkVersion;
    }

    public String getCacheDirName() {
        return cacheDirName;
    }

    public void setCacheDirName(String cacheDirName) {
        this.cacheDirName = cacheDirName;
    }

    public String getSourceDirPath() {
        return sourceDirPath;
    }

    public void setSourceDirPath(String sourceDirPath) {
        this.sourceDirPath = sourceDirPath;
    }

    public String getEnvDbPath() {
        return envDbPath;
    }

    public void setEnvDbPath(String envDbPath) {
        this.envDbPath = envDbPath;
    }

    public String getLogFilePath() {
        return logFilePath;
    }

    public void setLogFilePath(String logFilePath) {
        this.logFilePath = logFilePath;
    }

    public Boolean getCompatMode() {
        return compatMode;
    }

    public void setCompatMode(Boolean compatMode) {
        this.compatMode = compatMode;
    }

    public String getJmodProgramPath() {
        return jmodProgramPath;
    }

    public void setJmodProgramPath(String jmodProgramPath) {
        this.jmodProgramPath = jmodProgramPath;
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

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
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
