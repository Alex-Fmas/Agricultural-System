# 设施棚室监测系统 · 项目结构（面向 AI / 接手者）

> 本文档面向「没有项目源码在手」的读者（包括 AI）编写，目标是只读这一份文件就能还原**代码构成、分层调用链、接口契约、配置约定与已知坑**。
>
> **文档分工（2026-11-25 起）**：
> - **本文件**＝结构与实现（§0~§3 + 附录），给 AI / 接手者读；
> - **`docs/RUNBOOK.md`**＝启动、部署、排错，给开发者本人读。
> 需要「怎么把它跑起来」请看 RUNBOOK，本文不再重复命令，只讲为什么这么设计。
>
> 文档基于 2026-11-25 的实际代码核对。仓库中的 `CODEBUDDY.md` 是给编码助手用的更精简版（命令 + 硬约束），冲突时以本文为准。

---

## 0. 三十秒速读

| 项 | 值 |
|---|---|
| 项目性质 | 课程/实验性质的设施农业监测系统，后端最小可运行闭环（1 个接口） |
| 形态 | 前后端分离，两个独立仓库、两个独立进程 |
| 后端 | Java 17 + Spring Boot 4.0.9 + MyBatis 4.0.1 + MySQL 8 + Redis 7，Maven 单模块 |
| 前端 | ⚠️ **临时测试脚手架**（React 19 + Vite 8，单文件 `App.tsx`），已定稿删除重写，不作为正式构成 |
| 已实现功能 | 查询 `sensor` 全量、按 `house_id` 查询，以 JSON 返回；临时页面可点「查询」展示全量 |
| 接口数量 | 17 个：传感器 9、用户 6、认证 2（`/api/auth/login`、`/api/auth/me`），另有探活 `/api/hello/sayHello` |
| 鉴权 | JWT（HS256）无状态；除登录与探活外全部需要 `Authorization: Bearer <token>`；有效期 120 分钟，无 refresh、无登出接口，详见 §2.11 |
| 页面数量 | 1 个临时页：`/`（Vite dev 5173），随旧前端一起废弃 |
| 端口 | 3306 MySQL、6379 Redis、8080 后端、（临时）5173 前端 dev |
| 缓存 | Redis 旁路缓存（Cache-Aside）：`greenhouse:sensor:list`（60s）、`greenhouse:sensor:house:<id>`（300s），规范见 §2.9 |
| 用户模块 | 表 `sys_user` + `SysUser`/`SysUserMapper`/`SysUserService`（**尚无 Controller**）；3 个演示账号，密码 BCrypt 哈希；规范见 §2.10 |
| 后端启动方式 | **在 IntelliJ IDEA 里直接 Run 启动类**，不使用打包后的 jar |
| 未实现 | 登录鉴权、新增/修改接口、正式前端（规划中）、前后端一体化部署、前端容器化 |

调用链一句话：
**（临时页面点击「查询」→ 前端 `fetch` 同源请求 `/api/sensor/list`，由 Vite 代理转发）→ Controller → Service →（Redis 命中则直接返回，未命中）→ Mapper → MySQL `sensor` 表 → 回填 Redis → `Result` 信封包装后返回。**
括号内为即将废弃的临时前端，前端重写后调用链前半段会变，后端这段不变。
Redis 只是加速层，**MySQL 才是唯一真相**：把 Redis 整个删掉，接口依然正确，只是每次都查库。

---

## 1. 两个仓库与目录树

两者在磁盘上是平级的两个目录，没有 git submodule 关系：

```
/Users/fmas/project/
├── project_java/Agricultural-System/        # 后端（Maven 项目，git 仓库）—— 正式构成
└── project_TypeScript/greenhouse-frontend/  # 前端（npm 项目）—— 临时测试件，将删除重写
```

### 1.1 后端目录树（只列有效文件）

```
Agricultural-System/
├── pom.xml                      # Maven 配置：Java 17、Boot 4.0.9 parent、依赖表
├── mvnw / mvnw.cmd              # Maven Wrapper 脚本（only-script 模式，无 wrapper jar）
├── .mvn/wrapper/
│   └── maven-wrapper.properties # 固定 Maven 3.10.0 发行版
├── docker-compose.yml           # MySQL 8.0 + Redis 7 编排
├── sql/                         # MySQL 初始化脚本目录（挂载到 initdb.d，按文件名字典序执行）
│   ├── console_1.sql            # sensor 表 + 3 条样例数据（见 §4.2）
│   └── console_2.sql            # sys_user 表 + 3 个演示账号（见 §2.10、§4.2）
├── docs/
│   ├── PROJECT-STRUCTURE.md     # 本文档：结构 / 接口 / 配置 / 已知问题（面向 AI）
│   └── RUNBOOK.md               # 运行手册：启动 / 部署 / 排错（面向开发者）
├── CODEBUDDY.md                 # 编码助手用精简说明：命令 + 硬约束，细节引用本文档（见 §4.3 ④）
├── target/                      # Maven 构建产物（git 忽略）
└── src/
    ├── main/
    │   ├── java/com/ssm/agriculturalsystem/
    │   │   ├── AgriculturalSystemApplication.java   # 唯一启动类
    │   │   ├── common/
    │   │   │   ├── Result.java                      # 统一响应信封（success / error 静态工厂）
    │   │   │   ├── PageResult.java                  # 分页信封 {total,page,size,list}
    │   │   │   ├── GlobalExceptionHandler.java      # 全局异常兜底（参数校验/BizException → 400）
    │   │   │   ├── exception/
    │   │   │   │   └── BizException.java            # 参数类校验失败主动抛，HTTP 对齐枚举 code
    │   │   │   ├── security/
    │   │   │   │   ├── SecurityConfig.java          # 过滤器链 + 方法级鉴权 + 授权矩阵
    │   │   │   │   ├── JwtProperties.java           # app.jwt.secret / expire-minutes / issuer
    │   │   │   │   ├── JwtTokenService.java         # 签发与校验（唯一碰密钥的地方）
    │   │   │   │   ├── JwtAuthenticationFilter.java # 解析 Bearer，塞 SecurityContext
    │   │   │   │   ├── LoginUser.java               # principal（id / username / role）
    │   │   │   │   ├── Authz.java                   # @PreAuthorize 用的 @authz.isSelf(...)
    │   │   │   │   ├── RestAuthenticationEntryPoint.java  # 401 → Result 信封
    │   │   │   │   └── RestAccessDeniedHandler.java       # 403 → Result 信封
    │   │   │   ├── config/
    │   │   │   │   └── PasswordEncoderConfig.java   # BCryptPasswordEncoder Bean（只引 crypto，不引 security starter）
    │   │   │   └── enums/
    │   │   │       ├── ResultCode.java              # 业务码 + 提示语枚举
    │   │   │       ├── RoleEnum.java                # 角色白名单 ADMIN / OPERATOR / USER
    │   │   │       └── Granularity.java             # 曲线粒度 HOUR / DAY
    │   │   ├── controller/
    │   │   │   ├── SensorController.java            # 传感器 9 个接口：查询 6 + 上报 2 + 删除 1
    │   │   │   ├── SysUserController.java           # 用户接口：/api/user/**（校验 + 权限都在这一层）
    │   │   │   ├── AuthController.java              # 认证接口：/api/auth/login、/api/auth/me
    │   │   │   └── HelloController.java             # 探活接口：/api/hello/sayHello（返回纯字符串）
    │   │   ├── dto/
    │   │   │   ├── UpdateNicknameRequest.java       # record + @NotBlank/@Size
    │   │   │   ├── ChangePasswordRequest.java       # record：旧密码 + 新密码（6~32 位）
    │   │   │   ├── UpdateEnabledRequest.java        # record：Boolean enabled（@NotNull）
    │   │   │   ├── UpdateRoleRequest.java           # record：role（非空，白名单由 Controller 判）
    │   │   │   ├── SensorReportRequest.java         # record：上报体（houseId/温/湿/time，带范围约束）
    │   │   │   ├── LoginRequest.java                # record：username / password
    │   │   │   ├── LoginResponse.java               # record：token + tokenType + expiresIn + user
    │   │   │   ├── CurvePoint.java                  # record：曲线点（bucket + count + 均值/极值）
    │   │   │   └── SensorExtremes.java              # record：极值（无时间字段，isEmpty 不序列化）
    │   │   ├── service/
    │   │   │   ├── SensorService.java               # 接口：查询 6 + 上报 2 + 删除 + 清缓存
    │   │   │   ├── SysUserService.java              # 接口：用户查询 / 改昵称 / 改密码 / 启停 / 改角色
    │   │   │   ├── AuthService.java                 # 接口：登录（三种失败统一返回 null）
    │   │   │   └── impl/
    │   │   │       ├── SensorServiceImpl.java       # 实现：Cache-Aside（Redis → MySQL）
    │   │   │       ├── SysUserServiceImpl.java      # 实现：无缓存，密码 BCrypt 编码后落库
    │   │   │       └── AuthServiceImpl.java         # 实现：查用户 → 比对 BCrypt → 签发 JWT
    │   │   ├── mapper/
    │   │   │   ├── SensorMapper.java                # MyBatis 接口（带 @Mapper）
    │   │   │   └── SysUserMapper.java               # 用户表 Mapper（写方法返回影响行数）
    │   │   └── entity/
    │   │       ├── Sensor.java                      # 传感器实体
    │   │       └── SysUser.java                     # 用户实体（password 标 @JsonIgnore）
    │   └── resources/
    │       ├── application.yaml                     # 端口 / 数据源 / Redis / MyBatis / 缓存 TTL
    │       ├── mapper/SensorMapper.xml              # 传感器 SQL 映射
    │       ├── mapper/SysUserMapper.xml             # 用户 SQL 映射
    │       ├── static/                              # 空目录（原静态首页已被删除，现由前端工程承担）
    │       └── templates/                           # 空目录（无模板引擎依赖，未使用）
    └── test/java/com/ssm/agriculturalsystem/
        ├── ConnectionTest.java                      # 真实连接 MySQL / Redis
        ├── AuthApiTest.java                         # 登录与 JWT 13 个用例（401/403/篡改 token）
        ├── SensorApiTest.java                       # 传感器接口 14 个用例（幂等/事务/缓存）
        ├── TestAuth.java                            # 测试用认证构造器（principal 带 id）
        ├── SysUserControllerTest.java               # 用户接口 14 个用例（含鉴权边界）
        └── SysUserServiceTest.java                  # 用户服务 9 个用例（@Transactional 回滚）
```

