import { createContext, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'

export type Lang = 'zh' | 'en'

interface LanguageContextValue {
  lang: Lang
  setLang: (lang: Lang) => void
  toggle: () => void
  t: (key: string, vars?: Record<string, string | number>) => string
}

const LanguageContext = createContext<LanguageContextValue | null>(null)

const zh: Record<string, string> = {
  // Shell and navigation
  'Tenant operations': '租户运营',
  'Overview': '概览',
  'Portfolio': '组合视图',
  'Manage': '管理',
  'Tenants': '租户',
  'Users': '用户',
  'Administrators': '管理员',
  'Invitations': '邀请',
  'Resources': '资源',
  'Licensing': '许可证',
  'Domains': '域名',
  'Applications': '应用',
  'Insights': '洞察',
  'Reports': '报告',
  'Operations': '运维',
  'Settings': '设置',
  'Production': '生产环境',
  'Platform Owner': '平台所有者',
  'Search everything': '搜索全部',
  'Create': '新建',
  'Search tenants...': '搜索租户...',
  'Manage all tenants': '管理所有租户',
  'Notifications': '通知',
  'View notification center': '查看通知中心',
  'All read': '全部已读',
  'Mark all read': '全部标为已读',
  'No active notifications.': '暂无未处理通知。',
  'Reveal secret': '显示密钥',
  'Reveal stored client secret': '显示已保存的客户端密钥',
  'Stored client secret': '已保存的客户端密钥',
  'Current password': '当前密码',
  'Secret revealed': '密钥已显示',
  'Reveal failed': '显示密钥失败',
  'Secret copied': '密钥已复制',
  'Copy secret': '复制密钥',
  'Re-enter your current platform administrator password to reveal the client secret stored in `ta_office_info`. This action is audited.': '重新输入当前平台管理员密码以显示保存在 `ta_office_info` 中的客户端密钥。此操作会写入审计日志。',
  'Reveal the stored tenant client secret': '显示已保存的租户客户端密钥',
  'No stored client secret': '未保存客户端密钥',
  'Search pages, tenants, users...': '搜索页面、租户、用户...',
  'Page': '页面',
  'Tenant': '租户',
  'to open': '打开',
  'to navigate': '导航',
  'to select': '选择',
  'Collapse sidebar': '收起侧边栏',
  'Open menu': '打开菜单',
  'Close menu': '关闭菜单',
  'Toggle theme': '切换主题',
  'Switch language': '切换语言',
  'Help': '帮助',
  'Account menu': '账户菜单',
  'Close panel': '关闭面板',
  'Close dialog': '关闭对话框',
  'Dismiss': '关闭',
  'Connecting to backend…': '正在连接后端…',
  'Sign in to O365 Admin': '登录 O365 Admin',
  'Manage tenants, users, licenses, and domains from one console.': '在一个控制台中管理租户、用户、许可证和域名。',
  'Username': '用户名',
  'Password': '密码',
  'Sign in': '登录',
  'Signing in…': '登录中…',
  'Invalid username or password.': '用户名或密码错误。',
  'Unable to sign in. Is the backend running?': '无法登录，请确认后端服务已启动。',
  'Create administrator': '创建管理员',
  'First-time setup': '首次初始化',
  'Create the first platform administrator for this installation.': '为本次安装创建第一个平台管理员。',
  'Confirm password': '确认密码',
  'Passwords do not match.': '两次输入的密码不一致。',
  'Creating…': '创建中…',
  'Too many attempts. Try again later.': '尝试次数过多，请稍后再试。',
  'That username is already taken.': '该用户名已被占用。',
  'First-time setup is not available on this server.': '此服务器未开放首次初始化。',
  'Invitation required': '需要邀请码',
  'Open the invitation link you received to create your account.': '请打开收到的邀请链接创建账号。',
  'Back to sign in': '返回登录',
  'Checking invitation…': '正在检查邀请码…',
  'Invitation unavailable': '邀请码不可用',
  'Create your account': '创建账号',
  'Complete the invitation to create your Microsoft 365 account.': '完成邀请流程以创建 Microsoft 365 账号。',
  'Email prefix': '邮箱前缀',
  'Create account': '创建账号',
  'Creating account…': '正在创建账号…',
  'Your account is ready. Use your new credentials to sign in.': '账号已就绪，请使用新凭据登录。',
  'Go to sign in': '前往登录',
  'Unable to check this invitation.': '无法检查此邀请码。',
  'Unable to create the account.': '无法创建账号。',
  'Live backend': '实时后端',
  'Backend API': '后端 API',
  'Snapshot data': '快照数据',
  'Users in this demo are read from ta_user_snapshot. Create, enable/disable, and delete update that table; they do not call Microsoft Graph yet.': '此 Demo 的用户来自 ta_user_snapshot。创建、启用/禁用和删除只会更新该表，暂未调用 Microsoft Graph。',
  'Demo data': '演示数据',
  'Backend session': '后端会话',
  'Demo session': '演示会话',
  'Sign out': '退出登录',
  'No high-risk tenants. All health scores are above 85.': '没有高风险租户，所有健康度均高于 85。',
  'No tenants connected yet': '尚未连接租户',
  'Not synced': '未同步',
  'Secret unknown': '密钥到期时间未知',
  'No secret': '未配置密钥',
  'Unknown — Application.Read.All may be missing': '未知 — 可能缺少 Application.Read.All 权限',
  'No client secret configured': '未配置客户端密钥',
  'Run sync to collect metrics': '运行同步以采集指标',
  'Tenant not synced yet': '租户尚未同步',
  'Run a Graph sync to collect users, administrators, licenses, domains and secret expiry. Until then, zero values and “No admin” are not real findings.': '运行 Graph 同步以采集用户、管理员、许可证、域名和密钥到期时间。同步前显示的 0 和“无管理员”并不代表真实情况。',
  'Health factors will appear after the first Graph sync.': '首次 Graph 同步后将显示健康因子。',
  'Run a sync to generate recommendations.': '运行同步后生成建议。',
  'Sync now': '立即同步',
  'Add your first Microsoft 365 tenant, validate its app credentials, and sync health metrics to unlock the dashboard.': '添加第一个 Microsoft 365 租户，验证应用凭据并同步健康指标后即可使用仪表盘。',
  'No active alerts for the current tenants.': '当前租户没有未处理告警。',
  'Audit logging is not connected in this build.': '当前版本尚未接入审计日志。',
  'Trend history is not collected yet. Run tenant sync to populate current metrics; daily snapshots are required for trends.': '尚未采集趋势历史。运行租户同步可填充当前指标；趋势图需要每日快照。',
  'User trend history is not collected yet.': '尚未采集用户趋势历史。',
  'OneDrive capacity requires a Graph usage report.': 'OneDrive 容量需要 Graph 使用报告。',
  'Exchange activity requires a Graph usage report.': 'Exchange 活跃度需要 Graph 使用报告。',
  'No history': '无历史',
  'No data': '无数据',
  'Demo API': '演示 API',
  'Demo': '演示',
  'API': 'API',
  'Loading users from backend…': '正在从后端加载用户…',
  'Source': '数据源',
  'Mock': '模拟',
  'Backend': '后端',
  'No tenant': '无租户',
  'Not connected': '未连接',
  'Unknown': '未知',
  'Update failed': '更新失败',
  'Delete failed': '删除失败',
  'Create failed': '创建失败',
  'The backend rejected the status change.': '后端拒绝了状态变更。',
  'The backend rejected the delete request.': '后端拒绝了删除请求。',
  'The backend rejected the new user.': '后端拒绝了新用户请求。',
  'Portfolio users': '组合用户',

  // Dashboard
  'Portfolio overview': '组合概览',
  'Good morning, Mia': '早上好，Mia',
  'Tenant health, license capacity, and recent activity across your Microsoft 365 portfolio.': '集中查看 Microsoft 365 租户健康度、许可证容量和最近活动。',
  'Last 30 days': '最近 30 天',
  'Refresh': '刷新',
  'Add tenant': '添加租户',
  'Add Microsoft 365 tenant': '添加 Microsoft 365 租户',
  'Edit': '编辑',
  'Tenant display name': '租户显示名称',
  'Tenant ID': '租户 ID',
  'Application (client) ID': '应用（客户端）ID',
  'Client secret': '客户端密钥',
  'Primary domain': '主域名',
  'Admin email (optional)': '管理员邮箱（可选）',
  'Set as the active tenant after saving': '保存后设为当前租户',
  'Validate credentials': '验证凭据',
  'Save changes': '保存更改',
  'Credentials verified:': '凭据已验证：',
  'Tenant added': '租户已添加',
  'Tenant updated': '租户已更新',
  'Tenant onboarding requires the backend build.': '租户接入需要后端构建。',
  'Tenant ID and Application ID are required.': '租户 ID 和应用 ID 为必填项。',
  'Client secret is required for a new tenant.': '新租户必须填写客户端密钥。',
  'Name, Tenant ID, and Application ID are required.': '名称、租户 ID 和应用 ID 为必填项。',
  'Unable to validate the tenant credentials.': '无法验证租户凭据。',
  'Unable to save the tenant.': '无法保存租户。',
  'License utilization': '许可证使用率',
  'Open alerts': '未处理告警',
  'This month': '本月',
  'Portfolio total': '组合总计',
  'Privileged roles': '特权角色',
  'Privileged': '特权',
  'Seats assigned': '已分配席位',
  'Verified / total': '已验证 / 总数',
  'Needs attention': '需要关注',
  'Assigned vs available seats across the portfolio': '全组合的已分配与可用席位',
  'Alerts': '告警',
  'Actionable issues by severity': '按严重程度列出的可处理问题',
  'View all alerts': '查看全部告警',
  'User growth': '用户增长',
  'Active vs disabled accounts': '活跃与禁用账户',
  'OneDrive capacity': 'OneDrive 容量',
  'Portfolio storage consumption': '组合存储使用量',
  'Exchange activity': 'Exchange 活跃度',
  'Daily active users, last 14 days': '最近 14 天每日活跃用户',
  'Live': '实时',
  'Recent activity': '最近活动',
  'Audit events across all tenants': '所有租户的审计事件',
  'View audit log': '查看审计日志',
  'Top risk tenants': '高风险租户',
  'Lowest health scores': '健康度最低',
  'All tenants': '所有租户',
  'Recommended action': '建议操作',
  'Northwind has no active Global Administrator. Promote a break-glass account or restore the disabled admin.': 'Northwind 没有启用的全局管理员。请提升一个应急账户，或恢复被禁用的管理员。',
  'Health scores combine admin availability, secret expiry, SPO status, license utilization, domain verification, and API health.': '健康度综合管理员可用性、密钥到期时间、SPO 状态、许可证使用率、域名验证和 API 健康状况。',
  'Assigned': '已分配',
  'Available': '可用',
  'Active': '活跃',
  'active': '活跃',
  'open': '待处理',
  'Disabled': '已禁用',
  'Active users': '活跃用户',
  'Used': '已使用',
  'No active Global Administrator': '没有启用的全局管理员',
  'App secret expired': '应用密钥已过期',
  'Secret expires in 12 days': '密钥将在 12 天后到期',
  'License pool nearly exhausted': '许可证池即将耗尽',
  'Domain verification pending': '域名验证待处理',
  'Bulk user import completed': '批量用户导入已完成',
  'The last Global Administrator was disabled 3 hours ago.': '最后一个全局管理员在 3 小时前被禁用。',
  'Graph validation has been failing since 09:14 UTC.': 'Graph 校验从 09:14 UTC 起持续失败。',
  'Rotate the credential before 26 Nov to avoid an outage.': '请在 11 月 26 日前轮换凭据，避免服务中断。',
  '30 seats remain (3.3%). Consider reclaiming disabled users.': '剩余 30 个席位（3.3%）。建议回收已禁用用户的席位。',
  'TXT record for fabrikam.com was not found.': '未找到 fabrikam.com 的 TXT 记录。',
  '48 users created, 2 skipped due to duplicate UPNs.': '已创建 48 位用户，2 位因 UPN 重复被跳过。',

  // Tenants
  'Tenant portfolio': '租户组合',
  'Monitor health, credentials, licenses, and domains across every connected Microsoft 365 tenant.': '监控所有已连接 Microsoft 365 租户的健康度、凭据、许可证和域名。',
  'Manage columns': '管理列',
  'Healthy': '健康',
  'Warning': '警告',
  'Critical': '严重',
  'Search tenants, domains, or IDs...': '搜索租户、域名或 ID...',
  'Filters': '筛选',
  'Status: Active': '状态：活跃',
  'Health': '健康度',
  'Status': '状态',
  'Admins': '管理员',
  'Secret': '密钥',
  'Last sync': '最近同步',
  'Switch': '切换',
  'No tenants match these filters.': '没有符合筛选条件的租户。',
  'Clear filters': '清除筛选',
  'View tenant sync history': '查看租户同步历史',
  'Health metrics refresh only when you run Sync or when a scheduled report runs. Secrets are masked until revealed with step-up authentication.': '健康指标仅在执行 Sync 或定时报告运行时刷新。密钥默认掩码，需通过二次验证后才能查看。',
  'SPO available': 'SPO 可用',
  'All checks passed': '所有检查通过',
  'Secret expiring': '密钥即将到期',
  'Domain unverified': '域名未验证',
  'No admin': '无管理员',
  'Secret expired': '密钥已过期',
  'License exhausted': '许可证已耗尽',
  'Single admin': '仅一个管理员',
  'Suspended': '已暂停',
  'SPO down': 'SPO 不可用',
  'Expired': '已过期',

  // Tenant detail
  'Tenant detail': '租户详情',
  'Copy ID': '复制 ID',
  'Validate': '校验',
  'Switch tenant': '切换租户',
  'Immediate attention required': '需要立即处理',
  'Tenant needs attention': '租户需要关注',
  'Review': '查看',
  'Health score': '健康评分',
  'Licenses': '许可证',
  'Activity': '活动',
  'Health factors': '健康因子',
  'Weighted score across operational signals': '基于运营信号的加权评分',
  'Recommended actions': '建议操作',
  'Fix the highest-impact issues first': '优先修复影响最大的问题',
  'Administrator availability': '管理员可用性',
  'Secret expiry': '密钥到期时间',
  'SharePoint availability': 'SharePoint 可用性',
  'Domain verification': '域名验证',
  'API & permission health': 'API 与权限健康',
  'Tenant activity': '租户活跃度',
  'Missing permissions': '缺少权限',
  'Restore an administrator': '恢复管理员',
  'Promote a trusted user to Global Administrator or re-enable the disabled break-glass account.': '将可信用户提升为全局管理员，或重新启用被禁用的应急账户。',
  'Rotate the app secret': '轮换应用密钥',
  'The credential expires in': '凭据将在',
  'days. Rotate it before the next report run.': '天后过期。请在下次报告运行前轮换。',
  'Verify pending domains': '验证待处理域名',
  'Add the missing TXT record or connect Cloudflare to automate DNS verification.': '添加缺失的 TXT 记录，或连接 Cloudflare 以自动完成 DNS 验证。',
  'Review license capacity': '检查许可证容量',
  'Only': '仅剩',
  'seats remain. Reclaim seats from disabled users or add capacity.': '个席位。请从已禁用用户处回收席位，或增加容量。',
  'Schedule a health report': '安排健康报告',
  'Generate a weekly snapshot so regressions are visible before users report them.': '生成每周快照，在用户反馈前发现健康度回退。',
  'Recent tenant activity': '最近租户活动',
  'Audit events scoped to this tenant': '此租户范围内的审计事件',
  'View all': '查看全部',
  'No activity recorded for this tenant yet.': '此租户暂无活动记录。',
  'Open user management': '打开用户管理',
  'Seats and utilization for this tenant': '此租户的席位与使用率',
  'SKU': 'SKU',
  'Total': '总数',
  'Utilization': '使用率',
  'Verification and DNS status': '验证与 DNS 状态',
  'Type': '类型',
  'DNS record': 'DNS 记录',
  'Cloudflare': 'Cloudflare',
  'Connected': '已连接',
  'Permissions': '权限',
  'Missing': '缺失',
  'Validated': '已验证',
  'View app': '查看应用',
  'Rotate secret': '轮换密钥',
  'Audit events for this tenant': '此租户的审计事件',
  'Create user in': '创建用户于',
  'Display name': '显示名称',
  'Mail nickname': '邮件昵称',
  'Domain': '域名',
  'License': '许可证',
  'Initial role': '初始角色',
  'No administrator role': '无管理员角色',
  'Global Administrator': '全局管理员',
  'User Administrator': '用户管理员',
  'Privileged Role Administrator': '特权角色管理员',
  'Privileged Authentication Administrator': '特权认证管理员',
  'The account uses the system default password from Settings. This UI does not display it; the user must change it at first sign-in when FORCE_CHANGE_PASSWORD is enabled.': '账户使用设置中的系统默认密码。此界面不会显示该密码；启用 FORCE_CHANGE_PASSWORD 时，用户首次登录必须修改。',
  'Cancel': '取消',
  'Create user': '创建用户',
  'Delete users': '删除用户',
  'This action cannot be undone. Mailboxes and OneDrive data may be retained according to your tenant retention policy. The request will be recorded in the audit log.': '此操作无法撤销。邮箱和 OneDrive 数据可能根据租户保留策略继续保留，请求会记录到审计日志。',
  'will be deleted.': '将被删除。',

  // Users
  'Identity': '身份',
  'Search, filter, and act on accounts without leaving the list.': '无需离开列表即可搜索、筛选和操作账户。',
  'Export': '导出',
  'Search name or UPN...': '搜索姓名或 UPN...',
  'All statuses': '全部状态',
  'All licenses': '全部许可证',
  'All roles': '全部角色',
  'Advanced': '高级',
  'Columns': '列',
  'Admin role': '管理员角色',
  'Location': '位置',
  'Last sign-in': '最近登录',
  'User': '用户',
  'Enabled': '已启用',
  'Pending': '待处理',
  'Guest': '来宾',
  'selected': '已选择',
  'Enable': '启用',
  'Disable': '禁用',
  'Assign license': '分配许可证',
  'Delete': '删除',
  'Clear': '清除',
  'No users match these filters': '没有符合筛选条件的用户',
  'Try a different search term or clear the status, license, and role filters.': '尝试其他搜索词，或清除状态、许可证和角色筛选。',
  'pages': '页',
  'of': '共',
  'Roles': '角色',
  'UPN': 'UPN',
  'User ID': '用户 ID',
  'Usage location': '使用地区',
  'Profile': '资料',
  'Profile details': '资料详情',
  'First name': '名',
  'Last name': '姓',
  'Job title': '职位',
  'Department': '部门',
  'Office': '办公室',
  'Company': '公司',
  'Employee ID': '员工编号',
  'Employee type': '员工类型',
  'Mobile phone': '手机',
  'Business phones': '办公电话',
  'Preferred language': '首选语言',
  'Street address': '街道地址',
  'City': '城市',
  'State': '省/州',
  'Postal code': '邮政编码',
  'Country': '国家/地区',
  'Mail': '邮件',
  'User type': '用户类型',
  'Save profile': '保存资料',
  'Saving…': '保存中…',
  'Profile updated': '资料已更新',
  'Profile update failed': '资料更新失败',
  'Profile fields were saved.': '资料字段已保存。',
  'Changes are applied through Microsoft Graph': '更改将通过 Microsoft Graph 生效',
  'Risk & status': '风险与状态',
  'No risk flags': '无风险标记',
  'Account is enabled, has a valid license, and signed in recently. No MFA or conditional access data is available in this prototype.': '账户已启用，持有有效许可证，并且最近登录过。此原型暂不包含 MFA 或条件访问数据。',
  'Assigned role': '已分配角色',
  'Promote': '提升',
  'Remove role': '移除角色',
  'Role changes require step-up authentication and are recorded in the audit log.': '角色变更需要二次验证，并会记录到审计日志。',
  'Assigned · auto-renew': '已分配 · 自动续订',
  'Remove': '移除',
  'No licenses assigned.': '未分配许可证。',
  'Account created': '账户已创建',
  'Bulk import': '批量导入',
  'Signed in': '已登录',
  'License assigned': '已分配许可证',
  'Never': '从未',
  'No users': '暂无用户',
  'Copy link': '复制链接',
  'Copy': '复制',
  'Tenant switch failed': '租户切换失败',
  'The backend rejected the activation.': '后端拒绝了租户切换请求。',
  'All privileged roles': '所有特权角色',
  'Every configured administrator role returned by Microsoft Graph, not only Global Administrator.': 'Microsoft Graph 返回的全部已配置管理员角色，不仅限于全局管理员。',
  'Role': '角色',
  'Set administrator role': '设置管理员角色',
  'Multiple roles assigned': '已分配多个角色',
  'Apply role': '应用角色',
  'Applying…': '应用中…',
  'Remove all roles': '移除所有角色',
  'Role updated': '角色已更新',
  'Role update failed': '角色更新失败',
  'All configured administrator roles were removed.': '已移除所有已配置的管理员角色。',
  'Changing a role removes the user\'s configured administrator roles first, then assigns the selected one. This is recorded in the audit log in a later phase.': '变更角色会先移除用户已配置的管理员角色，再分配所选角色。审计日志将在后续阶段接入。',
  'No available SKUs': '没有可分配的 SKU',
  'Assigning…': '分配中…',
  'License removed': '许可证已移除',
  'License removal failed': '许可证移除失败',
  'License assignment failed': '许可证分配失败',
  'Licenses assigned': '许可证已分配',
  'The license assignment was removed.': '许可证分配已移除。',
  'The SKU was added to the selected user.': 'SKU 已添加到所选用户。',
  'The selected SKU will be added to every selected user. Existing licenses are preserved.': '所选 SKU 将添加到每个选中用户，现有许可证会保留。',
  'Assign license to': '分配许可证给',
  'License SKU': '许可证 SKU',
  'No users available': '没有可用用户',

  // Licensing / domains / apps / invitations
  'License overview': '许可证概览',
  'Seat capacity and utilization for the current tenant.': '当前租户的席位容量和使用率。',
  'Assign licenses': '分配许可证',
  'Total seats': '总席位',
  'Assigned seats': '已分配席位',
  'Expiring soon': '即将到期',
  'Seat allocation by SKU': '按 SKU 的席位分配',
  'Assigned vs available seats': '已分配与可用席位',
  'Optimization opportunities': '优化机会',
  'Not available from current Graph data': '当前 Graph 数据不可用',
  'No seats': '无席位',
  'License optimization requires seat usage and sign-in activity data, which is not available from the current Graph queries.': '许可证优化需要席位使用和登录活动数据，当前 Graph 查询没有这些数据。',
  'Not available from Graph': 'Graph 未提供',
  'Subscriptions': '订阅',
  'All license SKUs in the active tenant': '当前租户的全部许可证 SKU',
  'View users': '查看用户',
  'Domain list': '域名列表',
  'Custom and default domains, DNS verification, and Cloudflare automation.': '自定义域名、默认域名、DNS 验证和 Cloudflare 自动化。',
  'Add domain': '添加域名',
  'Total domains': '域名总数',
  'Verified': '已验证',
  'Pending / unverified': '待处理 / 未验证',
  'Cloudflare linked': '已连接 Cloudflare',
  'Verification status and DNS records': '验证状态和 DNS 记录',
  'View DNS': '查看 DNS',
  'Verify': '验证',
  'Domain deletion is asynchronous and can take up to 24 hours. The UI must show a “Deleting” state and prevent duplicate requests.': '域名删除是异步操作，最长可能需要 24 小时。界面需显示“删除中”状态，并防止重复提交。',
  'Adding…': '添加中…',
  'Verifying…': '验证中…',
  'Deleting…': '删除中…',
  'Domain added': '域名已添加',
  'Add domain failed': '添加域名失败',
  'Domain verified': '域名已验证',
  'Verification failed': '验证失败',
  'Domain deletion requested': '已请求删除域名',
  'Delete domain failed': '删除域名失败',
  'Publish the verification TXT record, then verify the domain.': '请发布验证 TXT 记录，然后验证域名。',
  'Verification record:': '验证记录：',
  'Add a custom domain, then publish the returned TXT record at your DNS provider. Cloudflare automation is not wired in this build.': '添加自定义域名，然后在 DNS 服务商处发布返回的 TXT 记录。当前版本未接入 Cloudflare 自动化。',
  'DNS record lookup is not implemented yet.': 'DNS 记录查询尚未实现。',
  'Open Applications': '打开应用页面',
  'Permissions checked': '权限已检查',
  'App registrations': '应用注册',
  'Open Entra': '打开 Entra',
  'Configured': '已配置',
  'Required permissions': '所需权限',
  'Grant check': '授权检查',
  'Not wired': '未接入',
  'Permission diff check not implemented': '权限差异检查尚未实现',
  'Not checked': '未检查',
  'Permission diff unavailable': '权限差异不可用',
  'No applications returned. Check the Application.Read.All permission for this tenant.': '未返回应用。请检查该租户的 Application.Read.All 权限。',
  'Credentials valid': '凭据有效',
  'Validation failed': '验证失败',
  'Secret rotated': '密钥已轮换',
  'Secret rotation failed': '密钥轮换失败',
  'The new secret was stored; the value is never returned by the API.': '新密钥已保存；API 不会返回密钥值。',
  'Graph credentials, secret expiry, and permission health for each tenant.': '每个租户的 Graph 凭据、密钥到期时间和权限健康度。',
  'Register app': '注册应用',
  'All required permissions': '所有必需权限',
  'permission': '项权限',
  'missing': '缺失',
  'Invite-only registration links, assigned licenses, and lifecycle status.': '仅限邀请的注册链接、分配的许可证和生命周期状态。',
  'Create invitation': '创建邀请',
  'Invitation codes': '邀请码',
  'Share links are scoped to a tenant and license bundle': '分享链接限定到租户和许可证组合',
  'Code': '邀请码',
  'Valid until': '有效期至',
  'Revoked': '已撤销',
  'Error': '错误',

  // Reports
  'Report center': '报告中心',
  'Generate, schedule, and download usage and capacity reports across tenants.': '跨租户生成、安排和下载使用量与容量报告。',
  'Tenant health': '租户健康',
  'License consumption': '许可证消耗',
  'OneDrive usage': 'OneDrive 使用量',
  'Audit summary': '审计摘要',
  'Run tenant health snapshots and review report history. License and user cards show daily snapshots only; Exchange and OneDrive require Graph usage APIs.': '运行租户健康快照并查看报告历史。许可证和用户卡片仅展示每日快照；Exchange 和 OneDrive 需要 Graph 使用报告 API。',
  'New report': '新建报告',
  'Mailbox activity, send/receive volume, and inactive users.': '邮箱活动、收发量和非活跃用户。',
  'Storage capacity, account detail, and top consumers.': '存储容量、账户明细和主要使用用户。',
  'Seat allocation, unused licenses, and optimization signals.': '席位分配、未使用许可证和优化信号。',
  'Admin availability, SPO, secrets, and domain verification.': '管理员可用性、SPO、密钥和域名验证。',
  'Active, disabled, and new users by tenant and period.': '按租户和周期统计活跃、禁用和新增用户。',
  'Administrative actions, failures, and high-risk changes.': '管理操作、失败记录和高风险变更。',
  'Last run': '上次运行',
  'Run now': '立即运行',
  'Open': '打开',
  'Succeeded': '成功',
  'Partial': '部分成功',
  'License consumption trend': '许可证消耗趋势',
  'Assigned vs available seats over the last 12 months': '最近 12 个月已分配与可用席位',
  'Scheduled reports': '定时报告',
  'Next delivery windows': '下次发送时间',
  'Every 2 days at 04:00': '每 2 天 04:00',
  'Every Monday at 06:00': '每周一 06:00',
  '1st of each month': '每月 1 日',
  'On': '开启',
  'Paused': '暂停',
  'Manage schedules': '管理计划',
  'Recent runs': '最近运行',
  'Reports generated across all tenants': '所有租户生成的报告',
  'Export history': '导出历史',
  'Started': '开始时间',
  'Duration': '耗时',
  'Rows': '行数',
  'Reports are generated asynchronously. Large exports move to the Job Center and remain available for 7 days.': '报告异步生成。大文件导出会进入任务中心，并保留 7 天。',

  // Operations
  'Job center & audit': '任务中心与审计',
  'Track long-running operations, retry failures, and review administrative activity.': '跟踪长任务、重试失败操作，并查看管理活动。',
  'Export audit': '导出审计',
  'Running': '运行中',
  'Succeeded today': '今日成功',
  'Partial / failed': '部分成功 / 失败',
  'Queue depth': '队列深度',
  'Needs review': '需要检查',
  'Jobs': '任务',
  'Bulk actions, reports, and domain operations': '批量操作、报告和域名操作',
  'Audit log': '审计日志',
  'Latest administrative events': '最近管理事件',
  'Audit detail': '审计明细',
  'Filterable, immutable event log': '可筛选、不可篡改的事件日志',
  'Time': '时间',
  'Actor': '操作者',
  'Action': '操作',
  'Target': '对象',
  'Result': '结果',
  'Failed': '失败',
  'A job is currently running. Results will appear here when it completes.': '有任务正在运行，完成后结果显示在这里。',
  'All recent jobs completed successfully.': '最近的任务均已成功完成。',
  'Cancel job': '取消任务',
  'Retry job': '重试任务',
  'Download result': '下载结果',
  'Bulk create users': '批量创建用户',
  'Generate Exchange report': '生成 Exchange 报告',
  'Delete domain': '删除域名',
  'Bulk disable users': '批量禁用用户',

  // Settings
  'System settings': '系统设置',
  'Appearance, integrations, security, and platform configuration.': '外观、集成、安全和平台配置。',
  'Reset defaults': '重置默认值',
  'Appearance': '外观',
  'Theme and density preferences': '主题和密度偏好',
  'Light': '浅色',
  'Dark': '深色',
  'System': '跟随系统',
  'Fluent light surfaces': 'Fluent 浅色界面',
  'Low-glare operations theme': '低眩光运维主题',
  'Follow OS preference': '跟随操作系统',
  'Table density': '表格密度',
  'Compact is recommended for operations teams': '运维团队建议使用紧凑模式',
  'Compact': '紧凑',
  'Default': '默认',
  'Comfortable': '宽松',
  'Language': '语言',
  'UI language and report labels': '界面语言和报告标签',
  'System configuration': '系统配置',
  'Key/value settings from ta_master_cd': '来自 ta_master_cd 的键值配置',
  'Allow registration of a new platform administrator': '允许注册新的平台管理员',
  'Default password for newly created users': '新建用户的默认密码',
  'Automatic tenant health report generation': '自动生成租户健康报告',
  'Report schedule': '报告计划',
  'WeChat approval for administrator sign-in': '管理员登录的微信审批',
  'Cloudflare integration account': 'Cloudflare 集成账户',
  'Open full configuration editor': '打开完整配置编辑器',
  'Integrations': '集成',
  'External services used by automation': '自动化使用的外部服务',
  'Automatic DNS verification': '自动 DNS 验证',
  'Login approval and alerts': '登录审批和告警',
  'Tenant automation': '租户自动化',
  'WeChat Work': '企业微信',
  'tenant needs attention': '个租户需要关注',
  'Security & access': '安全与访问',
  'Platform roles and session policy': '平台角色和会话策略',
  'Administrator roles': '管理员角色',
  'Owner, Platform Admin, Tenant Admin, Auditor': '所有者、平台管理员、租户管理员、审计员',
  'Step-up authentication': '二次验证',
  'Required for secrets, deletes, and role changes': '查看密钥、删除和角色变更时必需',
  'Session idle timeout': '会话空闲超时',
  'Sign out inactive sessions': '自动退出非活跃会话',
  'Audit retention': '审计保留期',
  'Immutable event log': '不可篡改的事件日志',
  'Danger zone': '危险区',
  'Destructive actions require step-up authentication': '破坏性操作需要二次验证',
  'Reset system configuration': '重置系统配置',
  'Reloads ta_master_cd from the seed SQL. Preserves GLOBAL_REG. This cannot be undone.': '从种子 SQL 重新加载 ta_master_cd，保留 GLOBAL_REG。此操作无法撤销。',
  'Reset configuration': '重置配置',
  'Delete tenant': '删除租户',
  'Removes the tenant, its credentials, and cached data. Microsoft 365 data is not deleted.': '移除租户、凭据和缓存数据。不会删除 Microsoft 365 中的数据。',

  // P3: jobs, reports, invitations, settings, notifications
  'Track asynchronous operations and review persisted administrative activity.': '跟踪异步任务并查看持久化的管理操作。',
  'Bulk user delete': '批量删除用户',
  'Bulk license assignment': '批量分配许可证',
  'Tenant health report': '租户健康报告',
  'No jobs yet. Bulk actions and report runs will appear here.': '暂无任务。批量操作和报告运行会显示在这里。',
  'Track progress in Operations → Job Center.': '请在“运维 → 任务中心”查看进度。',
  'A job is running or queued. Progress refreshes every 3 seconds.': '有任务正在运行或排队，进度每 3 秒刷新。',
  'No active jobs.': '没有活动任务。',
  'Run health report': '运行健康报告',
  'Report queued': '报告已排队',
  'No report runs yet. Run a tenant health report to create one.': '暂无报告运行记录。运行一次租户健康报告即可创建。',
  'No license history yet. At least two daily snapshots are needed for a trend.': '暂无许可证历史，至少需要两天的每日快照才能形成趋势。',
  'Configured in Settings → System configuration': '在“设置 → 系统配置”中配置',
  'Open settings': '打开设置',
  'Graph usage API required': '需要 Graph 使用报告 API',
  'Not available': '不可用',
  'Unavailable': '不可用',
  'Trend only': '仅趋势',
  'CSV report': 'CSV 报告',
  'Download CSV': '下载 CSV',
  'Data only': '仅数据',
  'No report': '不生成报告',
  'On demand': '按需',
  'Daily snapshots only': '仅每日快照',
  'Audit log only': '仅审计日志',
  'Automatic purge after 90 days': '90 天后自动清理',
  'Seat allocation and utilization from daily snapshots. No downloadable report.': '基于每日快照的席位分配和利用率，不提供可下载报告。',
  'Portfolio users over time from daily snapshots. No downloadable report.': '基于每日快照的组合用户趋势，不提供可下载报告。',
  'Administrative actions and failures from the audit log. No report output.': '审计日志中的管理操作和失败记录，不生成报告文件。',
  'Create invitation codes': '创建邀请码',
  'Number of codes': '数量',
  'Email suffix': '邮箱后缀',
  'Valid from': '生效日期',
  'Licenses (optional)': '许可证（可选）',
  'No invitation codes yet.': '暂无邀请码。',
  'Invitation link copied': '邀请链接已复制',
  'Invitations created': '邀请码已创建',
  'Revoke': '撤销',
  'System configuration editor': '系统配置编辑器',
  'Open configuration editor': '打开配置编辑器',
  'Save configuration': '保存配置',
  'Live values from ta_master_cd': '来自 ta_master_cd 的实时配置',
  'Sensitive values are masked. Leave a masked value unchanged to keep the existing secret; enter a new value to replace it.': '敏感值已掩码。保持掩码值不变会保留现有密钥；输入新值才会替换。',
  'Reset preferences': '重置偏好',
  'Reset system configuration?': '重置系统配置？',
  'Configuration reset': '配置已重置',
  'ta_master_cd was reloaded.': 'ta_master_cd 已重新加载。',

  'Last 7 days': '最近 7 天',
  'Last 90 days': '最近 90 天',
  'Search users': '搜索用户',
  'Job details': '任务详情',
  'Delete job': '删除任务',
  'In progress': '进行中',
  'No subscribed seats': '没有订阅席位',
  'Tenant credentials configured': '租户凭据已配置',
  'Missing tenant app or secret': '缺少租户应用或密钥',
  'Tenant history': '租户历史',
  'Loading tenant history…': '正在加载租户历史…',
  'No tenant history yet. At least two daily snapshots are needed for a trend.': '暂无租户历史，至少需要两天的每日快照才能形成趋势。',
  'User created with warnings': '用户已创建，但有警告',
  'Last sign-in is shown only when Microsoft Graph returns signInActivity. MFA and conditional access data are not available. This panel does not infer account risk.': '仅当 Microsoft Graph 返回 signInActivity 时显示最后登录时间。MFA 和条件访问数据不可用。此面板不会推断账户风险。',

  'Your platform role': '你的平台角色',
  'ADMIN can manage settings and secrets; OPERATOR can run tenant writes; VIEWER is read-only': 'ADMIN 可管理设置和密钥；OPERATOR 可执行租户写操作；VIEWER 只读',
  'Required for secrets, tenant deletion, domain deletion, settings reset, and platform role changes': '查看密钥、删除租户/域名、重置设置和修改平台角色时需要',
  'Verify password': '验证密码',
  'Verify your password': '验证当前密码',
  'This action requires a recent password verification. The verification is valid for 5 minutes.': '此操作需要最近一次密码验证。验证有效期为 5 分钟。',
  'Step-up verified': '二次验证已通过',
  'Retry the action within 5 minutes.': '请在 5 分钟内重试刚才的操作。',
  'Platform users': '平台用户',
  'Add platform user': '添加平台用户',
  'ADMIN can manage settings and secrets; OPERATOR can run tenant operations; VIEWER is read-only.': 'ADMIN 可管理设置和密钥；OPERATOR 可执行租户操作；VIEWER 只读。',
  'Read-only platform role': '只读平台角色',
  'VIEWER can read data but the server rejects write operations.': 'VIEWER 可以读取数据，但服务器会拒绝写操作。',
  'Administrator role required': '需要管理员角色',
  'Platform role updated': '平台角色已更新',
  'Platform user created': '平台用户已创建',
  'Read-only role': '只读角色',
  'At least one platform administrator is required': '至少需要保留一个平台管理员',

  'Usage': '使用报告',
  'Mailbox usage': '邮箱使用情况',
  'Accounts': '账户数',
  'Active 30d': '30 天活跃',
  'Inactive': '非活跃',
  'Storage used': '已用存储',
  'Items': '项目数',
  'Allocated': '已分配',
  'Account': '账户',
  'Last activity': '最后活动',
  'Microsoft Graph may anonymize names and UPNs according to tenant privacy settings.': 'Microsoft Graph 可能根据租户隐私设置匿名化名称和 UPN。',
  'Loading usage report…': '正在加载使用报告…',
  'Usage report is not available.': '使用报告不可用。',
  'Tenant CSV': '租户 CSV',
  'Create app': '创建应用',
  'Create application': '创建应用',
  'Application created': '应用已创建',
  'Application ID': '应用 ID',
  'Client secret value': '客户端密钥值',
  'Secrets': '密钥',
  'Delete app': '删除应用',
  'Credential deleted': '凭据已删除',
  'Create application failed': '创建应用失败',
  'Delete application failed': '删除应用失败',
  'Delete credential failed': '删除凭据失败',
  'Alert center': '告警中心',
  'All severities': '全部严重级别',
  'All states': '全部状态',
  'Acknowledged': '已确认',
  'Acknowledge': '确认',
  'Acknowledge all': '全部确认',
  'Alert acknowledged': '告警已确认',
  'No alerts match these filters.': '没有符合筛选条件的告警。',
  'Derived from tenant health, audit failures, and failed jobs': '由租户健康、失败审计和失败任务聚合',

  // Common
  'Page not found': '页面未找到',
  'The page you requested does not exist or has moved.': '你访问的页面不存在或已被移动。',
  'Back to overview': '返回概览',
  'Jan': '1月', 'Feb': '2月', 'Mar': '3月', 'Apr': '4月',
  'May': '5月', 'Jun': '6月', 'Jul': '7月', 'Aug': '8月',
  'Sep': '9月', 'Oct': '10月', 'Nov': '11月', 'Dec': '12月',
  'Mon': '周一', 'Tue': '周二', 'Wed': '周三', 'Thu': '周四',
  'Fri': '周五', 'Sat': '周六', 'Sun': '周日',
  'Details': '详情',
  'Close': '关闭',
  'Apply': '应用',
  'Confirm': '确认',
  'Back': '返回',
  'Next': '下一步',
  'Previous': '上一步',
  'Loading': '加载中',
  'Search': '搜索',
}

const patterns: Array<[RegExp, string]> = [
  [/^(\d[\d,]*)\s+users?$/i, '$1 位用户'],
  [/^(\d[\d,]*)\s+users · page (\d+) of (\d+)$/i, '$1 位用户 · 第 $2 页，共 $3 页'],
  [/^(\d+)\s+selected$/i, '已选择 $1 项'],
  [/^(\d+)\s+open$/i, '$1 个待处理'],
  [/^(\d+)\s+active$/i, '$1 个活跃'],
  [/^(\d+)\s+tenants?$/i, '$1 个租户'],
  [/^(\d+)\s+domains?$/i, '$1 个域名'],
  [/^(\d+)\s+SKUs?$/i, '$1 个 SKU'],
  [/^(\d+)\s+codes?$/i, '$1 个邀请码'],
  [/^(\d+)\s+recent$/i, '最近 $1 条'],
  [/^(\d+)\s+seats?$/i, '$1 个席位'],
  [/^(\d+)\s+seats? remain/i, '剩余 $1 个席位'],
  [/^(\d+)\s+days?$/i, '$1 天'],
  [/^(\d+)d$/i, '$1 天'],
  [/^(\d+)d expired$/i, '已过期 $1 天'],
  [/^(\d+)\s+days? left$/i, '剩余 $1 天'],
  [/^\+(\d+) this month$/i, '本月 +$1'],
  [/^\+([\d.]+)% MoM$/i, '环比 +$1%'],
  [/^\+(\d+)pp MoM$/i, '环比 +$1pp'],
  [/^-(\d+) disabled$/i, '$1 个已禁用'],
  [/^(\d+) pending$/i, '$1 个待处理'],
  [/^(\d+) critical$/i, '$1 个严重'],
  [/^(\d+)% utilized$/i, '已使用 $1%'],
  [/^(\d+)\/(\d+) verified$/i, '已验证 $1/$2'],
  [/^Last run (.+)$/i, '上次运行 $1'],
  [/^Last sync (.+)$/i, '最近同步 $1'],
  [/^(\d+)\s+min$/i, '$1 分钟'],
  [/^(\d+)\s+min ago$/i, '$1 分钟前'],
  [/^(\d+)\s+h ago$/i, '$1 小时前'],
  [/^(\d+)\s+m ago$/i, '$1 分钟前'],
  [/^(\d+)\s+d ago$/i, '$1 天前'],
  [/^(\d+)\s+days? ago$/i, '$1 天前'],
  [/^Today (.+)$/i, '今天 $1'],
  [/^Yesterday (.+)$/i, '昨天 $1'],
  [/^Every (.+)$/i, '每 $1'],
  [/^Expires in (\d+) days$/i, '$1 天后到期'],
  [/^(\d+)\s+users? in this tenant\. Search, filter, and act on accounts without leaving the list\.$/i, '$1 位用户。无需离开列表即可搜索、筛选和操作账户。'],
  [/^(\d+)\s+global administrators? in this tenant\.$/i, '此租户有 $1 位全局管理员。'],
  [/^(\d+)\s+accounts? will be deleted\.$/i, '$1 个账户将被删除。'],
  [/^Delete (\d+) users?\?$/i, '删除 $1 位用户？'],
  [/^Create user in (.+)$/i, '在 $1 中创建用户'],
  [/^(\d+)\s+permissions? missing$/i, '缺少 $1 项权限'],
  [/^(\d+)\s+assignments?$/i, '$1 个分配'],
  [/^Assign license to (\d+) user[s]?$/i, '分配许可证给 $1 位用户'],
  [/^(\d+)\s+of\s+(\d+)\s+users created$/i, '已创建 $1 / $2 位用户'],
  [/^(\d+)\s+of\s+(\d+)\s+completed$/i, '已完成 $1 / $2'],
  [/^(\d+)\s+tenant needs attention$/i, '$1 个租户需要关注'],
  [/^(\d+)\s+tenants need attention$/i, '$1 个租户需要关注'],
]

const exactEn = (key: string, vars?: Record<string, string | number>) => {
  if (!vars) return key
  return Object.entries(vars).reduce((value, [name, replacement]) => value.replaceAll(`{${name}}`, String(replacement)), key)
}

function translateCore(core: string, lang: Lang) {
  if (lang === 'en') return core
  const direct = zh[core]
  if (direct) return direct
  for (const [pattern, replacement] of patterns) {
    if (pattern.test(core)) return core.replace(pattern, replacement)
  }
  return core
}

function translateText(text: string, lang: Lang) {
  const leading = text.match(/^\s*/)?.[0] ?? ''
  const trailing = text.match(/\s*$/)?.[0] ?? ''
  const core = text.slice(leading.length, text.length - trailing.length)
  if (!core) return text
  const translated = translateCore(core, lang)
  return translated === core ? text : `${leading}${translated}${trailing}`
}

interface TextRecord {
  source: string
  translated: string
}

const textRecords = new WeakMap<Text, TextRecord>()
const attrRecords = new WeakMap<Element, Map<string, TextRecord>>()
const attrs = ['placeholder', 'title', 'aria-label', 'alt']

function applyLanguage(lang: Lang) {
  const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, {
    acceptNode(node) {
      const parent = node.parentElement
      if (!parent) return NodeFilter.FILTER_REJECT
      if (parent.closest('[data-i18n-ignore], script, style, code, pre')) return NodeFilter.FILTER_REJECT
      return NodeFilter.FILTER_ACCEPT
    },
  })

  let current: Node | null = walker.nextNode()
  while (current) {
    const node = current as Text
    const value = node.nodeValue ?? ''
    if (lang === 'zh') {
      const record = textRecords.get(node)
      if (record && value === record.translated) {
        // already translated
      } else {
        const translated = translateText(value, 'zh')
        if (translated !== value) textRecords.set(node, { source: value, translated })
        node.nodeValue = translated
      }
    } else {
      const record = textRecords.get(node)
      if (record) {
        if (value === record.translated) node.nodeValue = record.source
        textRecords.delete(node)
      }
    }
    current = walker.nextNode()
  }

  document.querySelectorAll<HTMLElement>('*').forEach((element) => {
    if (element.closest('[data-i18n-ignore], script, style, code, pre')) return
    let recordMap = attrRecords.get(element)
    for (const attr of attrs) {
      const value = element.getAttribute(attr)
      if (!value) continue
      if (lang === 'zh') {
        const record = recordMap?.get(attr)
        if (record && value === record.translated) continue
        const translated = translateText(value, 'zh')
        if (translated !== value) {
          if (!recordMap) {
            recordMap = new Map()
            attrRecords.set(element, recordMap)
          }
          recordMap.set(attr, { source: value, translated })
          element.setAttribute(attr, translated)
        }
      } else {
        const record = recordMap?.get(attr)
        if (record) {
          if (value === record.translated) element.setAttribute(attr, record.source)
          recordMap?.delete(attr)
        }
      }
    }
  })
}

