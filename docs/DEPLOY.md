# 部署与运维手册

> 记录跑起来需要知道的一切：本地怎么起、Redis 怎么配、坏了怎么救。
> 本地开发看第 1 节，服务器相关看第 2 节，出问题查第 4 节。

---

## 0. 环境变量与可调参数

### 0.1 必填（缺了启动失败）

| 变量 | 用途 |
|---|---|
| `MYSQL_PASSWORD` | 数据库密码 |
| `REDIS_HOST` | Redis 地址（本地与容器不同，必须显式指定） |
| `REDIS_PASSWORD` | Redis 密码 |
| `DASHSCOPE_API_KEY` | 对话 / 情绪模型 |
| `SILICONFLOW_API_KEY` | embedding + rerank |
| `JWT_SECRET_KEY` | token 签名，建议 32 位以上随机串 |

### 0.2 选填（有默认值，容器里由 compose 注入）

| 变量 | 默认 | 说明 |
|---|---|---|
| `MYSQL_HOST` | `localhost` | compose 里是 `mysql` |
| `MYSQL_PORT` | `3306` | |
| `MYSQL_DATABASE` | `mental_health_assist` | |
| `MYSQL_USERNAME` | `root` | |
| `REDIS_PORT` | `6379` | |
| `UPLOAD_DIR` | `uploads` | 容器里 `/app/uploads`，需挂卷 |

### 0.3 可调参数（`application.yml`）

| 配置项 | 默认 | 含义 |
|---|---|---|
| `memory.window` | 30 | 记忆保留的原始消息条数 |
| `memory.compact.threshold` / `keep` | 30 / 10 | 满 30 条压缩，压缩后留 10 条 |
| `rag.recall-top-k` | 10 | 向量召回条数 |
| `rag.rerank.enabled` | true | 关闭则用向量顺序 |
| `rag.rerank.model` | `BAAI/bge-reranker-v2-m3` | 重排模型 |
| `rag.rerank.timeout-ms` | 3000 | 超时降级 |
| `spring.servlet.multipart.max-file-size` | 3MB | 头像上传上限 |

> 原则：**密钥类没默认值（fail fast），参数类给默认值**——默认值错了顶多慢一点，密钥错了会错得不明不白。

---

## 1. 本地运行

### 1.1 后端

```powershell
# 需要环境变量：MYSQL_PASSWORD / REDIS_PASSWORD / DASHSCOPE_API_KEY / SILICONFLOW_API_KEY / JWT_SECRET_KEY
mvn -o spring-boot:run
```

IDEA 里跑也行，但 **Environment variables 必须包含上面四个**——改 AB 测试参数时容易误删，
表现是启动直接报 `Could not resolve placeholder` 或 RAG 相关异常。

### 1.2 前端

```powershell
cd frontend
npm install
npm run dev        # http://localhost:5173
```

开发期 `/api` 走 vite 代理到 `localhost:8080`，同源，不用配 CORS。

---

## 2. Redis（腾讯云轻量服务器，49.232.209.73）
### 2.1 容器启动参数（重要）

```bash
sudo docker run -d --name redis-stack \
  -p 6379:6379 \
  -v redis-data:/data \
  -e REDIS_ARGS="--appendonly yes --requirepass 你的强密码" \
  redis/redis-stack:latest
```

三个关键点，缺一个就埋坑：

| 参数 | 作用 | 缺了会怎样 |
|---|---|---|
| `-v redis-data:/data` | 数据落到宿主机卷 | `docker rm` 重建容器即丢数据 |
| `-e REDIS_ARGS="--appendonly yes"` | 启动即开 AOF | 只开 RDB，变更数没到阈值就丢；`CONFIG REWRITE` 会报 "running without a config file" |
| `-p 6379:6379` | 端口映射 | 后端连不上 |
| `--requirepass` | 密码 | 公网裸奔，任何人可读写你的记忆和对话缓存 |

> 没映射 8001（RedisInsight）——应用用不到，少暴露一个公网入口。

### 2.1.1 密码配置在两边

服务器（容器启动参数）+ 本地（环境变量），缺一边就连不上：

```powershell
setx REDIS_PASSWORD "你的密码"      # 之后重开终端 / 重启 IDEA
```

`application.yml` 里已经接好：

```yaml
spring:
  data:
    redis:
      password: ${REDIS_PASSWORD:}
```

`RagConfig` 的 `JedisPooled` 也会读这个值（空串 = 无密码连接）。

