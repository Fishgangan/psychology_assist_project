# 项目提纲：心理健康 AI 助手（project_psychology_health_assist）

> **本文档面向 AI 协作者与后续开发者。** 读完本文件即可掌握项目全貌、技术约定与开发路线，可直接据此继续编码，无需重新摸索。

---

## 0. 快速索引

| 主题 | 章节 |
|---|---|
| 项目是什么、定位 | §1 |
| 技术栈与版本 | §2 |
| 系统架构、安全防线与依赖方向 | §3 |
| 接口清单 | §4 |
| 代码目录与类职责 | §5 |
| 数据模型（表与字段） | §6 |
| 核心业务流程（对话/情绪/记忆） | §7 |
| 已完成功能 | §8 |
| 待办路线图 | §9 |
| 必须遵守的设计约定 | §10 |
| 已知问题 / TODO | §11 |
| 环境与部署 | §12 |
| 给 AI 的开发提示 | §13 |

---

## 1. 项目概览

- **项目名**：`project_psychology_health_assist`（心理健康 AI 助手）
- **定位**：纯公益、面向大学生的对话式心理支持服务。在教程型实现之上完成了**安全、并发、数据访问与异常治理的架构级重构**，重点验证 AI 应用在生产环境中的工程边界。
- **形态**：Java 后端 API 服务（Spring Boot），提供 SSE 流式对话；前端来自原作者项目（本仓库聚焦后端）。
- **核心价值**：不只是"接个大模型"，而是围绕 **身份可信、权限细粒度、阻塞隔离、连接可控、数据访问稳定** 建立完整后端防线。
- **核心能力**：
  1. **流式心理对话**（SSE / Reactor）
  2. **长期记忆**（Redis，按会话保留对话历史）
  3. **情绪分析**（消息级情绪标签 + 会话级情绪总结 JSON）
  4. **风险分级**（模型判定 + 情绪标签兜底 + 主体分流）
  5. **RAG 知识检索**（Redis 向量库 + 模型判定是否检索 + 查询改写 + 手动注入）
  6. **用户画像**（规划中）
  7. **上下文拼装**（规划中，把 RAG/情绪/记忆/summary 组装进提示词）

- **项目来源**：在原作者 `mental_health_assistant` 数据库与功能基础上重构、扩展而来。

---

## 2. 技术栈（精确版本）

| 分类 | 选型 | 说明 |
|---|---|---|
| 运行时 | Java 21、Spring Boot 3.4.1 | |
| AI 编排 | Spring AI 1.0.3、OpenAI-compatible API | **注意：无原生 Redis ChatMemory，需手搓** |
| Web 层 | Spring MVC、Spring WebFlux、Reactor、SSE | |
| 前端 | React 19、Vite、TypeScript、Tailwind CSS 4、zustand、react-router | 流式用 `@microsoft/fetch-event-source`（POST SSE） |
| 安全 | Spring Security、JWT Bearer Token、AOP 权限切面 | token 带 `jti`，黑名单按 token 串存 |
| ORM | MyBatis-Plus | Lambda 条件构造器、分页 |
| 数据库 | MySQL 8.0（`mental_health_assist`） | 业务数据 |
| 缓存与状态 | Redis Stack 7.x（云端 `49.232.209.73:6379`，**需密码**） | 记忆、JWT 黑名单、向量库 |
| 检索增强 | Redis VectorStore + rerank（SiliconFlow `BAAI/bge-reranker-v2-m3`） | 召回 10 → 重排 → 优先级 → 后处理 |
| 工程能力 | Jakarta Validation、Lombok、全局异常治理 | |
| 大模型 | DashScope（阿里云百炼）OpenAI 兼容接口 | 见下 |
| 主对话模型 | `qwen4-max` | 暂用免费额度，后续可能切换 |
| 情绪模型 | `qwen3.8-flash` | 单条情绪标签 + 会话情绪总结 |
| Embedding | SiliconFlow `BAAI/bge-m3`（1024 维） | RAG 向量化 |
| 部署 | 腾讯云轻量应用服务器（2核4G，Ubuntu 24.04） | Docker Compose 四容器，见 `docs/DEPLOY.md` |

---

## 3. 系统架构、安全防线与依赖方向

### 3.1 分层

```
Controller（REST / SSE）
        │
        ▼
Service（业务编排）
        ├── PsychologicalSupportService   对话编排 + SSE
        ├── EmotionAnalysisService        情绪标签 + 会话情绪总结
        ├── ConsultationSessionService    会话 CRUD
        └── ConsultationMessageService    消息 CRUD
        │
        ├── AI 通道（ChatClient）
        │     ├── chat             主对话（含记忆 advisor + RAG advisor）
        │     ├── emotionTag       单条情绪标签
        │     └── emotionComplete  会话情绪总结（JSON）
        │
        └── Mapper → MySQL
        │
Redis（记忆 / 黑名单 / 向量库）
```

### 3.2 安全防线（纵深防御）

1. **标准化身份认证**：JWT Bearer Token 规范；Spring Security Filter Chain 完成令牌解析、校验、认证上下文注入。
2. **强制下线机制**：登出后 Token 写入 Redis 黑名单，有效期内拒绝再次访问。
3. **水平越权防护**：`@CheckSessionOwner` + AOP 在进入业务方法前校验 `sessionId` 与会话归属。
4. **垂直越权防护**：`@RequireAdmin` + 管理员切面约束高权限操作。
5. **IDOR 防护**：会话、消息等资源访问一律绑定当前登录用户，不信任客户端传入的用户标识。
6. **异常不泄露**：全局异常拦截统一处理业务异常、参数校验异常、JSON 解析异常，避免堆栈外泄。
7. **降级策略**：Redis 黑名单校验采用 **Fail-open**（Redis 不可用时优先保核心业务可用，并通过日志/监控暴露风险）。

### 3.3 响应式与连接可控

- Reactor `Flux` + `text/event-stream` 增量输出，降低首字延迟。
- `boundedElastic` 调度器隔离 JDBC 等阻塞操作，避免阻塞 Netty 事件循环。
- 监听 `SignalType.CANCEL` 处理客户端断连，及时终止下游计算、释放资源。
- AI 中途异常统一转为 SSE `error` 事件，协议层可感知、客户端可恢复。

### 3.4 数据访问优化

- 会话列表 N+1 修复：`IN + GROUP BY` 批量聚合消息统计，查询次数收敛为固定 2 次。
- 用户资料局部更新：仅更新请求中显式提供的字段，避免空值覆盖。
- MyBatis-Plus 统一实体、分页与条件构造。

### 3.5 依赖方向（**必须保持单向，禁止循环**）

```
PsychologicalSupportService
        └──→ EmotionAnalysisService
                 ├──→ ConsultationMessageService
                 ├──→ ConsultationSessionService
                 ├──→ RiskAssessor
                 ├──→ ChatClient(emotionTag / emotionComplete)
                 └──→ ObjectMapper

ConsultationSessionService  ──→  Mapper / 独立，不反向依赖上层
ConsultationMessageService  ──→  Mapper / 独立，不反向依赖上层
```

- Service 之间**不允许 A↔B 互相注入**。
- 遇到"需要互相调用"时：抽出第三个公共 Service，或让调用单向。

### 3.6 ChatClient 通道

| Bean 名 | 用途 | 关键配置 |
|---|---|---|
| `chat` | 主对话 | 纯 builder；**无 defaultSystem、无记忆 advisor、无 RAG advisor**——system 与参考资料都由装配/检索层手动拼进 messages |
| `emotionTag` | 单条情绪标签 | `defaultOptions(model=qwen3.8-flash)`，无记忆 advisor |
| `emotionComplete` | 会话情绪总结 JSON | 同上，独立 client |
| `memoryCompact` | 记忆压缩（旧摘要 + 对话 → 新摘要） | 独立 client，纯文本输出 |
| `turnScreen` | 回合前置判定（risk / needKnowledge / searchQuery） | 独立 client，JSON 输出 |

> **为什么这些能力都要独立 client**：它们只需要一个"裸模型"，不需要主对话的人设与记忆。
> 复用 `chat` 会把情绪/摘要/判定内容写进记忆，污染对话。

---

## 4. 接口清单

除特别说明外，受保护接口均需 `Authorization: Bearer <JWT>`。

### 4.1 认证与用户

