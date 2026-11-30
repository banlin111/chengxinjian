package com.chengxinjian.user;

import com.chengxinjian.auth.AdminPrincipal;
import com.chengxinjian.common.*;
import com.fasterxml.jackson.databind.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.*;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import static com.chengxinjian.user.UserModels.AgreementType;

@RestController
@RequestMapping("/api/v1/admin/agreements")
@Validated
@Transactional(isolation=Isolation.READ_COMMITTED)
public class AgreementManagement {
    private static final String VERSION="[A-Za-z0-9][A-Za-z0-9._-]{0,63}";
    record Draft(@NotNull AgreementType type,@NotNull @Pattern(regexp=VERSION) String version,
                 @NotBlank @Size(max=200) String title,@NotBlank @Size(max=12000) String content,
                 @NotNull Instant effectiveAt,Boolean testOnly) {}
    record Edit(@NotNull @Positive Integer revision,@NotBlank @Size(max=200) String title,
                @NotBlank @Size(max=12000) String content,@NotNull Instant effectiveAt) {}
    record Publish(@NotNull @Positive Integer revision,@Size(max=180) String approvalRef) {}
    record Version(String id,AgreementType type,String version,String title,String content,Instant effectiveAt,
                   boolean published,boolean testOnly,int revision,String approvalRef) {}

