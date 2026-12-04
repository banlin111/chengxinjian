package com.chengxinjian.catalog;

import com.chengxinjian.common.ApiResponse;
import com.chengxinjian.practice.PracticeRules;
import com.chengxinjian.user.AgreementService;
import com.chengxinjian.user.UserModels.AgreementRef;
import com.chengxinjian.user.UserModels.Theme;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
public class BootstrapController {
    enum Platform { wechat_android, wechat_ios, wechat_harmony, wechat_windows }
    record Capabilities(boolean virtualPayment, boolean physicalPayment, boolean live, boolean backgroundAudio,
                        boolean foregroundMixer, int maxMixTracks, String backgroundMix, boolean subscriptionMessages) {}
    record Support(String phone, String hours, boolean wechatCustomerServiceEnabled) {}
    record Template(String purpose, String templateId) {}
    record Bootstrap(String contractVersion, Instant serverTime, String timezone, Theme defaultTheme, List<Theme> themes,
                     Capabilities capabilities, List<AgreementRef> agreements, Support support,
                     PracticeRules practiceRules, List<Template> subscriptionTemplates) {}

    private final Clock clock;
    private final PracticeRules rules;
    private final AgreementService agreements;

    BootstrapController(Clock clock, PracticeRules rules, AgreementService agreements) {
        this.clock = clock;
        this.rules = rules;
        this.agreements = agreements;
    }

    @GetMapping("/api/v1/bootstrap")
    public ApiResponse<Bootstrap> bootstrap(@RequestParam Platform platform,
            @RequestParam @NotBlank @Size(max=64) String clientVersion,
            @RequestParam @NotBlank @Size(max=64) String sdkVersion) {
        var capabilities = new Capabilities(false, false, false, true, true, PracticeRules.MAX_MIX_TRACKS, "none", false);
        return ApiResponse.ok(new Bootstrap("0.3.0", clock.instant(), "Asia/Shanghai", Theme.forest, List.of(Theme.values()),
            capabilities, agreements.currentReferences(), new Support(null, "", false), rules, List.of()));
    }
}
