# 社区模块设计草案

> 状态：**未开工**，本文只是设计记录，代码一行没写。
> 定位：从“一对一对话”扩展到“用户之间的互相支持”，是项目的第二阶段。
> 原则：**宁可少做功能，也不能出事**——心理社区的成本 80% 在审核与氛围治理。

---

## 1. 目标与非目标

**目标**

- 让用户把“说不出口的话”匿名说出来，得到同类回应；
- 复用现有能力：风险判定、管理端、权限体系。

**非目标（明确不做）**

- ❌ 私信 / 关注 / 好友（骚扰重灾区，且与“匿名”冲突）
- ❌ 点赞排行榜、最热/最惨榜（会鼓励表演性宣泄）
- ❌ 算法推荐流（前期一律时间序）
- ❌ 公开用户主页（匿名社区不做身份聚合）

---

## 2. 匿名模型

匿名不是“没有身份”，而是“**身份只对系统可见**”。

| 场景 | 规则 |
|---|---|
| 发帖昵称 | 每条帖子生成一个稳定昵称，如「安静的鲸鱼」，同一帖子内回复沿用 |
| 跨帖关联 | 不可关联：不同帖子昵称不同，前端不展示用户 id |
| 后台 | 仍保存 `user_id`，用于限流、封禁、应对违法内容 |
| 展示 | 列表/详情只显示匿名昵称 |

> 生成规则：形容词 + 动物，从固定词表组合，不随机造词。

---

## 3. 数据模型（草案）

```sql
CREATE TABLE community_post (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id     BIGINT       NOT NULL COMMENT '真实作者，仅后台可见',
    anon_name   VARCHAR(32)  NOT NULL COMMENT '展示用匿名昵称',
    content     TEXT         NOT NULL,
    risk_level  TINYINT      NOT NULL DEFAULT 0 COMMENT '发帖时判定 0/1/2',
    status      TINYINT      NOT NULL DEFAULT 0 COMMENT '0 待审 1 通过 2 驳回 3 已隐藏',
    created_at  DATETIME     NOT NULL,
    KEY idx_status_created (status, created_at)
);

CREATE TABLE community_comment (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    post_id    BIGINT       NOT NULL,
    user_id    BIGINT       NOT NULL,
    anon_name  VARCHAR(32)  NOT NULL,
    content    TEXT         NOT NULL,
    status     TINYINT      NOT NULL DEFAULT 1,
    created_at DATETIME     NOT NULL,
    KEY idx_post_created (post_id, created_at)
);

CREATE TABLE community_report (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    target_type VARCHAR(16) NOT NULL COMMENT 'post / comment',
    target_id   BIGINT      NOT NULL,
    reporter_id BIGINT      NOT NULL,
    reason      VARCHAR(200),
    status      TINYINT     NOT NULL DEFAULT 0 COMMENT '0 待处理 1 已处理',
    created_at  DATETIME    NOT NULL
);
```

---

## 4. 发布流程（关键在审核）

```
用户提交
  → 长度/频率校验（同一用户 N 分钟内最多 M 条）
  → 风险判定（复用 TurnScreenService 或轻量版）
      ├─ risk = 2（本人自伤） → 不入公开流，只回给作者危机资源
      ├─ risk = 1            → 进审核队列，人工看
      └─ risk = 0            → 直接发布
  → 落库 + 返回
```

**为什么要先审再发**：公开区出现自杀计划、辱骂、诱导自伤，代价远大于“发布慢一点”。
**本项目已定：先审后发**（risk=0 也进队列，人工过一眼再公开）。

---

## 5. 内容安全

| 风险 | 处理 |
|---|---|
| 自伤/自杀内容 | 不进公开流；给作者危机资源；管理员可见 |
| 辱骂/攻击他人 | 审核驳回，累计违规封禁 |
| 触发他人的描述（细节、方法） | 驳回或要求改写，**禁止描述具体方式** |
| 广告/引流 | 直接驳回 |
| 违法内容 | 保留证据 + 封禁，按平台要求处理 |

---

## 6. 氛围设计

比审核更难的是“这里的人怎么说话”。

- 回复按钮文案用**「我也有过」**而不是「赞」；
- 发布页给一句提示：「不用给建议，说‘我在’也可以」；
- **不做热度排序**，只按时间；
- 置顶一条社区公约（4 条以内）；
- 高风险帖子下面自动附一句「如果你现在很难受，可以拨打 12356」。

---

## 7. 管理端（复用现有后台）

新增一个「社区」页签：

- 待审队列（帖子/评论）；
- 举报处理；
- 一键隐藏 / 驳回 / 封禁作者；
- 统计：待审数、举报数、被封数。

---

## 8. 分期计划

| 阶段 | 内容 | 说明 |
|---|---|---|
| **V0** | 匿名发帖 + 时间流 + 只读 | 没有评论，先把“发布 + 审核”跑通 |
| **V1** | 评论 + 举报 | 回复保持「我也有过」的形态 |
| **V2** | 审核队列 + 封禁 + 统计 | 管理端补齐 |
| **V3**（可选） | 话题标签、同校筛选 | 需要用户规模支撑，否则没人用 |

---

## 9. 成本估计（仅供参考）

| 部分 | 工作量 |
|---|---|
| 表 + 后端 CRUD | 1 天 |
| 匿名昵称生成 + 限流 | 半天 |
| 审核接入（风险判定） | 半天 |
| 前端三个页面 | 1~2 天 |
| 管理端页签 | 半天 |

**真正的成本不在这张表里**——上线后的日常审核和氛围维护才是。

---

## 10. 待定的问题

1. 只对**本校**开放还是全开放？（同校更容易有信任感，但用户量不够会冷清）
2. 发帖要不要“先审后发”，还是“先发后审 + 举报下架”？
3. 匿名昵称是否允许用户自己换？（换了就可能被用来伪装）
4. 冷启动怎么办？（心理社区最怕空荡荡，前期可能要自己写几条真实感的内容）

---

_最后更新：2026-11-30（草案，未实现）_
