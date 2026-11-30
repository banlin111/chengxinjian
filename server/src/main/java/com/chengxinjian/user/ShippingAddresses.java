package com.chengxinjian.user;

import com.chengxinjian.auth.AdminAuthController.OK;
import com.chengxinjian.common.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/me/addresses")
@Transactional(isolation=Isolation.READ_COMMITTED)
public class ShippingAddresses {
    record Input(@NotBlank @Size(max=64) @Pattern(regexp="[^\\p{Cntrl}]+") String recipient,
                 @NotNull @Pattern(regexp="1[3-9][0-9]{9}") String phone,
                 @NotNull @Pattern(regexp="[0-9]{6}") String provinceCode,
                 @NotNull @Pattern(regexp="[0-9]{6}") String cityCode,
                 @NotNull @Pattern(regexp="[0-9]{6}") String districtCode,
                 @NotBlank @Size(max=256) @Pattern(regexp="[^\\p{Cntrl}]+") String detail,
                 @NotNull Boolean isDefault,@Positive Integer version) {}
    record Address(String id,String recipient,String phone,String provinceCode,String cityCode,String districtCode,
                   String detail,boolean isDefault,int version,Instant createdAt,Instant updatedAt) {}

    private final JdbcTemplate jdbc;
    private final UserService users;
    private final CreateSnapshot snapshots;
    private final ObjectMapper json;
    private final Clock clock;

    ShippingAddresses(JdbcTemplate jdbc,UserService users,CreateSnapshot snapshots,ObjectMapper json,Clock clock) {
        this.jdbc=jdbc;
        this.users=users;
        this.snapshots=snapshots;
        this.json=json;
        this.clock=clock;
    }

    private static final RowMapper<Address> ROW=(r,n)->new Address(r.getString("id"),r.getString("recipient"),
        r.getString("phone"),r.getString("province_code"),r.getString("city_code"),r.getString("district_code"),
        r.getString("detail"),r.getInt("default_slot")==1,r.getInt("version"),r.getTimestamp("created_at").toInstant(),
        r.getTimestamp("updated_at").toInstant());

    @GetMapping
    public ApiResponse<List<Address>> list(@AuthenticationPrincipal UserPrincipal user) {
        return ApiResponse.ok(jdbc.query("""
            SELECT * FROM user_shipping_address WHERE user_id=?
            ORDER BY default_slot DESC, created_at DESC, id
            """,ROW,user.id()));
    }

    private Optional<Address> find(String user,String id) {
        return jdbc.query("SELECT * FROM user_shipping_address WHERE user_id=? AND id=?",ROW,user,id).stream().findFirst();
    }

    private void clearPreviousDefault(String user,Timestamp now) {
        jdbc.update("""
            UPDATE user_shipping_address SET default_slot=NULL,version=version+1,updated_at=?
            WHERE user_id=? AND default_slot=1
            """,now,user);
    }

    @PostMapping
    public ApiResponse<Address> create(@AuthenticationPrincipal UserPrincipal user,@RequestHeader("Idempotency-Key") String key,
                                       @Valid @RequestBody Input input) {
        if (input.version()!=null) throw BusinessException.invalid("新增地址不传 version");
        users.requireActive(user.id(),true);
        // Keep only a pointer in the replay ledger. Deletion must not leave a second readable address there.
        var pointer=snapshots.userSensitive(user.id(),"POST /me/addresses",key,input,()->{
            var now=Timestamp.from(clock.instant());
            String id=UUID.randomUUID().toString();
            if (input.isDefault()) clearPreviousDefault(user.id(),now);
            jdbc.update("""
                INSERT INTO user_shipping_address(id,user_id,recipient,phone,province_code,city_code,district_code,
                    detail,default_slot,version,created_at,updated_at) VALUES (?,?,?,?,?,?,?,?,?,1,?,?)
                """,id,user.id(),input.recipient(),input.phone(),input.provinceCode(),input.cityCode(),input.districtCode(),
                input.detail(),input.isDefault()?1:null,now,now);
            return json.createObjectNode().put("id",id);
        });
        return ApiResponse.ok(find(user.id(),pointer.path("id").asText()).orElseThrow(()->
            new BusinessException(HttpStatus.GONE,"ADDRESS_DELETED","该请求创建的地址已删除")));
    }

    @PutMapping("/{id}")
    public ApiResponse<Address> update(@AuthenticationPrincipal UserPrincipal user,@PathVariable String id,@Valid @RequestBody Input input) {
        if (input.version()==null) throw BusinessException.invalid("修改地址须提供 version");
        users.requireActive(user.id(),true);
        var previous=find(user.id(),id).orElseThrow(BusinessException::notFound);
        if (previous.version()!=input.version()) throw new BusinessException(HttpStatus.CONFLICT,"VERSION_CONFLICT","地址已更新，请刷新");
        var now=Timestamp.from(clock.instant());
        if (input.isDefault() && !previous.isDefault()) clearPreviousDefault(user.id(),now);
        jdbc.update("""
            UPDATE user_shipping_address SET recipient=?,phone=?,province_code=?,city_code=?,district_code=?,detail=?,
                default_slot=?,version=version+1,updated_at=? WHERE user_id=? AND id=?
            """,input.recipient(),input.phone(),input.provinceCode(),input.cityCode(),input.districtCode(),input.detail(),
            input.isDefault()?1:null,now,user.id(),id);
        return ApiResponse.ok(find(user.id(),id).orElseThrow());
    }

    @DeleteMapping("/{id}")
    public ApiResponse<OK> delete(@AuthenticationPrincipal UserPrincipal user,@PathVariable String id) {
        users.requireActive(user.id(),true);
        if (jdbc.update("DELETE FROM user_shipping_address WHERE user_id=? AND id=?",user.id(),id)==0)
            throw BusinessException.notFound();
        return ApiResponse.ok(new OK(true));
    }
}
