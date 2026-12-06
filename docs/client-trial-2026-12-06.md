# 甲方微信小程序体验环境 · 2026-12-06

体验 API 使用 `https://api.chengxinjian.com/api/v1`。微信开发预览包从联调分支 `09cf77d` 构建，首页为 `pages/home/index`，关闭 mock 和演示数据，开启合法域名校验。开发预览码可在本地交付给项目方。微信账号的扫码权限、真机访问和业务验收分别验证。

| 验收项 | 证据级别 | 结果 |
| --- | --- | --- |
| ① 代码与覆盖 | 本次实测 | 独立 Compose 项目、数据库、数据卷、网络和 HTTPS 网关。应用镜像标记 43aedd4，SHA-256 为 d5b76b964a355d79f585742fa20fccb8f86571626e1e1e95f008111471d252df。前端基准分支 codex/frontend-mock 为 d00e10f，联调分支为 09cf77d。 |
| ② 自动测试 | 历史证据 / 本次实测 | 应用构建的 [后端 CI](https://github.com/banlin111/chengxinjian/actions/runs/47465768214) 已通过。本次检查网关配置、TLS 信任、HTTP 状态、业务响应码和备份恢复。 |
| ③ 第三方开发联调 | 本次实测 / 尚待验证 | 微信开发者工具预览成功。预览码图像可解码，目标域名为 mp.weixin.qq.com。真实微信登录、授权播放待本环境具备有效协议和对应内容后验证。 |
| ④ 隔离云机及 SSH | 本次实测 | 云机原联调栈与本体验栈并存，体验应用 readiness 正常。新库 V24，用户及协议记录均为零，备份导入独立临时库后复核 V24、成功标志和用户数。 |
| ⑤ 公网 HTTPS | 本次实测 | 从云机外校验证书链及主机名。启动配置、首页、课程列表和热搜响应 200/OK。首页推荐、课程与热搜列表为空。隐私协议响应 503/AGREEMENTS_UNAVAILABLE，本人资料无凭据为 401，管理接口与健康端点在网关返回 404。证书到期日期为 2027-03-06，自动续期定时器已启用。 |
| ⑥ 正式前端及微信真机 | 本次实测 / 尚待验证 | 配置前微信运行时返回 url not in domain list。12 月 6 日 10:06（上海），用户报告已保存域名后，同一联调包在 urlCheck=true 下通过 wx.request 访问公网首页，返回 HTTP 200、业务码 OK。重新进入 pages/home/index，页面显示“新内容正在准备中”和“本周暂无更多新课”。已刷新微信开发预览码并解码核对微信域名。随后在 iPhone 13 Pro Max 镜像中核对同一账号已能进入开发预览。10:11 在微信重试首页显示“网络连接失败”，登录页的两份协议显示“待甲方确认”，登录按钮不可点。该次重试的网关诊断窗口内没有对应首页请求。手机浏览器访问域名根路径返回网关预期的 404。真机微信首页联网和登录尚未通过。 |
| ⑦ 上线验收 | 尚待验证 | 当前为独立体验环境。正式协议、可分发内容、端到端真机业务及正式发布另行验收。 |

## 运维

云机使用 `/opt/cxj-client-trial` 部署目录，运行本目录对应的 `infra/client-trial/compose.yml` 与 `nginx.conf`。Compose 从仅 root 可读的 `/etc/cxj-client-trial/service.env` 读取独立数据库口令及该小程序服务端微信配置。环境变量名见 Compose 文件。MySQL 仅监听容器网络，Java 服务映射到宿主回环端口 18180。公网 443 提供小程序接口，80 仅提供 ACME HTTP-01 验证。Certbot 的 deploy hook 使用 `infra/client-trial/reload-certificate.sh`。初始备份存放于云机 `/var/backups/cxj-client-trial`。
