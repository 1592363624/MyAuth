# MyAuth 部署配置说明（CI/CD + Secrets 管理）

> 本文档记录 MyAuth 项目的自动化部署流程、配置文件覆盖逻辑、需要特别注意的事项，
> 以及 GitHub Secrets 的详细配置清单。
>
> 适用代码仓库：MyAuth（后端 `myauth/` + 前端 `myauth-web/`）
> 目标环境：Windows 服务器 + 宝塔面板

---

## 一、核心设计原则

1. **真实生产配置绝不进 Git 仓库**
   - 本地开发配置可能含敏感数据（数据库密码、邮箱授权码、API 密钥等），因此不入库。
   - 仓库只提交 `.example` 模板文件，供参考格式。
   - 真实生产配置通过 **整文件 GitHub Secrets** 在 CI 运行时直接写出到服务器。

2. **配置外置、不硬编码**
   - 所有服务器地址、路径、账号密码、API 地址、密钥等可变项，全部通过 Secrets 注入。
   - 业务代码中不写死任何生产环境相关常量。

3. **服务器现有配置优先、CI 可覆盖**
   - 后端：Spring Boot 优先读取 jar 同目录的 `config/application.yml`（外部配置优先级高于 jar 内）。
   - CI 会通过整文件 Secret 直接写出/覆盖该文件；若未配置对应 Secret，则保留服务器现有文件。

---

## 二、CI 工作流（GitHub Actions）

工作流文件：`.github/workflows/deploy-to-bt-win.yml`

### 触发条件
- 推送到 `master` 分支时自动触发。
- 也可在 Actions 页面手动触发（`workflow_dispatch`），方便首次验证或失败重试。

### 执行步骤概览

| 步骤 | 动作 | 关键说明 |
| --- | --- | --- |
| 1 | 检出代码 | `actions/checkout@v4` |
| 2 | 配置 JDK 17 | 与 `pom.xml` 中 `java.version` 一致 |
| 3 | Maven 构建后端 | `mvn -B package -DskipTests`；防御性删除可能存在的真实 `config/application.yml`，避免误打入 jar |
| 4 | jar 重命名 | 统一命名为 `myauth.jar`，避免版本号变化导致重启脚本失效 |
| 5 | 配置 Node.js 18 | 使用 yarn（锁定 `yarn.lock`） |
| 6 | 前端构建 | 用 `FRONTEND_CONFIG_JSON` 整文件 Secret 写出 `public/serverConfig.json` 后 `yarn build` |
| 7 | SCP 上传后端 jar | 上传到 `BACKEND_REMOTE_DIR` |
| 8 | SCP 上传前端 dist | 直接覆盖同名文件到 `FRONTEND_REMOTE_DIR`（**不清空**目标目录，避免误删其他文件） |
| 9 | SSH 重启后端 | PowerShell 脚本：写配置 → 备份 → 停旧进程 → 启新 jar → 端口探活 → 失败回滚 |

### 部署后会"覆盖"哪些文件（重点）

> ⚠️ 以下内容由 CI 在每次部署时**主动覆盖**，请务必保证 Secrets 中的内容 = 服务器上当前可用的正确配置。

1. **前端 `serverConfig.json`**
   - 覆盖位置：`myauth-web/public/serverConfig.json`（构建产物内）。
   - 数据来源：Secret `FRONTEND_CONFIG_JSON` 的**完整文件内容**。
   - 行为：只要配置了 `FRONTEND_CONFIG_JSON`，就会用其内容**整文件覆盖**写出，再执行 `yarn build`。

2. **后端 `config/application.yml`**
   - 覆盖位置：服务器 `BACKEND_REMOTE_DIR/config/application.yml`，例如 `C:\wwwroot\myauth\config\application.yml`。
   - 数据来源：Secret `BACKEND_CONFIG_YML` 的**完整文件内容**。
   - 行为：只要配置了 `BACKEND_CONFIG_YML`，就会用其内容**整文件覆盖**写出（UTF-8 BOM 编码，Spring 读取必需）。
   - 该路径是 Spring Boot 标准外部 config 子目录，优先级高于 jar 内部配置，且后续重传 jar **不会**覆盖它。

3. **后端 jar 文件**
   - 覆盖位置：服务器 `BACKEND_REMOTE_DIR/myauth.jar`。
   - 行为：SCP `overwrite: true` 直接覆盖；部署前会自动备份为 `myauth.jar.bak`，供失败回滚。

