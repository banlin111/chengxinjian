package com.chengxinjian.practice;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public record PracticeRules(
        @Value("${app.practice.min-timer-seconds:1}") int minTimerSeconds,
        @Value("${app.practice.max-timer-seconds:2147483647}") int maxTimerSeconds,
        @Value("${app.practice.checkin-seconds:0}") int checkinSeconds,
        @Value("${app.practice.rule-version:}") String ruleVersion) {
    public static final int MAX_MIX_TRACKS = 5;

    public PracticeRules {
        if (minTimerSeconds < 1 || maxTimerSeconds < minTimerSeconds)
            throw new IllegalArgumentException("Invalid practice timer range");
        if (checkinSeconds < 0 || ruleVersion.length() > 80 || (checkinSeconds > 0) == ruleVersion.isBlank())
            throw new IllegalArgumentException("Configure a positive checkin threshold and rule version together");
    }
}
