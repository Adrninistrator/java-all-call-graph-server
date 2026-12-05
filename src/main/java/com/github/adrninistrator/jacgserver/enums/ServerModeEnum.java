package com.github.adrninistrator.jacgserver.enums;

/**
 * jacg-server 启动模式。
 *
 * <p>analysis：常规 jacg 分析/调用链功能；compat：兼容性检查功能。
 * 不同模式下只暴露对应类别的 MCP 工具，避免工具过多且语义混淆。
 */
public enum ServerModeEnum {

    ANALYSIS("analysis"),
    COMPAT("compat"),
    ;

    private final String mode;

    ServerModeEnum(String mode) {
        this.mode = mode;
    }

    public String getMode() {
        return mode;
    }

    public static ServerModeEnum from(String value) {
        if (value != null) {
            for (ServerModeEnum item : values()) {
                if (item.mode.equalsIgnoreCase(value.trim())) {
                    return item;
                }
            }
        }
        throw new IllegalArgumentException("不支持的 server.mode: " + value + "，可选值: analysis/compat");
    }
}