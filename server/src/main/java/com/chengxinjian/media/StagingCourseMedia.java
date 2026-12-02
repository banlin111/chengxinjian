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
import java.util.Map;
import java.util.HashMap;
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

/** Fixed, fingerprinted media installed by the staging operator. No request supplies a file path. */
@RestController
@Profile("staging-agreements")
@ConditionalOnProperty(name="app.demo-course.enabled", havingValue="true")
public class StagingCourseMedia {
    public static final String OBJECT_KEY = "demo/flower-observation/course.mp4";
    public static final String ROUTE = "/media/demo/flower-observation";
    private static final String ORIGIN = "https://api.chengxinjian.com";
    private static final String SHA256 = "44b682a3f59072ed112ef36ad9f668e51c02506567cfee0858f7a7ff59588149";
    public static final String AUDIO_ROUTE = "/media/demo/practice-audio";
    private static final Map<String,String> AUDIO = Map.of(
        "demo/practice/swale.mp3", "d752f90f5ee89bfb6535460ae95acb474f1697ea2144bee7d5a5f10f4d34275f",
        "demo/practice/rain.mp3", "afc8ac644dffba84a7cedce2e6d0bcc8bf5a220eb870627d41763467e7360526",
        "demo/practice/breath.mp3", "0be073e88f6d147735cb55d9f4d80322d405cf3eee1f0ff8658a36397e519c9b");
    private final Map<String,ByteArrayResource> files = new HashMap<>();
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public StagingCourseMedia(JdbcTemplate jdbc, Clock clock,
            @Value("${app.demo-course.file:/run/cxj-course-demo/course.mp4}") Path file,
            @Value("${app.demo-audio.enabled:false}") boolean audioEnabled,
            @Value("${app.demo-audio.directory:/run/cxj-practice-demo}") Path audioDir) throws Exception {
        files.put(OBJECT_KEY, verified(file, 853880, SHA256));
        if (audioEnabled) {
            for (var entry : AUDIO.entrySet()) {
                var name = Path.of(entry.getKey()).getFileName();
                files.put(entry.getKey(), verified(audioDir.resolve(name), 360847, entry.getValue()));
            }
        }
        this.jdbc = jdbc;
        this.clock = clock;
    }

    private static ByteArrayResource verified(Path file, int size, String expected) throws Exception {
        if (Files.isSymbolicLink(file) || Files.size(file) != size) throw new IllegalStateException("Wrong staging file size or type");
        byte[] bytes = Files.readAllBytes(file);
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        if (!expected.equals(digest)) throw new IllegalStateException("Wrong staging media digest");
        return new ByteArrayResource(bytes);
    }

    public static boolean handles(String object) { return OBJECT_KEY.equals(object) || AUDIO.containsKey(object); }

    public String issue(String object, String playbackId, String operation, String requestKey) {
        if (!files.containsKey(object)) throw new BusinessException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                "MEDIA_UNAVAILABLE", "演示音源尚未安装");
        return url(OBJECT_KEY.equals(object) ? ROUTE : AUDIO_ROUTE, UUID.fromString(playbackId), operation,
                UUID.fromString(requestKey), TokenSecrets.generate());
    }

    private String url(String route, UUID playback, String operation, UUID key, String token) {
        return ORIGIN + route + "?playback=" + playback + "&operation=" + operation + "&key=" + key + "&token=" + token;
    }

    @GetMapping({ROUTE,AUDIO_ROUTE})
    public ResponseEntity<ByteArrayResource> read(jakarta.servlet.http.HttpServletRequest request,
            @RequestParam(required=false) UUID playback, @RequestParam(required=false) String operation,
            @RequestParam(required=false) UUID key, @RequestParam(required=false) String token) {
        if (playback == null || key == null || token == null || token.length() != 43
                || !("create".equals(operation) || "renew".equals(operation)))
            throw BusinessException.notFound();
        // The standard create/renew transaction persists this opaque capability only after authorization.
        record Asset(String url, String object) {}
        var assets = jdbc.query("""
            SELECT s.response_json->>'$.url', a.object_key FROM playback_ticket_snapshot s
            JOIN lesson_playback p ON p.id=s.playback_id JOIN media_asset a ON a.id=p.asset_id
            WHERE s.playback_id=? AND s.operation=? AND s.idempotency_key=? AND s.expires_at>?
            AND a.review_status='approved' AND a.status='ready'
            """, (r,n) -> new Asset(r.getString(1),r.getString(2)), playback.toString(), operation,
                key.toString(), Timestamp.from(clock.instant()));
        if (assets.size() != 1) throw BusinessException.notFound();
        Asset asset = assets.getFirst();
        boolean video = OBJECT_KEY.equals(asset.object());
        String route = video ? ROUTE : AUDIO_ROUTE;
        if (!route.equals(request.getServletPath()) || !files.containsKey(asset.object()) ||
                !TokenSecrets.equal(asset.url(), url(route, playback, operation, key, token))) throw BusinessException.notFound();
        return ResponseEntity.ok().contentType(MediaType.valueOf(video ? "video/mp4" : "audio/mpeg"))
                .cacheControl(CacheControl.noStore()).body(files.get(asset.object()));
    }
}
