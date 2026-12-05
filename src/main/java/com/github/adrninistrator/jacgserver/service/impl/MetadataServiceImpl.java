package com.github.adrninistrator.jacgserver.service.impl;

import com.adrninistrator.jacg.common.DC;
import com.adrninistrator.jacg.common.enums.DbTableInfoEnum;
import com.adrninistrator.jacg.conf.ConfigureWrapper;
import com.adrninistrator.jacg.conf.enums.ConfigDbKeyEnum;
import com.adrninistrator.jacg.dboper.DbInitializer;
import com.adrninistrator.jacg.dboper.DbOperWrapper;
import com.adrninistrator.jacg.dto.db.QueryDataResult;
import com.adrninistrator.jacg.dto.db.SqlInfo;
import com.adrninistrator.jacg.dto.db.TableColumnInfo;
import com.adrninistrator.jacg.dto.db.TableStructureInfo;
import com.adrninistrator.jacg.dto.writedb.WriteDbData4MethodCall;
import com.adrninistrator.jacg.handler.classes.ClassInfoHandler;
import com.adrninistrator.jacg.handler.methodcall.MethodCallHandler;
import com.github.adrninistrator.jacgserver.mcp.McpResultFields;
import com.github.adrninistrator.jacgserver.model.dto.CallerRow;
import com.github.adrninistrator.jacgserver.service.CompatNoDbQueryService;
import com.github.adrninistrator.jacgserver.service.ConfigService;
import com.github.adrninistrator.jacgserver.service.MetadataService;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import com.github.adrninistrator.jacgserver.util.FileUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 元数据查询服务实现类
 * 管理每个项目对应的DbOperWrapper缓存，提供数据库元数据查询功能
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Service
public class MetadataServiceImpl implements MetadataService {

    private static final Logger logger = LoggerFactory.getLogger(MetadataServiceImpl.class);

    /**
     * 每个项目对应的DbOperWrapper缓存
     * key: 项目ID, value: 可以操作数据库的对象
     */
    private final ConcurrentHashMap<String, DbOperWrapper> dbOperWrapperMap = new ConcurrentHashMap<>();

    /**
     * 每个项目对应的数据库连接操作锁，防止并发创建/重建DbOperWrapper
     */
    private final ConcurrentHashMap<String, Object> dbOperLocks = new ConcurrentHashMap<>();

    /**
     * 每个项目对应的"表名+注释"缓存
     * 代码图谱浏览时表名白名单校验（validateTable）、表列表（/tables）、行数（/tables/row-counts）等都会调用
     * getTableNameAndCommentMap，该方法底层每次查询 INFORMATION_SCHEMA.TABLES，开销较大。
     * 表名固定为 jacg_<表名关键字>_<appName>（关键字来自 DbTableInfoEnum 固定枚举，appName 项目创建后不可改），
     * 因此项目首次静态分析后表名集合稳定，可安全缓存，避免浏览时反复查询。
     * 在 closeDbOperWrapper（项目删除/关闭）时清理。
     */
    private final ConcurrentHashMap<String, Map<String, String>> tableNameAndCommentMapCache = new ConcurrentHashMap<>();

    /**
     * 每个项目对应的"表结构（字段）信息"缓存
     * /tables/{tableName}/columns 调用 getTableColumnInfo，底层 DbOperWrapper.queryTableColumnInfo 每次会
     * 查询 INFORMATION_SCHEMA.COLUMNS，且内部还会再次查询 INFORMATION_SCHEMA.TABLES 做白名单过滤，开销较大。
     * 表结构（字段名/类型/注释）来自建表 SQL，项目静态分析后稳定不变，与表名集合同理可安全缓存。
     * 缓存未命中时调用 queryTableColumnInfo(null) 批量预热全部表并按表名分组缓存，避免逐表查询。
     * 在 closeDbOperWrapper（项目删除/关闭）时清理。
     */
    private final ConcurrentHashMap<String, Map<String, List<TableColumnInfo>>> tableColumnInfoCache = new ConcurrentHashMap<>();

    @Autowired
    private ConfigService configService;

    /**
     * 无主库方法级检查结果的查询索引（2026-11-01）
     * methodLevelDb=true 且项目存在无主库解析产物时，优先走内存索引，不再依赖完整方法级主库
     */
    @Autowired
    private CompatNoDbQueryService compatNoDbQueryService;

    /**
     * 项目服务（仅用于读取项目执行模式）
     * ProjectServiceImpl 依赖 MetadataServiceImpl（closeDbOperWrapper），此处用 @Lazy 打破循环依赖
     */
    @Autowired
    @Lazy
    private ProjectService projectService;

    @Override
    public Map<String, String> getTableNameAndCommentMap(String projectId, boolean methodLevelDb) {
        // 优先使用缓存，避免每次浏览都查询 INFORMATION_SCHEMA.TABLES
        Map<String, String> cached = tableNameAndCommentMapCache.get(dbScopeKey(projectId, methodLevelDb));
        if (cached != null) {
            return cached;
        }
        DbOperWrapper dbOperWrapper = getOrCreateDbOperWrapper(projectId, methodLevelDb);
        Map<String, String> tableMap = dbOperWrapper.getTableNameAndCommentMap();
        // 仅缓存非空结果（项目已完成静态分析后表名集合稳定）；空结果不缓存，避免缓存未分析状态
        if (tableMap != null && !tableMap.isEmpty()) {
            tableNameAndCommentMapCache.put(dbScopeKey(projectId, methodLevelDb), tableMap);
        }
        return tableMap;
    }

    @Override
    public boolean tableExists(String projectId, boolean methodLevelDb, String tableName) {
        DbOperWrapper dbOperWrapper = getOrCreateDbOperWrapper(projectId, methodLevelDb);
        return dbOperWrapper.getDbOperator().checkTableExists(tableName);
    }

