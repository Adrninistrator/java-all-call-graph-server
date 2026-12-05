package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.adrninistrator.jacgserver.enums.McpParamEnum;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.exception.BaseException;
import com.github.adrninistrator.jacgserver.mcp.McpToolDefinition;
import com.github.adrninistrator.jacgserver.mcp.McpToolHandler;
import com.github.adrninistrator.jacgserver.mcp.McpToolHelper;
import com.github.adrninistrator.jacgserver.model.vo.CompatUnpackResultVO;
import com.github.adrninistrator.jacgserver.service.CompatService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 解压兼容性检查输入压缩包 MCP Tool（2026-11-11）
 *
 * <p>jacg/javacg2 的解析入口只接受 jar/war/jmod/目录/class，不能直接传 .tar.gz；
 * 本工具把压缩包解压到服务输出根目录下，并返回探测到的建议 jarPaths。
 *
 * <p>安全约束：目标目录必须在输出根目录的 _jacg_unpack 下；拒绝路径穿越、符号链接、超限压缩包。
 *
 * @author adrninistrator
 * @since 1.4.0
 */
@Component
public class UnpackCompatInputTool implements McpToolHandler {

    @Autowired
    private CompatService compatService;

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.UNPACK_COMPAT_INPUT,
                "解压输入压缩包（.tar/.tar.gz/.tgz/.zip），兼容性检查与静态分析模式均可用；用于 AI 收到压缩包后先解压再建项/分析。"
                        + "解压到服务输出根目录的 _jacg_unpack/ 下（指定 projectId 时为 _jacg_unpack/<projectId>/），"
                        + "返回 unpackDir、fileNum、sizeMb、skippedNum、suggestedJarPaths。"
                        + "下一步：把 suggestedJarPaths 作为 jarPaths 传给 create_project；项目已存在时可直接用于 compat_gen_analysis_pack 或 execute_analysis。"
                        + "安全限制：目标目录必须在 _jacg_unpack 下；拒绝绝对路径/../符号链接条目；限制条目数与解压总大小；目标目录非空时拒绝覆盖。"
                        + "注意：解压目录会占用磁盘（与压缩包解压后大小相当），检查完成后可自行删除。")
                .addProperty(McpParamEnum.ARCHIVE_PATH, "string",
                        "输入压缩包路径（.tar/.tar.gz/.tgz/.zip；绝对路径，或相对服务输出根目录）", true)
                .addProperty(McpParamEnum.PROJECT_ID, "string",
                        "项目ID（可选；指定时解压到 _jacg_unpack/<projectId>/ 下，并按项目隔离）", false)
                .addProperty(McpParamEnum.JAR_RELATIVE_PATHS, "array",
                        "jar 所在目录的相对路径列表（可选，如 apps,lib；为空时按项目配置，仍未配置则回退包根目录）", false)
                .addProperty(McpParamEnum.UNPACK_DIR, "string",
                        "自定义解压目录（可选；必须在服务输出根目录的 _jacg_unpack 下；目录必须不存在或为空）", false);
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        String archivePath = McpToolHelper.getStringArg(arguments, McpParamEnum.ARCHIVE_PATH);
        if (archivePath == null || archivePath.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult("需要指定 archivePath（.tar/.tar.gz/.tgz/.zip）");
        }
        String projectId = McpToolHelper.getStringArg(arguments, McpParamEnum.PROJECT_ID);
        String unpackDir = McpToolHelper.getStringArg(arguments, McpParamEnum.UNPACK_DIR);
        java.util.List<String> jarRelativePaths = McpToolHelper.getStringArrayArg(arguments, McpParamEnum.JAR_RELATIVE_PATHS);
        try {
            CompatUnpackResultVO vo = compatService.unpackCompatInput(projectId, archivePath, unpackDir, jarRelativePaths);
            return McpToolHelper.createDataJsonResult(vo);
        } catch (BaseException e) {
            return McpToolHelper.createOperationFailResult(McpToolHelper.message(e));
        } catch (Exception e) {
            return McpToolHelper.createOperationFailResult(McpToolHelper.message(e));
        }
    }
}