| 方法 | 路径 | 说明 |
|---|---|---|
| `POST` | `/api/user/login` | 登录并签发 JWT |
| `POST` | `/api/user/add` | 用户注册 |
| `GET` | `/api/user/current` | 获取当前用户信息 |
| `POST` | `/api/user/update` | 更新当前用户资料（局部更新） |
| `POST` | `/api/user/updatePassword` | 更新密码（旧 token 失效） |
| `POST` | `/api/user/avatar` | 上传头像（multipart，≤2MB，jpg/png/webp），返回 `/uploads/avatar/xxx` |
| `POST` | `/api/user/logout` | 登出并写入 Redis 黑名单 |

### 4.2 心理对话

| 方法 | 路径 | 说明 |
|---|---|---|
| `POST` | `/api/psychological-chat/session/start` | 创建心理咨询会话 |
| `POST` | `/api/psychological-chat/stream` | SSE 流式生成 AI 回复；受 `@CheckSessionOwner` 保护。事件：`message`（正文片段）/ `sources`（出处，可选）/ `done` / `error` |
| `GET` | `/api/psychological-chat/sessions` | 分页查询当前用户会话列表 |
| `GET` | `/api/psychological-chat/session/{sessionId}/messages` | 分页查询会话消息；受归属校验保护 |
| `DELETE` | `/api/psychological-chat/sessions/{sessionId}` | 删除会话；受归属校验保护 |
| `PUT` | `/api/psychological-chat/sessions/{sessionId}` | 会话重命名；受归属校验保护 |
| `GET` | `/api/psychological-chat/sessions/{sessionId}/emotion` | 查询会话情绪总结（解析后的 JSON）；受归属校验保护 |

### 4.3 管理端（全部 `@RequireAdmin`）

| 方法 | 路径 | 说明 |
|---|---|---|
| `GET` | `/api/admin/users` | 用户分页，`keyword` 匹配用户名/昵称/邮箱，可按 `status` 过滤 |
| `GET` | `/api/admin/users/{id}` | 用户详情 |
| `PUT` | `/api/admin/users/{id}/status` | 启用（1）/ 禁用（0）；service 层再校验管理员 |
| `POST` | `/api/admin/users/{id}/reset-password` | 重置密码，随机明文仅返回一次；service 层再校验管理员 |
| `GET` | `/api/admin/sessions` | 全部会话分页，可按 `userId`、`riskLevel` 过滤（`-1` 表示"未分析"）；**只返回标题/条数/时间，不含消息内容** |
| ~~`GET`~~ | ~~`/api/admin/sessions/{id}`~~ | **已停用**：管理员可看任意用户完整对话，权限过重（路线图 M13）。恢复前提：审计日志 + 查看理由 + 按需授权 |
| `GET` | `/api/admin/stats/overview` | 用户 / 会话 / 消息 / AI 消息数 |
| `GET` | `/api/admin/stats/risk` | 风险看板：各风险等级的会话数（SQL 聚合，不暴露情绪标签） |

> 分页参数统一默认 `pageNum=1`、`pageSize=10`，上限 100（service 层收敛）。
> 暂未实现：注销账号、数据导出（头像上传已实现，见 §4.1）。

### 4.4 权限拦截边界

- `@CheckSessionOwner`：业务方法前校验 `sessionId` 与当前用户资源归属（水平越权）。
- `@RequireAdmin`：管理类方法前校验管理员身份（垂直越权）。
- Spring Security Filter Chain：统一完成 JWT 解析、认证上下文建立、未授权请求拦截。

---

## 5. 代码结构

> 包根：`com.driedfish.project_psychology_health_assist`

```
src/main/java/com/driedfish/project_psychology_health_assist/
├── AIService/
│   ├── PromptManage.java                # 所有 Prompt 常量（系统提示词 / 单条情绪 / 会话情绪总结）
│   ├── PsychologicalSupportService.java # 对话编排：startSession / streamPsychologicalChat / deleteSession
│   ├── RiskAssessor.java                # 只做「情绪标签 → 风险等级」映射（文本词表已删除）
│   ├── TurnScreenService.java           # 回合前置判定：risk / riskSubject / needKnowledge / needContext / searchQuery / isCat
│   └── StructOutPut.java                # 结构化输出 DTO：StreamChatSession / StreamChatSessionItem / StreamChatSessionList / StreamChatMessageList
├── annotation/
│   ├── CheckSessionOwner.java           # 水平越权校验注解
│   └── RequireAdmin.java                # 垂直越权校验注解
├── aspect/
│   ├── SessionOwnerAspect.java          # 会话归属校验切面
│   └── AdminRequireAspect.java          # 管理员校验切面
├── config/
│   ├── ChatClientConfig.java            # chat / emotionTag / emotionComplete / memoryCompact / turnScreen 五个 ChatClient
│   ├── StartupWarmupRunner.java         # 启动预热：虚拟线程并行空跑 screen + 主对话
│   ├── JwtConfig.java                   # JWT 密钥等配置
│   ├── MybatisPlusConfig.java           # MyBatis-Plus 配置
│   ├── WebConfig.java                   # /uploads/** 静态资源映射
│   └── SecurityConfig.java              # Spring Security 过滤链
├── controller/
│   ├── PsychologicalChatController.java # 心理对话接口（含 SSE）
│   ├── UserController.java              # 认证与用户接口（含头像上传）
│   └── AdminController.java             # 管理端：用户 / 会话 / 统计（@RequireAdmin）
├── rag/
│   ├── RagDataInitializer.java          # 启动触发入库（失败不阻断启动）
│   ├── RagIngestionService.java         # 扫目录 → 选切块策略 → 写入向量库（固定 id，幂等）
│   ├── RagContextService.java           # 手动检索：改写词 → recall → rerank → 优先级 → 后处理 → 拼参考资料 + 出处
│   ├── RerankService.java               # cross-encoder 重排（siliconflow bge-reranker），超时降级为向量顺序
│   ├── RagIntentStore.java              # 上轮检索意图（rag_intent:<convId>，TTL 24h）
│   ├── RagGate.java                     # 词表门控，现作为 TurnScreen 失败时的兜底
│   ├── chunk/
│   │   ├── DocumentChunker.java         # 切块接口：换数据源只加实现
│   │   ├── MarkdownHeadingChunker.java  # 按 ## 小节切，超长再按段落/句子切
│   │   └── QaChunker.java               # 按「问：」切（问答语料）
│   └── config/
│       ├── RagConfig.java               # JedisPooled（带密码）+ RedisVectorStore 装配（initializeSchema=false）
│       └── RagIndexInitializer.java     # 启动时 FT._LIST 检查 + FT.CREATE（DIM 1024），失败只告警
├── service/
│   ├── ConsultationSessionService.java  # 会话 CRUD、越权校验、情绪分析落库、会话分页
│   ├── ConsultationMessageService.java  # 消息 CRUD、情绪标签落库、最近 N 条查询
│   ├── EmotionAnalysisService.java      # 情绪标签 + 会话情绪总结（核心）
│   ├── AdminService.java                # 管理端查询与操作（用户/会话/统计）
│   ├── FileStorageService.java          # 头像校验与落盘（UUID 命名）
│   ├── UserService.java                 # 注册 / 登录 / 资料 / 改密 / 登出
│   └── convert/                         # MessageConvert / UserConvert（DTO ↔ 实体）
├── common/
│   ├── DTO/
│   │   ├── internal/EmotionResult.java          # 情绪 JSON 11 字段（另有 TokenVerifyResult）
│   │   ├── command/                             # 各 CommandDTO + ConsultationSessionCreateDTO / ConsultationStreamDTO
│   │   └── response/                            # ConsultationMessageResponseDTO / SessionMessageCountDTO / UserDetailDTO / UserLoginResponseDTO
│   ├── entity/                          # User / ConsultationSession / ConsultationMessage
│   ├── exception/BusinessException.java
│   ├── GlobalExceptionHandler.java
│   ├── Result.java
│   └── ResultCode.java                  # 错误码枚举
├── enumClass/
│   ├── RiskLevel.java                   # 风险等级 0/1/2 + 文案（riskLevel 与 riskDescription 同源来源）
│   ├── UserStatus.java
│   └── UserType.java
├── mapper/                              # UserMapper / ConsultationSessionMapper / ConsultationMessageMapper
└── util/
    ├── JwtAuthenticationFilter.java     # JWT 解析与认证上下文注入
    ├── JwtTokenUtil.java                # 签发 / 校验
    ├── ResponseUtil.java
    ├── SecurityUtils.java               # 当前登录用户
    └── SessionUtils.java                # sessionId ↔ dbSessionId、conversationId 统一生成
```

