package com.chengxinjian.user;

import com.chengxinjian.common.BusinessException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static com.chengxinjian.user.UserModels.*;

@Service
public class UserService {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final com.chengxinjian.catalog.Entitlements entitlements;
    public UserService(JdbcTemplate jdbc, ObjectMapper json, com.chengxinjian.catalog.Entitlements entitlements) {
        this.jdbc=jdbc; this.json=json; this.entitlements=entitlements;
    }
    public void requireActive(String id, boolean lock) {
        var rows=jdbc.queryForList("SELECT status FROM app_user WHERE id=?"+(lock ? " FOR UPDATE" : ""),String.class,id);
        if (rows.isEmpty()) { throw BusinessException.unauthenticated(); }
        if ("banned".equals(rows.getFirst())) { throw new BusinessException(HttpStatus.FORBIDDEN,"ACCOUNT_BANNED","账号已被封禁"); }
        if (!"active".equals(rows.getFirst())) { throw new BusinessException(HttpStatus.FORBIDDEN,"ACCOUNT_UNAVAILABLE","账号当前不可用"); }
    }
    public User profile(String id) {
        requireActive(id,false);
        return accountProfile(id);
    }
    User accountProfile(String id) {
        return jdbc.queryForObject("""
            SELECT u.nickname,u.status,u.phone,u.teacher_role,u.version,a.review_status,
              CASE WHEN a.review_status='approved' THEN a.public_url END AS public_url FROM app_user u
            LEFT JOIN user_profile_avatar p ON p.user_id=u.id
            LEFT JOIN media_asset a ON a.id=p.asset_id AND a.owner_user_id=u.id AND a.purpose='avatar'
              AND a.status='ready'
            WHERE u.id=?
            """,(rs,n)->new User(id,rs.getString("nickname"),rs.getString("public_url"),mask(rs.getString("phone")),false,
            roles(id,rs.getBoolean("teacher_role")),rs.getString("status"),entitlements.membership(id),settings(id).theme(),rs.getInt("version"),rs.getString("review_status")),id);
    }
    @Transactional
    public User editProfile(String id,ProfileEdit input) {
        requireActive(id,true);
        if (input.nickname==null && input.avatarAssetId==null) throw BusinessException.invalid("请提供昵称或头像");
        var current=jdbc.queryForMap("""
            SELECT u.nickname,u.version,p.asset_id FROM app_user u
            LEFT JOIN user_profile_avatar p ON p.user_id=u.id WHERE u.id=?
            """,id);
        String name=input.nickname==null ? (String)current.get("nickname") : input.nickname.strip();
        if (name.isEmpty() || name.codePointCount(0,name.length())>32 || name.codePoints().anyMatch(Character::isISOControl))
            throw BusinessException.invalid("昵称应为 1 至 32 个可显示字符");
        boolean newAvatar=input.avatarAssetId!=null && !input.avatarAssetId.equals(current.get("asset_id"));
        if (name.equals(current.get("nickname")) && !newAvatar) return accountProfile(id);
        if (input.version!=null && input.version!=((Number)current.get("version")).intValue())
            throw new BusinessException(HttpStatus.CONFLICT,"VERSION_CONFLICT","个人资料已更新，请重新读取");
        if (newAvatar) {
            var rows=jdbc.queryForList("SELECT status,review_status FROM media_asset WHERE id=? AND owner_user_id=? AND purpose='avatar' FOR UPDATE",input.avatarAssetId,id);
            if (rows.isEmpty()) throw BusinessException.notFound();
            if (!"ready".equals(rows.getFirst().get("status")) || "rejected".equals(rows.getFirst().get("review_status")))
                throw new BusinessException(HttpStatus.CONFLICT,"AVATAR_UNAVAILABLE","头像尚未完成校验或审核已驳回");
            jdbc.update("INSERT INTO user_profile_avatar(user_id,asset_id) VALUES (?,?) ON DUPLICATE KEY UPDATE asset_id=?",id,input.avatarAssetId,input.avatarAssetId);
        }
        jdbc.update("UPDATE app_user SET nickname=?,version=version+1,updated_at=CURRENT_TIMESTAMP WHERE id=?",name,id);
        return accountProfile(id);
    }

    static String mask(String phone) { return phone==null ? null : phone.substring(0,3)+"****"+phone.substring(7); }
    private List<String> roles(String id, boolean assigned) {
        if (assigned) return List.of("user","teacher");
        long linked=jdbc.queryForObject("SELECT COUNT(*) FROM content_teacher WHERE user_id=? AND status<>'archived'",Long.class,id);
        return linked>0 ? List.of("user","teacher") : List.of("user");
    }
    public Settings settings(String id) {
        return jdbc.queryForObject("SELECT settings_json,version FROM user_settings WHERE user_id=?",(rs,n)->decode(rs.getString(1)).withVersion(rs.getInt(2)),id);
    }
    @Transactional
    public Settings updateSettings(String id, Settings input) {
        requireActive(id,true);
        if (!List.of(0.5,0.75,1.0,1.25,1.5,2.0).contains(input.defaultSpeed())) { throw BusinessException.invalid("不支持此播放倍速"); }
        if (input.practiceReminderEnabled() && input.practiceReminderTime()==null) { throw BusinessException.invalid("请设置练习提醒时间"); }
        // End-bell choices require the media/configuration pipeline; do not accept unapproved asset references.
        if (input.endBellAssetId()!=null) { throw BusinessException.invalid("当前没有可选的结束提示音资产"); }
        var current=settings(id);
        if (input.version()!=null && !input.version().equals(current.version())) {
            throw new BusinessException(HttpStatus.CONFLICT,"VERSION_CONFLICT","设置已更新，请重新读取");
        }
        var result=input.withVersion(current.version()+1);
        jdbc.update("UPDATE user_settings SET settings_json=?,version=? WHERE user_id=? AND version=?",encode(result),result.version(),id,current.version());
        return result;
    }
    String encode(Settings value) {
        try { return json.writeValueAsString(value); }
        catch (JsonProcessingException e) { throw new IllegalStateException("Settings serialization failed"); }
    }
    private Settings decode(String value) {
        try { return json.readValue(value,Settings.class); }
        catch (JsonProcessingException e) { throw new IllegalStateException("Settings decoding failed"); }
    }
}