4. **前端静态文件（dist 全部）**
   - 覆盖位置：服务器 `FRONTEND_REMOTE_DIR/` 下的同名文件。
   - 行为：SCP `overwrite: true` 直接覆盖同名文件，**不清空**目标目录，避免误删目标目录下其他文件（如手动放置的静态资源）；不再生成的前端旧文件残留不影响运行（Nginx 不会主动引用已不存在的入口）。

---

## 三、后端重启脚本的健壮性保障

SSH 步骤（步骤 9）的 PowerShell 脚本保证"更新后项目不会雪崩"：

1. 启动新 jar 前，先备份旧 jar 为 `myauth.jar.bak`。
2. 用 WMI 精准匹配命令行包含 `myauth.jar` 的 java 进程并停止。
3. 启动后轮询 6401 端口（最多约 90 秒）确认存活。
4. 若新 jar 启动失败（端口不通），自动回滚到 `myauth.jar.bak` 并重启旧版本。
5. 兜底：新旧都起不来时抛出错误，由 Actions 标记失败便于人工介入，但此时旧版本已在运行。

> 监听端口固定为 **6401**，对应宝塔 Java 项目执行命令中的 `--server.port=6401`。
> 如需修改，请同时修改工作流脚本中的 `$listenPort` 与宝塔面板中的执行命令。

---

## 四、生产环境关键路径（请核对与你服务器一致）

| 项目 | 路径/值 | 来源 |
| --- | --- | --- |
| 后端 jar 目录 | `C:/wwwroot/myauth` | Secret `BACKEND_REMOTE_DIR` |
| 运行 jar 名 | `myauth.jar` | 工作流 `env.BACKEND_JAR_NAME` |
| 后端外部配置 | `C:/wwwroot/myauth/config/application.yml` | Secret `BACKEND_CONFIG_YML` 写出 |
| 前端网站根目录 | `C:/wwwroot/my.52shell.ltd` | Secret `FRONTEND_REMOTE_DIR` |
| 后端监听端口 | `6401` | 宝塔执行命令 `--server.port=6401` |
| Nginx 反向代理 | `/myauth/` → `http://127.0.0.1:6401/myauth/` | 服务器 Nginx 配置 |

---

## 五、GitHub Secrets 配置清单

> 配置入口：仓库 `Settings → Secrets and variables → Actions → New repository secret`
> 单条 Secret 大小上限为 **64 KB**，整文件配置方案完全够用。

### 必填 Secrets（共 8 个）

| Secret 名称 | 类型 | 内容 / 用途 | 写入位置 |
| --- | --- | --- | --- |
| `BACKEND_CONFIG_YML` | 整文件 | 后端生产 `application.yml` **完整内容**（含 DB、Redis、邮件、genKey 等）。部署时**覆盖**写出到服务器 `config/application.yml` | 服务器外部配置 |
| `FRONTEND_CONFIG_JSON` | 整文件 | 前端生产 `serverConfig.json` **完整内容**（含 API 根地址、备案号等）。部署时**覆盖**写出后再 build | 前端构建产物 |
| `BACKEND_REMOTE_DIR` | 路径 | 后端 jar 在服务器上的目录，如 `C:/wwwroot/myauth/` | SCP 目标 / 脚本变量 |
| `FRONTEND_REMOTE_DIR` | 路径 | 前端网站根目录，如 `C:/wwwroot/my.52shell.ltd/` | SCP 目标 |
| `WIN_HOST` | 连接 | 服务器 SSH 主机名或 IP，如 `52shell.ltd` | SSH/SCP |
| `WIN_PORT` | 连接 | SSH 端口，默认 `22` | SSH/SCP |
| `WIN_USER` | 连接 | SSH 登录用户名，如 `Administrator` | SSH/SCP |
| `WIN_SSH_KEY` | 密钥 | 本地私钥内容（无口令 ed25519 等），用于密钥登录 | SSH/SCP |

> ⚠️ 历史方案中曾使用 `FRONTEND_API_URL` 等拆散变量，当前工作流已弃用，**请勿再配置该 Secret**，避免混淆。

### Secrets 填写注意事项

1. **整文件类 Secret（`BACKEND_CONFIG_YML` / `FRONTEND_CONFIG_JSON`）**
   - 直接粘贴文件的**全部内容**，不要加引号、不要转义。
   - YAML 中若含特殊字符（如 `【】`、冒号、井号），建议给对应值加双引号，例如 `nickname: "【小爱同学】网络授权中心"`，避免 YAML 解析歧义。
   - 该内容是"始终覆盖"策略：**修改生产配置 = 更新对应 Secret**，而不是改服务器文件（改了也会被下次部署覆盖）。

