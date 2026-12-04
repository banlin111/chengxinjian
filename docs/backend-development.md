# 后端开发与交接

需求依据为根目录 README 与工作区《澄心涧.pdf》。前端工程由另一位同事负责，后端继续沿用 `/api/v1` 契约；新增兼容字段先改 contracts 源文件，再生成 OpenAPI 与 README。

2026-11-11 当前交接见 [核验记录](handoff-2026-11-11.md) 和 [新会话完整提示词](handoff-prompt-2026-11-11.md)。下文较早阶段保留历史事实，不用于覆盖阶段五和实际代码；其中“29 个接口、暂无服务器、尚无课程/权益、头像未贯通”等描述均须按日期理解。

## 2026-11-21 录制审核与课程奖励

V16 增加 16 个后端入口。服务端检查录制、会话的归属和有效时长，审核结果可重读，领取与发放课程权益在同一事务中完成。活动默认关闭。前端文件、接口、演示命令与实测范围见[录制课程奖励交接](recording-rewards-integration-2026-11-21.md)。

## 2026-11-19 白噪音混音预设

V15 持久化公共和个人配方，新增公共目录、后台管理和本人保存恢复共 11 个入口。既有练习启动接口接受 mixPresetId，返回已锁定修订和选轨。接口、前端文件、部署及验证结果见[混音预设交接](mix-presets-integration-2026-11-19.md)。

## 2026-11-19 白噪音与引导练习

V13 加入音频目录、练习选轨与播放证据，V14 为已确认的播放重试保留幂等键。新增 3 个公开目录和 10 个后台管理方法，沿用原有审核、播放和练习接口。前端接入与分环境实测见[音频练习交接](practice-audio-integration-2026-11-19.md)。

## 2026-11-19 纯定时练习与上海自然日打卡

V11–V12 提供纯定时会话、状态事件、去重有效秒、本人记录、按上海日统计、显式打卡与月历。新增七个既有契约入口，共 99 个已实现入口。规则未批准时仍可计时、恢复、查询，打卡写入明确返回规则未配置。接口、前端调用和逐层验证见[练习联调交接](timer-practice-integration-2026-11-19.md)。

## 2026-11-19 公告与已读记录

新增 V10 和 8 个已有契约入口：后台公告列表/详情/创建/更新/归档，公开公告列表/详情，以及用户已读。首页返回最新最多 3 条实际可见公告。发布时间、发布状态、全局管理范围、创建幂等、更新版本、并发确认和归档保留均由后端控制，旧的“公告返回空列表”为此前历史状态。接口和前端待接入位置、验证及部署证据见[公告联调交接](notices-integration-2026-11-19.md)。

## 2026-11-16 普通用户管理与手机号

V9 新增普通用户目录权限、手机号唯一归属和会话绑定的一次性凭证。本轮开放四个管理入口和五个绑定、换绑入口。前端调用、供应商配置及冲突复验见[账号联调交接](user-phone-integration-2026-11-16.md)。

## 2026-11-16 课程目录、详情、播放

课节目录已按当前试听授权裁限恢复位置，学习历史保留原始位置。前端文件与方法、四种销售策略、登录与播放协议及实际验证结果见[课程播放联调交接](course-player-integration-2026-11-16.md)。

## 2026-11-16 小程序首页联调

同事的前端分支 `codex/frontend` 在提交 `223b2ea` 提供 uni-app 工程 `apps/mobile`。本批新增第 75 个业务入口 `GET /api/v1/home`，沿用 Home 和 Envelope 契约及 V1–V8 数据结构。最新可见课程作为首卡，后续最多六门进入新课栏，两栏不重复。这个顺序沿用课程目录的创建时间排序，尚未接入后台推荐编排。封面撤审、讲师或分类下架时课程随目录隐藏。登录用户返回本人最近一个仍可见、未完成且素材未更换的课节进度。冥想、公告与 banner 当前返回空列表，打卡字段暂为 false 和 0。首页只提供展示数据，申请播放仍需用户会话、课节 ID 和有效权益。

正式前端目前只有首页提供读取真实 API 的开关，Web 管理后台尚无工程。联调时在前端工作区设置 `VITE_USE_MOCK=false` 与 `VITE_API_BASE_URL=http://127.0.0.1:18080/api/v1` 后重新构建。H5 独立源须在后端启动时设置 `ADMIN_ALLOWED_ORIGINS` 为浏览器实际使用的精确 origin。18081 指向本机 SSH 隧道，其他电脑需自己的受控连接。登录、课程库、详情、播放和学习列表仍待前端接入。

独立探针可选 `--mobile-project /路径/apps/mobile`。先用上述前端分支执行 `npm ci`，将 `VITE_API_BASE_URL` 指向 http://127.0.0.1:18082/api/v1，关闭 mock 后执行 `npm run build:h5`。在阶段五真实云课程探针命令中增加此参数，确保 Node、Playwright Chromium 可用（可指定 `PLAYWRIGHT_CHROMIUM_EXECUTABLE`）。测试独占 cxj_test、17173、18082 和 IDE 自动化端口，回环静态站点只提供编译后的前端文件。验证浏览器读取真实首页、展示本次合成课程并解码审核后的封面，撤审后刷新核对页面与接口内容一致。正式微信包使用前端 `npm run build:mp-weixin`，开发者工具导入 dist/build/mp-weixin。

**本轮实测（上海时间 2026-11-16）**

