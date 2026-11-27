# O365 Admin

自托管的 Microsoft 365 多租户管理面板。Spring Boot + React，通过 Microsoft Graph 管理租户、用户、许可证、域名、应用、邀请和报表。

> 本项目与 Microsoft Corporation 没有隶属、赞助或背书关系。Microsoft、Microsoft 365 和 Office 365 是 Microsoft Corporation 的商标。

## 特性

- 单容器：Spring Boot 同时提供 React `/app/` 和 API `/api/v1`
- 多租户：租户创建、同步、健康状态、密钥管理
- 健康状态区分 SharePoint 服务不可用和无 SharePoint 订阅
- 租户归档/恢复：归档不使用或已过期的租户，并从首页、同步任务和租户切换器中隐藏
- 一键批量同步全部租户，自动从 Graph 获取主域名和健康指标
- 支持从 O365 v1 的 `export_app_info.csv` 导入租户和应用凭据
- 用户：搜索、分页、创建、启用/禁用、删除、完整资料编辑、管理员角色、许可证
- 域名、应用凭据、邀请码、报表、审计、通知、Job Center
- 会话登录、RBAC（ADMIN/OPERATOR/VIEWER）、Step-up、限流、Origin/Referer 校验、CSP
- 默认 H2 文件数据库；容器数据持久化在 `/data`

## 安全说明

这是一个高权限管理面板，会持有 Microsoft 365 租户的应用程序凭据。**不要把它直接暴露到不受信任的公网。**

- 默认只适合个人、内网或受控环境使用；生产环境应放在 HTTPS 反向代理后，并限制来源 IP。
- 项目不实现 MFA、条件访问、用户风险策略或邀请邮件发送。
- 租户 Client Secret、企业微信 Secret 和 Cloudflare Key 使用 envelope encryption 保存在本地数据库：随机 DEK 加密数据，DEK 由管理员密码包裹。请保护宿主机数据目录、备份和管理员密码。
- 加密库重启后处于锁定状态，必须由已持有包裹密钥的管理员登录解锁；管理员密码丢失且没有其他管理员时，已加密数据无法恢复。
- 首次初始化只应在空库、受控网络中完成。创建第一个管理员后，确认 `GLOBAL_REG` 已变为 `N`。
- 不要把真实租户密钥、企业微信凭据或 Cloudflare Token 写进 issue、日志、截图或提交。
- 安全问题和部署限制见 [SECURITY.md](SECURITY.md)。

## 快速开始

只需要 Docker 和 Docker Compose。准备数据目录，然后把下面的完整配置保存为 `compose.yaml`：

```bash
sudo install -d -m 700 -o 10001 -g 10001 ./data
```

```yaml
services:
  backend:
    image: xinb/o365:2.1.0
    environment:
      SESSION_COOKIE_SECURE: "false"
      DB_PASSWORD: "${DB_PASSWORD:-}"
      FORWARD_HEADERS_STRATEGY: "none"
      TRUST_FORWARDED_HEADERS: "false"
      TZ: "UTC"
    volumes:
      - "${O365_DATA_DIR:-./data}:/data"
    ports:
      - "18081:9527"
    restart: unless-stopped
    mem_limit: 1g
    cpus: 2.0
    stop_grace_period: 30s
    read_only: true
    tmpfs:
      - /tmp:size=64m,mode=1777
    security_opt:
      - no-new-privileges:true
    logging:
      driver: json-file
      options:
        max-size: "10m"
        max-file: "3"
```

启动：

```bash
docker compose pull
docker compose up -d
```

打开 `http://<host>:18081/app/`，空库首次访问会进入 **First-time setup**，创建管理员即可使用。

- 默认使用固定版本 `xinb/o365:2.1.0`
- 数据默认保存在 `compose.yaml` 同目录的 `./data`；可用 `O365_DATA_DIR` 覆盖
- 不需要单独安装数据库、Node 或 Maven，也不需要下载额外配置文件
- 重建容器不会删除数据；不要删除宿主机数据目录

常用配置直接编辑刚创建的 `compose.yaml`，通常只需要改：

| 配置 | 默认值 | 说明 |
|---|---|---|
| `image` | `xinb/o365:2.1.0` | 使用自己的镜像或版本 tag 时修改 |
| `O365_DATA_DIR` | `./data` | 相对于 `compose.yaml` 所在目录；修改后需确认 UID `10001` 可写 |
| `ports` | `"18081:9527"` | 修改对外端口；默认绑定所有网卡 |
| `SESSION_COOKIE_SECURE` | `"false"` | 外部 Nginx HTTPS 时改为 `"true"` |
| `FORWARD_HEADERS_STRATEGY` | `"none"` | 仅在后端位于可信反向代理后时改为 `"framework"` |
| `TRUST_FORWARDED_HEADERS` | `"false"` | 仅在后端位于可信反向代理后时改为 `"true"` |

