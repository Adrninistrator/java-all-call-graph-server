package com.github.adrninistrator.jacgserver.service;

import com.github.adrninistrator.jacgserver.model.entity.JdkEnvDbGenRecord;

import java.util.List;

/**
 * JDK环境库生成任务执行记录持久化服务接口（2026-10-18）
 * <p>
 * 所有写方法失败时仅记录日志不抛出异常——记录持久化不得影响生成任务主流程。
 * 与兼容性检查执行记录持久化（CompatCheckRecordService）同模式。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
public interface JdkEnvDbRecordService {

    /**
     * 保存running状态的生成任务记录（任务启动时）
     *
     * @param record 任务记录（execId/projectId/jdkDir/jdkVersion/cacheDirName/sourceDirPath/envDbPath/logFilePath/compatMode/startTime字段已填充）
     */
    void saveRunning(JdkEnvDbGenRecord record);

    /**
     * 标记生成任务成功
     *
     * @param execId  执行ID
     * @param endTime 结束时间（毫秒）
     */
    void markCompleted(String execId, long endTime);

    /**
     * 标记生成任务失败
     *
     * @param execId       执行ID
     * @param endTime      结束时间（毫秒）
     * @param errorMessage 失败原因
     */
    void markFailed(String execId, long endTime, String errorMessage);

    /**
     * 服务重启后恢复：将running状态的记录标记为失败（任务已随服务终止中断），并返回全部记录用于加载到内存注册表
     *
     * @return 全部生成任务记录（按开始时间倒序，running记录已标记为失败）
     */
    List<JdkEnvDbGenRecord> restoreAfterRestart();

    /**
     * 查询最近一次成功生成的兼容模式环境库记录（2026-10-19，“上次解析的JDK”数据源）
     *
     * @return 最近一条 status=completed 且 compatMode=true 的记录；无记录或查询失败返回null
     */
    JdkEnvDbGenRecord queryLatestCompletedCompat();
}
