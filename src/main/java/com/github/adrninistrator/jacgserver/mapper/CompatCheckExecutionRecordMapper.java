package com.github.adrninistrator.jacgserver.mapper;

import com.github.adrninistrator.jacgserver.model.entity.CompatCheckExecutionRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

/**
 * 兼容性检查执行记录 Mapper 接口（2026-10-18，执行记录持久化）
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Mapper
public interface CompatCheckExecutionRecordMapper {

    /**
     * 插入执行记录（提交检查时，状态running）
     *
     * @param record 执行记录
     * @return 影响行数
     */
    int insert(CompatCheckExecutionRecord record);

    /**
     * 标记检查成功（写结果目录与总览摘要，方法级结果目录单独更新）
     *
     * @param execId          执行ID
     * @param endTime         结束时间
     * @param resultDirPath   类级结果目录路径
     * @param overviewSummary 分析总览摘要（可为null）
     * @return 影响行数
     */
    int updateCompleted(@Param("execId") String execId,
                        @Param("endTime") Date endTime,
                        @Param("resultDirPath") String resultDirPath,
                        @Param("overviewSummary") String overviewSummary);

    /**
     * 标记检查失败
     *
     * @param execId       执行ID
     * @param endTime      结束时间
     * @param errorMessage 失败原因
     * @return 影响行数
     */
    int updateFailed(@Param("execId") String execId,
                     @Param("endTime") Date endTime,
                     @Param("errorMessage") String errorMessage);

    /**
     * 更新方法级检查结果目录路径（方法级检查完成时）
     *
     * @param execId                   执行ID
     * @param methodLevelResultDirPath 方法级结果目录路径
     * @return 影响行数
     */
    int updateMethodLevelResult(@Param("execId") String execId,
                                @Param("methodLevelResultDirPath") String methodLevelResultDirPath);

    /**
     * 更新方法级检查回退/未执行原因（方法级阶段结束、但未使用方法级结果时）
     *
     * @param execId 执行ID
     * @param reason 原因
     * @return 影响行数
     */
    int updateMethodLevelFallbackReason(@Param("execId") String execId, @Param("reason") String reason);

    /**
     * 服务重启后恢复：将running状态的记录标记为失败（执行已随服务终止中断）
     *
     * @param errorMessage 中断原因说明
     * @return 影响行数
     */
    int markRunningAsInterrupted(@Param("errorMessage") String errorMessage);

    /**
     * 查询全部执行记录（服务启动时加载到内存注册表）
     *
     * @return 执行记录列表（按开始时间倒序）
     */
    List<CompatCheckExecutionRecord> selectAll();
}
