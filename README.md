# 心屿 · 小鱼鱼

一个面向真实业务约束的心理健康 AI 助手：**Spring Boot 后端 + React 前端 + RAG 检索**，
从「能对话」做到「安全、可降级、可运维、能部署」。

> 小助手叫**小鱼鱼**，它不会主动做自我介绍，但你问起时它会告诉你的。

## 功能概览

**用户端**

- 注册 / 登录 / 退出（JWT + Redis 黑名单，登出即失效）
- 个人设置：昵称、生日、性别、头像上传、修改密码
- 会话管理：新建、重命名、删除、历史消息
- 流式对话：SSE 逐字输出、断线可重试、回复可重新生成
- 引用溯源：需要检索时，回答下方标注「参考」出处（文档 + 章节）
- 情绪侧栏：会话情绪标签、风险等级、关键词与建议
- 知识问答：需要时自动检索语料，闲聊与危机场景不检索

**管理端**（`user_type = 2` 可见）

- 概览：用户 / 会话 / 消息 / AI 回复统计 + 风险分布
- 用户：搜索、禁用、重置密码、查看详情
- 会话：按用户/风险过滤、查看完整对话

## 架构要点

| 主题 | 做法 |
|---|---|
| **安全** | JWT + 黑名单（登出/改密即失效，token 带 `jti` 防重复）；`@CheckSessionOwner` 防水平越权、`@RequireAdmin` 防垂直越权、双切面纵深防御 |
| **流式** | Reactor `Flux` + SSE；JDBC 等阻塞调用放 `boundedElastic`；监听 `CANCEL` 处理断连 |
| **记忆** | 四层：Store（Redis 双 key）/ Compactor（增量压缩）/ Assembler（拼 messages）/ Service；摘要双写 MySQL 作真源 |
| **情绪** | 消息级标签 + 会话级 11 字段 JSON；`riskLevel` 与描述同源枚举 |
| **风险** | 由模型判定 `risk + riskSubject(self/other/quote)`，按主体分流话术；**不用关键词词表**（分不清“跳楼机”和真实求助） |
| **RAG** | 条件检索 → Query 改写 → 召回 10 → rerank（bge-reranker）→ 来源优先级 → 去重/截断/900 字上限 → 注入；回答附出处（M7） |
| **降级** | 判定挂→不检索、检索挂→不注入、rerank 挂→向量顺序、Redis 挂→放行；索引与向量都能自愈重建 |
| **数据** | 列表页固定查询次数（`IN + GROUP BY`）、局部更新避免置空、大字段不进列表 |

## 技术栈

| 层 | 技术 |
|---|---|
| 后端 | Java 21、Spring Boot 3.4.1、Spring Security、MyBatis-Plus |
| AI | Spring AI 1.0.3、DashScope（对话）、SiliconFlow（embedding / rerank） |
| 数据 | MySQL 8、Redis Stack（记忆 / 黑名单 / 向量库） |
| 前端 | React 19、Vite、TypeScript、Tailwind CSS 4、zustand、react-router |
| 部署 | Docker Compose（nginx + backend + mysql + redis），2 核 4G 云服务器 |

## 项目结构

```
.
├── src/main/java/...        # 后端
│   ├── AIService/           # 对话编排、前置判定、Prompt、记忆分层
│   ├── rag/                 # 检索、rerank、切块、入库、索引初始化
│   ├── controller/          # 用户 / 对话 / 管理端
│   ├── service/             # 业务与情绪分析
│   └── util/                # JWT、过滤器、上下文
├── frontend/                # React 前端（api / features / stores / router）
├── deploy/                  # docker-compose、.env 模板、maven 镜像配置
├── docs/                    # PRD、架构、部署、RAG 基线、社区草案
└── Dockerfile               # 后端多阶段构建
```

## 快速启动（本地）

### 前置

- JDK 21、Maven 3.9+
- Node.js 20+
- MySQL 8、Redis Stack（需支持向量检索）

### 1. 环境变量

必需的三个密钥 + 两个数据源密码（`:` 后是默认值，本地不填就用默认）：

| 变量 | 必填 | 默认 | 说明 |
|---|---|---|---|
| `MYSQL_HOST` | 否 | `localhost` | compose 里注入 `mysql` |
| `MYSQL_PORT` | 否 | `3306` | |
| `MYSQL_DATABASE` | 否 | `mental_health_assist` | |
| `MYSQL_USERNAME` | 否 | `root` | |
| `MYSQL_PASSWORD` | **是** | — | 数据库密码，缺了启动失败 |
| `REDIS_HOST` | **是** | — | Redis 地址，缺了启动失败 |
| `REDIS_PORT` | 否 | `6379` | |
| `REDIS_PASSWORD` | **是** | — | Redis 密码，缺了启动失败 |
| `DASHSCOPE_API_KEY` | **是** | — | 对话 / 情绪模型 |
| `SILICONFLOW_API_KEY` | **是** | — | embedding + rerank |
| `JWT_SECRET_KEY` | **是** | — | 签发 token，建议 32 位以上随机串 |
| `UPLOAD_DIR` | 否 | `uploads` | 头像落盘目录，容器里为 `/app/uploads` |

参数类配置（有默认值，一般不用动）：

