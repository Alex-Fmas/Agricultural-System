# CODEBUDDY.md

This file provides guidance to CodeBuddy Code when working with code in this repository.

## 项目现状

设施棚室监测系统（greenhouse monitoring）的后端工程：Spring Boot 4 + MyBatis + MySQL，**已打通「查库 → 出 JSON」的最小闭环**，当前有 17 个业务接口：传感器 9 个（查询 6 + 上报 2 + 删除 1）、用户 6 个、认证 2 个（`/api/auth/login`、`/api/auth/me`），另有探活 `GET /api/hello/sayHello`。

**鉴权**：JWT（HS256，120 分钟，无 refresh、无登出接口）。除登录与探活外，所有接口都要 `Authorization: Bearer <token>`；读完 §2.11 再动安全相关代码。

用户模块（表 `sys_user`）已完成 entity / mapper / service / controller 四层与测试，共 6 个接口。

- 形态：前后端分离，两个独立 git 仓库。前端在 `/Users/fmas/project/project_TypeScript/greenhouse-frontend`，**不在本仓库内**且是**一次性验证用的临时脚手架，已决定整体删除重写** —— 不要为它加功能、修样式或做部署优化。本仓库已不托管任何页面（`static/`、`templates/` 均为空目录）。
- 命名不一致是历史遗留：Maven artifact 与容器名用 `Agricultural-System` / `agri-inventory-*`，但数据库名、账号、测试断言统一用 `greenhouse`。
- **文档分两份**：`docs/PROJECT-STRUCTURE.md` 是结构/接口/配置/已知坑（给 AI 与接手者，自包含）；`docs/RUNBOOK.md` 是启动/部署/排错（给人）。改代码时以 STRUCTURE 为准，需要跑起来看 RUNBOOK。

## 常用命令

```bash
# 启动基础设施：MySQL 8.0 (3306) + Redis 7 (6379)，后续所有步骤都依赖它
docker compose up -d

# 运行后端，http://localhost:8080（日常用 IDEA 直接 Run 启动类，效果等价）
./mvnw spring-boot:run

# 全部测试
./mvnw test

# 单个测试类 / 单个方法
./mvnw test -Dtest=ConnectionTest
./mvnw test -Dtest=ConnectionTest#testMySQLConnection

# 离线编译（依赖已在本地 ~/.m2 时更快）
./mvnw -o -B -DskipTests compile

# 打包（当前开发流程不使用，仅备用）
./mvnw clean package

# 销毁容器并清空数据卷（重建数据库/重新执行初始化 SQL 时必须这样）
docker compose down -v

# 缓存排查：改了库但接口没变，先删缓存键
docker exec -i agri-inventory-redis redis-cli TTL greenhouse:sensor:list
docker exec -i agri-inventory-redis redis-cli DEL greenhouse:sensor:list
```

```bash
# 临时前端（另一个仓库，已决定删除重写）：仅在需要手动验证接口时用
cd /Users/fmas/project/project_TypeScript/greenhouse-frontend
npm install && npm run dev   # Vite dev server，5173；不起前端也可直接用 curl 验证
```

- 验证后端首选 curl，不依赖前端；**除登录/探活外都要 token**：

```bash
TOKEN=$(curl -s -X POST -H "Content-Type: application/json" \
  -d '{"username":"admin","password":"admin123"}' \
  http://localhost:8080/api/auth/login | python3 -c "import sys,json;print(json.load(sys.stdin)['data']['token'])")
curl -s -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/sensor/list
```
- Maven Wrapper 使用 `only-script` 分发模式，Maven 3.10.0，无需本地安装 Maven。
- **无** checkstyle / spotless / 格式化插件；构建的成功标准就是 `compile` 与 `test`。
- 未引入 `spring-boot-devtools`，改 Java 代码不会热重载，必须重启应用。

## 架构

单个 Maven 模块，Java 17 + Spring Boot 4.0.9（parent）：

