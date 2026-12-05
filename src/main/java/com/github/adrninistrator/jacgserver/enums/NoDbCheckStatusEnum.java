package com.github.adrninistrator.jacgserver.enums;

/**
 * 无主库方法级检查结果状态
 *
 * <p>用于区分“未启用/前置条件不满足/堆不足/执行失败”，避免把不同原因一律当作
 * “失败后回退完整主库”（OOM 时回退会导致 16–21 分钟的无谓写库）。
 *
 * @author adrninistrator
 * @since 1.3.0
 */
public enum NoDbCheckStatusEnum {

    // 检查成功
    OK("成功", false),

    // 配置关闭无主库方法级检查：按原行为使用完整主库模式
    DISABLED("未启用无主库方法级检查", true),

    // 前置条件不满足（缺类级结果目录、缺兼容模式环境库）：回退也无法得到有效结果
    PRECONDITION_MISSING("前置条件不满足", false),

    // 预计堆不足（前置估算或运行期 OOM）：回退完整主库代价过大，应直接失败并提示增大堆
    HEAP_INSUFFICIENT("堆内存不足", false),

    // 其他异常：保留原有安全网，回退完整主库
    FAILED("执行失败", true);

    // 状态描述
    private final String desc;

    // 是否回退完整主库模式
    private final boolean fallbackToFullDb;

    NoDbCheckStatusEnum(String desc, boolean fallbackToFullDb) {
        this.desc = desc;
        this.fallbackToFullDb = fallbackToFullDb;
    }

    public String getDesc() {
        return desc;
    }

    public boolean isFallbackToFullDb() {
        return fallbackToFullDb;
    }
}