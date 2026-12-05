package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.config.McpConfig;
import com.github.adrninistrator.jacgserver.config.ServerModeService;
import com.github.adrninistrator.jacgserver.enums.McpParamEnum;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.mcp.McpMessages;
import com.github.adrninistrator.jacgserver.mcp.McpRequestHandler;
import com.github.adrninistrator.jacgserver.mcp.McpResultFields;
import com.github.adrninistrator.jacgserver.mcp.McpToolDefinition;
import com.github.adrninistrator.jacgserver.mcp.McpToolHandler;
import com.github.adrninistrator.jacgserver.mcp.McpToolHelper;
import com.github.adrninistrator.jacgserver.service.ConfigService;
import com.github.adrninistrator.jacgserver.service.SystemService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/**
 * 获取系统信息 MCP Tool
 *
 * 返回系统基本信息（应用名称、MCP协议版本），includePath=true 时额外返回输出根目录与应用根目录。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class GetSystemInfoTool implements McpToolHandler {

    @Autowired
    private ConfigService configService;

    @Autowired
    private SystemService systemService;

    @Autowired
    private com.github.adrninistrator.jacgserver.service.CompatNoDbQueryService compatNoDbQueryService;

    // 实际注册的工具数量（McpToolEnum 包含未注册/不可见工具，不能直接用 values().length）
    @Autowired
    @Lazy
    private McpRequestHandler mcpRequestHandler;

    // 按 server.mode 过滤后的可用工具数量
    @Autowired
    private ServerModeService serverModeService;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.GET_SYSTEM_INFO,
                "获取 java-all-call-graph-server 系统信息。默认返回应用名称和MCP协议版本；当 includePath 为 true 时，额外返回输出根目录和应用根目录；"
                        + "同时返回 mode/heapMaxMb/methodLevelQueryIndexMergeEnabled；compat 模式额外返回 compatRecommendedHeapMb 与 heapNote（<5g 时方法级查询索引不合并，可达性列为证据不足，不代表不可达）；"
                        + "传入 projectId 时额外返回该项目无主库查询索引状态（是否可用、解析产物大小、是否已缓存/构建、检查是否执行中、堆使用）")
                .addProperty(McpParamEnum.INCLUDE_PATH, "boolean", "是否包含目录路径信息（输出根目录、应用根目录），默认false", false)
                .addProperty(McpParamEnum.PROJECT_ID, "string", "项目ID（可选，传入时返回该项目无主库查询索引状态）", false);
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        Boolean includePathArg = McpToolHelper.getBooleanArg(arguments, McpParamEnum.INCLUDE_PATH);
        boolean includePath = includePathArg != null && includePathArg;

        try {
            ObjectNode data = objectMapper.createObjectNode();
            data.put(McpResultFields.APP_NAME, "java-all-call-graph-server");
            data.put(McpResultFields.MCP_PROTOCOL_VERSION, McpConfig.PROTOCOL_VERSION);
            // toolCount = 当前模式下实际可用的工具数（与 tools/list、/api/v1/system/mcp-tools 的 totalCount 一致）
            int registeredToolCount = 0;
            int enabledToolCount = 0;
            for (McpToolDefinition definition : mcpRequestHandler.getToolDefinitions()) {
                registeredToolCount++;
                if (serverModeService.isToolAllowed(definition.getName())) {
                    enabledToolCount++;
                }
            }
            data.put(McpResultFields.TOOL_COUNT, enabledToolCount);
            // registeredToolCount = 注册表总数（含当前模式被屏蔽的工具）
            data.put("registeredToolCount", registeredToolCount);
            data.put(McpResultFields.CAPABILITIES, "方法调用关系查询（含外部库，IDE/grep 做不到）、调用链生成、代码图谱 SQL 查询");

            // 堆/模式提示：AI 启动 compat 服务后据此决定是否用 6g 重跑
            long maxHeap = Runtime.getRuntime().maxMemory();
            long maxHeapMb = maxHeap / 1024 / 1024;
            long mergeThreshold = 5L * 1024 * 1024 * 1024;
            long recommendedHeap = 6L * 1024 * 1024 * 1024;
            boolean queryIndexMergeEnabled = maxHeap >= mergeThreshold;
            data.put(McpResultFields.MODE, serverModeService.getModeValue());
            data.put("heapMaxMb", maxHeapMb);
            data.put("methodLevelQueryIndexMergeEnabled", queryIndexMergeEnabled);
            if ("compat".equalsIgnoreCase(serverModeService.getModeValue())) {
                data.put("compatRecommendedHeapMb", recommendedHeap / 1024 / 1024);
                if (!queryIndexMergeEnabled) {
                    data.put("heapNote", "当前堆 <5g：方法级查询索引不会合并，b.1/b.2/c.1/c.2 的调用点可达性列为"
                            + "“证据不足（未构建方法级查询索引）”，不代表不可达；不要用该结果做 A/B/C 研判或 strict 对比，建议 -Xmx6g 重跑");
                } else if (maxHeap < recommendedHeap) {
                    data.put("heapNote", "查询索引已合并（>=5g），但建议 6g 留余量");
                } else {
                    data.put("heapNote", "堆满足方法级查询索引合并（>=5g），推荐 6g");
                }
            }

            if (includePath) {
                data.put(McpResultFields.OUTPUT_ROOT_PATH, configService.getOutputRootPath());
                data.put(McpResultFields.APP_ROOT_PATH, systemService.getAppRootPath());
            }

            String projectId = McpToolHelper.getStringArg(arguments, McpParamEnum.PROJECT_ID);
            if (projectId != null && !projectId.trim().isEmpty()) {
                data.set("compatNoDb", objectMapper.valueToTree(compatNoDbQueryService.getStatus(projectId.trim())));
            }

            ObjectNode result = objectMapper.createObjectNode();
            result.put(McpResultFields.SUCCESS, true);
            result.set(McpResultFields.DATA, data);

            return McpToolHelper.createJsonResult(result);
        } catch (Exception e) {
            return McpToolHelper.createErrorResult(McpMessages.GET_SYSTEM_INFO_FAIL + McpToolHelper.message(e));
        }
    }
}
