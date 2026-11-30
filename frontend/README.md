# 心屿 · 前端（P0）

配套后端：[`project_psychology_health_assist`](../README.md)。

## 技术栈

React 19 + Vite + TypeScript + Tailwind CSS 4 + zustand + react-router。
流式用 `@microsoft/fetch-event-source`（后端是 POST + JSON，原生 `EventSource` 只支持 GET）。

## 目录

```
src/
├── api/          # http 封装（token、Result 解包）、SSE、各业务接口
├── features/     # auth（登录/注册）、chat（会话+消息+输入框）
├── components/   # 预留：通用 UI
├── hooks/        # 预留：可复用 hooks
├── stores/       # zustand：auth
├── router/       # 登录守卫
├── lib/          # 格式化等工具
└── types/        # 与后端 DTO 对齐的类型
```

## 本地运行

```bash
npm install
npm run dev      # http://localhost:5173
```

后端先起在 `8080`。开发期通过 vite 代理转发 `/api`，浏览器看到的是同源请求，不用配 CORS。

## 已完成

**P0**

- 登录 / 注册
- 会话列表（新建、切换、删除）
- 聊天：流式输出、历史消息加载、错误提示
- AI 气泡 Markdown 渲染；会话标题取第一句

**P1**

- 会话重命名（侧栏 hover → 改名 → 回车）
- 情绪侧栏：标签 / 风险等级 / 关键词 / 建议（宽屏显示）
- 失败重试：错误条上「重试」按钮重发上一次请求

## 待做

- P2：管理端（用户 / 会话 / 风险看板）
- P3：暗色模式、移动端、打字机动画、情绪趋势图
