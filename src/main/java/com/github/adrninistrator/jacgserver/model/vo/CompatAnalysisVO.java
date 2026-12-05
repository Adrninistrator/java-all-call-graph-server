package com.github.adrninistrator.jacgserver.model.vo;

/**
 * jar兼容性检查执行结果（compat_gen_analysis_pack / compat_ignore_apply 工具返回）
 *
 * @author adrninistrator
 * @since 1.1.0
 */
public class CompatAnalysisVO {

    // 项目ID
    private String projectId;

    // 检查执行ID（每次实际执行检查时生成，可通过query_execution_status(type=compat_check)查询执行状态与结果；
    // JDK环境库生成任务未就绪、本次未执行检查时为null）
    private String execId;

    // 是否成功
    private boolean success;

    // 检查执行状态（running/completed/failed；混合异步语义：同步等待窗口内完成返回completed，
    // 超窗转异步返回running，由调用方通过query_execution_status(type=compat_check, execId)轮询；null=未实际执行检查）
    private String status;

    // 检查结果目录路径（含AI分析包）
    private String resultDirPath;

    // 分析总览摘要（0.分析总览.md 内容）
    private String overviewSummary;

    // 执行耗时（毫秒）
    private Long duration;

    // 失败原因
    private String errorMessage;

    // JDK环境库H2文件路径（传入jdkDir时返回，路径不含.mv.db扩展名）
    private String jdkEnvDbPath;

    // JDK环境库是否已生成可复用（true=已存在，可直接执行检查；false=尚未就绪，需按generationStatus轮询；未传jdkDir时为null）
    private Boolean jdkEnvDbGenerated;

    // JDK环境库生成任务执行ID（异步生成触发或进行中时返回，null=无生成任务）
    private String generationExecId;

    // JDK环境库生成任务状态（running/completed/failed；null=无生成任务）
    private String generationStatus;

    // 生成任务日志文件路径（异步生成时返回）
    private String logFilePath;

    // JDK环境库生成时使用的jmod程序路径（为空时由javacg2自行查找）
    private String jmodProgramPath;

    // 提示信息（异步生成启动时说明后续操作）
    private String message;

    // 下一步建议动作：poll_jdk_env_db=先轮询环境库生成任务、完成后再调用；poll_compat_check=轮询检查执行状态；null=无
    private String nextAction;

    // focused方法级深挖报告路径（传入deepDiveUnits且深挖成功时返回，报告含各单元可达性判定结论）
    private String focusedReportPath;

    // 方法级深挖的决策单元数（传入deepDiveUnits时返回）
    private Integer focusedUnitNum;

    // 方法级检查结果目录路径（传入methodLevelCheck且检查成功时返回，目录内含b.1.方法调用中被调用类未找到/b.2.被调用方法存在问题/c.被使用字段各类结果文件）
    private String methodLevelResultDirPath;

    // 方法级检查回退/未执行原因（已回退完整主库、前置条件不满足或堆内存不足时返回；null=未发生）
    private String methodLevelFallbackReason;

    public String getProjectId() {
        return projectId;
    }

    public void setProjectId(String projectId) {
        this.projectId = projectId;
    }

    public String getExecId() {
        return execId;
    }

    public void setExecId(String execId) {
        this.execId = execId;
    }

    public boolean isSuccess() {
        return success;
    }

    public void setSuccess(boolean success) {
        this.success = success;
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

    public String getOverviewSummary() {
        return overviewSummary;
    }

    public void setOverviewSummary(String overviewSummary) {
        this.overviewSummary = overviewSummary;
    }

    public Long getDuration() {
        return duration;
    }

    public void setDuration(Long duration) {
        this.duration = duration;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public String getJdkEnvDbPath() {
        return jdkEnvDbPath;
    }

    public void setJdkEnvDbPath(String jdkEnvDbPath) {
        this.jdkEnvDbPath = jdkEnvDbPath;
    }

    public Boolean getJdkEnvDbGenerated() {
        return jdkEnvDbGenerated;
    }

    public void setJdkEnvDbGenerated(Boolean jdkEnvDbGenerated) {
        this.jdkEnvDbGenerated = jdkEnvDbGenerated;
    }

    public String getGenerationExecId() {
        return generationExecId;
    }

    public void setGenerationExecId(String generationExecId) {
        this.generationExecId = generationExecId;
    }

    public String getGenerationStatus() {
        return generationStatus;
    }

    public void setGenerationStatus(String generationStatus) {
        this.generationStatus = generationStatus;
    }

    public String getLogFilePath() {
        return logFilePath;
    }

    public void setLogFilePath(String logFilePath) {
        this.logFilePath = logFilePath;
    }

    public String getJmodProgramPath() {
        return jmodProgramPath;
    }

    public void setJmodProgramPath(String jmodProgramPath) {
        this.jmodProgramPath = jmodProgramPath;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getNextAction() {
        return nextAction;
    }

    public void setNextAction(String nextAction) {
        this.nextAction = nextAction;
    }

    public String getFocusedReportPath() {
        return focusedReportPath;
    }

    public void setFocusedReportPath(String focusedReportPath) {
        this.focusedReportPath = focusedReportPath;
    }

    public Integer getFocusedUnitNum() {
        return focusedUnitNum;
    }

    public void setFocusedUnitNum(Integer focusedUnitNum) {
        this.focusedUnitNum = focusedUnitNum;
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
}
