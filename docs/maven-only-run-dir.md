# Maven-only 运行目录构造说明

> **Maven Central 限制（重要）**
>
> 当前依赖版本 `java-all-call-graph-server:0.1.0` **不在 Maven Central**；`java-all-call-graph:4.2.0`、`java-callgraph2:4.2.0` 在 Central。
> Central 目前只有较老的 `java-callgraph2:4.1.0`、`java-all-call-graph:4.0.9`，没有 server artifact。
>
> 如果环境只能访问 Maven Central、不能访问 GitHub：
>
> 1. **推荐（不使用 fat jar）**：把 `java-all-call-graph-server` 源码复制到目标机；
>    server 的 `build.gradle` 依赖 `java-all-call-graph:4.2.0`，其传递依赖 `java-callgraph2:4.2.0`，两者都在 Central。
>    目标机执行 `gradlew bootRun -PserverMode=compat`，或执行 `gradlew thinDist` 生成 `build/thin`（lib + conf + start_thin 脚本）；
> 2. 或把需要的 artifact 发布到目标环境可访问的 Maven 仓库；
> 3. **不能**只靠 Maven Central 解析 server artifact；server 本身未发布到 Central，必须复制 server 源码或使用可访问的 Maven 仓库。


> 本文说明运行目录的构造方式；`build.gradle`、`.mcp.json`、`.claude/`、`data/`、`log/` 都在运行目录生成。
> 下文代码块是模板，**以实际运行目录下的 `build.gradle` 为准**；适用 jacg-server 0.1.0 / 最后核对 2026-12-03。

## 1. 前置条件

- JDK 8+
- Gradle（可用 `gradlew`）
- 能访问包含以下 artifact 的 Maven 仓库：
  - `com.github.adrninistrator:java-callgraph2:4.2.0`
  - `com.github.adrninistrator:java-all-call-graph:4.2.0`
  - `com.github.adrninistrator:java-all-call-graph-server:0.1.0`

先把 artifact 发布到该仓库（构建机执行，以下为 Gradle 示例）：

发布方式按各工程构建说明执行；目标仓库地址通过 `-PrepoUrl=...` 指定，不要依赖源码路径。

## 2. 创建目录

```text
D:\path\to\run-dir\
├─ build.gradle
├─ settings.gradle
├─ gradlew / gradlew.bat / gradle/wrapper
├─ compat_check_prompt.md # 用户提示词模板
├─ docs\                 # 本地执行说明/基线
│  ├─ compat_check_execution.md
│  ├─ local_baseline.md
│  └─ maven-only-run-dir.md
├─ .mcp.json             # Claude Code 项目级 MCP（本地）
├─ .claude\              # 本地权限/设置
└─ build\lib\            # gradlew copyLibs 生成，可选
```

`gradlew` 等 wrapper 可从工具包或 server 仓库复制：

```bash
RUN_DIR=/path/to/run-dir   # 改成实际目录
cp -r <server-repo>/gradlew <server-repo>/gradlew.bat <server-repo>/gradle "$RUN_DIR/"
```

## 3. `build.gradle`