仓库顶层（前后端同仓）：

```
frontend/                    # React 19 + Vite + TS + Tailwind
├── src/api/                 # http 封装（token/Result/认证失效跳转）、SSE、各业务接口
├── src/features/            # auth / chat / settings / admin
├── src/components/          # Avatar 等通用组件
├── src/stores/ router/ lib/ types/
├── nginx.conf               # 生产环境：静态资源 + /api 反代 + SSE 关缓冲
└── Dockerfile

deploy/
├── docker-compose.yml       # mysql / redis / backend / web 四服务
├── .env.example             # 密钥模板（真实 .env 不进 git）
└── maven-settings.xml       # 阿里云 maven 镜像

Dockerfile                   # 后端多阶段构建
```

资源目录（RAG 语料）：

```
src/main/resources/data/
├── rag/who/       # WHO 中文实况报道 8 篇（精神卫生、抑郁、焦虑、青少年、总览、自杀、双相、PTSD）
├── rag/cn/        # 教育部纲要、心理健康素养十条、12356 热线
└── psychology_data.txt   # 问答式测试语料（议题层）
```

> 语料来源、许可与新增流程见 [RAG_SOURCES.md](RAG_SOURCES.md)；检索效果基线见 [rag-baseline.md](rag-baseline.md)。

### 5.1 关键类职责

- **`PsychologicalSupportService`**：对话主链路。`startSession` 建会话+存初始消息；`streamPsychologicalChat` 走 Reactor 流式；流结束后异步触发情绪分析（调 `EmotionAnalysisService`）。
- **`EmotionAnalysisService`**：`updateMessageEmotionTag`（单条标签）+ `updateSessionEmotionAnalysis`（会话总结 JSON）+ 私有 `buildEmotionAnalysisPrompt` / `parseEmotionJson`。
- **`RiskAssessor`**：`assess(message)` 关键词扫描；`assessByEmotion(tag)` 情绪映射。纯规则，可单测。
- **`RiskLevel`**：风险等级枚举。`fromCode` 对越界值收敛（>2 按最高等级、<0 按最低），并同时给出 `code` 与 `description`，是 `riskLevel` / `riskDescription` 的**唯一来源**。
- **`ConversationMemoryStore` / `ChatContextAssembler` / `MemoryCompactor` / `ConversationMemoryService`**：记忆四层（存取 / 装配 / 压缩 / 门面），详见 §10.3。
- **`RagIngestionService` + `DocumentChunker`**：启动时扫语料目录，按扩展名选切块策略，以 `source#序号` 固定 id 写入向量库（幂等）。

---

## 6. 数据模型

### 6.1 核心表

#### `user`
| 字段 | 类型 | 说明 |
|---|---|---|
| id | bigint PK | |
| username / email / phone | varchar | 唯一 |
| password | varchar | BCrypt |
| nickname / avatar | varchar | |
| gender / birthday | tinyint / date | 画像静态来源；gender 约定 **1 男 / 2 女 / 3 武装直升机 / 4 沃尔玛购物袋 / 5 粉色电冰箱 / 6 黑白大彩电 / NULL 未设置**（后端不校验范围，值只在前端定义） |
| user_type | tinyint | 1-普通 2-管理员 |
| status | tinyint | 0-禁用 1-正常 |

#### `consultation_session`
| 字段 | 类型 | 说明 |
|---|---|---|
| id | bigint PK | |
| user_id | bigint | 外键 → user |
| session_title | varchar(200) | 会话标题 |
| started_at | datetime | |
| **last_emotion_analysis** | **json** | 会话级情绪分析（11 字段 JSON） |
| **last_emotion_updated_at** | datetime | 情绪分析更新时间 |

#### `consultation_message`
| 字段 | 类型 | 说明 |
|---|---|---|
| id | bigint PK | |
| session_id | bigint | 外键 → consultation_session |
| sender_type | tinyint | 1-用户 2-AI |
| message_type | tinyint | 1-文本 |
| content | text | 消息内容 |
| **emotion_tag** | varchar(50) | 单条情绪标签 |
| ai_model | varchar(50) | 生成该 AI 消息的模型 |
| created_at | datetime | |

#### `user_memory`（规划中，语义记忆）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | bigint PK | |
| user_id | bigint | 外键 → user |
| category | varchar(32) | identity / preference / goal / relationship / health |
| **fact_key** | varchar(64) | 如 `name` / `pet` / `exam_goal`，**用于去重与覆盖** |
| fact_value | varchar(500) | 事实内容 |
| confidence | decimal(3,2) | 抽取置信度（显式指令高、隐式抽取低） |
| source_message_id | bigint | 来源消息，便于追溯与删除 |
| created_at / updated_at | datetime | |

> 唯一索引建议 `(user_id, fact_key)`：同一事实只保留一条，后来者覆盖。
> 与情景记忆（`chat_memory` + 摘要）是两个层次，互不替代。

### 6.2 遗留/待用表（原作者已有）
- `emotion_diary`（情绪日记，含 `ai_emotion_analysis` JSON）—— 暂不做，画像阶段可作为数据源
- `knowledge_article` / `knowledge_category`（知识库）—— RAG 数据源
- `user_favorite`（收藏）、`ai_analysis_task`（异步任务）、`sys_file_info`（文件）

### 6.3 会话情绪 JSON Schema（`EmotionResult`，11 字段）

```json
{
  "icon": "😔",
  "label": "低落",
  "keywords": ["心情", "不好"],
  "riskLevel": 0,
  "riskDescription": "情绪稳定",
  "timestamp": 1795352476088,
  "isNegative": true,
  "suggestion": "抱抱你，不开心的时候可以找朋友聊聊",
  "emotionScore": 45,
  "primaryEmotion": "悲伤",
  "improvementSuggestions": ["深呼吸放松", "听首喜欢的歌"]
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `icon` | string | 表情 emoji |
| `label` | string | 简短情绪标签（2–4 字） |
| `keywords` | string[] | 与情绪相关的关键词 |
| `riskLevel` | int | 0 情绪稳定 / 1 需要关注 / 2 需要心理疏导 |
| `riskDescription` | string | 风险描述；由 `RiskLevel` 枚举按最终等级产出，与 `riskLevel` 同源 |
| `timestamp` | long | 毫秒时间戳，代码填充 |
| `isNegative` | boolean | 是否负面情绪 |
| `suggestion` | string | 一句安抚建议 |
| `emotionScore` | int | 0–100，越高越正面 |
| `primaryEmotion` | string | 主要情绪 |
| `improvementSuggestions` | string[] | 改善建议 2–4 条 |

> 该 schema **对齐原作者 `last_emotion_analysis` 格式**，不可随意改名，否则与前端/历史数据割裂。

---

## 7. 核心业务流程

### 7.1 会话创建 `startSession`
```
createSession(userId, dto)  → 落 session 表
saveUserMessage(sessionId, 初始消息) → 落 message 表（sender_type=1）
返回 sessionId = "session_"+id + 会话元信息
```

### 7.2 流式对话 `streamPsychologicalChat`
```
1. Mono.fromCallable（boundedElastic）：
   - 越权校验 checkSessionOwner
   - 判断是否初始消息（messageCount==1 且内容匹配 → 复用 startSession 已存的 id）
   - 否则 saveUserMessage 并拿到 userMessageId
   - return userMessageId
2. .flatMapMany(userMessageId -> {
     // 前置判定：一次小模型调用，产出风险/是否检索/检索词
     TurnScreen screen = turnScreenService.screen(userMessage);
     // 需要知识才检索（危机/闲聊不查）
     String knowledge = screen.needKnowledge() ? ragContextService.buildContext(screen.searchQuery()) : null;
     // 装配：system（人设 + 摘要）+ 历史 + 当前消息（均已截断）
     List<Message> messages = conversationMemoryService.prepare(conversationId, dbSessionId, userMessage);
     if (screen.risk() >= 2) messages = appendCrisisDirective(messages);   // 追加到唯一 system
     if (knowledge != null)   messages = appendKnowledge(messages, knowledge); // 追加到当前用户消息
     return chatClient.prompt().messages(messages).stream().content();
   })