    @Override
    public String getTableKeyword(String projectId, boolean methodLevelDb, String tableName) {
        DbOperWrapper dbOperWrapper = getOrCreateDbOperWrapper(projectId, methodLevelDb);
        DbTableInfoEnum dbTableInfoEnum = dbOperWrapper.getDbTableInfoEnumByTableName(tableName);
        return dbTableInfoEnum != null ? dbTableInfoEnum.getTableNameKeyword() : null;
    }

    @Override
    public String getTableExtraDesc(String projectId, boolean methodLevelDb, String tableName) {
        DbOperWrapper dbOperWrapper = getOrCreateDbOperWrapper(projectId, methodLevelDb);
        return dbOperWrapper.getTableExtraDesc(tableName);
    }

    @Override
    public String getCreateTableSql(String projectId, boolean methodLevelDb, String tableName) {
        DbOperWrapper dbOperWrapper = getOrCreateDbOperWrapper(projectId, methodLevelDb);
        return dbOperWrapper.getCreateTableSql(tableName);
    }

    @Override
    public Map<String, String> getAllCreateTableSqlMap(String projectId) {
        DbOperWrapper dbOperWrapper = getOrCreateDbOperWrapper(projectId, false);
        return dbOperWrapper.getAllCreateTableSqlMap();
    }

    @Override
    public TableStructureInfo queryTableStructureInfo(String projectId, boolean methodLevelDb, String tableName, boolean returnFieldAndIndex, boolean returnCreateTableSql) {
        DbOperWrapper dbOperWrapper = getOrCreateDbOperWrapper(projectId, methodLevelDb);
        return dbOperWrapper.queryTableStructureInfo(tableName, returnFieldAndIndex, returnCreateTableSql);
    }

    @Override
    public List<TableStructureInfo> getAllTableStructureInfo(String projectId, boolean returnFieldAndIndex, boolean returnCreateTableSql) {
        DbOperWrapper dbOperWrapper = getOrCreateDbOperWrapper(projectId, false);
        // 遍历全部表名，逐表查询结构化信息（循环模式参考 DbOperWrapper.getAllCreateTableSqlMap）
        Map<String, String> tableNameAndCommentMap = dbOperWrapper.getTableNameAndCommentMap();
        List<TableStructureInfo> list = new ArrayList<>();
        if (tableNameAndCommentMap == null || tableNameAndCommentMap.isEmpty()) {
            return list;
        }
        for (String tableName : tableNameAndCommentMap.keySet()) {
            TableStructureInfo info = dbOperWrapper.queryTableStructureInfo(tableName, returnFieldAndIndex, returnCreateTableSql);
            if (info != null) {
                list.add(info);
            }
        }
        return list;
    }

    @Override
    public List<Map<String, Object>> queryMethod(String projectId, boolean methodLevelDb, String className, String methodName, boolean includeNotInJar) {
        if (useNoDbMethodLevel(methodLevelDb, projectId)) {
            return compatNoDbQueryService.queryMethod(projectId, className, methodName, includeNotInJar);
        }
        DbOperWrapper dbOperWrapper = getOrCreateDbOperWrapper(projectId, methodLevelDb);

        // 1. 解析输入类名对应的唯一类名（简单类名或完整类名）
        String uniqueName = dbOperWrapper.querySimpleClassNameInTask(className);
        // method_call.callee_simple_class_name 存储简单类名，需用简单形式查询
        String simpleForCall;
        if (uniqueName != null) {
            simpleForCall = uniqueName.contains(".") ? uniqueName.substring(uniqueName.lastIndexOf('.') + 1) : uniqueName;
        } else {
            simpleForCall = className.contains(".") ? className.substring(className.lastIndexOf('.') + 1) : className;
        }

        // 2. 从 method_info 查询（在被解析的 jar 中的方法）
        Set<String> infoHashes = new HashSet<>();
        List<Map<String, Object>> result = new ArrayList<>();
        if (uniqueName != null) {
            String classCol = uniqueName.contains(".") ? DC.MI_CLASS_NAME : DC.MI_SIMPLE_CLASS_NAME;
            String sql = dbOperWrapper.formatSql(
                    "select " + DC.MI_METHOD_HASH + ", " + DC.MI_CLASS_NAME + ", " + DC.MI_METHOD_NAME + ", "
                            + DC.MI_FULL_METHOD + ", " + DC.MI_RETURN_TYPE + ", " + DC.MI_JAR_NUM +
                            " from " + DbTableInfoEnum.DTIE_METHOD_INFO.getTableName() +
                            " where " + classCol + " = ? and " + DC.MI_METHOD_NAME + " = ?");
            Map<Integer, Object> params = new HashMap<>();
            params.put(0, uniqueName);
            params.put(1, methodName);
            sql = autoAppendLimit(sql);
            List<Map<String, Object>> infoRows = execQuery(dbOperWrapper, sql, params);
            for (Map<String, Object> row : infoRows) {
                String methodHash = strVal(row.get(DC.MI_METHOD_HASH));
                infoHashes.add(methodHash);
                String fullMethod = strVal(row.get(DC.MI_FULL_METHOD));
                result.add(buildMethodRow(true,
                        uniqueName != null ? uniqueName : "",
                        strVal(row.get(DC.MI_CLASS_NAME)),
                        strVal(row.get(DC.MI_METHOD_NAME)),
                        parseArgs(fullMethod),
                        fullMethod,
                        strVal(row.get(DC.MI_RETURN_TYPE)),
                        methodHash));
            }
        }

        // 3. 从 method_call 查询不在被解析的 jar 中的方法（按需）
        if (includeNotInJar) {
            String sql = dbOperWrapper.formatSql(
                    "select distinct " + DC.MC_CALLEE_METHOD_HASH + ", " + DC.MC_CALLEE_SIMPLE_CLASS_NAME + ", "
                            + DC.MC_CALLEE_METHOD_NAME + ", " + DC.MC_CALLEE_FULL_METHOD + ", "
                            + DC.MC_ACTUAL_RETURN_TYPE + ", " + DC.MC_CALLEE_JAR_NUM +
                            " from " + DbTableInfoEnum.DTIE_METHOD_CALL.getTableName() +
                            " where " + DC.MC_CALLEE_SIMPLE_CLASS_NAME + " = ? and " + DC.MC_CALLEE_METHOD_NAME + " = ?");
            Map<Integer, Object> params = new HashMap<>();
            params.put(0, simpleForCall);
            params.put(1, methodName);
            sql = autoAppendLimit(sql);
            List<Map<String, Object>> callRows = execQuery(dbOperWrapper, sql, params);
            for (Map<String, Object> row : callRows) {
                String methodHash = strVal(row.get(DC.MC_CALLEE_METHOD_HASH));
                // 已在 method_info 中的跳过（method_info 优先，inParsedJar=true）
                if (infoHashes.contains(methodHash)) {
                    continue;
                }
                String fullMethod = strVal(row.get(DC.MC_CALLEE_FULL_METHOD));
                result.add(buildMethodRow(false,
                        uniqueName != null ? uniqueName : "",
                        parseClassName(fullMethod),
                        strVal(row.get(DC.MC_CALLEE_METHOD_NAME)),
                        parseArgs(fullMethod),
                        fullMethod,
                        strVal(row.get(DC.MC_ACTUAL_RETURN_TYPE)),
                        methodHash));
            }
        }

        return result;
    }