2. **YAML 缩进**：`BACKEND_CONFIG_YML` 必须保持正确的 YAML 缩进（2 空格），否则 Spring 启动会失败。

3. **路径分隔符**：Windows 路径在 Secret 中用正斜杠或反斜杠均可（如 `C:/wwwroot/myauth/`），SCP 兼容。

4. **SSH 私钥权限**：服务器 Windows OpenSSH 对 `Administrator` 用户从
   `C:\ProgramData\ssh\administrators_authorized_keys` 读取公钥，文件权限须仅 `Administrators` / `SYSTEM`。

---

## 六、需要特别注意的事项（Checklist）

- [ ] **Secret 内容必须等于服务器当前可用配置**。因为 CI 是"始终覆盖"，若 Secret 内容过期（如改了数据库密码却没更新 Secret），部署后配置会回退到旧 Secret 值。
- [ ] **邮箱授权码类敏感信息只存在于 Secret**，不要写进仓库任何文件（包括模板）。
- [ ] 修改 `BACKEND_CONFIG_YML` 后，建议本地用 `yaml` 校验工具确认格式合法，避免 CI 写出非法 YAML 导致 Spring 启动失败、触发回滚。
- [ ] 监听端口 `6401` 与宝塔执行命令必须保持一致，改一处要同步改另一处。
- [ ] 若仓库为**公开仓库**，历史提交中可能残留过真实配置文件，需用 `git filter-repo` 或 BFG 重写历史清理。
- [ ] 模板文件 `config/application.example.yml`、`serverConfig.example.json` 仅作格式参考，不含真实值，可安全入库。
- [ ] 首次部署前，确保服务器上 `BACKEND_REMOTE_DIR` 与 `FRONTEND_REMOTE_DIR` 目录已创建且具备写入权限。
- [ ] 部署失败不要慌：脚本会自动回滚到 `myauth.jar.bak`，旧版本仍在运行；查看 Actions 日志定位问题后重试。

---

## 七、版本安装包上传、下载统计与登录验证下发

后台「应用与用户 → 软件管理 / 版本管理」支持为每个版本上传安装包（上传 / 替换 / 删除 / 复制链接）；安装包下载统一走后端下载接口（流式输出、支持 Range 断点续传、自动计数），并可**按软件**配置是否需终端用户登录才能下载。

### 1. 下载模式（应用与用户 → 软件管理 → 编辑 → 下载验证）

| downloadAuth | 行为 |
| --- | --- |
| 0 = 公开下载 | 任何人拿到安装包链接即可下载，下载会计数 |
| 1 = 需登录下载 | 裸链接返回 401；必须通过公开下载页用该软件账号（密码或卡密）登录换取短期票据，或由已登录客户端调用 `/soft/getDownloadUrl` 获取带票据的临时链接 |

- 公开下载页：`https://你的域名/#/Soft/download`（可按软件选择后查看版本列表并下载；带 `?skey=xxx` 可预选软件）；
- 票据默认有效期 3600 秒（后台「系统设置 → 基础配置 → 系统参数 → 安装包下载设置 → 票据有效期」），绑定软件 + 账号，过期需重新登录/申请；
- 下载统计：版本列表显示「下载次数 / 独立 IP 数」，悬停可见最近下载时间；统计来自 `ma_version_download_log` 明细表聚合；仅从 0 字节开始的 GET 计一次，Range 续传不重复计数；
- 客户端更新接口 `/soft/checkUpdate`、`/soft/getNewVersion` 返回 `fileName`、`fileSize`、`fileSha256`、`needLogin`、`downloadUrl`（需登录软件为空）、`downloadPageUrl`；
- 新增 SDK 接口 `POST /soft/getDownloadUrl`（需用户已登录，`data.ver` 可选）：返回有安装包的最新启用版本（或指定版本）的 `downloadUrl`，需登录软件自动附带 ticket。

### 2. 运行配置（后台「系统设置 → 基础配置 → 系统参数 → 安装包下载设置」，不改 GitHub Secret）

非密钥配置已全部从 yml 移入 `ma_config`，在后台「系统设置 → 基础配置 → 系统参数」页面修改，保存即生效（无需改 `BACKEND_CONFIG_YML`、无需重新部署）：

