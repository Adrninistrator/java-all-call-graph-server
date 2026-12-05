# 无源码、无 fat jar，用 Gradle 启动 jacg-server

> 适用：目标环境有 Gradle、能访问 Maven Central，不能访问 GitHub/源码；可以接收 **server thin jar + POM**（二进制）。
>
> 如果连 server thin jar/POM 也不能提供，只靠 Maven Central 无法启动：`java-all-call-graph-server` 不在 Central。

## 1. 前提

目标环境需要：

- JDK 8+；
- Gradle（或自带 wrapper，但 Gradle 发行包需可获取）；
- Maven Central；
- 一个可访问的 Maven 仓库，里面至少有：
  - `com.github.adrninistrator:java-all-call-graph-server:<version>` 的 **thin jar + POM**；
  - 或把 server thin jar/POM 放到一个目录，用 `maven { url = uri(...) }` 指向。

server 的 POM 必须声明依赖，不能是“fat jar + 空 POM”。  
`java-all-call-graph:4.2.0`、`java-callgraph2:4.2.0` 已在 Central，可由 Gradle 下载。

## 2. 生成 server thin artifact

在能拿到源码/构建环境的地方执行：

在能拿到源码/构建环境，把 server thin jar/POM 发布到目标环境可访问的 Maven 仓库。

当前 `publish.gradle` 为 thin jar + POM，不发布 fat jar；`server` publication 会带上 sources/javadoc 与依赖声明。

然后在 Maven 仓库目录确认存在（示例）：

```text
<maven-repo>/com/github/adrninistrator/java-all-call-graph-server/<version>/
  java-all-call-graph-server-<version>.jar
  java-all-call-graph-server-<version>.pom
```

把该目录复制到目标环境，或用内网 Maven 仓库发布。

## 3. 目标环境 Gradle 脚本

新建 `build.gradle`：

```groovy
plugins {
    id 'java'
}

repositories {
    mavenCentral()
    // 如果 server thin jar/POM 不在 Central，指向可访问的 Maven 仓库
    maven { url = uri('file:/path/to/maven-repo') }
    // 或：
    // maven { url = uri('https://nexus.example.com/repository/maven-public/') }
}

configurations {
    serverRuntime
}

dependencies {
    serverRuntime 'com.github.adrninistrator:java-all-call-graph-server:<version>'
}

tasks.register('runServer', JavaExec) {
    group = 'application'
    description = '启动 jacg-server'
    classpath = configurations.serverRuntime
    mainClass = 'com.github.adrninistrator.jacgserver.JacgServerApplication'
    jvmArgs(
            '-Dserver.mode=compat',
            '-Djacgserver.output.root.path=./data',
            '-Djacgserver.browser.open-on-startup=false',
            '-Dfile.encoding=UTF-8',
            '-Xms512m',
            '-Xmx6g'
    )
    args '--server.port=34567'
}
```

启动：

```bash
gradle runServer
```

analysis 模式把 `-Dserver.mode=compat` 改为 `analysis`，堆可降到 2g。

## 4. 成功后验证

```bash
curl http://127.0.0.1:34567/api/v1/system/mode
```

返回 `analysis` 或 `compat` 即正常。MCP 地址：

```text
http://127.0.0.1:34567/mcp/sse
```

## 5. 为什么不能只靠 Central

- Central 有 `java-all-call-graph:4.2.0`、`java-callgraph2:4.2.0`；
- Central **没有** `java-all-call-graph-server` 的任何版本；
- 没有 server thin jar/POM，Gradle 只能下载依赖，不能生成 server 主类。

所以只有三种可行路径：

1. **把 server thin artifact 发布到 Central** → 目标只用 `mavenCentral()`；
2. **server thin artifact 放到可访问的 Maven 仓库** → 目标 Gradle 加一个 `maven { url ... }`；
3. **提供 thin 二进制目录（jar + lib）** → 不一定需要 Gradle 解析，但不是 fat jar。

不能提供 server 二进制、又不能访问源码时，无法启动当前 server。