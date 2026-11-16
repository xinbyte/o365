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

```bash
docker compose -f deploy/docker-compose.yml up -d --build
```

访问 `http://<host>:18081/app/`。空库首次访问使用 **First-time setup** 创建管理员；邀请链接为 `/app/refer?inviteCd=...`。

更新、日志、停止：

```bash
docker compose -f deploy/docker-compose.yml up -d --build
docker compose -f deploy/docker-compose.yml logs -f backend
docker compose -f deploy/docker-compose.yml down
```

### 环境变量

| 变量 | 默认值 | 说明 |
|---|---|---|
| `APP_PORT` | `18081` | 宿主机端口 |
| `APP_CONTAINER_PORT` | `9527` | 容器端口；原生 TLS 设为 `8443` |
| `APP_MEMORY_LIMIT` | `1g` | 容器内存上限 |
| `APP_CPUS` | `2.0` | 容器 CPU 上限 |
| `TZ` | `UTC` | JVM/日志时区，如 `Asia/Shanghai` |
| `SESSION_COOKIE_SECURE` | `false` | 反代 HTTPS 时设为 `true` |
| `TLS_ENABLED` | `false` | 开启应用原生 TLS |
| `TLS_MODE` | `self-signed` | `self-signed` 或 `provided` |
| `TLS_KEY_STORE` | `/data/tls/o365.p12` | PKCS12 证书路径 |
| `TLS_KEY_STORE_PASSWORD` | `CHANGE_ME` | 证书密码，生产必须修改 |
| `TLS_KEY_STORE_TYPE` | `PKCS12` | keystore 类型 |
| `TLS_KEY_ALIAS` | `o365` | 证书别名 |
| `TLS_CN` | `o365.local` | 自签证书 CN |
| `TLS_DAYS` | `825` | 自签证书有效天数 |
| `JAVA_OPTS` | 空 | 留空使用镜像默认 JVM 参数 |
| `DB_POOL_MAX` | `5` | Hikari 最大连接数 |
| `DB_POOL_MIN` | `1` | Hikari 最小空闲连接数 |
| `TOMCAT_THREADS_MAX` | `100` | Tomcat 最大线程数 |
| `TOMCAT_THREADS_MIN_SPARE` | `10` | Tomcat 最小空闲线程数 |

### 注意事项

- `TLS_KEY_STORE_PASSWORD` 默认值仅用于测试，生产必须修改。
- `TLS_MODE=provided` 时，证书文件必须对容器内 UID `10001` 可读。
- 根文件系统只读，只有 `/data` 和 `/tmp` 可写；数据、证书和备份都在 `/data`。
- 使用 bind mount 时，需要让 UID `10001` 可写数据目录：
  ```bash
  sudo chown -R 10001:10001 /path/to/o365/data
  ```
- `APP_MEMORY_LIMIT` 建议不低于 `768m`；`JAVA_OPTS` 留空即可，手动覆盖时需保留合适的 `MaxRAMPercentage` 或设置 `-Xmx`。
- 公网部署必须使用 HTTPS 反代，并设置 `SESSION_COOKIE_SECURE=true`；不要直接暴露 `9527`。
- H2 只适合单实例；升级/迁移前备份 `/data`，不要同时运行多个实例。
- Demo 仅用于测试，不要使用 `admin / demo123` 作为生产凭据。

完整的 HTTPS、反代和原生 TLS 配置见 [`docs/https-deployment.md`](docs/https-deployment.md)。

### 完整 Compose

仓库已包含 `deploy/docker-compose.yml`，内容如下。该文件位于 `deploy/`，所以 `context: ..` 指向仓库根目录；如果保存到仓库根目录，请改为 `context: .`。

```yaml
services:
  backend:
    build:
      context: ..
      dockerfile: Dockerfile
    environment:
      SESSION_COOKIE_SECURE: "${SESSION_COOKIE_SECURE:-false}"
      TLS_ENABLED: "${TLS_ENABLED:-false}"
      TLS_MODE: "${TLS_MODE:-self-signed}"
      TLS_KEY_STORE: "${TLS_KEY_STORE:-/data/tls/o365.p12}"
      TLS_KEY_STORE_PASSWORD: "${TLS_KEY_STORE_PASSWORD:-CHANGE_ME}"
      TLS_KEY_STORE_TYPE: "${TLS_KEY_STORE_TYPE:-PKCS12}"
      TLS_KEY_ALIAS: "${TLS_KEY_ALIAS:-o365}"
      TLS_CN: "${TLS_CN:-o365.local}"
      TLS_DAYS: "${TLS_DAYS:-825}"
      TZ: "${TZ:-UTC}"
      JAVA_OPTS: "${JAVA_OPTS:-}"
      DB_POOL_MAX: "${DB_POOL_MAX:-5}"
      DB_POOL_MIN: "${DB_POOL_MIN:-1}"
      TOMCAT_THREADS_MAX: "${TOMCAT_THREADS_MAX:-100}"
      TOMCAT_THREADS_MIN_SPARE: "${TOMCAT_THREADS_MIN_SPARE:-10}"
    volumes:
      - o365-real-data:/data
    ports:
      - "${APP_PORT:-18081}:${APP_CONTAINER_PORT:-9527}"
    restart: unless-stopped
    mem_limit: "${APP_MEMORY_LIMIT:-1g}"
    cpus: "${APP_CPUS:-2.0}"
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

volumes:
  o365-real-data:
```

## Demo

```bash
docker compose -f deploy/docker-compose.demo.yml up -d --build
```

访问 `http://<host>:18082/app/`。

```text
用户名：admin
密码：demo123
```

Demo 固定使用 `SPRING_PROFILES_ACTIVE=demo` 和 `DEMO_MODE_ENABLED=true`，只读写本地快照数据，不调用 Microsoft Graph；不要用于生产。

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

Vite 将 `/api` 代理到 `http://localhost:9527`。生产构建：

```bash
cd web
npm run build
```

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
