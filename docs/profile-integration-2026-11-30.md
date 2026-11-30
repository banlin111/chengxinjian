# 个人资料编辑与头像审核（2026-11-30）

本批在搜索版本 9578f55 之上增加用户头像选择表 V17，不预置素材。接口前缀为 /api/v1，已发布的机器契约见仓库根目录 openapi.json 和 contracts/api.ts。

## 正式客户端接入

| 页面及操作 | 请求与行为 |
|---|---|
| 小程序 apps/mobile/src/pages/profile/index.vue | GET /me 读取 nickname、avatarUrl、avatarReviewStatus 和 profileVersion。小程序保存用 PUT /me/profile，其他客户端也可 PATCH /me。请求传 nickname、avatarAssetId 中至少一项，并将读取的 profileVersion 作为 version 回传。省略的字段保留，空对象、显式 null 昵称或头像均拒绝。昵称去首尾空白后限 1～32 个 Unicode 码点。 |
| 用户选择头像 | 用本人令牌 POST /uploads，purpose=avatar。按票据上传并 complete；GET /assets/{id} 到 ready 后，提交 avatarAssetId。提交即选择该文件作为可供审核和发布的头像。选择待审新图后旧图退出公开展示。GET /me 的头像审核状态为空、pending、approved 或 rejected。待审和驳回显示默认头像。重新提交须使用可用的本人头像。 |
| 处理网络重试 | 同样的目标值重复保存不增加版本。已被后续编辑替代的旧版本请求返回 409 VERSION_CONFLICT，先重读再由用户确定。旧客户端省略版本时，同一字段以最后提交为准。 |
| Web 后台头像审核页（待前端接） | 全局范围且具备 moderation:review 权限的管理员 GET /admin/profile-avatars/pending?page=1&pageSize=20。POST /admin/assets/{id}/preview 获 120 秒审核预览。PUT /admin/assets/{id}/review 传 decision、reason 和素材 version。版本冲突后刷新。 |
| 隐私与显示 | 只有用户主动选中的 ready 头像进入队列。未选择的私人上传及练习录制不进队列。公开图片响应只返回重新编码的 JPEG，取图时核对当前选中、账号有效和审核通过。撤审、换图后旧公共路径失效；此前已签发的私有短时预览可能在余下有效期内可读。 |

前端分支的 apps/mobile/src/services/http.ts 当前提供 get。个人中心接入时补充已登录 PUT 请求，解析业务错误 code 和 requestId；保存后更新资料并在页面重新显示时回读审核结果。

## 甲方对接清单

| 优先级、负责人 | 具体交付物 | 用途 |
|---|---|---|
| 现在，域名和备案负责人 | chengxinjian.com 的网站备案号、备案主体、腾讯云接入备案状态截图；正在办理时给当前环节和经办人。已有 API 子域名解析。 | 对接上海测试机的公网 HTTPS 与图片来源。证书部署和服务转发由开发方负责。 |
| 现在，小程序管理员 | 小程序名称、正式 AppID、认证和小程序备案状态；在微信公众平台为双方指定微信号添加开发成员，安排能扫码确认的管理员。 | 区分正式主体与开发身份，配置服务器合法域名并联调正式真机。 |
| 现在，法务或产品负责人 | 一份获准使用的隐私政策和一份用户协议，提供标题、版本、生效日、运营主体、联系方式；确认头像公开、录制用途和保留删除方式。 | 在非本地环境开放新用户登录和资料录制业务。 |
| 现在，课程运营及版权负责人 | 首门正式课程的视频或音频原文件、封面图、标题简介、讲师名称和展示授权、课节顺序、免费或收费、试看范围，以及在小程序传播的书面授权。 | 支持后台上传审核、发布、搜索、播放到恢复进度的真机验收。 |
| 若腾讯云由甲方管理，云账号管理员 | 在验证码控制台确认 Web/App 应用和使用额度；由管理员将应用 ID、应用密钥及具备 DescribeCaptchaResult 权限的服务凭据经私密渠道配置到服务器；提供上海 COS 存储、请求及外网下行可抵扣的免费余量与到期日。 | 后台真实登录和真实素材上传播放。账号余额与存储容量不能证明请求及下行可免费使用。若为开发方账号，由开发方核实即可。 |
| 后续相应模块，财务及运营 | 微信虚拟支付开通状态、获批商品及价格/退款口径；直播类目与授权音视频；奖励类型、时长和天数门槛、库存、活动起止和物流负责人。 | 分别解锁支付退款、直播和奖励的真实验收。未批准的奖励保持关闭。 |

截图请遮盖个人证件、手机号和密钥。测试服务器已有，项目已配置过开发身份和受限存储账号，无需重复采购。

## 本批证据

| 核验层级 | 11 月 30 日结果 |
|---|---|
| ① 代码与接口 | 实现 f0cd8aff0a7d87b24aec3e49de6b3e8065cde6a9。已有 PATCH /me 落地，新增 PUT /me/profile、GET /admin/profile-avatars/pending，机器契约共 232 个方法/路径。 |
| ② 自动测试 | H2、隔离 MySQL 各 147 项通过，无跳过。头像夹具覆盖提交前禁止预览、选择后待审、审核发布 JPEG、撤审、重新批准和换图失效；也覆盖匿名、角色边界、非法字段值、重试及旧版本冲突。Python 10 项、TypeScript、生成契约和 OpenAPI 校验通过。 |
| ③ 真实第三方开发联调 | 独立微信开发者工具工程经 wx.login 和 code2Session 登录打包服务，PUT 改名、同版本重复保存、退出、重登回读同账号、恢复原昵称并退出均成功。使用 cxj_test 和开发协议。本次 COS 请求为零；审核测试中的图片与对象读取为测试夹具。 |
| ④ 隔离云机与 SSH | 迁移前后均备份，服务健康，数据库 V17。恢复到独立演练库，59 张表及 V1～V17 核对通过，源库校验一致。已逐文件核对部署目录中的 Java 源码、迁移、契约和 JAR 等 109 个文件；容器 JAR 与本机构建 SHA-256 相同。隧道实测三项受保护资料/队列操作均对匿名返回 401，搜索返回 200。课程、普通用户、已选头像和已发布正式协议均为 0。 |
| ⑤ 公网 HTTPS | 解析已指向测试机，本机直连 443 超时。MEDIA_PUBLIC_ORIGIN 已预填；备案接入结果及 HTTPS 联通仍待核实。 |
| ⑥ 正式前端与真机 | 前端基线 223b2ea，个人中心和审核后台待按上表接入。独立 IDE 微信登录记录不能作正式页面或真机上传验收。 |
| ⑦ 上线验收 | 待正式协议、管理员真实验证码、获准的媒体额度、正式客户端、真实头像审核与真机显示。测试机未发布课程或小程序。 |

隔离服务器发布目录为 /opt/cxj/releases/f0cd8af，接口定义为其中的 openapi.json 和 contracts/。JAR SHA-256 为 aaa5f615bf044ea1e32c5d319d580299cd0720afb813f8670c7fb4cf5e499177；OpenAPI 为 3a109c7dfeb221814e8e7769a9add928af3b09259b07673a14b9b66826bd6a12。开发机证据保存在 server/target 的 profile-h2-final.log、profile-mysql.log、profile-real.json 和 profile-staging-restore.log。

实现提交的 [GitHub Actions](https://github.com/banlin111/chengxinjian/actions/runs/46337668416) 中 contracts、backend 均成功，包含打包 JAR 的 HTTP 检查。后续只更新证据文档的提交不触发该代码工作流。
