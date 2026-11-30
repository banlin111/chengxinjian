# 实物奖励领取与零元订单

本批支持人工审核通过的练习录制领取实物。一次成功的领取在同一个数据库事务内占用一份库存、生成领取记录和一张零元订单、保存用户确认的完整地址。地址簿与订单快照独立。历史课程奖继续发放课程权益。测试机保持 RECORDING_REWARDS_ENABLED=false 和 PHYSICAL_REWARDS_ENABLED=false。

## 小程序接入

前端基线 223b2ea。以下接口前缀为 /api/v1，使用本人登录态。

| 文件与操作 | 请求 | 页面行为 |
|---|---|---|
| apps/mobile/src/pages/practice/index.vue 的“全部奖励” | GET /rewards?submissionId={已审核的录制ID} | 用 eligible、reason 和 claimId 渲染状态。空目录展示暂无活动。仅支持 submission 触发。 |
| 领取确认页，地址入口可复用 apps/mobile/src/pages/profile/index.vue | GET /me/addresses | 展示收件人、电话、地区及详细地址，等用户明确选定并点击确认。没有可选地址时先新建。 |
| apps/mobile/src/services/http.ts 增加领取写请求 | POST /reward-claims，UUID Idempotency-Key，请求体含 ruleId、submissionId、addressId、addressVersion | addressVersion 是刚刚显示的地址版本。超时重试保留原键和原请求体。400 表示未完整确认，404 表示目标已不存在或无权访问，409 VERSION_CONFLICT 时重新加载地址并请用户再次确认。改用其他地址重放已成功的领取会得到 409。 |
| apps/mobile/src/pages/orders/index.vue | GET /me/orders?kind=reward_physical、GET /orders/{orderId} | 从领取响应跳转 orderId。领取状态 processing，订单状态 fulfilling，显示“待发货”、奖品名称和 ¥0.00。paymentChannel 为 none，allowedActions 为空。 |
| 订单详情中的收件信息 | GET /orders/{orderId}/shipping-address | 按需读取完整的下单快照。不要使用当前地址簿拼接订单地址。个人信息不写入埋点或前端日志。 |

原有课程领取继续只传 ruleId、submissionId。实物领奖从确认页一次提交；当前没有领取后补地址、修改订单地址、支付、发货、物流跟踪或签收操作。

## 管理后台接入

- 规则仍使用 /admin/content/reward-rules。选 kind=physical 时填 physicalName，courseId 留空；封面须审核通过，requiresReview 为 true。stock 为活动累计配额，stockRemaining 是扣除已领后的余量。库存、开始/结束时间及每人限额按审批结果配置。
- 履约人员可通过 GET /admin/reward-claims?status=processing 查看待处理领取单，按 orderId 调用 GET /admin/orders/{orderId}/shipping-address。前者需要 rewards:manage，后者需要全局数据范围和独立的 orders:read-address 权限。读取快照记审计，操作日志只记订单标识。
- 订单金额和支付金额均为零；地址快照只保存于订单表。迁移 V19 保留原有课程规则、领取单及其唯一约束。领取写入沿用用户行锁，并锁住规则库存，不同设备、不同请求键也受同一领取和库存约束。
- 启用前由甲方确认实物名称、数量、每人限额、活动期、配送范围、运费承担方和履约负责人。隐私政策需给出收件信息用途、适用保留期限和联系渠道。本批没有配置正式活动。

## 本批验证记录

| 层级 | 2026-11-30 实测结果 |
|---|---|
| ① 后端实现 | 后端实现提交 0865ac4c2b760f6fcebaf46ba3a70c0545135f22。本人领取单、本人订单、后台待处理队列与独立履约地址权限已接通。 |
| ② 自动测试 | H2 和独立 MySQL 8.4 各 151 项通过，零跳过。覆盖缺地址版本、过期地址、他人地址和订单、个人限额、同一领取重试、两人竞争最后一份库存、地址修改和删除后的快照、管理员读取权限。Python 10 项、TypeScript、233 项接口的契约生成与 OpenAPI 校验均通过。 |
| ③ 真实第三方开发联调 | 独立微信开发者工具 wx.login 换取真实开发身份，在本机隔离 MySQL 上完成练习、录制审核和领奖。实测同一用户并发领取，返回同一订单，库存从 1 到 0。用户修改并删除地址后，用户端和有履约权限的后台均回读原快照。另回归原有课程奖励和课节授权下载。录音为合成素材，地址虚构，媒体存储走本机回环，本批未使用 COS 或物流服务。 |
| ④ 隔离测试机与 SSH 隧道 | 测试容器 cxj-api:0865ac4，数据库 V19。117 个发布文件校验通过，运行 JAR 与开发者工具联调的包一致。隧道 readiness 为 UP，领取、订单和地址快照共五项匿名请求均为 401。两个奖励开关均为 false，云库实物订单及已发布实物规则均为 0。两份协议接口实测均为 503 AGREEMENTS_UNAVAILABLE，尚无云端用户登录领取实测。 |
| ⑤ 公网 HTTPS | 从开发机直连 api.chengxinjian.com 的 443 端口超时。 |
| ⑥ 正式前端及微信真机 | 只读复核前端 223b2ea。练习页“全部奖励”仅显示提示，订单页仍展示静态订单。正式页面和微信真机尚未走通本批流程。 |
| ⑦ 上线验收 | 尚未验收。待正式活动审批、协议配置、正式页面及公网真机联调。领单后的实际发货、运单轨迹和签收仍待开发。 |

本地证据保存在 server/target/physical-h2.log、physical-mysql.log、recording-rewards-loopback/result.json、physical-cloud.json、physical-restore.log 和 physical-ci.log。

实现提交的 backend 和 contracts 两个任务均成功。[GitHub Actions 运行记录](https://github.com/banlin111/chengxinjian/actions/runs/46341881082)

测试机迁移前后均已备份并拉回校验。V19 备份在临时库恢复，核对 61 张表、V1～V19 迁移记录，源库校验一致；恢复演练结束后已清理临时库。