    @Override
    public long countMethod(String projectId, boolean methodLevelDb, String className, String methodName, boolean includeNotInJar) {
        if (useNoDbMethodLevel(methodLevelDb, projectId)) {
            return compatNoDbQueryService.countMethod(projectId, className, methodName, includeNotInJar);
        }
        DbOperWrapper dbOperWrapper = getOrCreateDbOperWrapper(projectId, methodLevelDb);
        String uniqueName = dbOperWrapper.querySimpleClassNameInTask(className);
        String simpleForCall;
        if (uniqueName != null) {
            simpleForCall = uniqueName.contains(".") ? uniqueName.substring(uniqueName.lastIndexOf('.') + 1) : uniqueName;
        } else {
            simpleForCall = className.contains(".") ? className.substring(className.lastIndexOf('.') + 1) : className;
        }
        long total = 0;
        // method_info 计数（在被解析 jar 中的方法）
        if (uniqueName != null) {
            String classCol = uniqueName.contains(".") ? DC.MI_CLASS_NAME : DC.MI_SIMPLE_CLASS_NAME;
            String sql = "select count(distinct " + DC.MI_METHOD_HASH + ") as cnt from "
                    + DbTableInfoEnum.DTIE_METHOD_INFO.getTableName()
                    + " where " + classCol + " = ? and " + DC.MI_METHOD_NAME + " = ?";
            Map<Integer, Object> params = new HashMap<>();
            params.put(0, uniqueName);
            params.put(1, methodName);
            total += countOne(dbOperWrapper, sql, params);
        }
        // method_call 计数（不在被解析 jar 中的方法，按需；去重已计入 method_info 的）
        if (includeNotInJar) {
            StringBuilder sql = new StringBuilder("select count(distinct ").append(DC.MC_CALLEE_METHOD_HASH).append(") as cnt from ")
                    .append(DbTableInfoEnum.DTIE_METHOD_CALL.getTableName())
                    .append(" where ").append(DC.MC_CALLEE_SIMPLE_CLASS_NAME).append(" = ? and ")
                    .append(DC.MC_CALLEE_METHOD_NAME).append(" = ?");
            Map<Integer, Object> params = new HashMap<>();
            params.put(0, simpleForCall);
            params.put(1, methodName);
            if (uniqueName != null) {
                String classCol = uniqueName.contains(".") ? DC.MI_CLASS_NAME : DC.MI_SIMPLE_CLASS_NAME;
                sql.append(" and ").append(DC.MC_CALLEE_METHOD_HASH).append(" not in (select ")
                        .append(DC.MI_METHOD_HASH).append(" from ").append(DbTableInfoEnum.DTIE_METHOD_INFO.getTableName())
                        .append(" where ").append(classCol).append(" = ? and ").append(DC.MI_METHOD_NAME).append(" = ?)");
                params.put(2, uniqueName);
                params.put(3, methodName);
            }
            total += countOne(dbOperWrapper, sql.toString(), params);
        }
        return total;
    }

    /** 执行 count 查询，取 cnt 列；失败返回 0 */
    private long countOne(DbOperWrapper dbOperWrapper, String sql, Map<Integer, Object> params) {
        try {
            QueryDataResult r = dbOperWrapper.queryData(sql, params);
            if (r == null || !r.isSuccess() || r.getResultList() == null || r.getResultList().isEmpty()) {
                return 0;
            }
            Object v = r.getResultList().get(0).get("cnt");
            if (v == null) {
                return 0;
            }
            if (v instanceof Number) {
                return ((Number) v).longValue();
            }
            try {
                return Long.parseLong(v.toString());
            } catch (NumberFormatException e) {
                return 0;
            }
        } catch (Exception e) {
            return 0;
        }
    }

    @Override
    public String queryUniqueClassName(String projectId, boolean methodLevelDb, String className) {
        if (useNoDbMethodLevel(methodLevelDb, projectId)) {
            return compatNoDbQueryService.queryUniqueClassName(projectId, className);
        }
        DbOperWrapper dbOperWrapper = getOrCreateDbOperWrapper(projectId, methodLevelDb);
        return dbOperWrapper.querySimpleClassNameInTask(className);
    }

    @Override
    public boolean isClassDefined(String projectId, boolean methodLevelDb, String className) {
        if (useNoDbMethodLevel(methodLevelDb, projectId)) {
            return compatNoDbQueryService.isClassDefined(projectId, className);
        }
        DbOperWrapper dbOperWrapper = getOrCreateDbOperWrapper(projectId, methodLevelDb);
        ClassInfoHandler classInfoHandler = new ClassInfoHandler(dbOperWrapper);
        return classInfoHandler.queryClassInfoByClassName(className) != null
                || classInfoHandler.queryClassInfoBySCN(className) != null;
    }