3. doOnNext 累积片段 → doOnComplete 异步（boundedElastic）：
   - record（AI 回复入记忆）→ saveAiMessage
   - emotionAnalysisService.updateMessageEmotionTag(userMessageId, userMessage)
   - emotionAnalysisService.updateSessionEmotionAnalysis(sessionId, userMessage, emotionTag)
   - conversationMemoryService.compactIfNeeded(conversationId, dbSessionId)
4. doOnError（IOException=断连）/ doFinally（CANCEL / ON_COMPLETE）
```

> **核心约定**：情绪标签必须打在**用户消息**上（`userMessageId`），不得用 `aiMessageId-1` 推算。

### 7.3 单条情绪标签 `updateMessageEmotionTag`
```
emotionTagClient.prompt().user(EMOTION_ANALYSIS_PROMPT + "\n" + userMessage)
  → content() → trim → saveEmotionTag(messageId, tag) → return tag
异常内部 catch → 返回 null（不影响主对话）
```

### 7.4 会话情绪总结 `updateSessionEmotionAnalysis`
```
1. getRecentMessages(sessionId, 10)   # 仅用户消息、按 id 倒序取 N 条后 reverse
2. buildEmotionAnalysisPrompt(recent) # 逐条拼 "[情绪标签] 内容"，内容截断 60 字
3. emotionCompleteClient.call().content()
4. parseEmotionJson(content)          # 剥离 ```json 围栏 → 截取 {} → readValue → 失败返回 null
5. riskLevel 模型判定 + 情绪标签兜底（见 7.5）
6. setRiskLevel / setRiskDescription / setTimestamp(now)
7. addLastEmotionAnalysis(sessionId, ObjectMapper.writeValueAsString(analysis))
```

### 7.5 风险分级（模型判定 + 情绪标签兜底）

**当轮（生成前）**：`TurnScreenService` 一次调用产出 `risk / riskSubject`

```
risk        0/1/2
riskSubject self 用户本人 / other 身边人 / quote 新闻引用歌词 / none
```

> `riskEvidence` 曾用于审计，实测只进日志、无消费方，已删除（省 ~20 输出 token）。

按主体分流话术：

| subject | risk=2 时 |
|---|---|
| `self` | 危机干预：先问安全 → 12356 / 400-161-9995 / 110/120 |
| `other` | 同伴求助：怎么开口、不承诺保密、陪同转介、紧急报警 |
| `quote` / `none` | 不追加任何危机指令 |

判定失败 → 按无风险处理，系统提示词里的危机红线仍然生效。

**会话级（生成后）**：

```
emotionRisk = max(assessByEmotion(emotionTag), assessByEmotion(primaryEmotion))
modelRisk   = analysis.getRiskLevel()
finalRisk   = max(emotionRisk, modelRisk)
if (isNegative && finalRisk == 0) finalRisk = 1
RiskLevel level = RiskLevel.fromCode(finalRisk)          # 越界值收敛为 0/1/2
analysis.setRiskLevel(level.getCode())
analysis.setRiskDescription(level.getDescription())      # 与 riskLevel 同源
```

**为什么删掉文本关键词**

- 「跳楼机这歌真难听」含“跳楼” → 词表判 2；
- 「听说有人跳楼了」是新闻转述 → 词表也判 2；
- substring 分不清否定、引用、第三人称，误报对用户信任的伤害大于收益。

风险判断交给模型（它看得懂上下文），情绪标签因为来自有限集合、误报率低，保留为兜底。

### 7.6 记忆（分层实现）

- **双 key**：`chat_memory:<convId>`（LIST，7 天，保留最近 N 条）+ `chat_summary:<convId>`（STRING，30 天）。
- **写入**：`append`（rightPush + trim + expire）；压缩时把新摘要写 MySQL（真源）→ Redis → 裁消息。
- **读取**：`snapshot` 一次取摘要 + 消息；Redis 摘要为空则回落 MySQL 并回填。
- **装配**：`ChatContextAssembler` 把快照翻成 messages（system 里拼摘要），历史做头尾截断。
- **门面**：`ConversationMemoryService.prepare / record / compactIfNeeded / clear`，业务侧只认这四个方法。
- 旧的 `redisChatMemory` 已删除（回滚窗口已过，新链路验证稳定）。

---

## 8. 已完成功能（✅）

1. 用户认证授权：JWT 签发 / 校验 + Redis 黑名单（登出、改密强制失效）
2. 越权防护：水平越权（`@CheckSessionOwner`）、垂直越权（`@RequireAdmin`）、IDOR 防护
3. 全局异常处理 + 统一响应结构
4. 会话管理：创建、删除、分页列表（**N+1 已修复：`IN + GROUP BY`，固定 2 次查询**）
5. 消息管理：分页查询、保存；用户资料**局部更新**（避免空值覆盖）
6. 流式对话：SSE + Flux + boundedElastic；`SignalType.CANCEL` 断连处理；AI 异常转 SSE error
7. 手搓 `RedisChatMemory`（Spring AI 1.0.3 无原生 Redis 记忆）——后由记忆分层取代，**已删除**
8. 消息级情绪标签（`message.emotion_tag`）
9. 会话级情绪分析 JSON（`session.last_emotion_analysis`，11 字段）
10. 风险分级：`TurnScreen` 模型判定（含风险主体与证据）+ 情绪标签兜底；文本关键词词表已删除
11. RAG 基础：`RedisVectorStore` + 手动检索（`RagContextService`，已替代 advisor）
12. 结构化输出 DTO 拆分：`StreamChatSession` / `StreamChatSessionItem`
13. 多 ChatClient 装配：`chat` / `emotionTag` / `emotionComplete`
14. `riskLevel` 与 `riskDescription` 同源：统一由 `RiskLevel` 枚举产出（不再使用模型原值）
15. 记忆分层：`ConversationMemoryStore`（双 key）+ `ChatContextAssembler`（摘要进 system）+ `MemoryCompactor`（增量压缩）+ `ConversationMemoryService`（门面）；摘要双写 MySQL 真源，Redis 缺失时回落
16. 记忆接线：`chat` 通道移除 advisor 与 defaultSystem，链路改为 `prepare → messages → record → compact`，全部跑在 `boundedElastic` 上
17. RAG 语料分层：WHO 中文实况报道 + 教育部纲要 + 心理健康素养十条 + 12356 热线 + 议题语料，**入库 187 块**（来源与许可见 `docs/RAG_SOURCES.md`）
18. RAG 切块与入库：`DocumentChunker` 接口 + 标题切块/问答切块两种实现；固定 id（`source#序号`）实现幂等，重启不再重复灌库
19. RAG 基线：`docs/rag-baseline.md` 记录检索命中、score、promptTokens，作为后续增强的对比基准
20. 回合前置判定：`TurnScreenService` 一次小模型调用产出 `{risk, needKnowledge, searchQuery}`；
   危机不检索并追加危机指令，闲聊不检索，外语/隐晦表达也能识别（词表降级为兜底）
21. 手动检索：`RagContextService` 用改写词检索、拼成「参考资料」、失败降级；替代 `QuestionAnswerAdvisor`
22. 回复语言跟随用户（不再强制简体中文）；危机话术首选 12356
23. RAG rerank：`RerankService` 调 bge-reranker-v2-m3，候选 10 条按相关性全排序，3s 超时降级为向量顺序
24. 来源优先级：`selectByPriority` 让权威语料（WHO/教育部/素养十条）排前，问答语料只补剩余位置
25. 检索结果后处理：按 `source#序号` 去重、单块 300 字按句读截断、注入总量 900 字上限
26. 多轮检索：`RagIntentStore`（Redis，TTL 24h）记住上一轮检索意图，`ScreenContext` 带上一轮用户/AI 尾部参与判定
27. 风险主体分流：`riskSubject`（self/other/quote/none）+ 同伴求助话术；文本关键词词表彻底删除
28. 账号安全加固：JWT 带 `jti` 防同秒重复；前端识别 `A023x/A030x` 自动回登录页
29. 头像上传：`/api/user/avatar` + 本地落盘 + `/uploads/**` 静态映射 + 白名单放行
30. 管理端：用户（搜索/禁用/重置密码/详情）、会话（风险过滤/查看对话）、概览统计与风险分布
31. 向量索引自管：`RagIndexInitializer` 启动时检查并创建索引（DIM 1024 写死），失败只告警
32. Docker 部署：后端多阶段构建 + 前端 nginx + compose 四服务，`docs/DEPLOY.md` 记录全流程
33. 前端：React 19 + Vite + TS + Tailwind，登录/会话/流式聊天/设置/管理端，SSE 走 POST
34. 乱码兜底：`TurnScreen.isCat` 由模型判定（`sbbvharfrf`、随机汉字串 → true），
    命中后直接用固定话术集合返回，**跳过 RAG 检索与主模型调用**，只花一次前置判定的小模型调用；
    彩蛋话术 index 0 按 10% 概率触发，其余均匀抽取且不与上一条重复；
    代码另加长度守卫：输入不足 6 个字符一律不判乱码（防标点/短句误判）