| 层级 | 环境和结果 |
| --- | --- |
| 1 代码 | 后端 `02d1821`，前端 `223b2ea`。本轮实现首页读取接口，无数据库迁移。 |
| 2 自动测试 | H2、原生 MySQL 8.4.11 各 109 项通过，均无跳过。涵盖草稿与撤审过滤、首卡与新课去重、无效凭据、进度归属与素材替换。契约和 OpenAPI 校验通过。 |
| 3 第三方开发联调 | 本机打包 Java、cxj_test、真实微信/STS/COS/FFmpeg 与 IDE 探针共 83 项检查通过，包含两次正式 H5 页面检查。上传合成素材、审核、发放与撤销人工权益、登出及本轮云对象清理均已执行。 |
| 4 隔离部署和隧道 | 实际镜像 `cxj-api:02d1821`，容器 JAR 与探针 JAR 的 SHA-256 同为 `d6a2f40078c1ad4c7179a1697ba7119ffc0d342c0f1f6b16ffa2fd068328677d`。本机 18080 和隔离隧道 18081 各检查就绪、首页、课程列表、匿名学习记录与角色列表，分别为 200、200、200、401、401。 |
| 5 公网 HTTPS | 待域名配置及验证。 |
| 6 正式前端和微信真机 | 原版 H5、微信包均已构建。Chromium 验证首页展示本轮课程标题、浏览器成功解码审核封面，撤审后刷新移除课程。微信 IDE 中正式小程序包关闭 mock，在 pages/home/index 经隧道显示“新内容正在准备中”；开发者工具本地关闭域名校验。未做微信手机验收、正式前端登录或课节播放联调。 |
| 7 上线验收 | 未通过，课程素材、正式协议、真实登录配置及其余需求仍待交付。 |

首次 H5 自动化检查的选择器同时匹配了封面、皇冠和人数图标，修正为封面元素后重新跑完整探针。IDE 首页初次请求碰到部署窗口，显示连接失败；服务就绪后重新进入页面，按页面数据和实际显示文字确认恢复。证据位于本机忽略目录 server/target/home-*。重复执行需使用独立测试库和当前提交重新构建的 JAR。

下一条正式页面路径为课程列表 → 课程详情 → 课节选择 → 播放。前端需要用真实 courseId 读取课程和课节目录，用 lessonId 申请播放，接入续签与事件。首页代码当前给所有非免费课程显示 VIP 角标，单课购买也会显示该标识；应由前端按 accessPolicy 区分 `purchase` 和 `member`。测试用合成视频长 4 秒，尚需授权长素材和真机验证。管理后台工程不在此次前端提交中。

## 2026-11-11 阶段六

安全初始化、腾讯验证码适配、管理员账号/角色/审计、课节学习记录、课程/课节收藏点赞及隔离运维已继续实施。当前 74 个业务入口，迁移 V1–V8，正式验收边界及本轮证据见[阶段六记录](backend-stage6-2026-11-11.md)。下文按日期保留历史。

## 2026-11-10 阶段五实施版

阶段五已接入课程和课节、审核图片投放、上传和试听失败管理、会员套餐、独立人工权益、课节试听和授权、学习事件及恢复位置。累计 60 个业务方法，契约 0.3.0 含 224 个方法。新增 V5、V6、V7。上海隔离实例已经实跑 Docker/Compose，云端数据库备份和独立恢复演练已通过，当前 API 可用 SSH 隧道联调。启动器和隔离库测试命令继续适用。接口清单、联调顺序、真实供应商检查、备份恢复、部署和未验收项详见[阶段五记录](backend-stage5-2026-11-10.md)。下文日期较早的章节记录各阶段当时的能力。

## 阶段四及以前的历史实现记录

以下为历史积累。当前为阶段五累计60个接口入口、V1–V7、已部署隔离云机；具体上线缺口以顶部链接为准。

Java 21 / Spring Boot 3.5.16，模块化单体，Maven Wrapper 3.9.16。JDBC + Flyway 11.20.3 管理数据库；MySQL 8.4 是部署目标。H2 仅供本地快速开发和自动测试，同一份迁移还必须在真实 MySQL 通过集成测试。

已实现 29 个业务接口，另外提供 `/actuator/health` 及不暴露详情的 readiness/liveness 检查。服务接流量前需等待 `/actuator/health/readiness` 返回 UP，不能仅凭 HTTP 端口已打开或总体 health 就判定初始化已完成：