### 2.2 持久化验证

```bash
# AOF 状态（应是 yes / everysec）
sudo docker exec -it redis-stack redis-cli CONFIG GET appendonly
sudo docker exec -it redis-stack redis-cli CONFIG GET appendfsync

# 卷挂载（应有一条 .../_data -> /data）
sudo docker inspect redis-stack --format '{{range .Mounts}}{{.Source}} -> {{.Destination}}{{println}}{{end}}'

# 真正的落盘测试
sudo docker exec -it redis-stack redis-cli SET test:key hello
sudo docker restart redis-stack
sudo docker exec -it redis-stack redis-cli GET test:key     # 回 hello 就对了
sudo docker exec -it redis-stack redis-cli DEL test:key
```

> 重启后立刻 `GET` 可能返回 `LOADING Redis is loading the dataset in memory`——
> **这是加载中的正常状态，不是错误**，等几秒再读即可。

### 2.3 索引

索引现在由应用启动时自动创建（`RagIndexInitializer`），正常不用手动干预。

手动重建（比如换了维度、改了 schema）：

```bash
sudo docker exec -it redis-stack redis-cli FT.DROPINDEX spring-ai-index DD
```

之后重启应用，会看到：

```
向量索引已创建：spring-ai-index（维度 1024，前缀 embedding:）
RAG 入库完成：187 块
```

### 2.4 什么会丢、什么不会

| 数据 | 存哪 | 丢了会怎样 |
|---|---|---|
| 用户 / 会话 / 消息 / 情绪 | MySQL | 不受影响 |
| 向量索引 + embedding | Redis | 重启应用自动重建 + 重灌 |
| `chat_memory:*` / `chat_summary:*` | Redis | 短期记忆变短，摘要会重新压缩 |
| JWT 黑名单 | Redis | ⚠️ 已登出的旧 token 复活（唯一有安全影响的） |

结论：**Redis 是可再生的加速层，MySQL 才是真相。**

---

## 3. Docker 部署（服务器）

四个容器：`web`（nginx + 前端 dist）→ `backend`（jar）→ `mysql` / `redis`。

### 3.1 代码上服务器

```bash
cd /root
git clone https://github.com/Fishgangan/psychology_assist_project.git psy
cd psy
```

> 用 git 的好处：以后更新只要 `git pull`，不用反复 scp。

### 3.2 配置密钥

```bash
cd /root/psy/deploy
cp .env.example .env
vi .env      # 填 MYSQL_PASSWORD / REDIS_PASSWORD / 两个 API key / JWT_SECRET_KEY
chmod 600 .env
```

`.env` 已在 `.gitignore` 之外（`deploy/.env` 要自己确认不提交）。

### 3.3 迁移数据库（本地 → 服务器）

**本地导出**：

```powershell
mysqldump -u root -p --default-character-set=utf8mb4 --result-file=dump.sql --databases mental_health_assist --single-transaction --set-gtid-purged=OFF
scp dump.sql ubuntu@49.232.209.73:/tmp/
```

> 三个坑：
> 1. **别用 `>` 重定向**——PowerShell 会写成 UTF-16，导入时报 `ASCII '\0'`；
> 2. 两端都指定 `--default-character-set=utf8mb4`，否则中文会变成 `閲嶈瘯娆℃暟` 这种乱码；
> 3. 云服务器默认禁止 root 密码登录，`scp` 要用日常账号（`ubuntu@`）。

**服务器导入**（只起 mysql，先灌数据再起后端；账号是 `ubuntu`，代码在家目录）：

```bash
cd ~/psy
sudo docker compose -f deploy/docker-compose.yml up -d mysql
sleep 25

sudo docker cp /tmp/dump.sql psy-mysql:/tmp/dump.sql
sudo docker exec -i psy-mysql sh -c 'mysql --default-character-set=utf8mb4 -uroot -p"$MYSQL_ROOT_PASSWORD" < /tmp/dump.sql'
sudo docker exec -it psy-mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" -e "use mental_health_assist; show tables;"'
```

> 导入失败过的话，先 `DROP DATABASE IF EXISTS mental_health_assist;` 再重来，避免建了一半的表。

### 3.4 启动全部

```bash
cd /root/psy
# 旧的 redis-stack 容器要先停，compose 要接管它
sudo docker stop redis-stack && sudo docker rm redis-stack

docker compose -f deploy/docker-compose.yml up -d --build
docker compose -f deploy/docker-compose.yml ps
```

