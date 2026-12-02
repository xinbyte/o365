# 部署与 HTTPS

> 最后更新：2026-11-16  
> 默认镜像：单容器，Spring Boot 同时提供 `/api/v1` 和 React `/app/`  
> 结论：HTTPS 默认由反向代理终止；程序本身默认只提供 HTTP，可选开启原生 TLS（已有证书或自签证书）。本文以 Docker Compose 为例；直接运行 jar 时，反向代理目标同样是 `127.0.0.1:9527`。

---

## 1. 单容器架构

前端和后端已经打包进同一个镜像：

```text
Browser
  │ HTTPS :443
  ▼
Nginx / Caddy / Traefik
  │ HTTP
  ▼
o365 容器 :9527
  ├── /app/       React 管理界面
  ├── /api/v1/    Spring Boot API
  └── /           302 → /app/
```

安装端只拉取已发布的运行镜像，不执行 Maven/npm 编译。

默认 Compose 只有一个服务：

```bash
sudo install -d -m 700 -o 10001 -g 10001 ./data
docker compose -f deploy/docker-compose.yml pull
docker compose -f deploy/docker-compose.yml up -d
```

`deploy/docker-compose.yml` 默认使用仓库根目录的 `./data` 作为宿主机 bind mount，可以通过 `O365_DATA_DIR` 覆盖。容器内运行用户是 UID/GID `10001`，宿主机目录必须对该 UID 可写。

直接访问：

```text
http://<host>:18081/app/
http://<host>:18081/          # 302 → /app/
```

通过外部 Nginx 提供 HTTPS 时使用：

```text
https://<host>/app/
https://<host>/               # 302 → /app/
```

此时把 `SESSION_COOKIE_SECURE` 改为 `"true"`。

空库首次访问 `/app/` 时使用 **First-time setup** 创建管理员。邀请链接使用 `/app/refer?inviteCd=...`。

默认端口绑定到所有网卡，方便局域网测试。生产环境建议只让反向代理访问该端口，或者用防火墙限制来源。

### 从旧 named volume 迁移到宿主机目录

旧版默认卷名是 `deploy_o365-real-data`。升级时先停止容器，复制数据，再重建：

```bash
docker compose -f deploy/docker-compose.yml stop backend
sudo install -d -m 700 -o 10001 -g 10001 ./data
sudo cp -a /var/lib/docker/volumes/deploy_o365-real-data/_data/. ./data/
docker compose -f deploy/docker-compose.yml up -d --force-recreate
```

确认新容器数据正常后再手动处理旧卷。不要在确认前执行 `docker volume rm deploy_o365-real-data`。

---

## 2. 默认模式：反向代理终止 TLS（推荐）

### Nginx 示例

```nginx
server {
  listen 443 ssl;
    http2 on;
  server_name o365.example.com;

  ssl_certificate     /etc/letsencrypt/live/o365.example.com/fullchain.pem;
  ssl_certificate_key /etc/letsencrypt/live/o365.example.com/privkey.pem;

  add_header Strict-Transport-Security "max-age=31536000; includeSubDomains" always;

  location / {
    proxy_pass http://127.0.0.1:18081;
    proxy_http_version 1.1;
    proxy_set_header Host $host;
    proxy_set_header X-Forwarded-Host $host;
    proxy_set_header X-Forwarded-Port 443;
    proxy_set_header X-Forwarded-For $remote_addr;
    proxy_set_header X-Forwarded-Proto https;
  }
}

server {
  listen 80;
  server_name o365.example.com;
  return 301 https://$host$request_uri;
}
```

### Caddy 示例

```caddy
o365.example.com {
  reverse_proxy 127.0.0.1:18081
}
```

### 关键点

- Compose 默认按直接 HTTP 安全部署：

```yaml
FORWARD_HEADERS_STRATEGY: "none"
TRUST_FORWARDED_HEADERS: "false"
```

- 通过反向代理终止 TLS 时，必须改为：

```yaml
FORWARD_HEADERS_STRATEGY: "framework"
TRUST_FORWARDED_HEADERS: "true"
```

