/**
 * Java All Call Graph Server 前端应用 - 核心模块
 * 包含：全局变量、工具函数、Toast通知、错误处理、初始化
 */

// API 基础路径
const API_BASE = '/api/v1';

// 当前状态
let currentProject = null;
// 当前服务启动模式（analysis/compat），用于判断项目是否可写
let currentServerMode = 'analysis';
let currentTemplate = null;
let configDefinitions = null;          // 项目配置定义
let templateConfigDefinitions = null;  // 模板配置定义
let elFixedMenu = null;                // EL表达式固定菜单

// Toast 通知计数器
let toastCounter = 0;

/**
 * 显示 Toast 通知
 * @param {string} message - 通知消息
 * @param {string} type - 通知类型：'success', 'error', 'warning', 'info'
 * @param {number} duration - 显示时长（毫秒），默认5000
 */
function showToast(message, type = 'info', duration = 5000) {
    const container = document.getElementById('toastContainer');
    
    // 创建 Toast 元素
    const toast = document.createElement('div');
    toast.className = `toast toast-${type}`;
    toast.id = `toast-${++toastCounter}`;
    
    // 根据类型选择图标
    let icon = '';
    switch (type) {
        case 'success':
            icon = '✓';
            break;
        case 'error':
            icon = '✕';
            break;
        case 'warning':
            icon = '⚠';
            break;
        default:
            icon = 'ℹ';
    }
    
    toast.innerHTML = `
        <span class="toast-icon">${icon}</span>
        <span class="toast-message">${escapeHtml(message)}</span>
        <button class="toast-close" onclick="closeToast('${toast.id}')">&times;</button>
    `;
    
    container.appendChild(toast);
    
    // 触发动画
    setTimeout(() => toast.classList.add('toast-show'), 10);
    
    // 自动关闭
    setTimeout(() => closeToast(toast.id), duration);
}

/**
 * 关闭 Toast 通知
 * @param {string} toastId - Toast 元素ID
 */
function closeToast(toastId) {
    const toast = document.getElementById(toastId);
    if (toast) {
        toast.classList.remove('toast-show');
        toast.classList.add('toast-hide');
        setTimeout(() => toast.remove(), 300);
    }
}

/**
 * 处理API响应错误，检查是否为表达式配置检查错误
 * @param {object} result - API响应结果
 * @returns {boolean} - 是否已处理错误（true表示是表达式配置错误并已显示弹窗）
 */
function handleApiError(result) {
    if (result.code === 400 && result.data && result.data.elConfigEnumName) {
        // 表达式配置检查失败，显示详细错误弹窗
        showElConfigErrorModal(result.data);
        return true;
    }
    return false;
}

/**
 * 显示表达式配置检查错误弹窗（不自动消失）
 * @param {object} errorData - 错误详细数据
 */
function showElConfigErrorModal(errorData) {
    // 使用HTML中预定义的弹窗
    document.getElementById('elErrorConfigSource').textContent = errorData.configSource || '-';
    document.getElementById('elErrorConfigEnumName').textContent = errorData.elConfigEnumName || '-';
    document.getElementById('elErrorConfigFileName').textContent = errorData.configFileName || '-';
    document.getElementById('elErrorConfigDescription').textContent = errorData.configDescription || '-';
    document.getElementById('elErrorElText').textContent = errorData.elText || '-';
    document.getElementById('elErrorErrorMessage').textContent = errorData.errorMessage || '-';
    
    document.getElementById('elConfigErrorModal').classList.remove('hidden');
}

/**
 * 关闭表达式配置检查错误弹窗
 */
function closeElConfigErrorModal() {
    document.getElementById('elConfigErrorModal').classList.add('hidden');
}

/**
 * HTML转义
 * 引号使用 HTML 实体（&quot; / &#39;）转义，使其在文本内容与属性值（title="..."、data-*）上下文均正确，
 * 避免在双引号属性中因反斜杠非 HTML 转义符导致属性提前关闭（属性注入/XSS）。
 */
