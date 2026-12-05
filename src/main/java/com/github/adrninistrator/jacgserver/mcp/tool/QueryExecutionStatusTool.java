package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.constant.Constants;
import com.github.adrninistrator.jacgserver.enums.McpParamEnum;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.mcp.McpMessages;
import com.github.adrninistrator.jacgserver.mcp.McpResultFields;
import com.github.adrninistrator.jacgserver.mcp.McpToolDefinition;
import com.github.adrninistrator.jacgserver.mcp.McpToolHandler;
import com.github.adrninistrator.jacgserver.mcp.McpToolHelper;
import com.github.adrninistrator.jacgserver.model.entity.CallGraphExecutionRecord;
import com.github.adrninistrator.jacgserver.model.entity.CallGraphFileInfo;
import com.github.adrninistrator.jacgserver.model.entity.FindStackExecutionRecord;
import com.github.adrninistrator.jacgserver.model.vo.CompatCheckExecVO;
import com.github.adrninistrator.jacgserver.model.vo.ExecutionVO;
import com.github.adrninistrator.jacgserver.model.vo.JdkEnvDbGenVO;
import com.github.adrninistrator.jacgserver.service.CompatService;
import com.github.adrninistrator.jacgserver.service.ExecuteService;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import com.github.adrninistrator.jacgserver.service.TemplateExecutionRecordService;
import com.github.adrninistrator.jacgserver.service.impl.ExecuteServiceImpl;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.List;

/**
 * 统一执行状态查询的 MCP Tool（合并原 query_analysis_status / query_call_graph_status /
 * query_find_stack_status / query_jdk_env_db_status 四个状态查询工具）
 *
 * 通过 type 参数指定查询类型：analysis（静态分析）、call_graph（默认模板调用链）、
 * find_stack（关键字调用堆栈）、jdk_env_db（JDK环境库生成任务）、compat_check（兼容性检查）。
 * 各类型的参数要求与返回字段与被合并的原工具保持一致，仅入口统一。
 *
 * @author adrninistrator
 * @since 1.2.0
 */
@Component
public class QueryExecutionStatusTool implements McpToolHandler {

    private static final Logger logger = LoggerFactory.getLogger(QueryExecutionStatusTool.class);

    // 查询类型：静态分析执行状态
    public static final String TYPE_ANALYSIS = "analysis";

    // 查询类型：默认模板调用链执行状态
    public static final String TYPE_CALL_GRAPH = "call_graph";

    // 查询类型：默认模板根据关键字生成调用堆栈执行状态
    public static final String TYPE_FIND_STACK = "find_stack";

    // 查询类型：JDK环境库生成任务状态
    public static final String TYPE_JDK_ENV_DB = "jdk_env_db";

    // 查询类型：兼容性检查执行状态
    public static final String TYPE_COMPAT_CHECK = "compat_check";

    @Autowired
    private ExecuteService executeService;

    @Autowired
    private ExecuteServiceImpl executeServiceImpl;

    @Autowired
    private ProjectService projectService;

    @Autowired
    private TemplateExecutionRecordService templateExecutionRecordService;

