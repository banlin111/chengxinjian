# 引导冥想、混音和后台单轨实测

2026-12-02，上海。用户通过隔离测试机的审核目录选择两条环境音，设置各自音量，保存个人配方，退出账号、再次真实微信登录，从服务器恢复配方并开始练习。前台多轨、单轨后台播放器和实体手机锁屏分别记录。

| 层级 | 结果 |
| --- | --- |
| ① 代码与范围 · 本次实测 | Java 运行提交 `74e2667`。隔离 profile 中仅加载三个摘要固定的只读 MP3。仍由现有 /playbacks 会话签发和续签限时能力 URL，读媒体时复核票据、期限、对象、技术状态与审核状态。导入器 `d98849a` 校验固定清单、挂载字节和实际解码；在单一事务检查测试管理员的两项权限并留下 SSH 审核发布记录。前端 `803a572` 在现有冥想、详情、混音页接入真实目录、原生音轨、个人配方、音量、暂停、恢复及完成。定时页和课程入口继续可用。 |
| ② 自动测试 · 本次实测 | H2、原生 MySQL 8.4 各 159 项全过。微信、H5 构建和 vue-tsc 通过。微信构建包含 25 页、8 个引用到的原生自定义组件和 requiredBackgroundModes=audio。Java 与导入时长修复的 backend、contracts CI 成功。 |
| ③ 真实第三方开发联调 · 本次实测 | 微信开发者工具登录并保存 35% 雨声、70% 溪流。调用退出，再次 wx.login，恢复原配方和两个滑块。最终一轮前台两条实际音轨都到 20 秒，练习有效 20 秒；页面上上海日累计由 50 秒、8 次变为 70 秒、9 次。实际操作静音、取消静音、停止第一轨后第二轨继续。引导详情提供颂钵说明与完整署名；原生播放、暂停入账 2 秒，保持暂停 93 秒后恢复、续签、完成入账 3 秒，该会话云库有一次 renew。 |
| ④ 隔离机与 SSH · 本次实测 | 运行镜像 cxj-api:74e2667，容器内 JAR 和本机 MySQL 回归后打包文件 SHA-256 都是 75d7996835233fffed00290d22aae12eae666512bb252a8597410f29170b8ce2。云库 V23。H5 发布号 803a572-audio，构建包 SHA-256 为 c639413101b869d0b0216120fe78c98276d5cfa5ce3176dfe6e60f77662bab80。云库两条 noise 和一条 meditation 均为 published，媒资 approved，裸 public_url 均空，SSH 发布审计三条。 |
| ⑤ 公网 HTTPS · 本次实测 | 开发机直连 api.chengxinjian.com:443 超时；业务实测经过 18081 和 18783 的 SSH 回环隧道。 |
| ⑥ 正式前端与微信真机 · 本次实测／尚待验证 | 已在独立联调分支的微信编译产物和云端 H5 核对。单轨 BackgroundAudioManager 在 IDE 中使用微信系统后台音频接口播放，详情页被搜索页遮住后返回仍在播放，原生时钟 9 秒。此项只验证模拟器页面隐藏。实体手机物理锁屏、系统控制面板、蓝牙中断、来电及正式包尚待验证。 |
| ⑦ 上线验收 · 尚待验证 | 同事整合独立联调分支，备案负责人提供通过通知、备案号和域名；运维配置 DNS、证书与服务，微信管理员配置 API 与媒体合法域名，并确认后台音频能力。在获授权的实际手机上经移动网络复验前台及锁屏。甲方内容负责人提供正式素材与传播授权，协议和奖励各自由责任人批准。 |

### 页面、服务回执和数据库对照

- 云库会话前缀 `a11f08f4` 绑定 rain.mp3=0.35、swale.mp3=0.70。两条 lesson_playback 最终位置各 20 秒、播放确认各 20 秒。对同会话不同 playback_id 的 practice_played_interval 求两两交集，结果为 20 秒；practice_session 为 completed、20 秒，事件为 heartbeat、finish。另两次完整运行交集为 19 秒，练习分别为 20 秒。查当日同一用户不同 practice_credit 区间交叠为 0，逐会话 credited_seconds 与区间长度总和不符为 0。
- 引导会话 `ceaa45f8` 为 pause、resume、finish，练习与播放均为 3 秒，续签 1 次。后台单轨页面隐藏测试 `c0132d88` 计入 9 秒。首次后台导航测试试图用 navigateTo 打开 tabBar 课程页，IDE 拒绝跳转；改用普通搜索页后实测通过。
- 实际签发的音频票据经 API 和 H5 反代各取 32 字节均为 206。《花间静观》经同一 H5 反代取视频 32 字节也为 206。篡改音频 token、跨用视频路径、已过期原票均为 404。原票过期后，同 playbackId 的续签票仍返回 206。
- 本机故障注入代理仅在 127.0.0.1:18106 监听，向 18081 透传真实请求，忽略已提交的定时暂停回执和引导完成回执。每次页面提示后点击“重新同步”，原路径、请求键和内容摘要完全相同，服务端各重放一次。引导显示“已完成 · 已计入 2 秒”。首次只丢一次回执时，客户端传输层已自动恢复，页面未进入手动重试；后续重复抑制同一回执直至手动同步。此测试没有模拟物理无线电切换。
- H5 Chromium 打开练习页、课程详情、引导列表、引导详情与环境音选择。引导详情出现 Clarté Mentale、Kevin MacLeod 及许可说明；混音页有两项真实音源。游客访问个人练习为 401，管理路径和无票媒体均为 404。微信编译包使用实际 AppID；H5 游客登录提示不能替代微信使用者会话。

