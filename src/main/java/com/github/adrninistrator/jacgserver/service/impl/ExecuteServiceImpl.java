package com.github.adrninistrator.jacgserver.service.impl;

import com.adrninistrator.jacg.conf.ConfigureWrapper;
import com.adrninistrator.jacg.conf.enums.ConfigKeyEnum;
import com.adrninistrator.jacg.dto.callgraph.MethodCallGraphFilePathInfo;
import com.adrninistrator.jacg.dto.callstack.CallStackFileResult;
import com.adrninistrator.jacg.findstack.FindCallStackTrace;
import com.adrninistrator.jacg.runner.RunnerGenAllGraph4Callee;
import com.adrninistrator.jacg.runner.RunnerGenAllGraph4Caller;
import com.adrninistrator.jacg.runner.RunnerWriteDb;
import com.adrninistrator.javacg2.conf.JavaCG2ConfigureWrapper;
import com.github.adrninistrator.jacgserver.constant.Constants;
import com.github.adrninistrator.jacgserver.exception.ConfigException;
import com.github.adrninistrator.jacgserver.exception.ExecuteException;
import com.github.adrninistrator.jacgserver.exception.ProjectNotFoundException;
import com.github.adrninistrator.jacgserver.exception.TemplateNotFoundException;
import com.github.adrninistrator.jacgserver.model.entity.AnalysisExecutionRecord;
import com.github.adrninistrator.jacgserver.model.entity.CallGraphExecutionRecord;
import com.github.adrninistrator.jacgserver.model.entity.CallGraphFileInfo;
import com.github.adrninistrator.jacgserver.model.entity.FindStackExecutionRecord;
import com.github.adrninistrator.jacgserver.model.entity.ProjectListEntity;
import com.github.adrninistrator.jacgserver.model.entity.TemplateInfoEntity;
import com.github.adrninistrator.jacgserver.model.vo.ExecutionVO;
import com.github.adrninistrator.jacgserver.service.ConfigService;
import com.github.adrninistrator.jacgserver.service.ExecuteService;
import com.github.adrninistrator.jacgserver.service.ExecutionRecordService;
import com.github.adrninistrator.jacgserver.service.TemplateExecutionRecordService;
import com.github.adrninistrator.jacgserver.util.ExecutionLoggerManager;
import com.github.adrninistrator.jacgserver.util.FileUtil;
import com.github.adrninistrator.jacgserver.util.IdGenerator;
import com.github.adrninistrator.jacgserver.util.JsonUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 执行服务实现类
 * 
 * 直接从库配置文件读取配置参数执行，支持异步执行和执行状态追踪
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Service
public class ExecuteServiceImpl implements ExecuteService {

    private static final Logger logger = LoggerFactory.getLogger(ExecuteServiceImpl.class);

    /**
     * 项目正在执行静态分析的标志（内存中）
     */
    private static final ConcurrentHashMap<String, String> projectExecutingFlags = new ConcurrentHashMap<>();

    /**
     * 模板正在执行调用链生成的标志（内存中）
     */
    private static final ConcurrentHashMap<String, String> templateExecutingFlags = new ConcurrentHashMap<>();

    /**
     * 异步执行线程池（有界，最大50线程，队列容量1000）
     */
    private static final java.util.concurrent.ExecutorService executorService = new ThreadPoolExecutor(
            0, 50, 60L, TimeUnit.SECONDS, new LinkedBlockingQueue<>(1000));

    /**
     * 日志中用于匹配错误行的关键字
     */
    private static final String[] LOG_ERROR_KEYWORDS = {" error ", " 预检查失败 ", " 预处理失败 ", " 执行失败 "};

    @Autowired
    private ConfigService configService;

    // 延迟注入，避免 ProjectService → ExecuteService 循环依赖；用于跨模式项目只读校验
    @org.springframework.context.annotation.Lazy
    @Autowired
    private com.github.adrninistrator.jacgserver.service.ProjectService projectService;

    @Autowired
    private com.github.adrninistrator.jacgserver.util.ProjectConfigBackfill projectConfigBackfill;

    @Resource
    private ExecutionRecordService executionRecordService;

    @Resource
    private TemplateExecutionRecordService templateExecutionRecordService;

    /**
     * 服务启动时清理上次异常退出遗留的"running"状态记录
     * 服务器重启后内存中的执行标志会清空，数据库中残留的running记录需要标记为failed
     */
    @javax.annotation.PostConstruct
    public void cleanupStaleRunningRecords() {
        try {
            int cleanedCount = executionRecordService.cleanupStaleRunningRecords();
            if (cleanedCount > 0) {
                logger.info("清理遗留的running状态分析执行记录: {}条", cleanedCount);
            }

            int templateCleanedCount = templateExecutionRecordService.cleanupStaleRunningRecords();
            if (templateCleanedCount > 0) {
                logger.info("清理遗留的running状态模板执行记录: {}条", templateCleanedCount);
            }
        } catch (Exception e) {
            logger.warn("清理遗留的running状态记录失败", e);
        }
    }

    @Override
    public ExecutionVO executeAnalysis(String projectId) {
        projectService.assertProjectWritable(projectId);
        // 检查项目是否存在
        String projectDir = configService.getProjectConfDir() + File.separator + projectId;
        if (!FileUtil.exists(projectDir)) {
            throw new ProjectNotFoundException("项目不存在: " + projectId);
        }

        // 检查项目是否正在执行
        if (isProjectExecuting(projectId)) {
            throw new ExecuteException("项目正在执行静态分析，请稍后再试");
        }

        // 检查默认模板是否正在执行（与 delete_project 删除前的同类守卫对称）：
        // 静态分析会 drop/truncate 并重建分析表，若在跑的调用链/堆栈任务正读这些表会读到被删的表而失败
        if (isAnyDefaultTemplateExecuting(projectId)) {
            throw new ExecuteException("默认模板正在执行调用链生成，请稍后再试");
        }

        String execId = IdGenerator.generateId();

        // 预先计算日志文件路径
        final String logFilePath = normalizePath(Constants.LOG_DIR + File.separator + projectId + File.separator + "writeDb_" + execId + ".log");

        // 设置项目执行标志（putIfAbsent 原子占位，避免并发重复执行）
        if (projectExecutingFlags.putIfAbsent(projectId, execId) != null) {
            throw new ExecuteException("项目正在执行，请稍后再试");
        }

        Long failedDbRecordId = null;
        try {
            // 创建数据库执行记录
            AnalysisExecutionRecord dbRecord = new AnalysisExecutionRecord();
            dbRecord.setExecId(execId);
            dbRecord.setProjectId(projectId);
            dbRecord.setLogFilePath(logFilePath);

            // 读取项目描述和Jar文件列表
            try {
                String projectJsonPath = configService.getProjectConfDir() + File.separator + "project.json";
                String projectJson = FileUtil.readFile(projectJsonPath);
                if (projectJson != null) {
                    // 解析项目描述
                    String projectDesc = parseProjectDesc(projectJson, projectId);
                    dbRecord.setProjectDesc(projectDesc);
                }

                // 读取Jar文件列表
                String jarDirPath = projectDir + File.separator + "_javacg2_config" + File.separator + "jar_dir.properties";
                String jarFiles = FileUtil.readFile(jarDirPath);
                if (jarFiles != null) {
                    // 提取jar文件列表（去掉注释和空行）
                    StringBuilder jarListBuilder = new StringBuilder();
                    String[] lines = jarFiles.split("\n");
                    for (String line : lines) {
                        line = line.trim();
                        if (!line.isEmpty() && !line.startsWith("#")) {
                            if (jarListBuilder.length() > 0) {
                                jarListBuilder.append("\n");
                            }
                            jarListBuilder.append(line);
                        }
                    }
                    dbRecord.setJarFiles(jarListBuilder.toString());
                }
            } catch (Exception e) {
                logger.warn("读取项目信息失败", e);
            }

            dbRecord.setStartTime(new Date());
            dbRecord.setStatus(Constants.EXEC_STATUS_RUNNING);

            // 保存到数据库
            executionRecordService.saveRecord(dbRecord);

            // 异步执行静态分析
            final Long dbRecordId = dbRecord.getId();
            failedDbRecordId = dbRecordId;
            executorService.submit(() -> {
                doExecuteAnalysis(projectId, execId, dbRecordId, logFilePath);
            });

            // 从数据库读取刚保存的记录构造返回VO
            ExecutionVO vo = new ExecutionVO();
            vo.setExecId(execId);
            vo.setProjectId(projectId);
            vo.setType(Constants.EXEC_TYPE_ANALYSIS);
            vo.setStatus(Constants.EXEC_STATUS_RUNNING);
            vo.setStartTime(IdGenerator.formatTime(dbRecord.getStartTime().getTime()));
            vo.setLogFilePath(logFilePath);
            return vo;
        } catch (Exception e) {
            // 发生异常时清除执行标志
            projectExecutingFlags.remove(projectId);
            // 若记录已保存（有ID），更新为失败（避免RUNNING死记录，§1.5）
            if (failedDbRecordId != null) {
                try {
                    executionRecordService.updateStatus(failedDbRecordId, Constants.EXEC_STATUS_FAILED, 0L,
                            "提交执行任务被拒绝: " + e.getMessage(), logFilePath);
                } catch (Exception ex) {
                    logger.error("更新执行记录状态失败: dbRecordId={}", failedDbRecordId, ex);
                }
            }
            throw e;
        }
    }

