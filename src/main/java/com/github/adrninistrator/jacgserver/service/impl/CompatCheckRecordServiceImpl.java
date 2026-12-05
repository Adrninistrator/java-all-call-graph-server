package com.github.adrninistrator.jacgserver.service.impl;

import com.github.adrninistrator.jacgserver.mapper.CompatCheckExecutionRecordMapper;
import com.github.adrninistrator.jacgserver.model.entity.CompatCheckExecutionRecord;
import com.github.adrninistrator.jacgserver.service.CompatCheckRecordService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/**
 * 兼容性检查执行记录持久化服务实现（2026-10-18）
 * <p>
 * 所有写方法失败时仅记录日志不抛出异常——记录持久化不得影响检查主流程（检查结果仍写入结果目录，
 * 记录丢失仅影响执行状态查询，可通过结果目录时间戳识别）。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Service
public class CompatCheckRecordServiceImpl implements CompatCheckRecordService {

    private static final Logger logger = LoggerFactory.getLogger(CompatCheckRecordServiceImpl.class);

    private static final String STATUS_RUNNING = "running";

    @Resource
    private CompatCheckExecutionRecordMapper compatCheckExecutionRecordMapper;

    @Override
    public void saveRunning(String execId, String projectId, boolean skipWriteDb, long startTime) {
        try {
            CompatCheckExecutionRecord record = new CompatCheckExecutionRecord();
            record.setExecId(execId);
            record.setProjectId(projectId);
            record.setSkipWriteDb(skipWriteDb);
            record.setStartTime(new Date(startTime));
            record.setStatus(STATUS_RUNNING);
            Date now = new Date();
            record.setCreateTime(now);
            record.setUpdateTime(now);
            compatCheckExecutionRecordMapper.insert(record);
        } catch (Exception e) {
            logger.warn("保存兼容性检查执行记录失败（不影响检查执行）: execId={}", execId, e);
        }
    }

    @Override
    public void markCompleted(String execId, long endTime, String resultDirPath, String overviewSummary) {
        try {
            compatCheckExecutionRecordMapper.updateCompleted(execId, new Date(endTime), resultDirPath, overviewSummary);
        } catch (Exception e) {
            logger.warn("更新兼容性检查执行记录为completed失败（不影响检查执行）: execId={}", execId, e);
        }
    }

    @Override
    public void markFailed(String execId, long endTime, String errorMessage) {
        try {
            compatCheckExecutionRecordMapper.updateFailed(execId, new Date(endTime), errorMessage);
        } catch (Exception e) {
            logger.warn("更新兼容性检查执行记录为failed失败（不影响检查执行）: execId={}", execId, e);
        }
    }

    @Override
    public void updateMethodLevelResult(String execId, String methodLevelResultDirPath) {
        try {
            compatCheckExecutionRecordMapper.updateMethodLevelResult(execId, methodLevelResultDirPath);
        } catch (Exception e) {
            logger.warn("更新兼容性检查执行记录方法级结果目录失败（不影响检查执行）: execId={}", execId, e);
        }
    }

    @Override
    public void updateMethodLevelFallbackReason(String execId, String reason) {
        try {
            compatCheckExecutionRecordMapper.updateMethodLevelFallbackReason(execId, reason);
        } catch (Exception e) {
            logger.warn("更新兼容性检查执行记录方法级回退原因失败（不影响检查执行）: execId={}", execId, e);
        }
    }

    @Override
    public List<CompatCheckExecutionRecord> restoreAfterRestart() {
        // 先将遗留的running记录标记为失败（执行已随服务终止中断），再加载全部记录
        try {
            int interrupted = compatCheckExecutionRecordMapper.markRunningAsInterrupted(
                    "服务重启，执行中断（结果文件可能已部分生成，可通过结果目录时间戳识别，可重新提交检查）");
            if (interrupted > 0) {
                logger.warn("服务重启后标记中断的兼容性检查执行记录数: {}", interrupted);
            }
        } catch (Exception e) {
            logger.warn("标记中断的兼容性检查执行记录失败: {}", e.getMessage());
        }
        try {
            List<CompatCheckExecutionRecord> records = compatCheckExecutionRecordMapper.selectAll();
            logger.info("服务启动加载兼容性检查执行记录数: {}", records == null ? 0 : records.size());
            return records == null ? Collections.emptyList() : records;
        } catch (Exception e) {
            logger.warn("加载兼容性检查执行记录失败（执行状态查询将仅显示本次服务期间的执行）", e);
            return Collections.emptyList();
        }
    }
}