**没有的东西**（避免误判）：无 `@MapperScan`、无拦截器/过滤器、无 Security、无 Swagger、无 Flyway/Liquibase、无多环境 profile、无 checkstyle/spotless、无 devtools、无 DTO/VO 分层、无分页。

### 1.2 前端目录树（⚠️ 临时测试件，已决定删除重写）

> **生命周期说明**：这个前端只是当初用来验证「后端接口通不通」的一次性脚手架，用户已确认**整体删除后重写**。
> 因此本节及 §3、§4.4、§4.5 记录的是**现状快照，不是设计意图**：不要在其上继续加功能、不要修它的样式问题、不要为它做容器化。
> 唯一需要从这里继承到新前端的，是 §2.5 的接口契约与跨域约定。

```
greenhouse-frontend/
├── package.json                 # 依赖与 4 个脚本（dev/build/lint/preview）
├── package-lock.json            # npm 锁定文件
├── index.html                   # Vite 入口 HTML，挂载点 <div id="root">
├── vite.config.ts               # @vitejs/plugin-react + server.proxy：/api → localhost:8080（不重写）
├── tsconfig.json                # 仅 references，指向下面两个子配置
├── tsconfig.app.json            # src 的编译配置（bundler 模式、noEmit、noUnusedLocals）
├── tsconfig.node.json           # vite.config.ts 的编译配置
├── .oxlintrc.json               # oxlint 规则（react hooks 等）
├── public/
│   ├── favicon.svg
│   └── icons.svg
└── src/
    ├── main.tsx                 # React 18+ 的 createRoot 挂载，StrictMode 包裹
    ├── App.tsx                  # 全部业务逻辑（约 60 行，单文件）
    ├── index.css                # 全局变量 + 基础排版（被 main.tsx 引入）
    ├── App.css                  # 存在但**没有任何文件 import 它**，属于模板残留
    └── assets/                  # hero.png / react.svg / vite.svg，均未被引用
```

**没有的东西**：无 react-router、无 axios（用原生 `fetch`）、无 redux/zustand、无组件拆分、无 `src/api` 层、无 `.env`、无测试、无 Dockerfile、无 nginx 配置。

这些缺失**不必补**——重写时按新需求重新选型，旧目录直接丢弃即可（`node_modules`、`dist` 已被 git 忽略，删除无副作用）。

---

## 2. 后端结构与实现细节

### 2.1 依赖清单（pom.xml）

| 依赖 | 版本 | 作用 |
|---|---|---|
| `spring-boot-starter-parent` | 4.0.9 | parent，统一版本管理 |
| `spring-boot-starter-webmvc` | 继承 | Web/MVC（Boot 4 中取代 `spring-boot-starter-web`，**不是笔误**） |
| `spring-boot-starter-validation` | 继承 | 参数校验（hibernate-validator）：`@PathVariable @Positive`、将来的 `@RequestBody @NotNull` |
| `spring-security-crypto` | 继承 | `BCryptPasswordEncoder`（最早只引它，现在 Security 已正式引入） |
| `spring-boot-starter-security` | 继承 | 过滤器链 + 方法级鉴权（`@PreAuthorize`）；引入后**所有接口默认需要登录** |
| `spring-security-oauth2-jose` | 继承 | JWT 签发/校验（Nimbus），不额外引第三方 |
| `spring-security-test` | 继承 | test：`@WithMockUser` / `authentication(...)` 模拟登录 |
| `spring-boot-starter-data-redis` | 继承 | Redis 客户端；`StringRedisTemplate` 已用于全量与按棚屋查询的旁路缓存（§2.9） |
| `mybatis-spring-boot-starter` | 4.0.1 | 持久层，同时附带 `JdbcTemplate` |
| `mysql-connector-j` | 继承 | MySQL 驱动（runtime 作用域） |
| `lombok` | 继承 | `@Data` 生成 getter/setter，`optional`，需 compiler 的 `annotationProcessorPaths` 才生效（pom 已为 compile 与 test-compile 各配了一次） |
| `spring-boot-starter-webmvc-test` | 继承 | test，MockMvc |
| `spring-boot-starter-data-redis-test` | 继承 | test |
| `mybatis-spring-boot-starter-test` | 4.0.1 | test |

`java.version = 17`，maven-compiler-plugin 显式声明了两段 `annotationProcessorPaths`。

### 2.2 分层与调用链

严格的三层 + 实体，没有 DTO/VO 转换，实体直接作为出入参：

```
SensorController        @RestController  @RequestMapping("/api/sensor")   无任何 CORS 注解
    │  字段注入 SensorService
    ▼
SensorService (接口)     listSensor() / evictListCache()
    ▼
SensorServiceImpl       @Service，Cache-Aside：先查 Redis，未命中再查库并回填
    │  注入 SensorMapper / StringRedisTemplate / ObjectMapper
    ▼
SensorMapper (接口)      @Mapper，方法 listSensor()，无注解 SQL，SQL 在 XML 里
    ▼
mapper/SensorMapper.xml  namespace 对应 Mapper 全限定名，<select id="listSensor">
    ▼
MySQL  greenhouse.sensor
    └── 查询结果 --JSON--> Redis  key=greenhouse:sensor:list, TTL=60s
```

第二个读接口 `selectByHouseId` 走同一条链路，差异只有三处：Mapper 方法换成 `selectByHouseId`、XML 多一个 `WHERE house_id = #{houseId}`、缓存 key 换成 `greenhouse:sensor:house:<houseId>`（TTL 300s）。Controller 侧多一层参数校验（`@Positive`）。

要点：

- **MyBatis 双配置耦合**：接口 + XML 分离。`application.yaml` 声明 `mapper-locations: classpath:mapper/**/*.xml`，XML 必须放在 `src/main/resources/mapper/` 下才能被打包进 classpath。
- **`@Mapper` 而非 `@MapperScan`**：启动类上没有任何扫描注解，`SensorMapper` 靠自身的 `@Mapper` 注册为 Bean。**新增 Mapper 时漏写 `@Mapper` 会在启动期报 `NoSuchBeanDefinitionException`**。
- **字段注入**：`@Autowired` 直接标在字段上（`SensorController.sensorService`、`SensorServiceImpl.sensorMapper`），不是构造器注入。
- **驼峰映射**：`map-underscore-to-camel-case: true` 让 `house_id` 自动映射到 `houseId`，因此 XML 里可以只写 `resultType` 而不用 `<resultMap>`。
- **缓存只出现在 Service 层**：Mapper 与 Controller 都不碰 Redis。Controller 只关心 `Result`，Mapper 只关心 SQL。
- **Jackson 3 的包名（踩过坑）**：Boot 4 用的是 Jackson **3**，依赖是 `tools.jackson.core:jackson-databind:3.1.7`，**不是** `com.fasterxml.jackson.*`。写序列化代码必须 `import tools.jackson.databind.ObjectMapper;` 与 `tools.jackson.core.type.TypeReference;`；照旧习惯写 `com.fasterxml.jackson.databind.ObjectMapper` 会直接编译失败（只有注解仍在 `com.fasterxml.jackson.annotation`）。

### 2.3 配置（application.yaml）

```yaml
server:
  port: 8080                        # context-path 被注释掉了，API 无前缀

spring:
  application:
    name: Agricultural-System       # 注意：应用名用 Agricultural，数据库/容器用 greenhouse
  datasource:
    url: jdbc:mysql://localhost:3306/greenhouse?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai
    username: greenhouse_user
    password: "greenhouse_pass"
    driver-class-name: com.mysql.cj.jdbc.Driver
  data:
    redis:
      host: localhost
      port: 6379
      database: 0
      timeout: 3000ms

mybatis:
  mapper-locations: classpath:mapper/**/*.xml
  configuration:
    map-underscore-to-camel-case: true

app:
  cache:
    sensor-list-ttl-seconds: 60     # 列表缓存 TTL；<=0 表示只读不写缓存
```

**命名不一致是历史遗留，不是错误**：Maven artifact 名是 `Agricultural-System`（容器名 `agri-inventory-*`），但数据库名、库用户、测试断言统一用 `greenhouse`。改任何一处都要同步改：`application.yaml`、`docker-compose.yml`、`ConnectionTest`。

`spring.data.redis.timeout: 3000ms` 是**全局命令超时**，缓存读写都受它约束：Redis 不可用时，一次请求会在「读超时 3s + 写超时 3s」上耗掉约 6 秒才降级返回（见 §2.9）。

### 2.4 接口契约

**传感器接口（9 个，统一 `/api/sensor` 前缀）**

| 方法 | 路径 | 参数 / 请求体 | 成功 | 失败 |
|---|---|---|---|---|
| GET | `/list` | — | 全量 `List<Sensor>` | — |
| GET | `/house/{houseId}` | `houseId` 正整数（`Long`） | 该棚屋 `List<Sensor>` | 无数据 → code 404 |
| GET | `/latest/{houseId}` | 同上 | 时间最新的一条 | 无数据 → code 404 |
| GET | `/range` | `houseId`、`from`、`to`（ISO，如 `2026-11-01T00:00:00`）、`page`(默认1)、`size`(默认100) | `PageResult{total,page,size,list}` | 跨度 >7 天 / from≥to / size 超限 → **HTTP 400** |
| GET | `/curve` | `houseId`、`from`、`to`、`granularity=HOUR|DAY` | `List<CurvePoint>`（bucket、count、均值/极值） | 粒度非法 / 小时跨度>7天 / 天跨度>90天 → **HTTP 400** |
| GET | `/extremes` | `houseId`、`from`、`to` | `{max/minTemperature,max/minHumidity}` | 空区间 → code 404；跨度超限 → **HTTP 400** |
| POST | `/`（即 `/api/sensor`） | `{houseId,temperature,humidity,time}` | 记录 `id` +「上报成功」 | 温度/湿度越界、时间在未来、缺字段 → **HTTP 400** |
| POST | `/batch` | 数组，**1~500 条** | 提交条数 +「已上报 N 条」 | 超 500 / 任一条非法 → **HTTP 400**，整批回滚 |
| DELETE | `/{id}` | `id` 正整数 | 「已删除」 | id 不存在 → code 404 |

