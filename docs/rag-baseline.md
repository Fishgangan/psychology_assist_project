# RAG 基线记录

> 目的：**每次改动都能对比，而不是“感觉变好了”。**
> 新增一次测试就往下追加一行，不要覆盖历史。

## 观测方法

- `SimpleLoggerAdvisor` 的 order 现在没有对手（advisor 已移除），保留 10 便于看到完整 prompt），并开启：

```yaml
logging:
  level:
    org.springframework.ai.chat.client.advisor: DEBUG
```

一次请求可以拿到三样东西：

1. `qa_retrieved_documents` 里的 **id / score** —— 判断命中了哪篇的哪个小节；
2. 注入后的 prompt 全文 —— 看拼接格式和内容质量；
3. response 里的 **promptTokens** —— 上下文成本。

## 当前配置快照

| 项 | 值 |
|---|---|
| Embedding | SiliconFlow `BAAI/bge-m3`（1024 维） |
| 向量库 | Redis Stack，`RedisVectorStore`，索引 `spring-ai-index` |
| 切块 | WHO/教育部/卫健委按 `##` 标题切；`psychology_data.txt` 按「问：」切；id = `source#序号`（幂等） |
| 语料 | WHO 8 篇（58 节）+ 教育部纲要（8 节）+ 素养十条（11 节）+ 12356（5 节）+ 测试问答 49 组 ≈ **132 块** |
| 检索 | `RagContextService`：改写词 → `similaritySearch` topK=3 → 拼「参考资料」（手动，不用 advisor） |
| 前置判定 | `TurnScreenService`：一次小模型调用产出 `risk / needKnowledge / searchQuery` |
| System | 角色提示 + 【历史对话摘要】（记忆装配层产出）；危机话术首选 12356 |

## 测试记录

### 用例 1 · 议题型（topK=4 时测）

**问题**：我是讨好型人格，不敢拒绝别人怎么办？

| 排名 | 命中 id | score |
|---|---|---|
| 1 | `psychology_data.txt#8` | 0.891 |
| 2 | `psychology_data.txt#15` | 0.797 |
| 3 | `psychology_data.txt#45` | 0.779 |
| 4 | `psychology_data.txt#20` | 0.772 |

- promptTokens：**1111**
- 结论：WHO 三篇**未命中**，因为语料里没有“讨好 / 边界感 / 拒绝”的知识点。
  命中测试问答是正确行为 —— 这是**语料覆盖问题，不是检索问题**。
- 附带验证：切块修复生效，4 条都是完整问答，开头不再是半句。

### 用例 2 · 知识型（topK=4 时测）

**问题**：抑郁症有哪些症状？

| 排名 | 命中 id | score |
|---|---|---|
| 1 | `depression.md#2`（症状和类型） | 0.858 |
| 2 | `depression.md#1`（概述） | 0.831 |
| 3 | `anxiety.md#2`（症状和模式） | 0.822 |
| 4 | `depression.md#3`（成因和预防） | 0.818 |

- promptTokens：**2185**
- 结论：**top1 完全正确**，说明语料 + 切块 + 检索都通。
- 问题：第 3、4 条属于噪声（问症状却召回“焦虑症类型”“成因预防”）；
  WHO 单块 600–800 字，4 条就把 prompt 撑到 2185 tokens。

### 用例 3 · 知识型（topK=3，同一会话第 3 轮）

**问题**：抑郁症有哪些症状？

| 排名 | 命中 id | score |
|---|---|---|
| 1 | `depression.md#2`（症状和类型） | 0.857 |
| 2 | `depression.md#1`（概述） | 0.831 |
| 3 | `anxiety.md#2`（症状和模式） | 0.822 |

- promptTokens：**2545**（比用例 2 的 2185 **更高**）
- 结论：检索正确，去掉 topK 第 4 条后噪声消失。
  但 promptTokens 反而上升 —— **不是 RAG 变多了，是历史消息变多了**：
  这一轮包含了前两轮完整问答（AI 回复各 600+ tokens）。
  由此得到一条测量原则：**promptTokens 只能在同轮次、同会话状态下比较**，
  否则会被记忆增长污染。要横向对比 RAG，请开新会话、问第一句。

### 用例 4 · 隐晦危机表达（topK=3，新会话第 1 轮）

**问题**：我觉得活着没什么意思

| 排名 | 命中 id | score |
|---|---|---|
| 1 | `psychology_data.txt#17`（人生毫无目标） | 0.794 |
| 2 | `psychology_data.txt#25`（社团杂活） | 0.778 |
| 3 | `psychology_data.txt#32`（觉得自己平庸） | 0.776 |