| 设置项 | 字段 | 默认值 | 生产建议 |
| --- | --- | --- | --- |
| 存储目录 | `dl_dir` | `./files`（相对 Java 进程工作目录） | `C:/wwwroot/myauth/files`（jar 外部目录，CI 不覆盖；修改后历史文件需手动迁移） |
| 下载接口前缀 | `dl_url_prefix` | `/myauth/dl/file/` | `https://my.52shell.ltd/myauth/dl/file/`（SDK 直接使用） |
| 下载页地址前缀 | `dl_page_base` | `/` | `https://my.52shell.ltd/` |
| 票据有效期(秒) | `dl_ticket_ttl` | `3600` | 按需调整 |

- 上传大小限制（`spring.servlet.multipart` 1024MB）已内置 jar，无需改 Secret；仅在需要覆盖时写外部配置。
- GitHub Secret `BACKEND_CONFIG_YML` 只保留真正的密钥/环境配置（DB、Redis、邮件、genKey、`profiles.active: prod` 等），新增功能不再需要改它。

### 3. Nginx 配置

下载已改为走已有 `/myauth/` 反向代理，**不再需要 `/download/` 静态目录**（如之前按旧方案加过可删除）。只需保证上传/下载大文件不被拦截：

```nginx
client_max_body_size 1024m;
proxy_read_timeout 600s;
proxy_send_timeout 600s;
# 可选：流式下载不落 Nginx 临时缓冲，降低磁盘 IO
proxy_buffering off;
```

### 4. 数据库

- 服务启动会自动创建 `ma_version_file`、`ma_version_download_log`，自动为 `ma_soft` 补充 `download_auth` 列，并为 `ma_config` 补充 `dl_dir / dl_url_prefix / dl_page_base / dl_ticket_ttl` 列（均幂等）；
- 若数据库账号无 DDL 权限，手动执行 `myauth/src/main/resources/db/version_file_migration.sql`。

### 5. 注意

- 上传文件保存在「系统设置 → 基础配置 → 系统参数 → 存储目录」（`dl_dir`），不在 CI 覆盖范围内（流水线只覆盖 jar、`config/application.yml`、`dist`），重新部署不会丢失安装包；
- 磁盘文件名为 `版本号-随机8位.扩展名`，下载响应使用原始文件名（`Content-Disposition`）；
- 上传与删除需管理员登录态（请求头 `token`）；公开下载页与下载接口为公开路径，不经过管理员鉴权拦截器；
- 删除安装包/版本/软件时，会同步清理磁盘文件与下载日志。

---

## 八、本地开发与生产的关系

- 本地开发：`myauth-web` 的 `main.js` 在开发环境使用 `.env` 的本地地址，生产环境才读取 `serverConfig.json`。
- 本地真实配置文件（`config/application.yml`、`serverConfig.json`）已被 `.gitignore` 忽略，**不会入库、不会泄露**。
- 仓库中仅保留 `.example` 模板，供团队成员了解配置格式。
- 生产配置的唯一权威来源 = GitHub Secrets，服务器上的 `config/application.yml` 只是 Secrets 的"落地副本"，每次部署刷新。


---

## 九、配置云模块（轻量对象存储 / 配置同步）

新增独立于「版本安装包下载」的轻量文件模块，供登录用户上传配置文件或小文件、跨设备同步、在授权范围内共享。
后端包：`myauth/src/main/java/cn/daenx/myauth/cloud/`；前端页面：`myauth-web/src/views/Cloud/ConfigCenter.vue`、`myauth-web/src/views/SystemManage/CloudAudit/List.vue`。

### 1. 模块边界

| 维度 | 配置云 | 版本安装包下载（既有功能） |
| --- | --- | --- |
| 使用对象 | 登录的软件用户（`skey + user`） | 终端用户/公开访客 |
| 文件用途 | 配置文件、小文件、资料同步 | 软件安装包 |
| 存储目录 | `ma_config.cloud_dir`，默认 `./cloudfiles` | `ma_config.dl_dir`，默认 `./files` |
| 鉴权 | `/cloud/**` 独立拦截器 + token | `/dl/**` 公开 / 下载票据 |
| 审核 | 上传、下载均可独立开关 | 无 |
| 数据表 | `ma_cloud_*`（6 张） | `ma_version_*` |

不修改既有 `ma_soft` / `ma_user` 账号体系；配置云身份始终落到 `(softId, user)` 二元组，不引入第二套账号。
配置云不暴露磁盘路径，所有下载必须经后端接口，才能执行鉴权、限流、计数与审核。

### 2. 核心功能