| 方法 | 路径（均加 `/api/v1`） | 实现 |
| --- | --- | --- |
| POST | `/uploads` | 限定私有上传票据、并发唯一预留及幂等快照 |
| POST | `/uploads/{id}/complete` | 核对摘要、原子写入校验任务和审计 |
| GET | `/assets/{id}` | 归属及数据范围内状态，隐藏内部存储信息 |
| POST | `/admin/assets/{id}/preview` | ready 后台资产的 120 秒私有签名地址 |
| GET | `/teachers` | 已发布讲师分页、搜索及当前用户关注状态 |
| GET | `/teachers/{id}` | 已发布讲师详情，隐藏账号和资产内部 ID |
| PUT | `/me/follows/{teacherId}` | 本人关注/取消关注，重复写幂等 |
| GET | `/admin/content/teachers` | 按权限和 own_content 范围查询 |
| POST | `/admin/content/teachers` | 创建、唯一用户关联、幂等快照和审计 |
| GET | `/admin/content/teachers/{id}` | 范围内详情 |
| PUT | `/admin/content/teachers/{id}` | version 乐观锁、范围和引用校验 |
| DELETE | `/admin/content/teachers/{id}` | 保留历史的归档及审计 |
| GET | `/agreements/{type}` | 当前及历史已生效协议；测试协议只在 local 可读 |
| POST | `/auth/wechat/login` | 真实 code2Session 适配，用户与微信身份、协议同意、独立用户会话 |
| POST | `/auth/refresh` | 用户会话双令牌轮换；旧令牌及跨 audience 凭据拒绝 |
| POST | `/auth/logout` | 撤销本人目标会话，其他设备继续有效 |
| GET | `/me` | 当前用户、主题、账号状态；尚无手机号/付费权益时如实返回空状态 |
| GET | `/me/settings` | 读取本人偏好及 version |
| PUT | `/me/settings` | 偏好校验、事务写入；传 version 检测冲突 |
| POST | `/admin/auth/login` | 密码校验、验证码接入边界、登录限流、会话创建 |
| POST | `/admin/auth/refresh` | 刷新时同时轮换 access/refresh，旧令牌失效 |
| POST | `/admin/auth/logout` | 持有有效管理员令牌，撤销对应刷新会话 |
| GET | `/admin/me` | 当前管理员及数据库中实时读取的角色、权限 |
| GET | `/categories` | 匿名可读，仅返回指定类型下已发布的分类 |
| GET | `/admin/content/categories` | 权限校验、分页、名称搜索、状态筛选 |
| POST | `/admin/content/categories` | 数据持久化、幂等响应快照、审计 |
| GET | `/admin/content/categories/{id}` | 分类详情 |
| PUT | `/admin/content/categories/{id}` | 全量替换业务字段、乐观锁、审计 |
| DELETE | `/admin/content/categories/{id}` | 归档、原因、版本检查、重复归档不重复写审计 |

分类接口需 `content:read` / `content:write`。分类是全局资源，`own_content` 账号不能访问全局分类管理接口；可通过匿名目录读取已发布分类。等课程模块建立后，分类类型变更和归档需增加引用检查；当前迁移还没有课程表，不假装已经完成相关校验。

共用的 AdminContentQuery 中 `categoryId/courseId/teacherId` 不适用于分类列表，传入时返回 400；已实现 `q/status/page/pageSize`。

其余 191 个契约接口尚待实现；OpenAPI 是全量目标，不代表当前实现清单。没有甲方账号时，不伪造微信登录成功、支付到账、短信发送或直播推流成功。

## 本机启动

常规环境安装 Java 21 后，仓库无需全局 Maven：

```sh
cd server
./mvnw -B -ntp verify
```

本次开发机已将校验过的 JDK/Maven 下载到仓库外的工作区 `.tools/`，可在仓库根目录运行 `./scripts/backend.sh test`；脚本会寻找该本地 JDK，不在仓库中写死个人绝对路径，也不会下载或提交开发工具。

本地 H2 启动：

```sh
# 在当前终端设置你自己生成的值，不要把真实密码提交到 Git。
export SPRING_PROFILES_ACTIVE=local
export LOCAL_ADMIN_USERNAME=admin
export LOCAL_ADMIN_PASSWORD='replace-with-your-local-password'
export LOCAL_CAPTCHA_TICKET='replace-with-your-local-random-ticket'
./scripts/backend.sh run
```

首次启动创建本地管理员；后续启动不会重置已有密码。密码 12~64 字符且 UTF-8 不超过 72 字节，验证码票据至少 16 字符。local 配置只监听 `127.0.0.1:8080`，H2 数据保存于 `server/.local/`。只有测试程序使用内存数据库。

登录请求体：`{ "username": "admin", "password": "你设置的本地密码", "captchaTicket": "你设置的本地票据" }`。使用返回的 accessToken 请求管理接口；不要将管理员令牌放进用户端请求。分类创建需提供 UUID 格式 `Idempotency-Key`，重复请求复用原值。

本地票据只是独立的开发环境接入方式，尚未实现供应商的人机验证码校验。非 local 环境登录会返回 503 `PROVIDER_UNAVAILABLE`，不会绕过校验；本次管理员登录不能宣称已完成生产验收。

## 真实 MySQL 与协作环境

已有 Docker 的开发者可以从仓库根目录准备 `.env` 并运行：

```sh
docker compose --env-file .env -f infra/compose.yml up -d
```

`.env` 需自行设置独立的 `DB_PASSWORD`、`MYSQL_ROOT_PASSWORD`、`REDIS_PASSWORD`。该命令创建持久化 MySQL/Redis，仅将端口绑定到本机。当前账号、分类和登录限流以 MySQL 为事实来源；Redis 服务已列入开发环境，尚未接入业务缓存。

实际连接应用时将配置导出为环境变量（Spring Boot 不会自动加载 `.env`）：

```sh
export SPRING_PROFILES_ACTIVE=local,mysql
export DB_URL='jdbc:mysql://127.0.0.1:3306/chengxinjian?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true'
export DB_USERNAME=chengxinjian
# DB_PASSWORD、LOCAL_ADMIN_PASSWORD、LOCAL_CAPTCHA_TICKET 也需设置。
./scripts/backend.sh run
```

MySQL 集成测试使用独立、可清空的测试数据库，**禁止指向生产数据库**：

