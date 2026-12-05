package com.github.adrninistrator.jacgserver.config;

import com.github.adrninistrator.jacgserver.constant.Constants;
import com.github.adrninistrator.jacgserver.model.vo.ProjectVO;
import com.github.adrninistrator.jacgserver.service.ConfigService;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import com.github.adrninistrator.jacgserver.util.ProjectConfigBackfill;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.io.File;
import java.util.List;

/**
 * 服务启动时补齐全部项目及其模板目录的缺失配置键（2026-10-18）
 * <p>
 * 库（jacg/javacg2）升级后新增的配置参数若要求在配置文件中显式指定，存量项目的旧配置文件会缺失这些键，
 * 导致检查/分析/查询失败（如 {@code db.h2.compact}）。启动时统一从 classpath 模板补齐缺失键（默认值），
 * 用户已修改的既有参数不受影响。详见 {@link ProjectConfigBackfill}。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@Component
public class ProjectConfigBackfillRunner implements ApplicationRunner {

    private static final Logger logger = LoggerFactory.getLogger(ProjectConfigBackfillRunner.class);

    private final ConfigService configService;

    private final ProjectService projectService;

    private final ProjectConfigBackfill projectConfigBackfill;

    public ProjectConfigBackfillRunner(ConfigService configService, ProjectService projectService,
                                        ProjectConfigBackfill projectConfigBackfill) {
        this.configService = configService;
        this.projectService = projectService;
        this.projectConfigBackfill = projectConfigBackfill;
    }

    @Override
    public void run(ApplicationArguments args) {
        List<ProjectVO> projectList = projectService.listProjects();
        if (projectList == null || projectList.isEmpty()) {
            return;
        }
        int totalBackfill = 0;
        for (ProjectVO project : projectList) {
            String projectDir = configService.getProjectConfDir() + File.separator + project.getProjectId();
            if (!new File(projectDir).isDirectory()) {
                // 注册记录存在但目录缺失的残留项目，跳过（不影响其他项目）
                continue;
            }
            totalBackfill += projectConfigBackfill.backfillDir(projectDir);

            // 模板目录（创建时间早于库升级的模板同样可能缺键）
            File templatesDir = new File(projectDir, Constants.TEMPLATES_DIR);
            File[] templateDirs = templatesDir.listFiles(File::isDirectory);
            if (templateDirs != null) {
                for (File templateDir : templateDirs) {
                    totalBackfill += projectConfigBackfill.backfillDir(templateDir.getAbsolutePath());
                }
            }
        }
        if (totalBackfill > 0) {
            logger.info("启动时补齐项目配置缺失参数完成: 项目数={}, 补齐键总数={}", projectList.size(), totalBackfill);
        }
    }
}