35. 引用溯源（M7）：`RagContextService` 返回 `RagResult(context, sources)`；流式在正文结束后推送
    `event: sources`，前端在气泡下方展示「参考」列表（标题 + 章节，不展示原文片段）；
    未命中或 RAG 降级时不推送
36. 重新生成：`regenerate=true` 时撤销上一轮（不重复存用户消息 → 删尾条 AI 消息 → 弹掉记忆尾部 → 重新生成）；
    已压缩进摘要的轮次拒绝；请求体文本与库不一致时以库为准并告警
37. 启动预热：`StartupWarmupRunner` 并行空跑一次 screen 与主对话，首请求不再吃冷启动开销
38. 观测：主对话开启 `streamUsage`，流结束打印 `prompt/completion/total`；其余耗时日志默认降到 debug

---

## 9. 设计取舍与阶段性记录

> **进度状态以 [PRD §10 路线图](PRD.md) 为唯一来源**，本节只记录“为什么这么做”和实现要点，
> 不再维护 ✅/⏳ 状态，避免两处冲突。

### 阶段 1：Redis 记忆总结 / 压缩（✅ 已完成）
- 实现落在 `AIService/memory`：`Store`（双 key 存取）、`Assembler`（快照 → messages）、`Compactor`（增量压缩）、`Facade`（prepare / record / compactIfNeeded / clear）
- 触发：`memory.compact.threshold`（默认 30 条消息）；压完保留 `memory.compact.keep`（默认 10 条）
- **增量压缩**：旧摘要 + 最旧一段对话 → 新摘要，早期信息不丢
- **双写**：MySQL `consultation_session.memory_summary` 为真源，Redis `chat_summary:` 为快路径；Redis 缺失时回落 MySQL 并回填
- **降级**：压缩失败不删原始消息；写入顺序 MySQL → Redis → 裁消息
- 待补：压缩防重入锁（见 §11）

### 阶段 2：用户记忆库（语义记忆）＋ 画像

> 结论先行：**用户画像不必单独做一套抽取**。它由「静态注册信息 + 语义记忆库 + 情绪统计」三块拼出来。

**2a 用户记忆库（新增，M4 的前置）**

区分两类记忆：

| 类型 | 内容 | 现状 |
|---|---|---|
| 情景记忆 | 某轮说了什么 | ✅ 已有：`chat_memory` + 摘要压缩 |
| **语义记忆** | 关于用户的稳定事实（称呼、专业、爱好、目标、重要关系） | ⬅ 待建 |

- **双通道抽取**（不要只靠关键词，容易漏）：
  1. **显式指令**：命中「记住 / 记一下 / 别忘了 / 我叫…」→ 立即抽取并入库；
  2. **隐式抽取**：每轮结束后异步跑一次轻量模型，判断这句话里有没有“值得长期记住的关于用户的事实”，有则存、无则跳过（绝大多数轮次为无）。
- **存储**：`user_memory` 表（KV 事实，不是文档），按 `fact_key` 去重与覆盖
  （用户后来说“不考研了，改考公”，同 key 覆盖而不是累加）。
- **注入**：拼进 system 提示词，与【历史对话摘要】并列，形如
  `【关于你】称呼：小林 / 专业：计算机 / 近况：准备考研（2026-11 更新）`；
  控制在 15–20 条、按“最近更新 + 重要性”排序，约 200 tokens。
- **与画像的关系**：
  - 静态属性（性别/生日/学校）→ 注册信息直接用；
  - 稳定事实（称呼、爱好、目标）→ **记忆库**；
  - 派生统计（情绪分布、趋势、高频主题）→ 情绪标签聚合，本来就不是“记忆”。
- **隐私**：必须支持 `删除我的记忆`（`user_memory` + Redis 记忆一起清），归入 M7 隐私闭环。

**2b 画像视图**
- 不再单独建 `user_profile` 抽取管线，改为「记忆库 + 情绪统计」的只读视图；
- 用途：RAG 个性化过滤（课程/人群相关文档）、prompt 注入画像摘要。

### 阶段 3：RAG 升级（👈 下一步）

现状：`RagConfig` 只装配 `VectorStore`；检索已改为**手动**（`RagContextService`），
不再使用 `QuestionAnswerAdvisor`——因为需要"改写后的查询词"和后续 rerank。

**3a 基线摸底（✅ 已完成）**
- 已跑 5 组用例：议题型 / 知识型 / 同会话第 3 轮 / 隐晦危机 / 英文危机
- 结论记录在 `docs/rag-baseline.md`：知识型命中 WHO，议题型命中问答语料；
  **危机表达召回失败**（语义相近 ≠ 意图相近），但风险分级与话术正常兜底
- 遗留：治疗类 / 跨篇推理 / 失眠 三组待补

**3b 条件检索（✅ 已完成，替代原 RagGate 词表方案）**
- 由 `TurnScreenService` 一次小模型调用产出 `{risk, needKnowledge, searchQuery}`：
  · 外语、隐晦表达、第三人称叙述都能识别（词表做不到）
  · 危机（risk≥2）不检索，改为往 system 追加危机指令
  · 闲聊（needKnowledge=false）不检索，省 600~700 tokens
- 词表版 `RagGate` 保留为**降级兜底**（模型调用失败时使用）
- 代价：首字前多一次小模型调用（约 200~400ms），需实测

**3b Query 改写（✅ 已完成，最终规则：有 searchQuery 就用它）**
- `searchQuery` 由同一个 screen 调用产出：把口语/英文问题改写成 3~10 字中文检索词
- **规则**：`searchQuery` 非空 → 用它；为空 → 退回原话（截 100 字）
  · 为什么不再按语言分流：实测发现"然后呢"这类零信息追问，模型给的 `searchQuery` 是「失眠缓解步骤」，
    但按语言分流会退回原话"然后呢"，**检索直接全废**（2026-11-29 三轮真实对话，第三轮注入
    室友/自杀/分手三条无关资料）。门控和检索词要解耦：`needContext` 只管要不要查，不决定用哪个词。
- **A/B 复跑（10 题，见 `docs/rag-baseline.md` 用例 13）**：原话 7/10 · 改写 7/10 · 混合 7/10（rerankTop1）；
  注入Top1 原话 9/10 · 改写 8/10 · 混合 9/10 → 三者基本打平，检索词已不是瓶颈
- 已知弱点：改写可能丢掉疑问结构（「哪个先」→「先后」），导致 rerank 选错块（仅 1/10 题复现，先记录不修）
- 只用于检索，不改原始用户消息

**3b-1 多轮检索（✅ 已完成）**
- 问题：`然后呢` 单独检索等于没检索，链条一长就断
- 做法：`RagIntentStore` 存「上一轮解析后的 searchQuery」（`rag_intent:<convId>`，TTL 1 天，覆盖即重置）；
  screen 的输入变成四段：上次检索意图 / 上一轮用户 / 上一轮 AI 回复尾部（120 字）/ 本轮
- 门控：`retrieve = needKnowledge || needContext`——依赖上文的追问也查库
- 降级：意图读写失败只 warn，本轮退化为单轮检索

**3b-2 检索结果后处理（✅ 已完成）**
- 去重（按 `source#index`）、单块截断（300 字，按句末标点切）、注入总量上限（900 字）
- **来源优先级**：先取权威文档（WHO / 素养十条等），不足 3 条才用 `psychology_data.txt` 问答语料补
  · 原因：A/B 实测中问答语料对口语问题过于敏感，会把权威小节挤出 top1（用例 13 第 2 题）
  · 分工：`RerankService` 管「组内排序」，`selectByPriority` 管「组间权重」