```sh
export TEST_DB_URL='jdbc:mysql://127.0.0.1:3306/cxj_test?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true'
export TEST_DB_USERNAME=cxj_test
export TEST_DB_PASSWORD='your-test-database-password'
export TEST_DB_DRIVER=com.mysql.cj.jdbc.Driver
./scripts/backend.sh test
```

测试包含授权拒绝、角色/数据范围、封禁即时生效、令牌过期/轮换/撤销、登录限流、分页、发布/归档、未知字段和歧义 JSON 拒绝、幂等与并发重试、乐观锁、响应字段契约检查，以及认证数据库故障时的 503 响应。2026-11-10 代码 29c057d 推送后，GitHub Actions 已实际完成契约、H2/MySQL 和打包 HTTP 验证；详见 [发布核验记录](publish-2026-11-10.md)。这不是生产上线验收。

构建完成后，在仓库根目录运行 `python3 scripts/smoke_backend.py` 可验证打包后的服务。脚本要求设置 `JAVA_HOME`、`DB_URL/DB_USERNAME/DB_PASSWORD` 和本地管理员密码/验证码票据；使用独立开发数据库，临时在 `127.0.0.1:18080` 启动真实 HTTP 服务，验证登录、创建、重复提交、发布、公开目录、归档与退出，最后停止服务。脚本会创建并归档测试分类，不用于生产环境；日志保存在忽略提交的 `server/target/http-smoke.log`。

## 继续开发顺序

1. 本轮已实现微信身份、用户会话及协议记录；完成真实微信联调，随后补齐手机号绑定、冲突、短信与账号安全。
2. 讲师、媒资、课程/课节、权益校验和播放授权，建立内容学习闭环。
3. 练习计时、打卡、录制审核和奖励履约。
4. 会员订单、虚拟支付、退款、来源权益账本及对账。
5. 直播回放、后台角色管理、审核、统计、任务和发布运维。

上述都在本期目标内，分批实施不删除功能。上线仍需真实第三方联调、完整角色与数据权限、生产初始化管理员方案、HTTPS/域名、监控告警、备份恢复和微信真机验收；Dockerfile/compose 是当前构建与开发环境基础，不代表已经部署上线。

## 当前需要甲方配合

2026-11-10 当前状态：小程序开发者权限已添加，真实开发工具登录与上传已验证；腾讯云私有开发桶及受限子用户已创建并完成真实上传。暂无服务器和域名。小程序认证、备案、支付、短信、内容审核和直播等能力仍需按实际接入分批核实，不因云账号或 AppID 存在就推定全部可用。

项目标识保存在根目录 `.env.wechat.local`，文件权限为 0600 且被 Git 忽略，不写入公开仓库。`WX_APP_ID` 是微信小程序身份，`TENCENT_CLOUD_APP_ID` 是腾讯云账户下的云 APPID，`TENCENT_CLOUD_UIN` 是腾讯云账号 ID，三者不可混用。该文件不会被 Spring Boot 隐式加载。显式使用 `python3 scripts/local_backend.py run --database-env ../.tools/backend-local.env --wechat` 安全加载；仅向进程传入 WX_APP_ID/WX_APP_SECRET，其他云标识不混用。脚本拒绝符号链接、非本人文件及组/其他用户可读的文件，不打印配置值。

小程序 AppSecret 已保存至上述本地文件的 `WX_APP_SECRET`，只记录交接状态，不记录密钥内容；已检查文件权限和 Git 忽略状态，且已通过真实 wx.login/code2Session 联调验证。测试协议仍只用于 local，正式文本须甲方确认；开发工具成功不能替代真机与正式公网验收。

腾讯云使用甲方账号下的项目子账号或协作者身份，具体权限按接入的资源列明，不索要主账号密码或主账号 API 密钥。服务器、域名和存储资源的采购配置另列，不由云账号 ID 推定已具备；生产规格在有使用量预估后确定。

账号办理期间继续完成数据库、正式业务接口、权限和状态流转；外部服务适配及失败处理按正式要求实现，在取得真实配置后完成供应商联调验收。

会员价格、打卡阈值等沿用 README 的“待确认且可配置”处理，不将原型数字写成正式规则。测试数据只用于隔离测试库。

## 2026-11-09：微信用户阶段

新增 `V2__wechat_users_and_agreements.sql`，不修改 V1。普通用户、微信身份、用户会话、协议版本、协议同意、设置及一次性 code 摘要与管理员存储独立。AppID+OpenID 使用二进制唯一键区分大小写，业务主键为 UUID；UnionID 可缺失，不据其自动合并账号。用户及管理员 access/refresh 不能串用；登录与刷新入口独立检查凭据，不被旧 accessToken 阻断。封禁及 deletion_pending 在访问/刷新/登录中实时拒绝。

真实微信 HTTP 适配固定 HTTPS 官方地址，连接超时 3 秒、请求超时 5 秒，禁止自动重定向，不自动重试一次性 code。40029/40163 返回 400 WX_CODE_INVALID；40226 返回 403 WX_LOGIN_BLOCKED；供应商其他故障或缺配置返回统一 503。不回传供应商原始报文，不保留 session_key。用户令牌仍为 opaque token，数据库只保存 SHA-256 摘要。