首次构建会拉 maven/npm/node 镜像并编译，**5~15 分钟**（已配阿里云 maven 镜像）。

### 3.5 验证

```bash
curl -I http://localhost/                 # 200，text/html
curl -I http://localhost/api/user/login   # 405/400 都行，说明反代通了
docker logs psy-backend --tail 50         # 找「向量索引已创建」「RAG 数据加载完成」
```

浏览器打开 `http://49.232.209.73`，注册 → 聊天。

### 3.6 更新版本

```bash
cd /root/psy && git pull
docker compose -f deploy/docker-compose.yml up -d --build backend web
```

### 3.7 注意

- `uploads` 和 `mysql-data` 都是命名卷，`docker compose down` **不会删**；只有 `down -v` 才删；
- redis 复用了原来的 `redis-data` 卷，索引和向量都还在；
- 上线后建议把 compose 里 `6379` / `8001` 的 `ports` 删掉（只让内网访问）；
- 想上域名 + HTTPS：在前面再加一层 nginx 或 Caddy，`reverse_proxy 127.0.0.1:80` 即可。

### 3.8 部署加固（2026-12-02）

| 项 | 现状 | 说明 |
|---|---|---|
| Redis 镜像 | `redis/redis-stack@sha256:5d51...` | 该镜像**只有 `latest` 一个 tag**，没有可读版本号，只能用 digest 锁死（对应 Redis 7.4.7）。换版本时换 digest，不要改回 `latest` |
| backend 健康检查 | `bash -c 'exec 3<>/dev/tcp/127.0.0.1/8080'` | JRE 镜像里没有 curl/wget，只能探端口。`start_period: 60s` 给语料入库留时间 |
| web 依赖关系 | `depends_on: - backend` | 暂不用 `condition: service_healthy`：健康检查本身出问题时会把 web 卡死。确认 `docker ps` 里 backend 显示 `(healthy)` 后再切换 |
| JVM 堆上限 | `-XX:MaxRAMPercentage=55` | 4G 机器上堆上限约 2.2G。原来 70%（约 2.8G）会和 mysql/redis 抢内存，OOM Killer 通常先杀 mysql |
| 失效配置 | 已删 `spring.ai.vectorstore.redis` | 里面是硬编码 IP + `initialize-schema: true`；`VectorStore` 由 `RagConfig` 手动装配，这段从未生效，但留着会误导 |

**未做但需要你知道的**：`6379` / `8001` 仍映射到 `0.0.0.0`，公网可直连。
正确做法是**在云控制台的安全组限制来源 IP**（本地开发要连，所以不能简单改成 `127.0.0.1`）。
RedisInsight（8001）尤其危险：它可能没有认证，等于把整个 Redis 的读写界面挂在公网上。

---

## 4. 一台服务器跑多个项目

2 核 4G 的余量大概是：MySQL 450MB + Redis 150MB + 后端 700MB + nginx 20MB ≈ 1.3G，
再跑一两个轻量项目没问题；第二个 Spring Boot 就要给 JVM 限 `-Xmx512m`。

### 4.1 端口规划

```
80   第一个项目（本项目，compose 里 ports: "80:80"）
8081 第二个项目
8082 第三个项目
...
6379/3306/8001 中间件，只给本机或内网
```

新项目 compose 里写 `ports: "8081:80"` 即可，互不干扰。

### 4.2 都用 80：交给 Caddy 按域名分发

1. 本项目 compose 改成只监听本机回环：

```yaml
ports:
  - "127.0.0.1:8080:80"
```

2. 宿主机装 Caddy，`/etc/caddy/Caddyfile`：

```
psy.example.com {
    reverse_proxy 127.0.0.1:8080
}
blog.example.com {
    reverse_proxy 127.0.0.1:8081
}
```

3. `sudo systemctl reload caddy`。Caddy 自动申请/续期 HTTPS 证书。

> SPA 若要按**路径**分发（`/psy/`），得改前端 `vite.config.ts` 的 `base: '/psy/'`，
> 否则静态资源 404。**能按域名就别按路径。**

### 4.3 中间件共用

| 资源 | 做法 |
|---|---|
| MySQL | 一个实例，每个项目建自己的库（`mental_health_assist`、`blog`…） |
| Redis | 一个实例，用 key 前缀区分（本项目已用 `chat_memory:`、`jwt:blacklist:`、`rag_intent:`） |
| Nginx/Caddy | 统一入口，按域名反代 |

---