    /**
     * 实际执行静态分析
     */
    private void doExecuteAnalysis(String projectId, String execId, Long dbRecordId, String logFilePath) {
        // 通过编程式配置创建动态日志Appender（日志文件按项目ID分目录，每次执行生成新文件）
        String logId = projectId + "_writeDb_" + execId;
        ExecutionLoggerManager.createLogger(logId, logFilePath);

        long startTime = System.currentTimeMillis();

        try {
            String projectDir = configService.getProjectConfDir() + File.separator + projectId;

            // 2026-10-18：补齐配置文件缺失键（库升级新增参数如db.h2.compact要求显式存在，需在构造ConfigureWrapper之前完成；
            // 启动时已对全部项目执行，此处兜底覆盖服务运行期间被外部替换/还原的项目目录，与executeCompatAnalysis一致）
            projectConfigBackfill.backfillDir(projectDir);

            // 直接从项目目录的配置文件读取配置
            JavaCG2ConfigureWrapper javacg2Wrapper = new JavaCG2ConfigureWrapper(false, projectDir);
            ConfigureWrapper jacgWrapper = new ConfigureWrapper(false, projectDir);

            // 设置输出根目录
            String outputRootPath = configService.getOutputRootPath();
            jacgWrapper.setMainConfig(ConfigKeyEnum.CKE_OUTPUT_ROOT_PATH, outputRootPath);

            // 执行静态分析
            RunnerWriteDb runnerWriteDb = new RunnerWriteDb(javacg2Wrapper, jacgWrapper);
            boolean success = runnerWriteDb.run();

            // 计算执行耗时
            long duration = System.currentTimeMillis() - startTime;

            // 更新数据库状态
            executionRecordService.updateStatus(
                    dbRecordId,
                    success ? Constants.EXEC_STATUS_COMPLETED : Constants.EXEC_STATUS_FAILED,
                    duration,
                    success ? null : "静态分析执行失败",
                    logFilePath);

            logger.info("静态分析执行完成: projectId={}, execId={}, success={}, duration={}ms", projectId, execId, success, duration);

        } catch (Exception e) {
            logger.error("静态分析执行异常: projectId={}, execId={}", projectId, execId, e);
            long duration = System.currentTimeMillis() - startTime;

            // 更新数据库状态
            executionRecordService.updateStatus(dbRecordId, Constants.EXEC_STATUS_FAILED, duration, e.getMessage(), logFilePath);
        } finally {
            // 移除日志Appender
            ExecutionLoggerManager.removeLogger(logId);
            
            // 删除项目执行标志
            projectExecutingFlags.remove(projectId);
        }
    }

    /**
     * 解析项目描述
     */
    private String parseProjectDesc(String projectJson, String projectId) {
        try {
            ProjectListEntity projectListEntity = JsonUtil.fromJson(projectJson, ProjectListEntity.class);
            if (projectListEntity != null && projectListEntity.getProjects() != null) {
                for (ProjectListEntity.ProjectListItem item : projectListEntity.getProjects()) {
                    if (projectId.equals(item.getProjectId())) {
                        return item.getDescription();
                    }
                }
            }
        } catch (Exception e) {
            logger.warn("解析项目描述失败", e);
        }
        return null;
    }

    @Override
    public ExecutionVO executeCallGraph(String projectId, String templateId) {
        projectService.assertProjectWritable(projectId);
        // 查找模板目录
        String templateDir = configService.findTemplateDir(templateId, projectId);
        if (templateDir == null) {
            throw new TemplateNotFoundException("模板不存在: " + templateId);
        }

        // 检查模板是否正在执行
        if (isTemplateExecuting(templateId)) {
            throw new ExecuteException("模板正在执行调用链生成，请稍后再试");
        }

        // 读取模板基本信息获取direction
        File templateInfoFile = new File(templateDir, Constants.TEMPLATE_INFO_FILE);
        if (!templateInfoFile.exists()) {
            throw new ConfigException("模板配置文件不存在");
        }

        String direction = readDirectionFromTemplateInfo(templateInfoFile);

        // 默认模板不支持通过页面执行
        if (isDefaultTemplate(templateInfoFile)) {
            throw new ExecuteException("默认模板不支持通过页面执行，请使用MCP工具执行");
        }

        // 检查项目是否正在执行
        if (isProjectExecuting(projectId)) {
            throw new ExecuteException("项目正在执行静态分析，请稍后再试");
        }

        // 检查项目是否有成功的执行记录
        AnalysisExecutionRecord latestSuccessRecord = executionRecordService.getLatestSuccessByProjectId(projectId);
        if (latestSuccessRecord == null) {
            throw new ExecuteException("当前项目没有成功的静态分析执行记录，请先执行静态分析");
        }

        String execId = IdGenerator.generateId();

        // 预先计算日志文件路径
        final String logFilePath = normalizePath(Constants.LOG_DIR + File.separator + projectId + File.separator +
                "template_" + direction + "_" + templateId + "_" + execId + ".log");

        // 设置模板执行标志（R4/F14：putIfAbsent 原子占位，避免并发重复执行）
        if (templateExecutingFlags.putIfAbsent(templateId, execId) != null) {
            throw new ExecuteException("模板正在执行，请稍后再试");
        }

        try {
            // 创建数据库执行记录
            CallGraphExecutionRecord dbRecord = new CallGraphExecutionRecord();
            dbRecord.setExecId(execId);
            dbRecord.setProjectId(projectId);
            dbRecord.setTemplateId(templateId);
            dbRecord.setDirection(direction);
            // 读取入口方法列表
            String entryMethods = readEntryMethods(templateDir, direction);
            dbRecord.setEntryMethods(entryMethods);
            dbRecord.setStartTime(new Date());
            dbRecord.setStatus(Constants.EXEC_STATUS_RUNNING);
            dbRecord.setLogFilePath(logFilePath);
            templateExecutionRecordService.saveCallGraphRecord(dbRecord);

            final Long dbRecordId = dbRecord.getId();

            // 异步执行调用链生成
            executorService.submit(() -> {
                doExecuteCallGraph(templateId, projectId, direction, execId, dbRecordId, logFilePath);
            });

            // 从数据库读取刚保存的记录构造返回VO
            ExecutionVO vo = new ExecutionVO();
            vo.setExecId(execId);
            vo.setProjectId(projectId);
            vo.setTemplateId(templateId);
            vo.setType(Constants.EXEC_TYPE_CALLGRAPH);
            vo.setStatus(Constants.EXEC_STATUS_RUNNING);
            vo.setStartTime(IdGenerator.formatTime(dbRecord.getStartTime().getTime()));
            vo.setLogFilePath(logFilePath);
            return vo;
        } catch (Exception e) {
            // 发生异常时清除执行标志
            templateExecutingFlags.remove(templateId);
            throw e;
        }
    }

