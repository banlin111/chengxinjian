package com.chengxinjian.rewards;

import com.chengxinjian.auth.AdminPrincipal;
import com.chengxinjian.catalog.CategoryModels.Page;
import com.chengxinjian.common.*;
import com.chengxinjian.user.UserPrincipal;
import jakarta.validation.constraints.*;
import java.sql.*;
import java.time.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.transaction.annotation.Isolation;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@Validated
public class PhysicalOrders {
    record Item(String kind,String claimId) {}
    record Order(String id,int version,Instant createdAt,Instant updatedAt,String orderNo,String kind,String title,
                 int totalFen,int paidFen,String currency,String status,String refundStatus,String paymentChannel,String providerRoute,
                 Instant paymentExpiresAt,Instant paidAt,Item item,List<String> entitlementIds,String shipmentId,List<String> allowedActions) {}
    record Address(String recipient,String phone,String provinceCode,String cityCode,String districtCode,String detail,boolean isDefault) {}
    private final JdbcTemplate jdbc;
    private final AuditService audit;

    private static final String ORDERS=FulfillmentState.withShipment("physical_reward_order");
    private final Clock clock;
    private final CreateSnapshot snapshots;
    private final ObjectMapper json;

    PhysicalOrders(JdbcTemplate jdbc,AuditService audit,Clock clock,CreateSnapshot snapshots,ObjectMapper json) {
        this.jdbc=jdbc;this.audit=audit;this.clock=clock;this.snapshots=snapshots;this.json=json;
    }

    private Order row(ResultSet r,int n) throws SQLException {
        String id=r.getString("id");
        Instant time=r.getTimestamp("created_at").toInstant();
        var state=FulfillmentState.read(r);
        return new Order(id,state.version(),time,state.updated(),id,"reward_physical",r.getString("title"),r.getInt("total_fen"),r.getInt("paid_fen"),
            "CNY",state.received()?"completed":"fulfilling","none","none",null,null,null,new Item("reward",id),List.of(),state.shipmentId(),state.actions());
    }

    @GetMapping("/orders/{id}")
    ApiResponse<Order> one(@AuthenticationPrincipal UserPrincipal user,@PathVariable String id) {
        return ApiResponse.ok(lookup(id,user.id()));
    }

    private Order lookup(String id,String user) {
        return jdbc.query("SELECT r.*"+ORDERS+"WHERE r.id=? AND r.user_id=?",this::row,id,user)
            .stream().findFirst().orElseThrow(BusinessException::notFound);
    }

    @PostMapping("/orders/{id}/confirm-receipt")
    @Transactional(isolation=Isolation.READ_COMMITTED)
    ApiResponse<Order> receive(@AuthenticationPrincipal UserPrincipal user,@PathVariable @Size(max=36) String id,
                                @RequestHeader("Idempotency-Key") String key) {
        snapshots.user(user.id(),"POST /orders/"+id+"/confirm-receipt",key,id,()->{
            if (jdbc.queryForList("SELECT id FROM physical_reward_order WHERE id=? AND user_id=? FOR UPDATE",String.class,id,user.id()).isEmpty())
                throw BusinessException.notFound();
            var order=lookup(id,user.id());
            if (order.shipmentId()==null) throw RewardQueries.conflict("ORDER_NOT_SHIPPED","订单尚未登记发货");
            var now=Timestamp.from(clock.instant());
            jdbc.update("UPDATE physical_reward_shipment SET received_at=?,updated_at=?,version=version+1 WHERE order_id=? AND received_at IS NULL",now,now,id);
            return json.createObjectNode().put("id",id);
        });
        return ApiResponse.ok(lookup(id,user.id()));
    }

    @GetMapping("/me/orders")
    ApiResponse<Page<Order>> mine(@AuthenticationPrincipal UserPrincipal user,
            @RequestParam(required=false) @Pattern(regexp="membership|course|reward_physical|reward_course") String kind,
            @RequestParam(required=false) @Pattern(regexp="pending_payment|paid|fulfilling|completed|cancelled|closed") String status,
            @RequestParam(required=false) @Pattern(regexp="none|requested|approved|processing|succeeded|rejected|failed|external_pending") String refundStatus,
            @RequestParam(defaultValue="1") @Min(1) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int pageSize) {
        if (kind!=null && !"reward_physical".equals(kind) || status!=null && !"fulfilling".equals(status) && !"completed".equals(status) || refundStatus!=null && !"none".equals(refundStatus))
            return ApiResponse.ok(new Page<>(List.of(),page,pageSize,0));
        String from=ORDERS+"WHERE r.user_id=?";
        if ("completed".equals(status)) from+=" AND r.received_at IS NOT NULL";
        if ("fulfilling".equals(status)) from+=" AND r.received_at IS NULL";
        return ApiResponse.ok(RewardQueries.page(jdbc,from,List.of(user.id()),this::row,page,pageSize));
    }

    private Address snapshot(String where,String... args) {
        return jdbc.query("SELECT recipient,phone,province_code,city_code,district_code,detail,was_default FROM physical_reward_order WHERE "+where,
            (r,n)->new Address(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getString(5),r.getString(6),r.getBoolean(7)),
            (Object[])args).stream().findFirst().orElseThrow(BusinessException::notFound);
    }

    @GetMapping("/orders/{id}/shipping-address")
    ApiResponse<Address> address(@AuthenticationPrincipal UserPrincipal user,@PathVariable String id) {
        return ApiResponse.ok(snapshot("id=? AND user_id=?",id,user.id()));
    }

    @GetMapping("/admin/orders/{id}/shipping-address")
    @PreAuthorize("hasAuthority('orders:read-address')")
    @Transactional
    ApiResponse<Address> fulfillmentAddress(@AuthenticationPrincipal AdminPrincipal admin,@PathVariable String id) {
        RewardQueries.global(admin);
        var address=snapshot("id=?",id);
        audit.record(admin.id(),"order.read-shipping-address",id,null);
        return ApiResponse.ok(address);
    }
}
