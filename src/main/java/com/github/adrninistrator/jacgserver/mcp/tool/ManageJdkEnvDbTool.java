package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.enums.McpParamEnum;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.exception.BaseException;
import com.github.adrninistrator.jacgserver.mcp.McpResultFields;
import com.github.adrninistrator.jacgserver.mcp.McpToolDefinition;
import com.github.adrninistrator.jacgserver.mcp.McpToolHandler;
import com.github.adrninistrator.jacgserver.mcp.McpToolHelper;
import com.github.adrninistrator.jacgserver.service.CompatService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 管理JDK环境库缓存的 MCP Tool（manage_jdk_env_db）
 *
 * action=list：列出全部JDK环境库缓存（版本、缓存目录、H2文件存在性/大小/修改时间、生成任务状态、引用项目）；
 * action=delete：删除指定环境库缓存目录并清理引用项目的注册行（生成任务进行中或有兼容性检查执行中时拒绝）。
 *
 * @author adrninistrator
 * @since 1.1.0
 */
@Component
public class ManageJdkEnvDbTool implements McpToolHandler {

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private CompatService compatService;

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.MANAGE_JDK_ENV_DB,
                "管理JDK环境库缓存（_jacg_o_jcc_env_db目录）。"
                        + "action 默认 list；list=列出全部缓存（jdkVersion/genMode/cacheDirName/envDbPath/文件状态/生成状态/引用项目），"
                        + "delete=删除指定缓存并清理引用项目注册行，plan=生成计划（需jdkDir，不实际生成）。")
                .addProperty(McpParamEnum.ACTION, "string", "操作类型：list（默认）/delete/plan", false)
                .addProperty(McpParamEnum.JDK_DIR, "string",
                        "JDK目录路径（plan时必填；delete时与envDbPath二选一）", false)
                .addProperty(McpParamEnum.ENV_DB_PATH, "string",
                        "JDK环境库H2文件路径/缓存目录（delete时与jdkDir二选一）", false);
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        String action = McpToolHelper.getStringArg(arguments, McpParamEnum.ACTION);
        // 默认只读列出，减少必填参数
        String trimmedAction = action == null || action.trim().isEmpty() ? "list" : action.trim();

        try {
            if ("list".equalsIgnoreCase(trimmedAction)) {
                List<Map<String, Object>> infoList = compatService.listJdkEnvDbInfo();
                ArrayNode rows = objectMapper.createArrayNode();
                for (Map<String, Object> info : infoList) {
                    rows.add(objectMapper.valueToTree(info));
                }
                ObjectNode data = objectMapper.createObjectNode();
                data.set(McpResultFields.ROWS, rows);
                data.put(McpResultFields.TOTAL_COUNT, rows.size());
                return McpToolHelper.createDataJsonResult(data);
            }

            if ("plan".equalsIgnoreCase(trimmedAction)) {
                String jdkDir = McpToolHelper.getStringArg(arguments, McpParamEnum.JDK_DIR);
                if (jdkDir == null || jdkDir.trim().isEmpty()) {
                    return McpToolHelper.createOperationFailResult("plan操作需要指定jdkDir（JDK根目录/jmods目录/jre/lib目录）");
                }
                Map<String, Object> plan = compatService.planJdkEnvDb(jdkDir);
                return McpToolHelper.createDataJsonResult(plan);
            }

            if ("delete".equalsIgnoreCase(trimmedAction)) {
                String jdkDir = McpToolHelper.getStringArg(arguments, McpParamEnum.JDK_DIR);
                String envDbPath = McpToolHelper.getStringArg(arguments, McpParamEnum.ENV_DB_PATH);
                if ((jdkDir == null || jdkDir.trim().isEmpty()) && (envDbPath == null || envDbPath.trim().isEmpty())) {
                    return McpToolHelper.createOperationFailResult("delete操作需要指定jdkDir或envDbPath（二选一，可先通过action=list查询）");
                }
                Map<String, Object> result = compatService.deleteJdkEnvDb(jdkDir, envDbPath);
                return McpToolHelper.createDataJsonResult(result);
            }

            return McpToolHelper.createOperationFailResult("不支持的action类型: " + trimmedAction + "（支持list/delete/plan）");
        } catch (BaseException e) {
            return McpToolHelper.createOperationFailResult(McpToolHelper.message(e));
        } catch (Exception e) {
            return McpToolHelper.createErrorResult(McpToolHelper.message(e));
        }
    }
}
