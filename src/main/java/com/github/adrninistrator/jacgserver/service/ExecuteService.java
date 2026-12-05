package com.github.adrninistrator.jacgserver.service;

import com.github.adrninistrator.jacgserver.model.vo.ExecutionVO;

import java.util.List;

/**
 * 执行服务接口
 *
 * @author adrninistrator
 * @since 1.0.0
 */
public interface ExecuteService {

    /**
     * 执行静态分析
     *
     * @param projectId 项目ID
     * @return 执行信息
     */
    ExecutionVO executeAnalysis(String projectId);

    /**
     * 执行调用链生成
     *
     * @param projectId  项目ID
     * @param templateId 模板ID
     * @return 执行信息
     */
    ExecutionVO executeCallGraph(String projectId, String templateId);

    /**
     * 查询执行状态
     *
     * @param execId 执行ID
     * @return 执行信息
     */
    ExecutionVO getExecutionStatus(String execId);

    /**
     * 获取执行日志
     *
     * @param execId 执行ID
     * @param lines  行数
     * @return 日志内容
     */
    List<String> getExecutionLogs(String execId, int lines);

    /**
     * 检查项目是否正在执行静态分析
     *
     * @param projectId 项目ID
     * @return 是否正在执行
     */
    boolean isProjectExecuting(String projectId);

    /**
     * 检查模板是否正在执行调用链生成
     *
     * @param templateId 模板ID
     * @return 是否正在执行
     */
    boolean isTemplateExecuting(String templateId);

    boolean isAnyDefaultTemplateExecuting(String projectId);

    /**
     * 获取项目当前执行状态信息
     *
     * @param projectId 项目ID
     * @return 执行信息（包含执行状态和耗时）
     */
    ExecutionVO getProjectExecutionInfo(String projectId);

    /**
     * 获取模板当前执行状态信息
     *
     * @param templateId 模板ID
     * @return 执行信息（包含执行状态和耗时）
     */
    ExecutionVO getTemplateExecutionInfo(String templateId);

    /**
     * 查询模板最近的调用链执行信息（仅查 call_graph_execution_record，不查 find_stack）
     */
    ExecutionVO getLatestCallGraphExecutionInfo(String templateId);

    /**
     * 查询模板最近的堆栈执行信息（仅查 find_stack_execution_record，不查 call_graph）
     */
    ExecutionVO getLatestFindStackExecutionInfo(String templateId);

    /**
     * 执行根据关键字生成调用堆栈
     *
     * @param projectId  项目ID
     * @param templateId 模板ID
     * @return 执行信息
     */
    ExecutionVO executeFindStack(String projectId, String templateId);

    /**
     * 执行默认模板（供MCP工具调用，异步执行）
     *
     * @param projectId    项目ID
     * @param direction    调用链方向：4caller(向下), 4callee(向上)
     * @param entryMethods 入口类/方法列表
     * @param depthLimit   调用链深度限制（可选，仅当次执行生效、不写入模板配置；
     *                     null 表示使用模板配置的 gen.call.graph.depth.limit 值，0 表示不限制）
     * @return 执行信息（包含执行ID）
     */
    ExecutionVO executeDefaultTemplate(String projectId, String direction, java.util.List<String> entryMethods,
                                       Integer depthLimit);

    /**
     * 执行默认模板并根据关键字生成调用堆栈（供MCP工具调用，异步执行）
     *
     * @param projectId    项目ID
     * @param direction    调用链方向：4caller(向下), 4callee(向上)
     * @param entryMethods 入口类/方法列表
     * @param keywordList  生成调用堆栈的关键字列表
     * @param depthLimit   调用链深度限制（可选，仅当次执行生效、不写入模板配置；
     *                     null 表示使用模板配置的 gen.call.graph.depth.limit 值，0 表示不限制）
     * @return 执行信息（包含执行ID）
     */
    ExecutionVO executeDefaultTemplateFindStack(String projectId, String direction, java.util.List<String> entryMethods,
                                                 java.util.List<String> keywordList, Integer depthLimit);
}