export function LanguageProvider({ children }: { children: ReactNode }) {
  const [lang, setLangState] = useState<Lang>(() => {
    const query = new URLSearchParams(window.location.search).get('lang')
    if (query === 'zh' || query === 'en') return query
    const stored = localStorage.getItem('o365-lang')
    if (stored === 'zh' || stored === 'en') return stored
    return 'zh'
  })
  const langRef = useRef(lang)

  const setLang = (next: Lang) => {
    setLangState(next)
    localStorage.setItem('o365-lang', next)
  }

  useEffect(() => {
    langRef.current = lang
    document.documentElement.lang = lang === 'zh' ? 'zh-CN' : 'en'
    let applying = false
    const run = () => {
      if (applying) return
      applying = true
      observer.disconnect()
      applyLanguage(lang)
      observer.observe(document.body, {
        childList: true,
        subtree: true,
        characterData: true,
        attributes: true,
        attributeFilter: attrs,
      })
      applying = false
    }
    const observer = new MutationObserver(() => {
      if (applying) return
      window.requestAnimationFrame(run)
    })
    observer.observe(document.body, {
      childList: true,
      subtree: true,
      characterData: true,
      attributes: true,
      attributeFilter: attrs,
    })
    run()
    const settleA = window.setTimeout(run, 120)
    const settleB = window.setTimeout(run, 700)
    return () => {
      observer.disconnect()
      window.clearTimeout(settleA)
      window.clearTimeout(settleB)
    }
  }, [lang])

  const value = useMemo<LanguageContextValue>(() => ({
    lang,
    setLang,
    toggle: () => setLang(lang === 'zh' ? 'en' : 'zh'),
    t: (key: string, vars?: Record<string, string | number>) => {
      const translated = lang === 'zh' ? (zh[key] ?? translateCore(key, 'zh')) : exactEn(key, vars)
      if (!vars) return translated
      return Object.entries(vars).reduce((text, [name, replacement]) => text.replaceAll(`{${name}}`, String(replacement)), translated)
    },
  }), [lang])

  return <LanguageContext.Provider value={value}>{children}</LanguageContext.Provider>
}

export function useLanguage() {
  const ctx = useContext(LanguageContext)
  if (!ctx) throw new Error('useLanguage must be used inside LanguageProvider')
  return ctx
}