**3c 引用溯源（✅ 已完成，M7）**
- 流式在正文后推 `event: sources`（标题 / 来源 / 章节），前端在气泡下方列出「参考」
- 只给标题与章节、**不给原文片段**：避免用户把参考资料当诊断依据
- 未命中或 RAG 降级时不推送，前端不显示
- 目的：让"这句是从哪来的"可验证，也是心理类产品的可信度底线

**3d 多路召回（向量 + 关键词，⏳ P-M8）**
- 向量：现有 `similaritySearch`
- 关键词：Redis Stack `FT.SEARCH`，两路结果用 RRF（`1/(k+rank)`，k=60）融合
- **前置问题**：RediSearch 没有中文分词，中文整句会被当成一个 token
  · 方案 A（推荐）：入库时额外写 `content_tokens`（单字 + 二元组，空格分隔），检索时同样处理 query
  · 方案 B：换 Elasticsearch + IK（多一个中间件，2C4G 吃紧）
- 验收：专有名词类问题（如"认知行为疗法"）召回明显变好
- 代价：需要删索引重建并重灌全部语料

**3e Rerank（✅ 已完成）**
- SiliconFlow `bge-reranker-v2-m3` 对候选重排，候选全排序后交给来源优先级分组

**3f 检索结果结构化**
- 已通过 `source` / `title` / `section` 元数据返回，供引用溯源与阶段 4 分层拼装使用

**注意**：
- 3b–3d 都会增加首字延迟，必须跑在 `boundedElastic` 上，并设超时与降级（检索失败 → 不注入，对话照常）
- 注入方式已改为：把「参考资料」追加到最后一条用户消息后面（与 advisor 行为一致）

### 阶段 4：上下文拼装（收口）
- 抽独立 `ContextAssembler`，把以下拼进 prompt（分层）：
  1. System 角色（当前由记忆装配层产出）
  2. 用户画像摘要
  3. 当前情绪状态（情绪 JSON）
  4. 记忆摘要（summary）
  5. RAG 检索结果
  6. 最近对话（当前由 `prepare` 装配）
- **注意 token 预算**，按需注入，避免上下文溢出

### 阶段 5：接口文档
- SpringDoc OpenAPI（`springdoc-openapi-starter-webmvc-ui`）自动生成 Swagger UI

### 阶段 6：可观测性与可靠性（参考 README 规划）
- 可观测性：OpenTelemetry、TraceId、指标、结构化审计日志，SSE→模型调用全链路追踪
- 可靠性：限流、熔断、重试预算、模型降级、异步削峰

### 阶段 7：隐私与合规（参考 README 规划）
- 敏感信息脱敏、数据生命周期管理、访问审计、用户数据删除

### 已决策不做：危机事件落库与实时告警
- **不做 `crisis_event` 表、不做管理员实时告警**（理由见 §10.4 隐私边界）：
  没有受训人员与转介流程，后台盯着用户会摧毁"敢说真话"的前提
- 风险判定的用途限定在当轮对话（危机话术 / 同伴建议）与会话级语气参考
- 数据已全部落库，需要时做**离线聚合分析**即可，不为此新建表

---

## 10. 必须遵守的设计约定

### 10.1 业务规则
1. `riskLevel` 语义固定：`0` 情绪稳定 / `1` 需要关注 / `2` 需要心理疏导。
2. **风险由模型判定，情绪标签兜底**；文本关键词词表已删除（分不清“跳楼机”“新闻转述”与真实求助）。
3. **风险主体决定话术**：`self` 走危机干预、`other` 走同伴求助、`quote`/`none` 不追加指令。
4. `riskLevel` 与 `riskDescription` **必须同源生成**（单一事实来源，实现为 `RiskLevel` 枚举）。
5. 情绪分析数据源用 **MySQL 的 message 表**（稳定，不被压缩），不依赖 Redis 记忆。
6. 会话情绪 JSON 沿用原作者 11 字段格式，字段名不可随意改。
7. 情绪只从**用户消息**提取，AI 回复不参与。
8. **乱码走短路**：`isCat=true` 时跳过检索与主模型，直接用固定话术；
   但回复**必须**经过同一条 `doOnNext/doOnComplete` 链路——否则不会落库，历史里会缺一句。

### 10.2 技术规范
1. 依赖注入用**构造器注入 + final 字段**，`@Qualifier` 放构造器参数上。
2. 异常降级写在**方法内部**（catch + log + 返回/静默），调用方不包 try-catch。
3. Service 间**单向依赖**，禁止循环；Bean 装配只在 `@Configuration`。
4. Prompt 统一放 `PromptManage`，不在业务代码里写魔法字符串。
5. 大模型 JSON 输出必须走**防御性解析**（剥离围栏 → 截取 `{}` → readValue → 失败降级）。
6. 情绪标签写入前 `trim()`；只取用户消息、内容截断再喂模型。
7. 会话列表等聚合查询控制为**固定次数**，避免 N+1。
8. 风险等级与风险描述的映射统一放 `RiskLevel` 枚举，**不在业务代码里手写 switch / Map**；新增等级只改枚举一处。
9. **注释用 `//` 行注释，不用 `/** */` 块**；只写“为什么”（踩过的坑、反直觉的取舍），不写“是什么”。
10. **一个方法只做一件事，禁止方法套方法**：不要 `alignXxx` / `findXxx` 这种小 helper 链，除非它真被复用且需要单独测试。
11. **简单优先**：能整数就别浮点 + `Math.ceil`；能一行 `if` 就别上设计模式；没有第二个实现前不抽接口；能用 for 循环看懂的就别写流。（完整清单见 PRD §7.1）
12. **纵深防御**：归属/权限校验不只靠 AOP 切面。切面挡在"入口"，service 方法内再兜一层——
    · 会话类：`checkSessionOwner(sessionId, userId)`，所有涉及会话的 service 方法都调；
    · 管理类：**写操作**（改状态、重置密码）在 service 内 `assertAdmin(adminUserId)`，读接口只靠切面，避免每次多查一次用户表。
    这样新增入口、内部调用、或有人绕过 controller 直接调 service 时，仍然拦得住。
13. **数据不自己编**：写校验、默认值、长度上限之前，先查现状——建表语句、实体字段、已有 DTO 的 `@Size`。
    例：`session_title` 是 `varchar(200)`，创建与重命名都必须是 200，不能随手写 50。
14. **API 不做版本号（`/api/v1`），但留好退路**：
    · 现在只有自家前端一个消费者，前后端同仓同步发布，版本号只会增加改路径的成本；
    · 一旦出现外部调用方或移动端分离发布，再引入——届时 Controller 的 `@RequestMapping` 抽成常量、
      前端 `API_BASE` 加统一前缀，改两处即可；
    · **破坏性变更必须有替代期**：字段改名时新旧字段并存一个版本，不要直接删。
15. **内部派发必须放行**：`SecurityConfig` 里 `.dispatcherTypeMatchers(DispatcherType.ERROR, DispatcherType.ASYNC).permitAll()`。
    · 原因：客户端断连后 Tomcat 会内部 forward 到 `/error`，若不放行，过滤器链会再跑一遍鉴权，
      把一次断连放大成 `AuthorizationDeniedException (403)` 的回声，真错误被淹没；
    · 这类内部转发**不是新请求**，不该重新鉴权；ASNC 同理（异步派发）。
16. **SSE 流里的错误不走 `@RestControllerAdvice`**：响应已提交，只能靠流的 `doOnError` / `doOnCancel` / `doFinally` 处理。
    全局异常处理器只管 Controller 同步抛出的异常，两者别混着排查。
17. **服务端事实优先：客户端只能表达意图**：
    · 请求体里的字段一律当"可能被改过"处理，涉及已落库状态的，从数据库取；
    · 例：`regenerate` 重新生成时，`userMessage` 以库里最后一轮用户消息为准（请求体只用于日志比对），
      否则会出现"库里记 A、实际答 B"的记忆污染；
    · 判断标准：这个字段如果被改成任意值，服务端会不会做一件它不该做的事？
18. **`ORDER BY` + 分页时，排序列必须唯一**：
    · `created_at` / `started_at` 是秒级，批量写入（注册、重新生成连插两条）时会同秒并列，
      MySQL 对并列行的返回顺序不保证稳定 → 翻页可能重复或漏行；
    · 规则：加自增 `id` 做次级排序（`orderByDesc(time).orderByDesc(id)`），或直接用 `id`；
    · 例外：`limit 1` 取单条时，用 `orderByDesc(id)` 最稳。

### 10.3 记忆层约定（M3 定稿）