| 能力 | 依赖 | 说明 |
|---|---|---|
| Web | `spring-boot-starter-webmvc` | Boot 4 中取代 `spring-boot-starter-web` 的 starter，**不是笔误** |
| 校验 | `spring-boot-starter-validation` | 参数约束（hibernate-validator）：`@PathVariable @Positive` 等，异常由 `HandlerMethodValidationException` handler 转 400 |
| 密码 | `spring-security-crypto` | `BCryptPasswordEncoder` |
| 鉴权 | `spring-boot-starter-security` + `spring-security-oauth2-jose` | 过滤器链 + `@PreAuthorize` + Nimbus JWT；**接口默认需要登录**，新增接口要显式决定放行还是鉴权 |
| 鉴权测试 | `spring-security-test`（test） | `@WithMockUser` / `authentication(...)` |
| 持久层 | `mybatis-spring-boot-starter` 4.0.1 + `mysql-connector-j` | 同时带入 `JdbcTemplate`（`ConnectionTest` 直接用它查库） |
| 缓存 | `spring-boot-starter-data-redis` | `SensorServiceImpl` 用它做 list 与 house 两个旁路缓存；`ConnectionTest` 另做连通性验证 |
| JSON | `spring-boot-starter-jackson`（传递依赖） | **Boot 4 用 Jackson 3**：`tools.jackson.databind.ObjectMapper`，不是 `com.fasterxml.jackson.databind` |
| 其他 | Lombok（`optional`） | 需 compiler 的 `annotationProcessorPaths` 才生效，pom 已为 compile 与 test-compile 各配一次 |

包结构（唯一入口 `com.ssm.agriculturalsystem.AgriculturalSystemApplication`，所有新代码必须在其子包下，否则不被组件扫描）：

```
com.ssm.agriculturalsystem
├── common/          Result、PageResult、GlobalExceptionHandler
│   ├── exception/   BizException（Controller 主动抛，HTTP 对齐枚举 code）
│   ├── security/    SecurityConfig、JwtTokenService、JwtAuthenticationFilter、Authz、JwtProperties、
│   │                LoginUser、RestAuthenticationEntryPoint(401)、RestAccessDeniedHandler(403)
│   ├── config/      PasswordEncoderConfig（BCrypt Bean）
│   └── enums/       ResultCode、RoleEnum（ADMIN/OPERATOR/USER）、Granularity（HOUR/DAY）
├── controller/      SensorController、SysUserController、AuthController、HelloController
├── dto/             用户 4 个 + 传感器 3 个 + LoginRequest / LoginResponse，@Valid 校验
├── service/         SensorService / SysUserService / AuthService → impl/ 三个实现
├── mapper/          SensorMapper、SysUserMapper（都标了 @Mapper）
└── entity/          Sensor、SysUser（Lombok @Data）
```

调用链是严格三层、实体直出、无 DTO 转换：`Controller → Service → ServiceImpl → Mapper → resources/mapper/*.xml → MySQL`。

关键点（改代码前必读）：