    /**
     * 读取入口方法列表
     */
    private String readEntryMethods(String templateDir, String direction) {
        try {
            String configFileName = Constants.DIRECTION_4CALLER.equals(direction)
                    ? "_jacg_gen_all_call_graph/method_class_4caller.properties"
                    : "_jacg_gen_all_call_graph/method_class_4callee.properties";
            String filePath = templateDir + File.separator + configFileName;
            String content = FileUtil.readFile(filePath);
            if (content != null) {
                // 过滤注释和空行
                StringBuilder sb = new StringBuilder();
                for (String line : content.split("\n")) {
                    line = line.trim();
                    if (!line.isEmpty() && !line.startsWith("#")) {
                        if (sb.length() > 0) {
                            sb.append("\n");
                        }
                        sb.append(line);
                    }
                }
                return sb.toString();
            }
        } catch (Exception e) {
            logger.warn("读取入口方法列表失败", e);
        }
        return null;
    }

    /**
     * 实际执行调用链生成
     */
    private void doExecuteCallGraph(String templateId, String projectId, String direction, String execId, Long dbRecordId, String logFilePath) {
        // 通过编程式配置创建动态日志Appender（日志文件按项目ID分目录，每次执行生成新文件）
        String logId = projectId + "_" + execId;
        ExecutionLoggerManager.createLogger(logId, logFilePath);

        long startTime = System.currentTimeMillis();

        try {
            String templateDir = configService.findTemplateDir(templateId, projectId);
            
            // 直接从模板目录的配置文件读取配置
            ConfigureWrapper wrapper = new ConfigureWrapper(false, templateDir);

            // 设置输出根目录
            String outputRootPath = configService.getOutputRootPath();
            wrapper.setMainConfig(ConfigKeyEnum.CKE_OUTPUT_ROOT_PATH, outputRootPath);

            // 固定设置
            wrapper.setMainConfig(ConfigKeyEnum.CKE_CALL_GRAPH_WRITE_TO_FILE, "true");
            wrapper.setMainConfig(ConfigKeyEnum.CKE_CALL_GRAPH_RETURN_IN_MEMORY, "false");

            boolean success;
            String outputDir = null;
            Map<String, MethodCallGraphFilePathInfo> methodCallGraphFilePathMap = null;
            if (Constants.DIRECTION_4CALLER.equals(direction)) {
                // 向下调用链
                RunnerGenAllGraph4Caller runner = new RunnerGenAllGraph4Caller(wrapper);
                success = runner.run();
                outputDir = normalizePath(runner.getCurrentOutputDirPath());
                methodCallGraphFilePathMap = runner.getMethodCallGraphFilePathMap();
            } else {
                // 向上调用链
                RunnerGenAllGraph4Callee runner = new RunnerGenAllGraph4Callee(wrapper);
                success = runner.run();
                outputDir = normalizePath(runner.getCurrentOutputDirPath());
                methodCallGraphFilePathMap = runner.getMethodCallGraphFilePathMap();
            }

            // 计算执行耗时
            long duration = System.currentTimeMillis() - startTime;

            // 将methodCallGraphFilePathMap保存到call_graph_file_info表
            if (methodCallGraphFilePathMap != null && !methodCallGraphFilePathMap.isEmpty() && success) {
                saveCallGraphFileInfoList(dbRecordId, methodCallGraphFilePathMap);
            }

            // 更新数据库状态
            templateExecutionRecordService.updateCallGraphStatus(
                    dbRecordId,
                    success ? Constants.EXEC_STATUS_COMPLETED : Constants.EXEC_STATUS_FAILED,
                    duration,
                    outputDir,
                    logFilePath,
                    success ? null : "调用链生成失败");

            logger.info("调用链生成完成: templateId={}, execId={}, success={}, outputDir={}", templateId, execId, success, outputDir);

        } catch (Exception e) {
            logger.error("调用链生成异常: templateId={}, execId={}", templateId, execId, e);
            long duration = System.currentTimeMillis() - startTime;

            // 更新数据库状态
            templateExecutionRecordService.updateCallGraphStatus(
                    dbRecordId, Constants.EXEC_STATUS_FAILED, duration, null, logFilePath, e.getMessage());
        } finally {
            // 移除日志Appender
            ExecutionLoggerManager.removeLogger(logId);
            
            // 删除模板执行标志
            templateExecutingFlags.remove(templateId);
        }
    }

    @Override
    public ExecutionVO getExecutionStatus(String execId) {
        // 从数据库查询，按三张表依次查找
        AnalysisExecutionRecord analysisRecord = executionRecordService.getByExecId(execId);
        if (analysisRecord != null) {
            return convertToVO(analysisRecord);
        }

        CallGraphExecutionRecord callGraphRecord = templateExecutionRecordService.getCallGraphRecordByExecId(execId);
        if (callGraphRecord != null) {
            return convertToVO(callGraphRecord);
        }

        FindStackExecutionRecord findStackRecord = templateExecutionRecordService.getFindStackRecordByExecId(execId);
        if (findStackRecord != null) {
            return convertToVO(findStackRecord);
        }

        throw new ExecuteException("执行记录不存在: " + execId);
    }

    @Override
    public List<String> getExecutionLogs(String execId, int lines) {
        // 从数据库查询日志文件路径
        String logPath = null;

        AnalysisExecutionRecord analysisRecord = executionRecordService.getByExecId(execId);
        if (analysisRecord != null) {
            logPath = analysisRecord.getLogFilePath();
            if (logPath == null || logPath.isEmpty()) {
                logPath = Constants.LOG_DIR + File.separator + analysisRecord.getProjectId() + File.separator + "writeDb.log";
            }
        } else {
            CallGraphExecutionRecord callGraphRecord = templateExecutionRecordService.getCallGraphRecordByExecId(execId);
            if (callGraphRecord != null) {
                logPath = callGraphRecord.getLogFilePath();
            } else {
                FindStackExecutionRecord findStackRecord = templateExecutionRecordService.getFindStackRecordByExecId(execId);
                if (findStackRecord != null) {
                    logPath = findStackRecord.getLogFilePath();
                } else {
                    throw new ExecuteException("执行记录不存在: " + execId);
                }
            }
        }

        return FileUtil.readLastLines(logPath, lines > 0 ? lines : 100);
    }



    @Override
    public boolean isProjectExecuting(String projectId) {
        return projectExecutingFlags.containsKey(projectId);
    }

    @Override
    public boolean isTemplateExecuting(String templateId) {
        return templateExecutingFlags.containsKey(templateId);
    }

    @Override
    public boolean isAnyDefaultTemplateExecuting(String projectId) {
        String defaultTemplate4ee = getDefaultTemplateId(projectId, Constants.DIRECTION_4CALLEE);
        if (defaultTemplate4ee != null && isTemplateExecuting(defaultTemplate4ee)) {
            return true;
        }
        String defaultTemplate4er = getDefaultTemplateId(projectId, Constants.DIRECTION_4CALLER);
        return defaultTemplate4er != null && isTemplateExecuting(defaultTemplate4er);
    }

