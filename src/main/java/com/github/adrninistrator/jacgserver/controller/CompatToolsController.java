package com.github.adrninistrator.jacgserver.controller;

import com.github.adrninistrator.jacgserver.constant.ErrorCode;
import com.github.adrninistrator.jacgserver.model.vo.ResponseResult;
import com.github.adrninistrator.jacgserver.service.CompatService;
import com.github.adrninistrator.jacgserver.util.ClaudeCodeConfigWriter;
import com.github.adrninistrator.jacgserver.util.ResponseUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.util.StreamUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 兼容性检查辅助工具控制器（2026-10-19）
 * <p>
 * 提供页面两个按钮所需的后端接口：
 * <ul>
 *   <li>POST /api/v1/compat-tools/mcp-config/apply：在指定的 Claude Code 项目目录写入/合并 .mcp.json 与 .claude/settings.local.json</li>
 *   <li>GET /api/v1/compat-tools/jdk-env-db/last：查询“上次解析的JDK”（提示词模板预填/展示）</li>
 *   <li>GET /api/v1/compat-tools/jdk-env-db/list：列出全部JDK环境库缓存（提示词模板下拉选择）</li>
 * </ul>
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@RestController
@RequestMapping("/api/v1/compat-tools")
public class CompatToolsController {

    // 当前服务端口（MCP SSE地址使用）
    @Value("${server.port:34567}")
    private int serverPort;

    @Autowired
    private CompatService compatService;

    // 兼容性检查提示词模板（后端统一提供，前端只替换占位符）
    @Value("classpath:compat/compat_check_prompt_template.md")
    private Resource compatPromptTemplateResource;

    /**
     * 在指定的 Claude Code 项目目录中配置 MCP 服务（2026-10-19）
     * 写入 .mcp.json（mcpServers.jacg-server）与 .claude/settings.local.json（MCP权限/启用），
     * 语义参考 chrome_capture_operate webapp.py：不存在创建、同名覆盖、无关配置保留、非法JSON不覆盖、无变化不写。
     */
    @PostMapping("/mcp-config/apply")
    public ResponseResult applyMcpConfig(@RequestBody(required = false) Map<String, Object> requestBody) {
        Object projectDirObj = requestBody == null ? null : requestBody.get("projectDir");
        String projectDir = projectDirObj == null ? null : String.valueOf(projectDirObj);
        if (projectDir == null || projectDir.trim().isEmpty()) {
            return ResponseUtil.error(ErrorCode.BAD_REQUEST, "需要指定 Claude Code 项目目录完整路径");
        }
        try {
            String mcpUrl = "http://127.0.0.1:" + serverPort + "/mcp/sse";
            return ResponseUtil.success(ClaudeCodeConfigWriter.merge(projectDir, mcpUrl));
        } catch (IllegalArgumentException e) {
            return ResponseUtil.error(ErrorCode.BAD_REQUEST, e.getMessage());
        }
    }

    /**
     * 查询“上次解析的JDK”（提示词模板预填/展示；数据库记录优先，缓存目录回退）
     */
    @GetMapping("/jdk-env-db/last")
    public ResponseResult queryLastParsedJdk() {
        return ResponseUtil.success(compatService.queryLastParsedJdkInfo());
    }

    /**
     * 获取兼容性检查提示词模板（占位符由前端按表单替换）
     */
    @GetMapping("/prompt-template")
    public ResponseResult getPromptTemplate() throws Exception {
        String template = StreamUtils.copyToString(compatPromptTemplateResource.getInputStream(), StandardCharsets.UTF_8);
        Map<String, Object> data = new HashMap<>();
        data.put("template", template);
        return ResponseUtil.success(data);
    }

    /**
     * 列出全部JDK环境库缓存（提示词模板下拉选择；含版本/生成模式/H2存在性/生成时间/引用项目）
     */
    @GetMapping("/jdk-env-db/list")
    public ResponseResult listJdkEnvDbs() {
        List<Map<String, Object>> list = compatService.listJdkEnvDbInfo();
        Map<String, Object> data = new HashMap<>();
        data.put("totalCount", list.size());
        data.put("rows", list);
        return ResponseUtil.success(data);
    }
}