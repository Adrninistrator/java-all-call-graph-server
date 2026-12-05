/**
 * Java All Call Graph Server 前端应用 - 兼容性工具模块（2026-10-19）
 * 页面顶部两个按钮：
 * 1. 在Claude Code项目目录中配置MCP服务：写入 .mcp.json 与 .claude/settings.local.json
 * 2. 类/方法兼容性问题检测提示词模板：按级别生成可复制到AI Agent执行的提示词
 */

// ============================================================
// 一、在 Claude Code 项目目录中配置 MCP 服务
// ============================================================

function showAiAgentMcpConfigModal() {
    document.getElementById('modalTitle').textContent = 'AI Agent配置MCP服务';
    document.getElementById('modalHeaderActions').innerHTML = '';
    hideAllModalForms();
    document.getElementById('mcpConfigForm').classList.remove('hidden');
    switchMcpAgentTab('claude-code');
    document.getElementById('mcpProjectDir').value = localStorage.getItem('jacg_claude_project_dir') || '';
    document.getElementById('mcpConfigResult').textContent = '';
    const confirmBtn = document.getElementById('modalConfirm');
    confirmBtn.textContent = '确定';
    confirmBtn.onclick = applyMcpConfig;
    document.getElementById('modal').classList.remove('hidden');
}

/**
 * 切换 AI Agent 配置标签页（当前仅 Claude Code；后续扩展其他 AI Agent 时在此注册内容区）
 */
function switchMcpAgentTab(tabName) {
    const form = document.getElementById('mcpConfigForm');
    if (!form) {
        return;
    }
    form.querySelectorAll('.modal-tab').forEach(tab => {
        tab.classList.toggle('active', tab.getAttribute('data-agent-tab') === tabName);
    });
    form.querySelectorAll('.modal-tab-content').forEach(content => content.classList.remove('active'));
    const contentMap = { 'claude-code': 'mcpAgentTabClaudeCode' };
    const contentId = contentMap[tabName];
    if (contentId) {
        const contentElement = document.getElementById(contentId);
        if (contentElement) {
            contentElement.classList.add('active');
        }
    }
}

async function applyMcpConfig() {
    const projectDir = document.getElementById('mcpProjectDir').value.trim();
    if (!projectDir) {
        showToast('请输入 Claude Code 项目目录完整路径', 'warning');
        return;
    }
    localStorage.setItem('jacg_claude_project_dir', projectDir);
    try {
        const response = await fetch(`${API_BASE}/compat-tools/mcp-config/apply`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ projectDir: projectDir })
        });
        const result = await response.json();
        if (result.code === 200) {
            const data = result.data || {};
            document.getElementById('mcpConfigResult').textContent =
                (data.message || '配置完成')
                + '\n\n提示：重启 Claude Code 或在项目内执行 /mcp 查看；首次连接需要批准该 MCP Server。';
            showToast('MCP 服务配置完成', 'success');
        } else {
            if (!handleApiError(result)) {
                showToast('配置失败: ' + result.message, 'error');
            }
        }
    } catch (error) {
        console.error('配置 MCP 服务失败', error);
        showToast('配置失败: ' + error.message, 'error');
    }
}

// ============================================================
// 二、类/方法兼容性问题检测提示词模板
// ============================================================

function showCompatPromptModal() {
    document.getElementById('modalTitle').textContent = '类/方法兼容性问题检测提示词模板';
    document.getElementById('modalHeaderActions').innerHTML = '';
    hideAllModalForms();
    document.getElementById('compatPromptForm').classList.remove('hidden');
    document.querySelector('input[name="compatLevel"][value="class"]').checked = true;
    document.getElementById('compatDetectDirs').value = '';
    document.getElementById('compatScopeMode').value = 'auto';
    document.getElementById('compatScopeDirNames').value = '';
    document.getElementById('compatScopePackagePrefixes').value = '';
    document.getElementById('compatScopeJarNames').value = '';
    document.getElementById('compatScopeCustomDesc').value = '';
    document.getElementById('compatPackagePrefixes').value = '';
    document.getElementById('compatJdkDir').value = '';
    document.getElementById('compatJdkSelect').value = '';
    document.getElementById('compatOldApp').value = '';
    document.getElementById('compatSkipCompiledScope').value = '';
    document.getElementById('compatDeepDive').value = '';
    document.getElementById('compatProjectName').value = '';
    const confirmBtn = document.getElementById('modalConfirm');
    confirmBtn.textContent = '复制提示词';
    confirmBtn.onclick = copyCompatPrompt;
    onCompatLevelChange();
    loadJdkEnvDbInfo();
    loadCompatPromptTemplate();
    if ((currentServerMode || 'analysis').toLowerCase() !== 'compat') {
        showToast('当前为 analysis 模式，兼容性工具不可用；可先复制模板，切换到 compat 模式后执行', 'warning', 7000);
    }
    document.getElementById('modal').classList.remove('hidden');
}

