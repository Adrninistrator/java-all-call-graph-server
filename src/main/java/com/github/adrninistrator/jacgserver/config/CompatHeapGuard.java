package com.github.adrninistrator.jacgserver.config;

import com.github.adrninistrator.jacgserver.enums.ServerModeEnum;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;

/**
 * compat 模式堆大小提示（2026-11-20）
 *
 * <p>5g 是无主库方法级查询索引“检查阶段合并构建”的阈值；低于 5g 时检查仍能完成，
 * 但 b.1/b.2/c.1/c.2 的“调用点可达性(自动)”会显示“证据不足（未构建方法级查询索引）”，
 * 不代表不可达。6g 为推荐值。
 *
 * <p>只打印日志，不改变检查行为。
 */
@Component
public class CompatHeapGuard {

    private static final Logger logger = LoggerFactory.getLogger(CompatHeapGuard.class);

    private static final long MERGE_THRESHOLD_BYTES = 5L * 1024 * 1024 * 1024;
    private static final long RECOMMENDED_BYTES = 6L * 1024 * 1024 * 1024;

    @Autowired
    private ServerModeService serverModeService;

    @PostConstruct
    public void check() {
        if (serverModeService.getMode() != ServerModeEnum.COMPAT) {
            return;
        }
        long maxHeap = Runtime.getRuntime().maxMemory();
        long maxHeapMb = maxHeap / 1024 / 1024;
        if (maxHeap < MERGE_THRESHOLD_BYTES) {
            logger.warn("compat 模式当前最大堆 {}MB，低于 5g：方法级查询索引不会合并，"
                            + "b.1/b.2/c.1/c.2 的“调用点可达性(自动)”会显示“证据不足（未构建方法级查询索引）”，"
                            + "不代表不可达；不要用该结果做 A/B/C 研判或 strict 对比。建议 -Xmx6g 重跑。",
                    maxHeapMb);
        } else if (maxHeap < RECOMMENDED_BYTES) {
            logger.warn("compat 模式当前最大堆 {}MB，查询索引会合并，但建议 6g 留余量（5g 为最低合并阈值）。",
                    maxHeapMb);
        } else {
            logger.info("compat 模式堆 {}MB，满足方法级查询索引合并（阈值 5g）。", maxHeapMb);
        }
    }
}