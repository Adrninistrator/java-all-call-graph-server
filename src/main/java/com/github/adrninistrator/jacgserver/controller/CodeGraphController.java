package com.github.adrninistrator.jacgserver.controller;

import com.adrninistrator.jacg.dto.db.SqlInfo;
import com.adrninistrator.jacg.dto.db.TableColumnInfo;
import com.github.adrninistrator.jacgserver.constant.ErrorCode;
import com.github.adrninistrator.jacgserver.model.vo.CodeGraphDataVO;
import com.github.adrninistrator.jacgserver.model.vo.CodeGraphQueryDTO;
import com.github.adrninistrator.jacgserver.model.vo.CodeGraphTableVO;
import com.github.adrninistrator.jacgserver.model.vo.ResponseResult;
import com.github.adrninistrator.jacgserver.service.MetadataService;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import com.github.adrninistrator.jacgserver.util.ResponseUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 代码图谱数据浏览控制器
 * 将 MetadataService 暴露为 HTTP 接口，供项目页面的"查看代码图谱"功能调用。
 * 复用现有 MetadataService（内部维护各项目的 DbOperWrapper 缓存），不新建数据源。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@RestController
@RequestMapping("/api/v1/projects/{projectId}/code-graph")
public class CodeGraphController {

    private static final Logger logger = LoggerFactory.getLogger(CodeGraphController.class);

    @Autowired
    private MetadataService metadataService;

    @Autowired
    private ProjectService projectService;

    /**
     * GET /tables — 获取表名 + 注释列表（不含行数，快速加载）
     * 当项目未执行静态分析导致数据库不可用时，返回空表列表及准确错误提示
     */
    @GetMapping("/tables")
    public ResponseResult listTables(@PathVariable String projectId) {
        checkProject(projectId);
        Map<String, Object> data = safeGetTableNameAndCommentMapWithData(projectId);
        return ResponseUtil.success(data);
    }

    /**
     * GET /tables/row-counts — 获取表名 → 行数映射（异步、按需加载）
     * 可选查询参数 tableName：指定单个表时只统计该表，否则统计全部表
     */
    @GetMapping("/tables/row-counts")
    public ResponseResult rowCounts(@PathVariable String projectId,
                                    @RequestParam(required = false) String tableName) {
        checkProject(projectId);
        Map<String, String> tableMap = safeGetTableNameAndCommentMap(projectId);

        Map<String, Long> counts = new LinkedHashMap<>();
        if (tableMap != null && !tableMap.isEmpty()) {
            if (tableName != null && !tableName.trim().isEmpty()) {
                // 单表统计，先校验白名单
                if (tableMap.containsKey(tableName)) {
                    counts.put(tableName, safeGetRowCount(projectId, tableName));
                }
            } else {
                // 统计全部表
                for (String name : tableMap.keySet()) {
                    counts.put(name, safeGetRowCount(projectId, name));
                }
            }
        }

        Map<String, Object> data = new HashMap<>();
        data.put("counts", counts);
        return ResponseUtil.success(data);
    }

    /**
     * GET /tables/{tableName}/columns — 获取指定表的列名 + 类型 + 注释（供 SQL 自动补全）
     * 复用 DbOperWrapper.queryTableColumnInfo（内置白名单过滤、适配多数据库）
     */
    @GetMapping("/tables/{tableName}/columns")
    public ResponseResult tableColumns(@PathVariable String projectId,
                                       @PathVariable String tableName) {
        checkProject(projectId);
        validateTable(projectId, tableName);

        List<TableColumnInfo> columnInfoList = metadataService.getTableColumnInfo(projectId, Collections.singletonList(tableName));

        List<Map<String, Object>> columns = new ArrayList<>();
        if (columnInfoList != null) {
            for (TableColumnInfo col : columnInfoList) {
                if (tableName.equals(col.getTableName())) {
                    Map<String, Object> column = new LinkedHashMap<>();
                    column.put("columnName", col.getColumnName());
                    column.put("columnType", col.getColumnType());
                    column.put("columnComment", col.getColumnComment());
                    columns.add(column);
                }
            }
        }

        Map<String, Object> data = new HashMap<>();
        data.put("tableName", tableName);
        data.put("columns", columns);
        return ResponseUtil.success(data);
    }