    private final JdbcTemplate jdbc;
    private final AgreementService agreements;
    private final CreateSnapshot snapshots;
    private final AuditService audit;
    private final ObjectMapper json;
    private final boolean approvedPublication;
    AgreementManagement(JdbcTemplate jdbc,AgreementService agreements,CreateSnapshot snapshots,AuditService audit,
                        ObjectMapper json,@Value("${AGREEMENT_APPROVED_PUBLICATION_ENABLED:false}") boolean approvedPublication) {
        this.jdbc=jdbc;this.agreements=agreements;this.snapshots=snapshots;this.audit=audit;
        this.json=json;this.approvedPublication=approvedPublication;
    }
    private static void global(AdminPrincipal admin) {
        if (!"all".equals(admin.dataScope())) throw BusinessException.forbidden();
    }
    private void access(AdminPrincipal admin,boolean test,String action) {
        global(admin);
        if (admin.permissions().contains("agreements:"+action)) return;
        if (!test || !agreements.preview() || !admin.permissions().contains("agreements:test-"+action))
            throw BusinessException.forbidden();
    }
    private static BusinessException conflict(String code,String message) {
        return new BusinessException(HttpStatus.CONFLICT,code,message);
    }
    private Version map(ResultSet r,int n) throws SQLException {
        String type=r.getString("agreement_type"),version=r.getString("version");
        String id=UUID.nameUUIDFromBytes((type+"/"+version).getBytes(StandardCharsets.UTF_8)).toString();
        return new Version(id,AgreementType.valueOf(type),version,r.getString("title"),r.getString("content"),
            r.getTimestamp("effective_at").toInstant(),r.getBoolean("published"),r.getBoolean("test_only"),
            r.getInt("revision"),r.getString("approval_ref"));
    }
    private Version get(AgreementType type,String version,boolean lock) {
        return jdbc.query("SELECT * FROM agreement_version WHERE agreement_type=? AND version=?"+(lock?" FOR UPDATE":""),this::map,
            type.name(),version).stream().findFirst().orElseThrow(BusinessException::notFound);
    }
    private static Timestamp validate(String title,String content,Instant effectiveAt,boolean testOnly) {
        if (testOnly && !title.startsWith("【仅供测试】")) throw BusinessException.invalid("测试协议标题须以【仅供测试】开头");
        if (title.chars().anyMatch(Character::isISOControl) || content.chars().anyMatch(c->Character.isISOControl(c) && c!='\n' && c!='\r' && c!='\t'))
            throw BusinessException.invalid("协议文本包含无效控制字符");
        if (effectiveAt.isBefore(Instant.ofEpochSecond(1)) || effectiveAt.isAfter(Instant.ofEpochSecond(2147483647)))
            throw BusinessException.invalid("协议生效时间超出支持范围");
        return Timestamp.from(effectiveAt.truncatedTo(ChronoUnit.MICROS));
    }
    @GetMapping
    @PreAuthorize("hasAnyAuthority('agreements:manage','agreements:publish','agreements:test-manage','agreements:test-publish')")
    ApiResponse<List<Version>> list(@AuthenticationPrincipal AdminPrincipal admin) {
        global(admin);
        boolean general=admin.permissions().contains("agreements:manage") || admin.permissions().contains("agreements:publish");
        if (!general && !agreements.preview()) throw BusinessException.forbidden();
        String filter=general?"":" WHERE test_only=TRUE";
        return ApiResponse.ok(jdbc.query("SELECT * FROM agreement_version"+filter+" ORDER BY agreement_type,effective_at DESC,version DESC",this::map));
    }
    @PostMapping
    @PreAuthorize("hasAnyAuthority('agreements:manage','agreements:test-manage')")
    ApiResponse<JsonNode> create(@AuthenticationPrincipal AdminPrincipal admin,@RequestHeader("Idempotency-Key") String key,@RequestBody @Valid Draft b) {
        boolean test=Boolean.TRUE.equals(b.testOnly());
        access(admin,test,"manage");
        return ApiResponse.ok(snapshots.admin(admin.id(),"POST /admin/agreements",key,b,id->global(admin),()->{
            var time=validate(b.title(),b.content(),b.effectiveAt(),test);
            try {
                jdbc.update("""
                    INSERT INTO agreement_version(agreement_type,version,title,content,effective_at,published,test_only)
                    VALUES (?,?,?,?,?,FALSE,?)
                    """,b.type().name(),b.version(),b.title(),b.content(),time,test);
            } catch (DuplicateKeyException e) {throw conflict("AGREEMENT_VERSION_EXISTS","该协议版本已存在");}
            var draft=get(b.type(),b.version(),false);
            audit.record(admin.id(),"agreement.create",draft.id(),null);
            return json.valueToTree(draft);
        }));
    }
    @PutMapping("/{type}/{version}")
    @PreAuthorize("hasAnyAuthority('agreements:manage','agreements:test-manage')")
    ApiResponse<Version> edit(@AuthenticationPrincipal AdminPrincipal admin,@PathVariable AgreementType type,
                              @PathVariable @Pattern(regexp=VERSION) String version,@Valid @RequestBody Edit b) {
        global(admin);
        var original=get(type,version,true);
        access(admin,original.testOnly(),"manage");
        if (original.published()) throw conflict("AGREEMENT_IMMUTABLE","已发布的协议须另建版本");
        var time=validate(b.title(),b.content(),b.effectiveAt(),original.testOnly());
        if (original.title().equals(b.title()) && original.content().equals(b.content()) && original.effectiveAt().equals(time.toInstant()))
            return ApiResponse.ok(original);
        if (original.revision()!=b.revision()) throw conflict("VERSION_CONFLICT","草稿已更新，请重新加载");
        jdbc.update("UPDATE agreement_version SET title=?,content=?,effective_at=?,revision=revision+1 WHERE agreement_type=? AND version=?",
            b.title(),b.content(),time,type.name(),version);
        audit.record(admin.id(),"agreement.edit",original.id(),null);
        return ApiResponse.ok(get(type,version,false));
    }
    @PostMapping("/{type}/{version}/publish")
    @PreAuthorize("hasAnyAuthority('agreements:publish','agreements:test-publish')")
    ApiResponse<JsonNode> publish(@AuthenticationPrincipal AdminPrincipal admin,@PathVariable AgreementType type,
            @PathVariable @Pattern(regexp=VERSION) String version,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody Publish b) {
        global(admin);
        return ApiResponse.ok(snapshots.admin(admin.id(),"POST /admin/agreements/"+type+"/"+version+"/publish",key,b,id->access(admin,get(type,version,false).testOnly(),"publish"),()->{
            jdbc.queryForObject("SELECT agreement_type FROM agreement_publication_lock WHERE agreement_type=? FOR UPDATE",String.class,type.name());
            var draft=get(type,version,true);
            access(admin,draft.testOnly(),"publish");
            if (draft.testOnly()) {
                if (!agreements.preview() && !agreements.local()) throw conflict("AGREEMENT_TEST_DISABLED","此环境不发布测试文本");
                if (b.approvalRef()!=null) throw BusinessException.invalid("测试版本无需正式批准编号");
            } else {
                if (!approvedPublication || agreements.preview()) throw conflict("AGREEMENT_PUBLICATION_DISABLED","正式协议发布尚未启用");
                if (b.approvalRef()==null || b.approvalRef().isBlank()) throw BusinessException.invalid("正式发布须提供甲方批准记录编号");
            }
            if (draft.published()) {
                if (!Objects.equals(draft.approvalRef(),b.approvalRef())) throw conflict("AGREEMENT_IMMUTABLE","批准记录已冻结");
                return json.valueToTree(draft);
            }
            if (draft.revision()!=b.revision()) throw conflict("VERSION_CONFLICT","请重新核对待发布草稿");
            if (jdbc.queryForObject("""
                SELECT COUNT(*) FROM agreement_version WHERE agreement_type=? AND test_only=? AND published=TRUE AND effective_at=?
                """,Long.class,type.name(),draft.testOnly(),Timestamp.from(draft.effectiveAt()))>0)
                throw conflict("AGREEMENT_EFFECTIVE_CONFLICT","该类协议已有版本在同一时间生效");
            jdbc.update("UPDATE agreement_version SET published=TRUE,approval_ref=?,revision=revision+1 WHERE agreement_type=? AND version=?",
                b.approvalRef(),type.name(),version);
            audit.record(admin.id(),draft.testOnly()?"agreement.publish-test":"agreement.publish-approved",draft.id(),b.approvalRef());
            return json.valueToTree(get(type,version,false));
        }));
    }
}
