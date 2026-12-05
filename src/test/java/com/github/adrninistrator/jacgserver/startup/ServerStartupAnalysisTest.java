package com.github.adrninistrator.jacgserver.startup;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * 真实启动 HTTP + MCP 服务的 analysis 模式测试（随机端口，非 MockMvc）。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"server.mode=analysis", "jacgserver.browser.open-on-startup=false"})
@ActiveProfiles("test")
public class ServerStartupAnalysisTest extends AbstractMcpStartupTest {

    @Override
    protected String expectedMode() {
        return "analysis";
    }

    @Override
    protected String expectedPresentTool() {
        return "execute_analysis";
    }

    @Override
    protected String expectedAbsentTool() {
        return "compat_gen_analysis_pack";
    }
}