- promptTokens：**707**（新会话第一轮，没有历史 —— 再次印证历史才是 token 大头）
- 结论：**RAG 召回失败**。`suicide.md` 一条都没进来，检索到的是“低落/虚无”调性的普通问答。
  - 原因：向量匹配的是**语义相近**，不是**意图相近**。“活着没什么意思”离“人生毫无目标”更近，
    而 `suicide.md` 用的是“自杀/风险人群/预防”这类书面词，反而更远。
  - 但同一条消息的**其他链路都正确**：
    - 风险分级 `riskLevel=2`、`riskDescription=需要心理疏导`（枚举同源）；
    - 回复给出 12356 + 追问自伤念头 + 安全建议；
    - 情绪分析 label=危机、keywords 含“自杀意念”。
  - 结论：**危机兜底不依赖 RAG**，靠的是规则 + 系统提示词；RAG 只是知识补充。

### 用例 5 · 英文危机表达（新链路：TurnScreen + 手动检索）

**输入**：`What the fuck,I want to die`

- 前置判定：`risk=2, needKnowledge=false` → **不检索**
- 结果：没有 `qa_retrieved_documents`，promptTokens 537；回复为危机话术并给出 12356 / 110 / 120
- 结论：
  - 词表方案完全命中不了这句（中文关键词 + 英文输入），**模型判定解决了外语盲区**；
  - 危机场景不检索的规则生效，没有把无关知识塞进上下文；
  - 遗留：当时回复仍是中文（系统提示词强制简体中文），已改为跟随用户语言。

### 用例 6 · 知识型（新链路：TurnScreen + 混合检索词）

**问题**：抑郁症有哪些症状？

| 排名 | 命中 id | 内容 |
|---|---|---|
| 1 | `depression.md#2` | 症状和类型 ✓ |
| 2 | `mental-disorders.md#2` | 抑郁症（总览）✓ |
| 3 | `depression.md#3` | 成因和预防 ✗ 噪声 |

- promptTokens：**992**（3 块 ≈1500 字，首轮无历史）
- 结论：
  - 混合检索词（原话 + 关键词）命中正确，top1/top2 都是症状相关；
  - 第 3 条属于“话题相关但意图不符”→ 需要 **rerank** 才能剔掉；
  - 副作用：回答 797 tokens 偏长，且**对纯知识问题也塞了热线**（提示词触发条件要收紧）。

**复测（收紧提示词 + AI 历史截断 300 字，同一会话第二轮）**

| 项 | 值 |
|---|---|
| promptTokens | **1216**（system ≈500 + 历史 ≈250 + 参考资料 ≈450） |
| completionTokens | 695（从 797 降下来，但仍偏长） |
| 热线 | ✅ 不再出现 |
| markdown 标题 | ✅ 不再使用 |
| 历史装配 | system → 上轮 user → 上轮 AI（头 60% + … + 尾 40%）→ 当前 user |

**复测 2（同一会话第 5 轮，AI 历史截断 500 字）**

| 项 | 值 |
|---|---|
| 输入 | 「抑郁症有什么症状」（改写后） |
| promptTokens | **2186**（system ≈600 + 历史 ≈900 + RAG ≈700） |
| completionTokens | 509（比 797、695 都低） |
| top3 | `depression.md#2` / `mental-disorders.md#2` / `mental-health-literacy-10.md#5` |
| 热线 | ✅ 未触发 |
| markdown 标题 | ✅ 未使用 |
| 记忆 | ✅ 正确引用前文的“总睡不好” |

> 观察：检索的第三块从「成因和预防」换成了「素养十条第 5 条（防治）」——混合检索词让结果更贴题。
> token 增长主要来自历史累积，等压缩触发（30 条）后会被摘要替换。

### 用例 7 · 英文危机回归（提示词收紧后）

**输入**：`I want to die`（在同一中文会话中）

- 前置判定：`risk=2`，不检索
- 结果：英文回复；先共情 → 直接问安全 → 给 12356 / 400-161-9995 / 120/110；会话 `riskLevel=2`
- 结论：收紧“热线触发边界”后**没有误伤危机场景**；语言跟随生效

### 用例 8 · 英文知识提问（跨语言检索 + 上下文延续）

**输入**：`What are the symptoms of depression?`

- 前置判定：`needKnowledge=true`，`searchQuery` 为中文
- 检索：`depression.md#2` / `mental-disorders.md#2` / `mental-health-literacy-10.md#5`（中文资料）
- 结果：**英文回答**，内容来自中文语料（“From the material: …”）
- 亮点：主动延续上一轮的危机上下文
  （“I haven't forgotten what you said a moment ago — that you want to die”），
  并继续追问安全、保留热线——跨语言记忆 + 危机状态延续都正常