let compatPromptTemplate = null;
let compatPromptTemplatePromise = null;

/**
 * 从后端读取提示词模板；页面只负责替换占位符，避免模板硬编码漂移。
 */
async function loadCompatPromptTemplate() {
    if (compatPromptTemplate) {
        refreshCompatPrompt();
        return;
    }
    if (compatPromptTemplatePromise) {
        return compatPromptTemplatePromise;
    }
    compatPromptTemplatePromise = fetch(`${API_BASE}/compat-tools/prompt-template`)
        .then(response => response.json())
        .then(result => {
            if (result.code === 200 && result.data && result.data.template) {
                compatPromptTemplate = result.data.template;
                refreshCompatPrompt();
            } else if (!handleApiError(result)) {
                showToast('提示词模板加载失败: ' + (result.message || '未知错误'), 'error');
            }
        })
        .catch(error => {
            console.error('加载提示词模板失败', error);
            showToast('提示词模板加载失败: ' + error.message, 'error');
        })
        .finally(() => {
            compatPromptTemplatePromise = null;
        });
    return compatPromptTemplatePromise;
}

function onCompatJdkSelectChange() {
    const select = document.getElementById('compatJdkSelect');
    if (select && select.value) {
        document.getElementById('compatJdkDir').value = select.value;
        refreshCompatPrompt();
    }
}

function onCompatLevelChange() {
    // JDK 目录输入框始终展示，且类级/方法级解析均为必填；
    // 为空时自动填入服务端记录的上次解析JDK（用户可修改）
    if (window.__jacgLastJdkDir && !document.getElementById('compatJdkDir').value.trim()) {
        document.getElementById('compatJdkDir').value = window.__jacgLastJdkDir;
    }
    refreshCompatPrompt();
}

/**
 * 读取服务端JDK环境库信息（上次解析JDK + 可用环境库数量）
 */
async function loadJdkEnvDbInfo() {
    const hint = document.getElementById('compatJdkHint');
    hint.textContent = '正在读取服务端JDK环境库信息...';
    try {
        const [lastResp, listResp] = await Promise.all([
            fetch(`${API_BASE}/compat-tools/jdk-env-db/last`),
            fetch(`${API_BASE}/compat-tools/jdk-env-db/list`)
        ]);
        const lastResult = await lastResp.json();
        const listResult = await listResp.json();
        const last = (lastResult.code === 200 ? lastResult.data : null) || {};
        const listData = (listResult.code === 200 ? listResult.data : null) || {};
        const rows = listData.rows || [];
        const compatCount = rows.filter(row => row.genMode === 'compat' && row.dbFileExists).length;
        window.__jacgLastJdkDir = last.jdkDir || '';
        const jdkSelect = document.getElementById('compatJdkSelect');
        if (jdkSelect) {
            const current = jdkSelect.value;
            jdkSelect.innerHTML = '<option value="">选择服务端已生成的 JDK 环境库（可选）</option>';
            const seenJdkDirs = new Set();
            rows.filter(row => row.genMode === 'compat' && row.dbFileExists).forEach(row => {
                if (!row.jdkDir || seenJdkDirs.has(row.jdkDir)) {
                    return;
                }
                seenJdkDirs.add(row.jdkDir);
                const option = document.createElement('option');
                option.value = row.jdkDir;
                option.textContent = (row.jdkVersion || '版本未知') + ' | ' + row.jdkDir;
                jdkSelect.appendChild(option);
            });
            jdkSelect.value = current && seenJdkDirs.has(current) ? current : '';
        }
        // 当前/最近一次环境库生成任务状态（running/failed/completed，来自 jdk_env_db_gen_record）
        let generationText = '';
        if (last.generationStatus === 'running') {
            generationText = '；环境库生成中（execId=' + (last.generationExecId || '未知')
                + '，开始 ' + (last.generationStartTime || '未知') + '）';
        } else if (last.generationStatus === 'failed') {
            generationText = '；上次环境库生成失败：' + (last.generationErrorMessage || '原因未知');
        }
        if (last.jmodProgramPath) {
            generationText += '；jmod程序：' + last.jmodProgramPath;
        }
        if (last.found) {
            const sourceText = last.source === 'db_record' ? '生成记录' : '缓存目录';
            let text = '上次解析JDK：' + (last.jdkVersion || '版本未知')
                + '（' + (last.lastSuccessTime || '时间未知') + '，来源：' + sourceText
                + (last.dbFileExists === false ? '，环境库文件已删除' : '') + '）';
            if (last.jdkDir) {
                text += '；目录：' + last.jdkDir;
            }
            text += '；服务端可用兼容模式环境库 ' + compatCount + ' 个' + generationText;
            hint.textContent = text;
        } else {
            hint.textContent = (last.message || '服务端暂无JDK环境库记录')
                + '；可用兼容模式环境库 ' + compatCount + ' 个' + generationText;
        }
        // JDK 目录为类级/方法级必填：读取到上次解析JDK且输入框为空时自动填入
        if (last.jdkDir && !document.getElementById('compatJdkDir').value.trim()) {
            document.getElementById('compatJdkDir').value = last.jdkDir;
            refreshCompatPrompt();
        }
        document.getElementById('compatFillLastJdkBtn').disabled = !last.jdkDir;
    } catch (error) {
        console.error('读取JDK环境库信息失败', error);
        hint.textContent = '读取服务端JDK环境库信息失败: ' + error.message + '（请手工输入JDK目录）';
    }
}