```
GET    http://localhost:8080/api/sensor/list
GET    http://localhost:8080/api/sensor/house/1
GET    http://localhost:8080/api/sensor/range?houseId=1&from=2026-11-01T00:00:00&to=2026-11-02T00:00:00&page=1&size=100
GET    http://localhost:8080/api/sensor/latest/1
GET    http://localhost:8080/api/sensor/curve?houseId=1&from=2026-11-01T00:00:00&to=2026-11-02T00:00:00&granularity=HOUR
DELETE http://localhost:8080/api/sensor/12
POST   http://localhost:8080/api/sensor          {"houseId":1,"temperature":25.5,"humidity":60.0,"time":"2026-11-01T10:00:00"}
POST   http://localhost:8080/api/sensor/batch    [{...},{...}]
```

**三条贯穿性约定**：

1. **上报幂等**：表有唯一键 `(house_id, time)`（`time` 为 `DATETIME(3)`，毫秒精度），重复上报走 `INSERT ... ON DUPLICATE KEY UPDATE`，**以新数据为准并返回成功**，同一时间点永远只有一行。
2. **HTTP 400 vs body code**：请求本身写错（越界、跨度超限、时间在未来、粒度非法）→ 抛 `BizException`，**HTTP 变 400**；而「查不到数据」是正常业务结果 → `Result.error(...)`，**HTTP 仍 200**，body 里 `code=404`。前端必须判 `code`。
3. **`@NotNull` 对路径参数无意义**：路径段缺失根本匹配不到路由。真正的保证是「非数字由类型转换拦 → 400」+「`@Positive` 拦 0/负数 → 400」。

**用户接口（`/api/user`，6 个）**

| 方法 | 路径 | 请求体 | 成功 | 业务失败（HTTP 200 + code） | 校验失败（HTTP 400） |
|---|---|---|---|---|---|
| GET | `/api/user/list` | — | 用户列表，无 `password` 字段 | — | — |
| GET | `/api/user/{id}` | — | 单个用户 | 404 `USER_NOT_FOUND` | `id<=0` → 400 |
| PUT | `/api/user/{id}/nickname` | `{nickname}` | 「昵称已更新」 | 404 `USER_NOT_FOUND` | 空白 → 400「昵称不能为空」；>50 字 → 400 |
| PUT | `/api/user/{id}/password` | `{oldPassword,newPassword}` | 「密码已修改」 | 404 / 400 `PASSWORD_ERROR` / 400「新密码不能与原密码相同」 | 新密码非 6~32 位 → 400 |
| PUT | `/api/user/{id}/enabled` | `{enabled}` | 「账号已启用/已停用」 | 404 `USER_NOT_FOUND` | 缺字段 → 400「enabled 不能为空」 |
| PUT | `/api/user/{id}/role` | `{role}` | 「角色已更新为 X」 | 404 / 400 `ROLE_INVALID` | 空白 → 400 |

约定要点：

- 密码走 **body**，不放 query，避免出现在访问日志/URL 历史里。
- 旧密码比对、新旧密码是否相同、角色白名单、用户是否存在**全部在 `SysUserController` 判断**，Service 不重复校验（见 §2.10）。
- 成功/失败都按 body 的 `code` 判断；只有参数/校验类异常才让 HTTP 状态变 400。

**认证接口（`/api/auth`，2 个）**

| 方法 | 路径 | 请求体 | 成功 | 失败 |
|---|---|---|---|---|
| POST | `/api/auth/login` | `{username,password}` | `{token, tokenType:"Bearer", expiresInSeconds:7200, user}` | 401「用户名或密码错误」（三种失败统一提示）；参数为空 → 400 |
| GET | `/api/auth/me` | — | 当前登录用户 | 未登录 401 |

**除这两个接口与探活外，所有接口都必须带 `Authorization: Bearer <token>`**，否则 401；角色不够 403。鉴权细节见 §2.11。

**探活接口** `GET /api/hello/sayHello`（`HelloController`）：直接返回字符串 `[棚屋系统启动]`，**不走 `Result` 信封**。它是快速确认服务是否起来的临时端点，若将来要纳入正式接口，需改成 `Result.success("...")` 以保持契约一致。

**响应信封** `common/Result<T>`（Lombok `@Data`，三字段 `code` / `message` / `data`）：

```json
{
  "code": 200,
  "message": "操作成功",
  "data": [
    { "id": 1, "houseId": 1, "temperature": 25.6, "humidity": 48.2, "time": "2026-11-10T08:30:00" }
  ]
}
```

- `code` 是**业务码，写在 JSON body 里**，HTTP 状态码在正常路径上恒为 200。只有抛异常时 `GlobalExceptionHandler` 才会用 `ResponseEntity` 让 HTTP 状态码与 `code` 对齐（400/500）。
- `time` 由 Jackson 的 JSR-310 模块序列化为 ISO-8601 字符串 `yyyy-MM-ddTHH:mm:ss`，未做格式化。
- 空表时 `data` 是 `[]`，`code` 仍为 200。

**构造方式：只能用静态工厂，禁止 `new Result<>()` 手拼字段**

`ok` / `fail` 已废弃并删除，现全部为 `success` / `error`，且 code 统一来自枚举 `common/enums/ResultCode`：

| 场景 | 写法 | 结果 |
|---|---|---|
| 成功无数据 | `Result.success()` | `code=200`，`message="操作成功"`，`data=null` |
| 成功带数据 | `Result.success(data)` | `code=200`，`data=data` |
| 成功 + 自定义提示 | `Result.success(data, "获取传感器列表成功")` | `code=200`，message 用传入文案 |
| 失败（全用枚举） | `Result.error(ResultCode.DATA_NOT_FOUND)` | `code=404`，`message="数据不存在"` |
| 失败 + 自定义文案 | `Result.error(ResultCode.MISSING_PARAM, "缺少必要参数 houseId")` | `code` 取自枚举，**message 用传入文案**，保留运行期信息 |
| 失败（枚举未覆盖） | `Result.error(418, "自定义")` | 完全自定义，仅兜底用 |

`message` 传 `null` / 空白时会自动回落到枚举内置文案，不会出现空提示。

**枚举** `common/enums/ResultCode`（`@Getter` + `(code, message)` 构造，与 Warehouse-System 的 `BizExceptionEnum` 同风格）：

| 枚举 | code | message |
|---|---|---|
| `SUCCESS` | 200 | 操作成功 |
| `PARAM_ERROR` / `MISSING_PARAM` / `PARAM_TYPE_ERROR` / `JSON_FORMAT_ERROR` | 400 | 参数错误 / 缺少必要参数 / 参数类型错误 / 请求体格式错误，需要合法 JSON |
| `UNAUTHORIZED` / `FORBIDDEN` | 401 / 403 | 用户未登录 / 没有权限（**预留给后续鉴权**，当前无接口产生） |
| `SENSOR_NOT_FOUND` | 404 | 没有找到传感器数据（按棚屋查询为空时使用） |
| `DATA_NOT_FOUND` | 404 | 数据不存在（**预留给按 id 查单条**，当前无接口产生） |
| `SERVER_ERROR` | 500 | 服务器内部错误 |

新增业务码时只改枚举，**不要在 Controller / Service 里写裸数字**。

**实体字段** `entity/Sensor`

| 字段 | 类型 | 对应列 | 说明 |
|---|---|---|---|
| `id` | `Long` | `id` | 自增主键 |
| `houseId` | `Long` | `house_id` | 棚屋 ID |
| `temperature` | `Double` | `temperature` | 温度 ℃ |
| `humidity` | `Double` | `humidity` | 湿度 % |
| `time` | `LocalDateTime` | `time` | 采集时间 |

实体字段与 `SensorMapper.xml` 的 `SELECT` 列**已完全对齐**（5 列对 5 个属性），没有此前「查了 `id` 但实体没这个字段、值被静默丢弃」的问题。新增列时两边必须同步，否则映射会静默失败。

### 2.5 跨域与接口前缀

**接口统一挂在 `/api` 下**：`SensorController` 的类级映射是 `@RequestMapping("/api/sensor")`，因此列表接口的完整路径是 `GET /api/sensor/list`。

**后端不配置任何 CORS**：`@CrossOrigin` 已从控制器上移除，项目里也没有 `WebMvcConfigurer#addCorsMappings`、没有 `SecurityFilterChain.cors()`。这意味着：

| 调用方式 | 结果 |
|---|---|
| 浏览器从 `localhost:5173` 直连 `http://localhost:8080/api/...` | ❌ 被浏览器 CORS 拦截（控制台 `blocked by CORS policy`） |
| 浏览器请求同源 `/api/...`，由 Vite 开发代理转发（临时前端已这样配） | ✅ 正常，服务器之间没有 CORS 限制 |
| 浏览器请求同源 `/api/...`，由 Nginx 反代 | ✅ 正常（生产形态） |
| `curl` / Postman / 服务端调用 8080 | ✅ 正常，CORS 只约束浏览器 |

**结论：前后端同源（代理）是既定方案，不是可选项。** `/api` 前缀就是为了让「开发期 Vite 代理」和「部署期 Nginx 反代」共用同一条路径规则，代理时**不要重写掉 `/api`**（后端路径本身带 `/api`），详见 §4.3 ① 与 `RUNBOOK.md` §1.4 / §2.2。

将来若要允许跨域直连（例如第三方页面直接调），再二选一：加 `WebMvcConfigurer` 集中注册（origin 从配置读），或加 Spring Security 后用 `cors()` 配置——两者不要同时开，否则预检行为难排查。

### 2.6 异常处理（common/GlobalExceptionHandler）

`@RestControllerAdvice`，五类兜底，全部用 `Result.error(ResultCode.XXX)` 转成统一信封，避免 Spring 默认错误 JSON：

| 异常 | HTTP | 枚举 | 实际 message |
|---|---|---|---|
| `HttpMessageNotReadableException` | 400 | `JSON_FORMAT_ERROR` | 请求体格式错误，需要合法 JSON |
| `MissingServletRequestParameterException` | 400 | `MISSING_PARAM` | 缺少必要参数 xxx（枚举 code + 拼参数名） |
| `MethodArgumentTypeMismatchException` | 400 | `PARAM_TYPE_ERROR` | 参数类型错误：xxx |
| `HandlerMethodValidationException` | 400 | `PARAM_ERROR` | 取第一条约束消息，如「houseId 必须为正整数」 |
| `MethodArgumentNotValidException` | 400 | `PARAM_ERROR` | 取请求体首个字段错误，如「新密码长度需为 6~32 个字符」 |
| `BizException`（Controller 主动抛） | 取枚举 code（4xx/5xx） | 同枚举 | 自定义提示，如「查询跨度不能超过 7 天」 |
| `AccessDeniedException`（`@PreAuthorize`） | 403 | `FORBIDDEN` | 没有权限 |
| `Exception`（兜底） | 500 | `SERVER_ERROR` | 服务器内部错误（不泄露堆栈） |