function escapeHtml(text) {
    if (text === null || text === undefined) {
        return '';
    }
    const div = document.createElement('div');
    div.textContent = String(text);
    return div.innerHTML.replace(/'/g, '&#39;').replace(/"/g, '&quot;');
}

/**
 * 格式化执行耗时为可读字符串
 */
function formatDuration(durationMs) {
    const seconds = Math.floor(durationMs / 1000);
    if (seconds < 60) {
        return seconds + '秒';
    }
    const minutes = Math.floor(seconds / 60);
    const remainingSeconds = seconds % 60;
    if (remainingSeconds === 0) {
        return minutes + '分钟';
    }
    return minutes + '分' + remainingSeconds + '秒';
}

/**
 * 格式化日期时间
 */
function formatDateTime(timestamp) {
    if (!timestamp) return '-';
    const date = new Date(timestamp);
    const year = date.getFullYear();
    const month = String(date.getMonth() + 1).padStart(2, '0');
    const day = String(date.getDate()).padStart(2, '0');
    const hours = String(date.getHours()).padStart(2, '0');
    const minutes = String(date.getMinutes()).padStart(2, '0');
    const seconds = String(date.getSeconds()).padStart(2, '0');
    return `${year}-${month}-${day} ${hours}:${minutes}:${seconds}`;
}

/**
 * 获取状态文本
 */
function getStatusText(status) {
    const statusMap = {
        'pending': '等待中',
        'running': '执行中',
        'completed': '已完成',
        'failed': '失败'
    };
    return statusMap[status] || status;
}

/**
 * 加载输出根目录
 */
async function loadServerMode() {
    try {
        const response = await fetch(`${API_BASE}/system/mode`);
        const result = await response.json();
        if (result.code === 200 && result.data) {
            const mode = result.data.mode || '-';
            currentServerMode = mode;
            const text = mode === 'compat' ? 'compat（兼容性分析）' : (mode === 'analysis' ? 'analysis（常规分析）' : mode);
            document.getElementById('serverMode').textContent = text;
            // 模式就绪后刷新项目列表（列表渲染依赖当前模式判断只读）
            if (typeof loadProjects === 'function') {
                loadProjects();
            }
        }
    } catch (error) {
        console.error('加载启动模式失败', error);
    }
}

/**
 * 打开全局参数页面（可编辑 + 只读）
 */
async function showGlobalParamsModal() {
    const modal = document.getElementById('globalParamsModal');
    const container = document.getElementById('globalParamsList');
    container.innerHTML = '<div class="text-muted">加载中...</div>';
    modal.classList.remove('hidden');
    try {
        const response = await fetch(`${API_BASE}/system/global-params`);
        const result = await response.json();
        if (result.code !== 200 || !result.data) {
            container.innerHTML = '<div class="text-muted">加载失败: ' + escapeHtml(result.message || '') + '</div>';
            return;
        }
        const params = result.data.params || [];
        container.innerHTML = '<table class="global-params-table"><thead><tr><th>参数</th><th>值</th><th>说明</th></tr></thead><tbody>' +
            params.map(p => {
                const key = escapeHtml(p.key);
                const value = escapeHtml(p.value == null ? '' : String(p.value));
                const valueCell = p.editable
                    ? `<input class="form-control" data-global-key="${key}" value="${value}">`
                    : `<code>${value || '-'}</code> <span class="text-muted">(只读)</span>`;
                return `<tr><td><code>${key}</code><div class="text-muted">${escapeHtml(p.label || '')}</div></td>` +
                    `<td>${valueCell}</td><td class="text-muted">${escapeHtml(p.description || '')}</td></tr>`;
            }).join('') + '</tbody></table>';
    } catch (error) {
        console.error('加载全局参数失败', error);
        container.innerHTML = '<div class="text-muted">加载失败: ' + escapeHtml(error.message) + '</div>';
    }
}

function closeGlobalParamsModal() {
    document.getElementById('globalParamsModal').classList.add('hidden');
}

async function saveGlobalParams() {
    const inputs = document.querySelectorAll('#globalParamsList input[data-global-key]');
    const params = {};
    inputs.forEach(input => {
        params[input.dataset.globalKey] = input.value.trim();
    });
    if (Object.keys(params).length === 0) {
        showToast('没有可编辑参数', 'info');
        return;
    }
    try {
        const response = await fetch(`${API_BASE}/system/global-params`, {
            method: 'POST',
            headers: {'Content-Type': 'application/json'},
            body: JSON.stringify(params)
        });
        const result = await response.json();
        if (result.code === 200) {
            closeGlobalParamsModal();
            showToast('全局参数已保存并生效', 'success');
        } else {
            showToast(result.message || '保存失败', 'error');
        }
    } catch (error) {
        console.error('保存全局参数失败', error);
        showToast('保存失败: ' + error.message, 'error');
    }
}

async function loadOutputRootPath() {
    try {
        const response = await fetch(`${API_BASE}/system/output-root-path`);
        const result = await response.json();
        if (result.code === 200) {
            document.getElementById('outputRootPath').textContent = result.data.outputRootPath;
        }
    } catch (error) {
        console.error('加载输出根目录失败', error);
    }
}

/**
 * 加载无主库查询索引状态（当前选中项目）
 */
/** 跨模式项目只读时，写操作按钮的提示文案 */
const READONLY_BUTTON_TIP = '跨模式项目只读，禁止写操作';

/**
 * 移除 disabled 按钮的外层提示包裹（如果存在）
 */
function unwrapDisabledTip(button) {
    const wrapper = button && button.parentElement;
    if (wrapper && wrapper.classList && wrapper.classList.contains('btn-disabled-tip')) {
        wrapper.parentNode.insertBefore(button, wrapper);
        wrapper.parentNode.removeChild(wrapper);
    }
}

/**
 * 禁用/启用按钮，并在禁用时提供可显示的悬浮提示。
 * 浏览器通常不展示 disabled 按钮自身的 title，因此用外层 span 承载 title，
 * 并让按钮 pointer-events:none，使鼠标事件落到外层 span 上。
 */
function setDisabledWithTip(button, disabled, tip) {
    if (!button) {
        return;
    }
    if (!disabled) {
        button.disabled = false;
        button.title = '';
        unwrapDisabledTip(button);
        return;
    }
    button.disabled = true;
    const message = tip || READONLY_BUTTON_TIP;
    button.title = message;
    // 隐藏的按钮不包裹，避免 flex gap 产生额外占位
    if (button.style.display === 'none') {
        return;
    }
    let wrapper = button.parentElement;
    if (!wrapper || !wrapper.classList || !wrapper.classList.contains('btn-disabled-tip')) {
        wrapper = document.createElement('span');
        wrapper.className = 'btn-disabled-tip';
        button.parentNode.insertBefore(wrapper, button);
        wrapper.appendChild(button);
    }
    wrapper.title = message;
}

/**
 * 项目是否在当前服务模式下可写（跨模式项目只读）
 */
function isProjectWritable(project) {
    if (!project) {
        return false;
    }
    const projectMode = (project.mode || 'analysis').toLowerCase();
    return projectMode === (currentServerMode || 'analysis').toLowerCase();
}

/**
 * 当前服务是否为 analysis 模式（模板/常规分析功能仅 analysis 模式可用）
 */
function isAnalysisMode() {
    return (currentServerMode || 'analysis').toLowerCase() === 'analysis';
}

/**
 * 释放服务内存缓存（无主库索引/H2 连接/表缓存），不删除磁盘结果
 */
async function releaseMemory() {
    const projectId = currentProject ? currentProject.projectId : '';
    const scope = projectId ? ('项目 ' + projectId) : '全部项目';
    if (!confirm('释放' + scope + ' 的内存缓存？不影响磁盘结果，后续查询会按需重建。')) {
        return;
    }
    try {
        const response = await fetch(`${API_BASE}/system/release-memory?projectId=${encodeURIComponent(projectId)}`, {
            method: 'POST'
        });
        const result = await response.json();
        if (result.code === 200 && result.data) {
            showToast(`已释放内存：约 ${result.data.releasedMb}MB（${result.data.scope}）`, 'success');
            loadNoDbStatus(projectId);
        } else {
            showToast('释放内存失败: ' + (result.message || ''), 'error');
        }
    } catch (error) {
        console.error('释放内存失败', error);
        showToast('释放内存失败', 'error');
    }
}

async function loadNoDbStatus(projectId) {
    const element = document.getElementById('nodbStatus');
    if (!element) {
        return;
    }
    if (!projectId) {
        element.textContent = '-';
        element.title = '';
        return;
    }
    try {
        const response = await fetch(`${API_BASE}/system/nodb-status?projectId=${encodeURIComponent(projectId)}`);
        const result = await response.json();
        if (result.code !== 200 || !result.data) {
            element.textContent = '-';
            return;
        }
        const data = result.data;
        if (!data.available) {
            element.textContent = data.checkRunning ? '检查中' : '不可用';
            element.title = data.checkRunning ? '兼容性检查执行中，检查完成后可查询' : '未执行无主库方法级检查（或解析产物已清理）';
            return;
        }
        const built = data.queryIndexBuilt ? '已构建' : (data.cached ? '已缓存' : '未构建');
        element.textContent = `${data.parseSizeMb}MB / ${built}${data.checkRunning ? ' / 检查中' : ''}`;
        element.title = `实例: ${data.instanceId}\n解析目录: ${data.parseDir}\n堆使用: ${data.heapUsedMb}/${data.heapMaxMb}MB`;
    } catch (error) {
        console.error('加载无主库索引状态失败', error);
        element.textContent = '获取失败';
    }
}

/**
 * 打开目录（内部方法，仅用于后台已验证的路径）
 * @param {string} directoryPath - 目录路径
 * @deprecated 请使用 openAppRootDirectory、openProjectLogDirectory、openExecutionOutputDirectory 等安全方法
 */
async function openDirectory(directoryPath) {
    try {
        const response = await fetch(`${API_BASE}/system/open-directory`, {
            method: 'POST',
            headers: {
                'Content-Type': 'application/json'
            },
            body: JSON.stringify({ directoryPath: directoryPath })
        });
        const result = await response.json();
        if (result.code === 200) {
            showToast('目录已打开', 'success');
        } else {
            showToast(result.message || '打开目录失败', 'error');
        }
    } catch (error) {
        console.error('打开目录失败', error);
        showToast('打开目录失败', 'error');
    }
}

/**
 * 打开应用根目录（安全方式，后端处理路径）
 */
async function openAppRootDirectory() {
    try {
        const response = await fetch(`${API_BASE}/system/open-app-directory`, {
            method: 'POST',
            headers: {
                'Content-Type': 'application/json'
            }
        });
        const result = await response.json();
        if (result.code === 200) {
            showToast('目录已打开', 'success');
        } else {
            showToast(result.message || '打开目录失败', 'error');
        }
    } catch (error) {
        console.error('打开应用根目录失败', error);
        showToast('打开应用根目录失败', 'error');
    }
}

/**
 * 打开当前项目的日志目录（安全方式，后端处理路径）
 */
async function openProjectLogDirectory() {
    if (!currentProject) {
        showToast('请先选择项目', 'warning');
        return;
    }
    
    try {
        const response = await fetch(`${API_BASE}/system/open-project-log-directory`, {
            method: 'POST',
            headers: {
                'Content-Type': 'application/json'
            },
            body: JSON.stringify({ projectId: currentProject.projectId })
        });
        const result = await response.json();
        if (result.code === 200) {
            showToast('目录已打开', 'success');
        } else {
            showToast(result.message || '打开目录失败', 'error');
        }
    } catch (error) {
        console.error('打开项目日志目录失败', error);
        showToast('打开项目日志目录失败', 'error');
    }
}

/**
 * 加载配置参数定义（项目配置和模板配置）
 */
async function loadConfigDefinitions() {
    try {
        // 并行加载项目配置定义和模板配置定义
        const [projectResponse, templateResponse] = await Promise.all([
            fetch(`${API_BASE}/config/definitions/project`),
            fetch(`${API_BASE}/config/definitions/template`)
        ]);
        
        const projectResult = await projectResponse.json();
        const templateResult = await templateResponse.json();
        
        if (projectResult.code === 200) {
            configDefinitions = projectResult.data;
        }
        if (templateResult.code === 200) {
            templateConfigDefinitions = templateResult.data;
        }
    } catch (error) {
        console.error('加载配置参数定义失败', error);
    }
}

// 页面加载完成后初始化
document.addEventListener('DOMContentLoaded', function() {
    loadServerMode();
    loadOutputRootPath();
    loadProjects();
    loadConfigDefinitions();
    loadElFixedMenu();
    initElContextMenu();
});