    @Override
    public ExecutionVO getProjectExecutionInfo(String projectId) {
        // 步骤1：检查是否正在执行
        String execId = projectExecutingFlags.get(projectId);
        if (execId != null) {
            // 从数据库查该execId的记录，计算实时duration
            AnalysisExecutionRecord record = executionRecordService.getByExecId(execId);
            if (record != null) {
                ExecutionVO vo = convertToVO(record);
                vo.setDuration(System.currentTimeMillis() - record.getStartTime().getTime());
                return vo;
            }
        }
        // 步骤2：从数据库查询最近完成的记录（执行已完成，返回其最终状态与耗时）
        AnalysisExecutionRecord latestRecord = executionRecordService.getLatestByProjectId(projectId);
        if (latestRecord != null) {
            return convertToVO(latestRecord);
        }
        return null;
    }

    @Override
    public ExecutionVO getTemplateExecutionInfo(String templateId) {
        // 步骤1：检查是否正在执行
        String execId = templateExecutingFlags.get(templateId);
        if (execId != null) {
            // 从数据库查该execId的记录
            CallGraphExecutionRecord callGraphRecord = templateExecutionRecordService.getCallGraphRecordByExecId(execId);
            if (callGraphRecord != null) {
                ExecutionVO vo = convertToVO(callGraphRecord);
                vo.setDuration(System.currentTimeMillis() - callGraphRecord.getStartTime().getTime());
                return vo;
            }
            FindStackExecutionRecord findStackRecord = templateExecutionRecordService.getFindStackRecordByExecId(execId);
            if (findStackRecord != null) {
                ExecutionVO vo = convertToVO(findStackRecord);
                vo.setDuration(System.currentTimeMillis() - findStackRecord.getStartTime().getTime());
                return vo;
            }
        }
        // 步骤2：从数据库查询最近完成的记录（调用链 / 堆栈两类中取最近的一条）
        CallGraphExecutionRecord latestCallGraphRecord = templateExecutionRecordService.getLatestCallGraphByTemplateId(templateId);
        FindStackExecutionRecord latestFindStackRecord = templateExecutionRecordService.getLatestFindStackByTemplateId(templateId);
        if (latestCallGraphRecord != null && latestFindStackRecord != null) {
            return latestCallGraphRecord.getStartTime().after(latestFindStackRecord.getStartTime())
                    ? convertToVO(latestCallGraphRecord) : convertToVO(latestFindStackRecord);
        } else if (latestCallGraphRecord != null) {
            return convertToVO(latestCallGraphRecord);
        } else if (latestFindStackRecord != null) {
            return convertToVO(latestFindStackRecord);
        }
        return null;
    }

    @Override
    public ExecutionVO getLatestCallGraphExecutionInfo(String templateId) {
        String execId = templateExecutingFlags.get(templateId);
        if (execId != null) {
            CallGraphExecutionRecord record = templateExecutionRecordService.getCallGraphRecordByExecId(execId);
            if (record != null) {
                ExecutionVO vo = convertToVO(record);
                vo.setDuration(System.currentTimeMillis() - record.getStartTime().getTime());
                return vo;
            }
        }
        CallGraphExecutionRecord latest = templateExecutionRecordService.getLatestCallGraphByTemplateId(templateId);
        return latest != null ? convertToVO(latest) : null;
    }

    @Override
    public ExecutionVO getLatestFindStackExecutionInfo(String templateId) {
        String execId = templateExecutingFlags.get(templateId);
        if (execId != null) {
            FindStackExecutionRecord record = templateExecutionRecordService.getFindStackRecordByExecId(execId);
            if (record != null) {
                ExecutionVO vo = convertToVO(record);
                vo.setDuration(System.currentTimeMillis() - record.getStartTime().getTime());
                return vo;
            }
        }
        FindStackExecutionRecord latest = templateExecutionRecordService.getLatestFindStackByTemplateId(templateId);
        return latest != null ? convertToVO(latest) : null;
    }

    /**
     * 转换为VO（分析记录）
     */
    private ExecutionVO convertToVO(AnalysisExecutionRecord record) {
        ExecutionVO vo = new ExecutionVO();
        vo.setExecId(record.getExecId());
        vo.setProjectId(record.getProjectId());
        vo.setType(Constants.EXEC_TYPE_ANALYSIS);
        vo.setStatus(record.getStatus());
        vo.setStartTime(IdGenerator.formatTime(record.getStartTime().getTime()));
        vo.setEndTime(record.getEndTime() != null ? IdGenerator.formatTime(record.getEndTime().getTime()) : null);
        vo.setLogFilePath(record.getLogFilePath());
        vo.setErrorMessage(record.getErrorMessage());
        if (record.getDuration() != null) {
            vo.setDuration(record.getDuration());
        }
        return vo;
    }

    /**
     * 转换为VO（调用链记录）
     */
    private ExecutionVO convertToVO(CallGraphExecutionRecord record) {
        ExecutionVO vo = new ExecutionVO();
        vo.setExecId(record.getExecId());
        vo.setProjectId(record.getProjectId());
        vo.setTemplateId(record.getTemplateId());
        vo.setType(Constants.EXEC_TYPE_CALLGRAPH);
        vo.setStatus(record.getStatus());
        vo.setStartTime(IdGenerator.formatTime(record.getStartTime().getTime()));
        vo.setEndTime(record.getEndTime() != null ? IdGenerator.formatTime(record.getEndTime().getTime()) : null);
        vo.setOutputDir(record.getOutputDir());
        vo.setLogFilePath(record.getLogFilePath());
        vo.setErrorMessage(record.getErrorMessage());
        if (record.getDuration() != null) {
            vo.setDuration(record.getDuration());
        }
        return vo;
    }

    /**
     * 转换为VO（堆栈记录）
     */
    private ExecutionVO convertToVO(FindStackExecutionRecord record) {
        ExecutionVO vo = new ExecutionVO();
        vo.setExecId(record.getExecId());
        vo.setProjectId(record.getProjectId());
        vo.setTemplateId(record.getTemplateId());
        vo.setType(Constants.EXEC_TYPE_FINDSTACK);
        vo.setStatus(record.getStatus());
        vo.setStartTime(IdGenerator.formatTime(record.getStartTime().getTime()));
        vo.setEndTime(record.getEndTime() != null ? IdGenerator.formatTime(record.getEndTime().getTime()) : null);
        vo.setOutputDir(record.getOutputDir());
        vo.setLogFilePath(record.getLogFilePath());
        vo.setErrorMessage(record.getErrorMessage());
        if (record.getDuration() != null) {
            vo.setDuration(record.getDuration());
        }
        return vo;
    }

