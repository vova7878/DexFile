package com.v7878.dex.smali.parser;

import static com.v7878.dex.DexConstants.HIDDENAPI_FLAG_CORE_PLATFORM_API;
import static com.v7878.dex.DexConstants.HIDDENAPI_FLAG_TEST_API;

import java.util.List;

public final class HiddenApiFlags {
    private HiddenApiFlags() {
    }

    public static final List<String> LISTS = List.of(
            "whitelist", "greylist", "blacklist", "greylist-max-o",
            "greylist-max-p", "greylist-max-q", "greylist-max-r", "greylist-max-s");

    public static int valueOfName(String name) {
        return switch (name) {
            case "core-platform-api" -> HIDDENAPI_FLAG_CORE_PLATFORM_API;
            case "test-api" -> HIDDENAPI_FLAG_TEST_API;
            default -> LISTS.indexOf(name);
        };
    }
}
