package com.github.adrninistrator.jacgserver.controller;

import com.github.adrninistrator.jacgserver.config.GlobalConfigService;
import com.github.adrninistrator.jacgserver.config.McpConfig;
import com.github.adrninistrator.jacgserver.config.ServerModeService;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.mcp.McpRequestHandler;
import com.github.adrninistrator.jacgserver.mcp.McpToolDefinition;
import com.github.adrninistrator.jacgserver.model.dto.OpenDirectoryResult;
import com.github.adrninistrator.jacgserver.model.vo.ResponseResult;
import com.github.adrninistrator.jacgserver.service.ConfigService;
import com.github.adrninistrator.jacgserver.service.SystemService;
import com.github.adrninistrator.jacgserver.util.ResponseUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 系统控制器
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@RestController
@RequestMapping("/api/v1/system")
public class SystemController {

    @Autowired
    private ConfigService configService;

    @Autowired
    private SystemService systemService;

    @Autowired
    private McpRequestHandler requestHandler;

    @Autowired
    private ServerModeService serverModeService;

    @Autowired
    private com.github.adrninistrator.jacgserver.config.MethodSeparatorConfig methodSeparatorConfig;

    @Autowired
    private GlobalConfigService globalConfigService;

    @Autowired
    private com.github.adrninistrator.jacgserver.service.CompatNoDbQueryService compatNoDbQueryService;

    @Autowired
    private com.github.adrninistrator.jacgserver.service.MemoryReleaseService memoryReleaseService;

    /**
     * 释放服务内存缓存（2026-11-01，Web/MCP 共用）
     * projectId 为空时释放全部；不删除磁盘结果/解析产物
     */
    @PostMapping("/release-memory")
    public ResponseResult releaseMemory(
            @org.springframework.web.bind.annotation.RequestParam(value = "projectId", required = false) String projectId) {
        return ResponseUtil.success(memoryReleaseService.release(projectId));
    }

    /**
     * 无主库查询索引状态（2026-11-01，供 Web/MCP 可观测性）
     * 返回：是否可用、解析产物目录与大小、是否已缓存/构建、检查是否执行中、实例标识与堆使用
     */
    @GetMapping("/nodb-status")
    public ResponseResult getNoDbStatus(@org.springframework.web.bind.annotation.RequestParam(value = "projectId", required = false) String projectId) {
        if (projectId == null || projectId.trim().isEmpty()) {
            Map<String, Object> data = new HashMap<>();
            data.put("error", "缺少 projectId 参数");
            return ResponseUtil.success(data);
        }
        return ResponseUtil.success(compatNoDbQueryService.getStatus(projectId.trim()));
    }

    /**
     * 当前启动模式（analysis/compat），供 Web 页面展示
     */
    @GetMapping("/mode")
    public ResponseResult getServerMode() {
        Map<String, Object> data = new HashMap<>();
        data.put("mode", serverModeService.getModeValue());
        return ResponseUtil.success(data);
    }

    /**
     * 全局参数列表（可编辑 + 只读展示）
     */
    @GetMapping("/global-params")
    public ResponseResult getGlobalParams() {
        List<Map<String, Object>> params = new ArrayList<>();
        params.add(globalParam(GlobalConfigService.KEY_METHOD_SEPARATOR, "类/方法分隔符",
                String.valueOf(methodSeparatorConfig.getSeparator()), true, "string",
                "默认 :；可填 # 等单个非字母数字字符；: 始终兼容"));
        params.add(globalParam(GlobalConfigService.KEY_NODB_CACHE_PROJECTS, "无主库查询索引缓存项目数",
                String.valueOf(compatNoDbQueryService.getMaxCachedProjects()), true, "integer",
                "同时缓存的索引项目数（1-16；每个索引约 0.7-2GB 堆）"));
        params.add(globalParam("server.mode", "服务运行模式", serverModeService.getModeValue(), false, "string",
                "analysis/compat；启动参数，修改需重启"));
        params.add(globalParam("jacgserver.output.root.path", "输出根目录", configService.getOutputRootPath(), false, "string",
                "启动配置，修改需重启"));
        params.add(globalParam("jacgserver.global-config.path", "全局配置文件", globalConfigService.getConfigFilePath(), false, "string",
                "页面保存的全局参数写入该文件"));
        Map<String, Object> data = new HashMap<>();
        data.put("params", params);
        return ResponseUtil.success(data);
    }

