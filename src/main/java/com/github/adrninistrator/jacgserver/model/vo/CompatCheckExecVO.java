package com.github.adrninistrator.jacgserver.model.vo;

/**
 * jar兼容性检查执行状态（query_execution_status 工具 type=compat_check 时返回）
 *
 * compat_gen_analysis_pack / compat_ignore_apply 每次实际执行检查都会记录执行信息（内存注册表），
 * 通过本VO查询执行进度（running/completed/failed）与结果（completed 时含结果目录路径与分析总览摘要）。
 * 兼容性检查为同步执行，MCP客户端超时后可通过本查询恢复执行状态与结果目录。
 *
 * @author adrninistrator
 * @since 1.2.0
 */
public class CompatCheckExecVO {

    // 检查执行ID
    private String execId;

    // 项目ID
    private String projectId;

    // 执行状态：running/completed/failed
    private String status;

    // 开始时间（格式化字符串）
    private String startTime;

    // 结束时间（格式化字符串，未结束为null）
    private String endTime;

    // 已执行耗时（毫秒，运行中为当前已耗时）
    private Long duration;

    // 是否跳过写库步骤执行
    private Boolean skipWriteDb;

    // 检查结果目录路径（含AI分析包，completed时返回）
    private String resultDirPath;

    // 方法级检查结果目录路径（传入methodLevelCheck且方法级检查成功时返回；目录内含b.1/b.2/c方法级与字段级结果文件）
    private String methodLevelResultDirPath;

    // 方法级检查回退/未执行原因（已回退完整主库、前置条件不满足或堆内存不足时返回；null=未发生）
    private String methodLevelFallbackReason;

    // 分析总览摘要（0.分析总览.md 内容，completed时返回）
    private String overviewSummary;

    // 失败原因
    private String errorMessage;

    // 预检明细（失败时尽量返回；每项含 item/status/code/detail/suggestion）
    private java.util.List<java.util.Map<String, Object>> preflightItems;

    // 本次检查日志文件路径
    private String logFilePath;

    // 提示信息（如完成后如何继续）
    private String message;

    // 完成后的下一步建议动作（仅单次查询且 completed 时返回；每项含 action/tool/params/reason）
    private java.util.List<java.util.Map<String, Object>> nextActions;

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

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getStartTime() {
        return startTime;
    }

    public void setStartTime(String startTime) {
        this.startTime = startTime;
    }

    public String getEndTime() {
        return endTime;
    }

    public void setEndTime(String endTime) {
        this.endTime = endTime;
    }

    public Long getDuration() {
        return duration;
    }

    public void setDuration(Long duration) {
        this.duration = duration;
    }

    public Boolean getSkipWriteDb() {
        return skipWriteDb;
    }

    public void setSkipWriteDb(Boolean skipWriteDb) {
        this.skipWriteDb = skipWriteDb;
    }

    public String getResultDirPath() {
        return resultDirPath;
    }

    public String getMethodLevelResultDirPath() {
        return methodLevelResultDirPath;
    }

    public void setMethodLevelResultDirPath(String methodLevelResultDirPath) {
        this.methodLevelResultDirPath = methodLevelResultDirPath;
    }

    public String getMethodLevelFallbackReason() {
        return methodLevelFallbackReason;
    }

    public void setMethodLevelFallbackReason(String methodLevelFallbackReason) {
        this.methodLevelFallbackReason = methodLevelFallbackReason;
    }

    public void setResultDirPath(String resultDirPath) {
        this.resultDirPath = resultDirPath;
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

    public java.util.List<java.util.Map<String, Object>> getPreflightItems() {
        return preflightItems;
    }

    public void setPreflightItems(java.util.List<java.util.Map<String, Object>> preflightItems) {
        this.preflightItems = preflightItems;
    }

    public String getLogFilePath() {
        return logFilePath;
    }

    public void setLogFilePath(String logFilePath) {
        this.logFilePath = logFilePath;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public java.util.List<java.util.Map<String, Object>> getNextActions() {
        return nextActions;
    }

    public void setNextActions(java.util.List<java.util.Map<String, Object>> nextActions) {
        this.nextActions = nextActions;
    }
}
