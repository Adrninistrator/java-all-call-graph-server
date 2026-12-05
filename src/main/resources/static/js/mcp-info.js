/**
 * MCP 服务信息页面脚本
 *
 * 展示 MCP 访问协议与访问地址（/api/v1/system/mcp-address），
 * 以及全部 MCP 工具的名称、中文描述、详细描述与参数描述（/api/v1/system/mcp-tools）。
 * 选择某个工具后在右侧展示详情。
 */
'use strict';

const MCP_API_BASE = '/api/v1/system';

// 全部工具数据（来自后端接口）
let mcpTools = [];
// 当前选中的工具名称
let selectedToolName = null;
// 当前激活的TAB页：address（访问协议与地址）/ tools（MCP 工具列表）
let currentTab = 'address';

/**
 * 切换TAB页
 *
 * @param tabName address：访问协议与地址；tools：MCP 工具列表
 */
function switchTab(tabName) {
    if (tabName === currentTab) {
        return;
    }
    currentTab = tabName;
    document.getElementById('tabAddress').classList.toggle('active', tabName === 'address');
    document.getElementById('tabTools').classList.toggle('active', tabName === 'tools');
    document.getElementById('tabContentAddress').classList.toggle('active', tabName === 'address');
    document.getElementById('tabContentTools').classList.toggle('active', tabName === 'tools');
}

/**
 * 页面加载完成后初始化
 */
document.addEventListener('DOMContentLoaded', function () {
    loadMcpAddressInfo();
    loadMcpTools();
});

/**
 * 加载MCP访问协议与地址信息
 */
async function loadMcpAddressInfo() {
    let addressInfo = null;
    try {
        const response = await fetch(`${MCP_API_BASE}/mcp-address`);
        const result = await response.json();
        if (result.code === 200) {
            addressInfo = result.data;
        }
    } catch (error) {
        console.error('加载MCP地址信息失败，回退用页面地址计算', error);
    }
    if (!addressInfo) {
        // 回退：基于当前页面访问地址计算
        addressInfo = {
            mcpSseUrl: window.location.origin + window.location.pathname.replace(/\/[^/]*$/, '') + '/mcp/sse',
            protocolVersion: '-',
            serverName: 'java-all-call-graph-server',
            serverVersion: '-'
        };
    }
    setText('protocolVersion', addressInfo.protocolVersion || '-');
    setText('serverName', addressInfo.serverName || '-');
    setText('serverVersion', addressInfo.serverVersion || '-');
    setText('serverInfo', (addressInfo.serverName || '-') + ' v' + (addressInfo.serverVersion || '-')
        + (addressInfo.mode ? ' · mode=' + addressInfo.mode : ''));
    // 页面仅展示统一访问地址（同时支持 HTTP+SSE 的 GET 与 Streamable HTTP 的 POST，
    // 消息端点由客户端经 endpoint 事件自动获取，无需展示）
    setText('mcpSseUrl', addressInfo.mcpSseUrl || '-');
}

/**
 * 加载全部MCP工具定义
 */
async function loadMcpTools() {
    try {
        const response = await fetch(`${MCP_API_BASE}/mcp-tools`);
        const result = await response.json();
        if (result.code === 200 && result.data && Array.isArray(result.data.tools)) {
            mcpTools = result.data.tools;
            setText('toolCount', '（共 ' + mcpTools.length + ' 个）');
        } else {
            mcpTools = [];
        }
    } catch (error) {
        console.error('加载MCP工具列表失败', error);
        mcpTools = [];
    }
    if (mcpTools.length === 0) {
        setText('toolCount', '（0 个）');
        const listElement = document.getElementById('toolList');
        if (listElement) {
            listElement.innerHTML = '<div class="mcp-list-empty">MCP 工具列表加载失败，请刷新页面重试</div>';
        }
        return;
    }
    renderToolList();
    // 不默认选中工具：列表初始仅展示工具名称与描述简述，选择后才展示详细描述与参数
}

/**
 * 渲染工具列表（应用搜索关键字过滤）
 */