    /**
     * 修改全局参数（仅支持可编辑项；写入全局配置文件并立即生效）
     */
    @PostMapping("/global-params")
    public ResponseResult updateGlobalParams(@RequestBody Map<String, String> params) {
        if (params == null || params.isEmpty()) {
            return ResponseUtil.error(400, "没有需要保存的参数");
        }
        // 先统一校验，全部通过后再写入，避免部分参数已生效
        List<String> errors = new ArrayList<>();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            try {
                if (GlobalConfigService.KEY_METHOD_SEPARATOR.equals(key)) {
                    methodSeparatorConfig.validateSeparator(value);
                } else if (GlobalConfigService.KEY_NODB_CACHE_PROJECTS.equals(key)) {
                    parseCacheProjects(value);
                } else {
                    return ResponseUtil.error(400, "不支持修改该参数: " + key);
                }
            } catch (IllegalArgumentException e) {
                errors.add(key + ": " + e.getMessage());
            }
        }
        if (!errors.isEmpty()) {
            return ResponseUtil.error(400, String.join("; ", errors));
        }
        for (Map.Entry<String, String> entry : params.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            if (GlobalConfigService.KEY_METHOD_SEPARATOR.equals(key)) {
                methodSeparatorConfig.updateSeparator(value);
            } else {
                globalConfigService.set(key, String.valueOf(parseCacheProjects(value)));
            }
        }
        Map<String, Object> data = new HashMap<>();
        data.put(GlobalConfigService.KEY_METHOD_SEPARATOR, String.valueOf(methodSeparatorConfig.getSeparator()));
        data.put(GlobalConfigService.KEY_NODB_CACHE_PROJECTS, compatNoDbQueryService.getMaxCachedProjects());
        return ResponseUtil.success(data);
    }

    private int parseCacheProjects(String value) {
        int cacheProjects;
        try {
            cacheProjects = Integer.parseInt(value == null ? "" : value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("必须是整数");
        }
        if (cacheProjects < 1 || cacheProjects > 16) {
            throw new IllegalArgumentException("必须在 1-16 之间");
        }
        return cacheProjects;
    }

    private Map<String, Object> globalParam(String key, String label, String value, boolean editable,
                                            String type, String description) {
        Map<String, Object> param = new HashMap<>();
        param.put("key", key);
        param.put("label", label);
        param.put("value", value == null ? "" : value);
        param.put("editable", editable);
        param.put("type", type);
        param.put("description", description);
        return param;
    }

    /**
     * 获取输出根目录
     */
    @GetMapping("/output-root-path")
    public ResponseResult getOutputRootPath() {
        Map<String, Object> data = new HashMap<>();
        data.put("outputRootPath", configService.getOutputRootPath());
        return ResponseUtil.success(data);
    }

    /**
     * 获取MCP服务地址信息（基于当前请求的协议/主机/端口动态生成，远程访问时返回对应可达地址）
     */
    @GetMapping("/mcp-address")
    public ResponseResult getMcpAddress(HttpServletRequest request) {
        String baseUrl = request.getScheme() + "://" + request.getServerName() + ":" + request.getServerPort()
                + (request.getContextPath() == null ? "" : request.getContextPath());
        Map<String, Object> data = new HashMap<>();
        data.put("mcpSseUrl", baseUrl + McpConfig.SSE_ENDPOINT);
        data.put("mcpMessageUrl", baseUrl + McpConfig.MESSAGE_ENDPOINT);
        data.put("protocolVersion", McpConfig.PROTOCOL_VERSION);
        data.put("serverName", McpConfig.SERVER_NAME);
        data.put("serverVersion", McpConfig.SERVER_VERSION);
        data.put("mode", serverModeService.getModeValue());
        return ResponseUtil.success(data);
    }

    /**
     * 获取全部MCP工具定义（名称、描述简述、中文描述、分类、详细描述、参数定义，供Web页面MCP服务信息展示使用）
     */
    @GetMapping("/mcp-tools")
    public ResponseResult getMcpTools() {
        java.util.List<Map<String, Object>> toolList = new java.util.ArrayList<>();
        for (McpToolDefinition definition : requestHandler.getToolDefinitions()) {
            if (!serverModeService.isToolAllowed(definition.getName())) {
                continue;
            }
            Map<String, Object> tool = new HashMap<>();
            tool.put("name", definition.getName());
            // 中文描述与分类来自McpToolEnum（工具名与枚举name一致时；兜底用详细描述）
            McpToolEnum toolEnum = McpToolEnum.getByName(definition.getName());
            String desc = toolEnum != null ? toolEnum.getDesc() : definition.getDescription();
            tool.put("desc", desc);
            // 描述简述：从中文描述提取首个全角括号/分号/句号之前的内容（超长截断），供工具列表展示
            tool.put("briefDesc", genToolBriefDesc(desc));
            tool.put("category", toolEnum != null ? toolEnum.getCategory() : definition.getCategory());
            tool.put("description", definition.getDescription());
            tool.put("parameters", definition.toParameterList());
            toolList.add(tool);
        }
        Map<String, Object> data = new HashMap<>();
        data.put("tools", toolList);
        data.put("totalCount", toolList.size());
        return ResponseUtil.success(data);
    }

    /**
     * 生成工具描述简述：截取首个全角括号/半角括号/分号/句号之前的内容（括号内为细节说明），超长截断并加省略号
     *
     * @param desc 中文描述
     * @return 描述简述（原描述为空时返回空字符串）
     */
    private String genToolBriefDesc(String desc) {
        if (desc == null || desc.isEmpty()) {
            return "";
        }
        int cutIndex = -1;
        for (char cutChar : new char[]{'（', '(', '；', '。'}) {
            int index = desc.indexOf(cutChar);
            if (index > 0 && (cutIndex < 0 || index < cutIndex)) {
                cutIndex = index;
            }
        }
        String briefDesc = cutIndex > 0 ? desc.substring(0, cutIndex).trim() : desc;
        if (briefDesc.length() > 50) {
            briefDesc = briefDesc.substring(0, 50) + "…";
        }
        return briefDesc;
    }

    /**
     * 健康检查
     */
    @GetMapping("/health")
    public ResponseResult health() {
        Map<String, Object> data = new HashMap<>();
        data.put("status", "UP");
        data.put("timestamp", System.currentTimeMillis());
        return ResponseUtil.success(data);
    }

    /**
     * 获取应用根目录
     */
    @GetMapping("/app-root-path")
    public ResponseResult getAppRootPath() {
        Map<String, Object> data = new HashMap<>();
        data.put("appRootPath", systemService.getAppRootPath());
        return ResponseUtil.success(data);
    }

    /**
     * 打开应用根目录
     */
    @PostMapping("/open-app-directory")
    public ResponseResult openAppDirectory() {
        String appRootPath = systemService.getAppRootPath();
        OpenDirectoryResult result = systemService.openDirectory(appRootPath);
        if (result.isSuccess()) {
            return ResponseUtil.success(result.getMessage());
        } else {
            return ResponseUtil.error(500, result.getMessage());
        }
    }

    /**
     * 打开项目日志目录
     *
     * @param request 请求体，包含projectId字段
     * @return 操作结果
     */
    @PostMapping("/open-project-log-directory")
    public ResponseResult openProjectLogDirectory(@RequestBody Map<String, String> request) {
        String projectId = request.get("projectId");
        if (projectId == null || projectId.trim().isEmpty()) {
            return ResponseUtil.error(400, "项目ID不能为空");
        }

        OpenDirectoryResult result = systemService.openProjectLogDirectory(projectId);
        if (result.isSuccess()) {
            return ResponseUtil.success(result.getMessage());
        } else {
            return ResponseUtil.error(500, result.getMessage());
        }
    }

    /**
     * 打开执行记录的输出目录（安全方式）
     * 后端根据记录类型和ID从数据库查询路径，避免前端直接传递路径
     *
     * @param request 请求体，包含recordType和recordId字段
     * @return 操作结果
     */
    @PostMapping("/open-execution-output-directory")
    public ResponseResult openExecutionOutputDirectory(@RequestBody Map<String, Object> request) {
        String recordType = (String) request.get("recordType");
        Object recordIdObj = request.get("recordId");

        if (recordType == null || recordType.trim().isEmpty()) {
            return ResponseUtil.error(400, "记录类型不能为空");
        }
        if (recordIdObj == null) {
            return ResponseUtil.error(400, "记录ID不能为空");
        }

        Long recordId;
        try {
            if (recordIdObj instanceof Number) {
                recordId = ((Number) recordIdObj).longValue();
            } else {
                recordId = Long.parseLong(recordIdObj.toString());
            }
        } catch (NumberFormatException e) {
            return ResponseUtil.error(400, "记录ID格式不正确");
        }

        OpenDirectoryResult result = systemService.openExecutionOutputDirectory(recordType, recordId);
        if (result.isSuccess()) {
            return ResponseUtil.success(result.getMessage());
        } else {
            return ResponseUtil.error(500, result.getMessage());
        }
    }
}
