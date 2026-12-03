# 运行手册：启动 · 部署 · 排错

> **这份文件是给你自己看的**：怎么把项目跑起来、怎么部署、报错怎么查。
> 需要了解「代码怎么组织、接口怎么定义、为什么这么设计」时，看配套的 `docs/PROJECT-STRUCTURE.md`（那份是给 AI / 接手者读的结构文档）。
>
> 最后核对：2026-11-25。接口前缀已改为 `/api`，后端不再配置 CORS，跨域由前端代理解决。

---

## 1. 启动流程

### 1.1 时序总览

```
① docker compose up -d          起 MySQL:3306 + Redis:6379
        ↓                        （首次创建卷时自动执行 sql/console_1.sql：建库表 + 3 条数据）
② IDEA 里 Run 启动类            后端 :8080，连 3306/6379，接口前缀 /api
        ↓
③ npm install && npm run dev    临时前端 :5173，Vite 把 /api 代理到 8080
        ↓
④ 浏览器打开 localhost:5173     点「查询」→ /api/sensor/list → 渲染表格
```

- **顺序有依赖**：② 依赖 ①，④ 依赖 ②；③ 与 ② 无强依赖，可并行。
- **只想验证后端**：① → ② → `curl http://localhost:8080/api/sensor/list`，完全不需要前端。

### 1.2 步骤 ①：启动基础设施（MySQL + Redis）

```bash
cd /Users/fmas/project/project_java/Agricultural-System

# 启动（后台）
docker compose up -d

# 确认两个容器都 Up
docker ps --format '{{.Names}}\t{{.Status}}\t{{.Ports}}'
# 期望：
# agri-inventory-mysql   Up ...   0.0.0.0:3306->3306/tcp
# agri-inventory-redis   Up ...   0.0.0.0:6379->6379/tcp
```

| 服务 | 镜像 | 容器名 | 端口 | 账号 / 库 |
|---|---|---|---|---|
| mysql | `mysql:8.0` | `agri-inventory-mysql` | 3306 | root/`123456`；业务账号 `greenhouse_user`/`greenhouse_pass`；库 `greenhouse` |
| redis | `redis:7` | `agri-inventory-redis` | 6379 | 无密码，`--appendonly yes` |

- 数据卷：`agri-mysql-data` / `agri-redis-data`。MySQL 字符集 `utf8mb4`。
- **`./sql` 只在数据卷首次创建时执行**。已有数据卷时改脚本不会生效：

```bash
docker compose down -v     # ⚠️ 清空数据库与 Redis 全部数据
docker compose up -d
```

- 已有数据卷但表丢了：按 `docs/PROJECT-STRUCTURE.md` §4.2 手工重导。

### 1.3 步骤 ②：在 IDEA 中启动后端（不打包）

**不使用 `mvn package` 的 jar，直接在 IDEA 里 Run。**

1. IDEA 打开 `Agricultural-System` 目录，等 Maven 同步完成。
2. Project SDK 用 **Java 17**（pom 的 `java.version=17`）。机器上 `.idea` 可能指向 `homebrew-25`，JDK 25 能跑，但要保证 language level 与 pom 一致。
3. 确认 Lombok 插件启用 + `Settings → Build → Compiler → Annotation Processors → Enable annotation processing` 勾选，否则 `Result` / `Sensor` 的 getter 全找不到。
4. 打开 `src/main/java/com/ssm/agriculturalsystem/AgriculturalSystemApplication.java`，点 `main` 左侧三角 → Run。
5. 控制台出现 `Tomcat started on port 8080` 即成功。

命令行等价：`./mvnw spring-boot:run`

自检（**所有业务接口都要 token**，先登录）：