    @Override
    public ExecutionVO executeFindStack(String projectId, String templateId) {
        projectService.assertProjectWritable(projectId);
        // 查找模板目录
        String templateDir = configService.findTemplateDir(templateId, projectId);
        if (templateDir == null) {
            throw new TemplateNotFoundException("模板不存在: " + templateId);
        }

        // 检查模板是否正在执行
        if (isTemplateExecuting(templateId)) {
            throw new ExecuteException("模板正在执行调用链生成，请稍后再试");
        }

        // 读取模板基本信息获取direction
        File templateInfoFile = new File(templateDir, Constants.TEMPLATE_INFO_FILE);
        if (!templateInfoFile.exists()) {
            throw new ConfigException("模板配置文件不存在");
        }

        String direction = readDirectionFromTemplateInfo(templateInfoFile);

        // 默认模板不支持通过页面执行
        if (isDefaultTemplate(templateInfoFile)) {
            throw new ExecuteException("默认模板不支持通过页面执行，请使用MCP工具执行");
        }

        // 检查项目是否正在执行
        if (isProjectExecuting(projectId)) {
            throw new ExecuteException("项目正在执行静态分析，请稍后再试");
        }

        // 检查项目是否有成功的执行记录
        AnalysisExecutionRecord latestSuccessRecord = executionRecordService.getLatestSuccessByProjectId(projectId);
        if (latestSuccessRecord == null) {
            throw new ExecuteException("当前项目没有成功的静态分析执行记录，请先执行静态分析");
        }

        String execId = IdGenerator.generateId();

        // 预先计算日志文件路径
        final String logFilePath = normalizePath(Constants.LOG_DIR + File.separator + projectId + File.separator + execId + ".log");

        // 设置模板执行标志（R4/F14：putIfAbsent 原子占位，避免并发重复执行）
        if (templateExecutingFlags.putIfAbsent(templateId, execId) != null) {
            throw new ExecuteException("模板正在执行，请稍后再试");
        }

        try {
            // 读取入口方法列表
            String entryMethods = readEntryMethods(templateDir, direction);
            // 读取关键字列表
            String keywords = readKeywords(templateDir, direction);

            // 检查关键字是否配置
            if (keywords == null || keywords.trim().isEmpty()) {
                throw new ExecuteException("未配置关键字，请先编辑模板配置关键字后再执行");
            }

            // 创建数据库执行记录
            FindStackExecutionRecord dbRecord = new FindStackExecutionRecord();
            dbRecord.setExecId(execId);
            dbRecord.setProjectId(projectId);
            dbRecord.setTemplateId(templateId);
            dbRecord.setDirection(direction);
            dbRecord.setEntryMethods(entryMethods);
            dbRecord.setKeywords(keywords);
            dbRecord.setStartTime(new Date());
            dbRecord.setStatus(Constants.EXEC_STATUS_RUNNING);
            dbRecord.setLogFilePath(logFilePath);
            templateExecutionRecordService.saveFindStackRecord(dbRecord);

            final Long dbRecordId = dbRecord.getId();

            // 异步执行生成调用链根据关键字生成堆栈
            executorService.submit(() -> {
                doExecuteFindStack(templateId, projectId, direction, execId, dbRecordId, logFilePath);
            });

            // 从数据库读取刚保存的记录构造返回VO
            ExecutionVO vo = new ExecutionVO();
            vo.setExecId(execId);
            vo.setProjectId(projectId);
            vo.setTemplateId(templateId);
            vo.setType(Constants.EXEC_TYPE_FINDSTACK);
            vo.setStatus(Constants.EXEC_STATUS_RUNNING);
            vo.setStartTime(IdGenerator.formatTime(dbRecord.getStartTime().getTime()));
            vo.setLogFilePath(logFilePath);
            return vo;
        } catch (Exception e) {
            // 发生异常时清除执行标志
            templateExecutingFlags.remove(templateId);
            throw e;
        }
    }

    /**
     * 读取关键字列表
     */
    private String readKeywords(String templateDir, String direction) {
        try {
            String configFileName = Constants.DIRECTION_4CALLER.equals(direction)
                    ? "_jacg_find_stack_keyword/find_stack_keyword_4er.properties"
                    : "_jacg_find_stack_keyword/find_stack_keyword_4ee.properties";
            String filePath = templateDir + File.separator + configFileName;
            String content = FileUtil.readFile(filePath);
            if (content != null) {
                // 过滤注释和空行
                StringBuilder sb = new StringBuilder();
                for (String line : content.split("\n")) {
                    line = line.trim();
                    if (!line.isEmpty() && !line.startsWith("#")) {
                        if (sb.length() > 0) {
                            sb.append("\n");
                        }
                        sb.append(line);
                    }
                }
                return sb.toString();
            }
        } catch (Exception e) {
            logger.warn("读取关键字列表失败", e);
        }
        return null;
    }

    /**
     * 实际执行根据关键字生成调用堆栈
     */
    private void doExecuteFindStack(String templateId, String projectId, String direction, String execId, Long dbRecordId, String logFilePath) {
        // 通过编程式配置创建动态日志Appender（日志文件按项目ID分目录）
        String logId = projectId + "_findstack_" + execId;
        ExecutionLoggerManager.createLogger(logId, logFilePath);
        long startTime = System.currentTimeMillis();

        try {
            String templateDir = configService.findTemplateDir(templateId, projectId);
            
            // 直接从模板目录的配置文件读取配置
            ConfigureWrapper wrapper = new ConfigureWrapper(false, templateDir);

            // 设置输出根目录
            String outputRootPath = configService.getOutputRootPath();
            wrapper.setMainConfig(ConfigKeyEnum.CKE_OUTPUT_ROOT_PATH, outputRootPath);

            // 根据调用链方向决定order4ee参数
            // order4ee: true-向上调用链(callee), false-向下调用链(caller)
            boolean order4ee = Constants.DIRECTION_4CALLEE.equals(direction);

            // 执行根据关键字生成调用堆栈
            FindCallStackTrace findCallStackTrace = new FindCallStackTrace(order4ee, wrapper);
            CallStackFileResult result = findCallStackTrace.find();
            boolean success = result.isSuccess();
            String outputDir = normalizePath(findCallStackTrace.getCallGraphOutputDirPath());

            // 计算执行耗时
            long duration = System.currentTimeMillis() - startTime;

            // 更新数据库状态
            // 将堆栈文件路径信息序列化为JSON保存
            String stackFilePathsJson = success && result.getStackFilePathList() != null && !result.getStackFilePathList().isEmpty()
                    ? JsonUtil.toJson(result.getStackFilePathList()) : null;
            String otherFormsStackDirPathsJson = success && result.getOtherFormsStackDirPathList() != null && !result.getOtherFormsStackDirPathList().isEmpty()
                    ? JsonUtil.toJson(result.getOtherFormsStackDirPathList()) : null;
            templateExecutionRecordService.updateFindStackStatus(
                    dbRecordId,
                    success ? Constants.EXEC_STATUS_COMPLETED : Constants.EXEC_STATUS_FAILED,
                    duration,
                    outputDir,
                    logFilePath,
                    success ? null : "生成调用链根据关键字生成堆栈失败",
                    stackFilePathsJson,
                    otherFormsStackDirPathsJson);

            logger.info("生成调用链根据关键字生成堆栈完成: templateId={}, execId={}, success={}, outputDir={}", templateId, execId, success, outputDir);

        } catch (Exception e) {
            logger.error("生成调用链根据关键字生成堆栈异常: templateId={}, execId={}", templateId, execId, e);
            long duration = System.currentTimeMillis() - startTime;

            // 更新数据库状态
            templateExecutionRecordService.updateFindStackStatus(
                    dbRecordId, Constants.EXEC_STATUS_FAILED, duration, null, logFilePath, e.getMessage(), null, null);
        } finally {
            // 移除日志Appender
            ExecutionLoggerManager.removeLogger(logId);
            
            // 删除模板执行标志
            templateExecutingFlags.remove(templateId);
        }
    }

    /**
     * 规范化路径，去除.、..等相对路径符号
     * 例如：D:\path\.\dir -> D:\path\dir
     * 
     * @param path 原始路径
     * @return 规范化后的路径，如果路径为空或处理失败则返回原路径
     */
    private String normalizePath(String path) {
        if (path == null || path.isEmpty()) {
            return path;
        }
        try {
            // 使用File.getCanonicalPath()规范化路径
            return new File(path).getCanonicalPath();
        } catch (Exception e) {
            logger.warn("路径规范化失败: {}, 错误: {}", path, e.getMessage());
            return path;
        }
    }

    /**
     * 检查模板是否为默认模板
     */
    private boolean isDefaultTemplate(File templateInfoFile) {
        try {
            TemplateInfoEntity infoEntity = JsonUtil.fromFile(templateInfoFile, TemplateInfoEntity.class);
            if (infoEntity != null && infoEntity.getDefaultTemplate() != null) {
                return infoEntity.getDefaultTemplate();
            }
        } catch (Exception e) {
            logger.warn("读取模板默认标记失败", e);
        }
        return false;
    }

