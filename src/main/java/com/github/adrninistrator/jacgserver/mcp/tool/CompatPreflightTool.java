package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.adrninistrator.jacgserver.enums.McpParamEnum;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.exception.BaseException;
import com.github.adrninistrator.jacgserver.mcp.McpToolDefinition;
import com.github.adrninistrator.jacgserver.mcp.McpToolHandler;
import com.github.adrninistrator.jacgserver.mcp.McpToolHelper;
import com.github.adrninistrator.jacgserver.model.vo.CompatPreflightResultVO;
import com.github.adrninistrator.jacgserver.service.CompatService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 兼容性检查完整预检 MCP Tool（2026-11-18，WP1-6）
 * <p>
 * 调用 CompatibilityPreflightChecker，检查 jar_dir、主库锁、环境库、容器、focus、no-db、基线、能力类。
 * <p>
 * 不提交 compat_gen_analysis_pack。
 *
 * @author adrninistrator
 * @date 2026/11/18
 */
@Component
public class CompatPreflightTool implements McpToolHandler {

    @Autowired
    private CompatService compatService;

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.COMPAT_PREFLIGHT,
                "兼容性检查执行前完整预检，不提交检查。"
                        + "检查项：jar_dir 路径与 jar 计数（含 apps/lib 子目录识别）、主库 H2 锁、环境库、内嵌容器组合、focus EL、no-db 模式、升级基线、工具能力类。"
                        + "返回 passed 与 items（item/status/code/detail/suggestion）。"
                        + "projectId 与 jarPaths 至少传一个：projectId 读取项目配置；jarPaths 覆盖项目 jar_dir。"
                        + "仅传 jarPaths 时只检查 jar_dir 与工具能力类，不检查项目级配置（主库锁/环境库/基线/focus/no-db），建议配合 projectId。")
                .addProperty(McpParamEnum.PROJECT_ID, "string",
                        "项目ID（可选；使用项目已配置的 jar_dir/环境库/基线等）", false)
                .addArrayProperty(McpParamEnum.JAR_PATHS, "string",
                        "jar/war/jmod/目录列表（可选；非空时覆盖项目 jar_dir）", false);
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        String projectId = McpToolHelper.getStringArg(arguments, McpParamEnum.PROJECT_ID);
        List<String> jarPaths = McpToolHelper.getStringArrayArg(arguments, McpParamEnum.JAR_PATHS);
        boolean hasProjectId = projectId != null && !projectId.trim().isEmpty();
        boolean hasJarPaths = jarPaths != null && !jarPaths.isEmpty();
        if (!hasProjectId && !hasJarPaths) {
            return McpToolHelper.createOperationFailResult("需要指定 projectId（使用项目配置）或 jarPaths（覆盖输入路径）");
        }
        try {
            CompatPreflightResultVO vo = compatService.preflightCompatInput(projectId, jarPaths);
            return McpToolHelper.createDataJsonResult(vo);
        } catch (BaseException e) {
            return McpToolHelper.createOperationFailResult(McpToolHelper.message(e));
        } catch (Exception e) {
            return McpToolHelper.createOperationFailResult(McpToolHelper.message(e));
        }
    }
}