package com.chengxinjian.catalog;

import com.chengxinjian.common.ApiResponse;
import com.chengxinjian.common.BusinessException;
import com.chengxinjian.user.UserPrincipal;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@Validated
public class CatalogSearch {
    private static final String COURSES =
        "SELECT 'course' AS kind,c.id,c.title AS label,c.summary AS summary_text,t.name AS teacher_name,c.created_at "
        + CourseCatalog.COURSE_FROM + " WHERE " + CourseCatalog.COURSE_VISIBLE;
    private static final String MEDITATIONS =
        "SELECT 'meditation' AS kind,c.id,c.title AS label,c.summary AS summary_text,t.name AS teacher_name,c.created_at "
        + PracticeAudioCatalog.FROM + " WHERE c.kind='meditation' AND " + PracticeAudioCatalog.VISIBLE;
    private static final String TEACHERS = """
        SELECT 'teacher' AS kind,t.id,t.name AS label,t.bio AS summary_text,NULL AS teacher_name,t.created_at
        FROM content_teacher t WHERE t.status='published'
        """;

    private final JdbcClient jdbc;
    private final CourseCatalog courses;
    private final PracticeAudioCatalog audio;
    private final TeacherService teachers;

    private final ObjectMapper json;

    CatalogSearch(JdbcClient jdbc,CourseCatalog courses,PracticeAudioCatalog audio,TeacherService teachers,ObjectMapper json) {
        this.json=json;
        this.jdbc=jdbc;
        this.courses=courses;
        this.audio=audio;
        this.teachers=teachers;
    }

    private record Target(String kind,String id) {}
    record Hit(String kind,Object item) {}

    record HotKeywords(List<String> keywords, Instant updatedAt) {}

    @GetMapping("/api/v1/search/hot")
    public ApiResponse<HotKeywords> hotKeywords() {
        var hot = jdbc.sql("SELECT keywords_json, updated_at FROM search_hot_config WHERE id=1")
            .query((rs, row) -> {
                try {
                    List<String> keywords = json.readValue(rs.getString("keywords_json"), new TypeReference<>() {});
                    return new HotKeywords(keywords, rs.getTimestamp("updated_at").toInstant());
                } catch (JsonProcessingException ex) {
                    throw new IllegalStateException("热词配置无法读取", ex);
                }
            }).single();
        return ApiResponse.ok(hot);
    }

    @GetMapping("/api/v1/search")
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public ApiResponse<CategoryModels.Page<Hit>> search(@AuthenticationPrincipal UserPrincipal user,
            @RequestParam @NotBlank @Size(max=80) String q, @RequestParam(defaultValue="all") String kind,
            @RequestParam(defaultValue="1") @Min(1) int page,
            @RequestParam(defaultValue="20") @Min(1) @Max(100) int pageSize) {
        String union=switch (kind) {
            case "all" -> COURSES+" UNION ALL "+MEDITATIONS+" UNION ALL "+TEACHERS;
            case "course" -> COURSES;
            case "teacher" -> TEACHERS;
            case "meditation" -> MEDITATIONS;
            case "live" -> throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE,"LIVE_SEARCH_UNAVAILABLE","直播目录尚未开放");
            default -> throw BusinessException.invalid("搜索类型无效");
        };
        String query=q.strip();
        String matches=" FROM ("+union+") catalog_hits WHERE LOCATE(LOWER(:q),LOWER(label))>0"
            +" OR LOCATE(LOWER(:q),LOWER(summary_text))>0 OR LOCATE(LOWER(:q),LOWER(teacher_name))>0";
        long total=jdbc.sql("SELECT COUNT(*)"+matches).param("q",query).query(Long.class).single();
        long offset=((long)page-1)*pageSize;
        List<Hit> items=List.of();
        if (offset<total) {
            var targets=jdbc.sql("SELECT kind,id"+matches+" ORDER BY CASE WHEN LOWER(label)=LOWER(:q) THEN 0 ELSE 1 END,"
                    +" created_at DESC,kind,id LIMIT :size OFFSET :offset")
                .param("q",query).param("size",pageSize).param("offset",offset)
                .query((r,n)->new Target(r.getString("kind"),r.getString("id"))).list();
            items=loadPage(targets,user);
        }
        return ApiResponse.ok(new CategoryModels.Page<>(items,page,pageSize,total));
    }

    private List<Hit> loadPage(List<Target> targets,UserPrincipal user) {
        Map<String,List<String>> grouped=new HashMap<>();
        for (var target:targets) grouped.computeIfAbsent(target.kind(),k->new ArrayList<>()).add(target.id());
        Map<Target,Object> items=new HashMap<>();
        grouped.forEach((kind,ids)->{
            switch (kind) {
                case "course" -> courses.searchItems(ids,user).forEach(c->items.put(new Target(kind,c.get("id").asText()),c));
                case "meditation" -> audio.searchItems(ids,user).forEach(a->items.put(new Target(kind,a.get("id").asText()),a));
                case "teacher" -> teachers.searchItems(ids,user).forEach(t->items.put(new Target(kind,t.id()),t));
                default -> throw new IllegalStateException("Unsupported catalog kind");
            }
        });
        return targets.stream().map(t->new Hit(t.kind(),Objects.requireNonNull(items.get(t)))).toList();
    }
}
