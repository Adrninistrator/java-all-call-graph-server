package com.github.adrninistrator.jacgserver.model.vo;

/**
 * JDK环境库生成任务状态（query_execution_status 工具 type=jdk_env_db 时返回）
 *
 * compat_gen_analysis_pack 传入jdkDir且环境库未生成时，异步启动生成任务并返回执行ID，
 * 通过本VO查询任务进度（running/completed/failed）。
 *
 * @author adrninistrator
 * @since 1.1.0
 */
public class JdkEnvDbGenVO {

    // 生成任务执行ID
    private String execId;

    // 触发生成的项目ID
    private String projectId;

    // 输入的JDK目录路径
    private String jdkDir;

    // JDK版本（release文件解析，可能为null）
    private String jdkVersion;

    // JDK环境库H2文件路径（不含.mv.db扩展名）
    private String envDbPath;

    // 任务状态：running/completed/failed
    private String status;

    // 开始时间（格式化字符串）
    private String startTime;

    // 结束时间（格式化字符串，未结束为null）
    private String endTime;

    // 已执行耗时（毫秒，运行中为当前已耗时）
    private Long duration;

    // 失败原因
    private String errorMessage;

    // 任务日志文件路径（生成过程日志）
    private String logFilePath;

    // 回退使用的jmod程序路径（javacg2优先用Java直接读取jmod）
    private String jmodProgramPath;

    // 提示信息（如完成后如何继续）
    private String message;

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

    public String getEnvDbPath() {
        return envDbPath;
    }

    public void setEnvDbPath(String envDbPath) {
        this.envDbPath = envDbPath;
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

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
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
}
