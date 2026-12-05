package com.chengxinjian;

import com.chengxinjian.media.MediaStorage;
import com.chengxinjian.user.UserSessionService;
import com.chengxinjian.user.WechatPhoneGateway;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.Timestamp;
import java.time.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"RECORDING_REWARDS_ENABLED=true","PHYSICAL_REWARDS_ENABLED=true",
    "spring.datasource.url=${TEST_DB_URL:jdbc:h2:mem:courses;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1}",
    "spring.datasource.username=${TEST_DB_USERNAME:sa}","spring.datasource.password=${TEST_DB_PASSWORD:}",
    "spring.datasource.driver-class-name=${TEST_DB_DRIVER:org.h2.Driver}",
    "app.auth.bootstrap-username=integration-admin","app.auth.bootstrap-password=integration-password-12345",
    "app.auth.local-captcha-ticket=integration-captcha-ticket-12345"})
@AutoConfigureMockMvc
@ActiveProfiles("local")
class CourseIntegrationTest {
    private static final String ADMIN="/api/v1/admin/content/";
    private static final String PLAY="/api/v1/playbacks";
    static class CourseClock extends Clock {
        Instant fixed;
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return fixed == null ? Clock.system(zone) : Clock.fixed(fixed,zone); }
        public Instant instant() { return fixed == null ? Instant.now() : fixed; }
    }
    @TestConfiguration static class TimeConfig {
        @Bean @Primary CourseClock courseClock() { return new CourseClock(); }
    }
    @Test
    void publicHotSearchPreservesEditorialOrderAndRevisionTime() throws Exception {
        String path = "/api/v1/search/hot";
        assertThat(http(get(path), null, null, 200).get("keywords").size()).isZero();
        var revision = Instant.parse("2026-12-05T02:03:04Z");
        var previous = jdbc.queryForObject("SELECT updated_at FROM search_hot_config WHERE id=1", Timestamp.class);
        try {
            jdbc.update("UPDATE search_hot_config SET keywords_json=?,updated_at=? WHERE id=1",
                "[\"花间静观\",\"颂钵呼吸\"]", Timestamp.from(revision));
            var hot = http(get(path), null, null, 200);
            assertThat(hot.get("keywords")).isEqualTo(json.valueToTree(List.of("花间静观","颂钵呼吸")));
            assertThat(Instant.parse(hot.get("updatedAt").asText())).isEqualTo(revision);
            assertThat(http(get(path), user, null, 200)).isEqualTo(hot);
        } finally {
            jdbc.update("UPDATE search_hot_config SET keywords_json='[]',updated_at=? WHERE id=1", previous);
        }
    }

    @Autowired CourseClock clock;
    @AfterEach void restoreTime() { clock.fixed=null; }
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired UserSessionService sessions;
    @MockitoBean MediaStorage storage;
    @MockitoBean WechatPhoneGateway phoneGateway;
    String admin,user,uid,teacher,category,cover,audio;
    static String id() { return UUID.randomUUID().toString(); }
    JsonNode http(MockHttpServletRequestBuilder req,String token,Object body,int expected) throws Exception {
        if (token!=null) req.header("Authorization","Bearer "+token);
        if (body!=null) req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body));
        var response=mvc.perform(req).andExpect(status().is(expected)).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).get("data");
    }
    JsonNode create(String resource,Object body) throws Exception {
        return http(post(ADMIN+resource).header("Idempotency-Key",id()),admin,body,200);
    }
    String asset(String owner,String purpose,String type,String review,Integer duration) {
        String id=id();var now=Timestamp.from(Instant.now());
        jdbc.update("""
            INSERT INTO media_asset(id,purpose,filename,mime_type,size_bytes,duration_seconds,sha256,object_key,status,review_status,owner_admin_id,public_url,created_at,updated_at)
            VALUES (?,?,?, ?,20,?,?,?,'ready',?,?,?,?,?)
            """,id,purpose,"fixture",type,duration,"a".repeat(64),"validated/"+id+"/source",review,owner,
            "cover".equals(purpose)?"https://fixture.example/"+id:null,now,now);
        return id;
    }
    @BeforeEach void setup() throws Exception {
        CourseFixtures.clear(jdbc);
        jdbc.update("UPDATE admin_account SET enabled=TRUE,teacher_id=NULL,data_scope='all' WHERE username='integration-admin'");
        jdbc.update("DELETE FROM login_throttle");
        for (String p:List.of("content:read","content:write")) jdbc.update("INSERT INTO admin_role_permission(role_id,permission_code) SELECT 'role-content-manager',? WHERE NOT EXISTS(SELECT 1 FROM admin_role_permission WHERE role_id='role-content-manager' AND permission_code=?)",p,p);
        admin=http(post("/api/v1/admin/auth/login"),null,Map.of("username","integration-admin","password","integration-password-12345","captchaTicket","integration-captcha-ticket-12345"),200).get("accessToken").asText();
        String owner=jdbc.queryForObject("SELECT id FROM admin_account WHERE username='integration-admin'",String.class);
        teacher=create("teachers",json.createObjectNode().put("name","讲师").putNull("avatarAssetId").put("bio","简介").putNull("userId").put("status","published").set("credentials",json.createArrayNode())).get("id").asText();
        category=create("categories",Map.of("name","课程","kind","course","sort",0,"status","published")).get("id").asText();
        cover=asset(owner,"cover","image/jpeg","approved",null); audio=asset(owner,"course_media","audio/mp4","approved",60);
        uid=id();var now=Timestamp.from(Instant.now());
        jdbc.update("INSERT INTO app_user(id,nickname,status,version,created_at,updated_at,last_login_at) VALUES (?,'课程用户','active',1,?,?,?)",uid,now,now,now);
        user=sessions.create(uid).accessToken();
        when(storage.preview(anyString(),any())).thenAnswer(i->"https://private.example/"+i.getArgument(0));
    }
    ObjectNode course(String policy) {
        return json.createObjectNode().put("title","课程").put("summary","简介").put("description","说明")
            .put("coverAssetId",cover).put("categoryId",category).put("teacherId",teacher).put("difficulty","beginner")
            .put("priceFen",policy.contains("purchase")?100:0).putNull("originalPriceFen").put("accessPolicy",policy).put("status","published");
    }
    ObjectNode lesson(String course,int trial) {
        return json.createObjectNode().put("courseId",course).put("title","第一课").put("sort",1).put("assetId",audio).put("trialSeconds",trial).put("status","published");
    }
    JsonNode play(String lesson,String key,int expected) throws Exception {
        return http(post(PLAY).header("Idempotency-Key",key),user,Map.of("target",Map.of("kind","lesson","id",lesson),"platform","wechat_ios"),expected);
    }
    @Test void profileEditsAndAvatarPublicationFollowOwnershipAndReview() throws Exception {
        String me="/api/v1/me",queue="/api/v1/admin/profile-avatars/pending";
        jdbc.update("INSERT INTO user_settings(user_id,settings_json) VALUES (?,?)",uid,
            json.writeValueAsString(com.chengxinjian.user.UserModels.Settings.defaults()));
        JsonNode before=http(get(me),user,null,200);
        http(patch(me),null,Map.of("nickname","昵称"),401);
        http(patch(me),admin,Map.of("nickname","昵称"),403);
        http(patch(me),user,Map.of(),400);
        http(patch(me),user,Map.of("nickname","  "),400);
        http(patch(me),user,Map.of("nickname","字".repeat(33)),400);
        http(put(me+"/profile"),user,json.createObjectNode().putNull("nickname"),400);
        http(patch(me),user,Map.of("nickname","新名","avatarAssetId",cover),404);
        assertThat(http(get(me),user,null,200)).isEqualTo(before);
        var updated=http(put(me+"/profile"),user,Map.of("nickname","  静观  "),200);
        assertThat(updated.path("nickname").asText()).isEqualTo("静观");
        assertThat(http(patch(me),user,Map.of("nickname","静观"),200)).isEqualTo(updated);
        int oldVersion=before.path("profileVersion").asInt();
        http(put(me+"/profile"),user,Map.of("nickname","旧请求","version",oldVersion),409);
        assertThat(http(put(me+"/profile"),user,Map.of("nickname","静观","version",oldVersion),200)).isEqualTo(updated);
        String owner=jdbc.queryForObject("SELECT id FROM admin_account WHERE username='integration-admin'",String.class);
        String avatar=asset(owner,"avatar","image/png","pending",null);
        String next=asset(owner,"avatar","image/png","pending",null);
        jdbc.update("UPDATE media_asset SET owner_user_id=?,owner_admin_id=NULL WHERE id IN (?,?)",uid,avatar,next);
        var review="/api/v1/admin/assets/"+avatar+"/review";
        jdbc.update("INSERT INTO admin_role_permission SELECT 'role-content-manager','moderation:review' WHERE NOT EXISTS (SELECT 1 FROM admin_role_permission WHERE role_id='role-content-manager' AND permission_code='moderation:review')");
        try {
            http(post("/api/v1/admin/assets/"+avatar+"/preview"),admin,null,403);
            assertThat(http(patch(me),user,Map.of("avatarAssetId",avatar),200).path("avatarUrl").isNull()).isTrue();
            assertThat(http(get(queue),admin,null,200).at("/items/0/id").asText()).isEqualTo(avatar);
            http(get(queue),user,null,401);
            http(post("/api/v1/admin/assets/"+avatar+"/preview"),admin,null,200);
            http(get("/media/images/"+avatar),null,null,404);
            doAnswer(inv->{
                javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(1,1,java.awt.image.BufferedImage.TYPE_INT_RGB),
                    "png",inv.getArgument(1,java.nio.file.Path.class).toFile());
                return null;
            }).when(storage).download(anyString(),any(),anyLong(),anyString());
            http(put(review),admin,Map.of("decision","approve","reason","照片已审核","version",1),200);
            assertThat(http(get(me),user,null,200).path("avatarUrl").asText()).endsWith("/media/images/"+avatar);
            mvc.perform(get("/media/images/"+avatar)).andExpect(status().isOk()).andExpect(content().contentType("image/jpeg"));
            http(put(review),admin,Map.of("decision","reject","reason","撤审","version",2),200);
            assertThat(http(get(me),user,null,200).path("avatarUrl").isNull()).isTrue();
            http(get("/media/images/"+avatar),null,null,404);
            http(put(review),admin,Map.of("decision","approve","reason","重新审核","version",3),200);
            http(put(me+"/profile"),user,Map.of("avatarAssetId",next),200);
            http(get("/media/images/"+avatar),null,null,404);
            http(post("/api/v1/admin/assets/"+avatar+"/preview"),admin,null,403);
        } finally {
            jdbc.update("DELETE FROM admin_role_permission WHERE role_id='role-content-manager' AND permission_code='moderation:review'");
            jdbc.update("DELETE FROM editorial_image WHERE asset_id=?",avatar);
            jdbc.update("DELETE FROM media_asset WHERE id IN (?,?)",avatar,next);
        }
    }

    @Test void searchCombinesVisibleKindsBeforePagingAndUsesPublishedViews() throws Exception {
        String word="静观"+teacher;
        jdbc.update("UPDATE content_teacher SET name=? WHERE id=?",word,teacher);
        var courseId=create("courses",course("purchase").put("title","花间%_!")).path("id").asText();
        create("courses",course("free").put("title",word).put("status","draft"));
        var input=soundInput("meditation","member","approved");
        var meditation=create("meditations",input).path("id").asText();
        var query=get("/api/v1/search").param("q"," "+word+" ");
        http(put("/api/v1/me/follows/"+teacher),user,Map.of("followed",true),200);
        var results=http(query,user,null,200);
        assertThat(results.path("total").asInt()).isEqualTo(3);
        assertThat(results.at("/items/0/kind").asText()).isEqualTo("teacher");
        assertThat(results.at("/items/0/item")).isEqualTo(http(get("/api/v1/teachers/"+teacher),user,null,200));
        assertThat(results.at("/items/0/item/followed").asBoolean()).isTrue();
        for (int index=0;index<3;index++) {
            var page=http(get("/api/v1/search").param("q",word).param("pageSize","1").param("page",""+(index+1)),user,null,200);
            assertThat(page.path("total").asInt()).isEqualTo(3);
            assertThat(page.at("/items/0")).isEqualTo(results.path("items").get(index));
        }
        assertThat(http(get("/api/v1/search").param("q",word).param("page","4").param("pageSize","1"),user,null,200)
            .path("items").size()).isZero();
        var onlyCourse=http(get("/api/v1/search").param("q","%_!").param("kind","course"),null,null,200);
        assertThat(onlyCourse.path("total").asInt()).isOne();
        assertThat(onlyCourse.at("/items/0/item")).isEqualTo(http(get("/api/v1/courses/"+courseId),null,null,200));
        var onlyAudio=http(get("/api/v1/search").param("q",word).param("kind","meditation"),user,null,200);
        assertThat(onlyAudio.at("/items/0/item")).isEqualTo(http(get("/api/v1/meditations/"+meditation),user,null,200));
        jdbc.update("UPDATE media_asset SET review_status='rejected' WHERE id=?",input.path("assetId").asText());
        assertThat(http(get("/api/v1/search").param("q",word),null,null,200).path("total").asInt()).isEqualTo(2);
        jdbc.update("UPDATE media_asset SET review_status='rejected' WHERE id=?",cover);
        var remaining=http(get("/api/v1/search").param("q",word),null,null,200);
        assertThat(remaining.path("total").asInt()).isOne();
        assertThat(remaining.at("/items/0/item/followed").asBoolean()).isFalse();
        jdbc.update("UPDATE content_teacher SET status='archived' WHERE id=?",teacher);
        assertThat(http(get("/api/v1/search").param("q",word),null,null,200).path("total").asInt()).isZero();
    }

    @Test void searchValidatesInputsAndReportsUnavailableLiveCatalog() throws Exception {
        String url="/api/v1/search";
        http(get(url),null,null,400);
        http(get(url).param("q","  "),null,null,400);
        http(get(url).param("q","课".repeat(81)),null,null,400);
        http(get(url).param("q","花").param("kind","noise"),null,null,400);
        http(get(url).param("q","花").param("pageSize","101"),null,null,400);
        http(get(url).param("q","花").param("page","0"),null,null,400);
        mvc.perform(get(url).param("q","花").param("kind","live")).andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.code").value("LIVE_SEARCH_UNAVAILABLE"));
        http(get(url).param("q","花"),"invalid-ticket",null,401);
        http(get(url).param("q","花"),admin,null,403);
    }

    @Test void homeFeedsMobileCardsWithoutExposingHiddenContent() throws Exception {
        String home="/api/v1/home";
        var empty=http(get(home),null,null,200);
        assertThat(empty.path("recommendedCourses").isEmpty()).isTrue();
        assertThat(empty.path("continueLearning").isNull()).isTrue();
        var older=create("courses",course("free").put("title","早课")).path("id").asText();
        var newer=create("courses",course("purchase").put("title","新课")).path("id").asText();
        create("courses",course("free").put("status","draft"));
        var data=http(get(home),null,null,200);
        assertThat(data.path("recommendedCourses").size()).isEqualTo(1);
        assertThat(data.at("/recommendedCourses/0/id").asText()).isEqualTo(newer);
        assertThat(data.at("/recommendedCourses/0/access/allowed").asBoolean()).isFalse();
        assertThat(data.path("newCourses").size()).isEqualTo(1);
        assertThat(data.at("/newCourses/0/id").asText()).isEqualTo(older);
        jdbc.update("UPDATE media_asset SET review_status='rejected' WHERE id=?",cover);
        assertThat(http(get(home),null,null,200).path("recommendedCourses").size()).isZero();
        http(get(home),"invalid-ticket",null,401);
        http(get(home),admin,null,403);
    }

    @Test void catalogProjectsPublishedLessonsAndEnforcesParentReferences() throws Exception {
        String c=create("courses",course("free")).get("id").asText();
        create("lessons",lesson(c,0)); create("lessons",lesson(c,0).put("status","draft"));
        var list=http(get("/api/v1/courses").param("minSeconds","60").param("teacherId",teacher),null,null,200);
        var item=list.at("/items/0");
        assertThat(item.get("totalSeconds").asInt()).isEqualTo(60); assertThat(item.get("lessonCount").asInt()).isEqualTo(1);
        assertThat(item.has("coverAssetId")).isFalse();
        var lessons=http(get("/api/v1/courses/"+c+"/lessons"),null,null,200);
        assertThat(lessons.get("total").asInt()).isEqualTo(1); assertThat(lessons.at("/items/0").has("assetId")).isFalse();
        var archive=Map.of("version",1,"reason","撤下");
        http(delete(ADMIN+"teachers/"+teacher),admin,archive,409); http(delete(ADMIN+"categories/"+category),admin,archive,409);
        http(put(ADMIN+"categories/"+category),admin,Map.of("name","噪音","kind","noise","sort",1,"status","published","version",1),409);
        http(delete(ADMIN+"courses/"+c),admin,archive,200);
        http(get("/api/v1/courses/"+c),null,null,404);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM content_reference_history WHERE course_id=?",Long.class,c)).isEqualTo(3);
    }
    @Test void retriesPreserveSnapshotAndCannotReplayAfterTeacherReassignment() throws Exception {
        String key=id(); var body=course("purchase"); var req=post(ADMIN+"courses").header("Idempotency-Key",key);
        var first=http(req,admin,body,200); String c=first.get("id").asText();
        http(put(ADMIN+"courses/"+c),admin,body.deepCopy().put("title","已改").put("version",1),200);
        assertThat(http(req,admin,body,200)).isEqualTo(first);
        http(req,admin,body.deepCopy().put("priceFen",101),409);
        http(put(ADMIN+"courses/"+c),admin,body.deepCopy().put("version",1),409);
        jdbc.update("UPDATE admin_account SET data_scope='own_content',teacher_id=? WHERE username='integration-admin'",teacher);
        String other=id(); var now=Timestamp.from(Instant.now());
        jdbc.update("INSERT INTO content_teacher(id,name,bio,credentials_json,status,created_at,updated_at) VALUES (?,'他人','','[]','published',?,?)",other,now,now);
        http(put(ADMIN+"courses/"+c),admin,body.deepCopy().put("version",2).put("teacherId",other),403);
        jdbc.update("UPDATE content_course SET teacher_id=? WHERE id=?",other,c);
        http(req,admin,body,403);
        assertThat(http(get(ADMIN+"courses"),admin,null,200).get("total").asInt()).isZero();
        http(post(ADMIN+"lessons").header("Idempotency-Key",id()),admin,lesson(c,0),403);
    }
    @Test void mediaReviewAndPurposeAreCheckedOnEveryPublicAccess() throws Exception {
        String c=create("courses",course("free")).get("id").asText();
        http(post(ADMIN+"lessons").header("Idempotency-Key",id()),admin,lesson(c,0).put("assetId",cover),409);
        http(post(ADMIN+"lessons").header("Idempotency-Key",id()),admin,lesson(c,61),400);
        String l=create("lessons",lesson(c,0)).get("id").asText();
        jdbc.update("UPDATE media_asset SET review_status='rejected' WHERE id=?",audio);
        assertThat(http(get("/api/v1/courses/"+c+"/lessons"),null,null,200).get("total").asInt()).isZero();
        play(l,id(),404);
        jdbc.update("UPDATE media_asset SET review_status='rejected',public_url=NULL WHERE id=?",cover);
        http(get("/api/v1/courses/"+c),null,null,404);
    }
    @Test void entitlementWindowsAreSourceSpecificAndMembershipCannotUnlockPurchaseOnly() throws Exception {
        String c=create("courses",course("purchase")).get("id").asText(),l=create("lessons",lesson(c,0)).get("id").asText();
        grant("membership",null,null); play(l,id(),403);
        var expires=Instant.now().plusSeconds(45); grant("course",c,expires);
        var ticket=play(l,id(),200); assertThat(ticket.at("/access/reason").asText()).isEqualTo("purchased");
        assertThat(Instant.parse(ticket.get("expiresAt").asText())).isBeforeOrEqualTo(expires.plusMillis(1));
        http(put(ADMIN+"courses/"+c),admin,course("member").put("version",1),200);
        assertThat(play(l,id(),200).at("/access/reason").asText()).isEqualTo("purchased");
        http(put(ADMIN+"courses/"+c),admin,course("purchase").put("version",2),200);
        jdbc.update("UPDATE entitlement_grant SET revoked_at=CURRENT_TIMESTAMP WHERE kind='course'");
        http(post(PLAY+"/"+ticket.get("playbackId").asText()+"/renew").header("Idempotency-Key",id()),user,null,403);
        grant("course",c,Instant.now().minusSeconds(5)); play(l,id(),403);
        http(put(ADMIN+"courses/"+c),admin,course("member_or_purchase").put("version",3),200);
        assertThat(play(l,id(),200).at("/access/reason").asText()).isEqualTo("member");
        assertThat(http(get("/api/v1/me/entitlements"),user,null,200).get("total").asInt()).isEqualTo(3);
    }
    @Test void claimingAnotherUsersPhoneDoesNotTransferSingleCoursePlayback() throws Exception {
        String courseId = create("courses", course("purchase")).path("id").asText();
        String lessonId = create("lessons", lesson(courseId, 0)).path("id").asText();
        grant("course", courseId, null);
        String phone = "13900000116";
        String otherId = id();
        var now = Timestamp.from(Instant.now());
        jdbc.update("INSERT INTO app_user(id,nickname,status,version,created_at,updated_at,last_login_at) VALUES (?,'第二位用户','active',1,?,?,?)",
            otherId, now, now, now);
        String otherToken = sessions.create(otherId).accessToken();
        String phoneCode = id();
        when(phoneGateway.exchange(phoneCode)).thenReturn(phone);
        var playbackRequest = Map.of("target", Map.of("kind", "lesson", "id", lessonId), "platform", "wechat_ios");
        jdbc.update("UPDATE app_user SET phone=? WHERE id=?", phone, uid);
        try {
            var before = http(get("/api/v1/me/entitlements"), user, null, 200);
            play(lessonId, id(), 200);
            http(post(PLAY).header("Idempotency-Key", id()), otherToken, playbackRequest, 403);
            http(put("/api/v1/me/phone/wechat"), otherToken, Map.of("phoneCode", phoneCode), 409);
            assertThat(http(get("/api/v1/me/entitlements"), user, null, 200)).isEqualTo(before);
            assertThat(http(get("/api/v1/me/entitlements"), otherToken, null, 200).path("total").asInt()).isZero();
            play(lessonId, id(), 200);
            http(post(PLAY).header("Idempotency-Key", id()), otherToken, playbackRequest, 403);
        } finally {
            jdbc.update("UPDATE app_user SET phone=NULL WHERE id=?", uid);
        }
    }
    void grant(String kind,String c,Instant expiry) {
        jdbc.update("INSERT INTO entitlement_grant(id,user_id,kind,target_id,course_id,source,source_id,starts_at,expires_at) VALUES (?,?,?,?,?,'admin',?,?,?)",
            id(),uid,kind,c==null?"plan":c,c,id(),Timestamp.from(Instant.now().minusSeconds(60)),expiry==null?null:Timestamp.from(expiry));
    }
    @Test void directoryResumeUsesCurrentTrialWindowAfterRevocation() throws Exception {
        String courseId=create("courses",course("purchase")).get("id").asText();
        String lessonId=create("lessons",lesson(courseId,5)).get("id").asText();
        jdbc.update("UPDATE lesson_trial SET state='ready',object_key='trials/test' WHERE asset_id=?",audio);
        grant("course",courseId,null);
        String full=play(lessonId,id(),200).get("playbackId").asText();
        http(post(PLAY+"/"+full+"/events").header("Idempotency-Key",id()),user,
            Map.of("eventId",id(),"sequence",1,"kind","seek","positionSeconds",24,
                "playedDeltaSeconds",0,"speed",1,"occurredAt",Instant.now().toString()),200);
        jdbc.update("UPDATE entitlement_grant SET revoked_at=CURRENT_TIMESTAMP WHERE user_id=?",uid);
        var trial=play(lessonId,id(),200);
        var directory=http(get("/api/v1/courses/"+courseId+"/lessons"),user,null,200);
        assertThat(trial.path("resumeSeconds").asInt()).isEqualTo(5);
        assertThat(directory.at("/items/0/resumeSeconds")).isEqualTo(trial.get("resumeSeconds"));
        assertThat(http(get("/api/v1/me/learning"),user,null,200).at("/items/0/positionSeconds").asInt()).isEqualTo(24);
    }
    @Test void trialOnlySignsDerivedKeyAndRevocationAlsoBlocksRenewal() throws Exception {
        String c=create("courses",course("member")).get("id").asText(),l=create("lessons",lesson(c,5)).get("id").asText();
        play(l,id(),403);
        jdbc.update("UPDATE lesson_trial SET state='ready',object_key='trials/clipped.m4a' WHERE asset_id=?",audio);
        String key=id(); var ticket=play(l,key,200); assertThat(play(l,key,200)).isEqualTo(ticket);
        assertThat(ticket.get("url").asText()).endsWith("/trials/clipped.m4a");
        assertThat(ticket.get("durationSeconds").asInt()).isEqualTo(5);
        verify(storage,never()).preview(startsWith("validated/"),any());
        String path=PLAY+"/"+ticket.get("playbackId").asText()+"/renew";
        http(post(path).header("Idempotency-Key",id()),user,null,200);
        http(delete(ADMIN+"lessons/"+l),admin,Map.of("version",1,"reason","归档"),200);
        http(post(path).header("Idempotency-Key",id()),user,null,404);
        play(l,key,404);
    }
    @Test void manualGrantHonorsPermissionPlanDurationAndRevokesOnlyItsOwnSource() throws Exception {
        var planInput=json.createObjectNode().put("name","测试月计划").put("period","month").put("durationDays",17).put("priceFen",100)
            .putNull("originalPriceFen").put("status","published");
        planInput.putArray("benefits").add("测试权益");
        var plan=create("membership-plans",planInput);
        var grantBody=Map.of("kind","membership","targetId",plan.get("id").asText(),"reason","已核准测试授权");
        String path="/api/v1/admin/users/"+uid+"/grants",key=id();
        jdbc.update("DELETE FROM admin_role_permission WHERE role_id='role-content-manager' AND permission_code IN ('users:write','users:read')");
        http(post(path).header("Idempotency-Key",key),admin,grantBody,403);
        jdbc.update("INSERT INTO admin_role_permission VALUES ('role-content-manager','users:write'),('role-content-manager','users:read')");
        try {
            var first=http(post(path).header("Idempotency-Key",key),admin,grantBody,200);
            assertThat(http(post(path).header("Idempotency-Key",key),admin,grantBody,200)).isEqualTo(first);
            var second=http(post(path).header("Idempotency-Key",id()),admin,grantBody,200);
            var membership=http(get("/api/v1/me/membership"),user,null,200);
            assertThat(membership.get("active").asBoolean()).isTrue();
            assertThat(membership.get("planName").asText()).isEqualTo("测试月计划");
            assertThat(java.time.Duration.between(Instant.parse(second.at("/entitlement/startsAt").asText()),Instant.parse(second.at("/entitlement/expiresAt").asText())).toDays()).isEqualTo(17);
            http(post("/api/v1/admin/grants/"+first.get("id").asText()+"/revoke").header("Idempotency-Key",id()),admin,Map.of("reason","测试撤销"),200);
            assertThat(http(get("/api/v1/me/membership"),user,null,200).get("active").asBoolean()).isTrue();
            http(delete(ADMIN+"membership-plans/"+plan.get("id").asText()),admin,Map.of("reason","停售","version",1),200);
            assertThat(http(get("/api/v1/membership/plans"),null,null,200)).isEmpty();
            assertThat(http(get(path),admin,null,200).get("total").asInt()).isEqualTo(2);
            http(post(path).header("Idempotency-Key",id()),admin,grantBody,404);
        } finally { jdbc.update("DELETE FROM admin_role_permission WHERE role_id='role-content-manager' AND permission_code IN ('users:write','users:read')"); }
    }

    private String startCreditLesson() throws Exception {
        String c=create("courses",course("free")).path("id").asText();
        return create("lessons",lesson(c,0)).path("id").asText();
    }
    private JsonNode creditEvent(String playback,int sequence,String kind,int position,int delta,double speed) throws Exception {
        return http(post(PLAY+"/"+playback+"/events").header("Idempotency-Key",id()),user,
            Map.of("eventId",id(),"sequence",sequence,"kind",kind,"positionSeconds",position,
                   "playedDeltaSeconds",delta,"speed",speed,"occurredAt",clock.instant().toString()),200);
    }
    @ParameterizedTest @ValueSource(longs={19800,20100})
    void integerMediaClockFinishesTheTwentySecondCourse(long heartbeatMillis) throws Exception {
        clock.fixed=Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        jdbc.update("UPDATE media_asset SET duration_seconds=20 WHERE id=?",audio);
        String playback=play(startCreditLesson(),id(),200).path("playbackId").asText();
        creditEvent(playback,1,"playing",0,0,1);
        clock.fixed=clock.fixed.plusMillis(heartbeatMillis);
        assertThat(creditEvent(playback,2,"playing",19,19,1).path("creditedSeconds").asInt()).isEqualTo(19);
        clock.fixed=clock.fixed.plusMillis(200);
        var end=creditEvent(playback,3,"ended",20,1,1);
        assertThat(end.path("creditedSeconds").asInt()).isEqualTo(20);
        assertThat(end.path("completed").asBoolean()).isTrue();
    }
    @Test void lessonCreditRetainsOriginalSpeedAndDropsStaleCarryOnDeviceChange() throws Exception {
        clock.fixed=Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        String lesson=startCreditLesson();
        String a=play(lesson,id(),200).path("playbackId").asText();
        String b=play(lesson,id(),200).path("playbackId").asText();
        creditEvent(a,1,"playing",0,0,1);
        clock.fixed=clock.fixed.plusMillis(2400);
        assertThat(creditEvent(a,2,"playing",1,1,0.5).path("creditedSeconds").asInt()).isEqualTo(1);
        clock.fixed=clock.fixed.plusMillis(400);
        assertThat(creditEvent(a,3,"playing",2,1,2).path("creditedSeconds").asInt()).isEqualTo(2);
        clock.fixed=clock.fixed.plusMillis(1800);
        creditEvent(a,4,"playing",3,1,1);
        creditEvent(b,1,"playing",0,0,1); // Same instant on another device invalidates the first device's 0.8s.
        clock.fixed=clock.fixed.plusMillis(200);
        assertThat(creditEvent(a,5,"ended",4,1,1).path("creditedSeconds").asInt()).isEqualTo(3);
    }
    @ParameterizedTest @ValueSource(longs={19800,20100})
    void terminalAfterNativePauseCanUseOnlyTimeAlreadyEarned(long pauseMillis) throws Exception {
        clock.fixed=Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        String playback=play(startCreditLesson(),id(),200).path("playbackId").asText();
        creditEvent(playback,1,"playing",0,0,1);
        clock.fixed=clock.fixed.plusMillis(pauseMillis);
        creditEvent(playback,2,"pause",19,19,1);
        clock.fixed=clock.fixed.plusSeconds(30);
        assertThat(creditEvent(playback,3,"ended",20,1,1).path("creditedSeconds").asInt())
            .isEqualTo(pauseMillis < 20000 ? 19 : 20);
    }
    @Test void pausedOrUnmovedLessonDoesNotSaveIdleTime() throws Exception {
        clock.fixed=Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        String playback=play(startCreditLesson(),id(),200).path("playbackId").asText();
        clock.fixed=clock.fixed.plusSeconds(10);
        creditEvent(playback,1,"playing",0,0,1);
        assertThat(creditEvent(playback,2,"pause",1,1,1).path("creditedSeconds").asInt()).isZero();
        clock.fixed=clock.fixed.plusSeconds(10);
        assertThat(creditEvent(playback,3,"playing",2,1,1).path("creditedSeconds").asInt()).isZero();
        clock.fixed=clock.fixed.plusMillis(1800);
        creditEvent(playback,4,"playing",3,1,1);
        creditEvent(playback,5,"seek",10,7,1);
        clock.fixed=clock.fixed.plusMillis(200);
        assertThat(creditEvent(playback,6,"ended",11,1,1).path("creditedSeconds").asInt()).isEqualTo(1);
    }

    @Test void seekDeduplicationAndResumeUseServerProgress() throws Exception {
        String c=create("courses",course("free")).get("id").asText(),l=create("lessons",lesson(c,0)).get("id").asText();
        var ticket=play(l,id(),200);String playback=ticket.get("playbackId").asText(),key=id();
        var route=post(PLAY+"/"+playback+"/events").header("Idempotency-Key",key);
        var body=json.createObjectNode().put("eventId",id()).put("sequence",1).put("kind","seek").put("positionSeconds",30)
            .put("playedDeltaSeconds",30).put("speed",1).put("occurredAt",Instant.now().toString());
        var ack=http(route,user,body,200);
        assertThat(ack.get("creditedSeconds").asInt()).isZero(); assertThat(http(route,user,body,200)).isEqualTo(ack);
        http(route,user,body.deepCopy().put("positionSeconds",31),409);
        assertThat(play(l,id(),200).get("resumeSeconds").asInt()).isEqualTo(30);
        jdbc.update("UPDATE lesson_playback SET last_event_at=? WHERE id=?",Timestamp.from(Instant.now().minusSeconds(8)),playback);
        jdbc.update("UPDATE lesson_progress SET last_played_at=? WHERE user_id=?",Timestamp.from(Instant.now().minusSeconds(8)),uid);
        var next=http(post(PLAY+"/"+playback+"/events").header("Idempotency-Key",id()),user,body.deepCopy().put("eventId",id()).put("sequence",2)
            .put("kind","playing").put("positionSeconds",35),200);
        assertThat(next.get("creditedSeconds").asInt()).isEqualTo(5);
        assertThat(http(get("/api/v1/courses/"+c),user,null,200).get("progressPercent").asInt()).isEqualTo(8);
    }

    @Test void libraryPersistsAcrossSessionsAndRepeatedWritesDoNotDuplicate() throws Exception {
        String c=create("courses",course("free")).get("id").asText(),l=create("lessons",lesson(c,0)).get("id").asText();
        String favorite="/api/v1/me/favorites/course/"+c,like="/api/v1/me/likes/course/"+c;
        http(put(favorite),user,Map.of("favorite",true),200);
        var saved=http(get("/api/v1/me/favorites"),user,null,200).at("/items/0/savedAt");
        http(put(favorite),user,Map.of("favorite",true),200);
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(4)) {
            var tasks=new ArrayList<java.util.concurrent.Callable<JsonNode>>();
            for(int n=0;n<4;n++)tasks.add(()->http(put(like),user,Map.of("liked",true),200));
            for(var f:pool.invokeAll(tasks))assertThat(f.get().get("count").asInt()).isEqualTo(1);
        }
        String newSession=sessions.create(uid).accessToken();
        var result=http(get("/api/v1/me/favorites"),newSession,null,200);
        assertThat(result.get("total").asInt()).isEqualTo(1);assertThat(result.at("/items/0/savedAt")).isEqualTo(saved);
        var course=http(get("/api/v1/courses/"+c),newSession,null,200);
        assertThat(course.get("favorite").asBoolean()).isTrue();assertThat(course.get("liked").asBoolean()).isTrue();assertThat(course.get("likeCount").asInt()).isEqualTo(1);
        assertThat(http(get("/api/v1/courses/"+c),null,null,200).get("favorite").asBoolean()).isFalse();
        http(put("/api/v1/me/favorites/lesson/"+l),user,Map.of("favorite",true),200);
        assertThat(http(get("/api/v1/me/favorites").param("kind","lesson"),user,null,200).get("total").asInt()).isEqualTo(1);
        http(put(like),newSession,Map.of("liked",false),200);
        assertThat(http(get("/api/v1/courses/"+c),null,null,200).get("likeCount").asInt()).isZero();
    }
    @Test void hiddenContentIsExcludedButCanBeRemovedFromLibrary() throws Exception {
        String c=create("courses",course("purchase")).get("id").asText();
        String path="/api/v1/me/favorites/course/"+c;
        http(put(path),user,Map.of("favorite",true),200);
        http(delete(ADMIN+"courses/"+c),admin,Map.of("version",1,"reason","归档"),200);
        assertThat(http(get("/api/v1/me/favorites"),user,null,200).get("total").asInt()).isZero();
        http(put(path),user,Map.of("favorite",true),404);
        http(put(path),user,Map.of("favorite",false),200);
        assertThat(jdbc.queryForObject("SELECT favorite FROM user_content_relation WHERE user_id=? AND target_id=?",Boolean.class,uid,c)).isFalse();
        http(put("/api/v1/me/favorites/noise/"+c),user,Map.of("favorite",true),400);
        http(put("/api/v1/me/favorites/replay/"+c),user,Map.of("favorite",true),503);
        http(get("/api/v1/me/favorites"),admin,null,403);
        http(get("/api/v1/me/favorites"),null,null,401);
        http(get("/api/v1/me/favorites").param("pageSize","101"),user,null,400);
    }
    @Test void learningUsesEventsAndSurvivesRevocationWithoutGrantingPlayback() throws Exception {
        String c=create("courses",course("purchase")).get("id").asText(),l=create("lessons",lesson(c,0)).get("id").asText();
        grant("course",c,null);String playback=play(l,id(),200).get("playbackId").asText();
        jdbc.update("UPDATE lesson_playback SET last_event_at=? WHERE id=?",Timestamp.from(Instant.now().minusSeconds(20)),playback);
        var event=json.createObjectNode().put("eventId",id()).put("sequence",1).put("kind","playing").put("positionSeconds",10)
            .put("playedDeltaSeconds",10).put("speed",1).put("occurredAt",Instant.now().toString());
        String key=id();http(post(PLAY+"/"+playback+"/events").header("Idempotency-Key",key),user,event,200);
        http(post(PLAY+"/"+playback+"/events").header("Idempotency-Key",key),user,event,200);
        String nextSession=sessions.create(uid).accessToken();
        var list=http(get("/api/v1/me/learning").param("state","in_progress"),nextSession,null,200);
        assertThat(list.get("total").asInt()).isEqualTo(1);assertThat(list.at("/items/0/positionSeconds").asInt()).isEqualTo(10);
        assertThat(list.at("/items/0/progressPercent").asInt()).isEqualTo(16);assertThat(list.toString()).doesNotContain("validated/","object_key","url");
        assertThat(http(get("/api/v1/home"),nextSession,null,200).get("continueLearning")).isEqualTo(list.at("/items/0"));
        assertThat(http(get("/api/v1/home"),null,null,200).get("continueLearning").isNull()).isTrue();
        assertThat(play(l,id(),200).get("resumeSeconds").asInt()).isEqualTo(10);
        assertThat(http(get("/api/v1/me/learning").param("state","completed"),user,null,200).get("total").asInt()).isZero();
        assertThat(http(get("/api/v1/me/learning").param("state","purchased"),user,null,200).get("total").asInt()).isEqualTo(1);
        jdbc.update("UPDATE entitlement_grant SET revoked_at=CURRENT_TIMESTAMP WHERE user_id=?",uid);
        assertThat(http(get("/api/v1/me/learning"),user,null,200).get("total").asInt()).isEqualTo(1);
        assertThat(http(get("/api/v1/me/learning").param("state","purchased"),user,null,200).get("total").asInt()).isZero();
        play(l,id(),403);
        jdbc.update("UPDATE app_user SET status='banned' WHERE id=?",uid);
        http(get("/api/v1/me/learning"),user,null,403);
    }
    @Test void learningAssetReplacementAndConcurrentEventsDoNotReuseOrDoubleCredit() throws Exception {
        String c=create("courses",course("free")).get("id").asText(),l=create("lessons",lesson(c,0)).get("id").asText();
        String p1=play(l,id(),200).get("playbackId").asText(),p2=play(l,id(),200).get("playbackId").asText();
        jdbc.update("UPDATE lesson_playback SET last_event_at=? WHERE user_id=?",Timestamp.from(Instant.now().minusSeconds(10)),uid);
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var tasks=new ArrayList<java.util.concurrent.Callable<JsonNode>>();
            for(String playback:List.of(p1,p2))tasks.add(()->http(post(PLAY+"/"+playback+"/events").header("Idempotency-Key",id()),user,
                Map.of("eventId",id(),"sequence",1,"kind","playing","positionSeconds",10,"playedDeltaSeconds",10,"speed",1,"occurredAt",Instant.now().toString()),200));
            for(var f:pool.invokeAll(tasks))f.get();
        }
        assertThat(jdbc.queryForObject("SELECT credited_seconds FROM lesson_progress WHERE user_id=?",Integer.class,uid)).isEqualTo(10);
        assertThat(http(get("/api/v1/me/learning"),user,null,200).get("total").asInt()).isEqualTo(1);
        String owner=jdbc.queryForObject("SELECT id FROM admin_account WHERE username='integration-admin'",String.class);
        String replacement=asset(owner,"course_media","audio/mp4","approved",120);
        http(put(ADMIN+"lessons/"+l),admin,lesson(c,0).put("assetId",replacement).put("version",1),200);
        assertThat(http(get("/api/v1/me/learning"),user,null,200).get("total").asInt()).isZero();
        assertThat(http(get("/api/v1/home"),user,null,200).get("continueLearning").isNull()).isTrue();
        assertThat(play(l,id(),200).get("resumeSeconds").asInt()).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM lesson_progress WHERE user_id=?",Long.class,uid)).isEqualTo(1);
    }
    ObjectNode soundInput(String kind,String policy,String review) throws Exception {
        String owner=jdbc.queryForObject("SELECT id FROM admin_account WHERE username='integration-admin'",String.class);
        String cat=create("categories",Map.of("name",kind,"kind",kind,"sort",1,"status","published")).path("id").asText();
        String asset=asset(owner,kind+"_media","audio/wav",review,60);
        var out=json.createObjectNode().put("title","练习音频").put("assetId",asset).put("categoryId",cat).put("coverAssetId",cover)
            .put("accessPolicy",policy).put("status","published");
        if (kind.equals("meditation")) out.put("teacherId",teacher).put("summary","引导说明");
        return out;
    }
    @Test void audioReviewControlsCatalogTicketsAndFavorites() throws Exception {
        var input=soundInput("meditation","free","pending");
        String resource="meditations", key=id();
        http(post(ADMIN+resource).header("Idempotency-Key",key),admin,input,409);
        jdbc.update("INSERT INTO admin_role_permission SELECT 'role-content-manager','moderation:review' WHERE NOT EXISTS (SELECT 1 FROM admin_role_permission WHERE role_id='role-content-manager' AND permission_code='moderation:review')");
        try {
            String asset=input.path("assetId").asText();
            String review="/api/v1/admin/assets/"+asset+"/review";
            http(put(review),admin,Map.of("decision","approve","version",1,"reason","校验"),200);
            assertThat(http(get("/api/v1/assets/"+asset),admin,null,200).path("publicUrl").isNull()).isTrue();
            var first=http(post(ADMIN+resource).header("Idempotency-Key",key),admin,input,200);
            String med=first.path("id").asText();
            assertThat(http(post(ADMIN+resource).header("Idempotency-Key",key),admin,input,200)).isEqualTo(first);
            var detail=http(get("/api/v1/meditations/"+med),null,null,200);
            assertThat(detail.path("durationSeconds").asInt()).isEqualTo(60);
            assertThat(detail.has("assetId")).isFalse();assertThat(detail.has("url")).isFalse();
            http(put("/api/v1/me/favorites/meditation/"+med),user,Map.of("favorite",true),200);
            assertThat(http(get("/api/v1/meditations/"+med),user,null,200).path("favorite").asBoolean()).isTrue();
            assertThat(http(get("/api/v1/me/favorites").param("kind","meditation"),user,null,200).path("total").asInt()).isEqualTo(1);
            var req=Map.of("target",Map.of("kind","meditation","id",med),"platform","wechat_ios");
            String playKey=id();
            var ticket=http(post(PLAY).header("Idempotency-Key",playKey),user,req,200);
            assertThat(ticket.path("url").asText()).endsWith("/validated/"+asset+"/source");
            http(put(ADMIN+resource+"/"+med),admin,input.deepCopy().put("version",100),409);
            http(delete(ADMIN+"categories/"+input.path("categoryId").asText()),admin,Map.of("reason","引用","version",1),409);
            http(put(review),admin,Map.of("decision","reject","version",2,"reason","撤回"),200);
            http(get("/api/v1/meditations/"+med),null,null,404);
            assertThat(http(get("/api/v1/me/favorites"),user,null,200).path("total").asInt()).isZero();
            http(post(PLAY).header("Idempotency-Key",playKey),user,req,404);
            http(post(PLAY+"/"+ticket.path("playbackId").asText()+"/renew").header("Idempotency-Key",id()),user,null,404);
        } finally {
            jdbc.update("DELETE FROM admin_role_permission WHERE role_id='role-content-manager' AND permission_code='moderation:review'");
        }
    }

    @Test void publicMixRequiresPublishedNoisesAndNeverIncludesPersonalRecipes() throws Exception {
        String route="/api/v1/mix-presets";
        var file=soundInput("noise","member","approved");
        String noise=create("noises",file).path("id").asText();
        var tracks=List.of(Map.of("noiseId",noise,"volume",0.6));
        var personal=http(post("/api/v1/me/mix-presets").header("Idempotency-Key",id()),user,Map.of("tracks",tracks,"title","本人"),200);
        var item=create("mix-presets",Map.of("tracks",tracks,"title","公开","status","draft"));
        String edit=ADMIN+"mix-presets/"+item.path("id").asText();
        http(get(ADMIN+"mix-presets/"+personal.path("id").asText()),admin,null,404);
        assertThat(http(get(route),null,null,200).path("total").asInt()).isZero();
        var publish=Map.of("tracks",tracks,"title","公开","status","published","version",1);
        http(put(edit),admin,publish,200);
        http(put(edit),admin,publish,409);
        var list=http(get(route),null,null,200);
        assertThat(list.path("total").asInt()).isEqualTo(1);
        assertThat(list.at("/items/0/backgroundAssetReady").booleanValue()).isFalse();
        var body=Map.of("kind","noise","plannedSeconds",60,"mixPresetId",item.path("id").asText(),"tracks",List.of());
        http(post("/api/v1/practice/sessions").header("Idempotency-Key",id()),user,body,403);
        grant("membership",null,null);
        http(post("/api/v1/practice/sessions").header("Idempotency-Key",id()),user,body,200);
        jdbc.update("UPDATE media_asset SET review_status='rejected' WHERE id=?",file.path("assetId").asText());
        assertThat(http(get(route),null,null,200).path("total").asInt()).isZero();
        http(post("/api/v1/practice/sessions").header("Idempotency-Key",id()),user,body,404);
        http(delete(edit),admin,Map.of("reason","归档","version",2),200);
        assertThat(http(get(ADMIN+"mix-presets").param("status","archived"),admin,null,200).path("total").asInt()).isEqualTo(1);
    }

    @Test void paidNoiseRequiresLiveMembershipAndBindingToSameUserTrackAndFile() throws Exception {
        var body=soundInput("noise","member","approved");
        String noise=create("noises",body).path("id").asText();
        var req=json.createObjectNode().put("platform","wechat_ios");
        req.putObject("target").put("kind","noise").put("id",noise);
        var start=Map.of("kind","noise","plannedSeconds",120,"tracks",List.of(Map.of("noiseId",noise,"volume",0.5)));
        String base="/api/v1/practice/sessions";
        http(post(base).header("Idempotency-Key",id()),user,start,403);
        http(post(PLAY).header("Idempotency-Key",id()),user,req,403);
        grant("membership",null,null);
        var session=http(post(base).header("Idempotency-Key",id()),user,start,200);
        assertThat(session.at("/tracks/0/noiseId").asText()).isEqualTo(noise);
        req.put("practiceSessionId",id());
        http(post(PLAY).header("Idempotency-Key",id()),user,req,404);
        req.put("practiceSessionId",session.path("id").asText());
        var ticket=http(post(PLAY).header("Idempotency-Key",id()),user,req,200);
        String renew=PLAY+"/"+ticket.path("playbackId").asText()+"/renew";
        assertThat(ticket.at("/access/reason").asText()).isEqualTo("member");
        jdbc.update("UPDATE entitlement_grant SET revoked_at=CURRENT_TIMESTAMP WHERE user_id=?",uid);
        http(post(renew).header("Idempotency-Key",id()),user,null,403);
        grant("membership",null,null);
        var replacement=soundInput("noise","member","approved");
        http(put(ADMIN+"noises/"+noise),admin,replacement.put("version",1),200);
        http(post(PLAY).header("Idempotency-Key",id()),user,req,409);
        http(post(renew).header("Idempotency-Key",id()),user,null,409);
        http(delete(ADMIN+"noises/"+noise),admin,Map.of("reason","归档","version",2),200);
        assertThat(http(get("/api/v1/noises").param("categoryId",replacement.path("categoryId").asText()),null,null,200).path("total").asInt()).isZero();
        http(post(PLAY).header("Idempotency-Key",id()),user,req,404);
    }

    record Recording(String owner,String token,String session,String asset) {}
    private Recording recording(String owner,String token) {
        String session=id(),asset=id();
        jdbc.update("""
            INSERT INTO practice_session(id,user_id,create_key,request_hash,create_snapshot,status,planned_seconds,credited_seconds,started_sec,last_event_sec,updated_sec)
            VALUES (?,?,?,?,'{}','completed',60,2,1,3,3)
            """,session,owner,id(),"a".repeat(64));
        jdbc.update("""
            INSERT INTO media_asset(id,purpose,filename,mime_type,size_bytes,duration_seconds,sha256,object_key,status,owner_user_id,created_at,updated_at)
            VALUES (?,'practice_recording','practice.mp3','audio/mpeg',100,2,?,?,'ready',?,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)
            """,asset,com.chengxinjian.auth.TokenSecrets.hash(asset),"validated/"+asset+"/source",owner);
        return new Recording(owner,token,session,asset);
    }
    private String submit(Recording rec) throws Exception {
        return http(post("/api/v1/practice/submissions").header("Idempotency-Key",id()),rec.token(),
            Map.of("practiceSessionId",rec.session(),"assetId",rec.asset(),"text","练习"),200).path("id").asText();
    }
    private void review(String submission,String decision,int expected) throws Exception {
        http(post("/api/v1/admin/submissions/"+submission+"/review").header("Idempotency-Key",id()),admin,
            Map.of("version",1,"decision",decision,"reason","试听后确认"),expected);
    }
    private void recordingPermissions(boolean add) {
        for (String perm:List.of("rewards:manage","moderation:review")) {
            if (add) jdbc.update("INSERT INTO admin_role_permission SELECT 'role-content-manager',? WHERE NOT EXISTS (SELECT 1 FROM admin_role_permission WHERE role_id='role-content-manager' AND permission_code=?)",perm,perm);
            else jdbc.update("DELETE FROM admin_role_permission WHERE role_id='role-content-manager' AND permission_code=?",perm);
        }
    }
    private ObjectNode ruleInput(String course) {
        return json.createObjectNode().put("name","测试课程奖励").put("trigger","submission").put("kind","course")
            .put("courseId",course).put("coverAssetId",cover).put("stock",1).put("perUserLimit",1)
            .put("requiresReview",true).put("status","published").put("startAt",Instant.now().minusSeconds(60).toString());
    }
    private MockHttpServletRequestBuilder issue() {return post("/api/v1/reward-claims").header("Idempotency-Key",id());}
    @Test void reviewedRecordingCanIssueOnlyOnceAcrossRetriesAndRules() throws Exception {
        recordingPermissions(true);
        try {
            var rec=recording(uid,user);
            String course=create("courses",course("purchase")).path("id").asText();
            String rule=create("reward-rules",ruleInput(course)).path("id").asText();
            String rejected=submit(rec);
            assertThat(submit(rec)).isEqualTo(rejected);
            review(rejected,"reject",200);
            review(rejected,"approve",409);
            http(issue(),user,Map.of("ruleId",rule,"submissionId",rejected),409);
            var replacement=recording(uid,user);
            var submission=submit(new Recording(uid,user,rec.session(),replacement.asset()));
            var body=Map.of("ruleId",rule,"submissionId",submission);
            review(submission,"approve",200);
            review(submission,"approve",200);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM recording_reward_claim",Integer.class)).isZero();
            var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
            try {
                var tasks=new ArrayList<java.util.concurrent.Callable<String>>();
                for(int i=0;i<2;i++) tasks.add(()->http(issue(),user,body,200).path("id").asText());
                var ids=pool.invokeAll(tasks);
                assertThat(ids.get(0).get()).isEqualTo(ids.get(1).get());
            } finally {pool.shutdownNow();}
            assertThat(jdbc.queryForObject("SELECT issued FROM recording_reward_rule WHERE id=?",Integer.class,rule)).isOne();
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM entitlement_grant WHERE course_id=? AND source='reward'",Integer.class,course)).isOne();
            var secondRule=create("reward-rules",ruleInput(course)).path("id").asText();
            http(issue(),user,Map.of("ruleId",secondRule,"submissionId",submission),409);
            jdbc.update("UPDATE recording_reward_rule SET status='archived' WHERE id=?",rule);
            http(issue(),user,body,200);
        } finally {recordingPermissions(false);}
    }
    @Test void twoApprovedLearnersCompetingForLastCourseNeverOversell() throws Exception {
        recordingPermissions(true);
        try {
            String other=id();
            jdbc.update("INSERT INTO app_user(id,nickname,created_at,updated_at,last_login_at) VALUES (?,'练习',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)",other);
            var first=recording(uid,user);
            var second=recording(other,sessions.create(other).accessToken());
            String course=create("courses",course("purchase")).path("id").asText();
            String rule=create("reward-rules",ruleInput(course)).path("id").asText();
            var gate=new java.util.concurrent.CyclicBarrier(2);
            var tasks=new ArrayList<java.util.concurrent.Callable<Integer>>();
            for(var rec:List.of(first,second)) {
                String sub=submit(rec);
                http(get("/api/v1/practice/submissions/"+sub),rec==first?second.token():user,null,404);
                review(sub,"approve",200);
                tasks.add(()->{
                    gate.await(10,java.util.concurrent.TimeUnit.SECONDS);
                    return mvc.perform(issue().header("Authorization","Bearer "+rec.token()).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("ruleId",rule,"submissionId",sub)))).andReturn().getResponse().getStatus();
                });
            }
            try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)) {
                var results=pool.invokeAll(tasks);
                assertThat(List.of(results.get(0).get(),results.get(1).get())).containsExactlyInAnyOrder(200,409);
            }
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM recording_reward_claim WHERE rule_id=?",Integer.class,rule)).isOne();
        } finally {recordingPermissions(false);}
    }

    private ObjectNode shippingInput() {
        return json.createObjectNode().put("recipient","测试收件人").put("phone","13800000000").put("detail","测试门牌")
            .put("provinceCode","310000").put("cityCode","310100").put("districtCode","310101").put("isDefault",false);
    }

    private String physicalRule(int stock) throws Exception {
        var input=ruleInput(null).put("kind","physical").put("physicalName","演示奖品").put("stock",stock);
        return create("reward-rules",input).path("id").asText();
    }

    private ObjectNode physicalRequest(Recording rec,String rule) throws Exception {
        String sub=submit(rec);
        review(sub,"approve",200);
        var address=http(post("/api/v1/me/addresses").header("Idempotency-Key",id()),rec.token(),shippingInput(),200);
        return json.createObjectNode().put("ruleId",rule).put("submissionId",sub)
            .put("addressId",address.path("id").asText()).put("addressVersion",address.path("version").asInt());
    }

    @Test void physicalClaimFreezesTheConfirmedAddressAndRetriesSurviveDeletion() throws Exception {
        recordingPermissions(true);
        try {
            String rule=physicalRule(2);
            var body=physicalRequest(recording(uid,user),rule);
            String address="/api/v1/me/addresses/"+body.path("addressId").asText();
            var missing=body.deepCopy();
            missing.remove("addressVersion");
            http(issue(),user,missing,400);
            http(issue(),user,body.deepCopy().put("addressId",id()),404);
            http(issue(),user,body.deepCopy().put("addressVersion",2),409);
            String other=id();
            jdbc.update("INSERT INTO app_user(id,nickname,created_at,updated_at,last_login_at) VALUES (?,'练习',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)",other);
            String otherToken=sessions.create(other).accessToken();
            var foreign=http(post("/api/v1/me/addresses").header("Idempotency-Key",id()),otherToken,shippingInput(),200);
            http(issue(),user,body.deepCopy().put("addressId",foreign.path("id").asText()),404);
            String key=id();
            var claim=http(post("/api/v1/reward-claims").header("Idempotency-Key",key),user,body,200);
            String orderId=claim.path("orderId").asText();
            String orderPath="/api/v1/orders/"+orderId;
            assertThat(claim.path("status").asText()).isEqualTo("processing");
            var order=http(get(orderPath),user,null,200);
            assertThat(order.path("totalFen").intValue()).isZero();
            assertThat(order.path("paidFen").intValue()).isZero();
            assertThat(order.path("paymentChannel").asText()).isEqualTo("none");
            assertThat(order.path("status").asText()).isEqualTo("fulfilling");
            assertThat(order.path("entitlementIds").size()).isZero();
            http(get(orderPath),otherToken,null,404);
            http(get(orderPath+"/shipping-address"),otherToken,null,404);
            var snapshot=shippingInput();
            assertThat(http(get(orderPath+"/shipping-address"),user,null,200)).isEqualTo(snapshot);
            http(put(address),user,shippingInput().put("detail","新门牌").put("version",1),200);
            assertThat(http(get(orderPath+"/shipping-address"),user,null,200)).isEqualTo(snapshot);
            http(delete(address),user,null,200);
            assertThat(http(get(orderPath+"/shipping-address"),user,null,200)).isEqualTo(snapshot);
            assertThat(http(post("/api/v1/reward-claims").header("Idempotency-Key",key),user,body,200)).isEqualTo(claim);
            assertThat(http(issue(),user,body,200)).isEqualTo(claim);
            http(issue(),user,body.deepCopy().put("addressVersion",2),409);
            http(issue(),user,physicalRequest(recording(uid,user),rule),409);
            String adminPath="/api/v1/admin/orders/"+orderId+"/shipping-address";
            http(get(adminPath),admin,null,403);
            jdbc.update("INSERT INTO admin_role_permission VALUES ('role-content-manager','orders:read-address')");
            try {
                assertThat(http(get(adminPath),admin,null,200)).isEqualTo(snapshot);
            } finally {jdbc.update("DELETE FROM admin_role_permission WHERE role_id='role-content-manager' AND permission_code='orders:read-address'");}
            assertThat(http(get("/api/v1/me/orders").param("kind","reward_physical"),user,null,200).path("total").asLong()).isOne();
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM physical_reward_order",Long.class)).isOne();
            assertThat(jdbc.queryForObject("SELECT issued FROM recording_reward_rule WHERE id=?",Integer.class,rule)).isOne();
        } finally {recordingPermissions(false);}
    }

    @Test void concurrentPhysicalClaimsForLastUnitNeverCreateTwoOrders() throws Exception {
        recordingPermissions(true);
        try {
            String rule=physicalRule(1),other=id();
            jdbc.update("INSERT INTO app_user(id,nickname,created_at,updated_at,last_login_at) VALUES (?,'练习',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)",other);
            var gate=new java.util.concurrent.CyclicBarrier(2);
            var tasks=new ArrayList<java.util.concurrent.Callable<Integer>>();
            for (var rec:List.of(recording(uid,user),recording(other,sessions.create(other).accessToken()))) {
                var body=physicalRequest(rec,rule);
                tasks.add(()->{
                    gate.await(10,java.util.concurrent.TimeUnit.SECONDS);
                    return mvc.perform(issue().header("Authorization","Bearer "+rec.token()).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(body))).andReturn().getResponse().getStatus();
                });
            }
            try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)) {
                var results=pool.invokeAll(tasks);
                assertThat(List.of(results.get(0).get(),results.get(1).get())).containsExactlyInAnyOrder(200,409);
            }
            assertThat(jdbc.queryForObject("SELECT issued FROM recording_reward_rule WHERE id=?",Integer.class,rule)).isOne();
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM physical_reward_order",Integer.class)).isOne();
        } finally {recordingPermissions(false);}
    }

    private JsonNode writePost(String path,String token,String key,Object body,int status) throws Exception {
        return http(post(path).header("Idempotency-Key",key),token,body,status);
    }
    private String createOrder() throws Exception {
        var request=physicalRequest(recording(uid,user),physicalRule(1));
        String order=http(issue(),user,request,200).path("orderId").asText();
        http(delete("/api/v1/me/addresses/"+request.path("addressId").asText()),user,null,200);
        return order;
    }
    @Test void shippingAndReceiptUseOneWaybillAndSynchronizeClaimAndOrder() throws Exception {
        recordingPermissions(true);
        String operator=id();
        try {
            String order=createOrder(),path="/api/v1/orders/"+order,receipt=path+"/confirm-receipt";
            String dispatch="/api/v1/admin/orders/"+order+"/shipments",key=id();
            var label=json.createObjectNode().put("carrierCode","sf").put("trackingNo","TEST-A0001").put("reason","交接登记");
            writePost(receipt,user,id(),null,409);
            writePost(dispatch,admin,key,label,403);
            http(get("/api/v1/admin/orders/"+order+"/shipment"),admin,null,403);
            writePost(dispatch,user,id(),label,401);
            http(get(path+"/shipment"),user,null,404);
            jdbc.update("INSERT INTO admin_role_permission VALUES ('role-content-manager','orders:ship')");
            jdbc.update("""
                INSERT INTO admin_account(id,username,display_name,password_hash,enabled,data_scope,created_at,updated_at)
                SELECT ?,?,'第二位履约员',password_hash,TRUE,'all',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP FROM admin_account WHERE username='integration-admin'
                """,operator,operator);
            jdbc.update("INSERT INTO admin_account_role VALUES (?,'role-content-manager')",operator);
            String second=http(post("/api/v1/admin/auth/login"),null,Map.of("username",operator,"password","integration-password-12345",
                "captchaTicket","integration-captcha-ticket-12345"),200).path("accessToken").asText();
            var gate=new java.util.concurrent.CyclicBarrier(2);
            var dispatches=new ArrayList<java.util.concurrent.Callable<JsonNode>>();
            for (String token:List.of(admin,second)) dispatches.add(()->{
                gate.await(10,java.util.concurrent.TimeUnit.SECONDS);
                return writePost(dispatch,token,token.equals(admin)?key:id(),label,200);
            });
            JsonNode shipment;
            try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)) {
                var results=pool.invokeAll(dispatches);
                shipment=results.get(0).get();
                assertThat(results.get(1).get()).isEqualTo(shipment);
            }
            assertThat(writePost(dispatch,admin,key,label,200)).isEqualTo(shipment);
            assertThat(writePost(dispatch,admin,id(),label,200)).isEqualTo(shipment);
            var different=label.deepCopy().put("trackingNo","TEST-A0002");
            writePost(dispatch,admin,key,different,409);
            writePost(dispatch,admin,id(),different,409);
            String shipmentId=shipment.path("id").asText();
            String edit="/api/v1/admin/shipments/"+shipmentId;
            assertThat(shipment.path("lastSyncedAt").isNull()).isTrue();
            assertThat(shipment.path("events").size()).isOne();
            assertThat(shipment.path("phoneMasked").asText()).isEqualTo("*******0000");
            assertThat(shipment.path("carrierName").asText()).isEqualTo("顺丰速运");
            assertThat(http(get("/api/v1/admin/reward-claims").param("status","shipped"),admin,null,200).at("/items/0/shipmentId").asText()).isEqualTo(shipmentId);
            assertThat(http(get("/api/v1/admin/reward-claims").param("status","processing"),admin,null,200).path("total").asInt()).isZero();
            var orderView=http(get(path),user,null,200);
            assertThat(orderView.path("shipmentId").asText()).isEqualTo(shipmentId);
            assertThat(orderView.path("allowedActions").toString()).contains("confirm_receipt");
            String other=id();
            jdbc.update("INSERT INTO app_user(id,nickname,created_at,updated_at,last_login_at) VALUES (?,'他人',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)",other);
            String outsider=sessions.create(other).accessToken();
            http(get(path+"/shipment"),outsider,null,404);
            writePost(receipt,outsider,id(),null,404);
            String secondDispatch="/api/v1/admin/orders/"+createOrder()+"/shipments";
            writePost(secondDispatch,admin,id(),label,409);
            writePost(secondDispatch,admin,id(),label.deepCopy().put("carrierCode","CUSTOM"),400);
            http(put(edit),admin,different.deepCopy().put("version",2),409);
            var corrected=http(put(edit),admin,different.put("version",1),200);
            assertThat(http(put(edit),admin,different,200)).isEqualTo(corrected);
            assertThat(http(get(path+"/shipment"),user,null,200)).isEqualTo(corrected);
            try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)) {
                java.util.concurrent.Callable<JsonNode> confirm=()->{gate.await();return writePost(receipt,user,id(),null,200);};
                var results=pool.invokeAll(List.of(confirm,confirm));
                assertThat(results.get(0).get()).isEqualTo(results.get(1).get());
            }
            String retry=id();
            assertThat(writePost(receipt,user,retry,null,200)).isEqualTo(writePost(receipt,user,retry,null,200));
            assertThat(writePost(dispatch,admin,key,label,200)).isEqualTo(shipment);
            var delivered=http(get(path+"/shipment"),user,null,200);
            assertThat(http(get("/api/v1/admin/orders/"+order+"/shipment"),admin,null,200)).isEqualTo(delivered);
            assertThat(delivered.path("version").intValue()).isEqualTo(3);
            assertThat(delivered.path("status").asText()).isEqualTo("delivered");
            assertThat(delivered.path("events").size()).isEqualTo(2);
            assertThat(delivered.path("lastSyncedAt").isNull()).isTrue();
            assertThat(http(get("/api/v1/reward-claims/"+order),user,null,200).path("status").asText()).isEqualTo("completed");
            assertThat(http(get("/api/v1/me/orders").param("status","completed"),user,null,200).at("/items/0/id").asText()).isEqualTo(order);
            assertThat(http(get("/api/v1/me/orders").param("status","fulfilling"),user,null,200).path("total").asInt()).isOne();
            http(put(edit),admin,label.deepCopy().put("version",3),409);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM physical_reward_shipment",Integer.class)).isOne();
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE action='order.ship' AND target_id=?",Integer.class,order)).isOne();
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE action='order.correct-shipment' AND target_id=?",Integer.class,order)).isOne();
        } finally {
            jdbc.update("DELETE FROM auth_session WHERE account_id=?",operator);
            jdbc.update("DELETE FROM admin_account_role WHERE account_id=?",operator);
            jdbc.update("DELETE FROM admin_account WHERE id=?",operator);
            jdbc.update("DELETE FROM admin_role_permission WHERE role_id='role-content-manager' AND permission_code='orders:ship'");
            recordingPermissions(false);
        }
    }
}