外部请求不占用数据库事务。注册写入使用 READ COMMITTED + 微信身份行锁及唯一约束，避免 MySQL REPEATABLE READ 的旧快照遗漏并发已提交同意记录。创建用户、默认设置、协议证据、code 消费、会话和审计在同一事务提交，失败整体回滚。已在真实 MySQL 发现并修复该并发问题。另以四路并发老账号登录复现锁升级死锁，身份与限流记录改为无修改 upsert 直接取得排他锁；该场景纳入回归测试。

新用户必须提交当前隐私/用户协议两个版本；已同意当前版本的老用户可不重复提交；升级版本后缺少相应同意返回 AGREEMENT_REQUIRED，旧版本返回 AGREEMENT_VERSION_CHANGED。协议同意保留最初证据，不覆盖历史。local 自动创建明显标注的测试文本；非 local 忽略 test_only 记录，未配置正式文本返回 AGREEMENTS_UNAVAILABLE，不能用于正式注册。用户最新澄清：甲方尚无正式协议；开发方已在 `docs/agreements/` 拟好待确认草案，未启用。

Settings 新增可选 version，以保持 0.1 客户端兼容；响应始终带 version。建议前端 PUT 回传读取的 version，旧版本返回 409 VERSION_CONFLICT；省略 version 的旧调用采用事务串行、最后写入生效，不能宣称其也有旧版本检测。提醒字段目前仅保存偏好，不代表已实现发送任务；尚无已上线的结束音资产及选择配置时，非空 endBellAssetId 返回 400，不接收伪造引用。PATCH /me、手机号、密码、注销和会员权益尚未实现。

本地微信联调：

```sh
python3 scripts/prepare_wechat_probe.py
SERVER_PORT=18080 python3 scripts/local_backend.py run --database-env ../.tools/backend-local.env --wechat
```

等 readiness=UP 后，开发者工具打开 `tools/wechat-login-probe`（自动生成的 project.config.json 不提交 Git）。该工程只有协议查看、真实 wx.login、本人信息/设置读取、刷新和退出；令牌与 code 只在闭包内存中，不放 page data、storage 或日志，不是正式前端工程。端口 9420 只能由一个自动化连接使用。不会上传、提审或发布。

独立测试：`./scripts/backend.sh test`；真实本机 MySQL：`python3 scripts/local_backend.py test --database-env ../.tools/mysql-test.env`；该辅助脚本只授权本机 33306 的 cxj_test，避免误连业务库。测试不加载真实微信密钥；WeChatGateway 为测试替身，真实供应商验收单独记录，不能混称。

本轮最终验收结果及外部依赖见 [微信用户阶段验收记录](backend-stage2-2026-11-09.md)。

## 2026-11-10：讲师基础与契约生成修复

新增 V3（content_teacher、teacher_follow、media_asset 元数据及外键），不修改 V1/V2。讲师可关联现有 active 用户，关联唯一，不自动创建管理员或合并账号。用户 roles 从未归档的讲师关联实时读取；归档保留原关联及关注记录。own_content 只可维护自身 teacherId，不能创建全局讲师、访问他人或更改绑定用户。课程建立后仍需添加课程/课节引用与归档一致性规则。

头像只允许已 ready 的 avatar 图片元数据，校验格式、10MB 上限、HTTPS 地址及归属；不允许用课程音视频充当公开头像。media_asset 目前只有存储元数据，尚无真实上传、文件探测、审核、转码和云端验证，不预置假文件。合同中的 nullable 头像可暂为空，完整头像功能继续随媒资推进。

修复 typescript-json-schema 0.65.1 在 noExtraProps + refs 下遗漏交叉类型字段的问题。scripts/generate_schema.cjs 使用同一 TypeScript 源的展开结果修复引用树，保留命名模型，再通过编译器核对全部 220 操作内 770 个对象的字段及必填性。没有改业务 DTO 或只手改生成 OpenAPI。修复了更新请求丢失业务字段、分页缺 page/pageSize、组合返回值丢失基础字段等问题。

本轮验证、接口清单与边界见 [讲师阶段验收](backend-stage3-2026-11-10.md)。云端授权当前待核实，可按 [开发授权核实说明](cloud-access-check-2026-11-10.md) 操作。腾讯云上传票据与旧通用字段存在差异，后续需双方先审阅 [具体契约提议](media-upload-contract-proposal.md)，本轮没有擅自改变 UploadTicket。

## 2026-11-10：开发存储开通

云端状态更新：已按用户明确授权代建上海私有加密 COS 开发桶、仅限该桶的编程子用户并保存受限密钥。真实 HeadBucket 返回 200；跨域规则尚未配置。详情见 [开发存储实测记录](cloud-setup-2026-11-10.md)，此前“云端授权待核实”为历史状态。私有配置 `.env.cloud.local` 尚未接入 Spring Boot；未上传文件、采购服务器或完成云端后端部署。

## 2026-11-10：真实媒资上传与服务端校验

以上“尚未接入/上传”是开通时的历史状态。现已通过 `--cloud` 受控加载本地私有云配置，完成真实 STS/COS 直传、隔离区文件验证、持久化处理任务、私有正式对象及后台预览。累计 29 个接口，上传契约经双方确认升级为 0.2.0。技术 ready 不等于审核发布，课程与用户录制继续保持私有。

真实开发工具已完成 wx.login → 用户会话 → wx.uploadFile → COS → complete → ready，不使用 Mock，不接管正式前端。测试、运行配置、默认技术上限、可恢复错误、真实上传证据及待完成边界见 [媒资阶段验收](backend-stage4-2026-11-10.md)。本机启动需加 `--cloud`；普通自动测试禁止加载真实云密钥。Dockerfile 已补 FFmpeg，尚未执行本机 Docker 验收。