    /**
     * GET /tables/{tableName}/ddl — 获取指定表建表语句
     */
    @GetMapping("/tables/{tableName}/ddl")
    public ResponseResult tableDdl(@PathVariable String projectId,
                                   @PathVariable String tableName) {
        checkProject(projectId);
        validateTable(projectId, tableName);

        String ddl = metadataService.getCreateTableSql(projectId, false, tableName);
        if (ddl == null) {
            return ResponseUtil.error(ErrorCode.NOT_FOUND, "表不存在或未查询到建表语句: " + tableName);
        }

        Map<String, Object> data = new HashMap<>();
        data.put("tableName", tableName);
        data.put("createTableSql", ddl);
        return ResponseUtil.success(data);
    }

    /**
     * GET /tables/{tableName}/data — 获取指定表分页数据（动态列）
     */
    @GetMapping("/tables/{tableName}/data")
    public ResponseResult tableData(@PathVariable String projectId,
                                    @PathVariable String tableName,
                                    @RequestParam(defaultValue = "1") Integer pageNum,
                                    @RequestParam(defaultValue = "20") Integer pageSize) {
        checkProject(projectId);
        validateTable(projectId, tableName);

        if (pageNum == null || pageNum < 1) {
            pageNum = 1;
        }
        if (pageSize == null || pageSize < 1) {
            pageSize = 20;
        }
        if (pageSize > 100) {
            pageSize = 100;
        }
        int offset = (pageNum - 1) * pageSize;

        // 表名已通过白名单校验，拼接 SELECT ... LIMIT ? OFFSET ?
        String sql = "SELECT * FROM " + tableName + " LIMIT ? OFFSET ?";
        Map<Integer, Object> params = new HashMap<>();
        params.put(0, pageSize);
        params.put(1, offset);

        List<Map<String, Object>> rows = metadataService.queryData(projectId, false, sql, params);
        long total = metadataService.getRowCount(projectId, tableName);

        CodeGraphDataVO vo = new CodeGraphDataVO();
        vo.setTableName(tableName);
        vo.setPageNum(pageNum);
        vo.setPageSize(pageSize);
        vo.setTotal(total);
        vo.setRows(rows != null ? rows : Collections.<Map<String, Object>>emptyList());
        return ResponseUtil.success(vo);
    }