- `HandlerMethodValidationException` 是 **Spring 6.1+ 内置方法校验**抛出的异常（`@PathVariable @Positive` 这类）。**不注册这个 handler，它会被兜底吞成 500**——这就是加参数校验时必须同时加 handler 的原因。
- ⚠️ **403 有两条路径，必须都覆盖**：过滤器层的拒绝由 `RestAccessDeniedHandler` 处理；方法级 `@PreAuthorize` 的拒绝是在 Controller 调用时抛 `AccessDeniedException`，会被 `@ControllerAdvice` 先接住，所以这里也要有对应的 `@ExceptionHandler`。少写后者，权限不足就会变成 500。
- `BizException` 是「请求写错了」的主动通道：跨度超限、时间在未来、粒度非法等**组合/相对时间校验**都抛它，HTTP 状态对齐枚举 code（400）。而「查不到数据」不抛异常，直接返回 200 + `code=404`，两者边界见 §2.4。
- `MethodArgumentNotValidException` 管**请求体字段约束**（`@RequestBody @Valid` + record 上的 `@NotBlank/@Size/@NotNull`），与上一条是两条独立路径，两条都要注册，缺一个就会被兜底成 500。
- 前两类与 `MISSING_PARAM` 主要给以后的 POST / 带查询参数接口准备；当前 `/house/{houseId}` 会用到 `PARAM_TYPE_ERROR` 与 `PARAM_ERROR`。
- ⚠️ **已知副作用（实测确认）**：兜底 `Exception` 会把框架层的 `NoResourceFoundException`（未知路径）和 `HttpRequestMethodNotSupportedException`（如 `POST /api/sensor/list`）一起吞成 **500**，而语义上应分别是 404 / 405。修法很简单（补两个 `@ExceptionHandler` + 枚举加 `METHOD_NOT_ALLOWED(405)`），但按当前计划留到补齐接口时一起处理，详见 §4.3 ②。

### 2.7 数据库

库 `greenhouse`，**两张表**：`sensor`（传感器数据，见下）与 `sys_user`（用户，见 §2.10）。`sensor` 结构（实测于容器内）：

