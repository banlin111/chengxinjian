package com.chengxinjian.media;

import com.chengxinjian.auth.TokenSecrets;
import com.chengxinjian.common.BusinessException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** A single operator-installed CC0 clip. All other objects continue to use private COS storage. */
@RestController
@Profile("staging-agreements")
@ConditionalOnProperty(name="app.demo-course.enabled", havingValue="true")
public class StagingCourseMedia {
    public static final String OBJECT_KEY = "demo/flower-observation/course.mp4";
    public static final String ROUTE = "/media/demo/flower-observation";
    private static final String ORIGIN = "https://api.chengxinjian.com";
    private static final String SHA256 = "44b682a3f59072ed112ef36ad9f668e51c02506567cfee0858f7a7ff59588149";
    private final ByteArrayResource clip;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public StagingCourseMedia(JdbcTemplate jdbc, Clock clock,
            @Value("${app.demo-course.file:/run/cxj-course-demo/course.mp4}") Path file) throws Exception {
        if (Files.size(file) != 853880) throw new IllegalStateException("Incorrect demo video size");
        byte[] bytes = Files.readAllBytes(file);
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        if (!SHA256.equals(digest)) throw new IllegalStateException("Incorrect demo video digest");
        this.clip = new ByteArrayResource(bytes);
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public String issue(String playbackId, String operation, String requestKey) {
        return url(UUID.fromString(playbackId), operation, UUID.fromString(requestKey), TokenSecrets.generate());
    }

    private String url(UUID playback, String operation, UUID key, String token) {
        return ORIGIN + ROUTE + "?playback=" + playback + "&operation=" + operation + "&key=" + key + "&token=" + token;
    }

    @GetMapping(ROUTE)
    public ResponseEntity<ByteArrayResource> read(@RequestParam(required=false) UUID playback, @RequestParam(required=false) String operation,
            @RequestParam(required=false) UUID key, @RequestParam(required=false) String token) {
        if (playback == null || key == null || token == null || token.length() != 43
                || !("create".equals(operation) || "renew".equals(operation)))
            throw BusinessException.notFound();
        // The standard create/renew transaction persists this opaque capability only after authorization.
        var urls = jdbc.queryForList("""
            SELECT s.response_json->>'$.url' FROM playback_ticket_snapshot s
            JOIN lesson_playback p ON p.id=s.playback_id JOIN media_asset a ON a.id=p.asset_id
            WHERE s.playback_id=? AND s.operation=? AND s.idempotency_key=? AND s.expires_at>?
            AND a.object_key=? AND a.review_status='approved' AND a.status='ready'
            """, String.class, playback.toString(), operation, key.toString(), Timestamp.from(clock.instant()), OBJECT_KEY);
        if (urls.size() != 1 || !TokenSecrets.equal(urls.getFirst(), url(playback, operation, key, token)))
            throw BusinessException.notFound();
        return ResponseEntity.ok().contentType(MediaType.valueOf("video/mp4")).cacheControl(CacheControl.noStore()).body(clip);
    }
}