## 2026-11-30 内容搜索

GET /api/v1/search 接入已发布的课程、引导冥想和讲师，遵从原有审核与个人权益规则。直播检索、运营热词和正式页面接入仍待交付。本批沿用 V16。参数、前端文件、上线缺口及分环境证据详见[内容搜索交接](search-integration-2026-11-30.md)。

## 个人资料编辑与头像审核

V17 增加本人头像选择及审核公开流程。小程序可用 PUT /me/profile 保存昵称或选择头像，后台通过 /admin/profile-avatars/pending 审核队列处理。完整参数、并发规则、正式前端交接及甲方交付物见[本批交接](profile-integration-2026-11-30.md)。

## 本人收件地址（V18）

个人中心四项收件地址契约已实现。默认地址切换在事务内完成，新增操作避免重复保存联系人快照；删除或修改地址不会触发实物领奖。参数、版本冲突、删除后重试和前端接入见[收件地址联调](shipping-addresses-2026-11-30.md)。

### 实物奖励领取

V19 支持用户明确确认地址版本后生成零元订单，按本人身份或履约权限回读冻结快照。规则的发布和领取受录制奖励总开关与独立的实物奖励开关控制。详见[接口、前端接入与验证记录](physical-reward-orders-2026-11-30.md)。

### 实物奖励发货与签收

V20 提供后台运单登记、更正、本人查询和确认收货。订单、领取记录和待处理队列读取同一条运单的状态。前端接入和轨迹服务条件见[实物履约交接](physical-fulfillment-2026-11-30.md)。

### 协议版本管理与确认

V21–V22 增加协议草稿、不可变发布版本、发布审计与本人确认历史。隔离测试机使用专用测试文本，正式发布仍关闭。[协议管理接口与联调记录](agreements/version-management-2026-11-30.md)

## 隔离服务器演示课程（2026-12-02）

《花间静观》已通过获准的 SSH 固定素材导入发布。云机运行课程 API、磁盘媒资与 H5；同事前端的独立联调分支接入了真实搜索、课程库、课节、协议登录和播放票据。实际环境、演示入口、提交及未验收项见[服务器演示课发布与联调](staging-flower-course-2026-12-02.md)。

## 定时静坐产品页（2026-12-02）

微信开发者工具中的联调产品页已使用测试机登录、暂停、恢复、完成与放弃，并回读本人记录和上海日统计。[接口、云库证据与七项验收](staging-timer-page-2026-12-02.md)

## 测试机原生音轨与个人混音配方（2026-12-02）

三件经人工试听的固定演示音源已通过 SSH 导入，产品页使用云端授权音频并回读上海自然日统计。微信开发者工具取得双轨实际重叠 20 秒、会话仅计 20 秒的结果。[部署、验收与前端复接](staging-practice-sound-2026-12-02.md)

## 2026-12-04 域名审核与公网 API 核对

甲方已通过项目负责人反馈，chengxinjian.com 域名审核通过。备案号及通过通知尚未随本次反馈归档。12 月 2 日交接中的“管局审核中”为历史状态。

| 核对项 | 本次结果 |
| --- | --- |
| API 解析 | 分别向 fig.dnspod.net 和 gilbert.dnspod.net 进行非递归查询，两台权威服务器均应答 api.chengxinjian.com 的 A 记录，TTL 600 秒，地址与项目既有 SSH 测试机一致。 |
| 根域 | 开发机解析器对根域的 A 和 AAAA 均返回 NOERROR、无地址。小程序现有 API 使用 api 子域。 |
| 公网 HTTPS | 开发机绕过代理请求 https://api.chengxinjian.com/api/v1/home，TCP 443 连接在 5 秒后超时，未取得 TLS 证书链或 HTTP 回执。 |
| 云机现状 | SSH 实查未监听 80 或 443。API 和 H5 分别监听 127.0.0.1:18080 和 127.0.0.1:18082。镜像 cxj-api:74e2667 运行中，MySQL healthy，应用 readiness 为 UP。 |

正式公网入口的部署目标仍待项目负责人指定。若复用现有主机，应单独部署正式服务和数据库，公网反代仅指向正式服务。若另有指定主机或负载均衡，运维需取得该入口和对应部署权限，再核对 api 子域记录。确定目标后，在可达的 443 上验证证书链、主机名、公开课程请求及个人接口匿名 401，再由微信管理员配置和复验合法域名。本次只读核查，未更改 DNS、防火墙、证书或服务。

## 小程序启动配置与定时练习（2026-12-04）

**接口与接入**　匿名调用 `GET /api/v1/bootstrap`，必传 `platform`、`clientVersion`、`sdkVersion`。平台枚举见 `contracts/models.ts`，两个版本参数为 1 至 64 个字符，纯空白无效。缺参、平台值错误或版本无效返回 HTTP 400、`VALIDATION_FAILED`。响应 `data` 含契约版本、服务端时间、上海时区、主题、协议引用、功能开关、客服、订阅模板和练习规则。本批实现现有 0.3.0 契约。默认展示主题取产品建议的墨绿，个人设置仍由 `/me/settings` 返回。