### 同事接入与复验

前端起点为 apps/mobile/src。pages/meditation/index.vue 取 GET /meditations；pages/meditation-detail/index.vue 接收 id，取 GET /meditations/{id} 并展示 summary 的作品署名。pages/mixer/index.vue 取 GET /noises 和 GET /me/mix-presets。components/PracticeAudio.vue 把 0–100 的滑块转换为 0–1 的 volume，POST /me/mix-presets 提交 title 和 tracks；更新时 PUT /me/mix-presets/{id} 另传 version。发生 409 刷新配方并重新选择，401 刷新登录，403 展示权益原因。H5 访客可浏览目录。服务路径均以 /api/v1 开头。

services/practice-sound.ts 创建 kind=noise、mixPresetId、tracks、plannedSeconds 或 kind=guided、meditationId、tracks=[] 的练习。每个声音共用 practiceSessionId，单独 POST /playbacks；持久数据只记录各自播放事件和一条练习事件流。先提交音轨回执，再提交同一时间点练习事件。可以更改当前播放的静音状态和停止单轨；配方修订和会话快照独立。仅单条引导可显式选择系统后台播放器。锁屏多轨预混成品尚未实现。后台在不同系统调度下的长时计时、进程被杀后的音频会话恢复和跨网络补传仍需验收。

运行 scripts/verify_staging_sound_page.cjs 复现前台和后台模拟器操作，--background-only 仅测后台单轨。scripts/verify_staging_media_tickets.cjs 等待真实 120 秒票据期限。以上使用 9431 和 18081；scripts/verify_practice_lost_response.cjs 使用独立 9432 工程、回环 API 基址 18106，进程只在测试期间转发。NODE_PATH 指向同事工程已安装的 mobile/node_modules。不要在验收文档保存原始能力 URL 或用户凭据。

首次云端导入时，雨声被 ffprobe 解码为 29.994195 秒，原本的单边时长断言阻止了事务。保留固定 SHA 校验和整段解码，改为 30 秒上下 0.1 秒。再次 --check 成功并回滚，--publish 提交，重试为 already_published。主测试机的音频开关 DEMO_AUDIO_ENABLED=true 已纳入私有 Compose 配置，当前只读目录 /var/lib/cxj/practice-demo。恢复该版时同时保留原来已启用的课程演示和 staging-agreements profile。业务素材和数据库应分别备份。三件成品须以清单摘要重建，回滚目录内容通过正常审核流程处理。

[素材、署名及人工听检](staging-practice-audio-assets.md) · [定时练习七项报告](staging-timer-page-2026-12-02.md) · [运行代码 CI](https://github.com/banlin111/chengxinjian/actions/runs/46796595162) · [导入器 CI](https://github.com/banlin111/chengxinjian/actions/runs/46797054083) · [探针 CI](https://github.com/banlin111/chengxinjian/actions/runs/46798815170)

### 最终运行和恢复核对

云机运行镜像 ID 为 sha256:7f4434ce138394ae78ed3357e8c1aa9b173fe522283c1b6ec5629fe5ceaf141a，readiness 为 UP。更新前备份为 cxj-auto-20261202T023944315706Z.sql.gz，摘要 2edc94b22685c7d43935b1ccf8c9bc46d871d4e052e62174afa41d3a2a99bae3。最终业务操作结束后备份为 cxj-auto-20261202T025959320849Z.sql.gz，SHA-256 为 1dab4959e94de99a1d6afd4cb3314dcb28ecbc85c1f3b9b1f76ca419260ffa32。恢复到新库后，63 张表校验一致，V1 至 V23 均成功，源库未变化，演练库已移除。最后一份备份和定时批备份已拉回开发机私有目录，权限 0600，异机摘要与云端一致。本机 cxj_dev 只读确认 V9。

探针提交 7fb435e 已在 GitHub 通过 backend 及 contracts。前端独立联调提交 803a572 的仓库树没有 GitHub 工作流，前端测试结果来自本机真实构建、模拟器和隔离机 H5。此次音频走已有测试机磁盘，没有使用 COS 的存储、请求或下行额度。