    /**
     * POST /query — 执行自定义只读 SELECT 查询
     * SQL 安全检查采用双重校验：
     * 1. DbOperWrapper.parseSqlInfo 解析 SQL 中涉及的表名及操作类型，若存在非 SELECT 操作则拒绝
     * 2. DbOperWrapper.validateSelectSql（Druid 解析器，仅允许 SELECT）+ PreparedStatement 参数化绑定
     */
    @PostMapping("/query")
    public ResponseResult customQuery(@PathVariable String projectId,
                                      @RequestBody CodeGraphQueryDTO dto) {
        checkProject(projectId);

        if (dto == null || dto.getSql() == null || dto.getSql().trim().isEmpty()) {
            return ResponseUtil.error(ErrorCode.BAD_REQUEST, "SQL语句不能为空");
        }
        String sql = dto.getSql().trim();

        // limit处理：未指定LIMIT→追加默认页数；已指定LIMIT但大于100→修改为LIMIT 100
        sql = addLimitIfAbsent(sql, dto.getPageSize());
        sql = enforceLimitMax(sql, 100);

        // 使用 parseSqlInfo 解析 SQL 中涉及的表名及操作类型
        List<SqlInfo> sqlInfoList = metadataService.parseSqlInfo(projectId, sql);
        if (sqlInfoList == null) {
            return ResponseUtil.error(ErrorCode.BAD_REQUEST, "SQL语句解析失败，请检查SQL语法是否正确");
        }
        // 检查是否存在非 SELECT 操作
        for (SqlInfo sqlInfo : sqlInfoList) {
            String sqlType = sqlInfo.getSqlType();
            if (!"select".equals(sqlType)) {
                return ResponseUtil.error(ErrorCode.BAD_REQUEST,
                        "仅允许执行SELECT查询语句，当前SQL涉及的操作类型: " + sqlType + "（表: " + sqlInfo.getTableName() + "）");
            }
        }

        // 解析查询参数（与 QueryDbDataTool 逻辑一致）
        Map<Integer, Object> paramMap = null;
        Map<String, Object> paramsInput = dto.getParams();
        if (paramsInput != null && !paramsInput.isEmpty()) {
            paramMap = new HashMap<>();
            for (Map.Entry<String, Object> entry : paramsInput.entrySet()) {
                try {
                    int index = Integer.parseInt(entry.getKey());
                    Object value = entry.getValue();
                    if (value == null) {
                        paramMap.put(index, null);
                    } else if (value instanceof Number || value instanceof Boolean) {
                        paramMap.put(index, value);
                    } else {
                        paramMap.put(index, value.toString());
                    }
                } catch (NumberFormatException e) {
                    return ResponseUtil.error(ErrorCode.BAD_REQUEST, "查询参数的key必须为数字（参数下标从0开始）: " + entry.getKey());
                }
            }
        }

        try {
            List<Map<String, Object>> resultList = metadataService.queryData(projectId, false, sql, paramMap);
            if (resultList == null) {
                return ResponseUtil.error(ErrorCode.INTERNAL_ERROR, "查询数据失败，请检查SQL语句是否正确（仅允许SELECT语句）");
            }

            // 直接透传查询结果，由 Jackson 按原始类型（Long/Integer/BigDecimal/String/Boolean/null）序列化
            // 与 /tables/{tableName}/data 接口及 QueryDbDataTool 保持一致，避免 Number→doubleValue 丢失精度、整数显示为 .0
            // 构建解析结果（表名+操作类型）
            List<Map<String, String>> sqlInfoResultList = new ArrayList<>();
            for (SqlInfo sqlInfo : sqlInfoList) {
                Map<String, String> info = new LinkedHashMap<>();
                info.put("tableName", sqlInfo.getTableName());
                info.put("sqlType", sqlInfo.getSqlType());
                sqlInfoResultList.add(info);
            }

            Map<String, Object> data = new HashMap<>();
            data.put("rowCount", resultList.size());
            data.put("rows", resultList);
            data.put("sqlInfoList", sqlInfoResultList);
            return ResponseUtil.success(data);
        } catch (IllegalArgumentException e) {
            return ResponseUtil.error(ErrorCode.BAD_REQUEST, e.getMessage());
        } catch (Exception e) {
            logger.error("自定义查询失败: projectId={}", projectId, e);
            return ResponseUtil.error(ErrorCode.INTERNAL_ERROR, "查询失败: " + e.getMessage());
        }
    }

