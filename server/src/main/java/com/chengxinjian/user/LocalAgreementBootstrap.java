package com.chengxinjian.user;

import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@Profile({"local & !prod","staging-agreements"})
public class LocalAgreementBootstrap implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    private final AgreementService agreements;
    public LocalAgreementBootstrap(JdbcTemplate jdbc,AgreementService agreements) { this.jdbc=jdbc;this.agreements=agreements; }
    @Override public void run(ApplicationArguments args) {
        boolean staging=agreements.preview() && !agreements.local();
        for (String type:new String[]{"privacy","user"}) {
            try {
                jdbc.update("INSERT INTO agreement_version(agreement_type,version,title,content,effective_at,published,test_only) VALUES (?,?,?,?,?,TRUE,TRUE)",
                    type,staging?"staging-test-2026-11-30":"local-test-2026-11-09",
                    (staging?"【仅供测试】":"【仅本地测试，未经甲方批准】")+(type.equals("privacy") ? "隐私政策" : "用户协议"),
                    staging?(type.equals("privacy")?"隔离测试会保存微信开发身份、协议版本与确认时间。":"本服务仅供指定人员验证登录与协议确认流程。")+
                    "仅供开发联调，未经甲方批准。":"仅供开发联调，不是对外协议，不得用于正式注册或发布。",Timestamp.from(Instant.parse(staging?"2026-11-30T00:00:00Z":"2026-11-09T00:00:00Z")));
            } catch (DuplicateKeyException ignored) { /* Never replace approved content or existing versions. */ }
        }
    }
}
