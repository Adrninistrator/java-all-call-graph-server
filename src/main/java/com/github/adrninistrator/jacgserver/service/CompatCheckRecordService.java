package com.github.adrninistrator.jacgserver.service;

import com.github.adrninistrator.jacgserver.model.entity.CompatCheckExecutionRecord;

import java.util.List;

/**
 * 兼容性检查执行记录持久化服务接口（2026-10-18）
 * <p>
 * 所有写方法失败时仅记录日志不抛出异常——记录持久化不得影响检查主流程。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
public interface CompatCheckRecordService {

    /**
     * 保存running状态的执行记录（提交检查时）
     *
     * @param execId      执行ID
     * @param projectId   项目ID
     * @param skipWriteDb 是否跳过写库步骤
     * @param startTime   开始时间
     */
    void saveRunning(String execId, String projectId, boolean skipWriteDb, long startTime);

    /**
     * 标记检查成功（结果目录与总览摘要）
     *
     * @param execId          执行ID
     * @param endTime         结束时间（毫秒）
     * @param resultDirPath   类级结果目录路径
     * @param overviewSummary 分析总览摘要（可为null）
     */
    void markCompleted(String execId, long endTime, String resultDirPath, String overviewSummary);

    /**
     * 标记检查失败
     *
     * @param execId       执行ID
     * @param endTime      结束时间（毫秒）
     * @param errorMessage 失败原因
     */
    void markFailed(String execId, long endTime, String errorMessage);

    /**
     * 更新方法级检查结果目录路径
     *
     * @param execId                   执行ID
     * @param methodLevelResultDirPath 方法级结果目录路径
     */
    void updateMethodLevelResult(String execId, String methodLevelResultDirPath);

    /**
     * 更新方法级检查回退/未执行原因
     *
     * @param execId 执行ID
     * @param reason 原因
     */
    void updateMethodLevelFallbackReason(String execId, String reason);

    /**
     * 服务重启后恢复：将running状态的记录标记为失败（执行已随服务终止中断），并返回全部记录用于加载到内存注册表
     *
     * @return 全部执行记录（按开始时间倒序，running记录已标记为失败）
     */
    List<CompatCheckExecutionRecord> restoreAfterRestart();
}