function renderToolList() {
    const listElement = document.getElementById('toolList');
    if (!listElement) {
        return;
    }
    const searchInput = document.getElementById('toolSearchInput');
    const keyword = searchInput ? searchInput.value.trim().toLowerCase() : '';
    const filteredTools = keyword
        ? mcpTools.filter(tool =>
            (tool.name || '').toLowerCase().indexOf(keyword) >= 0
            || (tool.desc || '').toLowerCase().indexOf(keyword) >= 0)
        : mcpTools;

    if (filteredTools.length === 0) {
        listElement.innerHTML = '<div class="mcp-list-empty">没有匹配的工具</div>';
        return;
    }
    let html = '';
    for (const tool of filteredTools) {
        const selected = tool.name === selectedToolName ? ' selected' : '';
        // 列表展示描述简述（briefDesc，后端从中文描述提取），不展示完整描述
        const briefDesc = tool.briefDesc || tool.desc || '';
        html += '<div class="mcp-tool-item' + selected + '" onclick="selectTool(\'' + escapeJs(tool.name) + '\')">'
            + '<div class="mcp-tool-item-name">' + escapeHtml(tool.name) + '</div>'
            + '<div class="mcp-tool-item-desc">' + escapeHtml(briefDesc) + '</div>'
            + '</div>';
    }
    listElement.innerHTML = html;
}

/**
 * 选择工具并展示详情
 */
function selectTool(toolName) {
    selectedToolName = toolName;
    renderToolList();
    const detailElement = document.getElementById('toolDetail');
    if (!detailElement) {
        return;
    }
    const tool = mcpTools.find(item => item.name === toolName);
    if (!tool) {
        detailElement.innerHTML = '<div class="mcp-detail-empty">未找到工具: ' + escapeHtml(toolName) + '</div>';
        return;
    }

    let html = '<div class="mcp-detail-header">'
        + '<h3>' + escapeHtml(tool.name) + '</h3>'
        + (tool.category ? '<span class="mcp-detail-category">' + escapeHtml(tool.category) + '</span>' : '')
        + '</div>'
        + '<div class="mcp-detail-section">'
        + '<div class="mcp-detail-section-title">工具描述</div>'
        + '<div class="mcp-detail-description">' + escapeHtml(tool.description || tool.desc || '') + '</div>'
        + '</div>';

    const parameters = Array.isArray(tool.parameters) ? tool.parameters : [];
    if (parameters.length === 0) {
        html += '<div class="mcp-detail-section">'
            + '<div class="mcp-detail-section-title">参数</div>'
            + '<div class="mcp-detail-empty">该工具没有参数</div>'
            + '</div>';
    } else {
        html += '<div class="mcp-detail-section">'
            + '<div class="mcp-detail-section-title">参数（共 ' + parameters.length + ' 个）</div>'
            + '<table class="mcp-param-table"><thead><tr>'
            + '<th>参数名</th><th>类型</th><th>必填</th><th>描述</th>'
            + '</tr></thead><tbody>';
        for (const param of parameters) {
            const typeText = param.type === 'array' && param.itemType
                ? 'array&lt;' + escapeHtml(param.itemType) + '&gt;'
                : escapeHtml(param.type || '-');
            html += '<tr>'
                + '<td class="mcp-param-name">' + escapeHtml(param.name) + '</td>'
                + '<td>' + typeText + '</td>'
                + '<td>' + (param.required ? '<span class="mcp-required">必填</span>' : '可选') + '</td>'
                + '<td>' + escapeHtml(param.description || '') + '</td>'
                + '</tr>';
        }
        html += '</tbody></table></div>';
    }
    detailElement.innerHTML = html;
}

/**
 * 复制指定元素文本到剪贴板
 */
async function copyText(elementId) {
    const element = document.getElementById(elementId);
    const text = element ? element.textContent.trim() : '';
    if (!text || text === '-') {
        return;
    }
    try {
        if (navigator.clipboard && navigator.clipboard.writeText) {
            await navigator.clipboard.writeText(text);
        } else {
            // 旧浏览器回退方式
            const textarea = document.createElement('textarea');
            textarea.value = text;
            textarea.style.position = 'fixed';
            textarea.style.opacity = '0';
            document.body.appendChild(textarea);
            textarea.select();
            document.execCommand('copy');
            document.body.removeChild(textarea);
        }
        const originalText = element.textContent;
        element.classList.add('copied');
        element.textContent = '已复制';
        setTimeout(function () {
            element.textContent = originalText;
            element.classList.remove('copied');
        }, 1200);
    } catch (error) {
        console.error('复制失败', error);
    }
}

// 设置元素文本（元素不存在时忽略）
function setText(elementId, text) {
    const element = document.getElementById(elementId);
    if (element) {
        element.textContent = text;
    }
}

// HTML转义
function escapeHtml(text) {
    if (text === null || text === undefined) {
        return '';
    }
    return String(text)
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#39;');
}

// JS字符串转义（用于内联onclick）
function escapeJs(text) {
    if (text === null || text === undefined) {
        return '';
    }
    return String(text)
        .replace(/\\/g, '\\\\')
        .replace(/'/g, "\\'")
        .replace(/"/g, '\\"');
}