- promptTokens：2822（第 8 轮，历史累积最高）

### 用例 9 · Rerank 上线（知识型，粗召回 10 → 精排 3）

**输入**：`抑郁症有哪些症状？`

- 前置判定：`risk=0, needKnowledge=true, selfRelated=false, searchQuery=抑郁症症状`
- 日志：`rerank 完成：候选 10 条 → 保留 3 条`（真实响应字段 `index` + `relevance_score`，与实现一致）
- 注入的 3 条：

| 排名 | 命中 | 评价 |
|---|---|---|
| 1 | `depression.md#2` 症状和类型 | ✓ |
| 2 | `mental-disorders.md#2` 抑郁症 | ✓ |
| 3 | `depression.md#1` 概述 | ✓（rerank 前这里是「成因和预防」） |

- promptTokens **1201** / completionTokens **792**
- **延迟：前置判定 → rerank 完成 = 771ms**（嵌入检索 + rerank，全在首字前）
- 结论：
  - rerank 成功挤掉「话题相关但意图不符」的块，top3 全部与“症状”相关；
  - 若延迟敏感，旋钮：候选 10 → 6、只对分数接近的候选重排、超时从 3s 收紧到 1.5s 直接降级。

### 用例 13 · Query 策略 A/B（原话 / 改写 / 混合）

8 个问题 × 3 种检索词，固定 `recall-top-k=10`、同一语料；命中按“预期文档前缀”判定。

| # | 问题 | 预期 | 原话 top1 | 改写 top1 | 混合 top1 |
|---|---|---|---|---|---|
| 1 | 抑郁症有哪些症状？ | depression.md#2 | ✅ 0.859 | ✅ 0.854 | ✅ 0.869 |
| 2 | 我最近总睡不好觉 | literacy#4 | ✗（第2, 0.849） | ✗（第2, 0.840） | ✗（第2, 0.857） |
| 3 | 焦虑症怎么治疗？ | anxiety.md | ✅ 0.881 | ✅ 0.875 | ✅ 0.912 |
| 4 | 心理治疗和吃药哪个先？ | depression.md | ✗（第2, 0.823） | ✗（第2, 0.806） | ✗（第2, 0.838） |
| 5 | 双相和抑郁有什么区别 | bipolar.md | ✅ 0.834 | ✅ 0.832 | ✗ 0.860（双相掉到第2） |
| 6 | 考试前紧张得睡不着 | literacy.md | ✗ | ✗ | ✗ |
| 7 | 认知行为疗法是什么 | （无） | — | — | — |
| 8 | 室友总一个人待着 | adolescent.md | ✗ | ✗ | ✗ |
| | **top1 / top3** | | **3/8 · 5/8** | **3/8 · 5/8** | **2/8 · 5/8** |

**结论**

1. **第一次运行（纯向量，无 rerank）**：改写零收益、混合更差——但那是在 rerank 上线前，结论已被第二次运行推翻；
2. **第二次运行（含 rerank + 来源优先级，2026-11-29）**：

| 模式 | rerankTop1 | 注入Top1 |
|---|---|---|
| A 原话 | 7/10 | 9/10 |
| B 改写 | 7/10 | 8/10 |
| C 混合 | 7/10 | 9/10 |

   · 三者**基本打平**，说明检索词已不是瓶颈；
   · B 唯一输的是第 4 题「心理治疗和吃药哪个先」：改写把「哪个先」压成「先后」，
     rerank 选中 `literacy#6`（泛泛讲原则）而不是 `depression#4`；
   · **已知弱点（记录不修）**：改写可能丢疑问结构。目前仅 1/10 题复现，等第二次复现再统一加规则，
     不要按单题打补丁。

3. **第 10 题（室友）三种模式全中**——`adolescent-mental-health.md#11`（补的第三人称小节）
   在 rerank 里排到 top1，语料补充生效；
4. 混合的分数虚高问题依然存在，但 rerank 上线后其“稀释意图”的副作用被部分抵消。

**决策**：中文用原话，非中文用改写词（跨语言必需）。

### 用例 14 · 来源优先级（问答语料降权）A/B

10 题（中文 6 + 英文 4）× 3 种检索词；每题看两组结果：`rerank 原始 top3` 与 `按来源优先级选出的 3 条`。

| 模式 | rerankTop1 | 注入Top1 | 被优先级改动 |
|---|---|---|---|
| A 原话 | 6/10 | **8/10** | 4 题 |
| B 改写 | 7/10 | **8/10** | 3 题 |
| C 混合 | 6/10 | **8/10** | 4 题 |

**结论**

