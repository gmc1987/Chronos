# Chronos 行业模板与可插拔模块

## 目标

Chronos 采用“公共平台能力 + 行业模板 + 行业领域模块 + 独立启动包”的产品结构。
公共模块中不再新增医院、学校等行业判断；行业差异通过
`IndustryTemplateProvider` 扩展契约提供。

## 当前模块

| 模块 | 作用 |
| --- | --- |
| `platform-industry` | 行业扩展契约、模板注册中心、激活配置、安装版本记录和公共上下文接口 |
| `industry-hospital-template` | 医疗品牌、医院组织类型、科室类型、医疗岗位类别及功能声明 |
| `industry-education-template` | 教育品牌、学校组织类型、院系类型、教育岗位类别及功能声明 |
| `industry-catering-template` | 餐饮供应链品牌、餐饮组织和岗位类别、功能声明 |
| `catering-tenancy` | 集团、成员、集团角色、经营组织和服务端租户校验 |
| `catering-app` | 餐饮独立启动包，复用公共 IAM、审计及行业注册能力 |
| `hospital-app` | 医院部署启动包，引用医院模板和 `hospital-oa` |
| `education-app` | 教育部署启动包，只引用教育模板和公共平台模块 |
| `education-class-scheduling` | 教育行业走班教学任务、教室资源、周课表与排课冲突校验 |

## 依赖规则

1. `platform-*` 不能依赖具体行业模板。
2. 行业模板依赖 `platform-industry`，实现 `IndustryTemplateProvider`。
3. 行域业务使用独立表和独立模块，不能向 IAM、流程、消息等公共表追加行业字段。
4. 启动包决定最终打包哪些行业模块；医院和教育部署不能相互引用业务模块。
5. 前端行业模块通过 `src/industries/<industry>` 导出品牌、选项和行业路由。

## 行业上下文接口

登录前可访问：

```text
GET /api/public/industry/context
```

Vite 本地代理会去掉 `/api` 前缀，因此后端同时接受
`/public/industry/context` 和 `/api/public/industry/context`。

接口返回当前行业编码、模板版本、品牌、组织类型、部门类型、岗位类别、功能及导航声明。
前端启动时优先读取服务端上下文，服务端不可用时使用
`VITE_CHRONOS_INDUSTRY` 指定的构建期模板。

## 启动方式

医院版本：

```bash
./mvnw -pl hospital-app -am spring-boot:run
```

教育版本：

```bash
./mvnw -pl education-app -am spring-boot:run
```

教育前端构建：

```bash
VITE_CHRONOS_INDUSTRY=EDUCATION npm run build
```

## 数据库

首次部署先执行：

```text
docs/sql/industry-template-platform-v1.sql
```

`sys_industry_template_installation` 只记录已安装版本和当前激活模板。
模板安装器不会覆盖用户已经调整的菜单、权限、流程、表单或门户配置。
未来模板升级需要提供带版本号、可审计、可重复执行的迁移器。

## 新增行业步骤

1. 新建 `industry-<code>-template` Maven 模块。
2. 实现 `IndustryTemplateProvider` 并声明唯一行业编码和模板版本。
3. 在 `src/industries/<code>` 增加前端行业描述和路由。
4. 新建独立部署启动包，只引用所需公共模块、行业模板和行业业务模块。
5. 为行业领域表提供独立数据库迁移。
6. 分别执行后端编译、前端行业构建和实际数据库启动验证。

## 下一阶段

### 餐饮供应链底座

第一阶段的底座由公共 IAM 与审计、餐饮行业模板、餐饮租户管理组成。平台账号登录名在同一餐饮部署内唯一；一个账号可加入多个集团，每个集团单独授权。集团是租户，门店、仓库和中央厨房是集团下的经营组织。当前角色包括集团管理员、采购、仓库、门店、只读。首版角色控制租户底座权限，采购、库存等业务模块接入时再定义各自的操作和经营组织权限。

平台管理员先通过工作台的「平台机构」建立 IAM 账号归属机构，再通过「平台账号」开通用户。集团建立时指定一个已有账号作为集团管理员；平台管理员可追加成员、指定或更换集团管理员。集团管理员可以调整本集团已有普通成员的角色和启用状态，并维护经营组织。平台管理员如需进入集团业务，也要拥有该集团的有效成员身份。

| 餐饮接口 | 访问条件 |
| --- | --- |
| `GET /catering/tenants` | 登录，普通账号只列出有效成员关系对应的集团 |
| `POST /catering/tenants` | 平台管理员，提交 `code`、`name`、`adminUsername` |
| `GET /catering/tenants/{tenant}/members` | 本集团管理员或平台管理员 |
| `POST /catering/tenants/{tenant}/members` | 平台管理员，提交已有 `username` 和集团 `role` |
| `PUT /catering/tenants/{tenant}/members/{userId}` | 本集团管理员可维护普通成员，平台管理员可维护集团管理员，提交 `role` 和 `enabled` |
| `GET /catering/tenants/{tenant}/units` | 该集团启用成员 |
| `POST /catering/tenants/{tenant}/units` | 该集团管理员，提交 `code`、`name` 和 `type` |

接口沿用平台 Bearer Token 和结果封装。查询支持 `keyword`、从 0 开始的 `page` 及最大 100 的 `size`。伪造其他集团的 ID 返回 403；集团内重复经营组织编码返回 409。业务模块使用 `CateringTenantAccess.requireMember` 在服务端判断成员资格，并用经过校验的租户 ID 限定业务数据。有关联的表应使用含租户 ID 的外键，避免误关联其他集团的资源。

餐饮后端使用**独立空 PostgreSQL 数据库**和独立 JWT、加密密钥。提供 `CHRONOS_CATERING_DB_URL`、`CHRONOS_CATERING_DB_USERNAME`、`CHRONOS_CATERING_DB_PASSWORD`、`CHRONOS_CATERING_JWT_SECRET`、`CHRONOS_CATERING_ENCRYPTION_KEY`，以及首次启动的 `CHRONOS_BOOTSTRAP_ADMIN_USERNAME`、`CHRONOS_BOOTSTRAP_ADMIN_PASSWORD`。默认业务端口为 8080，Redis 使用 DB 5。当前公共 IAM 表沿用 Hibernate 初始化；餐饮域表由专属 Flyway 路径管理。

```bash
cd Chronos
./mvnw -pl catering-app -am package -DskipTests
java -jar catering-app/target/catering-app-0.1.0-SNAPSHOT.jar
```

在 `Chronos-UI` 运行 `npm run dev:catering`。前端监听 5174，默认代理到餐饮后端 8080，登录后进入 `/catering`。后端使用自定义端口时可通过环境变量 `VITE_API_PROXY_TARGET` 覆盖代理地址。下一阶段按食材与供应商、需求与采购、入库与批次库存、配送与签收的顺序接入。

### 教育行业

教育模板已经增加 `education-class-scheduling` 走班排课模块，当前支持教学任务、
教室资源、周课表维护，以及教师、教学班、教室和容量冲突校验。
后续仍建议按 `education-academic`、`education-teaching`、`education-student`
继续拆分学年学期、专业班级、教师学生、课程、选课、考试和成绩功能。