- **返回一律走静态工厂 + 枚举**：只有 `Result.success(...)` / `Result.error(ResultCode.XXX, ...)` 两种入口，`ok` / `fail` 已删除。`error` 传自定义文案时会保留文案、code 取自枚举（如 `Result.error(ResultCode.MISSING_PARAM, "缺少必要参数 houseId")`）。**禁止 `new Result<>()` 手拼字段，禁止在业务代码里写裸 code 数字**；要新码就去 `common/enums/ResultCode` 加枚举项。
- **Redis 是缓存，不是数据源**：`SensorServiceImpl` 两个读方法都走 Cache-Aside，共用私有 `getCache(key, typeRef)` / `putCache(key, value, ttl)`。key 与 TTL：`greenhouse:sensor:list`（60s）、`greenhouse:sensor:house:<houseId>`（300s，配置 `app.cache.sensor-house-ttl-seconds`）。缓存读写异常只 `log.warn` 并降级查库，**绝不允许把异常抛给调用方**。规范完整版见 `docs/PROJECT-STRUCTURE.md` §2.9，改缓存前必读，关键几条：key 用 `greenhouse:<模块>:<业务>[:<标识>]`、值存 JSON 必须带 TTL、空列表也要缓存、缓存代码只放 Service 层。
- **JWT 鉴权（改接口前必读）**：认证信息在 `Authorization: Bearer <token>`；`JwtAuthenticationFilter` 解析后放 `LoginUser(id,username,role)` 作为 principal。**新接口默认需要登录**（`anyRequest().authenticated()`），要放行必须显式加进 `SecurityConfig`。方法级权限用 `@PreAuthorize("hasRole('ADMIN')")` 或 `@authz.isSelf(#id)`。
- **403 有两条路径**：过滤器层由 `RestAccessDeniedHandler` 处理；`@PreAuthorize` 抛的 `AccessDeniedException` 由 `GlobalExceptionHandler` 处理。**少任何一个，权限不足都会变成 500**。
- **密钥不进仓库**：`app.jwt.secret` 用 `${JWT_SECRET:...}`，生产必须用环境变量；换密钥 = 所有 token 立即失效。
- **上报幂等靠唯一键**：`sensor` 有 `UNIQUE KEY uk_house_time (house_id, time)`，`time` 是 `DATETIME(3)`（毫秒）。上报走 `INSERT ... ON DUPLICATE KEY UPDATE id = LAST_INSERT_ID(id), ...`，重复上报覆盖旧值并返回成功，同一时间点只有一行。**改这个语义要先想清楚下游聚合**。
- **写操作必须清缓存**：`SensorServiceImpl.evictAfterWrite(houseIds)` 统一清 `sensor:list` + 每个受影响棚屋的 `house:<id>` 与 `house:<id>:latest`；单条传 1 个 houseId，批量传去重集合，删除要**先查 houseId 再删**。range/curve/extremes 不缓存（参数组合无限）。
- **HTTP 400 与 body code 的分工**：请求写错了（越界、跨度超限、时间在未来、粒度非法）→ 抛 `BizException`，HTTP 变 400；「查不到数据」是正常业务结果 → 200 + `code=404`。不要把所有失败都做成 200，也不要给 404 改成 HTTP 404（前端与测试都按 code 判）。
- **写操作必须清缓存**：将来加「上报/修改/删除」接口，事务提交后调用 `evictListCache()` **和** `evictHouseCache(houseId)`，否则脏数据最长存活一个 TTL。删缓存即可，不要「更新缓存」。
- **参数校验用注解，别手写 if**：`spring-boot-starter-validation` 已引入，路径/查询参数直接标 `@PathVariable @Positive`、`@RequestParam @NotNull`；违规抛 `HandlerMethodValidationException`，已被 `GlobalExceptionHandler` 转成 400。新增约束不用再动 handler，但**移除那个 handler 会让校验失败变 500**。
- **两条校验异常路径都要有 handler**：路径/查询参数违规抛 `HandlerMethodValidationException`，请求体字段违规抛 `MethodArgumentNotValidException`，两者都已转 400；删掉任何一个，对应场景会变成 500。
- **用户接口的校验全在 Controller**：旧密码 `passwordEncoder.matches`、新旧是否相同、`RoleEnum.isValid`、用影响行数反推用户不存在；`dto/` 里的 record 只声明形状约束（`@NotBlank/@Size/@NotNull`）。
- **校验职责在 Controller，不在 Service（项目贯穿原则）**：判空、长度、角色白名单、旧密码比对、用户是否存在，全部由 Controller 在调用前完成；Service 只按参数执行，用**影响行数**（1 成功 / 0 id 不存在）表达结果，不写 `if (x == null) throw`。`SysUserService` 是范例。
- **密码只走 BCrypt，且永不序列化**：`SysUser.password` 标了 `@JsonIgnore`，响应里不会有该字段；编码在 `SysUserServiceImpl.changePassword` 内完成（入参是明文），校验用 `passwordEncoder.matches(明文, 哈希)`，**不能字符串比较**（同一明文每次 encode 结果不同）。用户数据**不缓存**。
- **`Result` 泛型不能省**：控制器方法写 `Result<List<Sensor>>`，不要裸 `Result`（unchecked 警告 + 契约丢失）。
- **Jackson 3 包名**：序列化代码要 `import tools.jackson.databind.ObjectMapper` / `tools.jackson.core.type.TypeReference`；照旧写 `com.fasterxml.jackson.databind` 会编译失败（只有注解还在 `com.fasterxml.jackson.annotation`）。反序列化泛型用 `new TypeReference<List<Sensor>>(){}`，别用 `List.class`。
- **MyBatis 双配置耦合**：`application.yaml` 指定 `mapper-locations: classpath:mapper/**/*.xml`，SQL 必须放 `src/main/resources/mapper/`（该目录已存在，内有一个 `SensorMapper.xml`），`namespace` 写 Mapper 全限定名。已开启 `map-underscore-to-camel-case`，所以 `house_id` 自动映射 `houseId`，不需要 `<resultMap>`。
- **靠 `@Mapper` 而非 `@MapperScan`**：启动类没有任何扫描注解，`SensorMapper` 靠自身 `@Mapper` 注册。**新增 Mapper 漏写 `@Mapper` 会在启动期报 `NoSuchBeanDefinitionException`**（也可在启动类补 `@MapperScan("com.ssm.agriculturalsystem.mapper")`，二选一，别两边都加）。
- **接口前缀 `/api` + 后端不配 CORS**：控制器是 `@RequestMapping("/api/sensor")`；`@CrossOrigin` 已移除，项目无任何 CORS 配置。**浏览器只能通过同源代理访问**（开发期 Vite `server.proxy['/api']`、生产 Nginx `location /api/`），代理**不要重写掉 `/api`**，因为它是后端路径的一部分。`curl` 直连 8080 不受影响。
- **实体与 SQL 列严格对应**：`Sensor` 有 `id/houseId/temperature/humidity/time` 五个字段，`SensorMapper.xml` 的 `SELECT` 恰好查这 5 列。MyBatis 自动映射对不上是**静默**的（多查的列被丢弃、缺的属性为 null，都不报错），所以加列/改列必须两边同步。
- **兜底会吞 404/405**：`GlobalExceptionHandler` 的 `@ExceptionHandler(Exception.class)` 会把未知路径、错误方法都转成 500（实测 `GET /nope`、`POST /api/sensor/list` 均返回 500）。已知待办，补接口时一并加 `NoResourceFoundException` / `HttpRequestMethodNotSupportedException` 的处理，别误以为是路由问题。
- **配置与编排强耦合**：`application.yaml` 的库名 `greenhouse`、`greenhouse_user` / `greenhouse_pass`、`localhost:3306`、`localhost:6379` 必须与 `docker-compose.yml` 一致，且 `ConnectionTest` 断言了库名，改一处要同步改三处。

