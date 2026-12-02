# 发布与回滚检查

> 版本：`2.1.1`
>
> 适用范围：源码发布、Docker 镜像发布、自托管升级

## 1. 构建与测试

要求 JDK 17、Maven 3.9+、Node.js 22。

```bash
cd web
npm ci
npm run build
npm audit --omit=dev

cd ..
mvn -B verify
docker build -t xinb/o365:2.1.1 .
docker compose -f deploy/docker-compose.yml config
```

发布前必须确认：

- 干净 clone 能完成 `npm ci && npm run build`。
- `docker build` 能从干净上下文完成。
- `mvn verify` 通过。
- `npm audit --omit=dev` 没有 high/critical 生产依赖漏洞。

## 2. 源码与凭据检查

- 仓库当前树和 Git 历史中没有真实密钥、Token、私钥库、个人邮箱或租户管理员账号。
- 不要在旧历史仍包含 `apps.csv`、`hqr.jks` 或真实租户凭据时把仓库/tags 推送到公开 GitHub。
- 如果要发布公开仓库，请从当前干净源码快照创建全新历史，或先完成敏感历史清理和凭据轮换。
- 没有提交 `.env`、`apps.csv`、`export_app_info.csv`、`*.p12`、`*.jks`、`*.key`、`*.pem`、数据库文件或备份。
- Settings 中的敏感值不会被导出到日志或前端。
- 首次初始化完成后确认 `GLOBAL_REG=N`。
- 新建 Microsoft 365 用户必须提供独立密码，不再使用共享默认密码。
- 开启 TLS 时必须设置 `TLS_KEY_STORE_PASSWORD`，不能使用固定默认值。
- 备份数据库时必须同时确认至少一个管理员密码可用；DEK 由管理员密码包裹，全部密码丢失后已加密数据不可恢复。
- 启用企业微信登录审批前必须填写 `WX_APPROVER_IDS`；空审批人会拒绝登录，不再广播给全员。

## 3. 部署检查

- 生产环境通过 HTTPS 反向代理访问，`SESSION_COOKIE_SECURE=true`，并设置 `FORWARD_HEADERS_STRATEGY=framework`、`TRUST_FORWARDED_HEADERS=true`。
- 直接 HTTP 部署保持 `FORWARD_HEADERS_STRATEGY=none`、`TRUST_FORWARDED_HEADERS=false`，不要信任客户端提供的代理头。
- 公网只暴露反向代理的 443；不要直接暴露 `18081`。
- 反向代理会覆盖而不是追加客户端提供的 `X-Forwarded-For`。
- `/data` 已挂载到宿主机持久目录（默认 `./data`，可用 `O365_DATA_DIR` 覆盖），并纳入备份。
- 数据库、TLS keystore 和备份目录权限只允许运行用户访问。
- 空库首次初始化在受控网络中完成，完成后确认 setup 已关闭。

## 4. 镜像发布

- 使用不可变版本 tag，例如 `2.1.1`；不要只发布 `latest`。
- 记录镜像 digest。
- 在干净主机上验证：

```bash
docker compose -f deploy/docker-compose.yml pull
docker compose -f deploy/docker-compose.yml up -d
```

- 验证 `/app/`、登录、租户列表和只读 smoke。
- 验证新增关键流程：
  - 单租户 Sync 与 Sync all，Job Center 进度和结果；
  - 租户归档、归档列表、取消归档，以及首页/历史/通知排除；
  - O365 v1 CSV 预览和导入；
  - 用户列表与管理员列表显示全部已激活目录角色；
  - 有订阅但 SPO 不可用与无 SPO 订阅两种状态；
  - 空库首次启动后 `ta_master_cd` 已包含 `SEARCH_ROLE_*` 和报告配置；
  - 租户 Usage 页面能读取 Graph 使用报告，而不是全部显示不可用。
- 确认 `latest` 指向本次发布版本，而不是旧镜像。
- 记录镜像 digest、Git commit 和回滚镜像 tag。

## 5. 回滚

1. 保留上一版镜像 tag 和宿主机 `./data`（或 `O365_DATA_DIR`）备份。
2. 回滚 Compose 中的镜像 tag 或 `git checkout` 上一版 `deploy/`。
3. 重启：

```bash
docker compose -f deploy/docker-compose.yml up -d --force-recreate
```

4. 验证 `/app/`、登录和核心只读接口。
5. 如果跨越 H2 1.4 → 2.x，不要直接用旧数据文件回滚；先按备份恢复流程处理。

## 6. 已知限制

- 不实现 MFA、条件访问、用户风险、邀请邮件和 Cloudflare DNS 写入。
- 没有内置备份调度；依赖外部卷备份。
- H2 使用 `ddl-auto=update`，不是完整迁移工具。
- 公网部署仍建议放在 VPN、零信任网关或 IP 白名单之后。