如果你是从旧版 `o365-real-data` Docker 卷升级，需要先把卷内数据复制到新的宿主机目录，再重建容器。保留旧卷作为回滚点，确认新容器正常后再手动清理。

已有部署如果仍使用原来的绝对路径（例如 `/srv/o365/data`），启动前设置 `O365_DATA_DIR=/srv/o365/data`，或者先把数据迁移到新的默认 `./data`。

HTTPS、反向代理、原生 TLS、数据备份和运行参数见[部署与 HTTPS](docs/https-deployment.md)。

## 租户归档

在 **Tenants** 列表点击 **Archive**，或在租户详情页点击 **Archive** 即可归档。归档租户会从首页统计、租户切换器、批量同步、通知和组合用量中隐藏，但保留凭据和指标历史。

切换列表顶部的 **Active tenants / Archived tenants** 可以查看归档租户并点击 **Unarchive** 恢复。归档不会删除 Microsoft 365 数据或本地凭据。

## 从 O365 v1 导入

在旧版 v1 的 **Configuration → Export apps** 导出 `export_app_info.csv`，然后登录 v2：

**Tenants → Import v1 → 选择 CSV → Preview CSV → Import**

导入租户/应用凭据，旧版租户密码字段会被忽略，现有 `tenantid` 会跳过；导入的 Secret 会使用当前 envelope encryption 加密保存。详细规则见 [O365 v1 导入](docs/o365-v1-import.md)。

## 构建

构建不是安装步骤，仅用于发布新版本。需要 JDK 17、Maven 3.9+ 和 Node.js 22。

```bash
# 构建本地 jar（Node + Maven + JDK）
./scripts/build-jar.sh

# 构建运行镜像并推送镜像仓库
IMAGE=xinb/o365:2.1.0 ./scripts/build-image.sh
```

`build-image.sh` 使用多阶段 Dockerfile：Node/Maven 只在构建阶段出现，最终镜像只保留 JRE 和 jar。

## 开发

依赖：

- JDK 17
- Maven 3.9+
- Node.js 22

后端：

```bash
mvn spring-boot:run
```

前端：

```bash
cd web
npm ci
npm run dev
```

前端默认连接本地后端，访问 `http://localhost:5173/app/`。需要 mock 数据时显式开启：

```bash
VITE_USE_MOCK=true npm run dev
```

Vite 将 `/api` 代理到 `http://localhost:9527`。

## Microsoft Graph 权限

应用需要使用**应用程序权限**，不是委托权限。

| 权限 | 用途 |
|---|---|
| `User.ReadWrite.All` | 用户创建、编辑、删除、许可证分配 |
| `Directory.ReadWrite.All` | 目录对象、订阅 SKU、Service Principal、OAuth 授权 |
| `RoleManagement.ReadWrite.Directory` | 读取和变更 Entra ID 管理员角色 |
| `Domain.ReadWrite.All` | 读取、添加、验证、删除域名 |
| `Application.ReadWrite.All` | 应用注册、密钥新增/轮换/删除 |
| `Reports.Read.All` | Exchange、OneDrive、SharePoint 使用报告 |
| `Sites.FullControl.All` | SharePoint 站点/Drive 权限和健康检查 |
| `AuditLog.Read.All` | 可选；读取最后登录时间，缺失时仅显示 Unknown |

这些权限必须作为**应用程序权限**授予，并点击 **Grant admin consent**。`Directory.ReadWrite.All` 已覆盖目录读取，不需要再单独授予 `Application.Read.All`、`Organization.Read.All`、`RoleManagement.Read.Directory` 或 `Domain.Read.All`。

## 限制

- 不实现 MFA、条件访问、用户风险、邀请邮件发送和 Cloudflare DNS 写入。
- 定位为自托管管理工具，不作为多租户 SaaS 对外开放。
- 数据库结构使用 Hibernate `ddl-auto=update`；升级前请备份 `/data`。
- 从 H2 1.4 数据文件升级到当前 H2 2.x 前，请先导出或备份；旧数据文件不保证可直接打开。

## 文档

- [部署与 HTTPS](docs/https-deployment.md)
- [企业微信回调配置](docs/wechat-callback.md)
- [发布与回滚检查](docs/release-checklist.md)
- [安全策略](SECURITY.md)
- [参与开发](CONTRIBUTING.md)
- [第三方声明](THIRD_PARTY_NOTICES.md)

## License

[MIT](LICENSE)