## 5. 数据备份与恢复

**唯一真相在 MySQL**（Redis 是缓存、向量可重灌、头像在卷里），所以重点是 MySQL + uploads。

### 5.1 手动备份

```bash
cd ~/psy
mkdir -p backups

# 数据库（--single-transaction 不锁表，utf8mb4 保中文）
sudo docker exec psy-mysql sh -c 'mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" \
  --default-character-set=utf8mb4 --single-transaction --databases mental_health_assist' \
  > backups/db-$(date +%F).sql

# 头像目录（容器内 → 宿主机）
sudo docker cp psy-backend:/app/uploads backups/uploads-$(date +%F) 2>/dev/null || true
```

### 5.2 定期备份（crontab）

```bash
crontab -e
```

```cron
# 每天 3:20 备份数据库，保留 7 天
20 3 * * * cd /home/ubuntu/psy && sudo docker exec psy-mysql sh -c 'mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" --default-character-set=utf8mb4 --single-transaction --databases mental_health_assist' > backups/db-$(date +\%F).sql && find backups -name 'db-*.sql' -mtime +7 -delete
```

> `crontab` 里 `%` 必须转义成 `\%`，否则被当成换行。

### 5.3 恢复

```bash
# 先停后端，避免一边写一边恢复
sudo docker compose -f deploy/docker-compose.yml stop backend

sudo docker cp backups/db-2026-12-01.sql psy-mysql:/tmp/restore.sql
sudo docker exec -i psy-mysql sh -c 'mysql --default-character-set=utf8mb4 -uroot -p"$MYSQL_ROOT_PASSWORD" -e "DROP DATABASE IF EXISTS mental_health_assist;"'
sudo docker exec -i psy-mysql sh -c 'mysql --default-character-set=utf8mb4 -uroot -p"$MYSQL_ROOT_PASSWORD" < /tmp/restore.sql'

sudo docker compose -f deploy/docker-compose.yml start backend
```

### 5.4 要验证，不要假设

备份没恢复过 = 没有备份。**每次改表结构前**，至少手动跑一次 5.1 + 5.3，
确认能恢复再动 DDL。

---

## 6. 故障速查

| 现象 | 原因 | 处理 |
|---|---|---|
| 启动报 `Bad arguments for ... DIM` | Spring AI 拿不到 embedding 维度 | 已由 `RagIndexInitializer` 解决；仍出现就看 `FT._LIST` 和 embedding key |
| `FT._LIST` 空，检索无结果 | 索引丢了 / Redis 重启过 | 重启应用，自动重建索引并重灌 |
| 重启后立刻读报 `LOADING` | AOF 正在回放 | 等几秒，正常现象 |
| `CONFIG REWRITE` 报 "running without a config file" | 容器启动没给配置文件 | 用 `REDIS_ARGS` 传参，别靠运行时改 |
| 前端 `Failed to fetch` | dev server 没起 / 后端没起 | 先看 5173 和 8080 是否监听 |
| RAG 无资料注入 | 索引空 / 检索异常被降级 | 看日志有没有 `rerank 完成`；没有就是检索没走 |
| 应用日志 `JedisConnectionException: Connection reset by peer` | Redis 侧把半开连接踢了（`client-output-buffer-limit`） | 已加 2s 超时 + 检索重试；偶发一次不影响回答，连续出现再查 `client list` 里的 `omem` |
| Redis 日志 `scheduled to be closed ASAP for overcoming of output buffer limits` | 客户端不读响应，输出缓冲堆满（多为休眠/换网留下的半开连接） | `redis-cli client list` 找大 `omem` 的连接并 `client kill`；根因在客户端保活，见 `学习笔记.md §14.7-8` |
| 报 `NOAUTH Authentication required` | 服务器开了密码但本地没配 | 设 `REDIS_PASSWORD` 环境变量后重启应用 |
| 导入 SQL 报 `ASCII '\0' appeared in the statement` | PowerShell 的 `>` 把输出写成了 UTF-16 | 用 `mysqldump --result-file=dump.sql` 导出，别用 `>` |
| 导入后中文乱码（如 `閲嶈瘯娆℃暟`） | 导出/导入没有统一 utf8mb4 | 两端都加 `--default-character-set=utf8mb4` |
| `scp` 报 `Permission denied` | 云服务器默认禁止 root 密码登录 | 用日常账号（`ubuntu@`），或先 `sudo passwd ubuntu` 设密码 |

---

_最后更新：2026-11-30_
