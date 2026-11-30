# 协议版本管理与登录确认

本批实测前，测试机运行 mysql,prod，agreement_version 为 0 行。两份协议 GET 请求均返回 503 AGREEMENTS_UNAVAILABLE。原服务只选已发布且已生效的版本，只有 local 会创建测试文本。另有独立的微信登录配置依赖，修复协议读取不会自动配置微信凭据。

## 版本管理

所有路径前缀为 /api/v1。管理员须有全局数据范围。协议版本号用字母或数字开头，允许字母、数字、点、下划线、短横线，最长 64 个字符。version 标识用户确认的正文；revision 是管理端修改草稿时的并发控制数字。

| 操作 | 路径与字段 | 结果 |
|---|---|---|
| 查看后台版本 | GET /admin/agreements | 返回草稿与已发布版本、正文、生效时间、testOnly、revision、approvalRef。需 agreements:manage 或 agreements:publish。 |
| 新建草稿 | POST /admin/agreements，UUID Idempotency-Key，type、version、title、content、effectiveAt，可传 testOnly | 需 agreements:manage。用户登录涉及 privacy 和 user。testOnly 默认 false；测试标题以【仅供测试】开头。首次创建为草稿。类型及版本号相同不能新建另一份正文。 |
| 编辑草稿 | PUT /admin/agreements/{type}/{version}，title、content、effectiveAt、revision | 需 agreements:manage。草稿冲突返回 409 VERSION_CONFLICT。已发布的正文、版本属性和生效时间冻结，后续修改需新建版本。 |
| 发布 | POST /admin/agreements/{type}/{version}/publish，UUID Idempotency-Key，revision | 需 agreements:publish。测试版本无需批准编号。正式版本另需后端启用 AGREEMENT_APPROVED_PUBLICATION_ENABLED 并提交非空 approvalRef，引用甲方实际批准记录。相同类型、同类环境的发布版本不能抢占同一生效时间。发布及编辑均有管理审计。 |
| 查当前或历史正文 | GET /agreements/privacy、GET /agreements/user，历史正文加 version 参数 | 当前取最新已到生效时间的已发布版本。未来版本或未发布草稿按版本查返回 404，无可用当前版本返回 503。 |
| 登录确认 | POST /auth/wechat/login，code 和 agreements 数组 | 每项仅含 type 和用户实际看到的 version。首次登录需明确同意当前两份协议；老用户只需补确认尚未同意的当前版本。缺少同意返回 400 AGREEMENT_REQUIRED，携带过期版本返回 409 AGREEMENT_VERSION_CHANGED。 |
| 本人的确认历史 | GET /me/agreement-consents | 使用普通用户 token，返回类型、版本、标题、testOnly、首次确认时间和 requestId。根据类型及版本可回读已生效正文。同一人重复登录保留首次证据。 |

数据库 V21 扩展 V2 协议表；既有同意证据继续关联其原版本。测试机使用 mysql,prod,staging-agreements，仍保留 prod 的管理员鉴权。专用测试配置只选 test_only=true 的文本，首次启动创建两份明确标注的测试文本。普通生产配置仅选择正式版本。正式发布开关默认关闭，测试配置也拒绝正式发布。未导入 docs/agreements 下的待批草案。V22 新增隔离测试专用的 agreements:test-manage 与 agreements:test-publish，普通生产配置不会接受这两项权限。仅持测试权限的管理员只能查看、维护及发布测试文本。既有共享角色不会自动获得新权限。

## 正式前端接入

前端基线 223b2ea。apps/mobile/src/services/http.ts 当前仅有只读请求封装，需补用户认证请求；在登录入口增加两份协议的版本、全文查看和默认未勾选的确认框。用户拒绝时保留公开浏览。GET 失败禁用登录。版本变更时清空勾选、重读正文，让用户重新确认后重新调用 wx.login。不得在前端日志、页面数据或仓库中持久化令牌和微信 code。

后台同事可按上表实现草稿列表、编辑及发布确认。保存草稿与发布应有独立按钮，生效时间按带时区的 ISO 8601 提交。前端测试活动须清楚标出测试文本。甲方需分别确认用户协议和隐私政策的版本号、定稿全文、生效时间、运营主体、联系渠道及批准记录。批准后才能启用正式发布。

## 验证入口

本机隔离 MySQL、微信开发身份与独立开发者工具工程可运行 scripts/smoke_phone_reauth.py --agreements。该探针使用本次临时的测试协议维护员，通过 HTTP 新建、修改、发布三个测试版本。自动化在开发者工具选择测试确认，验证换版后的旧勾选失效、重新确认及再次登录后的首次时间。结束后只清理本次本机测试版本和临时角色。

通过服务器私有配置和 SSH 隧道连接的云端测试入口为 scripts/smoke_staging_agreements.py --confirm-test-login。该探针限于明确标注测试的两份协议，使用开发者身份，结束后退出会话，云端保留同意证据。运行这两项验证前须按项目配置 WECHAT_MCP_PYTHON、WECHAT_MCP_WRAPPER。独立工程模拟操作与正式小程序人工真机验收分别记录。
