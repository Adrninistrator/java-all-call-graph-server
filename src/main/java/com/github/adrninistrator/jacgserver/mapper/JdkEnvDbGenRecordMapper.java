package com.github.adrninistrator.jacgserver.mapper;

import com.github.adrninistrator.jacgserver.model.entity.JdkEnvDbGenRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

/**
 * JDK环境库生成任务执行记录 Mapper 接口（2026-10-18，执行记录持久化）
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Mapper
public interface JdkEnvDbGenRecordMapper {

    /**
     * 插入执行记录（生成任务启动时，状态running）
     *
     * @param record 执行记录
     * @return 影响行数
     */
    int insert(JdkEnvDbGenRecord record);

    /**
     * 标记生成任务成功
     *
     * @param execId  执行ID
     * @param endTime 结束时间
     * @return 影响行数
     */
    int updateCompleted(@Param("execId") String execId, @Param("endTime") Date endTime);

    /**
     * 标记生成任务失败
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
     * 服务重启后恢复：将running状态的记录标记为失败（任务已随服务终止中断）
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
    List<JdkEnvDbGenRecord> selectAll();

    /**
     * 查询最近一次成功生成的兼容模式环境库记录（2026-10-19，用于“上次解析的JDK”展示/提示词预填）
     *
     * @return 最近一条 status=completed 且 compatMode=true 的记录；无记录返回null
     */
    JdkEnvDbGenRecord selectLatestCompletedCompat();
}
