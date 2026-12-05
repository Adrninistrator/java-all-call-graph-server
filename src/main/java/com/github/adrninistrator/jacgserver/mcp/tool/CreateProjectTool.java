package com.github.adrninistrator.jacgserver.mcp.tool;

import com.adrninistrator.jacg.compatibility.archive.CompatPackagePathResolver;
import com.adrninistrator.jacg.compatibility.archive.JarDirInfo;
import com.adrninistrator.javacg2.conf.enums.JavaCG2ConfigKeyEnum;
import com.adrninistrator.javacg2.conf.enums.JavaCG2OtherConfigFileUseListEnum;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.constant.Constants;
import com.github.adrninistrator.jacgserver.enums.ConfigParamEnum;
import com.github.adrninistrator.jacgserver.enums.McpParamEnum;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.exception.BaseException;
import com.github.adrninistrator.jacgserver.mcp.McpMessages;
import com.github.adrninistrator.jacgserver.mcp.McpResultFields;
import com.github.adrninistrator.jacgserver.mcp.McpToolDefinition;
import com.github.adrninistrator.jacgserver.mcp.McpToolHandler;
import com.github.adrninistrator.jacgserver.mcp.McpToolHelper;
import com.github.adrninistrator.jacgserver.model.dto.JACGConfigDTO;
import com.github.adrninistrator.jacgserver.model.dto.JavaCG2ConfigDTO;
import com.github.adrninistrator.jacgserver.model.dto.ProjectDTO;
import com.github.adrninistrator.jacgserver.model.vo.ProjectVO;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 创建项目的 MCP Tool
 *
 * AI 可通过此工具创建项目，入参包括项目描述、需要解析的jar文件路径或目录路径、项目根目录等。
 * 对请求参数中的项目根目录使用 File.getCanonicalPath() 规范化。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class CreateProjectTool implements McpToolHandler {

    @Autowired
    private ProjectService projectService;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.CREATE_PROJECT,
                "创建项目。入参：项目描述、jar文件路径或目录路径、项目根目录（均必填），应用名称与java-callgraph2主配置（均非必填）。" +
                "项目根目录代表被解析代码对应项目的根目录，使用File.getCanonicalPath()规范化，全局唯一；应用名称决定数据库表名后缀，创建后不允许修改，" + Constants.APP_NAME_ALLOWED_DESC + "。" +
                "数据库默认H2，如需MySQL/PostgreSQL请在创建后通过 save_project_config 修改 jacgDbConfig，详见 get_config_guide。")
                .addProperty(McpParamEnum.DESCRIPTION, "string", "项目描述，不能为空且全局唯一", true)
                .addArrayProperty(McpParamEnum.JAR_PATHS, "string", "需要解析的jar/war文件路径或保存class/jar/war文件的目录路径列表，每个元素为一个文件路径或目录路径。目录路径会自动搜索其中的jar/war/class文件；不支持 .tar/.tar.gz/.tgz/.zip，请先调用 unpack_compat_input 解压，并把返回的 suggestedJarPaths 传入", true)
                .addProperty(McpParamEnum.PROJECT_ROOT_DIR, "string", "项目根目录，代表被解析的代码对应项目的根目录，保存时使用File.getCanonicalPath()规范化，在全局范围内唯一", true)
                .addProperty(McpParamEnum.APP_NAME, "string", "项目对应的应用名称（非必填，默认值为'" + Constants.APP_NAME_DEFAULT_VALUE + "'），决定数据库表的名称后缀，项目创建后不允许修改，" + Constants.APP_NAME_ALLOWED_DESC, false)
                .addProperty(ConfigParamEnum.JAVACG2_MAIN_CONFIG.getName(), "object",
                        "java-callgraph2主配置（非必填，创建项目时直接写入，格式与save_project_config的javacg2MainConfig一致，未指定的参数使用默认值），" +
                        "key使用JavaCG2ConfigKeyEnum枚举字段名，格式: {\"枚举字段名\": \"配置值\"}，" +
                        "例如解析并行线程数: {\"" + JavaCG2ConfigKeyEnum.CKE_PARSE_THREAD_NUM.name() + "\": \"8\"}（本机实测8线程解析提速26%，默认1）", false);
    }

    private boolean containsClassFile(File dir) {
        File[] children = dir.listFiles();
        if (children == null) {
            return false;
        }
        for (File child : children) {
            if (child.isFile() && child.getName().endsWith(".class")) {
                return true;
            }
            if (child.isDirectory() && containsClassFile(child)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        // 获取项目描述
        String description = McpToolHelper.getStringArg(arguments, McpParamEnum.DESCRIPTION);
        if (description == null || description.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_DESC_EMPTY);
        }

        // 获取jar文件路径或目录路径（数组参数统一用 helper 取值，过滤 NullNode）
        List<String> jarPaths = McpToolHelper.getStringArrayArg(arguments, McpParamEnum.JAR_PATHS);
        if (jarPaths == null) {
            return McpToolHelper.createOperationFailResult(McpMessages.JAR_PATHS_EMPTY_ARR);
        }
        if (jarPaths.isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.JAR_PATHS_EMPTY);
        }
        // 预校验：目录下无 jar、但子目录有 jar 时直接给出可用路径，避免创建必然预检失败的项目
        List<String> suggestedJarPaths = new ArrayList<>();
        int validJarNum = 0;
        for (String jarPath : jarPaths) {
            File file = new File(jarPath);
            if (!file.exists()) {
                continue;
            }
            if (file.isFile()) {
                if (CompatPackagePathResolver.isJarLikeFile(file) || file.getName().endsWith(".class")) {
                    validJarNum++;
                }
                continue;
            }
            for (JarDirInfo jarDirInfo : CompatPackagePathResolver.resolveJarDirs(file, null)) {
                validJarNum += jarDirInfo.getJarCount();
                suggestedJarPaths.add(jarDirInfo.getPath());
            }
            // 目录形式也支持直接放 class 文件（静态分析场景）
            if (containsClassFile(file)) {
                validJarNum++;
            }
        }
        if (validJarNum == 0) {
            String suggestion = suggestedJarPaths.isEmpty() ? ""
                    : "；检测到含 jar 子目录，可改用 jarPaths=" + suggestedJarPaths;
            return McpToolHelper.createOperationFailResult(
                    "jarPaths 中未找到 jar/war/jmod/class 文件（不会创建必然失败的项目）" + suggestion);
        }

        // 获取项目根目录（MCP接口必填）
        String projectRootDir = McpToolHelper.getStringArg(arguments, McpParamEnum.PROJECT_ROOT_DIR);

        if (projectRootDir == null || projectRootDir.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_ROOT_DIR_EMPTY);
        }

        // 获取应用名称（非必填，默认值为"jacg"）
        String appName = McpToolHelper.getStringArg(arguments, McpParamEnum.APP_NAME);
        if (appName == null || appName.trim().isEmpty()) {
            appName = Constants.APP_NAME_DEFAULT_VALUE;
        } else {
            appName = appName.trim();
            if (!appName.matches(Constants.APP_NAME_ALLOWED_PATTERN)) {
                return McpToolHelper.createOperationFailResult(McpMessages.APP_NAME_INVALID + appName + "，" + Constants.APP_NAME_ALLOWED_DESC);
            }
        }

        // 获取java-callgraph2主配置（非必填，创建项目时写入）
        Map<String, Object> javacg2MainConfig = new HashMap<>();
        JsonNode javacg2MainConfigNode = McpToolHelper.getRawNode(arguments, ConfigParamEnum.JAVACG2_MAIN_CONFIG.getName());
        if (javacg2MainConfigNode != null && !javacg2MainConfigNode.isNull()) {
            if (!javacg2MainConfigNode.isObject()) {
                return McpToolHelper.createOperationFailResult(
                        "javacg2MainConfig参数需要为对象格式: {\"枚举字段名\": \"配置值\"}");
            }
            // 与save_project_config一致的前置校验（枚举字段名+值类型/范围），失败直接拒绝创建，避免产生半配置项目
            List<String> unrecognizedEnumKeys = SaveConfigToolHelper.validateProjectConfigEnumKeys(arguments);
            if (!unrecognizedEnumKeys.isEmpty()) {
                return McpToolHelper.createOperationFailResult(McpMessages.unrecognizedEnumKeys(unrecognizedEnumKeys, "definitionOnly=true"));
            }
            List<String> invalidValues = SaveConfigToolHelper.validateMainConfigValues(arguments, true);
            if (!invalidValues.isEmpty()) {
                return McpToolHelper.createOperationFailResult(String.join("；", invalidValues));
            }
            // 解析配置项（与save_project_config的mergeMapObject语义一致，JSON null的配置项跳过）
            SaveConfigToolHelper.mergeMapObject(javacg2MainConfig, javacg2MainConfigNode);
        }

        // 构造ProjectDTO
        ProjectDTO projectDTO = new ProjectDTO();
        projectDTO.setDescription(description.trim());
        projectDTO.setProjectRootDir((projectRootDir != null && !projectRootDir.trim().isEmpty()) ? projectRootDir.trim() : null);
        projectDTO.setAppName(appName);
        // 标记项目通过MCP创建
        projectDTO.setCreatedByMcp(true);

        // 构造JavaCG2配置，设置jar路径与主配置（创建时经ConfigWriterUtil写入，枚举名与值会再次校验）
        JavaCG2ConfigDTO javacg2Config = new JavaCG2ConfigDTO();
        Map<String, List<String>> listConfig = new HashMap<>();
        listConfig.put(JavaCG2OtherConfigFileUseListEnum.OCFULE_JAR_DIR.name(), jarPaths);
        javacg2Config.setListConfig(listConfig);
        javacg2Config.setMainConfig(javacg2MainConfig);
        javacg2Config.setSetConfig(new HashMap<>());
        javacg2Config.setElConfig(new HashMap<>());
        projectDTO.setJavacg2Config(javacg2Config);

        // 构造JACG配置（使用默认值）
        JACGConfigDTO jacgConfig = new JACGConfigDTO();
        jacgConfig.setMainConfig(new HashMap<>());
        jacgConfig.setDbConfig(new HashMap<>());
        jacgConfig.setListConfig(new HashMap<>());
        jacgConfig.setSetConfig(new HashMap<>());
        jacgConfig.setElConfig(new HashMap<>());
        projectDTO.setJacgConfig(jacgConfig);

        try {
            ProjectVO project = projectService.createProject(projectDTO);

            // 构造返回数据
            ObjectNode data = objectMapper.createObjectNode();
            data.put(McpResultFields.PROJECT_ID, project.getProjectId());
            data.put(McpResultFields.DESCRIPTION, project.getDescription());
            data.put(McpResultFields.PROJECT_ROOT_DIR, project.getProjectRootDir() != null ? project.getProjectRootDir() : "");
            data.put(McpResultFields.APP_NAME, project.getAppName() != null ? project.getAppName() : "");
            data.put(McpResultFields.CREATE_TIME, project.getCreateTime() != null ? project.getCreateTime() : "");

            ObjectNode response = objectMapper.createObjectNode();
            response.put(McpResultFields.SUCCESS, true);
            response.set(McpResultFields.DATA, data);

            return McpToolHelper.createJsonResult(response);
        } catch (BaseException e) {
            return McpToolHelper.createOperationFailResult(McpToolHelper.message(e));
        } catch (Exception e) {
            return McpToolHelper.createErrorResult(McpToolHelper.message(e));
        }
    }
}
