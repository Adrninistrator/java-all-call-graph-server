package com.github.adrninistrator.jacgserver.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

/**
 * 数据库初始化器
 * 应用启动时自动检查并创建所需的数据库表
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class DatabaseInitializer implements ApplicationRunner {

    private static final Logger logger = LoggerFactory.getLogger(DatabaseInitializer.class);

    @Resource
    private JdbcTemplate jdbcTemplate;

    @Override
    public void run(ApplicationArguments args) {
        logger.info("开始检查数据库表...");
        initAnalysisExecutionRecordTable();
        initCallGraphExecutionRecordTable();
        initCallGraphFileInfoTable();
        initFindStackExecutionRecordTable();
        initCodeGraphQuerySqlTable();
        initCompatCheckExecutionRecordTable();
        initJdkEnvDbGenRecordTable();
        logger.info("数据库表检查完成");
    }

    /**
     * 初始化JDK环境库生成任务执行记录表（2026-10-18，执行记录持久化）
     */
    private void initJdkEnvDbGenRecordTable() {
        // 使用 IF NOT EXISTS 语法创建表（不存在时才创建）
        String createTableSql = "CREATE TABLE IF NOT EXISTS jdk_env_db_gen_record (" +
                "id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键ID'," +
                "exec_id VARCHAR(50) NOT NULL COMMENT '执行ID（毫秒级时间戳）'," +
                "project_id VARCHAR(50) NOT NULL COMMENT '触发生成的项目ID'," +
                "jdk_dir VARCHAR(500) COMMENT '输入的JDK目录路径'," +
                "jdk_version VARCHAR(50) COMMENT 'JDK版本（release文件解析）'," +
                "cache_dir_name VARCHAR(200) COMMENT '缓存目录名'," +
                "source_dir_path VARCHAR(500) COMMENT '解析源目录路径（jmods或jre/lib）'," +
                "env_db_path VARCHAR(500) COMMENT '最终H2文件路径（不含.mv.db扩展名）'," +
                "log_file_path VARCHAR(500) COMMENT '任务日志文件路径'," +
                "compat_mode BOOLEAN COMMENT '生成模式：true=兼容模式（含方法/字段表），false=仅类模式'," +
                "jmod_program_path VARCHAR(500) COMMENT '回退使用的jmod程序路径（javacg2优先Java读取jmod）'," +
                "start_time TIMESTAMP NOT NULL COMMENT '开始时间'," +
                "end_time TIMESTAMP COMMENT '结束时间'," +
                "status VARCHAR(20) NOT NULL COMMENT '任务状态：running / completed / failed'," +
                "error_message CLOB COMMENT '错误信息（失败时）'," +
                "create_time TIMESTAMP NOT NULL COMMENT '创建时间'," +
                "update_time TIMESTAMP NOT NULL COMMENT '更新时间'" +
                ")";
        jdbcTemplate.execute(createTableSql);
        // 存量库补列（新增jmod程序路径记录）
        jdbcTemplate.execute("ALTER TABLE jdk_env_db_gen_record "
                + "ADD COLUMN IF NOT EXISTS jmod_program_path VARCHAR(500)");
        logger.info("表 jdk_env_db_gen_record 检查/创建完成");

        // 创建索引
        createIndexIfNotExists("idx_je_exec_id", "jdk_env_db_gen_record", "exec_id");
        createIndexIfNotExists("idx_je_project_id", "jdk_env_db_gen_record", "project_id");
        createIndexIfNotExists("idx_je_start_time", "jdk_env_db_gen_record", "start_time");
    }

    /**
     * 初始化兼容性检查执行记录表（2026-10-18，执行记录持久化）
     */
    private void initCompatCheckExecutionRecordTable() {
        // 使用 IF NOT EXISTS 语法创建表（不存在时才创建）
        String createTableSql = "CREATE TABLE IF NOT EXISTS compat_check_execution_record (" +
                "id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键ID'," +
                "exec_id VARCHAR(50) NOT NULL COMMENT '执行ID（毫秒级时间戳）'," +
                "project_id VARCHAR(50) NOT NULL COMMENT '项目ID'," +
                "skip_write_db BOOLEAN COMMENT '是否跳过写库步骤执行'," +
                "start_time TIMESTAMP NOT NULL COMMENT '开始时间'," +
                "end_time TIMESTAMP COMMENT '结束时间'," +
                "status VARCHAR(20) NOT NULL COMMENT '执行状态：running / completed / failed'," +
                "result_dir_path VARCHAR(500) COMMENT '类级检查结果目录路径'," +
                "method_level_result_dir_path VARCHAR(500) COMMENT '方法级检查结果目录路径'," +
                "overview_summary CLOB COMMENT '分析总览摘要'," +
                "error_message CLOB COMMENT '错误信息（失败时）'," +
                "method_level_fallback_reason VARCHAR(2000) COMMENT '方法级检查回退/未执行原因'," +
                "create_time TIMESTAMP NOT NULL COMMENT '创建时间'," +
                "update_time TIMESTAMP NOT NULL COMMENT '更新时间'" +
                ")";
        jdbcTemplate.execute(createTableSql);
        // 存量库补列（2026-11-04 新增）
        jdbcTemplate.execute("ALTER TABLE compat_check_execution_record "
                + "ADD COLUMN IF NOT EXISTS method_level_fallback_reason VARCHAR(2000)");
        logger.info("表 compat_check_execution_record 检查/创建完成");

        // 创建索引
        createIndexIfNotExists("idx_cc_exec_id", "compat_check_execution_record", "exec_id");
        createIndexIfNotExists("idx_cc_project_id", "compat_check_execution_record", "project_id");
        createIndexIfNotExists("idx_cc_start_time", "compat_check_execution_record", "start_time");
    }

    /**
     * 初始化项目静态解析执行记录表
     */
    private void initAnalysisExecutionRecordTable() {
        // 使用 IF NOT EXISTS 语法创建表（不存在时才创建）
        String createTableSql = "CREATE TABLE IF NOT EXISTS analysis_execution_record (" +
                "id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键ID'," +
                "exec_id VARCHAR(50) NOT NULL COMMENT '执行ID（毫秒级时间戳）'," +
                "project_id VARCHAR(50) NOT NULL COMMENT '项目ID'," +
                "project_desc VARCHAR(500) COMMENT '项目描述'," +
                "jar_files CLOB COMMENT '解析使用的jar文件等列表（每项之间使用\\n分隔）'," +
                "start_time TIMESTAMP NOT NULL COMMENT '开始时间'," +
                "end_time TIMESTAMP COMMENT '结束时间'," +
                "status VARCHAR(20) NOT NULL COMMENT '执行状态：running / completed / failed'," +
                "duration BIGINT COMMENT '执行耗时（毫秒）'," +
                "error_message CLOB COMMENT '错误信息（失败时）'," +
                "create_time TIMESTAMP NOT NULL COMMENT '创建时间'," +
                "update_time TIMESTAMP NOT NULL COMMENT '更新时间'" +
                ")";
        jdbcTemplate.execute(createTableSql);
        logger.info("表 analysis_execution_record 检查/创建完成");

        // 创建索引
        createIndexIfNotExists("idx_exec_id", "analysis_execution_record", "exec_id");
        createIndexIfNotExists("idx_project_id", "analysis_execution_record", "project_id");
        createIndexIfNotExists("idx_start_time", "analysis_execution_record", "start_time");
        addColumnIfNotExists("analysis_execution_record", "log_file_path", "VARCHAR(500) COMMENT '日志文件路径'");
    }

    /**
     * 初始化模板生成调用链记录表
     */
    private void initCallGraphExecutionRecordTable() {
        // 使用 IF NOT EXISTS 语法创建表（不存在时才创建）
        String createTableSql = "CREATE TABLE IF NOT EXISTS call_graph_execution_record (" +
                "id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键ID'," +
                "exec_id VARCHAR(50) NOT NULL COMMENT '执行ID（毫秒级时间戳）'," +
                "project_id VARCHAR(50) NOT NULL COMMENT '项目ID'," +
                "template_id VARCHAR(50) NOT NULL COMMENT '模板ID'," +
                "direction VARCHAR(20) NOT NULL COMMENT '调用链方向：4caller / 4callee'," +
                "entry_methods CLOB COMMENT '入口类/方法列表（每项之间使用\\n分隔）'," +
                "start_time TIMESTAMP NOT NULL COMMENT '开始时间'," +
                "end_time TIMESTAMP COMMENT '结束时间'," +
                "status VARCHAR(20) NOT NULL COMMENT '执行状态：running / completed / failed'," +
                "duration BIGINT COMMENT '执行耗时（毫秒）'," +
                "output_dir VARCHAR(500) COMMENT '生成的调用链文件目录路径'," +
                "error_message CLOB COMMENT '错误信息（失败时）'" +
                ")";
        jdbcTemplate.execute(createTableSql);
        logger.info("表 call_graph_execution_record 检查/创建完成");

        createIndexIfNotExists("idx_cg_exec_id", "call_graph_execution_record", "exec_id");
        createIndexIfNotExists("idx_cg_template_id", "call_graph_execution_record", "template_id");
        createIndexIfNotExists("idx_cg_project_id", "call_graph_execution_record", "project_id");
        createIndexIfNotExists("idx_cg_start_time", "call_graph_execution_record", "start_time");
        addColumnIfNotExists("call_graph_execution_record", "log_file_path", "VARCHAR(500) COMMENT '日志文件路径'");
    }

    /**
     * 初始化调用链文件信息表
     * 存储模板执行生成的调用链文件路径信息，通过record_id关联call_graph_execution_record表
     */
    private void initCallGraphFileInfoTable() {
        String createTableSql = "CREATE TABLE IF NOT EXISTS call_graph_file_info (" +
                "id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键ID'," +
                "record_id BIGINT NOT NULL COMMENT '关联的调用链执行记录ID'," +
                "entry_method VARCHAR(500) NOT NULL COMMENT '入口方法'," +
                "orig_text CLOB COMMENT '原始文本'," +
                "file_path VARCHAR(1000) NOT NULL COMMENT '生成调用链文件的完整路径'" +
                ")";
        jdbcTemplate.execute(createTableSql);
        logger.info("表 call_graph_file_info 检查/创建完成");

        createIndexIfNotExists("idx_cfi_record_id", "call_graph_file_info", "record_id");
    }

    /**
     * 初始化模板生成调用链根据关键字生成堆栈记录表
     */
    private void initFindStackExecutionRecordTable() {
        // 使用 IF NOT EXISTS 语法创建表（不存在时才创建）
        String createTableSql = "CREATE TABLE IF NOT EXISTS find_stack_execution_record (" +
                "id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键ID'," +
                "exec_id VARCHAR(50) NOT NULL COMMENT '执行ID（毫秒级时间戳）'," +
                "project_id VARCHAR(50) NOT NULL COMMENT '项目ID'," +
                "template_id VARCHAR(50) NOT NULL COMMENT '模板ID'," +
                "direction VARCHAR(20) NOT NULL COMMENT '调用链方向：4caller / 4callee'," +
                "entry_methods CLOB COMMENT '入口类/方法列表（每项之间使用\\n分隔）'," +
                "keywords CLOB COMMENT '关键字列表（每项之间使用\\n分隔）'," +
                "start_time TIMESTAMP NOT NULL COMMENT '开始时间'," +
                "end_time TIMESTAMP COMMENT '结束时间'," +
                "status VARCHAR(20) NOT NULL COMMENT '执行状态：running / completed / failed'," +
                "duration BIGINT COMMENT '执行耗时（毫秒）'," +
                "output_dir VARCHAR(500) COMMENT '生成的调用链文件目录路径'," +
                "error_message CLOB COMMENT '错误信息（失败时）'" +
                ")";
        jdbcTemplate.execute(createTableSql);
        logger.info("表 find_stack_execution_record 检查/创建完成");

        createIndexIfNotExists("idx_fs_exec_id", "find_stack_execution_record", "exec_id");
        createIndexIfNotExists("idx_fs_template_id", "find_stack_execution_record", "template_id");
        createIndexIfNotExists("idx_fs_project_id", "find_stack_execution_record", "project_id");
        createIndexIfNotExists("idx_fs_start_time", "find_stack_execution_record", "start_time");
        addColumnIfNotExists("find_stack_execution_record", "log_file_path", "VARCHAR(500) COMMENT '日志文件路径'");
        addColumnIfNotExists("find_stack_execution_record", "stack_file_paths", "CLOB COMMENT '生成的调用堆栈文件路径列表（JSON格式）'");
        addColumnIfNotExists("find_stack_execution_record", "other_forms_stack_dir_paths", "CLOB COMMENT '其他形式的调用堆栈文件目录路径列表（JSON格式）'");
    }

    /**
     * 初始化代码图谱查询SQL记录表
     * 记录查询代码图谱数据时的场景及对应的SQL语句（参数以?形式表示），供AI查询复用
     */
    private void initCodeGraphQuerySqlTable() {
        // 使用 IF NOT EXISTS 语法创建表（不存在时才创建）
        String createTableSql = "CREATE TABLE IF NOT EXISTS code_graph_query_sql (" +
                "id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键ID'," +
                "scenario VARCHAR(500) NOT NULL COMMENT '查询场景描述'," +
                "sql_statement CLOB NOT NULL COMMENT 'SQL语句（参数以?形式表示）'," +
                "remark CLOB COMMENT '备注说明'," +
                "create_time TIMESTAMP NOT NULL COMMENT '创建时间'," +
                "update_time TIMESTAMP NOT NULL COMMENT '更新时间'" +
                ")";
        jdbcTemplate.execute(createTableSql);
        logger.info("表 code_graph_query_sql 检查/创建完成");

        // 迁移：移除已废弃的 project_id 列与索引（删除 preset 概念后，兼容已存在库）
        dropIndexIfExists("idx_cgqs_project_id");
        dropColumnIfExists("code_graph_query_sql", "project_id");

        // 创建索引
        createIndexIfNotExists("idx_cgqs_scenario", "code_graph_query_sql", "scenario");

        // 预置常用代码图谱查询SQL（全局共享，{appName} 占位跨项目复用）
        // 幂等：按 scenario 去重，已存在则跳过；启动时补齐缺失的预置行
        String[][] presets = {
                {"spring_controller_uri_to_method", "SELECT show_uri, full_method, simple_class_name, return_type FROM jacg_spring_controller{appName} WHERE show_uri LIKE ? ORDER BY show_uri", "按请求URI查Controller方法（含完整方法、返回类型）"},
                {"spring_controller_list", "SELECT DISTINCT show_uri, class_path, method_path, full_method FROM jacg_spring_controller{appName} ORDER BY show_uri", "列出所有Controller的URI与对应方法"},
                {"spring_bean_by_class", "SELECT spring_bean_name, class_name, bean_type, annotation_class_name FROM jacg_spring_bean{appName} WHERE simple_class_name = ?", "按简单类名查Spring Bean（Bean名、类型、来源注解）"},
                {"spring_aop_affected_methods", "SELECT advice_type, affected_full_method, advice_full_method FROM jacg_spring_aop_advice_affected_method{appName} WHERE affected_full_method LIKE ?", "查AOP通知影响的目标方法"},
                {"mybatis_mapper_by_table", "SELECT mapper_simple_class_name, mapper_method_name, sql_statement, table_name FROM jacg_mybatis_ms_table{appName} WHERE table_name = ?", "按表查操作该表的MyBatis Mapper方法"},
                {"mybatis_write_table_ops", "SELECT mapper_method_name, table_name, sql_statement FROM jacg_mybatis_ms_write_table{appName} WHERE table_name = ?", "查对某表做insert/update/delete的Mapper方法"},
                {"mybatis_get_set_db", "SELECT get_or_set, table_name, column_name, column_relate_desc FROM jacg_mybatis_ms_get_set_db{appName} WHERE table_name = ?", "查字段get/set对应的数据库表列"},
                {"mybatis_where_columns", "SELECT mapper_method_name, table_name, column_name, operation FROM jacg_mybatis_ms_where_column{appName} WHERE table_name = ?", "查where条件中某表的列与操作符"},
                {"overview_method_call_count", "SELECT COUNT(*) AS cnt FROM jacg_method_call{appName}", "方法调用关系总条数"},
                {"overview_method_count", "SELECT COUNT(*) AS cnt FROM jacg_method_info{appName}", "被解析jar中的方法总数"},
                {"overview_controller_count", "SELECT COUNT(*) AS cnt FROM jacg_spring_controller{appName}", "Spring Controller方法数"},
                {"overview_uncalled_methods", "SELECT mi.full_method FROM jacg_method_info{appName} mi WHERE NOT EXISTS (SELECT 1 FROM jacg_method_call{appName} mc WHERE mc.callee_method_hash = mi.method_hash)", "未被任何方法调用的方法（潜在死代码）"},
                {"overview_duplicate_classes", "SELECT simple_class_name, class_name FROM jacg_class_name{appName} WHERE duplicate_class = 1", "同名类（包名不同）列表"}
        };
        // UPSERT：按 scenario 去重。已存在则 UPDATE（修正 sql_statement 与 remark，使预置 SQL 的修复对存量行生效），
        // 不存在则 INSERT。避免旧的 INSERT...WHERE NOT EXISTS 在行已存在时跳过、导致存量行的错误 SQL 不被纠正。
        String updatePresetSql = "UPDATE code_graph_query_sql SET sql_statement = ?, remark = ?, update_time = CURRENT_TIMESTAMP WHERE scenario = ?";
        String insertPresetSql = "INSERT INTO code_graph_query_sql (scenario, sql_statement, remark, create_time, update_time) VALUES (?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)";
        int updated = 0;
        int inserted = 0;
        for (String[] p : presets) {
            int n = jdbcTemplate.update(updatePresetSql, p[1], p[2], p[0]);
            if (n > 0) {
                updated += n;
            } else {
                jdbcTemplate.update(insertPresetSql, p[0], p[1], p[2]);
                inserted++;
            }
        }
        // W3.5 剪枝：删除不在当前预置列表中的遗留行（早期中文 scenario、项目特定硬编码 SQL 等）。
        // UPSERT 只 UPDATE/INSERT 不 DELETE，遗留行会跨版本单调累积（v12 §4.1 实测 21 行含 3 组重复）。
        java.util.List<String> presetScenarios = new java.util.ArrayList<>();
        for (String[] p : presets) {
            presetScenarios.add(p[0]);
        }
        String placeholders = String.join(", ", java.util.Collections.nCopies(presetScenarios.size(), "?"));
        int pruned = jdbcTemplate.update(
                "DELETE FROM code_graph_query_sql WHERE scenario NOT IN (" + placeholders + ")",
                presetScenarios.toArray());
        logger.info("预置代码图谱查询SQL完成，更新 {} 条，新增 {} 条，剪枝删除遗留行 {} 条", updated, inserted, pruned);
    }

    /**
     * 创建索引（如果不存在）
     *
     * @param indexName  索引名称
     * @param tableName  表名称
     * @param columnName 列名称
     */
    private void createIndexIfNotExists(String indexName, String tableName, String columnName) {
        // 检查索引是否存在
        String checkIndexSql = "SELECT COUNT(*) FROM INFORMATION_SCHEMA.INDEXES WHERE INDEX_NAME = ?";
        Integer count = jdbcTemplate.queryForObject(checkIndexSql, Integer.class, indexName.toUpperCase());

        if (count == null || count == 0) {
            String createIndexSql = String.format("CREATE INDEX %s ON %s(%s)", indexName, tableName, columnName);
            jdbcTemplate.execute(createIndexSql);
            logger.info("索引 {} 创建成功", indexName);
        }
    }

    /**
     * 删除索引（如果存在）
     *
     * @param indexName 索引名称
     */
    private void dropIndexIfExists(String indexName) {
        try {
            jdbcTemplate.execute("DROP INDEX IF EXISTS " + indexName);
            logger.info("索引 {} 删除完成（如存在）", indexName);
        } catch (Exception e) {
            logger.debug("删除索引 {} 失败（可忽略）: {}", indexName, e.getMessage());
        }
    }

    /**
     * 删除列（如果存在）
     *
     * @param tableName  表名称
     * @param columnName 列名称
     */
    private void dropColumnIfExists(String tableName, String columnName) {
        String checkColumnSql = "SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_NAME = ? AND COLUMN_NAME = ?";
        Integer count = jdbcTemplate.queryForObject(checkColumnSql, Integer.class, tableName.toUpperCase(), columnName.toUpperCase());
        if (count != null && count > 0) {
            jdbcTemplate.execute(String.format("ALTER TABLE %s DROP COLUMN %s", tableName, columnName));
            logger.info("列 {}.{} 删除完成", tableName, columnName);
        }
    }

    /**
     * 为已有表添加列（如果不存在）
     *
     * @param tableName  表名称
     * @param columnName 列名称
     * @param columnType 列类型
     */
    private void addColumnIfNotExists(String tableName, String columnName, String columnType) {
        try {
            // 检查列是否存在
            String checkColumnSql = "SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_NAME = ? AND COLUMN_NAME = ?";
            Integer count = jdbcTemplate.queryForObject(checkColumnSql, Integer.class, tableName.toUpperCase(), columnName.toUpperCase());

            if (count == null || count == 0) {
                String alterSql = String.format("ALTER TABLE %s ADD COLUMN %s %s", tableName, columnName, columnType);
                jdbcTemplate.execute(alterSql);
                logger.info("列 {}.{} 添加成功", tableName, columnName);
            }
        } catch (Exception e) {
            logger.warn("检查/添加列 {}.{} 时出现异常: {}", tableName, columnName, e.getMessage());
        }
    }
}
