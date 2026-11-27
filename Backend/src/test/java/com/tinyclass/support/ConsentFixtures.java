package com.tinyclass.support;

import com.tinyclass.family.ChildPrivacyService;

import java.util.Map;

public final class ConsentFixtures {
    private ConsentFixtures() {}

    public static Map<String, Object> acceptedConsent() {
        return Map.of("noticeVersion", ChildPrivacyService.NOTICE_VERSION, "representativeConsented", true,
                "birthDate", "2022-04-08", "childConfirmed", true, "photosAllowed", true, "videosAllowed", true);
    }
}
