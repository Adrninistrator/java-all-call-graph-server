package com.github.adrninistrator.jacgserver.controller;

import com.github.adrninistrator.jacgserver.constant.ErrorCode;
import com.github.adrninistrator.jacgserver.model.entity.CodeGraphQuerySql;
import com.github.adrninistrator.jacgserver.model.vo.ResponseResult;
import com.github.adrninistrator.jacgserver.service.CodeGraphQuerySqlService;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import com.github.adrninistrator.jacgserver.util.ResponseUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 代码图谱查询SQL管理控制器
 * §四：仅保留只读查询（list / 单条）；写功能（新增/修改/删除）已移除，表为预置只读模板库。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@RestController
@RequestMapping("/api/v1/projects/{projectId}/code-graph-query-sql")
public class CodeGraphQuerySqlController {

    private static final Logger logger = LoggerFactory.getLogger(CodeGraphQuerySqlController.class);

    @Autowired
    private CodeGraphQuerySqlService codeGraphQuerySqlService;

    @Autowired
    private ProjectService projectService;

    /**
     * GET / — 查询记录列表（全局预置只读模板，按场景关键字模糊匹配）
     */
    @GetMapping
    public ResponseResult listRecords(@PathVariable String projectId,
                                       @RequestParam(required = false) String scenarioKeyword) {
        checkProject(projectId);

        List<CodeGraphQuerySql> records;
        if (scenarioKeyword != null && !scenarioKeyword.trim().isEmpty()) {
            records = codeGraphQuerySqlService.selectByScenarioKeyword(scenarioKeyword.trim());
        } else {
            records = codeGraphQuerySqlService.selectAll();
        }

        Map<String, Object> data = new HashMap<>();
        data.put("rowCount", records != null ? records.size() : 0);
        data.put("rows", records);
        return ResponseUtil.success(data);
    }

    /**
     * GET /{id} — 获取单条记录
     */
    @GetMapping("/{id}")
    public ResponseResult getRecord(@PathVariable String projectId,
                                     @PathVariable Long id) {
        checkProject(projectId);

        CodeGraphQuerySql record = codeGraphQuerySqlService.selectById(id);
        if (record == null) {
            return ResponseUtil.error(ErrorCode.NOT_FOUND, "记录不存在: " + id);
        }
        return ResponseUtil.success(record);
    }

    /**
     * 校验项目是否存在
     */
    private void checkProject(String projectId) {
        if (projectId == null || projectId.trim().isEmpty()) {
            throw new IllegalArgumentException("项目ID不能为空");
        }
        if (!projectService.projectExists(projectId)) {
            throw new IllegalArgumentException("项目不存在: " + projectId);
        }
    }
}