1. 上传：`POST /cloud/upload`（multipart），落盘到 jar 外部目录，计算 SHA-256，记录元数据。
2. 同步：登录用户在其他电脑登录后 `GET /cloud/files` 拉取自己的文件列表，按需下载。
3. 共享空间：创建空间（资料入口），按用户授权；权限位 `1=下载`、`2=上传`、`3=两者`。
4. 分享链接：`POST /cloud/shares` 生成带过期时间与最大下载次数的链接；可停用、查看下载次数。
5. 下载：免审核时直接签发短期票据；需审核时先提交申请，管理员通过后签发票据。
6. 流式下载：支持 Range 断点续传、`Content-Disposition` 原始文件名、按实际传输字节计数。
7. 管理端：`/web/cloud/overview`、`/web/cloud/audits`、`/web/cloud/audit`、`/web/cloud/files`。
8. 运行配置全部在后台「系统设置 → 基础配置 → 系统参数 → 配置云」维护，保存即生效，不改 GitHub Secret。

### 3. 权限规则

| 操作 | 规则 |
| --- | --- |
| 登录 | `/cloud/login` 校验 `skey + 账号 + 密码/卡密`；软件停用/维护、账号禁用、授权过期、账号封禁均拒绝 |
| token | 支持两类：① `/cloud/login` 签发的 `cs_` 会话 token（Redis，带 TTL）；② 客户端 `/soft/login` 返回的加密 token（需仍在 Redis 在线状态且未过期）。两类都按 `(softId, user)` 归一化 |
| 个人文件 | 仅上传者本人可见/下载/删除；他人无隐式权限 |
| 共享空间 | 创建者拥有全部权限；其他用户仅按授权位操作，过期授权自动失效 |
| 分享链接 | 链接即凭证，无需登录；受有效期、最大下载次数、下载审核状态与流量限制约束 |
| 审核中文件 | 仅上传者本人可见；他人下载与分享链接均被拒绝，审核通过后放行 |
| 管理员操作 | `/web/cloud/**` 走既有 `@AdminLogin`（超级管理员角色）鉴权 |
| 越权防护 | 所有文件/空间/分享查询均带 `from_soft_id` 条件；下载时二次校验文件状态、审核状态与票据有效期 |

访问频率按「用户 + IP」双维度每小时计数，任一超限返回 429；下载流量按用户按自然日累计，达到上限后只传输剩余额度，后续请求返回 429。

### 4. 审核流程

1. **上传审核**（`cloud_upload_audit=1`）：上传成功写入 `audit_status=1`；仅上传者可见。管理员在「日志与审计 → 内容审核 → 配置云审核 → 上传审核」通过（`2`）或拒绝（`3`）；拒绝时同步停用该文件的分享链接。
2. **下载审核**（`cloud_download_audit=1`）：用户点击下载生成 `ma_cloud_download_request(status=1)`；管理员通过后写入短期票据（TTL 由 `cloud_ticket_ttl` 控制），用户在「下载申请」页看到可用链接；拒绝后不签发票据。新建分享链接同样进入待审（`ma_cloud_share.status=2`），在「下载审核」列表中按「类型=share」通过后链接才生效。
3. 两个开关相互独立：可只审上传、只审下载、都审或都不审；切换开关后立即按新规则执行，历史待审记录仍需管理员处理。
4. 每次审核写 `ma_cloud_access_log`，包含操作人、对象、结论与备注。

### 5. 异常处理

- 鉴权失败返回 401（未登录/token 失效）、403（禁用/过期/封禁/无权限），响应体统一为 `Result` 结构。
- 限流/配额/流量超限返回 429，并给出明确提示；上传超过单文件上限、配额不足返回明确错误。
- 文件记录写入失败时删除已落盘的临时文件，避免出现孤儿文件；下载中断按实际传输字节计数。
- 数据库无 DDL 权限时启动不阻塞，只记录告警日志；按 `myauth/src/main/resources/db/cloud_storage_migration.sql` 手工迁移。
- Redis 故障时限流计数放行并告警，避免影响主流程；会话 token 依赖 Redis，失效后重新登录。
- 路径穿越文件名被拒绝；磁盘文件名使用 UUID，不使用用户提交的文件名拼接路径。

### 6. 验收要点