```bash
# 0. 登录拿 token（演示账号 admin/admin123）
TOKEN=$(curl -s -X POST -H "Content-Type: application/json" \
  -d '{"username":"admin","password":"admin123"}' \
  http://localhost:8080/api/auth/login | python3 -c "import sys,json;print(json.load(sys.stdin)['data']['token'])")
AUTH="Authorization: Bearer $TOKEN"

curl -s -H "$AUTH" http://localhost:8080/api/auth/me     # 当前登录用户
curl -s http://localhost:8080/api/sensor/list            # 不带 token → 401 用户未登录
curl -s -H "$AUTH" http://localhost:8080/api/sensor/list
# 期望：{"code":200,"message":"操作成功","data":[{"id":1,...},...]}

curl -s -H "$AUTH" http://localhost:8080/api/sensor/house/1     # 该棚 2 条
curl -s -H "$AUTH" http://localhost:8080/api/sensor/house/999   # HTTP 200 但 code=404「没有找到传感器数据」
curl -s -H "$AUTH" http://localhost:8080/api/sensor/house/0     # 400 houseId 必须为正整数
curl -s -H "$AUTH" http://localhost:8080/api/sensor/house/abc   # 400 参数类型错误：houseId

curl -s -H "$AUTH" http://localhost:8080/api/user/list              # 3 个演示账号，无 password 字段
curl -s -H "$AUTH" http://localhost:8080/api/user/1                 # 单个用户
curl -s -H "$AUTH" http://localhost:8080/api/user/999                # HTTP 200 但 code=404 用户不存在
# 管理员改 user 的昵称（改自己也可以，但 USER 不能改别人）
curl -s -X PUT -H "$AUTH" -H "Content-Type: application/json" \
  -d '{"nickname":"新昵称"}' http://localhost:8080/api/user/3/nickname

# 传感器上报 / 查询 / 删除
curl -s -X POST -H "$AUTH" -H "Content-Type: application/json" \
  -d '{"houseId":1,"temperature":25.5,"humidity":60,"time":"2026-11-10T10:00:00"}' \
  http://localhost:8080/api/sensor
curl -s -H "$AUTH" "http://localhost:8080/api/sensor/range?houseId=1&from=2026-11-10T00:00:00&to=2026-11-11T00:00:00&page=1&size=100"
curl -s -H "$AUTH" http://localhost:8080/api/sensor/latest/1
curl -s -H "$AUTH" "http://localhost:8080/api/sensor/curve?houseId=1&from=2026-11-10T00:00:00&to=2026-11-11T00:00:00&granularity=HOUR"
curl -s -H "$AUTH" "http://localhost:8080/api/sensor/extremes?houseId=1&from=2026-11-10T00:00:00&to=2026-11-11T00:00:00"
curl -s -X POST -H "$AUTH" -H "Content-Type: application/json" \
  -d '[{"houseId":1,"temperature":25.5,"humidity":60,"time":"2026-11-10T10:00:00"},{"houseId":2,"temperature":23.1,"humidity":55,"time":"2026-11-10T10:00:00"}]' \
  http://localhost:8080/api/sensor/batch
curl -s -X DELETE -H "$AUTH" http://localhost:8080/api/sensor/4
```

> ⚠️ 路径**必须带 `/api`**。`/sensor/list` 是旧路径，现在会因为没有映射而落到兜底异常，返回 500「服务器内部错误」——看到这个先检查路径，别去查 SQL。

说明：应用启动本身不强制连库（Hikari 惰性建连），**MySQL 没起时 8080 也能启动**，但第一次请求会 500；`./mvnw test` 会直接失败。

### 1.4 步骤 ③：启动临时前端

> 这个前端是一次性验证工具，已决定删除重写。**它现在靠 Vite 代理工作**，因为后端已经不放 CORS 了。

```bash
cd /Users/fmas/project/project_TypeScript/greenhouse-frontend
npm install        # 首次
npm run dev        # http://localhost:5173
```

- `vite.config.ts` 里已配置：`/api` → `http://localhost:8080`（**不带 rewrite**，因为后端路径本身就有 `/api`）。
- 页面请求写的是相对路径 `/api/sensor/list`，浏览器同源，不触发 CORS。
- 改动前端代码即时热更新；改了 `vite.config.ts` 需要重启 dev server 才生效。
- `npm run preview`（4173）**没有代理**，接口会 404/失败，只适合看静态样式。

### 1.5 步骤 ④：验证闭环

1. 打开 `http://localhost:5173`。
2. 页面有「大棚传感器数据」标题 + 「查询」按钮 + 空表格。
3. 点「查询」，出现 3 行（house 1 两条、house 2 一条，时间 2026-11-10）。
4. 弹「请求失败，请检查后端服务是否启动」→ 查 §3。

