# RAG 语料来源与许可

> 本文件记录向量库中知识文档的来源、许可以及更新方式。
> **不要把出处不明的材料放进 `resources/data/rag/`。**

## 当前语料

| 文件 | 标题 | 来源 | 许可 |
|---|---|---|---|
| `data/rag/who/mental-health.md` | 精神卫生 | [WHO 实况报道](https://www.who.int/zh/news-room/fact-sheets/detail/mental-health-strengthening-our-response) | CC BY-NC-SA 3.0 IGO |
| `data/rag/who/depression.md` | 抑郁障碍（抑郁症） | [WHO 实况报道](https://www.who.int/zh/news-room/fact-sheets/detail/depression) | CC BY-NC-SA 3.0 IGO |
| `data/rag/who/anxiety.md` | 焦虑症 | [WHO 实况报道](https://www.who.int/zh/news-room/fact-sheets/detail/anxiety-disorders) | CC BY-NC-SA 3.0 IGO |
| `data/rag/who/adolescent-mental-health.md` | 青少年精神卫生 | [WHO 实况报道](https://www.who.int/zh/news-room/fact-sheets/detail/adolescent-mental-health) | CC BY-NC-SA 3.0 IGO |
| `data/rag/who/mental-disorders.md` | 精神障碍（总览） | [WHO 实况报道](https://www.who.int/zh/news-room/fact-sheets/detail/mental-disorders) | CC BY-NC-SA 3.0 IGO |
| `data/rag/who/suicide.md` | 自杀 | [WHO 实况报道](https://www.who.int/zh/news-room/fact-sheets/detail/suicide) | CC BY-NC-SA 3.0 IGO |
| `data/rag/who/bipolar-disorder.md` | 双相情感障碍 | [WHO 实况报道](https://www.who.int/zh/news-room/fact-sheets/detail/bipolar-disorder) | CC BY-NC-SA 3.0 IGO |
| `data/rag/who/ptsd.md` | 创伤后应激障碍 | [WHO 实况报道](https://www.who.int/zh/news-room/fact-sheets/detail/post-traumatic-stress-disorder) | CC BY-NC-SA 3.0 IGO |
| `data/rag/cn/moe-college-mental-health-guideline.md` | 高等学校学生心理健康教育指导纲要 | [教育部（教党〔2018〕41号）](http://www.moe.gov.cn/srcsite/A12/moe_1407/s3020/201807/t20180713_342992.html) | 政府公开文件 |
| `data/rag/cn/mental-health-literacy-10.md` | 心理健康素养十条 | 国家卫生健康委员会疾控局（2018） | 政府公开科普材料 |
| `data/rag/cn/hotline-12356.md` | 全国统一心理援助热线 12356 | 国家卫生健康委员会通知（文本由项目维护者提供） | 政府公开文件 |
| `data/rag/cn/sleep-insomnia.md` | 失眠与睡眠卫生 | 中华医学会《中国成人失眠诊断与治疗指南（2023 版）》；中国睡眠研究会《基层医疗机构失眠症诊断和治疗中国专家共识（2024）》 | 要点摘编（引用来源，非逐字转载） |
| `data/rag/cn/stress-management.md` | 压力管理与情绪急救 | 项目整理（CBT / 行为激活 / 放松训练通用做法） | **项目自撰，非权威转载** |
| `data/rag/cn/cyberbullying.md` | 网络霸凌与校园人际伤害 | 项目整理（参考教育部学生欺凌治理相关文件名称） | **项目自撰，非权威转载** |
| `data/rag/who/gaming-disorder.md` | 游戏障碍 | WHO ICD-11 游戏障碍条目；中国药物滥用防治协会专家解读 | 要点摘编（WHO CC BY-NC-SA） |
| `data/rag/who/alcohol-harmful-use.md` | 有害使用酒精 | WHO《酒精实况报道》第 349 号 | CC BY-NC-SA 3.0 IGO |
| `data/rag/who/older-adults-mental-health.md` | 老年人精神健康 | WHO 中文实况报道（2026-07-20） | CC BY-NC-SA 3.0 IGO |
| `data/rag/who/eating-disorders.md` | 进食障碍 | WHO《精神障碍》实况报道中相关部分 + 项目补充的识别建议 | 摘编 + 项目补充 |
| `data/psychology_data.txt` | 心理问答测试语料 | 项目内测试数据 | 项目自有 |

WHO 内容按 **CC BY-NC-SA 3.0 IGO** 使用：非商业（本项目为公益项目）、署名、相同方式共享。
对外展示时需保留来源标注。

## 语料结构

- **知识层**（`data/rag/who/`、`data/rag/cn/`）：疾病科普、官方政策、求助渠道，按 `##` 小节切块，每块带《文档标题》前缀；
- **议题层**（`data/psychology_data.txt`）：问答式测试语料，按「问：」切块；
- 当前规模：**18 篇文档（WHO 12 + 中文 6）** + 49 组问答。
  入库块数以启动日志为准：新增语料前为 133 块，本次补 7 篇后请按
  `RAG 数据加载完成：入库 N 块` 的数字回填本节。

> 三类文档要分清：**原文转载/摘编**（WHO、政府文件）、**指南摘编**（睡眠）、
> **项目自撰**（压力管理、网络霸凌）。自撰文档在文件头和本表都已标注，
> 不要对外说成权威文件。

## 建议补充（尚未抓取）

- [ ] 精神分裂症、自闭症（WHO 有中文实况报道，按需补）
- [ ] 高校心理中心的公开科普材料（各校差异大，选本校的）
- [ ] WHO《在压力下做重要的事情》自助手册（中文链接已失效，需找可用版本）
- [ ] 亲密关系/失恋、家庭关系（无权威来源，暂以模型回应 + 追问为主）

## 新增一篇文档的流程

1. 抓取原文，清洗成 Markdown：保留 `# 标题` 与 `## 小节`，删掉导航、评论、相关链接；
2. 文件头加 HTML 注释：`source` / `title` / `license` / `publisher`；
3. 放到 `src/main/resources/data/rag/<来源>/`；
4. 清一次旧向量（见下），重启应用自动入库。

## 清空向量库（换语料后必须做）

```bash
redis-cli --scan --pattern 'embedding:*' | xargs -r redis-cli del
redis-cli FT.DROPINDEX spring-ai-index DD
```

`spring-ai-index` 与 `embedding:` 是 `RedisVectorStore` 的默认命名。
