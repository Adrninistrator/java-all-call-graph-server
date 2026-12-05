package com.github.adrninistrator.jacgserver.service.impl;

import com.github.adrninistrator.jacgserver.mapper.JdkEnvDbGenRecordMapper;
import com.github.adrninistrator.jacgserver.model.entity.JdkEnvDbGenRecord;
import com.github.adrninistrator.jacgserver.service.JdkEnvDbRecordService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/**
 * JDK环境库生成任务执行记录持久化服务实现（2026-10-18）
 * <p>
 * 所有写方法失败时仅记录日志不抛出异常——记录持久化不得影响生成任务主流程
 * （任务结果最终体现在环境库缓存目录，记录丢失仅影响任务状态查询）。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Service
public class JdkEnvDbRecordServiceImpl implements JdkEnvDbRecordService {

    private static final Logger logger = LoggerFactory.getLogger(JdkEnvDbRecordServiceImpl.class);

    private static final String STATUS_RUNNING = "running";

    @Resource
    private JdkEnvDbGenRecordMapper jdkEnvDbGenRecordMapper;

    @Override
    public void saveRunning(JdkEnvDbGenRecord record) {
        try {
            record.setStatus(STATUS_RUNNING);
            Date now = new Date();
            record.setCreateTime(now);
            record.setUpdateTime(now);
            jdkEnvDbGenRecordMapper.insert(record);
        } catch (Exception e) {
            logger.warn("保存JDK环境库生成任务记录失败（不影响任务执行）: execId={}", record.getExecId(), e);
        }
    }

    @Override
    public void markCompleted(String execId, long endTime) {
        try {
            jdkEnvDbGenRecordMapper.updateCompleted(execId, new Date(endTime));
        } catch (Exception e) {
            logger.warn("更新JDK环境库生成任务记录为completed失败（不影响任务执行）: execId={}", execId, e);
        }
    }

    @Override
    public void markFailed(String execId, long endTime, String errorMessage) {
        try {
            jdkEnvDbGenRecordMapper.updateFailed(execId, new Date(endTime), errorMessage);
        } catch (Exception e) {
            logger.warn("更新JDK环境库生成任务记录为failed失败（不影响任务执行）: execId={}", execId, e);
        }
    }

    @Override
    public JdkEnvDbGenRecord queryLatestCompletedCompat() {
        try {
            return jdkEnvDbGenRecordMapper.selectLatestCompletedCompat();
        } catch (Exception e) {
            logger.warn("查询最近一次成功生成的兼容模式环境库记录失败: {}", e.getMessage());
            return null;
        }
    }

    @Override
    public List<JdkEnvDbGenRecord> restoreAfterRestart() {
        // 先将遗留的running记录标记为失败（任务已随服务终止中断），再加载全部记录
        try {
            int interrupted = jdkEnvDbGenRecordMapper.markRunningAsInterrupted(
                    "服务重启，任务中断（生成中断的缓存目录会在下次生成前自动清理，可重新调用compat_gen_analysis_pack传入jdkDir触发生成）");
            if (interrupted > 0) {
                logger.warn("服务重启后标记中断的JDK环境库生成任务记录数: {}", interrupted);
            }
        } catch (Exception e) {
            logger.warn("标记中断的JDK环境库生成任务记录失败: {}", e.getMessage());
        }
        try {
            List<JdkEnvDbGenRecord> records = jdkEnvDbGenRecordMapper.selectAll();
            logger.info("服务启动加载JDK环境库生成任务记录数: {}", records == null ? 0 : records.size());
            return records == null ? Collections.emptyList() : records;
        } catch (Exception e) {
            logger.warn("加载JDK环境库生成任务记录失败（任务状态查询将仅显示本次服务期间的任务）", e);
            return Collections.emptyList();
        }
    }
}