### 1.6 后端测试

```bash
docker compose up -d          # 必须先起基础设施
./mvnw test                   # 全部 52 个：Connection(2) + Auth(13) + SensorApi(14) + UserService(9) + UserController(14)
./mvnw test -Dtest=ConnectionTest#testMySQLConnection   # 单方法
./mvnw test -Dtest=AuthApiTest                          # 只跑登录与鉴权
./mvnw test -Dtest=SensorApiTest                        # 只跑传感器接口（上报/查询/缓存）
./mvnw test -Dtest=SysUserServiceTest                   # 只跑用户服务
./mvnw test -Dtest=SysUserControllerTest                # 只跑用户接口（MockMvc）
```

- `ConnectionTest` 断言 `DATABASE()` 等于 `greenhouse`，换库/换内存数据库都要改断言。
- `SysUserServiceTest` 标了 `@Transactional`，跑完自动回滚；它依赖 `sql/console_2.sql` 的演示账号（断言列表里有 admin/operator/user），库被清空过就先导一次脚本。
- `SensorApiTest` 与 `SysUserControllerTest` 同样 `@Transactional` 回滚；它们会写库再断言，跑完 `sensor` 表仍应是 3 条种子数据。

---

## 2. 部署形态与可选流程

### 2.1 现状（唯一在用的形态）

```
浏览器 ──5173(Vite dev)──> 临时 React 页面
   └─ /api 同源代理 ──> 8080(Spring Boot, IDEA 里跑) ──> 3306 MySQL / 6379 Redis(容器)
```

没有反向代理（除了 Vite 的开发代理）、Spring Boot 不托管静态资源（`static/` 是空目录）、没有前端容器。

新前端重写后，前半段会换成新工程的 dev server（同样建议保留 `/api` 代理），**后端这一段不变**。

### 2.2 前端容器化（暂缓：等新前端定稿）

旧前端没有 Dockerfile / compose，且即将删除，**不要为它补**。下面方案留作新前端落地时用（构建 dist → Nginx 托管 → 同路径反代 `/api`，天然同源）：

`greenhouse-frontend/Dockerfile`

```dockerfile
FROM node:22-alpine AS build
WORKDIR /app
COPY package*.json ./
RUN npm ci
COPY . .
RUN npm run build

FROM nginx:alpine
COPY --from=build /app/dist /usr/share/nginx/html
COPY nginx.conf /etc/nginx/conf.d/default.conf
EXPOSE 80
```

`greenhouse-frontend/nginx.conf`

```nginx
server {
    listen 80;
    location / {
        root /usr/share/nginx/html;
        try_files $uri $uri/ /index.html;
    }
    # 后端路径自带 /api，这里不要用末尾斜杠把 /api 吃掉：
    location /api/ {
        proxy_pass http://host.docker.internal:8080;
        proxy_set_header Host $host;
    }
}
```

```bash
cd /Users/fmas/project/project_TypeScript/greenhouse-frontend
docker build -t greenhouse-frontend:dev .
docker run -d -p 8081:80 --add-host=host.docker.internal:host-gateway greenhouse-frontend:dev
```

> 对比：`proxy_pass http://host:8080/;`（带末尾斜杠）会把 `/api/sensor/list` 改成 `/sensor/list` 转发，直接 404。这里**必须不带斜杠**，与 Vite 的「不 rewrite」保持一致。

### 2.3 后端容器化（本项目不使用）

`pom.xml` 有 `spring-boot-maven-plugin`，`./mvnw clean package` 能出可执行 jar，但开发期一律 IDEA 直接 Run，省掉打包。将来真要容器化，先把 `application.yaml` 的 `localhost` 换成服务名，再补 Dockerfile——现阶段不做。

---

## 3. 故障排查对照表

### 3.1 接口 / 联调

