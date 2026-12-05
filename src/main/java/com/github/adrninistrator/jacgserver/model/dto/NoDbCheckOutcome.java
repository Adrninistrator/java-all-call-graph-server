package com.github.adrninistrator.jacgserver.model.dto;

import com.github.adrninistrator.jacgserver.enums.NoDbCheckStatusEnum;

/**
 * 无主库方法级检查结果（状态 + 原因）
 *
 * <p>调用方据此决定是否回退完整主库模式：只有 {@link NoDbCheckStatusEnum#DISABLED}
 * 与 {@link NoDbCheckStatusEnum#FAILED} 会回退；前置条件缺失/堆不足直接失败并返回原因。
 *
 * @author adrninistrator
 * @since 1.3.0
 */
public class NoDbCheckOutcome {

    // 结果状态
    private final NoDbCheckStatusEnum status;

    // 原因（成功时为空）
    private final String reason;

    private NoDbCheckOutcome(NoDbCheckStatusEnum status, String reason) {
        this.status = status;
        this.reason = reason;
    }

    public static NoDbCheckOutcome ok() {
        return new NoDbCheckOutcome(NoDbCheckStatusEnum.OK, null);
    }

    public static NoDbCheckOutcome of(NoDbCheckStatusEnum status, String reason) {
        return new NoDbCheckOutcome(status, reason);
    }

    public boolean isSuccess() {
        return status == NoDbCheckStatusEnum.OK;
    }

    public boolean isFallbackToFullDb() {
        return status.isFallbackToFullDb();
    }

    public NoDbCheckStatusEnum getStatus() {
        return status;
    }

    public String getReason() {
        return reason;
    }
}