# Chronos 教育平台 Docker Compose 云服务器部署

## 1. 当前部署入口

- 公网访问：`http://101.37.189.25`
- 云服务器私网地址：`172.25.217.187`
- MinIO 控制台：`http://172.25.217.187:9001`，仅允许私网或 SSH 隧道访问
- 对公网默认只开放 `22/tcp`（运维来源 IP）和 `80/tcp`。若确需从本机直连
  PostgreSQL，可开放 `5432/tcp`，但安全组来源必须限定为管理员固定公网 IP，
  严禁配置为 `0.0.0.0/0`；Redis、Milvus、etcd 和 MinIO API 端口仍不得公网开放。

当前只有 IP，没有可信域名和 TLS 证书，因此这套配置用于服务器联调和数据迁移验证。正式对外开放前必须按第 7 节切换 HTTPS 和严格 `production` profile。

## 2. 服务器要求与当前限额

- 当前服务器：Alibaba Cloud Linux 3、4 核、8GB 内存、40GB ESSD。
- Compose 已按该规格设置 CPU/内存上限，并将 Java 堆限制为 1280MB、Milvus 限制为 2304MB。
- 该规格适合功能验收、演示和低并发初期运行；生产推荐 8 核、16GB 内存、100GB 以上 SSD。
- 40GB 系统盘不适合长期保留大量附件、知识库文件和数据库备份，建议尽快挂载独立数据盘。
- 已安装 Docker Engine 24+ 和 Docker Compose v2。
- 云安全组确认公网 80 可访问，9001 仅允许私网 `172.25.0.0/16` 或完全不开放。

当前各容器内存上限合计约 6.25GB，剩余内存留给 Alibaba Cloud Linux、Docker daemon 和构建过程。部署脚本会串行构建后端和前端镜像。

## 3. 在本机生成无源码部署包

服务器不编译 Java/Vue 源码。在开发机的项目根目录执行：

```bash
cd /Users/gaomingchao/git/Chronos
bash scripts/build-cloud-deploy-package.sh 20261102
```

脚本会在本机执行 Maven 与 npm 生产构建，然后生成：

```text
release/chronos-cloud-20261102.tar.gz
release/chronos-cloud-20261102.tar.gz.sha256
```

压缩包中只包含运行产物和部署配置：

```text
chronos-cloud-20261102/
├── docker-compose.yml
├── .env.docker.example
├── deploy/
│   ├── backend/
│   │   ├── Dockerfile
│   │   └── chronos-education.jar
│   └── frontend/
│       ├── Dockerfile
│       ├── default.conf
│       └── dist/
├── scripts/
├── database/
│   └── chronos-base-data.sql
└── docs/
```

前端固定请求同源 `/api`，公网 IP 和未来的 HTTPS 域名由 `.env` 与 Nginx 决定，更换入口时不需要重新编译前端。

上传和解压：

```bash
scp release/chronos-cloud-20261102.tar.gz \
  release/chronos-cloud-20261102.tar.gz.sha256 \
  root@101.37.189.25:/opt/

# 在服务器执行
cd /opt
sha256sum -c chronos-cloud-20261102.tar.gz.sha256
tar -xzf chronos-cloud-20261102.tar.gz
cd chronos-cloud-20261102
```

## 4. 创建部署密钥

```bash
cd /opt/chronos-cloud-20261102
cp .env.docker.example .env
chmod 600 .env

# 以下命令分别生成可粘贴到 .env 的随机值。
openssl rand -hex 24
openssl rand -hex 32
openssl rand -base64 32
```

编辑 `.env`，替换全部 `REPLACE_WITH_*`。其中：

- `POSTGRES_PASSWORD`、`CHRONOS_MINIO_SECRET_KEY` 使用独立随机值；
- `CHRONOS_JWT_SECRET` 至少 32 字符；
- `CHRONOS_ENCRYPTION_KEY` 必须使用 `openssl rand -base64 32` 的原始输出；
- 管理员初始密码至少 12 位，并同时包含大小写字母、数字和特殊字符；
- `.env` 禁止提交到 Git 或发送到聊天记录。

## 5. 一键启动

```bash
cd /opt/chronos-cloud-20261102
bash scripts/docker-deploy.sh
```

脚本依次执行产物完整性检查、Compose 配置校验、运行镜像组装、后台启动和 readiness 检查。服务器不下载 Maven/npm 依赖，也不接收项目源码；首次仍需要下载 Java、Nginx、PostgreSQL、Redis、MinIO 和 Milvus 基础镜像。

在 40GB 系统盘上，建议每次更新后检查磁盘，但不要删除 Compose 数据卷：

```bash
df -h
docker system df
# 只清理 7 天前未被使用的构建缓存，不会删除 PostgreSQL/MinIO 数据卷。
docker builder prune --filter until=168h
```

