package com.github.adrninistrator.jacgserver.config;

import com.github.adrninistrator.jacgserver.service.CompatService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 服务启动时恢复持久化的兼容性检查执行记录到内存注册表（2026-10-18）
 * <p>
 * 兼容性检查执行记录已持久化到H2数据库（compat_check_execution_record表），
 * 重启后恢复可查询；重启时仍在执行中的记录被标记为失败（中断说明）。
 * 使用ApplicationRunner确保在数据库表初始化完成后执行。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class CompatCheckRecordRestoreRunner implements ApplicationRunner {

    private static final Logger logger = LoggerFactory.getLogger(CompatCheckRecordRestoreRunner.class);

    private final CompatService compatService;

    public CompatCheckRecordRestoreRunner(CompatService compatService) {
        this.compatService = compatService;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            compatService.restorePersistedRecords();
        } catch (Exception e) {
            logger.warn("恢复兼容性检查执行记录失败（不影响服务启动）", e);
        }
        try {
            // 2026-10-18：JDK环境库生成任务记录同模式恢复
            compatService.restorePersistedJdkEnvDbRecords();
        } catch (Exception e) {
            logger.warn("恢复JDK环境库生成任务记录失败（不影响服务启动）", e);
        }
    }
}
