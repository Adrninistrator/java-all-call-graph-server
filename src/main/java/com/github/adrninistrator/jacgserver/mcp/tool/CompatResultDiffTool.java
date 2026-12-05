package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.adrninistrator.jacgserver.enums.McpParamEnum;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.exception.BaseException;
import com.github.adrninistrator.jacgserver.mcp.McpMessages;
import com.github.adrninistrator.jacgserver.mcp.McpToolDefinition;
import com.github.adrninistrator.jacgserver.mcp.McpToolHandler;
import com.github.adrninistrator.jacgserver.mcp.McpToolHelper;
import com.github.adrninistrator.jacgserver.model.vo.CompatDiffVO;
import com.github.adrninistrator.jacgserver.service.CompatService;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 对比两期兼容性检查分析包差异的 MCP Tool
 *
 * 只报新增/消失的缺失记录（按缺失根包聚合），用于修复后复验（新增=风险回归需排查，消失=已修复或已忽略）。
 *
 * @author adrninistrator
 * @since 1.1.0
 */
@Component
public class CompatResultDiffTool implements McpToolHandler {

    @Autowired
    private CompatService compatService;

    @Autowired
    private ProjectService projectService;

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.COMPAT_RESULT_DIFF,
                "对比两期兼容性检查分析包的差异：类级以引用类|缺失类为记录主键，只报新增（新有旧无，风险回归需排查）"
                        + "与消失（旧有新无，已修复或已忽略）的记录，按缺失根包聚合并附示例记录。"
                        + "2026-10-18起另支持方法级对比：b.2问题记录+b.3编译器产物噪音记录合并口径，"
                        + "字段级（c.2/c.3）同口径对比（键=使用字段的方法|字段所在类|字段名），字段级字段以field前缀返回；"
                        + "以调用方法|被调用方法（调用边）为主键，新增=缺失被调用方法的回归（需排查），噪音降级转移（b.2移至b.3）不产生差异；"
                        + "方法级对比字段以method前缀返回（methodLevelCompared=false代表某期无方法级结果）。"
                        + "目录入参支持两种：类级结果目录（compat_gen_analysis_pack返回的resultDirPath，方法级目录自动经执行记录解析）"
                        + "或方法级结果目录（methodLevelResultDirPath，此时跳过类级对比）。"
                        + "用于修复或应用忽略配置后复验效果。"
                        + "2026-10-23起返回审计结论：auditPassed（已对比的类级/方法级/字段级新增均为0）、auditMessage（含未对比层级）、"
                        + "scopeConsistent（两期项目类范围表达式+组织内部包前缀+涉及缺失记录的jar集合是否一致；前缀与jar维度都比较过才有值）、scopeNote（差异明细）；scopeConsistent=false时结论不可用于审计。"
                        + "注意：默认只比较缺失记录集合，不覆盖 a.* 重复类报告、catch 守卫后缀、c.* 顺序；审计通过≠逐文件完全一致。"
                        + "需要逐文件完全一致的审计时传 strict=true：返回 strictPassed/strictMissingFiles/strictExtraFiles/strictDifferentFiles"
                        + "（逐文件字节级比较 .md/.tsv，排除 0.分析总览、_jacg_*、xlsx/log；类级与方法级目录都参与）。")
                .addProperty(McpParamEnum.PROJECT_ID, "string", "项目ID", true)
                .addProperty(McpParamEnum.OLD_RESULT_DIR, "string", "旧的分析包结果目录（时间戳目录名或完整路径）", true)
                .addProperty(McpParamEnum.NEW_RESULT_DIR, "string", "新的分析包结果目录（时间戳目录名或完整路径）", true)
                .addProperty(McpParamEnum.STRICT, "boolean",
                        "是否执行严格文件对比（逐文件字节级，覆盖 a.* 存在性、catch 守卫后缀、c.* 顺序；默认false）", false);
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        String projectId = McpToolHelper.getStringArg(arguments, McpParamEnum.PROJECT_ID);
        if (projectId == null || projectId.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_ID_EMPTY);
        }

        if (!projectService.projectExists(projectId)) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_NOT_FOUND + projectId);
        }

        String oldResultDir = McpToolHelper.getStringArg(arguments, McpParamEnum.OLD_RESULT_DIR);
        String newResultDir = McpToolHelper.getStringArg(arguments, McpParamEnum.NEW_RESULT_DIR);
        if (oldResultDir == null || oldResultDir.trim().isEmpty() || newResultDir == null || newResultDir.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult("需要指定两期分析包结果目录（oldResultDir/newResultDir）");
        }

        try {
            boolean strict = Boolean.TRUE.equals(McpToolHelper.getBooleanArg(arguments, McpParamEnum.STRICT));
            CompatDiffVO vo = compatService.diffAnalysisPacks(projectId, oldResultDir, newResultDir, strict);
            return McpToolHelper.createDataJsonResult(vo);
        } catch (BaseException e) {
            return McpToolHelper.createOperationFailResult(McpToolHelper.message(e));
        } catch (Exception e) {
            return McpToolHelper.createErrorResult(McpToolHelper.message(e));
        }
    }
}