## 接口

纯 `@RestController`，只出 JSON，统一信封 `{code, message, data}`，不渲染页面。类级映射 `@RequestMapping("/api/sensor")`，**所有接口都带 `/api` 前缀**。

| 方法 | 路径 | 输入 | 说明 |
|---|---|---|---|
| POST | `/api/auth/login` | `{username,password}` | 返回 `{token, tokenType, expiresInSeconds, user}`；失败统一 401「用户名或密码错误」 |
| GET | `/api/auth/me` | — | 当前登录用户 |
| GET | `/api/sensor/list` | — | 返回 `sensor` 全表；成功 `code=200`，`message="操作成功"` |
| GET | `/api/sensor/house/{houseId}` | `houseId` 正整数（`Long`） | 返回该棚屋数据；**无数据时 HTTP 200 但 `code=404` +「没有找到传感器数据」**；非数字 400「参数类型错误」、`<=0` 400「houseId 必须为正整数」 |
| GET | `/api/sensor/latest/{houseId}` | `houseId` 正整数 | 时间最新的一条；无数据 `code=404` |
| GET | `/api/sensor/range` | `houseId`、`from`、`to`、`page`、`size` | 分页 `PageResult{total,page,size,list}`；跨度 >7 天 → HTTP 400 |
| GET | `/api/sensor/curve` | `houseId`、`from`、`to`、`granularity=HOUR\|DAY` | 聚合点列表；小时跨度>7 天、天跨度>90 天、粒度非法 → HTTP 400 |
| GET | `/api/sensor/extremes` | `houseId`、`from`、`to` | 极值（不带时间）；空区间 `code=404` |
| POST | `/api/sensor` | `{houseId,temperature,humidity,time}` | 上报；同 `houseId+time` 覆盖并返回成功；越界/未来时间 → HTTP 400 |
| POST | `/api/sensor/batch` | 数组（1~500 条） | **单事务全成或全败**；超 500 → HTTP 400 |
| DELETE | `/api/sensor/{id}` | `id` 正整数 | 物理删除；不存在 `code=404` |
| GET | `/api/user/list` | — | 用户列表，**无 password 字段**（`@JsonIgnore`） |
| GET | `/api/user/{id}` | `id` 正整数 | 单个用户；不存在 → `code=404` `USER_NOT_FOUND` |
| PUT | `/api/user/{id}/nickname` | `{nickname}` | 改昵称；空白/超 50 字 → 400 |
| PUT | `/api/user/{id}/password` | `{oldPassword,newPassword}` | 旧密码错 → `code=400` `PASSWORD_ERROR`；新旧相同 → 400；新密码需 6~32 位 |
| PUT | `/api/user/{id}/enabled` | `{enabled}` | 停用/启用；缺字段 → 400 |
| PUT | `/api/user/{id}/role` | `{role}` | 角色需为 `RoleEnum` 白名单，否则 `code=400` `ROLE_INVALID` |