这样 `request.isSecure()`、重定向、HSTS 和 `SameOriginFilter` 的 origin 校验都会按原始 HTTPS 请求处理。
- 反向代理必须覆盖（不是追加）这些头；Nginx 示例已包含 `X-Forwarded-Port 443`。缺少 `X-Forwarded-Port` 时，某些代理组合可能让后端仍看到容器端口，从而让写请求返回 `403 ORIGIN_REJECTED`。
- 不要在没有可信反向代理时启用 `TRUST_FORWARDED_HEADERS`，否则客户端可以伪造来源 IP，绕过基于地址的限流。
- Session Cookie 通过 Tomcat CookieProcessor 设置 `SameSite=Lax`。
- Session Cookie 的 `Secure` 标记由应用显式控制。默认 `SESSION_COOKIE_SECURE=false`；通过外部 Nginx HTTPS 部署时改为 `"true"`。修改后执行：

```bash
docker compose -f deploy/docker-compose.yml up -d
```

如果仍用 `http://` 访问，请不要打开该选项，否则浏览器不会回传会话 Cookie。
- HSTS 建议在反代层配置；Spring Boot 在 `request.isSecure()` 时也会返回 HSTS。

---

## 3. 可选模式：程序原生 TLS

程序默认 `TLS_ENABLED=false`，只监听 HTTP `9527`。

开启后监听 `8443`，使用 `application-tls.properties`：

```properties
server.port=8443
server.ssl.enabled=true
server.ssl.key-store=file:${TLS_KEY_STORE}
server.ssl.key-store-password=${TLS_KEY_STORE_PASSWORD}
server.ssl.key-store-type=${TLS_KEY_STORE_TYPE:PKCS12}
server.ssl.key-alias=${TLS_KEY_ALIAS:o365}
server.servlet.session.cookie.secure=true
```

容器入口脚本会在 `TLS_ENABLED=true` 时自动追加 `tls` profile。

### 3.1 使用已有证书

Spring Boot 3 建议使用 PKCS12。把 PEM 转成 PKCS12：

```bash
openssl pkcs12 -export \
  -in fullchain.pem \
  -inkey privkey.pem \
  -out o365.p12 \
  -name o365 \
  -passout env:TLS_KEY_STORE_PASSWORD
```

运行：

```bash
docker run --rm \
  -p 18443:8443 \
  -v "$PWD/data:/data" \
  -v "$PWD/tls:/tls:ro" \
  -e TLS_ENABLED=true \
  -e TLS_MODE=provided \
  -e TLS_KEY_STORE=/tls/o365.p12 \
  -e TLS_KEY_STORE_PASSWORD='set-a-strong-password' \
  -e TLS_KEY_ALIAS=o365 \
  xinb/o365:2.1.1
```

访问：

```text
https://<host>:18443/app/
```

### 3.2 默认自签证书

`TLS_ENABLED=true` 且未提供证书时，使用 `TLS_MODE=self-signed`：

```bash
docker run --rm \
  -p 18443:8443 \
  -v "$PWD/data:/data" \
  -e TLS_ENABLED=true \
  -e TLS_MODE=self-signed \
  -e TLS_CN=o365.local \
  -e TLS_KEY_STORE_PASSWORD='set-a-strong-password' \
  xinb/o365:2.1.1
```

首次启动会在 `/data/tls/o365.p12` 生成自签证书并持久化。容器重建后复用同一证书。

自签证书只建议用于：

- 局域网
- 内网测试
- 临时环境

公网使用自签证书会出现浏览器警告。不要把一个固定私钥打包进镜像。

### 3.3 使用 Compose 开启原生 TLS

直接编辑 `deploy/docker-compose.yml`：

```yaml
    ports:
      - "18443:8443"
    environment:
      TLS_ENABLED: "true"
      TLS_MODE: "self-signed"
      TLS_KEY_STORE_PASSWORD: "set-a-strong-password"
```

然后启动：

```bash
docker compose -f deploy/docker-compose.yml up -d
```

访问：

```text
https://<host>:18443/app/
```

### 3.4 Compose 配置

直接修改 `deploy/docker-compose.yml`，不需要额外 `.env` 文件。