1. **三层边界**：`ConversationMemoryStore` 只做 Redis 存取（不含业务判断）、`ChatContextAssembler` 只做「快照 → `List<Message>`」（纯函数，可单测）、`ConversationMemoryService` 只做编排（prepare / record / compactIfNeeded）。**改任一层不得牵动另两层**。
2. **双 key、生命周期分离**：消息 `chat_memory:<id>`（LIST，TTL 7 天，`LTRIM` 保留最近 30 条）；摘要 `chat_summary:<id>`（STRING，TTL 30 天，覆盖写）。摘要**不进消息列表**——`LTRIM` 不支持“跳过某一条”，放同一列表里摘要必然被裁。代价是两个 key 可能短暂不一致，但摘要晚一轮更新不影响正确性。
3. **摘要注入走 system 文本**：由 `ChatContextAssembler.composeSystemPrompt` 拼成「角色提示 + 【历史对话摘要】+ summary」，整个 prompt 只有**一条** system 消息，不新增 `SystemMessage`。无摘要时返回值必须与 base 逐字一致（不能多个空段落）。接线后 `ChatClientConfig` 不再设 `defaultSystem`——system 的唯一来源是装配层。
4. **写入语义**（判断口诀：**能自愈的不用事务，会丢数据的才用事务**）：
   - `append` 不包 MULTI：`rightPushAll` / `trim` / `expire` 三条互不依赖，失败可自愈（多出的消息下次 trim、TTL 下次补）；
   - 压缩**必须先 `saveSummary` 再 `trimTo`**：反了会“消息已删、摘要未写”，那段对话永久丢失；先写摘要最坏只是重复描述；
   - 压缩失败不删消息、不覆盖旧摘要。
5. **旧 `ChatMemory` 已删除**：曾经手搓过一版实现（`redisChatMemory`）作为回滚路径，新链路稳定后移除。
   留下的教训有两条：
   · 官方接口只返回 `List<Message>`、只认 `USER` / `ASSISTANT`，装不下“摘要”这一档，所以必须自定义枚举；
   · 回滚前必须清 `chat_memory:*`——旧实现解析不了新写的 `AI` 类型，记忆是缓存，MySQL 才是真相。
6. **两类记忆分层**：情景记忆（说了什么，`chat_memory` + 摘要）与语义记忆（关于用户的稳定事实，`user_memory`）**分开存**。事实不要压进摘要（会被稀释），摘要不要当事实库用（会漂移）。

### 10.4 隐私与风险数据的使用边界

1. **风险判定的用途只有两个**：当轮对话（危机话术 / 同伴求助建议）与会话级语气参考。**不做实时监控**。
2. **数据不额外建表**：消息、会话 JSON、日志已经全部落库，需要时做**离线聚合分析**即可，不为此新增 `crisis_event` 表。
3. **不做实时告警**。理由：没有受训人员、没有转介流程、没有值班；后台盯着用户反而会摧毁“敢在这里说真话”的前提，过度介入可能起反作用。
4. **管理端只给聚合数**（`stats/risk` 等级分布），不按个人追踪；分析结论必须脱敏。
   保留 `GET /api/admin/sessions?riskLevel=` 的手动筛选——需要管理员权限、非推送、只用于看数据。
5. 若将来公开上线，前提是三条同时满足：用户知情同意、有专业转介通道、告警只由**用户主动求助**触发。

### 10.5 协作方式与改动前自查

**协作规矩**

1. **没有明确授权不写代码**：先说“改什么、为什么、大概多大改动”，确认后再动文件；
2. **一次只推进一件事**，不连着改多个文件——出问题才能二分定位；
3. 提方案必须同时说**代价**：延迟、token、重灌库、破坏契约，四样至少说一样；
4. 提交前跑 `mvn -o test`；改动按逻辑拆 commit，消息用中文 conventional commit。
5. **文档实时更新**：功能、参数、结论一变，当场同步三处——
   §9 对应小节的状态、`docs/rag-baseline.md` 的用例记录、学习笔记 §14 关键构造。**不要攒到最后**。

**改动前自查（逐条过，别跳）**

- [ ] 注释是 `//`、只写“为什么”（§10.2-9）
- [ ] 没有拆出不必要的小 helper / 抽象（§10.2-10、10.2-11）
- [ ] 数值 / 默认值 / 长度上限查过建表语句、实体、已有 DTO（§10.2-13）
- [ ] 权限与归属：切面 + service 双层（§10.2-12）
- [ ] 没有引入未实测的阈值（§9 3b-2 的教训：阈值静默失败）
- [ ] 失败路径有降级，不阻塞主链路（§10.2-2）
- [ ] 若改了向量库 schema → **必须提醒 DROPINDEX + 重灌**
- [ ] 语料新增：权威来源？“项目补充”标注？与已有块重复？（§9 语料治理）

---

## 11. 已知问题 / TODO

> 最后两轮（2026-12-02 九轮复查）新增的遗留项集中在文末，按「安全 / 一致性 / 性能 / 测试」分组。

### 11.1 功能与实现

- [x] ~~`riskDescription` 与 `riskLevel` 一致性~~：已改为 `RiskLevel.fromCode(...)` 统一产出 `code` + `description`，模型原值被丢弃。
- [x] ~~README "未来演进" 把已落地的 RAG、RedisChatMemory 标为未来~~：README 已更新。
- [ ] 情绪模型暂用 `qwen3.8-flash`，后续评估切换。
- [x] ~~yml 里 Redis 无密码~~：`spring.data.redis.password` 已改为必填（`${REDIS_PASSWORD}`，无默认值）；
  失效的 `spring.ai.vectorstore.redis` 配置块（硬编码 IP + `initialize-schema: true`）已删除。
- [x] ~~`logging.level.ConsultationMessageMapper: debug`~~：已注释；advisor 的 `SimpleLoggerAdvisor` 也一直处于注释状态。
- [ ] 情绪分析为流结束后异步执行，客户端断连（CANCEL）时不触发，属预期行为。
- [ ] 仓库未提供 Maven Wrapper（`mvnw` / `mvnw.cmd`），需本机安装 Maven 3.9+ 后执行 `mvn clean spring-boot:run`，或后续补 wrapper。
- [x] ~~记忆层接线~~：已完成——`chat` 去掉 advisor 与 `defaultSystem`；`prepare` 移到归属校验之后并在 `boundedElastic` 上执行；流结束后在同一个 Mono 内完成 record → AI 落库 → 情绪分析 → 压缩。
- [x] ~~摘要双写 MySQL~~：已完成——压缩时写顺序为 MySQL（真源，失败即停）→ Redis → 裁消息；`prepare` 时 Redis 摘要为空则回落 MySQL 并回填。
- [ ] **压缩防重入锁（必做）**：当前 `compactIfNeeded` 无锁，用户连发两条时两个请求可能同时压缩，后写的摘要覆盖先写的。单机用本地 `Set`（`ConcurrentHashMap.newKeySet()` + `finally` 移除）即可；多实例部署再换 Redis `SET NX EX`。
- [ ] 压缩 Prompt 待调：实测摘要里出现"新增对话中"这类元描述，且长度 549 字超过 300 字约束；需在 `MEMORY_COMPACT_PROMPT` 中加"不要提及摘要 / 对话 / 输入等元信息"，并收紧字数。
- [ ] RAG 启动期强依赖 embedding key：`initializeSchema(true)` 需要向量维度，会真的调一次 embedding 接口，key 无效会直接导致**启动失败**（已踩过一次）；考虑改成懒初始化或失败降级。
- [ ] **提交前清理调试代码**：`ChatClientConfig` 的 `SimpleLoggerAdvisor(10)` 与 yml 的
  `org.springframework.ai.chat.client.advisor: DEBUG` 只用于看 prompt，长期开启会刷屏并有开销。
- [ ] 隐晦危机表达召回：已在 `suicide.md` 补「常见的求助表达」一节（document expansion），待重测；
  若仍不命中，按 M7 方案让 riskLevel=2 时不走 RAG、直接注入干预模板。
- [x] ~~历史 token 膨胀~~：`ChatContextAssembler` 装配时把历史消息做「头 60% + 尾 40%」截断（AI 250 字 / 用户 150 字，window 20），保住 AI 结尾的引导提问；当前问题不截断。
- [x] ~~首字延迟受 provider 排队主导~~：已确认两层原因——provider 排队 + **主模型思考**（`reasoning_content`
  期间不吐 token）。产品侧接受 5~8s，靠前端占位消化；详见 [`screen-baseline.md`](screen-baseline.md) §已知结论 6/7。