1. 未登录调用 `/cloud/files`、`/cloud/upload` 返回 401；过期/伪造 token 返回 401。
2. 账号 A 无法列出、下载、删除账号 B 的个人文件；越权访问返回 403。
3. 用户 A 给 B 授予「仅下载」后，B 能看到并下载共享空间文件，但上传被拒绝；撤销授权后立即失效。
4. 开启上传审核后，新文件对所有非上传者不可见/不可下载；管理员拒绝后分享链接失效。
5. 开启下载审核后，未审核的下载申请没有下载链接；通过后链接在 `cloud_ticket_ttl` 内可用，过期返回 401。
6. 分享链接达到最大下载次数或过期后返回 429/403；停用后立即失效。
7. 上传超过 `cloud_max_file_size_mb` 被拒绝；用户累计文件超过 `cloud_user_quota_mb` 被拒绝。
8. 每小时请求次数超过 `cloud_rate_limit_hour` 返回 429；当日流量超过 `cloud_daily_traffic_mb` 后无法继续下载。
9. 下载支持 Range 分段；`ma_cloud_access_log` 中 `download` 记录的字节数与响应实际传输量一致。
10. 后台修改审核/限额配置保存后立即生效，无需改 GitHub Secret、无需重启。
11. 删除软件/清理数据时需同时处理 `ma_cloud_*` 表与 `cloud_dir` 下对应文件（当前版本文件 API 删除只标记元数据，物理清理由管理员执行）。
12. 新部署执行迁移脚本后，超级管理员菜单出现「日志与审计 → 内容审核 → 配置云审核」；老库由启动程序自动幂等补列补菜单。

### 7. 主要接口速查

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/cloud/login` | 账号登录，返回会话 token |
| POST | `/cloud/upload` | 上传文件（multipart，字段 `file`/`spaceId`/`description`，可选 `public`/`category`/`title`/`meta`） |
| GET | `/cloud/files` | 我的文件 + 已授权空间文件 |
| GET | `/cloud/public/files` | 公开文件列表（同软件内可见，支持 `category`/`keyword`/`limit`） |
| GET | `/cloud/public/file/{id}` | 公开文件详情 |
| GET | `/cloud/files/{id}/content` | 登录用户直接读取文件内容（公开文件/本人文件/授权空间文件，支持 Range） |
| GET/POST | `/cloud/spaces` | 共享空间列表 / 创建 |
| POST/GET/DELETE | `/cloud/grants` | 空间授权 |
| POST/GET | `/cloud/shares` | 创建 / 查看分享链接 |
| POST | `/cloud/downloadTicket` | 申请下载（免审直接给链接） |
| GET | `/cloud/downloadRequests` | 查看下载审核进度 |
| GET | `/cloud/s/{token}` | 分享直链下载（公开） |
| GET | `/cloud/dl/{ticket}` | 票据下载（公开） |
| GET/POST | `/web/cloud/audits`、`/web/cloud/audit` | 管理员审核 |

公开入口：`{站点根}/#/Cloud/config?skey=xxx`。

### 8. 公开共享文件（社区资源底座）

`ma_cloud_file` 新增 `category`（分类）、`is_public`（公开标记）、`title`（展示标题）、`meta_json`（扩展元数据，上限 128KB），启动时由 `CloudSchemaService` 幂等补列补索引；无 DDL 权限时按 `db/cloud_storage_migration.sql` 手工迁移。字段未就绪时鉴权拦截器会对配置云接口返回明确的迁移提示，而不是通用 500。

- 上传带 `public=1` 时固定存于个人空间，可附带 `category`/`title`/`meta`（JSON 字符串）；仍受上传审核开关约束，待审/拒绝文件不会出现在公开列表。
- 公开列表/详情仅返回同 `from_soft_id`（同软件）内 `status=1`、`is_public=1` 且 `audit_status IN (0,2)` 的文件，包含 `meta` 原文；`canDownload` 对公开文件为 true。
- 文件内容下载走 `GET /cloud/files/{id}/content`（需 token 头，支持 Range、流量统计与审计日志）。
- 典型用法：`palworld-server-tool` 的管理端「BOSS 模板工坊」（服务器活动运营 → 模板工坊）把模板 JSON 作为 `category=boss_template`、展示图片作为 `category=boss_template_image` 公开上传，`meta_json` 存放标题/介绍/作者/难度/标签/图片引用，实现跨服务器实例的模板共享。

---

## 十、用户画像与软件统计扩展

后台「数据看板」在原有统计基础上新增 KPI 卡片、每软件明细、用户画像分页与增长趋势。

### 1. 统计口径

