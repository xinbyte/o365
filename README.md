# O365 Admin

个人/内部使用的 Microsoft 365 多租户管理面板。Spring Boot + React，通过 Microsoft Graph 管理租户、用户、许可证、域名、应用、邀请和报表。

## 特性

- 单容器：Spring Boot 同时提供 React `/app/` 和 API `/api/v1`
- 多租户：租户创建、同步、健康状态、密钥管理
- 用户：搜索、分页、创建、启用/禁用、删除、完整资料编辑、管理员角色、许可证
- 域名、应用凭据、邀请码、报表、审计、通知、Job Center
- 会话登录、RBAC（ADMIN/OPERATOR/VIEWER）、Step-up、限流、Origin/Referer 校验、CSP
- 默认 H2 文件数据库；容器数据持久化在 `/data`
- Demo 模式，无需真实租户即可体验 UI

## Docker 安装

安装端只拉取已发布的运行镜像，不编译源码：

```bash
docker compose -f deploy/docker-compose.yml pull
docker compose -f deploy/docker-compose.yml up -d
```

默认镜像为 `vanyouseea/o365:latest`。如使用自己的 Docker Hub，修改 [`deploy/docker-compose.yml`](deploy/docker-compose.yml) 中的 `image`。

访问 `http://<host>:18081/app/`。空库首次访问使用 **First-time setup** 创建管理员；邀请链接为 `/app/refer?inviteCd=...`。

更新、日志、停止：

```bash
docker compose -f deploy/docker-compose.yml pull
docker compose -f deploy/docker-compose.yml up -d
docker compose -f deploy/docker-compose.yml logs -f backend
docker compose -f deploy/docker-compose.yml down
```

### 配置

直接修改 [`deploy/docker-compose.yml`](deploy/docker-compose.yml)，不需要额外的 `.env` 文件。

常用项：

| 位置 | 默认值 | 说明 |
|---|---|---|
| `ports` | `"18081:9527"` | 宿主机端口；原生 TLS 改为 `"18443:8443"` |
| `mem_limit` | `1g` | 容器内存上限 |
| `cpus` | `2.0` | 容器 CPU 上限 |
| `environment.TZ` | `UTC` | 时区，如 `Asia/Shanghai` |
| `environment.SESSION_COOKIE_SECURE` | `false` | 反向代理 HTTPS 时改为 `true` |
| `environment.TLS_ENABLED` | `false` | 开启应用原生 TLS |
| `volumes` | `o365-real-data:/data` | 数据、证书和备份目录 |

### HTTPS

建议用 Nginx/Caddy 终止 TLS。把 `deploy/docker-compose.yml` 中的 `SESSION_COOKIE_SECURE` 改为 `"true"`，然后重启 Compose。

反向代理、原生 TLS 和证书配置见 [`docs/https-deployment.md`](docs/https-deployment.md)。

## Demo

```bash
docker compose -f deploy/docker-compose.demo.yml pull
docker compose -f deploy/docker-compose.demo.yml up -d
```

访问 `http://<host>:18082/app/`。

```text
用户名：admin
密码：demo123
```

Demo 只读写本地快照数据，不调用 Microsoft Graph；不要用于生产。

## 构建

构建不是安装步骤，仅用于发布新版本。

```bash
# 构建本地 jar（Node + Maven + JDK）
./scripts/build-jar.sh

# 构建运行镜像并推送 Docker Hub
docker login
IMAGE=your-dockerhub-user/o365:latest ./scripts/build-image.sh
```

`build-image.sh` 使用多阶段 Dockerfile：Node/Maven 只在构建阶段出现，最终镜像只保留 JRE 和 jar。

## 开发

依赖：

- JDK 11
- Maven 3.6+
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

默认使用 mock 数据，访问 `http://localhost:5173/app/`。

连接本地后端：

```bash
VITE_USE_MOCK=false npm run dev
```

Vite 将 `/api` 代理到 `http://localhost:9527`。

## Microsoft Graph 权限

应用需要使用**应用程序权限**，不是委托权限。

| 权限 | 用途 |
|---|---|
| `User.ReadWrite.All` | 用户管理 |
| `Directory.ReadWrite.All` | 目录、用户、域名 |
| `RoleManagement.ReadWrite.Directory` | 管理员角色 |
| `Domain.ReadWrite.All` | 域名操作 |
| `Reports.Read.All` | Exchange/OneDrive 使用报告 |
| `Application.Read.All` | 应用与密钥信息 |
| `Application.ReadWrite.All` | 密钥轮换/新增 |
| `Sites.FullControl.All` | SharePoint/OneDrive 健康检查 |

部分旧流程可能还需要 `User.ManageIdentities.All`。

## 限制

- 不实现 MFA、条件访问、用户风险、邀请邮件发送和 Cloudflare DNS 写入。
- 定位为个人/内部管理工具，不作为多租户 SaaS 对外开放。

## 文档

- [部署与 HTTPS](docs/https-deployment.md)
- [功能状态与后端对接](docs/frontend-backend-status-2026-11.md)
- [发布与回滚检查](docs/release-checklist-2026-11.md)
- [微信登录回调配置](docs/配置微信响应.docx)

## License

[MIT](LICENSE)