    @Override
    public List<CallerRow> query4Callee(String projectId, boolean methodLevelDb, String className, String methodName, int offset, int limit) {
        if (useNoDbMethodLevel(methodLevelDb, projectId)) {
            return compatNoDbQueryService.query4Callee(projectId, className, methodName, offset, limit);
        }
        return query4Callee(getOrCreateDbOperWrapper(projectId, methodLevelDb), className, methodName, offset, limit);
    }

    @Override
    public List<CallerRow> query4CalleeInDb(String projectId, String dbFilePath, String className, String methodName, int offset, int limit) {
        return query4Callee(getOrCreateDbOperWrapperByPath(projectId, dbFilePath), className, methodName, offset, limit);
    }

    private List<CallerRow> query4Callee(DbOperWrapper dbOperWrapper, String className, String methodName, int offset, int limit) {
        // 委托库 MethodCallHandler.queryCallers，直接查 method_call（不依赖 method_info，修复 F1）
        try (MethodCallHandler handler = new MethodCallHandler(dbOperWrapper)) {
            List<WriteDbData4MethodCall> rows = handler.queryCallers(className, methodName, offset, limit);
            List<CallerRow> result = new ArrayList<>(rows.size());
            for (WriteDbData4MethodCall c : rows) {
                result.add(toCallerRow(c));
            }
            return result;
        }
    }

    @Override
    public List<CallerRow> query4Caller(String projectId, boolean methodLevelDb, String className, String methodName, int offset, int limit) {
        if (useNoDbMethodLevel(methodLevelDb, projectId)) {
            return compatNoDbQueryService.query4Caller(projectId, className, methodName, offset, limit);
        }
        return query4Caller(getOrCreateDbOperWrapper(projectId, methodLevelDb), className, methodName, offset, limit);
    }

    @Override
    public List<CallerRow> query4CallerInDb(String projectId, String dbFilePath, String className, String methodName, int offset, int limit) {
        return query4Caller(getOrCreateDbOperWrapperByPath(projectId, dbFilePath), className, methodName, offset, limit);
    }

    private List<CallerRow> query4Caller(DbOperWrapper dbOperWrapper, String className, String methodName, int offset, int limit) {
        // 委托库 MethodCallHandler.queryCallees
        try (MethodCallHandler handler = new MethodCallHandler(dbOperWrapper)) {
            List<WriteDbData4MethodCall> rows = handler.queryCallees(className, methodName, offset, limit);
            List<CallerRow> result = new ArrayList<>(rows.size());
            for (WriteDbData4MethodCall c : rows) {
                result.add(toCallerRow(c));
            }
            return result;
        }
    }

    /**
     * 将 method_call 行转为 CallerRow（callers/callees 统一行结构，两角色 HASH 同输出）
     */
    private CallerRow toCallerRow(WriteDbData4MethodCall c) {
        CallerRow row = new CallerRow();
        row.setCallerFullMethod(c.getCallerFullMethod());
        row.setCalleeFullMethod(c.getCalleeFullMethod());
        row.setCallerMethodHash(c.getCallerMethodHash());
        row.setCalleeMethodHash(c.getCalleeMethodHash());
        row.setCallerLineNumber(c.getCallerLineNumber());
        row.setCallType(c.getCallType());
        row.setCalleeObjType(c.getCalleeObjType());
        row.setActualReturnType(c.getActualReturnType());
        return row;
    }

    @Override
    public long count4Callee(String projectId, boolean methodLevelDb, String className, String methodName) {
        if (useNoDbMethodLevel(methodLevelDb, projectId)) {
            return compatNoDbQueryService.count4Callee(projectId, className, methodName);
        }
        return count4Callee(getOrCreateDbOperWrapper(projectId, methodLevelDb), className, methodName);
    }

    @Override
    public long count4CalleeInDb(String projectId, String dbFilePath, String className, String methodName) {
        return count4Callee(getOrCreateDbOperWrapperByPath(projectId, dbFilePath), className, methodName);
    }

    private long count4Callee(DbOperWrapper dbOperWrapper, String className, String methodName) {
        // 委托库 MethodCallHandler.countCallers（F4 totalCount）
        try (MethodCallHandler handler = new MethodCallHandler(dbOperWrapper)) {
            return handler.countCallers(className, methodName);
        }
    }

    @Override
    public long count4Caller(String projectId, boolean methodLevelDb, String className, String methodName) {
        if (useNoDbMethodLevel(methodLevelDb, projectId)) {
            return compatNoDbQueryService.count4Caller(projectId, className, methodName);
        }
        return count4Caller(getOrCreateDbOperWrapper(projectId, methodLevelDb), className, methodName);
    }

    @Override
    public long count4CallerInDb(String projectId, String dbFilePath, String className, String methodName) {
        return count4Caller(getOrCreateDbOperWrapperByPath(projectId, dbFilePath), className, methodName);
    }

    private long count4Caller(DbOperWrapper dbOperWrapper, String className, String methodName) {
        // 委托库 MethodCallHandler.countCallees（F4 totalCount）
        try (MethodCallHandler handler = new MethodCallHandler(dbOperWrapper)) {
            return handler.countCallees(className, methodName);
        }
    }

    /** 执行查询，失败抛 IllegalArgumentException（由调用方转可读错误） */
    private List<Map<String, Object>> execQuery(DbOperWrapper dbOperWrapper, String sql, Map<Integer, Object> params) {
        QueryDataResult queryDataResult = dbOperWrapper.queryData(sql, params);
        if (queryDataResult == null || !queryDataResult.isSuccess()) {
            String errorMsg = queryDataResult != null ? queryDataResult.getErrorMsg() : "查询失败";
            logger.error("查询方法信息失败: sql={}, errorMsg={}", sql, errorMsg);
            throw new IllegalArgumentException(errorMsg);
        }
        List<Map<String, Object>> resultList = queryDataResult.getResultList();
        return resultList != null ? resultList : new ArrayList<>();
    }

