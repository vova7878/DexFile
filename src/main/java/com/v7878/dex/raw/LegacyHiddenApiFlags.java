package com.v7878.dex.raw;

import static com.v7878.dex.DexConstants.ACC_NATIVE;
import static com.v7878.dex.DexConstants.ACC_VISIBILITY_MASK;
import static com.v7878.dex.DexConstants.HIDDENAPI_FLAG_BLOCKED;
import static com.v7878.dex.DexConstants.HIDDENAPI_FLAG_CORE_PLATFORM_API;
import static com.v7878.dex.DexConstants.HIDDENAPI_FLAG_MAX_TARGET_O;
import static com.v7878.dex.DexConstants.HIDDENAPI_FLAG_MAX_TARGET_P;
import static com.v7878.dex.DexConstants.HIDDENAPI_FLAG_MAX_TARGET_Q;
import static com.v7878.dex.DexConstants.HIDDENAPI_FLAG_MAX_TARGET_R;
import static com.v7878.dex.DexConstants.HIDDENAPI_FLAG_MAX_TARGET_S;
import static com.v7878.dex.DexConstants.HIDDENAPI_FLAG_SDK;
import static com.v7878.dex.DexConstants.HIDDENAPI_FLAG_TEST_API;
import static com.v7878.dex.DexConstants.HIDDENAPI_FLAG_UNSUPPORTED;
import static com.v7878.dex.DexConstants.HIDDENAPI_LIST_MASK;
import static com.v7878.dex.DexConstants.HIDDENAPI_P_BLACKLIST;
import static com.v7878.dex.DexConstants.HIDDENAPI_P_DARK_GREYLIST;
import static com.v7878.dex.DexConstants.HIDDENAPI_P_LIGHT_GREYLIST;
import static com.v7878.dex.DexConstants.HIDDENAPI_P_NATIVE_SECOND_BIT;
import static com.v7878.dex.DexConstants.HIDDENAPI_P_SECOND_BIT;
import static com.v7878.dex.DexConstants.HIDDENAPI_P_WHITELIST;
import static com.v7878.dex.DexConstants.HIDDENAPI_V1_CORE_PLATFORM_API;
import static com.v7878.dex.DexConstants.HIDDENAPI_V1_LIST_MASK;
import static com.v7878.dex.DexConstants.HIDDENAPI_V1_TEST_API;
import static com.v7878.dex.util.Checks.shouldNotReachHere;
import static com.v7878.dex.util.Preconditions.hasValidVisibility;

/*
 * The first bit is encoded as an inversion of the visibility flags
 * (public/private/protected). At most one of them can be set for any given class
 * member. If two or three are set, the first bit is interpreted as set and the
 * actual visibility flags as the complement of the encoded flags.
 *
 * The second bit is encoded as bit 5 for fields and non-native methods, where it
 * carries no other meaning. If a method is native (bit 8 set), bit 9 is used.
 *
 * The bits are selected so that they never increase the length of the unsigned
 * LEB-128 encoding of the access flags.
 */
final class LegacyHiddenApiFlags {
    private LegacyHiddenApiFlags() {
    }

    static int decodeSection(int api, int flags) {
        if (api >= 31) return flags;
        return (flags & HIDDENAPI_V1_LIST_MASK)
                | ((flags & (HIDDENAPI_V1_CORE_PLATFORM_API | HIDDENAPI_V1_TEST_API)) << 1);
    }

    static int encodeSection(int api, int flags) {
        int list = flags & HIDDENAPI_LIST_MASK;
        int maxList = switch (api) {
            case 29 -> HIDDENAPI_FLAG_MAX_TARGET_P;
            case 30 -> HIDDENAPI_FLAG_MAX_TARGET_Q;
            case 31, 32 -> HIDDENAPI_FLAG_MAX_TARGET_R;
            default -> HIDDENAPI_FLAG_MAX_TARGET_S;
        };
        if (list > maxList || (api == 29 && (flags & HIDDENAPI_FLAG_TEST_API) != 0)) {
            throw new IllegalArgumentException("Unsupported hidden API flags for API " + api + ": " + flags);
        }
        if (api >= 31) return flags;
        return list | ((flags & (HIDDENAPI_FLAG_CORE_PLATFORM_API | HIDDENAPI_FLAG_TEST_API)) >>> 1);
    }

    private static int getSecondFlag(int access_flags) {
        return (access_flags & ACC_NATIVE) == 0 ? HIDDENAPI_P_SECOND_BIT : HIDDENAPI_P_NATIVE_SECOND_BIT;
    }

    public static int encrypt(int access_flags, int hiddenapi_flags) {
        hiddenapi_flags = switch (hiddenapi_flags) {
            case HIDDENAPI_FLAG_SDK -> HIDDENAPI_P_WHITELIST;
            case HIDDENAPI_FLAG_UNSUPPORTED -> HIDDENAPI_P_LIGHT_GREYLIST;
            case HIDDENAPI_FLAG_MAX_TARGET_O -> HIDDENAPI_P_DARK_GREYLIST;
            case HIDDENAPI_FLAG_BLOCKED -> HIDDENAPI_P_BLACKLIST;
            default -> throw new IllegalArgumentException(String.format(
                    "Invalid hidden api flag: %d", hiddenapi_flags));
        };
        if ((hiddenapi_flags & 0x1) != 0) {
            access_flags ^= ACC_VISIBILITY_MASK;
        }
        if ((hiddenapi_flags & 0x2) != 0) {
            int second_flag = getSecondFlag(access_flags);
            access_flags |= second_flag;
        }
        return access_flags;
    }

    public static long decrypt(int access_flags) {
        int hiddenapi_flags = 0;
        // First bit
        {
            if (!hasValidVisibility(access_flags)) {
                access_flags ^= ACC_VISIBILITY_MASK;
                hiddenapi_flags |= 0x1;
            }
        }
        // Second bit
        {
            int second_flag = getSecondFlag(access_flags);
            if ((access_flags & second_flag) != 0) {
                access_flags &= ~second_flag;
                hiddenapi_flags |= 0x2;
            }
        }
        hiddenapi_flags = switch (hiddenapi_flags) {
            case HIDDENAPI_P_WHITELIST -> HIDDENAPI_FLAG_SDK;
            case HIDDENAPI_P_LIGHT_GREYLIST -> HIDDENAPI_FLAG_UNSUPPORTED;
            case HIDDENAPI_P_DARK_GREYLIST -> HIDDENAPI_FLAG_MAX_TARGET_O;
            case HIDDENAPI_P_BLACKLIST -> HIDDENAPI_FLAG_BLOCKED;
            default -> throw shouldNotReachHere();
        };
        return access_flags & 0xffffffffL |
                (hiddenapi_flags & 0xffffffffL) << 32;
    }
}