```groovy
plugins { id 'java' }

group = 'com.github.adrninistrator'
version = '0.1.0'

java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
}

repositories {
    if (project.hasProperty('repoUrl')) {
        maven {
            url = project.repoUrl
            allowInsecureProtocol = true
            if (project.hasProperty('repoUser')) {
                credentials { username = project.repoUser; password = project.repoPass }
            }
        }
    }
    // 通过 -PrepoUrl 指定包含 server artifact 的 Maven 仓库
    mavenCentral()
}

configurations {
    jacgServerRuntime { canBeConsumed = false }
}

dependencies {
    jacgServerRuntime 'com.github.adrninistrator:java-all-call-graph-server:0.1.0'
}

configurations.all {
    exclude group: 'org.springframework.boot', module: 'spring-boot-starter-logging'
}

tasks.register('copyLibs', Copy) {
    group = 'application'
    description = '复制运行期依赖到 build/lib'
    from configurations.jacgServerRuntime
    into layout.buildDirectory.dir('lib')
}

tasks.register('runServer', JavaExec) {
    group = 'application'
    description = '启动 jacg-server（-Pmode=analysis|compat -Pheap=2g|6g -Pport=34567 -PoutputRoot=./data）'
    classpath = configurations.jacgServerRuntime
    mainClass = 'com.github.adrninistrator.jacgserver.JacgServerApplication'

    def mode = (project.findProperty('mode') ?: 'analysis').toString()
    def heap = (project.findProperty('heap') ?: (mode == 'compat' ? '6g' : '2g')).toString()
    def port = (project.findProperty('port') ?: '34567').toString()
    def outputRoot = (project.findProperty('outputRoot') ?: './data').toString()
    def confDir = project.hasProperty('conf') ? file(project.conf) : file('conf')

    def jvmArgsList = [
            '-Xms512m', "-Xmx${heap}",
            "-Dserver.mode=${mode}",
            "-Djacgserver.output.root.path=${outputRoot}",
            '-Djacgserver.browser.open-on-startup=false',
            '-Dfile.encoding=UTF-8'
    ]
    if (confDir.isDirectory()) {
        def appYml = new File(confDir, 'application.yml')
        def log4j = new File(confDir, 'log4j2.xml')
        if (appYml.isFile()) jvmArgsList.add("-Dspring.config.additional-location=${confDir.toURI()}")
        if (log4j.isFile()) jvmArgsList.add("-Dlog4j2.configurationFile=${log4j.absolutePath}")
    }
    jvmArgs = jvmArgsList
    args = ["--server.port=${port}"]
}
```

`settings.gradle`：

```groovy
rootProject.name = 'jacg-server-maven-only'
```

## 4. 复制文档

```bash
RUN_DIR=/path/to/run-dir   # 改成实际目录
mkdir -p "$RUN_DIR/docs"
cp docs/compat_check_prompt.md "$RUN_DIR/compat_check_prompt.md"
# 执行说明/基线由构建机提供（如 <source-dir>/run-dir/docs/...，运行时生成，不纳入版本管理）
# cp <source-dir>/run-dir/docs/compat_check_execution.md "$RUN_DIR/docs/"
# cp <source-dir>/run-dir/docs/local_baseline.md        "$RUN_DIR/docs/"
```

`run-dir` 目录本身不纳入版本管理。

## 5. Claude Code 项目级 MCP（本地）

`.mcp.json`：

```json
{
  "mcpServers": {
    "jacg-server": {
      "type": "sse",
      "url": "http://127.0.0.1:34567/mcp/sse"
    }
  }
}
```

`.claude/settings.local.json`（本机宽权限配置，不要提交）：

```json
{
  "permissions": {
    "allow": [
      "mcp__jacg-server__*",
      "Bash(*)",
      "Read",
      "Write",
      "Edit(**)",
      "Glob",
      "Grep"
    ]
  },
  "enabledMcpjsonServers": ["jacg-server"],
  "enableAllProjectMcpServers": true
}
```

## 6. 启动与验证

> **服务用 JDK 8+ 启动**；目标 JDK（如 21）只作为 `jdk.dir` 传入，不用来启动服务。
>
> 在 `RUN_DIR` 下执行 `gradlew runServer -Pmode=compat -Pheap=6g -Pport=34567 -PoutputRoot=./data`；
> 完整三平台/后台启动/停止命令见运行目录的 `docs/compat_check_execution.md` 第 2 节。
> 验证：`curl http://127.0.0.1:34567/api/v1/system/mode` 返回 `analysis` / `compat`；MCP SSE：`http://127.0.0.1:34567/mcp/sse`。

## 7. AI 使用

- 在 Claude Code 打开 `D:\path\to\run-dir`；
- 提示词只给业务输入（老/新应用、JDK、项目类规则、组织内包规则）；
- 技术执行细节在 `<run-dir>\docs\`；若 AI 不会自动读取，需提示词提示或配置 SessionStart hook。
- native MCP 工具不可用时（服务在会话启动后才起来），用同目录 `mcp_http.py` 调用。

> `.mcp.json`、`.claude/`、`data/`、`log/` 均为运行目录文件，不纳入版本管理。