    /**
     * DELETE /cache — 释放当前项目代码图谱相关的数据库表缓存（表名+注释、表结构信息）
     * 前端关闭代码图谱页面时调用，避免缓存长期占用内存。不关闭数据库连接（连接仅在项目删除时关闭）。
     * 操作幂等，未缓存时不报错；不校验项目存在性，避免关闭已删除项目的页面时报错。
     */
    @DeleteMapping("/cache")
    public ResponseResult clearCache(@PathVariable String projectId) {
        metadataService.clearCodeGraphCache(projectId);
        return ResponseUtil.success();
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

    /**
     * 校验表名属于当前项目（白名单），防止表名注入
     * 表名不能使用 ? 参数化绑定，因此拼接 SQL 前必须验证
     */
    private void validateTable(String projectId, String tableName) {
        if (tableName == null || !tableName.matches("^[a-zA-Z0-9_]+$")) {
            throw new IllegalArgumentException("表名不合法: " + tableName);
        }
        Map<String, String> tables = safeGetTableNameAndCommentMap(projectId);
        if (tables == null || !tables.containsKey(tableName)) {
            throw new IllegalArgumentException("表不存在: " + tableName);
        }
    }

    /**
     * 安全获取表名及注释映射，当数据库不可用时返回空Map而非抛出异常
     * 适用于项目未执行静态分析导致H2数据库文件不存在的场景
     * 将异常信息写入返回数据中的 errorMessage 字段，供前端展示准确提示
     */
    private Map<String, Object> safeGetTableNameAndCommentMapWithData(String projectId) {
        Map<String, Object> result = new HashMap<>();
        try {
            Map<String, String> tableMap = metadataService.getTableNameAndCommentMap(projectId, false);
            List<CodeGraphTableVO> tables = new ArrayList<>();
            if (tableMap != null) {
                for (Map.Entry<String, String> entry : tableMap.entrySet()) {
                    tables.add(new CodeGraphTableVO(entry.getKey(), entry.getValue()));
                }
            }
            // 按表名排序
            tables.sort((a, b) -> a.getTableName().compareToIgnoreCase(b.getTableName()));
            result.put("tableCount", tables.size());
            result.put("tables", tables);
            result.put("errorMessage", null);
        } catch (IllegalArgumentException e) {
            // H2数据库文件不存在等预期异常，返回准确提示
            logger.warn("获取项目数据库表名失败: projectId={}, error={}", projectId, e.getMessage());
            result.put("tableCount", 0);
            result.put("tables", Collections.emptyList());
            result.put("errorMessage", e.getMessage());
        } catch (Exception e) {
            logger.warn("获取项目数据库表名失败: projectId={}, error={}", projectId, e.getMessage());
            result.put("tableCount", 0);
            result.put("tables", Collections.emptyList());
            result.put("errorMessage", "数据库连接失败，请确认项目已完成静态分析");
        }
        return result;
    }

    /**
     * 安全获取表名及注释映射，当数据库不可用时返回空Map而非抛出异常
     * 适用于 validateTable 等内部调用场景，不需要错误提示
     */
    private Map<String, String> safeGetTableNameAndCommentMap(String projectId) {
        try {
            return metadataService.getTableNameAndCommentMap(projectId, false);
        } catch (Exception e) {
            logger.warn("获取项目数据库表名失败（可能未完成静态分析）: projectId={}, error={}", projectId, e.getMessage());
            return Collections.emptyMap();
        }
    }

    /**
     * 安全获取表行数，当查询失败时返回0
     */
    private long safeGetRowCount(String projectId, String tableName) {
        try {
            return metadataService.getRowCount(projectId, tableName);
        } catch (Exception e) {
            logger.warn("获取表行数失败: projectId={}, tableName={}, error={}", projectId, tableName, e.getMessage());
            return 0;
        }
    }

    /**
     * 当SQL语句未指定LIMIT时，自动添加LIMIT子句
     * 使用默认一页展示的数据量（pageSize），防止查询返回过多数据
     * 使用Druid SQL解析器精确判断SELECT语句是否已包含LIMIT子句
     *
     * @param sql      原始SQL语句
     * @param pageSize 每页数量，为null或小于1时使用默认值20，上限100
     * @return 处理后的SQL语句
     */
    private String addLimitIfAbsent(String sql, Integer pageSize) {
        if (pageSize == null || pageSize < 1) {
            pageSize = 20;
        }
        if (pageSize > 100) {
            pageSize = 100;
        }

        // 使用Druid SQL解析器精确判断SELECT语句是否已包含LIMIT子句
        if (hasLimitInSql(sql)) {
            return sql;
        }

        // SQL未指定LIMIT，自动追加
        logger.info("SQL未指定LIMIT，自动添加LIMIT {}: {}", pageSize, sql);
        return sql + " LIMIT " + pageSize;
    }

    /**
     * 当SQL语句已指定LIMIT但值大于maxLimit时，将LIMIT修改为maxLimit
     * 使用Druid SQL解析器精确改写最外层SELECT的LIMIT子句（与hasLimitInSql判断范围一致，不处理子查询内LIMIT）
     * 参数化的LIMIT（如 LIMIT ?）或Druid解析失败时不修改，原样返回
     *
     * @param sql      原始SQL语句
     * @param maxLimit 限制的最大行数
     * @return 处理后的SQL语句
     */
    private String enforceLimitMax(String sql, int maxLimit) {
        try {
            List<com.alibaba.druid.sql.ast.SQLStatement> statementList =
                    com.alibaba.druid.sql.SQLUtils.parseStatements(sql, com.alibaba.druid.DbType.mysql);
            boolean changed = false;
            for (com.alibaba.druid.sql.ast.SQLStatement stmt : statementList) {
                if (!(stmt instanceof com.alibaba.druid.sql.ast.statement.SQLSelectStatement)) {
                    continue;
                }
                com.alibaba.druid.sql.ast.statement.SQLSelectQuery query =
                        ((com.alibaba.druid.sql.ast.statement.SQLSelectStatement) stmt).getSelect().getQuery();
                com.alibaba.druid.sql.ast.SQLLimit limit = null;
                if (query instanceof com.alibaba.druid.sql.dialect.mysql.ast.statement.MySqlSelectQueryBlock) {
                    limit = ((com.alibaba.druid.sql.dialect.mysql.ast.statement.MySqlSelectQueryBlock) query).getLimit();
                } else if (query instanceof com.alibaba.druid.sql.ast.statement.SQLUnionQuery) {
                    limit = ((com.alibaba.druid.sql.ast.statement.SQLUnionQuery) query).getLimit();
                }
                if (limit == null) {
                    continue;
                }
                com.alibaba.druid.sql.ast.SQLExpr rowCount = limit.getRowCount();
                if (rowCount instanceof com.alibaba.druid.sql.ast.expr.SQLIntegerExpr) {
                    long value = ((com.alibaba.druid.sql.ast.expr.SQLIntegerExpr) rowCount).getNumber().longValue();
                    if (value > maxLimit) {
                        limit.setRowCount(new com.alibaba.druid.sql.ast.expr.SQLIntegerExpr(maxLimit));
                        changed = true;
                    }
                }
            }
            if (changed) {
                logger.info("SQL指定的LIMIT大于{}，修改为LIMIT {}", maxLimit, maxLimit);
                return com.alibaba.druid.sql.SQLUtils.toSQLString(statementList, com.alibaba.druid.DbType.mysql);
            }
            return sql;
        } catch (Exception e) {
            // Druid解析失败时无法精确改写，保持原样（addLimitIfAbsent已做基础处理）
            logger.warn("Druid解析SQL改写LIMIT失败，保持原样: {}", e.getMessage());
            return sql;
        }
    }

    /**
     * 使用Druid SQL解析器判断SQL语句中是否已包含LIMIT子句
     *
     * @param sql SQL语句
     * @return true=已包含LIMIT，false=未包含
     */
    private boolean hasLimitInSql(String sql) {
        try {
            List<com.alibaba.druid.sql.ast.SQLStatement> statementList =
                    com.alibaba.druid.sql.SQLUtils.parseStatements(sql, com.alibaba.druid.DbType.mysql);
            for (com.alibaba.druid.sql.ast.SQLStatement stmt : statementList) {
                if (stmt instanceof com.alibaba.druid.sql.ast.statement.SQLSelectStatement) {
                    com.alibaba.druid.sql.ast.statement.SQLSelectStatement selectStmt =
                            (com.alibaba.druid.sql.ast.statement.SQLSelectStatement) stmt;
                    com.alibaba.druid.sql.ast.statement.SQLSelectQuery query = selectStmt.getSelect().getQuery();
                    // MySQL风格查询（含H2 MODE=MySQL）
                    if (query instanceof com.alibaba.druid.sql.dialect.mysql.ast.statement.MySqlSelectQueryBlock) {
                        com.alibaba.druid.sql.dialect.mysql.ast.statement.MySqlSelectQueryBlock mysqlQuery =
                                (com.alibaba.druid.sql.dialect.mysql.ast.statement.MySqlSelectQueryBlock) query;
                        if (mysqlQuery.getLimit() != null) {
                            return true;
                        }
                    } else if (query instanceof com.alibaba.druid.sql.ast.statement.SQLUnionQuery) {
                        // UNION查询，检查整体limit
                        com.alibaba.druid.sql.ast.statement.SQLUnionQuery unionQuery =
                                (com.alibaba.druid.sql.ast.statement.SQLUnionQuery) query;
                        if (unionQuery.getLimit() != null) {
                            return true;
                        }
                    } else {
                        // 其他查询类型，回退到字符串检查
                        if (sql.toUpperCase().contains("LIMIT")) {
                            return true;
                        }
                    }
                }
            }
        } catch (Exception e) {
            // Druid解析失败时回退到简单字符串检查
            logger.warn("Druid解析SQL判断LIMIT失败，回退到字符串检查: {}", e.getMessage());
            if (sql.toUpperCase().contains("LIMIT")) {
                return true;
            }
        }
        return false;
    }
}