- **401/403 也是统一信封**：未登录 `{"code":401,"message":"用户未登录"}`，无权限 `{"code":403,"message":"没有权限"}`；不会出现 Spring 默认的空 body 或 HTML。
- **`code` 是业务码写在 body 里，正常路径 HTTP 状态恒为 200**；只有异常路径由 `GlobalExceptionHandler` 用 `ResponseEntity` 让 HTTP 状态码与 `code` 对齐（400 参数类 / 500 兜底）。
- 该接口的 `data` **可能来自 60 秒缓存**（`/house/{id}` 是 300 秒）：直接改库后立刻请求可能仍返回旧值，属正常，不是 SQL 问题。
- **成功与否只看 body 的 `code`**，不要只看 HTTP 状态：`/house/{id}` 查不到时 HTTP 仍是 200，但 `code=404`、`message="没有找到传感器数据"`（枚举 `SENSOR_NOT_FOUND`）。前端如果只判 HTTP 状态会把「没数据」当成成功。
- `ResultCode` 现有项：`SUCCESS(200)`、`PARAM_ERROR` / `MISSING_PARAM` / `PARAM_TYPE_ERROR` / `JSON_FORMAT_ERROR`(400)、`UNAUTHORIZED`(401)、`FORBIDDEN`(403)、`DATA_NOT_FOUND`(404)、`SERVER_ERROR`(500)。其中 401/403/404 目前是**预留**，还没有接口会产生。
- `Sensor` 字段：`id(Long)`、`houseId(Long)`、`temperature(Double)`、`humidity(Double)`、`time(LocalDateTime)`；`time` 由 Jackson JSR-310 序列化为 `yyyy-MM-ddTHH:mm:ss`。
- 空表时 `data` 为 `[]` 且 `code` 仍为 200。
- 登录鉴权（实验任务 4/5）尚未实现，接口全部免鉴权，CORS 是当前唯一的访问控制。

## 数据库

库 `greenhouse`，两张表：`sensor`（传感器）、`sys_user`（系统用户）。