    /** 组装单条方法记录 */
    private Map<String, Object> buildMethodRow(boolean inParsedJar, String uniqueClassName, String fullClassName,
                                               String methodName, List<String> methodArgs, String fullMethod,
                                               String returnType, String methodHash) {
        Map<String, Object> row = new HashMap<>();
        row.put(McpResultFields.UNIQUE_CLASS_NAME, uniqueClassName);
        row.put(McpResultFields.FULL_CLASS_NAME, fullClassName);
        row.put(McpResultFields.METHOD_NAME, methodName);
        row.put(McpResultFields.METHOD_ARGS, methodArgs);
        row.put(McpResultFields.FULL_METHOD, fullMethod);
        row.put(McpResultFields.RETURN_TYPE, returnType);
        row.put(McpResultFields.METHOD_HASH, methodHash);
        row.put(McpResultFields.IN_PARSED_JAR, inParsedJar);
        return row;
    }

    /** 从完整方法解析方法参数列表（括号内按逗号拆分；无参返回空列表） */
    private List<String> parseArgs(String fullMethod) {
        List<String> args = new ArrayList<>();
        if (fullMethod == null) {
            return args;
        }
        int lp = fullMethod.indexOf('(');
        int rp = fullMethod.lastIndexOf(')');
        if (lp < 0 || rp <= lp) {
            return args;
        }
        String argsStr = fullMethod.substring(lp + 1, rp).trim();
        if (argsStr.isEmpty()) {
            return args;
        }
        for (String a : argsStr.split(",")) {
            String t = a.trim();
            if (!t.isEmpty()) {
                args.add(t);
            }
        }
        return args;
    }

    /** 从完整方法解析完整类名（首个 : 之前部分） */
    private String parseClassName(String fullMethod) {
        if (fullMethod == null) {
            return "";
        }
        int colon = fullMethod.indexOf(':');
        return colon > 0 ? fullMethod.substring(0, colon) : fullMethod;
    }

    private String strVal(Object value) {
        return value != null ? value.toString() : "";
    }

    /** 若 SQL 顶层无 LIMIT 子句，自动追加 LIMIT (N+1) 防止返回过多行。
     *  先剔除单引号字符串字面量再判 LIMIT 关键字，避免 WHERE col LIKE '%LIMIT%' 等字面量内 LIMIT 误判
     *  （词边界 + 字面量剔除；未用 Druid AST——后者可处理双引号标识符等更多边界，但本方案已覆盖常见场景且零外部依赖）。
     *  追加 LIMIT (QUERY_MAX_ROWS+1)，调用方据此精确判断截断并 trim 到 QUERY_MAX_ROWS。 */
    private String autoAppendLimit(String sql) {
        String trimmed = sql.trim();
        String upper = trimmed.toUpperCase();
        // 剔除单引号字符串字面量（替换为空串 ''），避免字面量内的 LIMIT 关键字干扰判断
        String noStrings = upper.replaceAll("'[^']*'", "''");
        // 顶层已有 LIMIT（字面量外）则尊重用户，不追加；COUNT 聚合追加 LIMIT 也无害，无需特判
        if (noStrings.matches(".*\\bLIMIT\\b.*")) {
            // UNION…LIMIT per-branch → 包子查询 + 外层 LIMIT，防 per-branch LIMIT 不限制总行数
            if (noStrings.matches(".*\\bUNION\\b.*")) {
                return "SELECT * FROM (" + trimmed + ") _u LIMIT " + (QUERY_MAX_ROWS + 1);
            }
            return sql;
        }
        // 去掉末尾分号
        if (trimmed.endsWith(";")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }
        // FOR UPDATE 时 LIMIT 插其前（…LIMIT n FOR UPDATE），不追加在末尾（末尾追加会导致语法错）
        int forUpdateIdx = upper.lastIndexOf("FOR UPDATE");
        if (forUpdateIdx >= 0) {
            return trimmed.substring(0, forUpdateIdx).trim() + " LIMIT " + (QUERY_MAX_ROWS + 1) + " " + trimmed.substring(forUpdateIdx);
        }
        return trimmed + " LIMIT " + (QUERY_MAX_ROWS + 1);
    }

    /** MCP 查询默认行数上限（防止 AI 误查大表爆 token） */
    public static final int QUERY_MAX_ROWS = 1000;

    @Override
    public List<Map<String, Object>> queryData(String projectId, boolean methodLevelDb, String sql, Map<Integer, Object> paramMap) {
        return queryData(projectId, getOrCreateDbOperWrapper(projectId, methodLevelDb), sql, paramMap);
    }

    @Override
    public List<Map<String, Object>> queryDataInDb(String projectId, String dbFilePath, String sql, Map<Integer, Object> paramMap) {
        return queryData(projectId, getOrCreateDbOperWrapperByPath(projectId, dbFilePath), sql, paramMap);
    }

    private List<Map<String, Object>> queryData(String projectId, DbOperWrapper dbOperWrapper, String sql, Map<Integer, Object> paramMap) {
        // 自动追加行数上限——若 SQL 不含 LIMIT 且非 COUNT 查询，追加 LIMIT
        sql = autoAppendLimit(sql);
        // 显式拒绝 SELECT INTO / CREATE TABLE AS SELECT（Druid PG 方言可能放行）
        String checkSql = sql.toUpperCase().replaceAll("'[^']*'", "''");
        if (checkSql.matches(".*\\bSELECT\\b.*\\bINTO\\b.*") || checkSql.matches(".*\\bCREATE\\b.*\\bTABLE\\b.*\\bAS\\b.*\\bSELECT\\b.*")) {
            throw new IllegalArgumentException("SQL语句不允许 SELECT INTO 或 CREATE TABLE AS SELECT");
        }
        QueryDataResult queryDataResult = dbOperWrapper.queryDataWithTimeout(sql, paramMap, 30);
        if (queryDataResult == null || !queryDataResult.isSuccess()) {
            String errorMsg = queryDataResult != null ? queryDataResult.getErrorMsg() : "查询失败";
            logger.error("查询数据失败: projectId={}, errorMsg={}", projectId, errorMsg);
            // 抛出异常而非返回null，将底层具体错误信息（如非SELECT被拦截、SQL语法错误）透传给调用方，
            // 由 QueryDbDataTool 的 catch 分支转为可读的错误返回，便于AI区分错误根因
            throw new IllegalArgumentException(errorMsg);
        }
        return queryDataResult.getResultList();
    }

