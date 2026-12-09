package com.v7878.dex;

import java.util.Objects;

public final class WriteOptions extends DexOptions<WriteOptions> {
    private static final float DEFAULT_CLASS_SIZE_HINT = 0.7f;

    /**
     * For milestone dex versions in FIX_ALL mode, const-string/jumbo is
     * always replaced with const-string, and an index that is too large
     * fails when the instruction is written
     */
    public enum StringFix {
        /**
         * const-string and const-string/jumbo instructions are written
         * unchanged
         */
        NONE,
        /**
         * const-string becomes const-string/jumbo once its index exceeds
         * 16 bits, for non-milestone dex versions
         */
        FIX_JUMBO,
        /**
         * Picks the smallest instruction for string constants
         */
        FIX_ALL
    }

    public enum RawFix {
        DO_NOT_TOUCH, USE_WRAPPER, USE_RAW
    }

    private final DexVersion dex_version;

    private final StringFix string_fix;

    private final RawFix raw_fix;
    private final Integer compact_flags;
    private final boolean sort_defs;

    /**
     * Hint for the initial capacity of the output buffer: where the
     * classes of the written dex fall between the smallest (0) and the
     * largest (1) classes of a typical application. The writer combines
     * it with the class count to pre-allocate the output buffer; it never
     * changes the written bytes
     */
    private final float class_size_hint;

    WriteOptions(DexVersion dex_version, StringFix string_fix,
                 RawFix raw_fix, Integer compact_flags,
                 boolean sort_defs, float class_size_hint,
                 int api, boolean art,
                 boolean odex, boolean expanded_opcodes, boolean experimental_lambda,
                 boolean hiddenapi, boolean debug_info) {
        super(api, art, odex, expanded_opcodes, experimental_lambda, hiddenapi, debug_info);
        this.dex_version = Objects.requireNonNull(dex_version);
        this.string_fix = Objects.requireNonNull(string_fix);
        this.raw_fix = Objects.requireNonNull(raw_fix);
        this.compact_flags = compact_flags;
        this.sort_defs = sort_defs;
        this.class_size_hint = class_size_hint;
    }

    private WriteOptions() {
        super();
        this.dex_version = DexVersion.forApi(api);
        this.string_fix = StringFix.FIX_JUMBO;
        this.raw_fix = RawFix.DO_NOT_TOUCH;
        this.compact_flags = null;
        this.sort_defs = false;
        this.class_size_hint = DEFAULT_CLASS_SIZE_HINT;
    }

    @Override
    public void validate() {
        dex_version.checkApi(api);
        if (!dex_version.isCompact() && compact_flags != null) {
            throw new IllegalArgumentException("Compact dex flags is not null for " + dex_version);
        }
        super.validate();
    }

    @Override
    protected WriteOptions dup(int api, boolean art, boolean odex,
                               boolean expanded_opcodes, boolean experimental_lambda,
                               boolean hiddenapi, boolean debug_info) {
        return new WriteOptions(dex_version, string_fix, raw_fix, compact_flags,
                sort_defs, class_size_hint, api, art, odex, expanded_opcodes,
                experimental_lambda, hiddenapi, debug_info);
    }

    public DexVersion getDexVersion() {
        return dex_version;
    }

    public WriteOptions withDexVersion(DexVersion version) {
        return new WriteOptions(version, string_fix, raw_fix, compact_flags,
                sort_defs, class_size_hint, api, art, odex, expanded, experimental_lambda, hiddenapi, debug_info);
    }

    public Integer getCDEXFlags() {
        return compact_flags;
    }

    public WriteOptions withCDEXFlags(Integer flags) {
        return new WriteOptions(dex_version, string_fix, raw_fix, flags,
                sort_defs, class_size_hint, api, art, odex, expanded, experimental_lambda, hiddenapi, debug_info);
    }

    public boolean isClassSorting() {
        return sort_defs;
    }

    public WriteOptions withClassSorting(boolean sort) {
        return new WriteOptions(dex_version, string_fix, raw_fix, compact_flags,
                sort, class_size_hint, api, art, odex, expanded, experimental_lambda, hiddenapi, debug_info);
    }

    public StringFix getStringFix() {
        return string_fix;
    }

    public WriteOptions withStringFix(StringFix string_fix) {
        return new WriteOptions(dex_version, string_fix, raw_fix, compact_flags,
                sort_defs, class_size_hint, api, art, odex, expanded, experimental_lambda, hiddenapi, debug_info);
    }

    public RawFix getRawFix() {
        return raw_fix;
    }

    public WriteOptions withRawFix(RawFix raw_fix) {
        return new WriteOptions(dex_version, string_fix, raw_fix, compact_flags,
                sort_defs, class_size_hint, api, art, odex, expanded, experimental_lambda, hiddenapi, debug_info);
    }

    public float getClassSizeHint() {
        return class_size_hint;
    }

    /**
     * The hint is only a buffer sizing prior: an imprecise value costs
     * extra growth of the output buffer, never a wrong result. Values
     * outside of [0, 1] clamp to the nearest bound, NaN falls back to
     * the default
     */
    public WriteOptions withClassSizeHint(float class_size_hint) {
        float clamped = Float.isNaN(class_size_hint) ? DEFAULT_CLASS_SIZE_HINT
                : Math.min(1f, Math.max(0f, class_size_hint));
        return new WriteOptions(dex_version, string_fix, raw_fix, compact_flags,
                sort_defs, clamped, api, art, odex, expanded, experimental_lambda, hiddenapi, debug_info);
    }

    public static WriteOptions defaultOptions() {
        return new WriteOptions();
    }
}