    @Autowired
    private CompatService compatService;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.QUERY_EXECUTION_STATUS,
                "统一执行状态查询（合并原 query_analysis_status / query_call_graph_status / query_find_stack_status / "
                        + "query_jdk_env_db_status 四个状态查询工具），通过type参数指定查询类型："
                        + "analysis=查询项目静态分析执行状态（需projectId）；"
                        + "call_graph=查询默认模板调用链执行状态/某次执行详情（需projectId，direction与execId至少指定一个，"
                        + "指定execId返回详细结果含methodCallGraphFilePathMap与notFoundFiles，未指定时按direction查当前执行状态）；"
                        + "find_stack=查询默认模板根据关键字生成调用堆栈的执行状态/详情（参数要求同call_graph，"
                        + "指定execId返回堆栈文件路径列表stackFilePathList等）；"
                        + "jdk_env_db=查询JDK环境库生成任务状态（只需execId，省略时返回最近生成任务列表）；"
                        + "compat_check=查询兼容性检查执行状态（需projectId，可传execId查询指定执行，省略时返回项目最近一次检查；"
                        + "completed时返回resultDirPath与分析总览摘要overviewSummary；兼容性检查为同步执行，"
                        + "MCP客户端调用超时后可凭本查询恢复执行状态与结果目录）。"
                        + "direction: 4callee=向上/查谁调用，4caller=向下/查调用了什么。")
                .addProperty(McpParamEnum.TYPE, "string",
                        "查询类型：analysis（静态分析）、call_graph（默认模板调用链）、find_stack（关键字调用堆栈）、"
                                + "jdk_env_db（JDK环境库生成任务）、compat_check（兼容性检查）", true)
                .addProperty(McpParamEnum.PROJECT_ID, "string",
                        "项目ID（type=analysis/call_graph/find_stack/compat_check时必填；type=jdk_env_db时不需要）", false)
                .addProperty(McpParamEnum.DIRECTION, "string",
                        "调用链方向：4callee（向上调用链，被调用方视角，查找谁调用了指定方法）或 4caller（向下调用链，调用方视角，"
                                + "查找指定方法调用了哪些方法）。type=call_graph/find_stack且未指定execId时必填，"
                                + "指定execId时非必填（方向取自执行记录，传入的direction不使用）", false)
                .addProperty(McpParamEnum.EXEC_ID, "string",
                        "执行ID。type=call_graph/find_stack：与direction至少指定一个，指定时返回该次执行的详细结果；"
                                + "type=jdk_env_db：指定时查询该生成任务，省略时返回最近任务列表；"
                                + "type=compat_check：指定时查询该次检查，省略时返回项目最近一次检查；"
                                + "type=analysis：不使用（该类型按projectId查询当前状态）", false)
                .addProperty(McpParamEnum.LIST_ALL, "boolean",
                        "是否返回全部历史执行记录（可选，默认false）。type=compat_check且省略execId时传true："
                                + "返回项目全部兼容性检查执行记录（按开始时间倒序的rows数组，含持久化的历史记录，"
                                + "每行字段同单次查询——status/resultDirPath/methodLevelResultDirPath等，用于复盘历史检查与定位旧结果目录）", false);
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        String type = McpToolHelper.getStringArg(arguments, McpParamEnum.TYPE);
        if (type == null || type.isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.QUERY_TYPE_EMPTY);
        }
        type = type.toLowerCase();
        if (!TYPE_ANALYSIS.equals(type) && !TYPE_CALL_GRAPH.equals(type) && !TYPE_FIND_STACK.equals(type)
                && !TYPE_JDK_ENV_DB.equals(type) && !TYPE_COMPAT_CHECK.equals(type)) {
            return McpToolHelper.createOperationFailResult(McpMessages.QUERY_TYPE_INVALID + ": " + type);
        }

        String projectId = McpToolHelper.getStringArg(arguments, McpParamEnum.PROJECT_ID);
        String direction = McpToolHelper.getStringArg(arguments, McpParamEnum.DIRECTION);
        if (direction != null) {
            direction = direction.trim().toLowerCase();
        }
        String execId = McpToolHelper.getStringArg(arguments, McpParamEnum.EXEC_ID);
        boolean hasExecId = execId != null && !execId.trim().isEmpty();

        try {
            switch (type) {
                case TYPE_ANALYSIS:
                    // analysis 类型不需要direction/execId
                    return handleAnalysis(projectId);
                case TYPE_CALL_GRAPH:
                    return handleCallGraphOrFindStack(projectId, direction, execId, hasExecId, true);
                case TYPE_FIND_STACK:
                    return handleCallGraphOrFindStack(projectId, direction, execId, hasExecId, false);
                case TYPE_JDK_ENV_DB:
                    // jdk_env_db 类型不需要projectId/direction
                    return handleJdkEnvDb(execId);
                case TYPE_COMPAT_CHECK:
                    return handleCompatCheck(projectId, execId, hasExecId,
                    Boolean.TRUE.equals(McpToolHelper.getBooleanArg(arguments, McpParamEnum.LIST_ALL)));
                default:
                    return McpToolHelper.createOperationFailResult(McpMessages.QUERY_TYPE_INVALID + ": " + type);
            }
        } catch (Exception e) {
            return McpToolHelper.createErrorResult(McpToolHelper.message(e));
        }
    }

    // ============================================================
    // type=analysis：查询项目静态分析执行状态（原query_analysis_status）
    // ============================================================

    private JsonNode handleAnalysis(String projectId) {
        if (projectId == null || projectId.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_ID_EMPTY);
        }

        // 检查项目是否存在
        if (!projectService.projectExists(projectId)) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_NOT_FOUND + projectId);
        }

        boolean executing = executeService.isProjectExecuting(projectId);

        ObjectNode data = objectMapper.createObjectNode();
        data.put(McpResultFields.EXECUTING, executing);

        ExecutionVO executionInfo = executeService.getProjectExecutionInfo(projectId);
        if (executionInfo != null) {
            if (executionInfo.getStatus() != null) {
                data.put(McpResultFields.STATUS, executionInfo.getStatus());
            }
            if (executionInfo.getDuration() != null) {
                data.put(McpResultFields.DURATION, executionInfo.getDuration());
            }
            if (executionInfo.getExecId() != null) {
                data.put(McpResultFields.EXEC_ID, executionInfo.getExecId());
            }
            if (executionInfo.getErrorMessage() != null) {
                data.put(McpResultFields.ERROR_MESSAGE, executionInfo.getErrorMessage());
            }
        }

        ObjectNode response = objectMapper.createObjectNode();
        response.put(McpResultFields.SUCCESS, true);
        response.set(McpResultFields.DATA, data);

        return McpToolHelper.createJsonResult(response);
    }

    // ============================================================
    // type=call_graph / find_stack：查询默认模板调用链/调用堆栈执行状态
    // （原query_call_graph_status / query_find_stack_status，二者参数校验逻辑一致）
    // ============================================================

    private JsonNode handleCallGraphOrFindStack(String projectId, String direction, String execId,
                                                boolean hasExecId, boolean callGraph) {
        if (projectId == null || projectId.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_ID_EMPTY);
        }

        // direction 仅在按方向查最近一次执行（未指定 execId）时必填；指定 execId 时 direction 非必填
        // （queryByExecId 不使用 direction，方向取自执行记录）
        if (!hasExecId && (direction == null || direction.isEmpty())) {
            return McpToolHelper.createOperationFailResult(McpMessages.DIRECTION_EMPTY_WITH_EXECID);
        }
        // direction 值校验仅在按方向查最近一次执行（未指定 execId）时进行；指定 execId 时 direction 不使用，跳过校验
        if (!hasExecId && direction != null && !direction.isEmpty()
                && !Constants.DIRECTION_4CALLEE.equals(direction) && !Constants.DIRECTION_4CALLER.equals(direction)) {
            return McpToolHelper.createOperationFailResult(McpMessages.DIRECTION_INVALID);
        }

        // 检查项目是否存在
        if (!projectService.projectExists(projectId)) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_NOT_FOUND + projectId);
        }

        // 如果指定了执行ID，查询指定执行的详细结果
        if (hasExecId) {
            return callGraph ? queryCallGraphByExecId(execId, projectId) : queryFindStackByExecId(execId, projectId);
        }

        // 未指定执行ID，查询默认模板的当前执行状态
        return callGraph ? queryDefaultTemplateStatus(projectId, direction)
                : queryDefaultTemplateFindStackStatus(projectId, direction);
    }

    /**
     * type=call_graph：根据执行ID查询详细结果
     */
    private JsonNode queryCallGraphByExecId(String execId, String projectId) {
        CallGraphExecutionRecord record = templateExecutionRecordService.getCallGraphRecordByExecId(execId);
        if (record == null) {
            return McpToolHelper.createNotFoundResult(McpMessages.EXEC_RECORD_NOT_FOUND + execId);
        }

        // 验证执行记录属于该项目
        if (!projectId.equals(record.getProjectId())) {
            return McpToolHelper.createQueryFailResult(McpMessages.EXEC_RECORD_NOT_BELONG);
        }

        ObjectNode data = objectMapper.createObjectNode();
        data.put(McpResultFields.EXEC_ID, record.getExecId());
        data.put(McpResultFields.PROJECT_ID, record.getProjectId());
        data.put(McpResultFields.TEMPLATE_ID, record.getTemplateId());
        data.put(McpResultFields.DIRECTION, record.getDirection());
        data.put(McpResultFields.STATUS, record.getStatus());
        if (record.getDuration() != null) {
            data.put(McpResultFields.DURATION, record.getDuration());
        }
        if (record.getOutputDir() != null) {
            data.put(McpResultFields.OUTPUT_DIR, record.getOutputDir());
        }
        if (record.getLogFilePath() != null) {
            data.put(McpResultFields.LOG_FILE_PATH, record.getLogFilePath());
        }
        if (record.getErrorMessage() != null) {
            data.put(McpResultFields.ERROR_MESSAGE, record.getErrorMessage());
        }
        SimpleDateFormat sdf = new SimpleDateFormat(Constants.TIME_FORMAT);
        if (record.getStartTime() != null) {
            data.put(McpResultFields.START_TIME, sdf.format(record.getStartTime()));
        }
        if (record.getEndTime() != null) {
            data.put(McpResultFields.END_TIME, sdf.format(record.getEndTime()));
        }

        // 从call_graph_file_info表查询并返回调用链文件路径Map
        List<CallGraphFileInfo> fileInfoList = templateExecutionRecordService.getCallGraphFileInfoByRecordId(record.getId());
        if (fileInfoList != null && !fileInfoList.isEmpty()) {
            ObjectNode filesNode = objectMapper.createObjectNode();
            for (CallGraphFileInfo fileInfo : fileInfoList) {
                ObjectNode infoNode = objectMapper.createObjectNode();
                infoNode.put(McpResultFields.ORIG_TEXT, fileInfo.getOrigText());
                infoNode.put(McpResultFields.FILE_PATH, fileInfo.getFilePath());
                filesNode.set(fileInfo.getEntryMethod(), infoNode);
            }
            data.set(McpResultFields.METHOD_CALL_GRAPH_FILE_PATH_MAP, filesNode);
        }

        // 扫描输出目录中的 !not_found.txt 标记文件（库对未命中入口方法生成的标记，文件名即未命中入口），
        // 使 AI 无需自行翻目录即可识别"执行 completed 但入口未命中"的情况
        ArrayNode notFoundNode = McpToolHelper.scanNotFoundFiles(record.getOutputDir());
        if (notFoundNode != null) {
            data.set(McpResultFields.NOT_FOUND_FILES, notFoundNode);
        }

        ObjectNode response = objectMapper.createObjectNode();
        response.put(McpResultFields.SUCCESS, true);
        response.set(McpResultFields.DATA, data);

        return McpToolHelper.createJsonResult(response);
    }

    /**
     * type=find_stack：根据执行ID查询详细结果
     */
    private JsonNode queryFindStackByExecId(String execId, String projectId) {
        FindStackExecutionRecord record = templateExecutionRecordService.getFindStackRecordByExecId(execId);
        if (record == null) {
            return McpToolHelper.createNotFoundResult(McpMessages.EXEC_RECORD_NOT_FOUND + execId);
        }

        // 验证执行记录属于该项目
        if (!projectId.equals(record.getProjectId())) {
            return McpToolHelper.createQueryFailResult(McpMessages.EXEC_RECORD_NOT_BELONG);
        }

        ObjectNode data = objectMapper.createObjectNode();
        data.put(McpResultFields.EXEC_ID, record.getExecId());
        data.put(McpResultFields.PROJECT_ID, record.getProjectId());
        data.put(McpResultFields.TEMPLATE_ID, record.getTemplateId());
        data.put(McpResultFields.DIRECTION, record.getDirection());
        data.put(McpResultFields.STATUS, record.getStatus());
        // 将换行分隔的字符串拆分为数组返回，与输入格式保持一致
        if (record.getEntryMethods() != null) {
            data.putPOJO(McpResultFields.ENTRY_METHODS, Arrays.asList(record.getEntryMethods().split("\n")));
        }
        if (record.getKeywords() != null) {
            data.putPOJO(McpResultFields.KEYWORDS, Arrays.asList(record.getKeywords().split("\n")));
        }
        if (record.getDuration() != null) {
            data.put(McpResultFields.DURATION, record.getDuration());
        }
        if (record.getOutputDir() != null) {
            data.put(McpResultFields.OUTPUT_DIR, record.getOutputDir());
        }
        if (record.getLogFilePath() != null) {
            data.put(McpResultFields.LOG_FILE_PATH, record.getLogFilePath());
        }
        if (record.getErrorMessage() != null) {
            data.put(McpResultFields.ERROR_MESSAGE, record.getErrorMessage());
        }
        SimpleDateFormat sdf = new SimpleDateFormat(Constants.TIME_FORMAT);
        if (record.getStartTime() != null) {
            data.put(McpResultFields.START_TIME, sdf.format(record.getStartTime()));
        }
        if (record.getEndTime() != null) {
            data.put(McpResultFields.END_TIME, sdf.format(record.getEndTime()));
        }

        // 扫描输出目录中的 !not_found.txt 标记文件（库对未命中入口方法生成的标记，文件名即未命中入口），
        // 与 type=call_graph 行为一致
        ArrayNode notFoundNode = McpToolHelper.scanNotFoundFiles(record.getOutputDir());
        if (notFoundNode != null) {
            data.set(McpResultFields.NOT_FOUND_FILES, notFoundNode);
        }

        // 返回堆栈文件路径信息（从JSON格式反序列化为数组）
        if (record.getStackFilePaths() != null && !record.getStackFilePaths().isEmpty()) {
            try {
                List<String> stackFilePathList = objectMapper.readValue(record.getStackFilePaths(),
                        new TypeReference<List<String>>() {});
                if (stackFilePathList != null && !stackFilePathList.isEmpty()) {
                    data.putPOJO(McpResultFields.STACK_FILE_PATH_LIST, stackFilePathList);
                }
            } catch (Exception e) {
                // JSON解析失败时返回警告信息
                logger.warn("堆栈文件路径JSON解析失败: {}", e.getMessage(), e);
                data.put(McpResultFields.STACK_FILE_PATH_PARSE_WARNING, McpMessages.STACK_FILE_PATH_PARSE_WARNING);
            }
        }
        if (record.getOtherFormsStackDirPaths() != null && !record.getOtherFormsStackDirPaths().isEmpty()) {
            try {
                List<String> otherFormsStackDirPathList = objectMapper.readValue(record.getOtherFormsStackDirPaths(),
                        new TypeReference<List<String>>() {});
                if (otherFormsStackDirPathList != null && !otherFormsStackDirPathList.isEmpty()) {
                    data.putPOJO(McpResultFields.OTHER_FORMS_STACK_DIR_PATH_LIST, otherFormsStackDirPathList);
                }
            } catch (Exception e) {
                // JSON解析失败时返回警告信息
                logger.warn("其他堆栈目录路径JSON解析失败: {}", e.getMessage(), e);
                data.put(McpResultFields.OTHER_FORMS_STACK_DIR_PATH_PARSE_WARNING, McpMessages.OTHER_FORMS_STACK_DIR_PATH_PARSE_WARNING);
            }
        }

        ObjectNode response = objectMapper.createObjectNode();
        response.put(McpResultFields.SUCCESS, true);
        response.set(McpResultFields.DATA, data);

        return McpToolHelper.createJsonResult(response);
    }

    /**
     * type=call_graph：查询默认模板的当前执行状态
     */
    private JsonNode queryDefaultTemplateStatus(String projectId, String direction) {
        String defaultTemplateId = executeServiceImpl.getDefaultTemplateId(projectId, direction);

        if (defaultTemplateId == null) {
            ObjectNode data = objectMapper.createObjectNode();
            data.put(McpResultFields.EXECUTING, false);
            data.put(McpResultFields.FOUND, false);

            ObjectNode response = objectMapper.createObjectNode();
            response.put(McpResultFields.SUCCESS, true);
            response.set(McpResultFields.DATA, data);

            return McpToolHelper.createJsonResult(response);
        }

        ExecutionVO executionInfo = executeService.getLatestCallGraphExecutionInfo(defaultTemplateId);
        boolean executing = executionInfo != null && Constants.EXEC_STATUS_RUNNING.equals(executionInfo.getStatus());

        ObjectNode data = objectMapper.createObjectNode();
        data.put(McpResultFields.EXECUTING, executing);
        data.put(McpResultFields.FOUND, true);
        if (executionInfo != null) {
            if (executionInfo.getStatus() != null) {
                data.put(McpResultFields.STATUS, executionInfo.getStatus());
            }
            if (executionInfo.getDuration() != null) {
                data.put(McpResultFields.DURATION, executionInfo.getDuration());
            }
            if (executionInfo.getExecId() != null) {
                data.put(McpResultFields.EXEC_ID, executionInfo.getExecId());
            }
            if (executionInfo.getErrorMessage() != null) {
                data.put(McpResultFields.ERROR_MESSAGE, executionInfo.getErrorMessage());
            }
        } else {
            data.put(McpResultFields.HAS_EXECUTION_RECORD, false);
            data.put(McpResultFields.NOTE, McpMessages.noExecutionRecord(McpToolEnum.EXECUTE_DEFAULT_TEMPLATE.getName(), "执行调用链生成"));
        }

        ObjectNode response = objectMapper.createObjectNode();
        response.put(McpResultFields.SUCCESS, true);
        response.set(McpResultFields.DATA, data);

        return McpToolHelper.createJsonResult(response);
    }

    /**
     * type=find_stack：查询默认模板的当前find-stack执行状态
     */
    private JsonNode queryDefaultTemplateFindStackStatus(String projectId, String direction) {
        String defaultTemplateId = executeServiceImpl.getDefaultTemplateId(projectId, direction);

        if (defaultTemplateId == null) {
            ObjectNode data = objectMapper.createObjectNode();
            data.put(McpResultFields.EXECUTING, false);
            data.put(McpResultFields.FOUND, false);

            ObjectNode response = objectMapper.createObjectNode();
            response.put(McpResultFields.SUCCESS, true);
            response.set(McpResultFields.DATA, data);

            return McpToolHelper.createJsonResult(response);
        }

        ExecutionVO executionInfo = executeService.getLatestFindStackExecutionInfo(defaultTemplateId);
        boolean executing = executionInfo != null && Constants.EXEC_STATUS_RUNNING.equals(executionInfo.getStatus());

        ObjectNode data = objectMapper.createObjectNode();
        data.put(McpResultFields.EXECUTING, executing);
        data.put(McpResultFields.FOUND, true);
        if (executionInfo != null) {
            if (executionInfo.getStatus() != null) {
                data.put(McpResultFields.STATUS, executionInfo.getStatus());
            }
            if (executionInfo.getDuration() != null) {
                data.put(McpResultFields.DURATION, executionInfo.getDuration());
            }
            if (executionInfo.getExecId() != null) {
                data.put(McpResultFields.EXEC_ID, executionInfo.getExecId());
            }
            if (executionInfo.getErrorMessage() != null) {
                data.put(McpResultFields.ERROR_MESSAGE, executionInfo.getErrorMessage());
            }
        } else {
            data.put(McpResultFields.HAS_EXECUTION_RECORD, false);
            data.put(McpResultFields.NOTE, McpMessages.noExecutionRecord(McpToolEnum.EXECUTE_DEFAULT_TEMPLATE_FIND_STACK.getName(), "执行根据关键字生成调用堆栈"));
        }

        ObjectNode response = objectMapper.createObjectNode();
        response.put(McpResultFields.SUCCESS, true);
        response.set(McpResultFields.DATA, data);

        return McpToolHelper.createJsonResult(response);
    }

    // ============================================================
    // type=jdk_env_db：查询JDK环境库生成任务状态（原query_jdk_env_db_status）
    // ============================================================

    private JsonNode handleJdkEnvDb(String execId) {
        // 不传execId：返回最近的生成任务列表
        if (execId == null || execId.trim().isEmpty()) {
            ArrayNode records = objectMapper.createArrayNode();
            for (JdkEnvDbGenVO vo : compatService.listRecentJdkEnvDbGenerations(10)) {
                records.add(objectMapper.valueToTree(vo));
            }
            ObjectNode data = objectMapper.createObjectNode();
            data.set(McpResultFields.ROWS, records);
            data.put(McpResultFields.TOTAL_COUNT, records.size());
            return McpToolHelper.createDataJsonResult(data);
        }

        // 按execId查询
        JdkEnvDbGenVO vo = compatService.queryJdkEnvDbGeneration(execId);
        if (vo == null) {
            return McpToolHelper.createOperationFailResult("JDK环境库生成任务不存在: " + execId
                    + "（服务重启后任务信息会丢失，可直接调用 compat_gen_analysis_pack 传入jdkDir重新触发生成）");
        }
        return McpToolHelper.createDataJsonResult(vo);
    }

    // ============================================================
    // type=compat_check：查询兼容性检查执行状态（新增，检查执行记录在CompatServiceImpl内存注册表）
    // ============================================================

    private JsonNode handleCompatCheck(String projectId, String execId, boolean hasExecId, boolean listAll) {
        if (projectId == null || projectId.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_ID_EMPTY);
        }

        // 检查项目是否存在
        if (!projectService.projectExists(projectId)) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_NOT_FOUND + projectId);
        }

        // 2026-10-18：未指定execId且listAll=true时返回项目全部历史执行记录（含持久化恢复的记录）
        if (!hasExecId && listAll) {
            java.util.List<CompatCheckExecVO> history = compatService.queryCompatCheckExecutionHistory(projectId);
            com.fasterxml.jackson.databind.node.ObjectNode data = objectMapper.createObjectNode();
            data.put("totalCount", history.size());
            com.fasterxml.jackson.databind.node.ArrayNode rows = data.putArray("rows");
            for (CompatCheckExecVO historyVo : history) {
                rows.add(objectMapper.valueToTree(historyVo));
            }
            data.put("note", "项目全部兼容性检查执行记录（按开始时间倒序，含持久化的历史记录）");
            return McpToolHelper.createDataJsonResult(data);
        }

        // 指定execId：查询该次检查（验证属于该项目）；未指定：查询项目最近一次检查
        CompatCheckExecVO vo = hasExecId
                ? compatService.queryCompatCheckExecution(execId)
                : compatService.queryLatestCompatCheckExecution(projectId);
        if (vo == null) {
            // 2026-10-18：执行记录已持久化（重启后恢复），查不到代表该execId不存在（输错或从未执行），
            // 服务重启时仍在执行的记录会被标记为failed（中断说明）而非消失
            return McpToolHelper.createNotFoundResult(hasExecId
                    ? McpMessages.EXEC_RECORD_NOT_FOUND + execId + "（执行记录不存在，请确认execId；执行记录已持久化，服务重启后仍可查询）"
                    : McpMessages.COMPAT_CHECK_NO_EXECUTION);
        }

        // 验证执行记录属于该项目
        if (hasExecId && !projectId.equals(vo.getProjectId())) {
            return McpToolHelper.createQueryFailResult(McpMessages.EXEC_RECORD_NOT_BELONG);
        }

        return McpToolHelper.createDataJsonResult(vo);
    }
}