| 现象 | 原因 | 处理 |
|---|---|---|
| 接口 500「服务器内部错误」，路径是 `/sensor/list` | 少了 `/api` 前缀，没有对应映射，被兜底异常吞成 500 | 改成 `http://localhost:8080/api/sensor/list` |
| 所有接口都返回 401「用户未登录」 | 没带 token，或带 token 但请求头写错 | 请求头必须是 `Authorization: Bearer <token>`（Bearer 后一个空格）；token 从 `/api/auth/login` 取 |
| 带 token 仍 401「token 无效或已过期」 | token 过期（默认 120 分钟）、被截断、或换了 `JWT_SECRET` 导致旧签名失效 | 重新登录；确认服务端密钥没变 |
| 接口返回 403「没有权限」 | 角色不够（如 USER 调 `/api/user/list` 或上报数据） | 用 `admin`/`operator` 账号；规则见 STRUCTURE §2.11.2 |
| 登录返回 401「用户名或密码错误」 | 密码错、账号不存在、或账号被停用（三者提示一致，防枚举） | 用 `admin/admin123`；被停用就先用管理员启用 |
| 页面弹「请求失败，请检查后端服务是否启动」 | 后端没起 / 端口不是 8080 | 起后端；确认 `Tomcat started on port 8080` |
| 浏览器控制台 `blocked by CORS policy` | 绕过代理直连了 `http://localhost:8080/...`（后端**不再配置 CORS**） | 前端请求写相对路径 `/api/...`，走 Vite 代理；或给后端加回 CORS 配置 |
| 前端 404，Network 里看请求打到 5173 的 `/api/...` | Vite 代理没生效 | 改完 `vite.config.ts` 要重启 dev server；确认 `server.proxy` 在 `defineConfig` 内 |
| 该棚没数据，接口返回 `code=404`「没有找到传感器数据」 | 正常业务语义：按棚屋查为空即 404 业务码 | 想确认是真的没数据：`SELECT COUNT(*) FROM sensor WHERE house_id = ?` |
| 页面报错但 curl 看 HTTP 是 200 | body 里 `code=404`，前端只判了 HTTP 状态 | 前端改成判 `code === 200`（这是本项目约定） |
| 改密码返回 `code=400`「原密码不正确」，但 HTTP 是 200 | 业务失败按约定只改 body.code，不改编 HTTP 状态 | 用 `admin123`/`operator123`/`user123` 试；确认账号没被改过密码 |
| 上报/查询返回 HTTP 400「查询跨度不能超过 7 天」 | 明细与小时曲线的跨度上限是 7 天（天曲线 90 天） | 缩小 `from`~`to`，或改用 `granularity=DAY` |
| 上报返回 HTTP 400「采集时间不能晚于当前时间」 | 设备时钟超前超过 1 分钟被拦 | 校准设备时间；补历史数据请传过去的时间 |
| 同一条数据重复上报，库里只有一行 | 正常：`(house_id,time)` 唯一键 + upsert，以最后上报的为准 | 想留多条就把时间精确到毫秒区分 |
| 曲线返回空数组 | 该时间段内没有数据（不是错误） | 先确认 `range` 查询有数据、时间段覆盖正确 |
| 用户接口 400「新密码长度需为 6~32 个字符」 | 请求体字段约束（`@Size`）拦下的 | 新密码至少 6 位；这是 Controller 层校验，不是 DB 限制 |
| 改了数据库，列表接口还是旧值 | 列表缓存没到期（TTL 60s） | `redis-cli DEL greenhouse:sensor:list` |
| 改了数据库，按棚屋接口还是旧值 | 该棚缓存没到期（TTL **300s**） | `redis-cli DEL greenhouse:sensor:house:<id>` |
| 按棚屋接口返回 400「houseId 必须为正整数」 | 传了 0 或负数，被 `@Positive` 拦下 | 传真实棚屋 ID（如 1、2） |
| 按棚屋接口返回 400「参数类型错误：houseId」 | 路径段不是数字 | 检查 URL，如 `/api/sensor/house/1` |
| 参数校验改成 500 了 | 删了 `GlobalExceptionHandler` 里的 `HandlerMethodValidationException` 处理 | 恢复该 handler（见 STRUCTURE §2.6） |
| 接口能返回但每次慢约 6 秒 | Redis 不可达，走了降级（读 3s + 写 3s 超时） | `docker ps` 看 Redis；`redis-cli ping` 应 PONG |

### 3.2 数据库 / 启动