```sql
CREATE TABLE `sensor` (
  `id`          bigint       NOT NULL AUTO_INCREMENT,
  `house_id`    bigint       NOT NULL COMMENT '棚屋ID',
  `temperature` decimal(5,2) DEFAULT NULL COMMENT '温度',
  `humidity`    decimal(5,2) DEFAULT NULL COMMENT '湿度',
  `time`        datetime(3)  NOT NULL COMMENT '采集时间（毫秒）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_house_time` (`house_id`, `time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
```

3 条样例数据（house 1 两条、house 2 一条，时间集中在 2026-11-10 08:30~09:00）。

**初始化脚本已就位**：`sql/console_1.sql`，`docker-compose.yml` 把 `./sql` 挂到 `/docker-entrypoint-initdb.d`，MySQL 容器**首次创建数据卷时**会自动执行它，完成建库（`USE greenhouse`）、建表、插 3 条数据。

脚本内容与执行特性需要注意：

| 点 | 说明 |
|---|---|
| 语句构成 | `show databases` / `use greenhouse` / `show tables` + `CREATE TABLE sensor` + `INSERT` 三条。前两句是控制台残留，不影响执行（init 时库已由 `MYSQL_DATABASE` 创建，`use` 是冗余但安全的） |
| 非幂等 | `CREATE TABLE` **没有 `IF NOT EXISTS`**，表已存在时会报错。因为是「一次性执行」，正常路径不受影响；但手工在已有库上重跑会失败 |
| 执行时机 | 只在**数据卷首次创建**时执行一次。已有 `agri-mysql-data` 时新增/修改脚本都不会生效，必须 `docker compose down -v && docker compose up -d`（⚠️ 清空全部数据） |
| 文件名 | 带 `_1` 后缀；initdb.d 按**文件名字典序**执行，将来加脚本建议改名 `01-schema.sql` / `02-data.sql` 以免顺序歧义 |
| 字符集 | `ENGINE=InnoDB DEFAULT CHARSET=utf8mb4`，未显式写 collation，MySQL 8 会落到 `utf8mb4_0900_ai_ci`，与线上表一致 |

也就是说：**换机器 / 新人 clone 后执行 `docker compose up -d` 即可拿到完整可用的库**，不再需要手工建表。若已有数据卷想验证脚本有效性，只能走 `down -v` 重建（会清数据），或手动 `docker exec -i ... mysql < sql/console_1.sql`（表已存在会报错，需先 `DROP TABLE`）。

**表结构的两个关键点**：

- `time` 是 `DATETIME(3)`（毫秒）。MySQL 只存到毫秒，纳秒会被截断，唯一约束按截断后的值判重。
- `UNIQUE KEY uk_house_time (house_id, time)` 既承担**上报幂等**（重复上报覆盖），也直接支撑「按棚屋 + 时间范围」查询；因此**不再保留普通的 `idx_house_time`**（同样两列，纯属重复写放大）。

已有数据卷要升级到新结构（`console_1.sql` 只在新卷生效）：

```sql
ALTER TABLE sensor MODIFY COLUMN `time` DATETIME(3) NOT NULL COMMENT '采集时间（毫秒）';
ALTER TABLE sensor ADD UNIQUE KEY uk_house_time (house_id, `time`);
ALTER TABLE sensor DROP INDEX idx_house_time;   -- 若老表存在这个冗余索引
```

**脚本已实测通过**：在空库中执行后得到 `id` 1~3 的 3 行数据，表结构（唯一键 + `utf8mb4_0900_ai_ci`）与当前线上表一致。

⚠️ **环境里还有一个遗留库 `greenhouse_db`**（与业务库 `greenhouse` 名字不同）：内含 `greenhouse`、`monitor_data`、`sensor` 三张表、6 行数据，是早期试错留下的，**当前代码完全不访问它**。查 `SHOW DATABASES` 时看到它不必困惑；确认无用后可 `DROP DATABASE greenhouse_db`（属于破坏性操作，需本人确认后再执行）。

### 2.8 测试

五个测试类，都是 `@SpringBootTest`，**真实集成检查，不是 mock**，共 52 个用例。

**`ConnectionTest`**（2 个用例）：

- `testMySQLConnection`：`SELECT DATABASE()` 断言等于 `"greenhouse"`。
- `testRedisConnection`：写入 `greenhouse:test:<uuid>`、读回校验、`finally` 中删除。

**`SysUserServiceTest`**（9 个用例）：覆盖查询命中/未命中、列表含三个角色且按 id 升序、改昵称、改密码（断言落库是 `$2` 前缀哈希、`matches` 通过、旧密码失效）、启停、改角色、id 不存在时四个写方法都返回 0、JSON 不含 `password`、`RoleEnum` 白名单。

**`AuthApiTest`**（13 个用例）：登录成功（token / expiresIn / 无 password）、密码错与用户不存在提示一致、账号停用同样 401、参数为空 400、无 token 401、带 token 200、篡改 token 401、普通用户访问用户管理 403、普通用户上报 403、OPERATOR 上报 200、`/auth/me`、探活匿名可访问、登出无接口（旧 token 仍有效）。

**`SensorApiTest`**（14 个用例，MockMvc）：覆盖上报幂等（同 house+time 两次 → 1 行且值被覆盖）、未来时间 400、温湿度越界 400、批量 3 条全部落库、批量任一条非法整批回滚、超 500 条 400、时间段分页与跨度超限、latest 按 time、曲线 HOUR/DAY 聚合值、极值不带时间字段、删除两次的 200/404、写后缓存 key 被清除。

**`SysUserControllerTest`**（14 个用例）：`@AutoConfigureMockMvc`，断言 HTTP 层行为——列表不含 `password`、查不到返回 `code=404` 但 HTTP 200、`id=0` 返回 400、昵称空白 400、旧密码错 / 新旧相同 / 新密码过短、改密成功后 `matches` 生效且旧密码失效、启停、非法角色不落库；另有鉴权用例：普通用户看列表 403、改别人昵称 403、管理员重置他人密码不需要旧密码、本人改密必须带旧密码、不能停用自己、不能改自己角色、最后一个启用的管理员不能被停用。同样 `@Transactional` 回滚。类上标了 `@Transactional`，**每个用例执行完自动回滚**，不会污染 `sql/console_2.sql` 的演示账号；`@BeforeEach` 用 `JdbcTemplate` 插入专用账号 `svc_test_user`。

含义：**跑 `./mvnw test` 之前必须先起 compose**，否则上下文加载失败。原 `AgriculturalSystemApplicationTests`（`contextLoads`）已被删除。

### 2.9 Redis 缓存：实现与规范

Redis 在本项目里**只做缓存，不做数据源**。唯一使用方是 `SensorServiceImpl.listSensor()`，策略是标准的 **Cache-Aside（旁路缓存）**：读时先查缓存、未命中查库再回填；写时不改缓存、只删缓存（当前还没有写接口）。

#### 2.9.1 实现

三类查询走 Redis，其余（时间段/曲线/极值）直接查库：

| 接口 | key | TTL（配置项） | 默认值 |
|---|---|---|---|
| `/list` | `greenhouse:sensor:list` | `app.cache.sensor-list-ttl-seconds` | 60s |
| `/house/{id}` | `greenhouse:sensor:house:<id>` | `app.cache.sensor-house-ttl-seconds` | 300s |
| `/latest/{id}` | `greenhouse:sensor:house:<id>:latest` | `app.cache.sensor-latest-ttl-seconds` | 30s |
| `/range`、`/curve`、`/extremes` | **不缓存** | — | — |

为什么 range/curve/extremes 不缓存：参数组合是无限的（任意 houseId × from × to × 粒度），命中率极低，还要按范围失效，成本远大于收益。

**写操作后的缓存清理（`evictAfterWrite`）**：

| 写操作 | 清理范围 |
|---|---|
| `report`（单条） | `sensor:list` + `sensor:house:<该id>` + `sensor:house:<该id>:latest` |
| `reportBatch`（批量） | `sensor:list` + **去重后每个 houseId** 的两个 key |
| `deleteById` | 先查出该条所属 houseId，删成功后清同样三类 |
| 无数据（latest 查不到） | 不缓存 null，下次仍查库 |

- 原则：**宁可多清不可漏清**。清缓存放在写库之后、同一事务内；即使事务回滚，也只是白清一次（冷缓存是安全方向），不会留下脏缓存。
- 定时任务（尚未实现）以后写的是统计表，不影响这三个 key；若届时给曲线加缓存，任务必须同步清。
- 泛型反序列化用常量 `SENSOR_LIST_TYPE` / `SENSOR_TYPE`；TTL 配成 `<= 0` 时跳过写缓存，可用于线上临时关缓存排查。
- 空列表会缓存 `[]`（防穿透），`/house/999` 也会写空数组；`null` 只表示「未命中」。

#### 2.9.2 规范（新增缓存时必须遵守）

| # | 规范 | 理由 / 反例 |
|---|---|---|
| 1 | **key 格式 `greenhouse:<模块>:<业务>[:<标识>]`**，全小写、冒号分层、不加随机后缀 | 便于 `SCAN greenhouse:sensor:*` 批量排查；反例：`sensorList`、`sensor_list_1` |
| 2 | 测试 / 临时键统一用 `greenhouse:test:` 前缀 | 与业务缓存隔离，`ConnectionTest` 已按此写，`FLUSHDB` 之外可精确清理 |
| 3 | **值一律存 JSON 字符串**（`StringRedisTemplate` + Jackson） | 不用 JDK 序列化：`redis-cli GET` 读不懂、跨语言不可用、类结构一变就反序列化失败 |
| 4 | **必须设 TTL，禁止永不过期** | 没有 TTL 就没有自愈能力，一次脏写永久污染；列表类 30~60s，详情/按维度查询类可放宽到 300s |
| 5 | **空结果也要缓存**（`[]`），但不要缓存 null | 空表/查无数据时防止每个请求都打到 MySQL（缓存穿透） |
| 6 | **写操作成功后必须删缓存**（`evictListCache()`），不是「更新缓存」 | 双写容易与并发读产生旧值覆盖；删了让下次读自然回填，是最省心的强一致近似 |
| 7 | **缓存异常必须降级，不许向上抛** | Redis 是加速层不是依赖底线；读/写失败 → `log.warn` → 查库返回 |
| 8 | **缓存逻辑只写在 Service 层** | Mapper 只管 SQL、Controller 只管协议；否则缓存策略会散落各处 |
| 9 | 不在缓存里放敏感数据（密码、token 明文） | 本项目当前无此类需求，将来存登录态只存 token 摘要与过期时间 |
| 10 | 第三个缓存 key 出现前，key 常量留在 `SensorServiceImpl`；出现第三个再抽 `common/constants/CacheKeys` | 目前只有 list / house 两个 key，且都只在本类使用，提前抽类反而增加跳转成本 |
| 11 | **key 里拼用户输入时，要意识到基数不受控** | `greenhouse:sensor:house:<id>` 的 id 来自 URL，配合「空结果也缓存」理论上可被大量不同 id 写满；当前靠 TTL 300s 自然回收，若要对外开放，给空结果用更短 TTL（如 30s）或校验 id 上限 |

#### 2.9.3 序列化注意（Boot 4 = Jackson 3）

- 依赖树里是 `tools.jackson.core:jackson-databind:3.1.7`，**包名不是 `com.fasterxml.jackson.databind`**。
- 正确写法：`import tools.jackson.databind.ObjectMapper;` + `import tools.jackson.core.type.TypeReference;`
- `LocalDateTime` 能直接序列化/反序列化（Boot 注入的 ObjectMapper 已注册时间模块），格式与接口响应一致：`2026-11-10T08:30:00`。
- 反序列化泛型必须用 `new TypeReference<List<Sensor>>() {}`，不能直接 `List.class`（会得到 `List<LinkedHashMap>`，取字段时 ClassCastException）。

#### 2.9.4 实测行为（2026-11-25，18080 实例）

| 场景 | 操作 | 结果 |
|---|---|---|
| 首次请求（缓存空） | `DEL greenhouse:sensor:list` 后 `GET /api/sensor/list` | 返回 3 条 DB 数据，key 自动出现，`TTL=60` |
| 缓存命中 | 手工 `SET` 一条 `temperature=99.9` 的假数据 | 接口原样返回 99.9 → 证明**先读缓存**，且反序列化正常 |
| 缓存丢失回源 | `DEL` 后再次请求 | 恢复为 DB 的 25.6/26.1/22.8 |
| **Redis 停机降级** | `docker compose stop redis` 后请求 | **HTTP 200 + 正确数据**，耗时约 **6.0s**（读超时 3s + 写超时 3s） |

按棚屋查询（2026-11-25，8080 实例，缓存已清）：

| 请求 | 结果 |
|---|---|
| `GET /api/sensor/house/1` | 200，返回该棚 2 条；生成 `greenhouse:sensor:house:1`，`TTL=300` |
| `GET /api/sensor/house/999` | HTTP 200，body `{"code":404,"message":"没有找到传感器数据"}`；同时缓存 `house:999 = []`（TTL 300），再次请求不再查库 |
| `GET /api/sensor/house/0` | 400，`message="houseId 必须为正整数"`（`@Positive` + `HandlerMethodValidationException`） |
| `GET /api/sensor/house/-5` | 400，同上 |
| `GET /api/sensor/house/abc` | 400，`message="参数类型错误：houseId"`（类型转换失败） |
| 手工 `SET` 假数据到 `house:2` 后请求 | 返回假数据 77.7 → 命中缓存；`DEL` 后恢复 DB 的 22.8 |

代价与缓解：Redis 不可用时虽然结果正确，但每次请求多花约 6 秒。当前规模可接受；若将来 QPS 上来，把 `spring.data.redis.timeout` 调到 300~500ms，或在缓存层加熔断（如 Resilience4j），不要在业务代码里加重试。

#### 2.9.5 手动排查命令

```bash
docker exec -i agri-inventory-redis redis-cli GET greenhouse:sensor:list   # 看缓存内容（JSON）
docker exec -i agri-inventory-redis redis-cli TTL greenhouse:sensor:list   # 看剩余秒数，-2=不存在
docker exec -i agri-inventory-redis redis-cli DEL greenhouse:sensor:list   # 立即失效
docker exec -i agri-inventory-redis redis-cli GET greenhouse:sensor:house:1  # 单个棚屋
docker exec -i agri-inventory-redis redis-cli --scan --pattern 'greenhouse:sensor:*'
```

改库后接口没变化，第一反应就是**缓存还没过期**：先 `DEL` 再看，而不是怀疑 MyBatis。

---

### 2.10 用户模块（entity / mapper / service / controller 已完成）

表 `sys_user`（脚本 `sql/console_2.sql`）：

```sql
id BIGINT PK AI, username VARCHAR(50) UNIQUE NOT NULL, password VARCHAR(255) NOT NULL,
nickname VARCHAR(50), role VARCHAR(30) DEFAULT 'USER', enabled BOOLEAN DEFAULT TRUE,
create_time DATETIME DEFAULT CURRENT_TIMESTAMP
```

**实体** `entity/SysUser`：`id(Long)`、`username`、`password`、`nickname`、`role`、`enabled(Boolean)`、`createTime(LocalDateTime)`。

- `password` 标了 **`@JsonIgnore`**：Java 侧可读（Controller 要比对旧密码），但任何 `Result.success(user)` 都不会把它序列化到响应里。这是唯一可靠的位置——写在 Service 里 `setPassword(null)` 容易漏掉某个出口。
- `enabled` 是 `tinyint(1)` → `Boolean` 自动映射；`create_time` → `createTime` 靠已有的驼峰映射。

**Service** `SysUserService`（6 个方法）：

| 方法 | 行为 | 返回 |
|---|---|---|
| `getById(Long id)` | 按主键查 | 实体；不存在 → `null` |
| `list()` | 全量，按 id 升序 | `List<SysUser>`；不分页（数据量小） |
| `updateNickname(Long id, String nickname)` | 覆盖式改昵称 | 影响行数，0 = id 不存在 |
| `changePassword(Long id, String newPassword)` | **内部** BCrypt 编码后落库 | 影响行数 |
| `updateEnabled(Long id, Boolean enabled)` | 停用 / 启用（不是删除） | 影响行数 |
| `updateRole(Long id, String role)` | 改角色 | 影响行数 |

**贯穿全项目的职责划分（重要）**：**Service 不校验输入**——判空、长度、角色白名单、旧密码比对、用户是否存在，全部由 Controller 在调用前完成；Service 只「按参数执行」，用影响行数表达「id 不存在」。所以这 6 个方法里没有任何 `if (x == null) throw`。

**密码**：`BCryptPasswordEncoder`（`common/config/PasswordEncoderConfig` 提供 Bean）。

- 已引入 `spring-boot-starter-security`（见 §2.11），接口默认需要登录；`BCryptPasswordEncoder` 仍是唯一密码编码器。
- 编码在 Service（存储格式问题）；校验在 Controller：`passwordEncoder.matches(明文, user.getPassword())`。
- 同一明文每次 `encode` 结果都不同（自带 salt），只能 `matches`，不能字符串比较。

**不缓存**：用户数据量小、会频繁改、涉及权限，缓存收益低于一致性成本；与 `Sensor` 的只读监控数据不是一类。

**演示账号**（`sql/console_2.sql` 灌入，仅本地开发用）：

| 用户名 | 明文密码 | 角色 |
|---|---|---|
| `admin` | `admin123` | `ADMIN` |
| `operator` | `operator123` | `OPERATOR` |
| `user` | `user123` | `USER` |

**角色白名单** `common/enums/RoleEnum`：`ADMIN` / `OPERATOR` / `USER`，`isValid(String)` 供 Controller 用（区分大小写）。`role` 列存的是枚举 `name()`。

**Controller** `SysUserController`（`/api/user`）：6 个路由见 §2.4。这一层承担全部校验——`@PathVariable @Positive`、`@Valid` + 4 个 record 请求体（`dto/` 包）、旧密码 `matches`、`RoleEnum.isValid`、以及用「影响行数为 0」反推用户不存在。

**测试**：
- `SysUserServiceTest`（9 个用例）——持久层语义：查询命中/未命中、列表与角色、四个写方法、`id` 不存在返回 0、JSON 不含 password、`RoleEnum` 白名单。
- `SysUserControllerTest`（14 个用例，`@SpringBootTest` + `@AutoConfigureMockMvc`）——HTTP 层语义与鉴权边界：列表不含 password、404 业务码、`id<=0` 400、昵称空白 400、旧密码错 / 新旧相同 / 新密码过短、改密成功、启停、非法角色不落库。

### 2.11 登录与 JWT 鉴权

**方案**：Spring Security 过滤器链 + HS256 JWT，无状态（不存 Session、不查 token 表）。登录一次拿一个 2 小时的 token，之后每个请求带 `Authorization: Bearer <token>`。

#### 2.11.1 流程

```
POST /api/auth/login
   → AuthService：selectByUsername → BCrypt matches → 检查 enabled
   → 任一失败都返回 null（Controller 统一 401「用户名或密码错误」，防账号枚举）
   → 成功：JwtTokenService 签发 token，返回 {token, tokenType, expiresInSeconds, user}

后续请求
   → JwtAuthenticationFilter 解析 Bearer → 验签 + 校验 exp/iss
   → 构造 LoginUser(id, username, role) 放入 SecurityContext，authorities = ROLE_<role>
   → SecurityFilterChain 做路径级判断 → @PreAuthorize 做方法级判断 → Controller
```

token 里的 claims：

| claim | 值 | 用途 |
|---|---|---|
| `sub` | 用户 id | 「本人或管理员」判断 |
| `username` | 登录名 | 日志、`/auth/me` |
| `role` | `ADMIN` / `OPERATOR` / `USER` | 转成 `ROLE_xxx` 权限 |
| `iss` | `agricultural-system` | 解析时校验，防止别家 token 混入 |
| `iat` / `exp` | 签发 / 过期时间 | 有效期 120 分钟（`app.jwt.expire-minutes`） |

#### 2.11.2 授权矩阵

| 接口 | 规则 |
|---|---|
| `POST /api/auth/login`、`GET /api/hello/**`、`OPTIONS /**` | 匿名放行 |
| `GET /api/sensor/**` | 已登录即可 |
| `POST/PUT/DELETE /api/sensor/**` | `ADMIN` 或 `OPERATOR`（写数据是生产操作） |
| `GET /api/user/list`、`GET /api/user/{id}` | 仅 `ADMIN` |
| `PUT /api/user/{id}/nickname`、`/password` | 本人或 `ADMIN` |
| `PUT /api/user/{id}/enabled`、`/role` | 仅 `ADMIN`，且受下面的边界约束 |
| `/api/auth/me` | 已登录 |

写接口的角色规则在 `SecurityConfig` 的 `requestMatchers` 里，细粒度规则用 `@PreAuthorize("@authz.isSelf(#id) or hasRole('ADMIN')")`。

#### 2.11.3 改密码的两条分支

`oldPassword` 在 DTO 里**不是必填**（`@Size` 而已），是否必填由 Controller 按「是否本人」决定：

| 场景 | 旧密码 | 说明 |
|---|---|---|
| 本人改自己（含 ADMIN 改自己） | **必填**且必须匹配，新旧不能相同 | 否则 token 泄露即等于可改密 |
| ADMIN 改他人 | 可选/忽略 | 管理员重置场景 |

Service 只有一个 `changePassword(id, newPassword)`（编码 + 落库），**不新增 `resetPassword`**——两种场景的差别只是 Controller 做的校验不同，业务动作完全一样。

#### 2.11.4 三条边界（防止把自己锁死）

1. 不能停用当前登录账号；
2. 不能修改自己的角色；
3. 系统至少保留一个启用的 `ADMIN`（`countEnabledByRole('ADMIN') <= 1` 时拒绝停用/降级该管理员）。

违反时抛 `BizException(ResultCode.FORBIDDEN, ...)` → HTTP 403。第 3 条也覆盖「token 里还是 ADMIN、库里已被降级」这种旧 token 场景。

#### 2.11.5 401 / 403 的两条路径（易错点）

| 场景 | 谁处理 | 说明 |
|---|---|---|
| 未带 token / token 无效、过期 | `RestAuthenticationEntryPoint` | 过滤器层，`@ControllerAdvice` 抓不到，必须自定义 |
| 路径级拒绝（如普通用户 POST 传感器） | `RestAccessDeniedHandler` | 过滤器层 |
| 方法级拒绝（`@PreAuthorize`） | `GlobalExceptionHandler` 的 `AccessDeniedException` 分支 | **在 Controller 调用处抛出，会被 advice 先接住**；不写这条就会变成 500 |

两种响应都是统一信封：`{"code":401,"message":"用户未登录"}` / `{"code":403,"message":"没有权限"}`。

#### 2.11.6 已知局限（无状态 JWT 的代价）

- **没有登出接口**：客户端丢弃 token 即可，但服务端仍认为它有效，直到过期（最长 2 小时）。要做强制下线需引入 Redis 黑名单（按 `jti`），当前未做。
- **角色/启用状态变更延迟生效**：token 里带着 role，改角色或被停用后，旧 token 在过期前仍按旧角色工作。
- **token 无法续期**：没有 refresh token，2 小时后必须重新登录。
- **必须 HTTPS 部署**：JWT 在 header 里明文传输，HTTP 下等同于把密码交出去。

#### 2.11.7 配置与密钥

```yaml
app:
  jwt:
    secret: ${JWT_SECRET:dev-only-secret-please-change-32bytes-min}  # UTF-8 ≥32 字节
    expire-minutes: 120
    issuer: agricultural-system
```

- 生产用环境变量 `JWT_SECRET` 覆盖；**不要提交真实密钥**，secret 进 git 等于没有鉴权。
- 启动时校验密钥长度（不足 32 字节直接启动失败），避免用弱密钥跑起来。
- 更换密钥会让所有已签发 token 立即失效——这其实是最简单的「全员强制重新登录」手段。

#### 2.11.8 调用示例

```bash
# 1. 登录拿 token
TOKEN=$(curl -s -X POST -H "Content-Type: application/json" \
  -d '{"username":"admin","password":"admin123"}' \
  http://localhost:8080/api/auth/login | python3 -c "import sys,json;print(json.load(sys.stdin)['data']['token'])")

# 2. 带 token 调用
curl -s -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/sensor/list
curl -s -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/auth/me
```

## 3. 前端结构与实现细节（⚠️ 临时测试件，已决定删除重写）

> **本节只作为现状快照留存，不代表设计意图。**
> 这个前端是验证后端接口可用性的一次性脚手架，用户已明确：**整体删除、重新写**。
> 因此：不要基于本节代码继续加功能、不要修它的样式/交互问题、不要为它做容器化或部署优化。
> 对后端有意义的部分只有 §3.3 的耦合点（`/api` 路径、字段名、同源要求），这些在新前端里仍要满足。

### 3.1 技术栈与脚本

`package.json`：

```json
{
  "scripts": {
    "dev": "vite",
    "build": "tsc -b && vite build",
    "lint": "oxlint",
    "preview": "vite preview"
  },
  "dependencies": { "react": "^19.3.1", "react-dom": "^19.3.1" },
  "devDependencies": {
    "@vitejs/plugin-react": "^6.1.2", "vite": "^8.3.6",
    "typescript": "~7.0.2", "oxlint": "^1.90.0",
    "@types/node": "^24.19.2", "@types/react": "^19.3.0", "@types/react-dom": "^19.3.0"
  }
}
```

- `"type": "module"`，ESM。
- `build` 先跑 `tsc -b`（项目引用构建，`noEmit` 只做类型检查）再 `vite build`，**类型错误会让构建失败**。
- 已实测运行时：Node v22.22.2 / npm 10.9.7。

### 3.2 代码构成

全部逻辑集中在 `src/App.tsx`，一个组件：

```tsx
interface Sensor { houseId: number; temperature: number; humidity: number; time: string }

function App() {
  const [sensors, setSensors] = useState<Sensor[]>([]);

  const handleQuery = async () => {
    // 相对路径，走 Vite 代理（/api → localhost:8080）；无环境变量、无 axios 封装
    const response = await fetch("/api/sensor/list");
    const result = await response.json();
    if (result.code === 200) setSensors(result.data);
    else alert("查询失败：" + result.message);
    // catch 分支 alert("请求失败，请检查后端服务是否启动")
  };

  return (/* h2 标题 + 查询按钮 + 4 列表格：大棚ID/温度/湿度/采集时间 */);
}
```

- **请求地址是相对路径** `/api/sensor/list`，配合 `vite.config.ts` 里的 `server.proxy` 转发到 8080；改后端地址只动代理配置，不用改组件。
- 类型是**在组件文件内本地声明的**，没有共享的 types 目录，也没有和后端实体做任何同步机制。
- 渲染用 `sensors.map((sensor, index) => <tr key={index}>)`，**用数组下标当 key**。
- 无加载态、无错误态 UI、无空数据提示、无防重复点击。
- 表格用原生 `border={1} cellPadding={10}` 属性，不是 CSS。
- `src/index.css` 引入了模板自带的 `:root` 变量（含 `prefers-color-scheme: dark` 深色模式）和 `#root` 定宽 1126px 居中文本样式，会作用于页面。`src/App.css` 与 `src/assets/*` 是 Vite 模板残留，未被任何文件引用，改动它们没有效果。

### 3.3 前后端耦合点（只有两处半）

1. **路径**：前端请求相对路径 `/api/sensor/list` ↔ 代理不重写 `/api` ↔ 后端 `@RequestMapping("/api/sensor")` + `@GetMapping("/list")`。三处必须同时一致，任何一处少了或多余 `/api` 都会 404/500。
2. **字段名**：`code` / `message` / `data` 与 `id` / `houseId` / `temperature` / `humidity` / `time`，两端各自手写，无共享契约。
3. **（半处）同源要求**：后端不配 CORS，所以前端**必须**通过代理访问（Vite 开发期、Nginx 部署期）。这条不是代码耦合，而是部署约束，绕过它就必然被浏览器拦。

改端口、改前缀、改字段名时，对应项要成对修改，否则静默失败（页面表格空白、弹「请求失败」或 CORS 报错）。

**给新前端的最低要求**：第 1、2 条必须原样对齐（建议把 `/api` 前缀写进一个常量或统一 request 封装）；第 3 条在 dev server 里配一条 `/api` 代理即可，无需后端开 CORS，见 §4.3 ①。

---

## 4. 附录

### 4.1 关键常量速查

| 常量 | 值 | 出现位置 |
|---|---|---|
| 后端端口 | 8080 | `application.yaml` |
| 前端 dev 端口 | 5173（Vite 默认） | 临时前端 `vite.config.ts`（仅开发期，生产由 Nginx 托管） |
| 接口路径 | `/api/sensor/list`、`/api/sensor/house/{houseId}`（类级 `@RequestMapping("/api/sensor")`） | `SensorController`；临时前端用相对路径 + Vite 代理 |
| 探活路径 | `/api/hello/sayHello` | `HelloController`（返回纯字符串，不走 Result 信封） |
| 用户接口路径 | `/api/user/list`、`/api/user/{id}`、`/api/user/{id}/nickname|password|enabled|role` | `SysUserController` |
| 传感器写接口 | `POST /api/sensor`、`POST /api/sensor/batch`、`DELETE /api/sensor/{id}` | `SensorController` |
| 查询上限 | 明细/小时曲线 7 天、天曲线 90 天、单页 500、单批 500 | `application.yaml` + `SensorController.MAX_BATCH_SIZE` |
| JWT 密钥/有效期/issuer | `JWT_SECRET`（≥32 字节）/ 120 分钟 / `agricultural-system` | `application.yaml` 的 `app.jwt` |
| token 请求头 | `Authorization: Bearer <token>` | `JwtAuthenticationFilter` |
| 认证接口 | `POST /api/auth/login`、`GET /api/auth/me` | `AuthController` |
| 初始化脚本 | `sql/console_1.sql`（sensor）、`sql/console_2.sql`（sys_user） | 挂载为 `/docker-entrypoint-initdb.d`，按文件名字典序执行 |
| 演示账号 | `admin/admin123`（ADMIN）、`operator/operator123`（OPERATOR）、`user/user123`（USER） | `sql/console_2.sql`，仅本地开发 |
| 密码编码 | BCrypt，强度 10（哈希前缀 `$2a$10$`） | `common/config/PasswordEncoderConfig` |
| MySQL | `localhost:3306/greenhouse`，`greenhouse_user` / `greenhouse_pass` | `application.yaml`、`docker-compose.yml` |
| MySQL root | `123456` | `docker-compose.yml` |
| Redis | `localhost:6379`，db 0，无密码 | `application.yaml`、`docker-compose.yml` |
| Redis 测试 key 前缀 | `greenhouse:test:` | `ConnectionTest` |
| Mapper XML 位置 | `src/main/resources/mapper/**/*.xml` | `application.yaml` |
| 业务码枚举 | `common/enums/ResultCode` | `Result` 所有静态工厂的唯一 code 来源 |
| 缓存 key（列表） | `greenhouse:sensor:list` | `SensorServiceImpl.KEY_SENSOR_LIST` |
| 缓存 key（按棚屋） | `greenhouse:sensor:house:<houseId>` | `SensorServiceImpl.KEY_SENSOR_HOUSE_PREFIX` |
| 缓存 key（最近一条） | `greenhouse:sensor:house:<houseId>:latest` | `SensorServiceImpl.KEY_SENSOR_LATEST_SUFFIX` |
| 缓存 TTL | 列表 60s / 按棚屋 300s / 最近一条 30s | `application.yaml` |
| 包根 | `com.ssm.agriculturalsystem` | 所有 Java 文件 |

### 4.2 初始化脚本（`sql/console_1.sql`，实际内容）

`docker-compose.yml` 把 `./sql` 挂到 initdb.d，MySQL 首次建卷时按文件名字典序执行。`console_1.sql` 现在已改为**幂等**（`CREATE TABLE IF NOT EXISTS` + `ON DUPLICATE KEY UPDATE`），重复执行不会报 1050：

```sql
show databases;
use greenhouse;
show tables ;
CREATE TABLE IF NOT EXISTS sensor (
                        id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
                        house_id BIGINT NOT NULL COMMENT '房屋ID',
                        temperature DECIMAL(5,2) COMMENT '温度',
                        humidity DECIMAL(5,2) COMMENT '湿度',
                        `time` DATETIME(3) NOT NULL COMMENT '采集时间（毫秒）',
                        UNIQUE KEY uk_house_time (house_id, `time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO sensor (house_id, temperature, humidity, `time`) VALUES
                                                                 (1, 25.60, 48.20, '2026-11-10 08:30:00'),
                                                                 (1, 26.10, 47.50, '2026-11-10 09:00:00'),
                                                                 (2, 22.80, 55.30, '2026-11-10 09:00:00')
ON DUPLICATE KEY UPDATE
    temperature = VALUES(temperature),
    humidity    = VALUES(humidity);
```

> 开头三句 `show` / `use` 是控制台残留，不影响执行，可以删。

在**已有数据卷**上手工执行（正常流程用不到，仅在表丢了/想重置时用）：

```bash
# 表已存在会报 1050，先删再导
docker exec -i agri-inventory-mysql mysql -uroot -p123456 greenhouse \
  -e "DROP TABLE IF EXISTS sensor"
docker exec -i agri-inventory-mysql mysql -uroot -p123456 greenhouse < sql/console_1.sql

# 验证：应为 3
docker exec -i agri-inventory-mysql mysql -uroot -p123456 greenhouse \
  -e "SELECT COUNT(*) FROM sensor"
```

若想让脚本可重复执行（推荐改造方向），把建表换成 `CREATE TABLE IF NOT EXISTS`，插入换成 `INSERT ... ON DUPLICATE KEY UPDATE` 或先 `TRUNCATE`，同时删掉开头三句 `show` / `use`。

**用户表脚本 `sql/console_2.sql`**（已按「可重复执行」写好，可作为改造 console_1 的参考）：`CREATE TABLE IF NOT EXISTS sys_user` + `INSERT ... ON DUPLICATE KEY UPDATE`，重复执行只会把演示账号重置回初始状态。密码列存的是 BCrypt 哈希，明文见 §2.10 的演示账号表。在已有数据卷上手工执行：

```bash
docker exec -i agri-inventory-mysql mysql --default-character-set=utf8mb4 -uroot -p123456 greenhouse < sql/console_2.sql
docker exec -i agri-inventory-mysql mysql --default-character-set=utf8mb4 -uroot -p123456 greenhouse \
  -e "SELECT id, username, nickname, role, enabled FROM sys_user"
```

> ⚠️ **字符集坑（实测踩过）**：用 `docker exec ... mysql < 脚本` 手工导入中文数据时，**必须加 `--default-character-set=utf8mb4`**。不加的话客户端按 latin1 解释文件里的 UTF-8 字节，中文会被双重编码存成 `ç³»ç»Ÿç®¡ç†å‘˜` 这种乱码——而且不会报错，只有接口返回时才看得见。容器首次启动由 entrypoint 执行时不受影响。

### 4.3 已知问题与优化建议（2026-11-25 复核）

> 结构：先列**已修复**（只做记录，不用再处理），再列**仍待处理**（每条「现状 → 触发条件 → 建议」），末尾是优先级汇总。
> **范围约定**：旧前端（`greenhouse-frontend`）已被决定整体删除重写，因此它的样式/构建/交互类问题**全部不再跟踪**，只在涉及后端契约时才提。

#### ✅ 已修复（无需处理，仅记录）

1. **`sql/` 初始化脚本缺失** —— 已补 `sql/console_1.sql`（建表 + 3 条数据），`docker compose up -d` 首次建卷即自动执行，换机器不再需要手工建表。仅剩两个小瑕疵（非阻塞）：脚本含 `show`/`use` 控制台语句、`CREATE TABLE` 非幂等，改造方向见 §4.2 末尾。
2. **`Sensor` 实体缺 `id`** —— 已补 `private Long id;`，实体 5 个字段与 `SensorMapper.xml` 的 `SELECT` 5 列完全对齐，`/api/sensor/list` 现在会返回 `id`。后续按 id 做详情/更新/删除不再受阻。
3. **旧前端的一切内部问题**（`App.css` 残留、`key={index}`、无加载态、TS 严格项等）—— 随前端整体重写一并消失，**不再跟踪**。只需记住它的对外契约见 §3.3。
4. **遗留库 `greenhouse_db`**（见 §2.7 末段）—— 不影响运行，但会让 `SHOW DATABASES` 产生歧义；确认无用后手工 `DROP DATABASE greenhouse_db` 即可，属环境清理，非代码问题。
5. **`Result` 无枚举、命名 `ok`/`fail`** —— 已改造：新建 `common/enums/ResultCode`，工厂统一为 `success` / `error`，支持枚举 + 自定义文案重载；`SensorController`、`GlobalExceptionHandler` 的调用已全部切换，类注释也按实际行为重写。写法见 §2.4。
6. **按棚屋查询无参数校验、无缓存** —— 已补：`spring-boot-starter-validation` + `@PathVariable @Positive` + `HandlerMethodValidationException` → 400；Service 增加 `greenhouse:sensor:house:<id>` 旁路缓存（300s），缓存读写抽成 `getCache` / `putCache` 供两个接口复用；`houseId` 全链路改为 `Long`；查不到时返回 `SENSOR_NOT_FOUND`（code 404 +「没有找到传感器数据」，HTTP 仍 200）。实测见 §2.9.4。

7. **用户模块缺 Controller** —— 已补 `SysUserController`（6 个路由）+ `dto/` 下 4 个 record 请求体；校验全部落在 Controller（`@Positive`、`@Valid`、`passwordEncoder.matches`、`RoleEnum.isValid`）；新增 `MethodArgumentNotValidException` → 400 以覆盖请求体字段校验。测试见 §2.8。

8. **传感器只有两个只读接口** —— 已补 7 个：单条/批量上报（`(house_id,time)` 唯一键 + upsert 幂等）、时间段分页、最近一条、物理删除、聚合曲线（实时 `GROUP BY`）、极值。写入统一走 `evictAfterWrite` 精确清缓存；参数类错误改抛 `BizException` 让 HTTP 稳定为 400。测试见 `SensorApiTest`（14 例）。

#### ① `/api` 前缀 + 代理规则（已定方案，待新前端落实）

- **现状**：后端 `@RequestMapping("/api/sensor")`，**`@CrossOrigin` 已移除，项目无任何 CORS 配置**；临时前端改成相对路径 `/api/sensor/list`，并在 `vite.config.ts` 加了 `server.proxy['/api'] → http://localhost:8080`（**不 rewrite**）。
- **触发**：三处任何一处不一致就必然失败——前端少了 `/api`（打到 Vite 自己身上 404）、代理加了 strip `/api`（后端 404）、后端少写 `/api`（500，见 ②）；而绕过代理直连 8080 则是浏览器 CORS 报错（后端日志无异常，最难查）。
- **建议**（方案已定，剩下的只是新前端照抄）：
  1. **保持「无 CORS + 同源代理」**：dev server 配 `/api` 代理且不重写前缀；生产 Nginx `location /api/ { proxy_pass http://后端:8080; }`（**末尾不要加斜杠**）。前缀写进前端统一的 request 封装，别散落在各组件。
  2. 若新前端确实需要跨域直连（例如第三方页面调用），再加 `WebMvcConfigurer#addCorsMappings`，origin 从 `application.yaml` 读，**不要**回到硬编码 `@CrossOrigin("http://localhost:5173")` 的老路。
  3. 若将来加 Spring Security，CORS 必须走 `SecurityFilterChain` 的 `cors()`，否则 OPTIONS 预检被拦成 401（见 §4.3 ⑤）。
- **注意**：`/api` 是**后端路径的一部分**，不是网关前缀；任何「转发时剥掉 /api」的配置都是错的。

#### ② 未知路径 / 错误方法被兜底成 500（且接口本身待补齐）

- **现状**：`GET /nope`（未知路径）、`POST /api/sensor/list`（方法不支持）实测都返回 **500 + "服务器内部错误"**，语义上应为 404 / 405。原因是 `@ExceptionHandler(Exception.class)` 把 Spring 的 `NoResourceFoundException`、`HttpRequestMethodNotSupportedException` 一并吞了。
- **触发**：前端调错地址或方法时，拿到的是 500 而非「路径不存在/方法不支持」，排查方向会被带偏；联调阶段尤其费时间。
- **建议**（属「补齐接口」的一部分，计划后续一起做）：
  1. 枚举加 `METHOD_NOT_ALLOWED(405, "请求方法不支持")`，`DATA_NOT_FOUND` 已有 404。
  2. `GlobalExceptionHandler` 补两个 `@ExceptionHandler`：`NoResourceFoundException` → 404、`HttpRequestMethodNotSupportedException` → 405。
  3. 将来若加 `GET /api/sensor/{id}`（查单条详情），可复用 `ResultCode.DATA_NOT_FOUND`（404）。注意 `/house/{houseId}` 已经是 404 业务码（`SENSOR_NOT_FOUND`），只是 HTTP 仍是 200；若要让它真返 HTTP 404，把 Controller 返回类型改成 `ResponseEntity<Result<List<Sensor>>>` 即可，但会与「正常路径 HTTP 恒 200」的现有约定不一致，改前先统一口径。
  4. 加一个 405/404 的回归断言（`@WebMvcTest` 不需要连库），避免以后再加兜底处理器时又吞掉。

#### ③ 项目 SDK 25 vs pom 的 17

- **现状**：`.idea/misc.xml` 的 `project-jdk-name="homebrew-25"`，pom 里 `java.version=17`。`.idea/` 已被 gitignore，所以这只是**本机个人配置**，不影响他人 clone。
- **触发**：JDK 25 能跑 17 编译的字节码，通常没事；但若 IDEA 的 language level 被设成 25，可能写出 21+ 的语法（如 pattern matching for switch 的某些形态）在 CI/他人机器上编译失败。
- **建议**：以 pom 为唯一真相，把 IDEA 的 Project SDK 与 Module language level 都对齐到 17（或把 pom 升到 21/25 再统一改，Boot 4 最低要求 17，LTS 建议 21）。别只改一边。可选加分项：pom 里加 `<maven.compiler.release>17</maven.compiler.release>`，让命令行构建也强制卡住版本，避免「本机能过、别人不过」。

#### ④ `CODEBUDDY.md` 与代码漂移

- **现状**：该文件原先描述的是 `GreenhouseService` 内存版三接口与静态首页，与真实代码完全脱节；2026-11-25 已重写为与代码一致（1 个接口、MyBatis 三层、`sql/console_1.sql`、实体含 `id`），细节全部指向本文档。
- **触发**：只要「改代码不改文档」，几周后就会二次漂移——这是文档类问题的通病，不是一次修复能解决的。
- **建议**：
  1. 定规则：**新增/删除接口、调整包结构、改端口或库名，必须在同一个 commit 里改 `CODEBUDDY.md`**。
  2. 分工收敛，避免两份文档各写一套：`docs/PROJECT-STRUCTURE.md` 承担「完整结构 + 启动流程 + 排错」（人读、可自包含）；`CODEBUDDY.md` 只保留「命令 + 硬约束 + 易踩坑」，细节一律引用前者。两份都写全，必然一先一后地过期。
  3. 若想更省心，可把「接口清单」这类易变信息从文档里抽出来，靠代码注解（如 `springdoc-openapi`）自动生成——但对当前规模属于过度设计，暂不建议。

#### ⑤ 鉴权（已实现 JWT，剩三个增强项）

- **现状**：已实现 `POST /api/auth/login` + JWT 过滤器 + 路径级/方法级授权，详见 §2.11。接口除登录与探活外全部需要 Bearer token。
- **尚未做（按需再加）**：
  1. **登出 / 强制下线**：需要 Redis 黑名单（key `greenhouse:auth:blacklist:<jti>`，TTL = 剩余有效期），登出时写入，过滤器里检查；
  2. **refresh token**：现在 2 小时到期必须重新登录，要续期得加 refresh token（存 Redis）；
  3. **密码错误次数限制**：当前无锁定，可加「连续 N 次失败锁定 15 分钟」（Redis 计数），防在线爆破。
- **注意**：CORS 已由前端同源代理解决，Security 里只需放行 `OPTIONS`（已做），**不要**再引入 `@CrossOrigin`。

#### ⑥ 定时任务（统计表）尚未实现

- **现状**：按需求「先不做定时任务」，曲线接口 `/curve` 是**实时从 `sensor` 明细表 `GROUP BY` 聚合**的，靠 7 天（小时）/90 天（天）的跨度上限兜住性能。
- **触发**：明细表涨到百万级后，即使有 `(house_id, time)` 索引，一次 7 天的小时曲线也要扫不少行；多个用户同时查会明显变慢。
- **建议**（做的时候照这个来）：
  1. 建 `sensor_hourly_stat` / `sensor_daily_stat`，`(house_id, bucket)` 唯一键，任务用 `INSERT ... SELECT ... GROUP BY` + `ON DUPLICATE KEY UPDATE` 写入，**保证重跑幂等**；
  2. 小时任务 `@Scheduled(cron = "0 5 * * * *")` 聚合上一个完整小时；天任务从小时表二次聚合，不重复扫明细；
  3. 单机够用；多实例部署要加互斥（ShedLock / DB 锁），否则两个节点重复跑（幂等但浪费）；
  4. 改完后 `/curve` 数据源换成统计表，接口契约不变；届时若给曲线加缓存，任务必须同步清。

#### 优先级汇总（2026-11-25 复核后）

| 顺序 | 事项 | 状态 | 理由 | 成本 |
|---|---|---|---|---|
| — | `sql/` 初始化脚本 | ✅ 已完成 | 换环境不再需要手工建表 | — |
| — | `Sensor.id` 字段 | ✅ 已完成 | 实体与 SQL 列对齐，可支撑后续增删改 | — |
| — | `Result` 枚举化（success/error + `ResultCode`） | ✅ 已完成 | 消灭裸数字，code 与提示语单一来源 | — |
| — | 旧前端样式/构建问题 | ⏸️ 搁置 | 前端整体删除重写，问题随之消失 | — |
| 1 | ① 保持 `/api` 前缀 + 代理一致（新前端照抄） | 待做 | 前缀/代理三处不一致必失败，且 CORS 报错最难查 | 低（配一次代理 + 统一 request 封装） |
| 2 | ② 接口补齐 + 404/405 映射 | 待做 | 用户计划后续开发；现有兜底会把 404/405 吞成 500 | 中（新接口 + 2 个 handler + 测试） |
| 3 | ③ JDK 版本对齐 | 待做 | 只在多人/CI 场景才暴露 | 低（本地配置，或 pom 加 release） |
| 4 | ④ 文档防漂移机制 | 待做 | 长期收益，靠约定而非代码 | 中（需坚持） |
| 5 | ⑥ 定时任务 + 统计表 | 待做 | 曲线目前实时聚合，数据量大后需预计算 | 中（2 张表 + 1 个任务） |
| 6 | ⑤ 加鉴权 | 待做 | 工作量最大，且是实验任务 4/5 的目标 | 高 |

**不建议动的**：`@Mapper` 的写法、`Result` 信封的三字段结构（`code`/`message`/`data`，前端已按此约定）、三层分包方式、`sql/console_1.sql` 的文件名。它们是当前规模下的合理选择，改造收益低于沟通成本。

### 4.4 若要新增一个接口，按现有约定需要动的位置

1. `entity/` 加实体（Lombok `@Data`）。
2. `mapper/XxxMapper.java` 加接口，**必须标 `@Mapper`**。
3. `resources/mapper/XxxMapper.xml` 写 SQL，`namespace` 与 Mapper 全限定名一致。
4. `service/XxxService.java` + `service/impl/XxxServiceImpl.java`（`@Service`）。
5. `controller/XxxController.java`（`@RestController` + `@RequestMapping`），返回值一律 `Result<T>`（**泛型不能省**），**只能用 `Result.success(...)` / `Result.error(ResultCode.XXX, ...)`**，禁止 `new Result<>()` 和裸数字。
5.1 **输入校验写在 Controller，不写在 Service**（项目贯穿原则）：判空/长度/白名单/旧密码比对都在 Controller 完成，Service 只按参数执行、用影响行数表达结果。可参考 `SensorController` 的 `@Positive` 与（将来的）`SysUserController` 的 `RoleEnum.isValid`、`passwordEncoder.matches`。
6. **参数校验**：路径/查询参数用 `@PathVariable @Positive`、`@RequestParam @NotNull` 等约束（已引入 `spring-boot-starter-validation`），**不要手写 if 判空**；请求体用 `@RequestBody @Valid` + DTO 字段约束。新增约束后无需改 `GlobalExceptionHandler`——`HandlerMethodValidationException` 已被统一转成 400。
7. 需要新的业务码时，先在 `common/enums/ResultCode` 加枚举项，再在代码里引用。
8. **写接口（新增/修改/删除）落地后，必须调用 `evictListCache()` + `evictHouseCache(houseId)`**，否则列表最长 60s、该棚最长 300s 才更新；读接口按 §2.9 加缓存，key 遵守命名规范。
9. 跨域按 §4.3 ① 已定的策略处理（新前端用代理时，无需再加 `@CrossOrigin`）。
10. 前端（新工程）统一调用约定：判 **`code === 200`** 而不是看 HTTP 状态；`/house/{id}` 查不到时 HTTP 仍是 200 但 `code=404`、`message="没有找到传感器数据"`，要按错误提示处理；`/list` 返回空数组才是「一条数据都没有」的正常结果。