- [x] ~~前置判定模型的"质量 vs 速度"~~：已定稿——主对话保 `qwen4-max`（首字 5s 可接受，共情明显更好），
  前置判定用硅基 `Qwen2.5-14B`（1~1.5s）。对比数据见 `screen-baseline.md`。
- [x] ~~14B 加反例后是否稳定判 `risk=0 / none`~~：已加「知识提问 → risk 0」反例，实测稳定。
- [ ] RAG 检索偶发 `Connection reset by peer`：已加 2s 超时 + 一次重试（根因是云 NAT 掐半开连接），
  日志与排查步骤见 `学习笔记.md §14.7-8`。
- [x] ~~启动预热~~：`StartupWarmupRunner` 启动后异步空跑一次 screen 与一次主对话（失败只告警，不阻塞就绪）；
  已改用虚拟线程，避免 2 核机器上 `commonPool` 退化为串行。
- [x] ~~断连不保存半截回复~~：`doOnComplete` 不执行即可；前端收到 `cancel`/未收到 `done` 时保留半句并提示
  「回复被中断，可重新生成」。
- [x] ~~**重新生成 = 撤销上一轮**~~：已完成——`regenerate` 标记 → 不重复存用户消息 → 删尾条 AI 消息 →
  记忆尾部弹掉一轮 → 重新生成；已压缩进摘要的轮次拒绝（7012）；请求体文本与库不一致时以库为准并告警。
- [x] ~~**M7 引用溯源**~~：已完成——`sources` 事件 + 前端「参考」列表；只给标题与章节，不给原文片段。
- [ ] 出处不可点击：当前只展示文本，若要做"点开看原文"，需要在库里保留 chunk 原文（目录 `data/rag/` 已有源文件）。
- [ ] 用户记忆库（语义记忆）：建 `user_memory` 表 + `UserMemoryService`（双通道抽取 + 按 `fact_key` 覆盖）+ `assemble` 注入【关于你】段落；删除记忆能力归入 M7。详见 §9 阶段 2。
- [ ] **风险细分信号（M7 一起做）**：`riskLevel` 维持 0/1/2 契约不变，screen 额外输出 `riskSignals`（ideation / plan / intent / means / recentAttempt）；紧急模式（plan/means/attempt）不再追问，直接给 110/120 并要求立刻找身边的人。
- [ ] **改写收益待评估**：`searchQuery` 由模型自由改写，可能引入原话没有的主题，也可能丢信息
  （实测"我睡不好觉"被改写成"失眠"，而语料原文用的就是"睡不好"）。
  先做 A/B 对比：同一批问题分别用「原话」和「改写词」检索，比 top1 命中率与分数，再决定保留改写、还是原话优先。
- [x] ~~**向量索引启动期强依赖 embedding 探测**~~：已由 `RagIndexInitializer` 解决——启动时自己
  `FT._LIST` 检查 + `FT.CREATE`（维度写死 1024、JSON、`embedding:` 前缀），失败只告警不影响启动。
  `RedisVectorStore.initializeSchema(false)`。教训保留：Spring AI 1.0.3 的 `dimensions()` 在未知模型下
  要真调一次 embed，拿不到维度会生成非法 `FT.CREATE`；且索引一直存在时永远测不到这条路径。

> 运维相关内容（Redis 容器参数、持久化验证、故障速查、上线 nginx 配置）见 [`docs/DEPLOY.md`](DEPLOY.md)。
- [ ] `MemoryTextTruncator` 重构：现在是手写字符循环 + 魔数（`/2`、把 `.` 当句末），计划改成正则切句并按字符预算取头尾。

### 11.2 九轮复查遗留（2026-12-02）

> 复查修了 13 处，这里只记「知道但不改」的，每项都写了理由——**知道边界在哪比全修重要**。

**安全**

- [ ] Redis `6379` / RedisInsight `8001` 映射到 `0.0.0.0`，公网可直连。
      **正确做法是云控制台的安全组限制来源 IP**，不是改 compose（本地开发还要连）。
- [ ] 未配 `authenticationEntryPoint`：未认证请求返回 **403 + `A0300`** 而非标准 401。
      前端能处理（`A0300` 在失效集合里），但语义不严谨；改要联动前端 401 分支。
- [ ] 登录无失败次数限制：可用 Redis 计数器 + 滑动窗口做「5 次锁 5 分钟」。
- [ ] 修改密码只失效**当前** token：其他设备的登录仍有效。全端下线需引入用户级 token 版本号。
- [ ] 注册的用户名/邮箱唯一性靠「先查后插」，并发下有竞态；依赖数据库唯一索引兜底。
- [ ] 登录查询是 `username = X OR email = X`，理论可能命中两个用户（某人邮箱等于他人用户名）导致
      `TooManyResultsException`；概率极低。

**数据一致性**

- [ ] chunk id 用文件名（`depression.md#0`）：**两个子目录放同名文件会互相覆盖且无报错**。
      以后加语料若出现重名，需把 `source` 改成相对路径（`who/depression.md`）并全量重灌。
- [ ] `getMessages` 直接返回 `ConsultationMessage` 实体，会把 `aiModel` 等内部字段带给前端（非安全问题）。

**性能**

- [ ] 每个请求 1 次 Redis（黑名单 `hasKey`）+ 1 次 MySQL（用户状态）。当前低并发可接受；
      加本地缓存会引入「禁用用户延迟生效」的新矛盾，暂不做。

**测试**

- [ ] `rollbackLastTurn`（重新生成回滚）、SSE 全链路、并发压缩都没有自动化测试。
      这些依赖 5+ 个 bean，单测会变成 mock 大杂烩，应改用 `@SpringBootTest` + 真 MySQL/Redis 做集成测试（并入 M14）。

---

## 12. 环境与部署

### 12.1 前置依赖
- JDK 21+、Maven 3.9+
- MySQL 8+、Redis 7+（建议 Redis Stack，支持向量检索）
- 可用的 OpenAI-compatible 模型服务

### 12.2 数据库
```sql
CREATE DATABASE mental_health_assist DEFAULT CHARACTER SET utf8mb4;
```
按实体补充用户、会话、消息表结构，并为 `session_id`、`user_id` 等高频条件建索引。

### 12.3 环境变量（不要提交真实密钥）
```bash
export DASHSCOPE_API_KEY="your-api-key"
export SILICONFLOW_API_KEY="your-api-key"
export JWT_SECRET_KEY="a-long-random-secret-at-least-256-bits"
export MYSQL_PASSWORD="your-db-password"
```

### 12.4 本地启动
```bash
mvn clean spring-boot:run      # 需本机已安装 Maven 3.9+（仓库暂无 mvnw 包装器）
```
服务默认 `8080` 端口。

### 12.5 云端
- 腾讯云轻量服务器 `49.232.209.73`，Ubuntu 24.04，Docker。
- Redis 端口 6379（业务/记忆/向量），RedisInsight 8001。
- **安全要求**：Redis 6379 不可无密码暴露公网（历史曾因裸奔被扫描导致服务器强制关机）。

---

## 13. 给 AI 的开发提示（关键注意点）

1. **改情绪相关代码前**，先确认改的是 `EmotionAnalysisService`（单条/总结）还是 `RiskAssessor`（规则），别混。
2. **动 `EmotionResult` 字段时**，必须同步改 `PromptManage.EMOTION_COMPLETE_ANALYSIS_PROMPT`，否则模型输出与 DTO 对不上（Jackson 会静默丢字段，不报错，最容易踩）。
3. **新增 ChatClient 时**，用注入 `ChatClient.Builder`（prototype），不要 `ChatClient.builder(chatModel)` 手动构建（会丢默认 options / MessageConverter / Observation）。
4. **情绪分析类调用不要复用主 `chat` client**，否则污染 Redis 记忆。
5. **Reactor 里给外部变量赋值前**，先想清楚：变量必须在 lambda 内部声明或 `return` 出去，否则编译报 "effectively final"。
6. **`@Value` 字段在构造器里是 null**，需要构造器参数注入。
7. 依赖方向一旦发现循环，**重构**而不是 `@Lazy`。
8. 改风险等级文案时只动 `RiskLevel` 枚举，业务代码里不要再写第二份映射。