    /**
     * 执行默认模板（供MCP工具调用，异步执行）
     * 根据项目ID和方向找到默认模板，使用传入的入口类/方法替换配置后执行
     *
     * @param projectId 项目ID
     * @param direction 调用链方向：4caller(向下), 4callee(向上)
     * @param entryMethods 入口类/方法列表
     * @param depthLimit 调用链深度限制（可选，仅当次执行生效；null 使用模板配置值）
     * @return 执行信息（包含执行ID）
     */
    @Override
    public ExecutionVO executeDefaultTemplate(String projectId, String direction, List<String> entryMethods,
                                              Integer depthLimit) {
        projectService.assertProjectWritable(projectId);
        // 检查项目是否存在
        String projectDir = configService.getProjectConfDir() + File.separator + projectId;
        if (!FileUtil.exists(projectDir)) {
            throw new ProjectNotFoundException("项目不存在: " + projectId);
        }

        // 检查项目是否正在执行
        if (isProjectExecuting(projectId)) {
            throw new ExecuteException("项目正在执行静态分析，请稍后再试");
        }

        // 检查项目是否有成功的执行记录
        AnalysisExecutionRecord latestSuccessRecord = executionRecordService.getLatestSuccessByProjectId(projectId);
        if (latestSuccessRecord == null) {
            throw new ExecuteException("当前项目没有成功的静态分析执行记录，请先执行静态分析");
        }

        // 查找默认模板目录
        String defaultTemplateDir = findDefaultTemplateDir(projectId, direction);
        if (defaultTemplateDir == null) {
            throw new ConfigException("当前项目不存在" + (Constants.DIRECTION_4CALLEE.equals(direction) ? "向上" : "向下") + "默认模板");
        }

        // 检查默认模板是否正在执行
        String defaultTemplateId = getDefaultTemplateId(projectId, direction);
        if (defaultTemplateId != null && isTemplateExecuting(defaultTemplateId)) {
            throw new ExecuteException("默认模板正在执行，请稍后再试");
        }

        // 检查入口方法列表
        if (entryMethods == null || entryMethods.isEmpty()) {
            throw new ConfigException("入口类/方法不能为空");
        }

        String execId = IdGenerator.generateId();

        // 预先计算日志文件路径
        final String logFilePath = normalizePath(Constants.LOG_DIR + File.separator + projectId + File.separator +
                "template_" + direction + "_" + defaultTemplateId + "_" + execId + ".log");

        // 设置模板执行标志（F14：putIfAbsent 原子占位，避免并发重复执行同一模板导致输出目录互相覆盖）
        if (defaultTemplateId != null && templateExecutingFlags.putIfAbsent(defaultTemplateId, execId) != null) {
            throw new ExecuteException("默认模板正在执行，请稍后再试");
        }

        try {
            // 创建数据库执行记录
            CallGraphExecutionRecord dbRecord = new CallGraphExecutionRecord();
            dbRecord.setExecId(execId);
            dbRecord.setProjectId(projectId);
            dbRecord.setTemplateId(defaultTemplateId);
            dbRecord.setDirection(direction);
            dbRecord.setEntryMethods(String.join("\n", entryMethods));
            dbRecord.setStartTime(new Date());
            dbRecord.setStatus(Constants.EXEC_STATUS_RUNNING);
            dbRecord.setLogFilePath(logFilePath);
            templateExecutionRecordService.saveCallGraphRecord(dbRecord);

            final Long dbRecordId = dbRecord.getId();
            final String finalDefaultTemplateId = defaultTemplateId;

            // 异步执行默认模板
            executorService.submit(() -> {
                doExecuteDefaultTemplate(defaultTemplateDir, projectId, direction, entryMethods, depthLimit, execId, dbRecordId, finalDefaultTemplateId, logFilePath);
            });

            // 从数据库读取刚保存的记录构造返回VO
            ExecutionVO vo = new ExecutionVO();
            vo.setExecId(execId);
            vo.setProjectId(projectId);
            vo.setTemplateId(defaultTemplateId);
            vo.setType(Constants.EXEC_TYPE_CALLGRAPH);
            vo.setStatus(Constants.EXEC_STATUS_RUNNING);
            vo.setStartTime(IdGenerator.formatTime(dbRecord.getStartTime().getTime()));
            vo.setLogFilePath(logFilePath);
            return vo;

        } catch (Exception e) {
            // 发生异常时清除执行标志
            if (defaultTemplateId != null) {
                templateExecutingFlags.remove(defaultTemplateId);
            }
            throw e;
        }
    }

    /**
     * 实际执行默认模板（异步执行）
     */
    private void doExecuteDefaultTemplate(String defaultTemplateDir, String projectId, String direction,
                                           List<String> entryMethods,
                                           Integer depthLimit,
                                           String execId,
                                           Long dbRecordId, String defaultTemplateId, String logFilePath) {
        // 通过编程式配置创建动态日志Appender（每次执行生成新文件）
        String logId = projectId + "_default_" + execId;
        ExecutionLoggerManager.createLogger(logId, logFilePath);
        long startTime = System.currentTimeMillis();

        try {
            // 从默认模板目录读取配置
            ConfigureWrapper wrapper = new ConfigureWrapper(false, defaultTemplateDir);

            // 设置输出根目录
            String outputRootPath = configService.getOutputRootPath();
            wrapper.setMainConfig(ConfigKeyEnum.CKE_OUTPUT_ROOT_PATH, outputRootPath);

            // 固定设置
            wrapper.setMainConfig(ConfigKeyEnum.CKE_CALL_GRAPH_WRITE_TO_FILE, "true");
            wrapper.setMainConfig(ConfigKeyEnum.CKE_CALL_GRAPH_RETURN_IN_MEMORY, "false");

            // 当次执行的深度限制覆盖（仅内存中的 ConfigureWrapper，不写回模板配置文件）
            if (depthLimit != null) {
                wrapper.setMainConfig(ConfigKeyEnum.CKE_GEN_CALL_GRAPH_DEPTH_LIMIT, String.valueOf(depthLimit));
            }

            // 替换入口类/方法配置
            com.adrninistrator.jacg.conf.enums.OtherConfigFileUseSetEnum entryPointsKey = Constants.DIRECTION_4CALLER.equals(direction)
                    ? com.adrninistrator.jacg.conf.enums.OtherConfigFileUseSetEnum.OCFUSE_METHOD_CLASS_4CALLER
                    : com.adrninistrator.jacg.conf.enums.OtherConfigFileUseSetEnum.OCFUSE_METHOD_CLASS_4CALLEE;
            wrapper.setOtherConfigSet(entryPointsKey, new java.util.LinkedHashSet<>(entryMethods));

            boolean success;
            String outputDir = null;
            Map<String, MethodCallGraphFilePathInfo> methodCallGraphFilePathMap = null;

            if (Constants.DIRECTION_4CALLER.equals(direction)) {
                RunnerGenAllGraph4Caller runner = new RunnerGenAllGraph4Caller(wrapper);
                success = runner.run();
                outputDir = normalizePath(runner.getCurrentOutputDirPath());
                methodCallGraphFilePathMap = runner.getMethodCallGraphFilePathMap();
            } else {
                RunnerGenAllGraph4Callee runner = new RunnerGenAllGraph4Callee(wrapper);
                success = runner.run();
                outputDir = normalizePath(runner.getCurrentOutputDirPath());
                methodCallGraphFilePathMap = runner.getMethodCallGraphFilePathMap();
            }

            // 计算执行耗时
            long duration = System.currentTimeMillis() - startTime;

            // 当执行失败时，从日志文件获取更具体的错误信息
            String specificError = null;
            if (!success) {
                specificError = readErrorFromLogFile(logFilePath);
            }
            String errorMessage = specificError != null ? "默认模板调用链生成失败: " + specificError : "默认模板调用链生成失败";

            // 将methodCallGraphFilePathMap保存到新表call_graph_file_info
            if (methodCallGraphFilePathMap != null && !methodCallGraphFilePathMap.isEmpty() && success) {
                saveCallGraphFileInfoList(dbRecordId, methodCallGraphFilePathMap);
            }

            // 更新数据库状态
            templateExecutionRecordService.updateCallGraphStatus(
                    dbRecordId,
                    success ? Constants.EXEC_STATUS_COMPLETED : Constants.EXEC_STATUS_FAILED,
                    duration,
                    outputDir,
                    logFilePath,
                    success ? null : errorMessage);

            logger.info("默认模板执行完成: projectId={}, direction={}, execId={}, success={}, outputDir={}", projectId, direction, execId, success, outputDir);

        } catch (Exception e) {
            logger.error("默认模板执行异常: projectId={}, direction={}, execId={}", projectId, direction, execId, e);
            long duration = System.currentTimeMillis() - startTime;

            // 更新数据库状态
            templateExecutionRecordService.updateCallGraphStatus(
                    dbRecordId, Constants.EXEC_STATUS_FAILED, duration, null, logFilePath, e.getMessage());
        } finally {
            // 移除日志Appender
            ExecutionLoggerManager.removeLogger(logId);

            // 删除模板执行标志
            if (defaultTemplateId != null) {
                templateExecutingFlags.remove(defaultTemplateId);
            }
        }
    }