| 现象 | 原因 | 处理 |
|---|---|---|
| 500，日志 `Table 'greenhouse.sensor' doesn't exist` | 旧数据卷、初始化脚本未执行的残留环境；或手工删过表 | `docker compose down -v && docker compose up -d`；或按 STRUCTURE §4.2 手工导入 |
| `Table 'greenhouse.sys_user' doesn't exist` / 用户测试报错 | 老数据卷里只有 sensor 表，`console_2.sql` 没执行过 | `docker exec -i agri-inventory-mysql mysql --default-character-set=utf8mb4 -uroot -p123456 greenhouse < sql/console_2.sql` |
| 上报报错 `Duplicate entry ... for key 'sensor.uk_house_time'` | 老库缺唯一键或代码走了普通 INSERT | 当前 upsert 不该出现；确认库结构已升级（见 STRUCTURE §2.7 的 ALTER） |
| 老库的 `time` 是秒级、没有唯一键 | 数据卷建于结构升级之前 | 执行 STRUCTURE §2.7 的三条 ALTER（改 `DATETIME(3)`、加唯一键、删冗余索引） |
| 中文昵称在接口里变成 `ç³»ç»Ÿ...` 乱码 | 手工导入 SQL 时没加 `--default-character-set=utf8mb4`，客户端按 latin1 解释了 UTF-8 字节，数据被双重编码 | 带 `--default-character-set=utf8mb4` 重导一次 `console_2.sql`（幂等，会覆盖昵称） |
| 500，日志 `Communications link failure` | MySQL 未起 / 3306 被占 | `docker compose up -d`；`docker ps` |
| 改了 `sql/*.sql` 没生效 | 脚本只在卷首次创建时执行 | `docker compose down -v && docker compose up -d` |
| `./mvnw test` 上下文加载失败 | 没起 MySQL/Redis | 先 `docker compose up -d` |
| 启动报 `NoSuchBeanDefinitionException: SensorMapper` | 新 Mapper 漏写 `@Mapper` | 补 `@Mapper`，或在启动类加 `@MapperScan` |
| 编译报 `cannot find symbol getXxx()` | Lombok 注解处理没开 | 开启 annotation processing（§1.3 第 3 步） |
| 编译报找不到 `ObjectMapper` | 用了 `com.fasterxml.jackson.databind`，Boot 4 是 Jackson 3 | 改成 `tools.jackson.databind.ObjectMapper`（见 STRUCTURE §2.9.3） |
| `SHOW DATABASES` 多出 `greenhouse_db` | 早期试错遗留库，代码不访问 | 忽略；确认无用后 `DROP DATABASE greenhouse_db` |

### 3.3 常用排查命令

```bash
# 接口
curl -s http://localhost:8080/api/sensor/list

# 缓存
docker exec -i agri-inventory-redis redis-cli TTL greenhouse:sensor:list
docker exec -i agri-inventory-redis redis-cli GET greenhouse:sensor:list
docker exec -i agri-inventory-redis redis-cli DEL greenhouse:sensor:list
docker exec -i agri-inventory-redis redis-cli DEL greenhouse:sensor:house:1
docker exec -i agri-inventory-redis redis-cli --scan --pattern 'greenhouse:sensor:*'

# 数据库
docker exec -i agri-inventory-mysql mysql -uroot -p123456 greenhouse -e "SELECT * FROM sensor"

# 容器
docker compose ps
docker compose logs -f mysql
```

---

## 4. 需要深入时去哪看

| 想知道 | 去看 |
|---|---|
| 包结构、分层、调用链 | `docs/PROJECT-STRUCTURE.md` §1、§2.2 |
| 接口契约、返回信封、错误码枚举 | `docs/PROJECT-STRUCTURE.md` §2.4、§2.6 |
| 缓存规则（key、TTL、失效、降级） | `docs/PROJECT-STRUCTURE.md` §2.9 |
| 建表脚本与手工重导 | `docs/PROJECT-STRUCTURE.md` §4.2 |
| 已知问题与优化建议 | `docs/PROJECT-STRUCTURE.md` §4.3 |
| 新增一个接口要改哪些文件 | `docs/PROJECT-STRUCTURE.md` §4.4 |
