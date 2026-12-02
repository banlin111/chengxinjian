# 定时静坐产品页与上海日统计

独立前端联调提交 `516597e`，后端代理与验收程序 `ffa84e2`。同事分支仍是 `223b2ea`。测试机 H5 发布号为 `516597e-timer`。此批复用云机 `cxj-api:7d82ade` 与 MySQL V23，Java 行为和数据库结构均未变更。

| 项目 | 2026-12-02 上海时间的证据 |
| --- | --- |
| ① 代码与覆盖范围（本次实测） | apps/mobile/src/pages/practice/index.vue 在真实模式挂载 components/TimerPractice.vue；services/timer-practice.ts 复用登录传输、独立请求键与服务器版本。显示有效秒数、本人分页历史及上海当日统计，隐藏样例奖励。模拟模式及《花间静观》课程入口保留。 |
| ② 自动测试（本次实测） | H2 与 cxj_test 的 MySQL 8.4 各 159 项通过，无跳过；包括可控时钟跨上海午夜、并发重试与跨设备区间扣重。Python 10 项、237 项契约、167 个 OpenAPI schema、前端类型检查、H5 和微信构建通过。首次沙箱测试因 Mockito 无法附加 JVM 失败，改在宿主机完整重跑。 |
| ③ 第三方开发联调（本次实测） | 在独立工程打开真实产品页并确认两份标注测试的协议，真实微信开发登录后开始。暂停时有效 1 秒，退出页面再打开仍为暂停、1 秒，恢复后主动完成取得 3 秒。当天从 0 秒、0 次变为 3 秒、1 次，本人列表首条一致；另一条进行中退出后读取为暂停，放弃时有效 0 秒，完成次数不变。最终音频版微信产品构建另设 3 秒，倒计时自动完成，回执计划 3 秒、有效 3 秒，上海日统计从 106 秒、14 次增至 109 秒、15 次。 |
| ④ 隔离云机与 SSH（本次实测） | 云库相应记录是 version 4、completed、3 秒（pause/resume/finish）和 version 3、abandoned、0 秒（pause/abandon）。两个独立真实微信登录在同一模拟器并发提交相同的 2 秒，分配为 2 和 0，上海日计时增 2、完成增 2。创建重放返回同一 ID；同键及换键重放都返回 version 2，改变载荷重用键返回 409 IDEMPOTENCY_CONFLICT。首轮 IDE 等待回执超时但云库已提交并保留，再测改轮询脱敏回执。云机 JAR SHA-256 为 4c96e0cb0a862d009243748a497318342c6de32bc51d3aeb42a89b384a805def。H5 构建包 SHA-256 为 651afd5f93587eb9f0dfb3eb7c5c57c0bc47a54ea18d716fc595630262245bc4。独立恢复演练中 V23、63 表校验一致，源库未变，备份摘要 ee8a0c059a2446175ea860d2f87c85581b2e37b340aba26daa37cd6679a9937d。 |
| ⑤ 公网 HTTPS（本次实测） | 开发机直连 api.chengxinjian.com:443 在 4 秒内未建立连接。 |
| ⑥ 正式前端与真机（本次实测／尚待验证） | Chromium 打开云端 H5 练习页，显示微信登录提示，未出现演示领奖文案；同一 H5 可打开《花间静观》，三条受保护练习路径匿名 401，后台路径 404。微信开发者工具使用独立联调分支和 18081 回环隧道。正式分支合并、两台实体设备、真机弱网与移动网络验收尚待验证。 |
| ⑦ 上线验收（尚待验证） | 备案负责人提供备案通过通知、备案号与域名；运维配置 DNS、证书和公网服务；微信管理员配置合法域名。前端同事整合联调差异后用真实手机验收。正式协议和奖励仍待业务批准。 |

### 前端复接与复验

请在独立分支比对上述三个文件及此前课程登录传输改动。创建 `POST /api/v1/practice/sessions`，提交 kind=timer、plannedSeconds（正整数秒）、tracks=[]。事件提交到该会话的 /events，携带 UUID Idempotency-Key、eventId、sequence（上次回执 version）、action、occurredAt 和 activeDeltaSeconds。无明确回执时，按同一用户保留完整请求重发。409 重新读详情，401 走既有刷新或重新登录。客户端只累计前台活跃时段；重进见到 active 且没有可靠本地活跃起点时，以零补报暂停，再由本人恢复。详情、本人记录和按日统计均使用服务端回执。

用 `scripts/verify_timer_page.cjs` 在独立测试工程点击练习页，用 `scripts/verify_timer_overlap.cjs` 复验登录会话竞争。脚本使用 9431 上的微信模拟器，NODE_PATH 指向已有 mobile/node_modules，开发 API 为 18081。经 18783 查看 H5 的 /#/pages/practice/index。两台物理手机断网后重传、跨午夜墙钟现场验证仍待进行。[本批后端 CI](https://github.com/banlin111/chengxinjian/actions/runs/46795865013)
