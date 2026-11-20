# O365 Admin Web

O365 Admin 的 React + TypeScript + Vite 前端。

## 开发

```bash
npm ci
npm run dev
```

前端默认连接本地 Spring Boot，打开 `http://localhost:5173/app/`。

只使用 mock 数据：

```bash
VITE_USE_MOCK=true npm run dev
```

Vite 会把 `/api` 代理到 `http://localhost:9527`。

## 构建

```bash
VITE_USE_MOCK=false VITE_API_BASE=/api/v1 npm run build
```

完整 jar 使用根目录的 `scripts/build-jar.sh`；运行镜像使用 `scripts/build-image.sh` 构建并推送。两者都不是安装步骤。

## Icons

- Domain icons live in `src/components/icons.tsx` and share a 24px grid, 1.75px stroke, round joins and `currentColor`.
- Use `14–17px` inside buttons/rows, `20–22px` in KPI/empty states, and `32px` only for the brand mark.
- Generic actions use Lucide; avoid mixing another icon family into navigation or KPI cards.
- Keep one metaphor per object: tenant, users, license, domain, application, invitation, audit, graph, report, settings.

## E2E

```bash
# 启动 Demo 栈、运行 Playwright、结束后清理
./scripts/e2e-demo.sh

# 或对已有实例运行
E2E_BASE_URL=http://127.0.0.1:18082 npx playwright test
```

完整的部署和运行说明见根目录 [README](../README.md)。
