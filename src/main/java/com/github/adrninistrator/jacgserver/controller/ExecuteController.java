package com.github.adrninistrator.jacgserver.controller;

import com.github.adrninistrator.jacgserver.config.ServerModeService;
import com.github.adrninistrator.jacgserver.constant.ErrorCode;
import com.github.adrninistrator.jacgserver.enums.ServerModeEnum;
import com.github.adrninistrator.jacgserver.model.vo.ExecutionVO;
import com.github.adrninistrator.jacgserver.model.vo.ResponseResult;
import com.github.adrninistrator.jacgserver.service.ExecuteService;
import com.github.adrninistrator.jacgserver.util.ResponseUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 执行控制器
 * <p>
 * 常规分析与模板执行仅 analysis 模式可用；compat 模式返回不支持。
 * 执行状态/日志等只读接口保持可用。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@RestController
@RequestMapping("/api/v1")
public class ExecuteController {

    @Autowired
    private ExecuteService executeService;

    @Autowired
    private ServerModeService serverModeService;

    /**
     * 执行静态分析
     */
    @PostMapping("/projects/{projectId}/execute/analysis")
    public ResponseResult executeAnalysis(@PathVariable String projectId) {
        ResponseResult modeError = checkAnalysisMode();
        if (modeError != null) {
            return modeError;
        }
        ExecutionVO execution = executeService.executeAnalysis(projectId);
        return ResponseUtil.success(execution);
    }

    /**
     * 执行调用链生成
     */
    @PostMapping("/projects/{projectId}/templates/{templateId}/execute/callgraph")
    public ResponseResult executeCallGraph(@PathVariable String projectId, @PathVariable String templateId) {
        ResponseResult modeError = checkAnalysisMode();
        if (modeError != null) {
            return modeError;
        }
        ExecutionVO execution = executeService.executeCallGraph(projectId, templateId);
        return ResponseUtil.success(execution);
    }

    /**
     * 执行根据关键字生成调用堆栈
     */
    @PostMapping("/projects/{projectId}/templates/{templateId}/execute/findstack")
    public ResponseResult executeFindStack(@PathVariable String projectId, @PathVariable String templateId) {
        ResponseResult modeError = checkAnalysisMode();
        if (modeError != null) {
            return modeError;
        }
        ExecutionVO execution = executeService.executeFindStack(projectId, templateId);
        return ResponseUtil.success(execution);
    }

    /**
     * 查询执行状态
     */
    @GetMapping("/executions/{execId}/status")
    public ResponseResult getExecutionStatus(@PathVariable String execId) {
        ExecutionVO execution = executeService.getExecutionStatus(execId);
        return ResponseUtil.success(execution);
    }

    /**
     * 检查项目是否正在执行静态分析
     */
    @GetMapping("/projects/{projectId}/executing")
    public ResponseResult isProjectExecuting(@PathVariable String projectId) {
        Map<String, Object> data = new HashMap<>();
        data.put("executing", executeService.isProjectExecuting(projectId));
        // 返回执行状态信息（包含执行耗时）
        ExecutionVO executionInfo = executeService.getProjectExecutionInfo(projectId);
        if (executionInfo != null) {
            data.put("duration", executionInfo.getDuration());
            data.put("status", executionInfo.getStatus());
        }
        return ResponseUtil.success(data);
    }

    /**
     * 检查模板是否正在执行调用链生成
     */
    @GetMapping("/projects/{projectId}/templates/{templateId}/executing")
    public ResponseResult isTemplateExecuting(@PathVariable String projectId, @PathVariable String templateId) {
        Map<String, Object> data = new HashMap<>();
        data.put("executing", executeService.isTemplateExecuting(templateId));
        // 返回执行状态信息（包含执行耗时）
        ExecutionVO executionInfo = executeService.getTemplateExecutionInfo(templateId);
        if (executionInfo != null) {
            data.put("duration", executionInfo.getDuration());
            data.put("status", executionInfo.getStatus());
        }
        return ResponseUtil.success(data);
    }

    /**
     * 获取执行日志
     */
    @GetMapping("/executions/{execId}/logs")
    public ResponseResult getExecutionLogs(
            @PathVariable String execId,
            @RequestParam(required = false, defaultValue = "100") int lines) {
        List<String> logs = executeService.getExecutionLogs(execId, lines);
        Map<String, Object> data = new HashMap<>();
        data.put("logs", logs);
        return ResponseUtil.success(data);
    }

    /**
     * 常规分析/模板执行仅 analysis 模式可用；compat 模式返回不支持。
     */
    private ResponseResult checkAnalysisMode() {
        if (serverModeService.getMode() != ServerModeEnum.ANALYSIS) {
            return ResponseUtil.error(ErrorCode.BAD_REQUEST,
                    "常规分析与模板执行仅在 analysis 模式可用；当前 server.mode=" + serverModeService.getModeValue());
        }
        return null;
    }
}