    @Override
    public long getRowCount(String projectId, String tableName) {
        // 表名由调用方通过白名单校验，此处拼接 COUNT SQL
        // queryData 失败时会抛 IllegalArgumentException，getRowCount 作为内部统计调用应容忍失败返回0
        List<Map<String, Object>> list;
        try {
            list = queryData(projectId, false, "SELECT COUNT(1) AS cnt FROM " + tableName, null);
        } catch (IllegalArgumentException e) {
            logger.warn("行数统计查询失败: projectId={}, tableName={}, error={}", projectId, tableName, e.getMessage());
            return 0;
        }
        if (list == null || list.isEmpty() || list.get(0).get("cnt") == null) {
            return 0;
        }
        Object value = list.get(0).get("cnt");
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.parseLong(value.toString());
        } catch (NumberFormatException e) {
            logger.warn("行数统计结果格式异常: projectId={}, tableName={}, value={}", projectId, tableName, value);
            return 0;
        }
    }

    @Override
    public List<TableColumnInfo> getTableColumnInfo(String projectId, List<String> tableNameList) {
        // 优先使用缓存，避免每次浏览都查询 INFORMATION_SCHEMA.COLUMNS（及内部白名单查询 INFORMATION_SCHEMA.TABLES）
        Map<String, List<TableColumnInfo>> cached = tableColumnInfoCache.get(projectId);
        if (cached == null) {
            DbOperWrapper dbOperWrapper = getOrCreateDbOperWrapper(projectId, false);
            // 批量预热：传 null 查询当前项目全部表的字段信息，按表名分组后缓存
            List<TableColumnInfo> all = dbOperWrapper.queryTableColumnInfo(null);
            if (all != null && !all.isEmpty()) {
                Map<String, List<TableColumnInfo>> grouped = new HashMap<>();
                for (TableColumnInfo col : all) {
                    grouped.computeIfAbsent(col.getTableName(), k -> new ArrayList<>()).add(col);
                }
                cached = grouped;
                tableColumnInfoCache.put(projectId, cached);
            }
        }
        if (cached == null) {
            // 项目未分析或查询失败（依赖库返回 null），不缓存，直接返回 null
            return null;
        }
        // 从缓存中取出指定表（tableNameList 为 null 时返回全部）
        List<TableColumnInfo> result = new ArrayList<>();
        if (tableNameList == null || tableNameList.isEmpty()) {
            for (List<TableColumnInfo> cols : cached.values()) {
                result.addAll(cols);
            }
        } else {
            for (String tableName : tableNameList) {
                List<TableColumnInfo> cols = cached.get(tableName);
                if (cols != null) {
                    result.addAll(cols);
                }
            }
        }
        return result;
    }

    @Override
    public List<SqlInfo> parseSqlInfo(String projectId, String sql) {
        DbOperWrapper dbOperWrapper = getOrCreateDbOperWrapper(projectId, false);
        return dbOperWrapper.parseSqlInfo(sql);
    }

    @Override
    public void closeDbOperWrapper(String projectId) {
        // 清理代码图谱相关的数据库表缓存
        clearCodeGraphCache(projectId);
        // 释放无主库查询内存索引（项目删除/关闭）
        compatNoDbQueryService.evict(projectId);
        // 2026-10-18：同时关闭类级与方法级两套库的连接与锁（库范围缓存键projectId与projectId:ml）
        for (boolean methodLevelDb : new boolean[]{false, true}) {
            String cacheKey = dbScopeKey(projectId, methodLevelDb);
            DbOperWrapper wrapper = dbOperWrapperMap.remove(cacheKey);
            if (wrapper != null) {
                try {
                    wrapper.getDbOperator().closeDs(this);
                    logger.info("关闭项目数据库连接: projectId={}, methodLevelDb={}", projectId, methodLevelDb);
                } catch (Exception e) {
                    logger.warn("关闭项目数据库连接异常: projectId={}, methodLevelDb={}", projectId, methodLevelDb, e);
                }
            }
            dbOperLocks.remove(cacheKey);
        }
    }

    @Override
    public void closeAllDbOperWrapper() {
        int closed = 0;
        for (Map.Entry<String, DbOperWrapper> entry : new ArrayList<>(dbOperWrapperMap.entrySet())) {
            try {
                entry.getValue().getDbOperator().closeDs(this);
                closed++;
            } catch (Exception e) {
                logger.warn("关闭全部数据库连接异常: key={}", entry.getKey(), e);
            }
        }
        dbOperWrapperMap.clear();
        dbOperLocks.clear();
        tableNameAndCommentMapCache.clear();
        tableColumnInfoCache.clear();
        compatNoDbQueryService.evictAll();
        logger.info("已释放全部数据库连接与缓存: 连接数={}", closed);
    }

    @Override
    public void clearCodeGraphCache(String projectId) {
        // 释放代码图谱相关的数据库表缓存（表名+注释、表结构信息），不关闭数据库连接
        // 2026-10-18：同时清理类级与方法级两套库的缓存（库范围缓存键projectId与projectId:ml）
        for (boolean methodLevelDb : new boolean[]{false, true}) {
            String cacheKey = dbScopeKey(projectId, methodLevelDb);
            tableNameAndCommentMapCache.remove(cacheKey);
            tableColumnInfoCache.remove(cacheKey);
        }
    }

    /**
     * 获取或创建指定项目的DbOperWrapper
     * 若不存在则创建；若已存在但数据库连接不可用则重新创建
     * 以上过程进行并发控制
     *
     * @param projectId 项目ID
     * @return DbOperWrapper对象
     */
    private DbOperWrapper getOrCreateDbOperWrapper(String projectId, boolean methodLevelDb) {
        // 检查项目是否存在（直接检查目录，避免循环依赖ProjectService）
        String projectDir = configService.getProjectConfDir() + File.separator + projectId;
        if (!FileUtil.exists(projectDir)) {
            throw new IllegalArgumentException("项目不存在: " + projectId);
        }

        // 2026-10-18：缓存键区分库范围（类级/方法级），同一项目两套库独立缓存
        String cacheKey = dbScopeKey(projectId, methodLevelDb);
        DbOperWrapper wrapper = dbOperWrapperMap.get(cacheKey);
        if (wrapper != null && wrapper.getDbOperator().isConnectionAvailable()) {
            // 已缓存且连接可用，直接返回，不再重复读盘检查H2文件
            return wrapper;
        }

        // 获取项目级别的锁，防止并发创建DbOperWrapper
        Object lock = dbOperLocks.computeIfAbsent(cacheKey, k -> new Object());
        synchronized (lock) {
            // 双重检查
            wrapper = dbOperWrapperMap.get(cacheKey);
            if (wrapper != null && wrapper.getDbOperator().isConnectionAvailable()) {
                return wrapper;
            }

            // 若已有不可用的连接，先关闭
            if (wrapper != null) {
                try {
                    wrapper.getDbOperator().closeDs(this);
                } catch (Exception e) {
                    logger.warn("关闭不可用的数据库连接异常: projectId={}, methodLevelDb={}", projectId, methodLevelDb, e);
                }
            }

            // 仅在创建新DbOperWrapper前检查H2数据库文件是否存在，给出准确提示
            // 缓存命中时不执行，避免每次查询都读盘；连接失效场景由上方isConnectionAvailable()+重建逻辑覆盖
            if (methodLevelDb) {
                // 方法级主库：createMethodLevelDbOperWrapper内部检查库文件存在性（不存在时给出先执行方法级检查的提示）
            } else {
                checkH2DbFileExists(projectId);
            }

            // 创建新的DbOperWrapper
            wrapper = methodLevelDb ? createMethodLevelDbOperWrapper(projectId) : createDbOperWrapper(projectId);
            dbOperWrapperMap.put(cacheKey, wrapper);
            logger.info("创建项目数据库连接: projectId={}, methodLevelDb={}", projectId, methodLevelDb);
            return wrapper;
        }
    }

    /**
     * 创建指定项目的DbOperWrapper（类级库）
     * 使用项目目录中的配置文件创建ConfigureWrapper，并使用H2只读模式
     *
     * @param projectId 项目ID
     * @return 新创建的DbOperWrapper对象
     */
    private DbOperWrapper createDbOperWrapper(String projectId) {
        String projectDir = configService.getProjectConfDir() + File.separator + projectId;
        // 从项目目录的配置文件读取配置
        ConfigureWrapper configureWrapper = new ConfigureWrapper(false, projectDir);
        // 兼容模式类级库由兼容性检查写库流程生成，表名固定 jacg_*（app.name/db.table.suffix 为空）；
        // 项目配置中的 app.name 仅用于 analysis 模式表名与结果目录标识，查询 compat 库时必须保持一致
        if (isCompatProject(projectId)) {
            configureWrapper.useEmptyAppNameH2Db();
        }
        // 创建只读的数据库连接（h2DbReadOnly=true），避免与写入进程冲突
        return DbInitializer.genDbOperWrapper(configureWrapper, false, true, this);
    }

    /**
     * 判断项目是否为兼容性检查模式
     * 读取失败时按 analysis 处理，保持原有行为，避免影响查询主流程
     */
    private boolean isCompatProject(String projectId) {
        try {
            return "compat".equalsIgnoreCase(projectService.getProjectMode(projectId));
        } catch (Exception e) {
            logger.warn("读取项目执行模式失败，按analysis模式处理: projectId={}", projectId, e);
            return false;
        }
    }

    /**
     * methodLevelDb=true 时是否走无主库内存索引（2026-11-01）
     * 项目最近一次方法级检查为无主库方式时存在解析产物指针，此时方法级主库不存在/已过期
     */
    private boolean useNoDbMethodLevel(boolean methodLevelDb, String projectId) {
        return methodLevelDb && compatNoDbQueryService.isAvailable(projectId);
    }

    // 2026-10-18：库范围缓存键（类级=projectId，方法级=projectId:ml，用于DbOperWrapper/锁/表缓存统一区分两套库）
    private String dbScopeKey(String projectId, boolean methodLevelDb) {
        return methodLevelDb ? projectId + ":ml" : projectId;
    }

    /**
     * 创建指定项目方法级主库的DbOperWrapper（2026-10-18）
     * 兼容性检查methodLevelCheck=true执行后生成的方法级主库（project_conf/<projectId>/h2db/jacg_method_level，
     * 含method_call等方法/字段表，写库时app.name为空即表名固定jacg_前缀无项目后缀）
     * <p>
     * 查询wrapper与写库侧保持一致：useEmptyAppNameH2Db()（固定表名）+指定库文件路径；
     * 预置SQL的{appName}占位符经DbOperWrapper.formatSql替换为空（表名无后缀），语义自动正确
     *
     * @param projectId 项目ID
     * @return 新创建的DbOperWrapper对象
     */
    private DbOperWrapper createMethodLevelDbOperWrapper(String projectId) {
        String projectDir = configService.getProjectConfDir() + File.separator + projectId;
        String methodDbFilePath = projectDir + File.separator + "h2db" + File.separator + "jacg_method_level";
        String h2FileWithExt = methodDbFilePath + ".mv.db";
        if (!new File(h2FileWithExt).isFile()) {
            // 无主库模式没有方法级主库：固定查询已由 CompatNoDbQueryService 承担，任意 SQL 暂不支持
            String noDbHint = compatNoDbQueryService.isAvailable(projectId)
                    ? "；该项目的方法级检查使用无主库内存索引，不支持任意SQL查询，请改用 query_4callee/query_4caller/query_method/query_unique_class_name（methodLevelDb=true）"
                    : "";
            throw new IllegalArgumentException("项目未执行过方法级检查，方法级主库不存在: " + h2FileWithExt
                    + "，请先通过 compat_gen_analysis_pack 传入 methodLevelCheck=true 执行方法级检查" + noDbHint);
        }

        // 从项目目录的配置文件读取配置（复用项目数据库配置），覆盖为方法级主库
        ConfigureWrapper configureWrapper = new ConfigureWrapper(false, projectDir);
        configureWrapper.useEmptyAppNameH2Db();
        configureWrapper.setMainConfig(ConfigDbKeyEnum.CDKE_DB_H2_FILE_PATH, methodDbFilePath);
        // 创建只读的数据库连接（h2DbReadOnly=true），避免与写入进程冲突
        return DbInitializer.genDbOperWrapper(configureWrapper, false, true, this);
    }

    /**
     * 创建指向指定H2库文件的DbOperWrapper（2026-10-22，T2：focused小库查询）
     * 与focused写库侧一致：app.name为空（表名固定jacg_前缀无项目后缀）+ 指定库文件路径；H2只读模式
     *
     * @param projectId  项目ID（用于复用项目数据库配置）
     * @param dbFilePath H2文件路径（不含.mv.db）
     * @return DbOperWrapper
     */
    private DbOperWrapper getOrCreateDbOperWrapperByPath(String projectId, String dbFilePath) {
        if (dbFilePath == null || dbFilePath.trim().isEmpty()) {
            throw new IllegalArgumentException("数据库文件路径不能为空");
        }
        String normalizedPath = dbFilePath.trim();
        if (normalizedPath.endsWith(".mv.db")) {
            normalizedPath = normalizedPath.substring(0, normalizedPath.length() - ".mv.db".length());
        }
        File h2File = new File(normalizedPath + ".mv.db");
        if (!h2File.isFile()) {
            throw new IllegalArgumentException("数据库文件不存在: " + h2File.getAbsolutePath());
        }
        // 检查项目是否存在（直接检查目录，避免循环依赖ProjectService）
        String projectDir = configService.getProjectConfDir() + File.separator + projectId;
        if (!FileUtil.exists(projectDir)) {
            throw new IllegalArgumentException("项目不存在: " + projectId);
        }

        String cacheKey = projectId + ":db:" + normalizedPath.hashCode();
        DbOperWrapper wrapper = dbOperWrapperMap.get(cacheKey);
        if (wrapper != null && wrapper.getDbOperator().isConnectionAvailable()) {
            return wrapper;
        }
        Object lock = dbOperLocks.computeIfAbsent(cacheKey, k -> new Object());
        synchronized (lock) {
            wrapper = dbOperWrapperMap.get(cacheKey);
            if (wrapper != null && wrapper.getDbOperator().isConnectionAvailable()) {
                return wrapper;
            }
            if (wrapper != null) {
                try {
                    wrapper.getDbOperator().closeDs(this);
                } catch (Exception e) {
                    logger.warn("关闭不可用的数据库连接异常: projectId={}, dbFilePath={}", projectId, normalizedPath, e);
                }
            }
            ConfigureWrapper configureWrapper = new ConfigureWrapper(false, projectDir);
            configureWrapper.useEmptyAppNameH2Db();
            configureWrapper.setMainConfig(ConfigDbKeyEnum.CDKE_DB_H2_FILE_PATH, normalizedPath);
            wrapper = DbInitializer.genDbOperWrapper(configureWrapper, false, true, this);
            dbOperWrapperMap.put(cacheKey, wrapper);
            logger.info("创建指定H2库连接: projectId={}, dbFilePath={}", projectId, normalizedPath);
            return wrapper;
        }
    }

    /**
     * 检查H2数据库文件是否存在
     * 项目未执行静态分析时，H2数据库文件目录不存在，提前检查并给出准确提示
     *
     * @param projectId 项目ID
     */
    private void checkH2DbFileExists(String projectId) {
        String projectDir = configService.getProjectConfDir() + File.separator + projectId;
        ConfigureWrapper configureWrapper = new ConfigureWrapper(false, projectDir);

        // 判断是否使用H2数据库
        boolean useH2Db = configureWrapper.getMainConfig(ConfigDbKeyEnum.CDKE_DB_USE_H2);
        if (!useH2Db) {
            // 非H2数据库（MySQL/PostgreSQL等），不在此检查
            return;
        }

        // 获取H2数据库文件路径
        String dbH2FilePath = configureWrapper.getMainConfig(ConfigDbKeyEnum.CDKE_DB_H2_FILE_PATH);
        if (dbH2FilePath == null || dbH2FilePath.trim().isEmpty()) {
            throw new IllegalArgumentException("项目H2数据库文件路径未配置，请先执行静态分析");
        }

        // H2文件路径可能不含.mv.db后缀，需要补充后检查
        String h2FileWithExt = dbH2FilePath;
        if (!dbH2FilePath.endsWith(".mv.db")) {
            h2FileWithExt = dbH2FilePath + ".mv.db";
        }

        File h2DbFile = new File(h2FileWithExt);
        if (!h2DbFile.exists()) {
            logger.info("H2数据库文件不存在，项目可能未执行过静态分析: projectId={}, path={}", projectId, h2FileWithExt);
            throw new IllegalArgumentException("项目未执行过静态分析，数据库文件不存在，请先执行静态分析");
        }
    }
}
