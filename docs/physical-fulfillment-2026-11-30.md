# 实物奖励发货与用户签收

本批从已有零元订单发货，兼容 V19 及以后创建的订单。发货关联下单时冻结的地址，用户后续修改或删除地址簿条目均可履约。一次发货不再领取奖励、扣库存或发起支付。新规则仍由原有两个开关控制。

## 前端接入

前端基线 223b2ea。接口前缀为 /api/v1。正式小程序订单页在 apps/mobile/src/pages/orders/index.vue，网络请求复用 apps/mobile/src/services/http.ts。原型中的“待收货 2”、快递轨迹及签收按钮应改为读取下表字段。

| 操作 | 接口与参数 | 展示或处理 |
|---|---|---|
| 后台待发货 | GET /admin/reward-claims?status=processing | 用返回的 orderId 操作实物订单。需全局范围及 rewards:manage。已发货、已签收分别筛 shipped、completed。 |
| 后台查看发货地址 | GET /admin/orders/{id}/shipping-address | 只读取该订单的地址快照，由全局范围且有 orders:read-address 权限的履约员查看。接口记录查看审计。 |
| 后台登记已寄出的包裹 | POST /admin/orders/{id}/shipments | 全局范围及 orders:ship 权限。传 carrierCode、trackingNo、reason，带 UUID Idempotency-Key。成功返回 Shipment。标准代码 SF、ZTO、YTO、STO、YD、JD、EMS、JT 可直接使用。其他公司同时传 carrierName。单号按字符串传入，保留前导零。 |
| 后台刷新已寄运单 | GET /admin/orders/{id}/shipment | 全局范围及 orders:ship 权限。返回最新运单及版本，收件信息脱敏。 |
| 后台更正录入错误 | PUT /admin/shipments/{id} | 同上字段，加当前 shipment.version。改用原运单 ID，成功后版本递增。过期版本返回 409 VERSION_CONFLICT，签收后再改返回 409 ORDER_COMPLETED。 |
| 用户查看订单 | GET /me/orders?kind=reward_physical 或 GET /orders/{id} | fulfilling 且 shipmentId 为空表示待发货；fulfilling 且有 shipmentId 表示待收货；completed 表示用户已确认。依据 allowedActions 展示操作，列表只按已返回的数据计数。 |
| 用户查看运单 | GET /orders/{id}/shipment | 仅本人可读。发货前返回 404。发货后可见快递公司、单号、脱敏收件信息及本系统的事件。 |
| 用户确认收货 | POST /orders/{id}/confirm-receipt | 无请求体，带 UUID Idempotency-Key。成功返回完成的 Order。发货前返回 409 ORDER_NOT_SHIPPED。确认后刷新订单及运单。 |

客户端网络超时时使用原键和原参数重试。原发货键回放时返回当次发货结果；读取最新状态请用 GET。两位管理员给同一订单登记相同运单，返回同一运单 ID。另一张单号不能通过重复 POST 覆盖已登记的运单，返回 409 ORDER_ALREADY_SHIPPED。相同承运商和运单号如被另一个订单占用则返回 409 TRACKING_NUMBER_IN_USE。同一运单的重复签收只保留一次签收时间。系统按每张奖励订单独立寄件处理，尚无合单寄送。

## 物流轨迹与权限

当前 events 只包含“后台已登记发货”和“用户已确认收货”，lastSyncedAt 为 null。前端可显示“暂无承运商轨迹”。录入单号不向快递公司下单，也不产生邮费。物流服务商的揽件、运输、派送和异常事件需接真实服务后才能展示。

开发机与测试机均未找到物流查询配置。对接需甲方提供已有服务商名称、查询或订阅权限、可用免费额度，以及允许测试的承运商和真实运单。需要鉴权的信息通过服务器私有配置交付。未调用收费查询，未启用正式活动。

测试入口为 scripts/backend.sh test、scripts/local_backend.py test 和 scripts/smoke_media_cos.py --loopback-rewards。开发者工具探针以虚构地址和演示单号走到签收，未向承运商寄件。