| 配置项 | 默认 | 含义 |
|---|---|---|
| `memory.window` | 30 | 记忆里保留的原始消息条数 |
| `memory.compact.threshold` / `keep` | 30 / 10 | 满 30 条触发压缩，压缩后保留 10 条 |
| `rag.recall-top-k` | 10 | 向量粗召回条数，交给 rerank |
| `rag.rerank.enabled` | true | 关掉则直接用向量顺序 |
| `rag.rerank.timeout-ms` | 3000 | rerank 超时，超时降级不阻塞 |
| `app.upload.dir` | `uploads` | 同 `UPLOAD_DIR` |

### 2. 建库 + 起 Redis

```sql
CREATE DATABASE mental_health_assist DEFAULT CHARACTER SET utf8mb4;
```

Redis 建议用 Redis Stack（带 search 模块）：

```bash
docker run -d --name redis-stack -p 6379:6379 \
  -v redis-data:/data -e REDIS_ARGS="--appendonly yes --requirepass 你的密码" \
  redis/redis-stack:latest
```

向量索引**不需要手动建**：应用启动时 `RagIndexInitializer` 会检查并创建，语料也会自动灌入。

### 3. 后端

```bash
mvn -o spring-boot:run      # http://localhost:8080
```

### 4. 前端

```bash
cd frontend
npm install
npm run dev                 # http://localhost:5173
```

开发期 `/api` 与 `/uploads` 由 vite 代理到 8080，同源，不用配 CORS。

## Docker 部署

一台服务器四容器（nginx / backend / mysql / redis），完整步骤见
**[docs/DEPLOY.md](docs/DEPLOY.md)**：

```bash
git clone <repo> psy && cd psy/deploy
cp .env.example .env && vi .env
docker compose up -d --build
```

## 接口一览

受保护接口需带 `Authorization: Bearer <JWT>`。

**用户**

| 方法 | 路径 | 说明 |
|---|---|---|
| `POST` | `/api/user/login` | 登录并签发 JWT |
| `POST` | `/api/user/add` | 注册 |
| `GET` | `/api/user/current` | 当前用户资料 |
| `POST` | `/api/user/update` | 局部更新资料 |
| `POST` | `/api/user/updatePassword` | 修改密码 |
| `POST` | `/api/user/avatar` | 上传头像（multipart） |
| `POST` | `/api/user/logout` | 登出（写黑名单） |

**对话**

| 方法 | 路径 | 说明 |
|---|---|---|
| `POST` | `/api/psychological-chat/session/start` | 新建会话 |
| `POST` | `/api/psychological-chat/stream` | SSE 流式回复 |
| `GET` | `/api/psychological-chat/sessions` | 会话列表 |
| `PUT` | `/api/psychological-chat/sessions/{id}` | 重命名 |
| `DELETE` | `/api/psychological-chat/sessions/{id}` | 删除 |
| `GET` | `/api/psychological-chat/session/{id}/messages` | 消息列表 |
| `GET` | `/api/psychological-chat/sessions/{id}/emotion` | 会话情绪 |

**管理端**（`@RequireAdmin`）

`/api/admin/users`、`/users/{id}`、`/users/{id}/status`、`/users/{id}/reset-password`、
`/sessions`、`/sessions/{id}`、`/stats/overview`、`/stats/risk`

## 文档

| 文档 | 内容 |
|---|---|
| [docs/PRD.md](docs/PRD.md) | 需求与验收标准 |
| [docs/PROJECT_OUTLINE.md](docs/PROJECT_OUTLINE.md) | 架构、数据模型、规则与决策记录 |
| [docs/DEPLOY.md](docs/DEPLOY.md) | 部署与运维、故障速查 |
| [docs/rag-baseline.md](docs/rag-baseline.md) | 检索基线用例与 A/B 数据 |
| [docs/screen-baseline.md](docs/screen-baseline.md) | 前置判定基线与模型对比（含首字延迟拆解） |
| [docs/RAG_SOURCES.md](docs/RAG_SOURCES.md) | 语料来源与许可 |
| [docs/COMMUNITY.md](docs/COMMUNITY.md) | 匿名社区设计草案（未实现） |
| [docs/CODE_STYLE.md](docs/CODE_STYLE.md) | 个人代码规范 |

## 已知限制

- 没有真实用户数据，效果验证靠人工构造用例与 A/B 表；
- Redis 只是加速层，JWT 黑名单丢失会导致已登出 token 短暂复活；
- 上传的头像存本地磁盘，容器重建需依赖 volume；
- 无 HTTPS / 域名（当前用 IP 访问）；
- 首字延迟 4~6 秒：**主要由 provider 排队与主模型"思考"决定**，应用侧已优化到架构地板（见 `docs/screen-baseline.md`）；
- Redis `6379` 与 RedisInsight `8001` 映射到公网，需在云控制台用安全组限制来源 IP。

## 下一步

**路线图与状态的唯一来源是 [docs/PRD.md §10](docs/PRD.md)**，这里不再重复维护。

当前阶段：**功能迭代已停止**（M7 引用溯源完成）。剩余为工程化与可选方向：
压缩防重入锁、检索增量灌库（语料 > 500 块时再做）、Flyway/CI、可观测性。详见 PRD §10 与
`docs/PROJECT_OUTLINE.md §11 已知问题`。

## 免责声明

本项目用于技术研究与工程实践，不构成医疗诊断、治疗或危机干预建议。
真实上线前应完成安全评审、隐私合规评估与专业心理服务流程建设。