```sql
CREATE TABLE `sensor` (
  `id`          bigint       NOT NULL AUTO_INCREMENT,
  `house_id`    bigint       NOT NULL,
  `temperature` decimal(5,2) DEFAULT NULL,
  `humidity`    decimal(5,2) DEFAULT NULL,
  `time`        datetime(3)  NOT NULL COMMENT '采集时间（毫秒）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_house_time` (`house_id`, `time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
```

**`sql/console_1.sql` 是全部初始化内容的唯一来源**：建表 + 3 条样例数据（house 1 两条、house 2 一条）。`docker-compose.yml` 把 `./sql` 挂到 `/docker-entrypoint-initdb.d`，**脚本只在数据卷首次创建时执行**，因此：

- 全新环境：`docker compose up -d` 即可拿到达标的库，无需手工操作。
- 改了脚本想生效：`docker compose down -v && docker compose up -d`（⚠️ 清空现有数据）。
- 已知小瑕疵（非阻塞）：脚本开头带 `show databases` / `use greenhouse` / `show tables` 控制台语句；`CREATE TABLE` 没有 `IF NOT EXISTS`，在已有表的库上重跑会报 1050。若要重复执行，改成 `CREATE TABLE IF NOT EXISTS` + `INSERT ... ON DUPLICATE KEY UPDATE`。

**`sql/console_2.sql`** 建 `sys_user` 并灌入 3 个演示账号（幂等：`CREATE TABLE IF NOT EXISTS` + `ON DUPLICATE KEY UPDATE`）：

| 用户名 | 明文密码 | 角色 |
|---|---|---|
| `admin` | `admin123` | `ADMIN` |
| `operator` | `operator123` | `OPERATOR` |
| `user` | `user123` | `USER` |

密码列存 BCrypt 哈希（明文仅用于本地开发）。已有数据卷时手工执行：

```bash
docker exec -i agri-inventory-mysql mysql -uroot -p123456 greenhouse < sql/console_2.sql
```

手工重建与验证命令见 `docs/PROJECT-STRUCTURE.md` §4.2。

## 测试

五个测试类，都是 `@SpringBootTest`（不是 mock），共 52 个用例，跑之前必须先 `docker compose up -d`：

**`SysUserServiceTest`**（9 个用例）：类上标 `@Transactional`，每个用例结束自动回滚，不会污染 `sql/console_2.sql` 的演示账号。`@BeforeEach` 用 `JdbcTemplate` 插入一个专用账号 `svc_test_user`。覆盖：查询命中/未命中、列表含三个角色、改昵称、改密码（断言落库是 `$2` 前缀哈希且 `matches` 通过）、启停、改角色、id 不存在四个写方法都返回 0、JSON 不含 `password`、`RoleEnum` 白名单。

**`AuthApiTest`**（13 个用例）：登录成功/密码错/不存在/停用（后三者提示一致）、无 token 401、带 token 200、篡改 token 401、USER 看用户管理 403、USER 上报 403、OPERATOR 上报 200、`/auth/me`、探活匿名、登出无接口旧 token 仍有效。

**`SensorApiTest`**（14 个用例，MockMvc）：上报幂等、未来时间/越界 400、批量全成与整批回滚、超 500 条、分页与跨度上限、latest 按时间、曲线 HOUR/DAY 聚合、极值、删除 200/404、写后缓存 key 被清。

**`SysUserControllerTest`**（10 个用例，`@AutoConfigureMockMvc`）：HTTP 层断言——列表无 password、查不到 `code=404` 但 HTTP 200、`id=0` 400、昵称空白 400、旧密码错/新旧相同/新密码过短、改密成功、启停、非法角色不落库。

**`ConnectionTest`**，真实连接检查：

- `testMySQLConnection`：`SELECT DATABASE()` 断言等于 `"greenhouse"`。
- `testRedisConnection`：写入 `greenhouse:test:<uuid>`、读回校验、在 `finally` 中删除。

原有的 `AgriculturalSystemApplicationTests`（`contextLoads`）已删除。由于断言了库名，测试只能跑在 compose 提供的实例上；换库或用内存数据库替代都要同步改断言。

## 其他注意事项

- 应用启动本身不强制连库（Hikari 惰性建连），**MySQL 没起时 8080 仍能启动，但首次请求会 500**；测试则会直接失败。
- `HELP.md` 是 Spring Initializr 的模板说明，已被 `.gitignore` 忽略。
- IDEA 工程 SDK 指向 `homebrew-25`，而 pom 中 `java.version=17`；**以 pom 为准**。编译告警或 `release version` 异常时优先检查运行配置的 JDK 与 language level。
- `.idea/`、`target/`、`node_modules/` 均不进版本控制（前端仓库同理）。
- Git 主分支已有提交历史（初始提交 `9415cd5`），提交时无需再创建空仓库。
