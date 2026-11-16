# O365 Admin Web

O365 Admin 的 React + TypeScript + Vite 前端。

## 开发

```bash
npm ci
npm run dev
```

默认使用 mock 数据，打开 `http://localhost:5173/app/`。

连接本地 Spring Boot：

```bash
VITE_USE_MOCK=false npm run dev
```

Vite 会把 `/api` 代理到 `http://localhost:9527`。

## 构建

```bash
npm run build
```

生产环境由根目录 `Dockerfile` 构建，并把 `dist` 复制到 Spring Boot 的 `/app/`；不需要单独的前端容器。

## E2E

```bash
# 启动 Demo 栈、运行 Playwright、结束后清理
./scripts/e2e-demo.sh

# 或对已有实例运行
E2E_BASE_URL=http://127.0.0.1:18082 npx playwright test
```

完整的部署和运行说明见根目录 [README](../README.md)。