| 配置项 | 默认值 | 说明 |
|---|---|---|
| `ports` | `"18081:9527"` | 宿主机/容器端口；原生 TLS 用 `"18443:8443"` |
| `environment.FORWARD_HEADERS_STRATEGY` | `"none"` | 直接 HTTP 保持 `"none"`；反代终止 TLS 时改为 `"framework"` |
| `environment.TRUST_FORWARDED_HEADERS` | `"false"` | 只应在可信反代后改为 `"true"` |
| `mem_limit` | `1g` | 容器内存上限 |
| `cpus` | `2.0` | 容器 CPU 上限 |
| `environment.SESSION_COOKIE_SECURE` | `"false"` | 外部 Nginx HTTPS 时改为 `"true"` |
| `environment.TLS_ENABLED` | `"false"` | 是否开启原生 TLS |
| `environment.TLS_MODE` | `"self-signed"` | `self-signed` 或 `provided` |
| `environment.TLS_KEY_STORE` | `/data/tls/o365.p12` | PKCS12 路径 |
| `environment.TLS_KEY_STORE_PASSWORD` | 空 | 开启 TLS 前必须设置为强密码，否则容器拒绝启动 |
| `environment.TLS_KEY_STORE_TYPE` | `"PKCS12"` | keystore 类型 |
| `environment.TLS_KEY_ALIAS` | `"o365"` | 证书别名 |
| `environment.TLS_CN` | `"o365.local"` | 自签证书 CN |
| `environment.TLS_DAYS` | `"825"` | 自签证书有效天数 |
| `environment.TZ` | `"UTC"` | JVM/日志时区，如 `"Asia/Shanghai"` |
| `volumes` | `${O365_DATA_DIR:-../data}:/data` | 宿主机数据目录、证书和备份；`../data` 即仓库根目录 `./data` |

### 3.5 资源与运行参数

Compose 默认已经启用：

- 运行用户 `o365`，UID/GID `10001`，Java 进程不以 root 运行
- 容器内存上限 `1g`，CPU 上限 `2.0`
- 只读根文件系统，`/tmp` 使用 64 MB tmpfs
- `no-new-privileges`
- Docker 日志轮转：单文件 10 MB，保留 3 个
- `stop_grace_period: 30s`，配合 Spring Boot graceful shutdown

镜像内置 JVM 默认参数：

```text
-XX:MaxRAMPercentage=70
-XX:InitialRAMPercentage=20
-XX:+UseG1GC
-XX:+ExitOnOutOfMemoryError
-Dfile.encoding=UTF-8
-Djava.awt.headless=true
-Duser.timezone=${TZ}
```

如需覆盖 JVM 参数，可在 Compose 的 `environment` 中添加 `JAVA_OPTS`。

使用宿主机 bind mount 时，需要让 UID `10001` 可写数据目录：

```bash
sudo install -d -m 700 -o 10001 -g 10001 ./data
# 已有数据目录只修正所有权：
sudo chown -R 10001:10001 ./data
```

如果使用 `TLS_MODE=provided`，证书文件也必须对 UID `10001` 可读。只读根文件系统意味着应用只能写 `/data` 和 `/tmp`；自定义部署时请保留这两个可写路径。

---

## 4. 验证

默认 HTTP：

```bash
curl -I http://127.0.0.1:18081/app/
curl -I http://127.0.0.1:18081/api/v1/auth/me
```

原生 TLS：

```bash
curl -kI https://127.0.0.1:18443/app/
```

检查容器健康状态：

```bash
docker inspect --format '{{.State.Health.Status}}' <container>
```

---

## 5. 安全清单

- 生产环境公网只开放反代 `443`
- 局域网测试可保留 `18081` 对所有网卡开放；测试结束后用防火墙限制来源
- 开启原生 TLS 时必须设置 `TLS_KEY_STORE_PASSWORD`，不能留空或使用示例值
- 自签证书只用于内网/测试
- 证书文件不要提交到 Git
- 备份 `data/` 和 TLS keystore
- 反代层开启 HSTS 和 HTTP→HTTPS 跳转