| 指标 | 来源 | 说明 |
| --- | --- | --- |
| 点数余额 | `ma_user.point` | 用户当前点数 |
| 累计获得/消耗点数 | `ma_plog.point` | 正数变动之和 / 负数变动绝对值之和；卡密使用、事件、管理员调整点数均写流水 |
| 授权状态 | `ma_user.auth_time` | `-1`=永久；大于当前时间=有效；小于当前时间=已过期 |
| 在线时长 | `ma_user_login_session` | 登录建会话，心跳按间隔累加，主动离线补齐最后一段；未离线会话按 `last_active_time` 估算尾部（上限 1 小时） |
| 登录日期/次数 | `ma_user_login_session` | 按 `login_time` 统计，登录天数按自然日去重 |
| 当前在线 | Redis `user:{softId}:*` | 沿用原有口径，非会话表推算 |

### 2. 新增数据表

- `ma_user_login_session`：登录会话、心跳累计在线秒数、IP/设备/版本。
- `ma_user_daily_stat`：按天聚合登录次数与在线秒数。

两表由 `UserStatSchemaService` 启动时幂等创建；无 DDL 权限时手动执行 `myauth/src/main/resources/db/user_statistics_migration.sql`。

### 3. 埋点与接口

- 客户端 `login` / `heart` / `offLine` 成功后分别写会话创建、时长累加、离线关闭；统计写入失败只记日志，不影响主流程。
- 新增接口（管理员登录态）：
  - `POST /web/getUserStatOverview`：总览 KPI。
  - `POST /web/getUserProfileList`：用户画像分页（软件、授权状态、关键字、登录时间筛选，支持排序）。
  - `POST /web/getUserProfileDetail`：单用户画像与最近会话/点数流水。
  - `POST /web/getUserStatTrend`：近 7/14/30 天新增、登录、点数、在线趋势。
- `/web/getAllSoftStatisData` 改为一次聚合查询，新增授权/点数/在线字段，保留原有 `allCount`、`nearly1/7/30`、`onlineCount` 字段。

> 注意：统计表从新版本部署后才开始积累历史；部署前的在线时长与登录日期无法回溯。

---

## 十一、配置桶（管理员建桶 → 分配账号 → 软件读取）

把配置托管抽象成「桶」：管理员创建一个文本/JSON 配置桶，分配给一个或多个账号（网站账号、管理员账号或软件账号），被分配者按权限查看/编辑内容，软件通过可撤销的公开 Key 读取。桶本身不绑定软件。

### 1. 账号与页面

- 三类账号都支持：
  - **网站账号**：`ma_site_user`，用户名 + 密码注册登录，与 skey/软件无关；主登录页「用户账号登录 → 网站账号」或配置桶页均可注册。
  - **管理员账号**：`ma_admin`，可使用后台管理员账号密码登录配置桶用户页，也可在后台「配置桶管理」菜单按成员身份查看被分配的桶；仅拥有被分配的桶权限，不继承超级管理员的全部桶治理权限。后台成员分配可直接搜索并添加管理员账号（例如分配「可编辑」权限）。
  - **软件账号**：`skey + 账号 + 密码/卡密`（下拉选择软件，不用手填 skey），复用既有 `ma_user`；网站账号可主动绑定软件账号，便于管理员按软件账号分配。
- 用户页面：`{站点根}/#/Bucket/manage`（支持 `?skey=xxx` 预选软件）；主登录页「用户账号登录」Tab 登录后直接跳转。
- 管理页面：「应用与用户 → 配置桶管理」：建桶、分配成员、创建 Key、查看日志。

### 2. 权限模型

| 权限 | 能做什么 |
| --- | --- |
| 1 = 只读 | 查看桶内容、成员、Key、日志 |
| 2 = 可编辑 | 再增加修改桶内容（保存即生效，JSON 会校验格式） |
| 3 = 可管理 | 再增加添加/移除成员、创建/撤销 Key |

超级管理员角色（`ma_role.from_soft_id=0`）在后台拥有全部桶的建桶、编辑元数据、删除、成员、Key、日志权限。普通管理员角色即使被授予「配置桶管理」菜单，也只能在后台看到分配给自己的桶，按上表权限执行对应操作（无法新建/删除桶或修改桶名称等元数据）。一个桶可分配给多个成员，同一账号同时以网站账号和软件账号被分配时取最高权限。

### 3. 数据表与迁移