    /**
     * 将方法调用链文件路径Map保存到call_graph_file_info表
     *
     * @param recordId 调用链执行记录ID
     * @param methodCallGraphFilePathMap 方法调用链文件路径Map
     */
    private void saveCallGraphFileInfoList(Long recordId, Map<String, MethodCallGraphFilePathInfo> methodCallGraphFilePathMap) {
        java.util.List<CallGraphFileInfo> fileInfoList = new java.util.ArrayList<>();
        for (Map.Entry<String, MethodCallGraphFilePathInfo> entry : methodCallGraphFilePathMap.entrySet()) {
            CallGraphFileInfo fileInfo = new CallGraphFileInfo();
            fileInfo.setRecordId(recordId);
            fileInfo.setEntryMethod(entry.getKey());
            fileInfo.setOrigText(entry.getValue().getOrigText());
            fileInfo.setFilePath(entry.getValue().getFilePath());
            fileInfoList.add(fileInfo);
        }
        templateExecutionRecordService.saveCallGraphFileInfoList(recordId, fileInfoList);
    }

    /**
     * 查找项目指定方向的默认模板ID
     *
     * @param projectId 项目ID
     * @param direction 调用链方向
     * @return 默认模板ID，不存在则返回null
     */
    public String getDefaultTemplateId(String projectId, String direction) {
        String templatesDir = configService.getProjectConfDir() + File.separator + projectId + File.separator + Constants.TEMPLATES_DIR;
        File templatesDirFile = new File(templatesDir);

        if (!templatesDirFile.exists() || !templatesDirFile.isDirectory()) {
            return null;
        }

        File[] templateDirs = templatesDirFile.listFiles(File::isDirectory);
        if (templateDirs == null) {
            return null;
        }

        for (File templateDir : templateDirs) {
            File templateInfoFile = new File(templateDir, Constants.TEMPLATE_INFO_FILE);
            if (templateInfoFile.exists()) {
                String content = FileUtil.readFile(templateInfoFile.getAbsolutePath());
                if (content != null) {
                    // 检查是否为默认模板
                    if (isDefaultTemplate(templateInfoFile)) {
                        // 检查方向是否匹配
                        String templateDirection = readDirectionFromTemplateInfo(templateInfoFile);
                        if (direction.equals(templateDirection)) {
                            return templateDir.getName();
                        }
                    }
                }
            }
        }
        return null;
    }

    /**
     * 查找项目指定方向的默认模板目录
     *
     * @param projectId 项目ID
     * @param direction 调用链方向
     * @return 默认模板目录路径，不存在则返回null
     */
    private String findDefaultTemplateDir(String projectId, String direction) {
        String defaultTemplateId = getDefaultTemplateId(projectId, direction);
        if (defaultTemplateId != null) {
            return configService.findTemplateDir(defaultTemplateId, projectId);
        }
        return null;
    }

    /**
     * 执行默认模板并根据关键字生成调用堆栈（供MCP工具调用，异步执行）
     * 根据项目ID和方向找到默认模板，使用传入的入口类/方法和关键字替换配置后执行
     *
     * @param projectId 项目ID
     * @param direction 调用链方向：4caller(向下), 4callee(向上)
     * @param entryMethods 入口类/方法列表
     * @param keywordList 生成调用堆栈的关键字列表
     * @param depthLimit 调用链深度限制（可选，仅当次执行生效；null 使用模板配置值）
     * @return 执行信息（包含执行ID）
     */
    @Override
    public ExecutionVO executeDefaultTemplateFindStack(String projectId, String direction, List<String> entryMethods,
                                                        List<String> keywordList, Integer depthLimit) {
        projectService.assertProjectWritable(projectId);
        // 检查项目是否存在
        String projectDir = configService.getProjectConfDir() + File.separator + projectId;
        if (!FileUtil.exists(projectDir)) {
            throw new ProjectNotFoundException("项目不存在: " + projectId);
        }

        // 检查项目是否正在执行
        if (isProjectExecuting(projectId)) {
            throw new ExecuteException("项目正在执行静态分析，请稍后再试");
        }

        // 检查项目是否有成功的执行记录
        AnalysisExecutionRecord latestSuccessRecord = executionRecordService.getLatestSuccessByProjectId(projectId);
        if (latestSuccessRecord == null) {
            throw new ExecuteException("当前项目没有成功的静态分析执行记录，请先执行静态分析");
        }

        // 查找默认模板目录
        String defaultTemplateDir = findDefaultTemplateDir(projectId, direction);
        if (defaultTemplateDir == null) {
            throw new ConfigException("当前项目不存在" + (Constants.DIRECTION_4CALLEE.equals(direction) ? "向上" : "向下") + "默认模板");
        }

        // 检查默认模板是否正在执行
        String defaultTemplateId = getDefaultTemplateId(projectId, direction);
        if (defaultTemplateId != null && isTemplateExecuting(defaultTemplateId)) {
            throw new ExecuteException("默认模板正在执行，请稍后再试");
        }

        // 检查入口方法列表
        if (entryMethods == null || entryMethods.isEmpty()) {
            throw new ConfigException("入口类/方法不能为空");
        }

        // 检查关键字列表
        if (keywordList == null || keywordList.isEmpty()) {
            throw new ConfigException("关键字列表不能为空");
        }

        String execId = IdGenerator.generateId();

        // 预先计算日志文件路径
        final String logFilePath = normalizePath(Constants.LOG_DIR + File.separator + projectId + File.separator +
                "findstack_" + direction + "_" + defaultTemplateId + "_" + execId + ".log");

        // 设置模板执行标志（F14：putIfAbsent 原子占位，避免并发重复执行同一模板导致输出目录互相覆盖）
        if (defaultTemplateId != null && templateExecutingFlags.putIfAbsent(defaultTemplateId, execId) != null) {
            throw new ExecuteException("默认模板正在执行，请稍后再试");
        }

        try {
            // 创建数据库执行记录
            FindStackExecutionRecord dbRecord = new FindStackExecutionRecord();
            dbRecord.setExecId(execId);
            dbRecord.setProjectId(projectId);
            dbRecord.setTemplateId(defaultTemplateId);
            dbRecord.setDirection(direction);
            dbRecord.setEntryMethods(String.join("\n", entryMethods));
            dbRecord.setKeywords(String.join("\n", keywordList));
            dbRecord.setStartTime(new Date());
            dbRecord.setStatus(Constants.EXEC_STATUS_RUNNING);
            dbRecord.setLogFilePath(logFilePath);
            templateExecutionRecordService.saveFindStackRecord(dbRecord);

            final Long dbRecordId = dbRecord.getId();
            final String finalDefaultTemplateId = defaultTemplateId;

            // 异步执行默认模板根据关键字生成调用堆栈
            executorService.submit(() -> {
                doExecuteDefaultTemplateFindStack(defaultTemplateDir, projectId, direction, entryMethods, keywordList,
                        depthLimit, execId, dbRecordId, finalDefaultTemplateId, logFilePath);
            });

            // 从数据库读取刚保存的记录构造返回VO
            ExecutionVO vo = new ExecutionVO();
            vo.setExecId(execId);
            vo.setProjectId(projectId);
            vo.setTemplateId(defaultTemplateId);
            vo.setType(Constants.EXEC_TYPE_FINDSTACK);
            vo.setStatus(Constants.EXEC_STATUS_RUNNING);
            vo.setStartTime(IdGenerator.formatTime(dbRecord.getStartTime().getTime()));
            vo.setLogFilePath(logFilePath);
            return vo;

        } catch (Exception e) {
            // 发生异常时清除执行标志
            if (defaultTemplateId != null) {
                templateExecutingFlags.remove(defaultTemplateId);
            }
            throw e;
        }
    }