练习会话校验和启动接口共用 `PracticeRules`。本机独立库测试使用 12 秒打卡阈值和测试规则版本；云机返回 `minTimerSeconds=1`、`maxTimerSeconds=2147483647`、`checkinSeconds=0`、空规则版本。前端按前两项校验输入，0 秒阈值表示打卡规则尚未启用。协议每个类型只返回当前环境已发布且已生效的最新版本；微信登录仍须读取正文并确认。云机只返回两份测试协议。支付、直播、订阅消息关闭，客服和订阅模板留空。音频字段描述已接入的单轨后台播放器和最多五轨前台混音，后台预混值为 `none`；锁屏实效另做真机验收。

**给正式前端**　独立联调分支 `codex/course-integration-20261202` 的 `8e61962` 修改了 `apps/mobile/src/services/course-session.ts` 和 `apps/mobile/src/components/TimerPractice.vue`。微信练习页进页时读配置，越界在发起会话前提示服务端范围；配置读取失败可重新同步，已有会话仍能恢复。H5 游客可浏览，微信端负责真实登录。正式前端线本次核对为 `223b2ea`。

| 验收项 | 证据 |
| --- | --- |
| ① 代码与范围 · 本次实测 | 后端应用提交 `a638f8f`，前端联调提交 `8e61962`。本批覆盖启动配置和定时练习对时长规则的消费。 |
| ② 自动测试 · 本次实测 | H2、独立 MySQL 均通过 160 项，各 0 失败、0 跳过。Python 10 项通过，契约校验 237 个操作、829 处结构；前端类型检查、H5 和小程序构建通过。应用提交的 [GitHub Actions](https://github.com/banlin111/chengxinjian/actions/runs/47244991156) 的 backend 与 contracts 均已通过。仅改联调前端文件的提交未触发仓库后端工作流。 |
| ③ 第三方开发联调 · 本次实测 | 在专用开发者工具工程退出原测试会话，练习页展示两份测试协议，确认后通过真实 wx.login 读取本人记录。输入 2147483648 秒提示“请输入 1 至 2147483647 秒之间的时长”。测试使用关闭 Mock 的独立联调微信构建。 |
| ④ 隔离云机与隧道 · 本次实测 | 开发机 18081、18783 分别经 SSH 转发到云机回环 API、H5。两个入口读取配置均为 200，缺少版本参数、非法平台均为 400。H5 浏览器核对定时游客页、《花间静观》详情、两条白噪音和引导音频展示；个人接口匿名 401，H5 管理接口 404。 |
| ⑤ 公网 HTTPS · 本次实测 / 尚待验证 | 开发机直连 api.chengxinjian.com:443 在 4 秒后超时，未取得 HTTP 回执。域名审核通过已由甲方反馈；正式服务、公网证书链及微信合法域名仍待验证。 |
| ⑥ 正式前端及微信真机 · 尚待验证 | 微信开发者工具的产品页已跑通。前端同事需整合上述提交，再用正式域名构建；微信管理员配置合法域名后，用手机移动网络复验。 |
| ⑦ 上线验收 · 尚待验证 | 本批完成隔离测试部署和页面回归。正式部署目标须由项目负责人指定；正式协议、业务资质及整体验收沿用交接清单。 |

**页面与云库对账**　上海时间 09:39，300 秒计划开始后暂停，重进显示“已计入 1 秒”，恢复后主动完成，服务端和本人记录均为 2 秒。第二场退出重进为暂停，放弃后记录为 1 秒。云库两条会话分别为 `completed / 2 / pause,resume,finish` 和 `abandoned / 1 / pause,abandon`。12 月 4 日记账区间共 3 段、合计 3 秒；页面同日有效 3 秒、完成 1 次。可通过 `scripts/verify_timer_page.cjs` 在连接 9431 的专用 IDE 和 18081 测试隧道复验。课程入口可用 `python3 scripts/verify_published_course.py http://127.0.0.1:18783 花间静观` 核对。

**部署与恢复**　云机 `cxj-api:a638f8f` 的镜像 ID 为 `sha256:dbffab6f8a17ea082beca94e1238a52a91bfedd4cb3aeaa26336d5ce683fafb3`。容器 JAR 与本机测试构建 SHA-256 同为 `dfc97bb56012568de6f82a49ff472ee0cf04e1fa5cc14867c45468a3e4a2af78`。readiness 为 UP，MySQL healthy，H5 当前版本为 `8e61962-bootstrap`。本批沿用 V23 和现有固定素材。前一版应用 `74e2667` 和 H5 `803a572-audio` 可供回退。

部署前备份摘要为 `011c2ff8d108fe26d9487bf2e8a58f5e234ce47a28ac226f821a743a2b43893b`，页面操作后备份摘要为 `4d12fc59bdac66ddaea5b2740027eda4074cc8b84bc888a46ad40ccba2680e17`。 两份备份分别恢复至新库，均通过 63 张表及 V1 至 V23 校验，源库未变化，演练库已移除。两份异机副本均已复核 SHA-256，文件权限为 0600。

## 首页引导冥想与共享播放器（2026-12-04）

`GET /api/v1/home` 的 `data.recommendedMeditations` 现在返回最多六个可展示的引导冥想。运营指定顺序尚未接入，本批按内容创建时间倒序，同一时间按 ID 排序。条目复用冥想详情的目录可见性、当前用户权益和收藏状态；首页可展示会员内容，播放仍须通过既有授权接口。草稿、分类下架、音频或封面审核失效后不再推荐。无内容时返回空数组。此变更沿用 0.3.0 接口和 V23 数据库，无需迁移。

前端更新位于 `fix/practice-audio-player@469c8c8`，它将引导和混音练习移入 `pages/player/index`。独立联调分支通过快进纳入该提交，再由 `f205029` 更新 `apps/mobile/src/pages/home/index.vue`。首页点击卡片进入 `/pages/meditation-detail/index?id=<id>`，详情的“开始引导练习”进入共享播放器。读取详情遇到 404 时应按已下架处理；现有播放接口在会员权益不足时返回 403 `CONTENT_LOCKED`。服务端应用提交 `a27d51f`。同事可直接整合已经包含共享播放器改动的联调提交。

回归使用 `scripts/verify_staging_sound_page.cjs`、本机 9431 开发者工具连接及 18081 测试机隧道。脚本覆盖从首页进入引导详情、登录、保存混音、退出重登、共享播放器、原生音轨进度、暂停续播及隐藏页面；加 `--background-only` 可复验首页至单轨后台播放器。

| 验收项 | 本批证据 |
| --- | --- |
| ① 代码与覆盖范围 · 本次实测 | 云端首页已返回一条 30 秒《颂钵呼吸 · 演示》，与详情的公开对象逐字段一致，H5 实际点击到达含作者署名的详情。云机首页回执 ID 为 `8815c7ab-51a6-432e-b2ed-fbd7425d06f0`。《花间静观》仍有一节 20 秒免费课。 |
| ② 自动测试 · 本次实测 | H2 和独立 MySQL 各 161 项通过，0 失败、0 跳过。新增覆盖六条上限、顺序、类型过滤、草稿、媒资审核失效及会员锁定。Python 10 项通过，契约 237 个操作、829 处结构通过；前端类型检查、H5 及微信构建通过。[应用提交 CI](https://github.com/banlin111/chengxinjian/actions/runs/47304017309) 的 backend、contracts 均成功。 |
| ③ 真实第三方开发联调 · 本次实测 | 专用微信工程在混音页退出并重新使用 wx.login 登录，保存的两轨音量回读为 35% 与 70%。共享播放器显示两轨各到 20 秒，服务端完成回执为 20 秒，同一用户上海当日记录由 49 秒、3 次变为 69 秒、4 次。 |
| ④ 隔离云机与隧道 · 本次实测 | 应用镜像 `cxj-api:a27d51f`，镜像 ID `sha256:29a7075c27205b96f3d1cf443c2f45abc6abc77e9fcd248d1857829fe9f46857`。容器与测试构建 JAR 的 SHA-256 均为 `88fcb10c49b9938b845ce98c8aebc6f66a94ecc6c26c4d80e1cc59922dddea04`。云库 healthy、应用 readiness UP，开发机通过 18081 和 18783 两条回环隧道复验；H5 版本为 `f205029-home-guide`。 |
| ⑤ 公网 HTTPS · 本次实测 / 尚待验证 | 开发机绕过代理直连 api.chengxinjian.com:443，4 秒连接超时。域名审核通过沿用甲方确认，正式入口和证书链仍待验证。 |
| ⑥ 正式前端及微信真机 · 尚待验证 | 本批用含共享播放器更新的联调工程、开发者工具和 H5 实测。正式线 `codex/frontend` 查询为 `223b2ea`。正式分支整合、移动网络及手机锁屏播放待验证。 |
| ⑦ 上线验收 · 尚待验证 | 需项目负责人指定正式服务入口，供运维配置证书和微信管理员配置合法域名，随后复验。 |

**共享播放器和云库对账**　勾选两轨、保存配方并重新登录后，播放器支持静音、取消静音、单独停轨；另一轨继续推进。完整回归中两条媒体记录均有 20 秒，练习记账共 20 秒。由首页进入引导详情后暂停 93 秒，回执从 2 秒变为恢复播放后完成的 3 秒，云库记录一次续签。`pause,resume,finish` 三个事件顺序一致。切到其他页面并返回，单轨后台播放器继续到 9 秒，云库该次完成也为 9 秒。本批所查会话的有效时长与记账区间求和差异为 0。另在开发微信身份下切换自己的收藏，首页与详情同步变为已收藏，游客读取仍为未收藏，随后恢复了原值。

**版本与复验**　GitHub 的 `codex/course-integration-20261202` 和联调工作树均为 `f205029c75e2eb8dd197c89165ae53bfa1165a21`。微信开发者工具工程的 336 个编译文件与该工作树构建逐一比对相同（排除 IDE 项目设置）。初次自动化沿用了详情页的统计控件和旧播放器定位，等待超时。调整至当前产品页的登录控件、原生按钮及播放器后，同一版本跑完全程；回归脚本提交为 `c2ff741`。上述早期实播产生的测试会话保留在云库。

**备份与恢复**　部署前和页面验收后的备份 SHA-256 分别为 `04265cf0839d5f298e4aa12efb51dc9a1bbeba3c322c0275932f8ba587dccb49`、`5b5e5e6a67f183fd08edbb0bba803901aa6c6c03290587fd41329ad662f40428`。两份备份分别恢复到临时数据库，均通过 63 张表和 V1 至 V23 核对，源库保持一致，演练库已移除。开发机的私有备份副本逐份复核摘要，文件权限 0600。上一套应用与 H5 回退版本分别为 `a638f8f` 和 `8e61962-bootstrap`。[回归脚本提交 CI](https://github.com/banlin111/chengxinjian/actions/runs/47305197475)