如果出现 `failed to fetch oauth token`、`registry-1.docker.io ... i/o timeout`，说明服务器到 Docker Hub 的网络不可用，并非项目编译失败。应先在云厂商控制台获取该账号对应的容器镜像加速地址，配置 Docker `registry-mirrors` 后重启 Docker，再重新运行部署脚本；不要从不可信的公共镜像站下载包含项目代码的镜像。

也可以手工执行：

```bash
docker compose --env-file .env config --quiet
docker compose --env-file .env build
docker compose --env-file .env up -d
docker compose --env-file .env ps
curl -fsS http://127.0.0.1/health
```

首次空库启动时，Flyway 自动创建结构，并使用 `.env` 中的 `CHRONOS_BOOTSTRAP_ADMIN_*` 创建首个管理员。该账号首次登录必须修改密码。

### 导入本地基础数据

首次部署并通过 readiness 后，执行：

```bash
bash scripts/import-cloud-base-data.sh
```

脚本会先备份云端数据库，再导入本地的 `admin`、25 个角色、87 个菜单、508 个权限、216 条字典及其关联，同时导入 14 套动态表单、87 个表单字段、14 套流程定义、51 个节点、41 条连线、33 条流程ACL以及 11 套当前已发布Flowable部署资源。

导入会保留云端 `CHRONOS_BOOTSTRAP_ADMIN_PASSWORD` 生成的强密码哈希，不会复制本地弱密码。本地已完成的 16 条表单/流程实例、历史任务、通知和Outbox不会迁移。目标库如果已存在非 `admin` 用户，或已产生任何流程/表单实例，导入会立即拒绝，不会覆盖已开始使用的云端数据。

## 6. 常用运维命令

```bash
# 查看状态和日志
docker compose --env-file .env ps
docker compose --env-file .env logs -f --tail=200 education-app
docker compose --env-file .env logs -f --tail=200 nginx

# 更新代码后重新构建应用，不删除数据卷
docker compose --env-file .env build education-app nginx
docker compose --env-file .env up -d education-app nginx

# 停止服务但保留所有数据
docker compose --env-file .env down

# 查看数据卷
docker volume ls | grep chronos-education
```

不要执行 `docker compose down -v`，该命令会删除 PostgreSQL、MinIO、Redis 和 Milvus 的持久数据。

若需要访问 MinIO 控制台但本机无法直连私网，可使用 SSH 隧道：

```bash
ssh -L 9001:172.25.217.187:9001 <服务器用户>@101.37.189.25
```

随后访问 `http://127.0.0.1:9001`。

### 节假日公告数据

后端随应用提供 2026、2027 年国务院公告中的放假和补班数据。「从公告数据导入」以及每日同步在这两个年度可离线运行。

需要维护其他年度时，可把同格式的 `<年份>.json` 放在部署目录的 `deploy/holidays/`，容器通过现有只读挂载读取。也可将年度 JSON 放在学校的 HTTPS 静态站点，并在 `.env` 配置 `CHRONOS_HOLIDAY_DATA_URL_TEMPLATE=https://calendar.school.example/holidays/{year}.json` 后重新创建后端容器。查找顺序为挂载文件、应用内置文件、在线地址。在线地址缺省时使用现有 GitHub Raw 数据源。

年度 JSON 使用 `year`、`papers`、`days`，其中 `papers` 的首项是中国政府网 HTTPS 公告原文，`days` 每项包含 `date`、`name`、`isOffDay`。学校在节假日维护界面保存的人工记录优先；补班日是否上课仍由学校确认。

## 7. 正式域名与 HTTPS

拿到学校域名并完成解析后，再执行正式切换：

1. 为门户域名和 MinIO 内部/对象存储域名配置可信 TLS 证书；
2. 将 `CHRONOS_PUBLIC_ORIGIN` 改成明确的 `https://域名`；
3. 将 `CHRONOS_MINIO_ENDPOINT` 改成后端容器可访问且证书可信的 HTTPS MinIO 地址；
4. 将 `CHRONOS_SPRING_PROFILES_ACTIVE=production`；
5. 将 `CHRONOS_PRODUCTION_ACK=PRODUCTION`；
6. 在 Nginx 中增加 443、证书、HTTP 到 HTTPS 跳转及 HSTS；
7. 重新执行 readiness、MinIO 上传下载、登录、工作流和移动端冒烟验证。

严格生产模式会主动拒绝 HTTP CORS、HTTP MinIO、弱密码、回环数据库地址、自动改表和本地文件存储。不要通过关闭门禁来伪造生产部署。

## 8. 迁移现有演示数据库

Compose 默认创建全新数据库。如需保留本机已经验收的数据，必须先从本机生成 PostgreSQL custom-format 备份，然后在云服务器的全新数据库中恢复。恢复前先停止 `education-app`，不要覆盖正在写入的数据库，也不要删除 Flyway 历史。

仓库已有安全备份和恢复脚本：

```text
Chronos/scripts/production-db-backup.sh
Chronos/scripts/production-db-restore-verify.sh
```

具体发布、恢复和回滚门禁见 `docs/production-release-runbook.md`。
