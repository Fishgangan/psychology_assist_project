# 心屿 · 小鱼鱼 · 前端

配套后端：[仓库根目录 README](../README.md)。

## 技术栈

React 19 + Vite + TypeScript + Tailwind CSS 4 + zustand + react-router。

流式用 `@microsoft/fetch-event-source`：后端流式接口是 **POST + JSON body**，原生 `EventSource` 只支持 GET。

## 目录

```
src/
├── api/          # http 封装（token、Result 解包、认证失效跳登录）、SSE、各业务接口
├── features/
│   ├── auth/     # 登录 / 注册
│   ├── chat/     # 会话列表、消息流、输入框、情绪侧栏
│   ├── settings/ # 个人资料、修改密码、头像上传
│   └── admin/    # 概览、用户、会话
├── components/   # Avatar 等通用组件
├── stores/       # zustand：auth
├── router/       # RequireAuth / RequireAdmin
├── lib/          # 时间格式化
└── types/        # 与后端 DTO 对齐的类型
```

## 本地运行

```bash
npm install
npm run dev      # http://localhost:5173
```

后端起在 `8080`。开发期 `/api` 与 `/uploads` 由 vite 代理转发，浏览器看到同源请求，不用配 CORS。

> 改了 `vite.config.ts`（比如加代理）必须重启 `npm run dev`，热更新不会重新加载配置。

## 已完成

**P0**

- 登录 / 注册（含昵称、手机号、生日、性别等选填项）
- 会话列表（新建、切换、删除）
- 聊天：流式输出、历史加载、错误重试
- AI 气泡 Markdown 渲染；会话标题取第一句

**P1**

- 会话重命名
- 情绪侧栏：标签 / 风险等级 / 关键词 / 建议
- 失败重试（重发上一次请求）

**P2**

- 管理端：概览统计 + 风险分布、用户管理、会话详情
- 设置弹窗：资料、密码、头像上传
- 头像与昵称显示在消息气泡上（AI 侧固定「小鱼鱼」）
- 认证失效自动回登录页

## 待做

- 暗色模式、移动端适配
- 情绪趋势图
- 引用溯源展示（等后端）

## Docker

```bash
docker build -t psy-web .
```

镜像内用 nginx 托管 `dist`，并把 `/api`、`/uploads` 反代到 `backend:8080`（见 `nginx.conf`）。
