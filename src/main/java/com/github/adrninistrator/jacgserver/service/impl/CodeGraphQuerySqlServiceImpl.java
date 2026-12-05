package com.github.adrninistrator.jacgserver.service.impl;

import com.github.adrninistrator.jacgserver.mapper.CodeGraphQuerySqlMapper;
import com.github.adrninistrator.jacgserver.model.entity.CodeGraphQuerySql;
import com.github.adrninistrator.jacgserver.service.CodeGraphQuerySqlService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 代码图谱查询SQL记录服务实现类（§四：仅保留只读查询，写功能已移除）
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Service
public class CodeGraphQuerySqlServiceImpl implements CodeGraphQuerySqlService {

    @Autowired
    private CodeGraphQuerySqlMapper codeGraphQuerySqlMapper;

    @Override
    public CodeGraphQuerySql selectById(Long id) {
        return codeGraphQuerySqlMapper.selectById(id);
    }

    @Override
    public List<CodeGraphQuerySql> selectByScenarioKeyword(String scenarioKeyword) {
        return codeGraphQuerySqlMapper.selectByScenarioKeyword(scenarioKeyword);
    }

    @Override
    public List<CodeGraphQuerySql> selectAll() {
        return codeGraphQuerySqlMapper.selectAll();
    }

    @Override
    public List<CodeGraphQuerySql> selectByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return new java.util.ArrayList<>();
        }
        return codeGraphQuerySqlMapper.selectByIds(ids);
    }
}
