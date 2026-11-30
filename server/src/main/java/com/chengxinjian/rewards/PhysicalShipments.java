package com.chengxinjian.rewards;

import com.chengxinjian.auth.AdminPrincipal;
import com.chengxinjian.common.*;
import com.chengxinjian.user.UserPrincipal;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.*;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@Validated
@Transactional(isolation=Isolation.READ_COMMITTED)
public class PhysicalShipments {
    record Input(@NotBlank @Pattern(regexp="[A-Za-z0-9_-]{1,48}") String carrierCode,
                 @Size(max=64) @Pattern(regexp="[^\\p{Cntrl}]+") String carrierName,
                 @NotBlank @Pattern(regexp="[A-Za-z0-9][A-Za-z0-9-]{0,79}") String trackingNo,
                 @NotBlank @Size(max=500) String reason,@Positive Integer version) {}
    record Event(Instant time,String description,String status) {}
    record Shipment(String id,int version,Instant createdAt,Instant updatedAt,String orderId,String carrierCode,String carrierName,
                    String trackingNo,String status,String recipientMasked,String phoneMasked,String addressMasked,
                    List<Event> events,Instant lastSyncedAt) {}
    record Label(String code,String name,String number) {
        boolean matches(Shipment shipment) {
            return code.equals(shipment.carrierCode()) && name.equals(shipment.carrierName()) && number.equals(shipment.trackingNo());
        }
    }
    private static final Map<String,String> CARRIERS=Map.of("SF","顺丰速运","ZTO","中通快递","YTO","圆通速递","STO","申通快递",
        "YD","韵达快递","JD","京东物流","EMS","中国邮政 EMS","JT","极兔速递");
    private static final String READ="""
        SELECT s.*,o.phone,o.district_code FROM physical_reward_shipment s
        JOIN physical_reward_order o ON o.id=s.order_id
        """;
    private final JdbcTemplate jdbc;
    private final AuditService audit;
    private final Clock clock;
    private final CreateSnapshot snapshots;
    private final ObjectMapper json;
    PhysicalShipments(JdbcTemplate jdbc,AuditService audit,Clock clock,CreateSnapshot snapshots,ObjectMapper json) {
        this.jdbc=jdbc;this.audit=audit;this.clock=clock;this.snapshots=snapshots;this.json=json;
    }
    private Label label(Input b) {
        String code=b.carrierCode().toUpperCase(Locale.ROOT);
        String name=CARRIERS.get(code);
        if (name==null) {
            if (b.carrierName()==null || b.carrierName().isBlank()) throw BusinessException.invalid("请填写快递公司名称");
            name=b.carrierName().strip();
        }
        return new Label(code,name,b.trackingNo());
    }
    private Shipment row(ResultSet r,int n) throws SQLException {
        Instant created=r.getTimestamp("created_at").toInstant();
        var received=r.getTimestamp("received_at");
        var events=new ArrayList<Event>();
        events.add(new Event(created,"后台已登记发货","shipped"));
        if (received!=null) events.add(new Event(received.toInstant(),"用户已确认收货","delivered"));
        String phone=r.getString("phone");
        return new Shipment(r.getString("id"),r.getInt("version"),created,r.getTimestamp("updated_at").toInstant(),
            r.getString("order_id"),r.getString("carrier_code"),r.getString("carrier_name"),r.getString("tracking_no"),
            received==null?"shipped":"delivered","***","*******"+phone.substring(phone.length()-4),r.getString("district_code")+" ***",events,null);
    }
    private Shipment byId(String id) {
        return jdbc.query(READ+" WHERE s.id=?",this::row,id).stream().findFirst().orElseThrow(BusinessException::notFound);
    }
    private void lockOrder(String orderId) {
        if (jdbc.queryForList("SELECT id FROM physical_reward_order WHERE id=? FOR UPDATE",String.class,orderId).isEmpty())
            throw BusinessException.notFound();
    }
    @GetMapping("/orders/{id}/shipment")
    ApiResponse<Shipment> mine(@AuthenticationPrincipal UserPrincipal user,@PathVariable String id) {
        return ApiResponse.ok(jdbc.query(READ+" WHERE o.user_id=? AND o.id=?",this::row,user.id(),id)
            .stream().findFirst().orElseThrow(BusinessException::notFound));
    }
    @GetMapping("/admin/orders/{id}/shipment")
    @PreAuthorize("hasAuthority('orders:ship')")
    ApiResponse<Shipment> forOperator(@AuthenticationPrincipal AdminPrincipal admin,@PathVariable String id) {
        RewardQueries.global(admin);
        return ApiResponse.ok(jdbc.query(READ+" WHERE s.order_id=?",this::row,id)
            .stream().findFirst().orElseThrow(BusinessException::notFound));
    }
    @PostMapping("/admin/orders/{id}/shipments")
    @PreAuthorize("hasAuthority('orders:ship')")
    ApiResponse<JsonNode> ship(@AuthenticationPrincipal AdminPrincipal admin,@PathVariable @Size(max=36) String id,
                               @RequestHeader("Idempotency-Key") String key,@RequestBody @Valid Input body) {
        RewardQueries.global(admin);
        if (body.version()!=null) throw BusinessException.invalid("首次发货无需版本");
        Label label=label(body);
        var result=snapshots.admin(admin.id(),"POST /admin/orders/"+id+"/shipments",key,body,
            ignored->RewardQueries.global(admin),()->{
                lockOrder(id);
                var existing=jdbc.query(READ+" WHERE s.order_id=?",this::row,id);
                if (!existing.isEmpty()) {
                    var shipment=existing.getFirst();
                    if (!label.matches(shipment)) throw RewardQueries.conflict("ORDER_ALREADY_SHIPPED","已登记其他运单，请核对原单");
                    return json.valueToTree(shipment);
                }
                String shipmentId=UUID.randomUUID().toString();
                var now=Timestamp.from(clock.instant());
                try {
                    jdbc.update("""
                        INSERT INTO physical_reward_shipment(id,order_id,carrier_code,carrier_name,tracking_no,version,created_at,updated_at)
                        VALUES (?,?,?,?,?,1,?,?)
                        """,shipmentId,id,label.code(),label.name(),label.number(),now,now);
                } catch (DuplicateKeyException e) {throw trackingConflict();}
                audit.record(admin.id(),"order.ship",id,body.reason());
                return json.valueToTree(byId(shipmentId));
            });
        return ApiResponse.ok(result);
    }
    private static BusinessException trackingConflict() {
        return RewardQueries.conflict("TRACKING_NUMBER_IN_USE","该快递公司的运单号已被使用");
    }
    @PutMapping("/admin/shipments/{id}")
    @PreAuthorize("hasAuthority('orders:ship')")
    ApiResponse<Shipment> correct(@AuthenticationPrincipal AdminPrincipal admin,@PathVariable String id,@RequestBody @Valid Input body) {
        RewardQueries.global(admin);
        if (body.version()==null) throw BusinessException.invalid("更正运单须提供当前版本");
        String orderId=jdbc.queryForList("SELECT order_id FROM physical_reward_shipment WHERE id=?",String.class,id)
            .stream().findFirst().orElseThrow(BusinessException::notFound);
        lockOrder(orderId);
        var current=byId(id);
        var label=label(body);
        if (label.matches(current)) return ApiResponse.ok(current);
        if ("delivered".equals(current.status())) throw RewardQueries.conflict("ORDER_COMPLETED","签收后运单已冻结");
        if (body.version()!=current.version()) throw RewardQueries.conflict("VERSION_CONFLICT","运单已变更，请刷新");
        try {
            jdbc.update("UPDATE physical_reward_shipment SET carrier_code=?,carrier_name=?,tracking_no=?,updated_at=?,version=version+1 WHERE id=?",
                label.code(),label.name(),label.number(),Timestamp.from(clock.instant()),id);
        } catch (DuplicateKeyException e) {throw trackingConflict();}
        audit.record(admin.id(),"order.correct-shipment",orderId,body.reason());
        return ApiResponse.ok(byId(id));
    }
}
