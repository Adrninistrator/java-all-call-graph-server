package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.enums.McpParamEnum;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.mcp.McpMessages;
import com.github.adrninistrator.jacgserver.mcp.McpResultFields;
import com.github.adrninistrator.jacgserver.mcp.McpToolDefinition;
import com.github.adrninistrator.jacgserver.mcp.McpToolHandler;
import com.github.adrninistrator.jacgserver.mcp.McpToolHelper;
import com.github.adrninistrator.jacgserver.service.MemoryReleaseService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 释放服务内存 MCP Tool（2026-11-01）。
 *
 * <p>释放无主库查询索引、H2 连接与表缓存；传 projectId 只释放该项目，不传释放全部。
 * 不删除磁盘结果/解析产物，后续查询会按需重建。
 */
@Component
public class ReleaseMemoryTool implements McpToolHandler {

    @Autowired
    private MemoryReleaseService memoryReleaseService;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.RELEASE_MEMORY,
                "释放 jacg-server 占用的内存缓存：无主库查询索引、H2 连接、表名/表结构缓存等。"
                        + "传 projectId 只释放指定项目；不传则释放全部项目。"
                        + "不会删除磁盘上的结果与分析包，后续查询会按需重建索引（首次查询约 26–30 秒）。"
                        + "适用于兼容性检查后不再查询、或内存紧张时。")
                .addProperty(McpParamEnum.PROJECT_ID, "string", "项目ID（可选；不传释放全部项目缓存）", false);
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        String projectId = McpToolHelper.getStringArg(arguments, McpParamEnum.PROJECT_ID);
        try {
            Map<String, Object> data = memoryReleaseService.release(projectId);
            ObjectNode result = objectMapper.createObjectNode();
            result.put(McpResultFields.SUCCESS, true);
            result.set(McpResultFields.DATA, objectMapper.valueToTree(data));
            return McpToolHelper.createJsonResult(result);
        } catch (IllegalArgumentException e) {
            return McpToolHelper.createOperationFailResult(McpToolHelper.message(e));
        } catch (Exception e) {
            return McpToolHelper.createErrorResult(McpMessages.RELEASE_MEMORY_FAIL + McpToolHelper.message(e));
        }
    }
}