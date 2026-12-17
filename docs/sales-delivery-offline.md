# Chronos 销售与离线交付

## 运行环境

- 开发环境从 Eclipse 等 IDE 直接以类目录启动时，默认显示「销售与交付」。本地可先录入订单和部署配置，配置签发密钥后即可签发，打包由本地后端异步启动。
- JAR 和 Docker 常规启动默认使用 `standard` 模式。也可以显式设置 `CHRONOS_DELIVERY_MODE=standard`，开发环境同样会按该设置运行。
- 销售端配置 `CHRONOS_DELIVERY_MODE=issuer`，使用独立销售数据库。启用「销售与交付」菜单后，以平台管理员分配查看、录单、确认、签发、打包、下载、交付登记权限。
- 客户部署包配置 `customer` 模式，新实例初始化平台管理员与集团授权管理员，客户侧通过「交付授权管理」查看许可、创建学校和学校账号、委派已开通模块的管理或只读权限。
- 当前交付产品目录包含学期与校历、故障报修、现有资产与保养。现有资产与保养依赖故障报修。产品的显示名称、销售状态和排序可在「销售与交付 → 产品目录」维护。下架禁止新订单单独购买，历史订单、已签授权和产品依赖继续有效。新模块需先登记对应的接口、菜单、权限和后台任务。

## 订单与部署实例

首购订单确认后，在「查看交付」中点击「创建部署实例」，保存生产或测试环境的访问配置。系统生成该环境的实例编号并选中它，随后可签发当前订单授权。首购订单可以新增其他部署环境。增购订单沿用首购订单的部署实例，签发当前订单的授权后才能生成包含新增模块的部署包。
- 当前客户镜像为 Linux x86_64。本地构建使用 Bash、Python 3、Git、Java 25、Maven Wrapper、Node.js、npm 和支持 `--platform` 的 Docker。Git 用于列出本地源文件。

## 签发端配置

使用独立服务账号持有私钥，文件权限仅对服务账号开放。客户包从可信公钥目录复制公开密钥。在构建主机上，私钥和可信公钥使用不同目录。

```bash
umask 077
openssl genpkey -algorithm ED25519 -out issuer-key.pem
openssl pkey -in issuer-key.pem -pubout -out chronos-release.pem
```

签发端配置 `CHRONOS_DELIVERY_SIGNING_KEY` 指向私钥，默认密钥编号为 `chronos-release`。更换密钥时，为新密钥分配新编号，可信公钥目录保留既有公钥供客户验证旧版本。向客户交付可信公钥目录时应核对发行方指纹或通过经过验证的渠道交付。

在 Eclipse 的后端启动配置中设置 `CHRONOS_DELIVERY_SIGNING_KEY` 和 `CHRONOS_DELIVERY_SIGNING_KEY_ID`。若私钥旁有 `trusted-keys` 目录，打包默认从这里取公钥。也可设置 `CHRONOS_DELIVERY_PUBLIC_KEYS` 指定其他目录。签发完成后即可提交打包任务。

## 本地打包

1. 保持本地后端和 Docker Desktop 运行。后端从 Chronos 项目目录或其子目录启动时会自动找到仓库，也可以在 Eclipse 设置 `CHRONOS_DELIVERY_SOURCE` 为项目根目录。若 Eclipse 找不到构建工具，在启动环境的 `PATH` 中加入工具目录。可设置 `CHRONOS_DELIVERY_PYTHON` 和 `CHRONOS_DELIVERY_DOCKER` 指定可执行文件。
2. 保存客户部署配置并签发授权，再点击「生成部署包」。填写的版本只标记交付包。后端异步启动 `scripts/build-local-delivery-package.sh`，从本机工作区复制当前前后端源码和部署模板后构建。未提交的源码改动和未被 Git 忽略的新建源码文件会进入快照。IDE 文件、本地环境文件、私钥、数据库数据和缓存不进入快照。
3. 脚本生成前后端 Linux AMD64 镜像，使用本机已有的依赖镜像，缺少常规依赖时由 Docker 拉取。构建机需事先准备 `chronos/minio:RELEASE.2025-10-15T17-29-55Z`，可通过 `scripts/build-minio-offline-image.sh` 生成。构建得到的包包含所有镜像、客户 Compose 和 Nginx 配置、授权、公钥、校验文件和安装脚本。
4. 「查看交付 → 打包任务」每 4 秒刷新当前进度，完成后可以下载部署包和校验文件。后端日志显示阶段和任务日志路径，详细输出位于产物目录的 `<任务编号>-<执行尝试编号>.log`。默认产物目录为后端启动工作目录下的 `data/delivery`，可用 `CHRONOS_DELIVERY_ARTIFACT_DIR` 指定其他目录。

同一个部署包版本可重新构建。每次成功构建都保留独立的包编号、镜像标签和 SHA256，已生成的包仍可下载。包内 `images.json` 记录源码快照 SHA256 和镜像摘要，便于回查交付内容。正在排队或执行时重复点击会返回同一任务。

