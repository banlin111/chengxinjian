# 《花间静观》测试机发布与联调

这门免费演示课含一节 20 秒 H.264 静音视频，带中文字幕。原片来自 MDN interactive-examples 的 CC0 素材，封面截自原片。课程和课节已在云端测试机的 MySQL V22 上首次发布；业务服务、H5、课程文件均在该测试机。正式课仍待甲方提供素材与传播授权。[原片和固定版本](https://github.com/mdn/interactive-examples/blob/9991b045e1561681d3ffc66215b92f68531ec97b/live-examples/media/cc0-videos/flower.mp4)

| 项目 | 本批使用的值 |
| --- | --- |
| 后端镜像 | `cxj-api:7d82ade`，JAR SHA-256 `4c96e0cb0a862d009243748a497318342c6de32bc51d3aeb42a89b384a805def` |
| 前端 | 独立集成分支 `codex/course-integration-20261202`，`c9108cb`，来自 `codex/frontend@223b2ea` |
| 课程 | `6e8dc081-33de-5052-afee-8b9fa99b7891`，免费 |
| 课节 | `fd319b8c-e123-5c65-9609-d65b206f760c`，观察一朵花打开 |
| 服务 | API 监听云机 127.0.0.1:18080，H5 监听云机 127.0.0.1:18082 |

## 前端交接

在持有既有 SSH 配置的开发机，分别在两个终端进入后端仓库并运行以下命令，可重建两个回环隧道。已有监听时直接复用。

```sh
ssh -F server/.local/staging-access/ssh_config -o ExitOnForwardFailure=yes -N -L 127.0.0.1:18783:127.0.0.1:18082 cxj-staging
ssh -F server/.local/staging-access/ssh_config -o ExitOnForwardFailure=yes -N -L 127.0.0.1:18081:127.0.0.1:18080 cxj-staging
```

浏览器从 [H5 首页](http://127.0.0.1:18783/) 或 [课程详情](http://127.0.0.1:18783/#/pages/course-detail/index?courseId=6e8dc081-33de-5052-afee-8b9fa99b7891) 进入，可查看搜索、分类、详情与封面。受保护的学习播放需要微信用户会话。H5 反代按路径放行，管理接口不可从 H5 代理访问。

所有业务接口以 `/api/v1` 为前缀。课程页读取 `GET /courses`、`GET /courses/{id}`、`GET /courses/{id}/lessons`，搜索使用 `GET /search`。用户在微信确认测试协议并登录后，课节页调用 `POST /playbacks`、`POST /playbacks/{id}/renew` 和 `POST /playbacks/{id}/events`。重新打开课节时，播放器从票据的 `resumeSeconds` 续播。真实模式按 accessPolicy 区分免费、单课购买与会员。联调构建设置 VITE_USE_MOCK=false、VITE_STAGING_DEMO_MEDIA=true；H5 的 API 基址为 /api/v1，微信开发者工具为 http://127.0.0.1:18081/api/v1。前端只在明确开启的回环联调构建中改写指定封面和视频 URL。正式发布使用已验证的公网 HTTPS 地址和微信合法域名设置。

## 运维与复验

1. 在服务器执行已有数据库备份，保留上一个镜像和配置。将固定 SHA 的 course.mp4 和 cover.jpg 安装到 /var/lib/cxj/course-demo/flower-observation，文件只读。
2. 在私有 Compose 环境设置 DEMO_COURSE_ENABLED=true，部署对应镜像并等待 readiness 为 UP；JAR、视频和数据库必须属于同一发布环境。
3. 在服务器发布目录执行 `sudo python3 scripts/import_staging_flower.py --check`。该命令校验挂载内容、编码、时长和解码结果，使用已有业务数据库账号检查管理员角色，然后演练完整事务并回滚。首次导入时再执行 `--publish` 发布；相同版本重试返回 already_published。审计记录带 SSH 操作者和专用动作，不代表网页登录或后台页面审核。该命令仅支持固定的演示课程。
4. 用 `python3 scripts/verify_published_course.py http://127.0.0.1:18082 花间静观` 核对搜索、列表、详情及真实课节；未命中会以非零状态退出。该检查不登录、不请求媒体。
5. 视频从应用只读挂载加载，启动即核对固定摘要。正常微信用户授权通过后，测试机上的播放 API 签发 120 秒以内的随机票据。媒体请求须匹配数据库中尚有效的播放票据与已审核素材。既有 COS 路径继续按原实现工作。签发的私有 URL、令牌和数据库凭据不进入证据文档。
6. 如需停止此演示，先通过内容维护流程下架课程。禁用 DEMO_COURSE_ENABLED 并重新部署会停止签发和服务这条磁盘视频。切回旧镜像本身不会删除库中已发布的演示课。

## 实测证据

[云端 H5 课程详情截图](evidence/2026-12-02-flower/h5-course.png) · [微信开发者工具完成页截图](evidence/2026-12-02-flower/wechat-completed.png)

- 发布前主测试库的可见课程为零。本次 `--check` 成功、首次导入返回 `published`，重试返回 `already_published`。直接访问云机后端和经 H5 代理检查均命中同一课程及一个 20 秒课节；云端封面字节摘要与原件一致。
- Chromium 从云端 H5 首页、搜索页分别点开课程，解码封面，进入同一课节；错误课程返回 404，页面有重试入口。H5 游客访问学习记录为 401，访问管理接口、无票访问演示视频均为 404。
- 微信开发者工具使用真实 `wx.login` 建立用户会话，原生播放器取得授权后播放云端影片。携带有效票据的 32 字节 Range 请求返回 206，篡改票据返回 404。真实续签保留同一个 playbackId，旧票据超过 expiresAt 后再次请求返回 404。暂停并退出课节后，学习记录与新票据均返回 5 秒，播放器从第 5 秒恢复。
- V22 首次完整播放暴露了学习时长缺陷。首轮末帧位置 20 秒、有效时长 19 秒，已学完标记为假。V23 按当前播放会话保留相邻事件之间尚不足整秒的有效时间，继续使用服务端时钟、倍速、媒体位置以及客户端报告的共同上限。
- 在同一腾讯云实例启动独立 V23 验收库，初始用户、课节进度、播放会话数均为 0。微信开发者工具通过真实微信登录后首次观看。初始续播点 0，第一个播放事件有效时长 0；原生 pause 到达第 20 秒时回执有效时长 20、已学完，随后的 ended 上报增量 0。重新打开得到续播点 20，学习记录显示 100%。服务端独立查询只有一条课节进度，位置与有效时长均为 20 秒。验收后已移除临时应用、数据库及网络。
- 将同一镜像更新至日常演示用的主测试服务后，健康检查返回 UP，重复导入检查返回 already_published。直连 API 和经 H5 代理均查到同一门课。微信开发者工具切回主服务，再次原生播放、暂停、退出与重进，学习记录及新票据均返回 5 秒。以上主库操作复用已有测试用户，首次观看结果取自上面的独立验收库。
- 后端完整测试 159 项全部通过。GitHub 对同一后端提交执行契约、H2、MySQL 8.4 与打包应用 HTTP 检查。前端联调分支独立构建 H5 和微信小程序，关闭 Mock，前端分支未配置 GitHub 工作流。[后端 CI 结果](https://github.com/banlin111/chengxinjian/actions/runs/46791616429) · [前端合并差异](https://github.com/banlin111/chengxinjian/compare/codex/frontend...codex/course-integration-20261202)
- 账户 COS 免费额度实查仅有标准存储容量包，本批演示的上传、播放没有产生 COS 请求。测试机管理员的腾讯验证码仍暂停，正式协议仍关闭。
- 主库升级前恢复演练有一次未通过；重新备份后，以 V22 快照完成 63 表恢复校验。升级及主服务微信联调结束后再次备份并恢复 V23，63 张表的校验值全部一致，源库未变，临时恢复库已清理。最终归档为 `cxj-auto-20261202T020708376240Z.sql.gz`，SHA-256 为 `772a923713c734db1cb6120c65c085afc706e96a12d9025a90aa4b2427a117ec`。
- 本次部署为隔离测试机。ICP备案处于管局审核，云机未监听公网 443。正式小程序上传、提审、微信真机和上线签收均待完成。
