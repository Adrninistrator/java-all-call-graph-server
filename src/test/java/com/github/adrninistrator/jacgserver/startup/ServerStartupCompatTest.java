package com.github.adrninistrator.jacgserver.startup;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * 真实启动 HTTP + MCP 服务的 compat 模式测试（随机端口，非 MockMvc）。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"server.mode=compat", "jacgserver.browser.open-on-startup=false"})
@ActiveProfiles("test")
public class ServerStartupCompatTest extends AbstractMcpStartupTest {

    @Override
    protected String expectedMode() {
        return "compat";
    }

    @Override
    protected String expectedPresentTool() {
        return "compat_gen_analysis_pack";
    }

    @Override
    protected String expectedAbsentTool() {
        return "execute_analysis";
    }
}