## 客户安装与升级

1. 通过可信交付渠道保存部署包和对应的 SHA256 文件，先验证外层压缩包校验值。
2. 解压，在 Linux AMD64 服务器上进入 `chronos-delivery`，运行 `./install.sh`。直连 HTTPS 需将证书和私钥放在 `tls/fullchain.pem` 和 `tls/privkey.pem`。若由网关终止 HTTPS，安装后端口绑定回环地址，网关应能从本机转发。
3. 首次运行在服务器侧生成权限为 600 的 `secrets.env`。平台管理员和集团管理员分别使用各自的初始凭据登录，首次登录需要更改密码。
4. 增购或换址时在已有实例上生成新包。将新包解压到原部署目录，保留 `secrets.env`、已有 TLS 文件和 Docker 数据卷，再次运行安装脚本。安装脚本验证当前生效授权与包内授权版本一致后才显示完成。
5. 在销售后台登记已交付、已安装或安装失败。客户服务器不发送授权状态。

## HTTP 契约

接口沿用 Chronos 的 `ResultData` 响应结构，文件下载返回附件。

| 方法与资源 | 业务要求 |
|---|---|
| `GET /admin/sales-delivery/catalog` | 已登记可交付模块与依赖 |
| `PUT /admin/sales-delivery/catalog/{code}` | 维护已登记模块的名称、上下架状态和排序 |
| `GET/POST /admin/sales-delivery/orders` | 分页搜索及录单 |
| `POST /admin/sales-delivery/orders/{id}/confirm` | 成交确认，可重复提交 |
| `POST /admin/sales-delivery/orders/{id}/deployments` | 建档或通过 deploymentId 更新配置，配置版本递增 |
| `POST /admin/sales-delivery/deployments/{id}/licenses?orderId=…` | 指定订单签发，同实例同订单复用授权版本 |
| `POST /admin/sales-delivery/deployments/{id}/packages` | 接收配置及授权版本，后台异步调用本地构建脚本，失败任务可重试 |
| `GET /admin/sales-delivery/packages/{id}/download` | 下载已完成归档，checksum 参数可下载校验文件 |
| `POST /admin/sales-delivery/packages/{id}/events` | 手工登记交付和安装结果 |
| `GET /delivery/status` | 客户模式、当前许可及模块 |
| `POST /delivery/schools`、`POST /delivery/accounts`、`PUT /delivery/accounts/grants` | 已验证客户环境的学校、账号和受控委派 |

授权文件验签和实例 ID 校验均在客户本地执行。服务器完全控制者能够更换应用、数据卷和可信公钥目录，应用权限依赖双方约定的运维权限分工。

## 本地验收记录

- 浏览器使用无同名 Git 标签的部署包版本 `1.0-local-browser` 连续生成两份包。构建中重复点击复用任务编号，完成后按相同版本重新生成独立的包，首包仍可下载。
- Chromium 在销售后台实际录入并确认买断订单，初始化客户配置，签发第 1 版授权，提交部署包任务，下载校验文件并登记交付。
- 订单 `45df6702-fc23-4087-8ac0-c26562cfc100`，实例 `424d1324-3533-452d-bb6c-41c4bcba8033`。增购和改址后包 `2b46a7c3-2d0c-4200-b4d5-98333ca8b3f5` 与首包镜像摘要一致。
- 用网络关闭的 Linux AMD64 安装工具容器执行生成的增购包脚本，通过 Docker 离线导入镜像。客户 Compose 使用 `--no-build --pull never`，应用仅连接内部依赖网络。安装后授权版本为 2，原学校及学校账号仍在，新地址可用。
- 集团管理员创建学校和账号并在浏览器委派校历查看权限，学校账号可查询本校，跨校查询返回 403。升级后新增的报修查询可用，未购学生管理、未购资产与保养授权及全局角色管理返回 403。平台管理员直接调用未购学生接口同样被拒绝。
- 非兼容版本任务记录明确失败原因，浏览器重试后以原任务编号重新排队。签名定向测试覆盖篡改载荷和部署实例不符，前端构建通过。
- 未修改最终首购包 `8a125e41-6011-404b-85ab-0fccd096081e` 的内容，校验 SHA256 后执行安装脚本。空库迁移到 V20270208，Docker 各服务健康，平台与集团管理员按首次登录流程改密，单校账号只取得本校数据范围。
- 最终首购包在销售后台手工登记为已交付、已安装。无缓存构建任务 `55536d43-2a0a-4eb7-a8f3-cd88a0b241bb` 从隔离 Git 发布标签完成 Maven、Vite、AMD64 镜像构建和部署包生成。
- 网关 TLS 和 Nginx 直接终止 TLS 两种配置通过 `nginx -t`。从浏览器访问到离线安装的业务验收使用 HTTP。