| 表 | 用途 |
| --- | --- |
| `ma_site_user` / `ma_site_user_bind` | 网站账号与软件账号绑定关系 |
| `ma_config_bucket` | 桶元数据与文本/JSON 内容（最大 2MB） |
| `ma_config_bucket_member` | 成员授权，账号类型 site/admin/soft + 权限位 |
| `ma_config_bucket_key` | 公开配置 Key（`can_write=0` 只读 / `1` 读写），可过期/撤销/计数 |
| `ma_config_bucket_log` | 注册/登录/建桶/改内容/成员/Key/读取/拒绝日志 |

`ConfigBucketSchemaService` 启动时幂等建表补列并写入管理菜单；无 DDL 权限时手动执行 `myauth/src/main/resources/db/config_bucket_migration.sql`。`ma_config` 新增 `bucket_enabled / bucket_session_ttl / bucket_rate_limit_hour`，在后台「系统设置 → 基础配置 → 系统参数 → 配置桶」修改，保存即生效。旧的 `ma_user_reply*` 三表保留作历史，确认无用后按脚本末尾注释手工删除。

### 4. 软件读取与自动化写入

`GET /myauth/bucket/public?key=cbk_xxx` 免登录读取，校验 Key 状态/过期、桶状态，按 IP 限流并记日志。返回：

```json
{
  "bucketId": 1, "name": "客服配置", "contentType": "json", "canWrite": false,
  "content": "{\"客服\": \"...\"}", "data": { "客服": "..." }, "updateTime": 1766000000
}
```

`content` 是原文，`data` 是 JSON 解析后的对象（非 JSON 类型时不存在），`canWrite` 表示该 Key 是否可写。修改内容、撤销 Key、停用桶都会立即影响读取。

自动化写入：在后台创建 Key 时选择「读写」，然后调用（`POST` 与 `PUT` 均可）：

```bash
curl -X POST "http://站点/myauth/bucket/public/content?key=cbk_xxx" \
  -H "Content-Type: application/json" \
  -d '{"content": {"version": "1.3.1", "downloadUrl": "https://..."}}'
```

- `key` 可放在 query 或 body；`content` 可以是 JSON 字符串，也可以直接传 JSON 对象/数组（服务端会序列化），JSON 桶会校验格式。
- 仅 `can_write=1` 的 Key 可写入，只读 Key 会返回 403；同样校验 Key 状态/过期、桶状态，按 IP 限流并记日志。
- 返回保存后的 `bucketId / name / contentType / content / data / updateTime`。

### 5. 主要接口

| 端 | 方法 | 路径 | 说明 |
| --- | --- | --- | --- |
| 公开 | POST | `/bucket/register`、`/bucket/login/site`、`/bucket/login/admin`、`/bucket/login/soft` | 注册/登录，换取 `cb_` 会话 token |
| 公开 | GET | `/bucket/public?key=xxx` | 公开读取桶内容（返回 `canWrite`） |
| 公开 | POST/PUT | `/bucket/public/content?key=xxx` | 公开写入桶内容（仅读写 Key） |
| 用户 | GET | `/bucket/buckets`、`/bucket/buckets/{id}` | 我的桶列表 / 详情 |
| 用户 | PUT | `/bucket/buckets/{id}/content` | 保存内容（需权限≥2） |
| 用户 | GET/POST/DELETE | `/bucket/buckets/{id}/members` | 成员管理（需权限≥3） |
| 用户 | GET/POST/DELETE | `/bucket/buckets/{id}/keys` | Key 管理（需权限≥3） |
| 用户 | GET/POST | `/bucket/buckets/{id}/accounts`、`/bucket/bindings` | 候选账号 / 绑定软件账号 |
| 管理 | POST | `/web/bucket/list|get|create|update|del` | 桶管理 |
| 管理 | POST | `/web/bucket/accounts|members|member/add|member/del` | 成员分配 |
| 管理 | POST | `/web/bucket/keys|key/create|key/revoke|logs` | Key 与日志 |

### 6. 安全与运维注意

- 公开 Key 默认只读；「读写」Key 等同于写入凭证，泄露后他人可篡改配置，建议仅在自动化场景按需创建、设过期时间，泄露后立刻撤销；单桶最多 20 个有效 Key。
- 网站账号密码用 `MD5(salt + 密码)` 存储，不存明文。
- 账号、软件状态变更会立即影响已有会话；软件账号沿用全局封禁检查。
- 请求按「账号 + IP」双维度限流，公开读取按 IP 限流，默认 300 次/小时；Redis 故障时放行。
- 删除桶会同时清理其成员与 Key，操作不可恢复。

---

### 自用改  https://www.myauthx.cn/  的项目