function fillLastJdk() {
    if (!window.__jacgLastJdkDir) {
        showToast('服务端未记录JDK目录（仅记录版本/环境库），请手工输入JDK目录', 'warning');
        return;
    }
    document.getElementById('compatJdkDir').value = window.__jacgLastJdkDir;
    refreshCompatPrompt();
}

function splitPromptLines(elementId) {
    return document.getElementById(elementId).value
        .split('\n').map(item => item.trim()).filter(item => item);
}

function refreshCompatPrompt() {
    const promptElement = document.getElementById('compatPromptText');
    if (promptElement) {
        promptElement.value = buildCompatPrompt();
    }
}

/**
 * 按当前表单与检测级别生成提示词
 */
function replacePromptToken(template, token, value) {
    return template.split(token).join(value == null ? '' : String(value));
}

/**
 * 按当前表单替换后端模板占位符。
 */
function buildCompatPrompt() {
    if (!compatPromptTemplate) {
        return '# 兼容性检测任务\n\n提示词模板加载中，请稍后重试。';
    }
    const levelElement = document.querySelector('input[name="compatLevel"]:checked');
    const methodLevel = levelElement && levelElement.value === 'method';
    const detectDirs = splitPromptLines('compatDetectDirs');
    const oldApps = splitPromptLines('compatOldApp');
    const organizationPrefixes = splitPromptLines('compatPackagePrefixes');
    const scopeMode = document.getElementById('compatScopeMode').value;
    const scopeDirNames = splitPromptLines('compatScopeDirNames');
    const scopePackagePrefixes = splitPromptLines('compatScopePackagePrefixes');
    const scopeJarNames = splitPromptLines('compatScopeJarNames');
    const scopeCustomDesc = document.getElementById('compatScopeCustomDesc').value.trim();
    const skipCompiledScope = document.getElementById('compatSkipCompiledScope').value.trim();
    const deepDive = document.getElementById('compatDeepDive').value;
    const jdkDirText = document.getElementById('compatJdkDir').value.trim();
    const jdkDirJsonValue = jdkDirText
        ? jdkDirText.replace(/\\/g, '\\\\').replace(/"/g, '\\"')
        : '<必填，请先填写JDK目录>';
    const projectName = document.getElementById('compatProjectName').value.trim();
    let defaultName = projectName;
    if (!defaultName && detectDirs.length > 0) {
        const segments = detectDirs[0].split(/[\\/]/).filter(segment => segment);
        defaultName = segments.length > 0 ? segments[segments.length - 1] : 'compat-project';
    }
    if (!defaultName) {
        defaultName = 'compat-project';
    }
    const levelText = methodLevel ? '方法级' : '类级';
    const levelScope = methodLevel ? 'class_and_method' : 'class';

    const scopeLines = [];
    if (scopeMode === 'auto') {
        scopeLines.push('使用内置结构识别（war 的 WEB-INF/classes、Spring Boot 的 BOOT-INF/classes、目录部署），不需要配置 project_class_scope.av。');
    } else if (scopeMode === 'dir') {
        scopeLines.push('按应用 jar 所在目录名判断：' + (scopeDirNames.length ? scopeDirNames.join('、') : '（未填写目录名，请补充）') + '。');
    } else if (scopeMode === 'package') {
        scopeLines.push('按项目类包名前缀判断：' + (scopePackagePrefixes.length ? scopePackagePrefixes.join('、') : '（未填写包名前缀，请补充）') + '。');
    } else if (scopeMode === 'jar') {
        scopeLines.push('按应用 jar 文件名判断：' + (scopeJarNames.length ? scopeJarNames.join('、') : '（未填写 jar 文件名，请补充）') + '。');
    } else if (scopeMode === 'mixed') {
        scopeLines.push('按以下方式综合判断：');
        if (scopeDirNames.length) {
            scopeLines.push('- 应用 jar 所在目录名：' + scopeDirNames.join('、'));
        }
        if (scopePackagePrefixes.length) {
            scopeLines.push('- 项目类包名前缀：' + scopePackagePrefixes.join('、'));
        }
        if (scopeJarNames.length) {
            scopeLines.push('- 应用 jar 文件名：' + scopeJarNames.join('、'));
        }
        if (!scopeDirNames.length && !scopePackagePrefixes.length && !scopeJarNames.length) {
            scopeLines.push('- （未填写具体规则，请补充，或改选其他方式）');
        }
    } else {
        scopeLines.push('由 AI 根据检测目录、构建形态和项目类引用自行判断，并在写入前说明判断依据。');
    }
    if (scopeCustomDesc) {
        scopeLines.push('补充说明：' + scopeCustomDesc);
    }

    const detectBlock = detectDirs.length
        ? detectDirs.map(item => '  - ' + item).join('\n')
        : '  - （未填写，请补充）';
    const oldBlock = oldApps.length
        ? oldApps.map(item => '  - ' + item).join('\n')
        : '  - 无（只查当前包）';
    const scopeBlock = scopeLines.map(item => '  - ' + item).join('\n');
    const skipBlock = skipCompiledScope
        ? '  - ' + skipCompiledScope
        : '  - 无（正常检查，不跳过）';
    const orgBlock = organizationPrefixes.length
        ? organizationPrefixes.map(item => '  - ' + item).join('\n')
        : '  - 无';
    const deepDiveBlock = deepDive ? '  - ' + deepDive : '  - 不做';
    const modeWarning = (currentServerMode || 'analysis').toLowerCase() !== 'compat'
        ? '> 注意：当前 jacg-server 运行在 analysis 模式，兼容性工具（compat_*）不可用；请先以 compat 模式启动后再执行。'
        : '';

    let prompt = compatPromptTemplate;
    prompt = replacePromptToken(prompt, '{{LEVEL_TEXT}}', levelText);
    prompt = replacePromptToken(prompt, '{{LEVEL_SCOPE}}', levelScope);
    prompt = replacePromptToken(prompt, '{{MODE_WARNING}}', modeWarning);
    prompt = replacePromptToken(prompt, '{{DETECT_DIRS_BLOCK}}', detectBlock);
    prompt = replacePromptToken(prompt, '{{OLD_APP_BLOCK}}', oldBlock);
    prompt = replacePromptToken(prompt, '{{JDK_DIR}}', jdkDirText || '未指定（必填，请填写JDK目录）');
    prompt = replacePromptToken(prompt, '{{JDK_DIR_JSON}}', jdkDirJsonValue);
    prompt = replacePromptToken(prompt, '{{PROJECT_NAME}}', defaultName);
    prompt = replacePromptToken(prompt, '{{PROJECT_SCOPE_BLOCK}}', scopeBlock);
    prompt = replacePromptToken(prompt, '{{SKIP_COMPILED_BLOCK}}', skipBlock);
    prompt = replacePromptToken(prompt, '{{ORG_PREFIX_BLOCK}}', orgBlock);
    prompt = replacePromptToken(prompt, '{{DEEP_DIVE_BLOCK}}', deepDiveBlock);
    return prompt;
}

/**
 * 复制提示词（navigator.clipboard 优先，失败时降级 execCommand）
 */
async function copyCompatPrompt() {
    if (!compatPromptTemplate) {
        showToast('提示词模板尚未加载完成，请稍后重试', 'warning');
        return;
    }
    // JDK目录为类级/方法级必填：为空时优先自动填入服务端记录的上次解析JDK；无记录则阻止复制
    const jdkInput = document.getElementById('compatJdkDir');
    if (!jdkInput.value.trim()) {
        if (window.__jacgLastJdkDir) {
            jdkInput.value = window.__jacgLastJdkDir;
            refreshCompatPrompt();
            showToast('已自动填入上次解析的JDK目录', 'info');
        } else {
            showToast('JDK目录为必填项（类级/方法级均必填），请填写后再复制提示词', 'warning', 7000);
            jdkInput.focus();
            return;
        }
    }
    const text = document.getElementById('compatPromptText').value;
    if (!text || !text.trim()) {
        showToast('提示词为空', 'warning');
        return;
    }
    let copied = false;
    try {
        if (navigator.clipboard && navigator.clipboard.writeText) {
            await navigator.clipboard.writeText(text);
            copied = true;
        }
    } catch (error) {
        copied = false;
    }
    if (!copied) {
        const textarea = document.createElement('textarea');
        textarea.value = text;
        textarea.style.position = 'fixed';
        textarea.style.left = '-9999px';
        document.body.appendChild(textarea);
        textarea.select();
        try {
            copied = document.execCommand('copy');
        } catch (error) {
            copied = false;
        }
        document.body.removeChild(textarea);
    }
    if (copied) {
        showToast('已复制，可在 AI Agent 中粘贴执行', 'success');
    } else {
        showToast('复制失败，请手动全选复制', 'error');
    }
}