    /**
     * 实际执行默认模板根据关键字生成调用堆栈（异步执行）
     */
    private void doExecuteDefaultTemplateFindStack(String defaultTemplateDir, String projectId, String direction,
                                                    List<String> entryMethods, List<String> keywordList,
                                                    Integer depthLimit,
                                                    String execId,
                                                    Long dbRecordId, String defaultTemplateId, String logFilePath) {
        // 通过编程式配置创建动态日志Appender（每次执行生成新文件）
        String logId = projectId + "_findstack_" + execId;
        ExecutionLoggerManager.createLogger(logId, logFilePath);
        long startTime = System.currentTimeMillis();

        try {
            // 从默认模板目录读取配置
            ConfigureWrapper wrapper = new ConfigureWrapper(false, defaultTemplateDir);

            // 设置输出根目录
            String outputRootPath = configService.getOutputRootPath();
            wrapper.setMainConfig(ConfigKeyEnum.CKE_OUTPUT_ROOT_PATH, outputRootPath);

            // 固定设置
            wrapper.setMainConfig(ConfigKeyEnum.CKE_CALL_GRAPH_WRITE_TO_FILE, "true");
            wrapper.setMainConfig(ConfigKeyEnum.CKE_CALL_GRAPH_RETURN_IN_MEMORY, "false");

            // 当次执行的深度限制覆盖（仅内存中的 ConfigureWrapper，不写回模板配置文件）
            if (depthLimit != null) {
                wrapper.setMainConfig(ConfigKeyEnum.CKE_GEN_CALL_GRAPH_DEPTH_LIMIT, String.valueOf(depthLimit));
            }

            // 替换入口类/方法配置
            com.adrninistrator.jacg.conf.enums.OtherConfigFileUseSetEnum entryPointsKey = Constants.DIRECTION_4CALLER.equals(direction)
                    ? com.adrninistrator.jacg.conf.enums.OtherConfigFileUseSetEnum.OCFUSE_METHOD_CLASS_4CALLER
                    : com.adrninistrator.jacg.conf.enums.OtherConfigFileUseSetEnum.OCFUSE_METHOD_CLASS_4CALLEE;
            wrapper.setOtherConfigSet(entryPointsKey, new java.util.LinkedHashSet<>(entryMethods));

            // 替换生成调用堆栈的关键字配置
            com.adrninistrator.jacg.conf.enums.OtherConfigFileUseListEnum keywordKey =
                    Constants.DIRECTION_4CALLER.equals(direction)
                            ? com.adrninistrator.jacg.conf.enums.OtherConfigFileUseListEnum.OCFULE_FIND_STACK_KEYWORD_4ER
                            : com.adrninistrator.jacg.conf.enums.OtherConfigFileUseListEnum.OCFULE_FIND_STACK_KEYWORD_4EE;
            wrapper.setOtherConfigList(keywordKey, keywordList);

            // 根据调用链方向决定order4ee参数
            boolean order4ee = Constants.DIRECTION_4CALLEE.equals(direction);

            // 执行根据关键字生成调用堆栈
            FindCallStackTrace findCallStackTrace = new FindCallStackTrace(order4ee, wrapper);
            CallStackFileResult result = findCallStackTrace.find();
            boolean success = result.isSuccess();
            String outputDir = normalizePath(findCallStackTrace.getCallGraphOutputDirPath());

            // 计算执行耗时
            long duration = System.currentTimeMillis() - startTime;

            // 当执行失败时，从日志文件获取更具体的错误信息
            String specificError = null;
            if (!success) {
                specificError = readErrorFromLogFile(logFilePath);
            }
            String errorMessage = specificError != null ? "默认模板根据关键字生成调用堆栈失败: " + specificError : "默认模板根据关键字生成调用堆栈失败";

            // 更新数据库状态
            // 将堆栈文件路径信息序列化为JSON保存
            String stackFilePathsJson = success && result.getStackFilePathList() != null && !result.getStackFilePathList().isEmpty()
                    ? JsonUtil.toJson(result.getStackFilePathList()) : null;
            String otherFormsStackDirPathsJson = success && result.getOtherFormsStackDirPathList() != null && !result.getOtherFormsStackDirPathList().isEmpty()
                    ? JsonUtil.toJson(result.getOtherFormsStackDirPathList()) : null;
            templateExecutionRecordService.updateFindStackStatus(
                    dbRecordId,
                    success ? Constants.EXEC_STATUS_COMPLETED : Constants.EXEC_STATUS_FAILED,
                    duration,
                    outputDir,
                    logFilePath,
                    success ? null : errorMessage,
                    stackFilePathsJson,
                    otherFormsStackDirPathsJson);

            logger.info("默认模板根据关键字生成调用堆栈完成: projectId={}, direction={}, execId={}, success={}, outputDir={}",
                    projectId, direction, execId, success, outputDir);

        } catch (Exception e) {
            logger.error("默认模板根据关键字生成调用堆栈异常: projectId={}, direction={}, execId={}", projectId, direction, execId, e);
            long duration = System.currentTimeMillis() - startTime;

            // 更新数据库状态
            templateExecutionRecordService.updateFindStackStatus(
                    dbRecordId, Constants.EXEC_STATUS_FAILED, duration, null, logFilePath, e.getMessage(), null, null);
        } finally {
            // 移除日志Appender
            ExecutionLoggerManager.removeLogger(logId);

            // 删除模板执行标志
            if (defaultTemplateId != null) {
                templateExecutingFlags.remove(defaultTemplateId);
            }
        }
    }

    /**
     * 从模板信息文件使用JSON方式读取direction
     */
    private String readDirectionFromTemplateInfo(File templateInfoFile) {
        try {
            TemplateInfoEntity infoEntity = JsonUtil.fromFile(templateInfoFile, TemplateInfoEntity.class);
            if (infoEntity != null && infoEntity.getDirection() != null) {
                return infoEntity.getDirection();
            }
        } catch (Exception e) {
            logger.warn("读取模板direction失败", e);
        }
        return Constants.DIRECTION_4CALLER;
    }

    /**
     * 从日志文件中读取错误信息
     * 当默认模板执行失败时，从日志文件中提取具体的ERROR信息，便于定位问题原因
     *
     * @param logFilePath 日志文件路径
     * @return 错误信息，无错误时返回null
     */
    private String readErrorFromLogFile(String logFilePath) {
        if (logFilePath == null) {
            return null;
        }
        File logFile = new File(logFilePath);
        if (!logFile.exists() || !logFile.isFile()) {
            return null;
        }
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(logFile), StandardCharsets.UTF_8))) {
            List<String> errorLines = new ArrayList<>();
            String line;
            while ((line = reader.readLine()) != null && errorLines.size() < 5) {
                String lowerLine = line.toLowerCase();
                for (String keyword : LOG_ERROR_KEYWORDS) {
                    if (lowerLine.contains(keyword)) {
                        errorLines.add(line.trim());
                        break;
                    }
                }
            }
            if (!errorLines.isEmpty()) {
                return String.join("; ", errorLines);
            }
            return null;
        } catch (Exception e) {
            logger.warn("读取日志文件失败: {}", logFilePath, e);
            return null;
        }
    }
}
