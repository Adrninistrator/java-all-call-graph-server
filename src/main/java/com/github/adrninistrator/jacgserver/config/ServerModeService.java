package com.github.adrninistrator.jacgserver.config;

import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.enums.ServerModeEnum;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * 启动模式与 MCP 工具白名单。
 *
 * <p>server.mode=analysis：只暴露常规分析工具；
 * server.mode=compat：只暴露兼容性分析工具；
 * 项目/配置/系统/状态/方法类查询等共用工具两种模式都暴露。
 */
@Component
public class ServerModeService {

    private static final Logger logger = LoggerFactory.getLogger(ServerModeService.class);

    /** 仅 analysis 模式可用的工具 */
    private static final Set<McpToolEnum> ANALYSIS_ONLY = new HashSet<>(Arrays.asList(
            McpToolEnum.EXECUTE_ANALYSIS,
            McpToolEnum.QUERY_DEFAULT_TEMPLATE_INFO,
            McpToolEnum.QUERY_TEMPLATES,
            McpToolEnum.DELETE_TEMPLATE,
            McpToolEnum.CREATE_DEFAULT_TEMPLATE,
            McpToolEnum.SAVE_TEMPLATE_CONFIG,
            McpToolEnum.EXECUTE_DEFAULT_TEMPLATE,
            McpToolEnum.EXECUTE_DEFAULT_TEMPLATE_FIND_STACK,
            McpToolEnum.QUERY_DB_TABLE_INFO,
            McpToolEnum.QUERY_CODE_GRAPH_QUERY_SQL,
            McpToolEnum.GEN_METHOD_HASH
    ));

    /** 仅 compat 模式可用的工具 */
    private static final Set<McpToolEnum> COMPAT_ONLY = new HashSet<>(Arrays.asList(
            McpToolEnum.COMPAT_GEN_ANALYSIS_PACK,
            McpToolEnum.GET_COMPAT_ANALYSIS_GUIDE,
            McpToolEnum.COMPAT_RESULT_DIFF,
            McpToolEnum.MANAGE_JDK_ENV_DB,
            McpToolEnum.COMPAT_PREFLIGHT
    ));

    @Value("${server.mode:analysis}")
    private String modeValue;

    private ServerModeEnum mode;

    @PostConstruct
    public void init() {
        this.mode = ServerModeEnum.from(modeValue);
        logger.info("jacg-server 启动模式: {}", mode.getMode());
    }

    public ServerModeEnum getMode() {
        return mode;
    }

    public String getModeValue() {
        return mode == null ? modeValue : mode.getMode();
    }

    /**
     * 判断工具在当前模式下是否可用。
     */
    public boolean isToolAllowed(McpToolEnum tool) {
        if (tool == null || mode == null) {
            return true;
        }
        if (mode == ServerModeEnum.COMPAT) {
            return !ANALYSIS_ONLY.contains(tool);
        }
        return !COMPAT_ONLY.contains(tool);
    }

    public boolean isToolAllowed(String toolName) {
        return isToolAllowed(McpToolEnum.getByName(toolName));
    }

    /** 当前模式不支持的提示 */
    public String unsupportedMessage(String toolName) {
        return "当前 server.mode=" + getModeValue() + "，不支持工具 " + toolName;
    }
}