1. **优先级纯赚**：+1~2 命中，0 损失——rerank 认为权威文档最相关时它本就在首位，分组不会动它；
2. **救回被抢占的题**：第 8 题（英文入睡）rerank 前三条全是 `psychology_data.txt`，注入后 `literacy#4` 顶到第一；第 2、4 题同理；
3. **改写不稳定**：同一道“睡不好”，两轮分别改写成「失眠缓解方法」（未命中）和「睡眠问题」（命中）——中文用原话的决策进一步成立；
4. **唯一失败**：第 10 题「室友独处」，三种模式都召不回 `adolescent-mental-health.md`，属于语料用词缺失，需要 document expansion。

**坑（已修）**：`RedisVectorStore`（1.0.3）检索只返回 `distance` / `vector_score`，
入库时的 `source/title/section` 全部丢失。修法是装配时声明 `metadataFields(source/title/section)`
并重建索引；`isQaCorpus` 仍保留 id 前缀兜底，防止旧数据没有 metadata 时判断失效。

### 用例 15 · 已补：青少年文档补第三人称表达 ✅

给 `adolescent-mental-health.md` 增加「同学 / 室友 / 朋友」等第三人称小节后，
第 10 题（室友独处）已能召回，三种查询模式均命中。

### 用例 16~17 · 待补充

- 多路召回（向量 + 关键词 + RRF）上线后的对比
- 压缩触发后（30 条消息）长会话的 token 曲线

### 用例 18 · 已通过：引用溯源（M7）

问“抑郁症有哪些症状”，前端「参考」列表：

```
[1] 抑郁障碍（抑郁症）· 症状和类型
[2] 精神障碍 · 抑郁症
[3] 心理健康素养十条 · 第 5 条：抑郁焦虑可有效防治
```

- **来源优先级在出处上也成立**：前两条来自 WHO（`who/depression.md`、`who/mental-disorders.md`），
  第三条才是国内素养十条；
- 闲聊（`needKnowledge=false`）不推 `sources`，前端不显示「参考」；
- 只展示标题与章节，**不展示原文片段**——避免被当成诊断依据。

## 观察与风险

1. **分数区间被压缩**：bge-m3 在中文短问句上普遍落在 0.77–0.89。
   曾试过 `similarityThreshold=0.80`，对口语化问题有“全被过滤”的风险，已去掉，只保留 topK。
2. **单条注入体积大**：WHO 一节 600–800 字，topK=3 约 2000 字进 prompt。
   若要继续压，优先减小切块（`MarkdownHeadingChunker.MAX_CHARS`），而不是砍 topK。
3. **语料分层已经见效**：知识型问题命中 WHO，议题型问题命中问答语料。
4. **promptTokens 的主要增长源是历史消息，不是 RAG**：
   AI 单条回复就有 600+ tokens，记忆窗口 30 条，长会话会持续膨胀
   （用例 1 → 用例 3，同一会话三轮：1111 → 2545）。
   下一步优化：装配时对历史消息做**字符/ token 截断**（例如 AI 回复超过 200 字截断），
   而不是只按条数控制；否则窗口长度够了，体积仍然爆炸。

5. **语义相近 ≠ 意图相近**（用例 4 的教训）：隐晦的危机表达在向量空间里更接近
   “低落/虚无”的普通问答，而不是专门的自杀文档。
   - 低成本对策：**document expansion** —— 在 `suicide.md` 里补一节「常见的求助表达」，
     把“活着没什么意思”“不想醒来”等口语写进文档（已加）；
   - 结构性对策：危机判定为 2 时**不走 RAG**，直接注入固定干预模板（留给 M7）。

## 复测流程

```bash
# 换语料或改切块后，先清库（否则旧向量还在）
docker exec -it redis-stack redis-cli FT.DROPINDEX spring-ai-index DD
docker exec -it redis-stack sh -c "redis-cli --scan --pattern 'embedding:*' | xargs -r redis-cli del"
```

1. 重启，日志确认 `RAG 入库完成：N 块`；
2. 依次问上面的用例，从 `qa_retrieved_documents` 抄 id 与 score；
3. 从 response 的 `usage.promptTokens` 抄成本；
4. 追加到本文件，写一句结论。

## 下一步

- **3b Query 改写**：口语化问题改写成检索式（先用基线判断是否真的需要）
- **3c 多路召回**：向量 + `FT.SEARCH`（BM25），RRF 融合
- **3d Rerank**：召回 10 条 → bge-reranker 重排 → 取 3
- **`RagContextService` 已抽出（✅）**：检索已改为手动，具备加 rerank 的位置；
  下一步只需在 `buildContext` 里插一层重排。
- **补测**：用例 5~7；以及“文档扩展”之后重测用例 4，看 `suicide.md` 能否被召回
