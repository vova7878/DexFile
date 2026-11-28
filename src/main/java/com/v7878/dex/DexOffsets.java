package com.v7878.dex;

public final class DexOffsets {
    private DexOffsets() {
    }

    // header sizes
    public static final int BASE_HEADER_SIZE = 0x70;
    public static final int DEXCONTAINER_HEADER_SIZE = BASE_HEADER_SIZE + 4 * 2;
    public static final int COMPACT_HEADER_SIZE = BASE_HEADER_SIZE + 4 * 6;

    public static int headerSize(DexVersion version) {
        return switch (version) {
            case DEX007 -> M1_HEADER_SIZE;
            case DEX009 -> M3_HEADER_SIZE;
            case DEX013 -> M5_HEADER_SIZE;
            case DEX012 -> M4_HEADER_SIZE;
            case CDEX001 -> COMPACT_HEADER_SIZE;
            case DEX041 -> DEXCONTAINER_HEADER_SIZE;
            default -> BASE_HEADER_SIZE;
        };
    }

    // dex element sizes
    public static final int STRING_ID_SIZE = 4;
    public static final int TYPE_ID_SIZE = 4;
    public static final int FIELD_ID_SIZE = 8;
    public static final int PROTO_ID_SIZE = 12;
    public static final int METHOD_ID_SIZE = 8;
    public static final int METHOD_HANDLE_ID_SIZE = 8;
    public static final int CALL_SITE_ID_SIZE = 4;
    public static final int CLASS_DEF_SIZE = 32;
    public static final int TRY_ITEM_SIZE = 8;
    public static final int MAP_ITEM_SIZE = 12;

    // dex element alignments
    public static final int MAIN_SECTION_ALIGNMENT = 4;
    public static final int DATA_SECTION_ALIGNMENT = 8;
    public static final int MAP_ALIGNMENT = 4;
    public static final int TYPE_LIST_ALIGNMENT = 4;
    public static final int TRY_ITEM_ALIGNMENT = 4;
    public static final int CODE_ITEM_ALIGNMENT = 4;
    public static final int COMPACT_CODE_ITEM_ALIGNMENT = 2;
    public static final int PAYLOAD_INSTRUCTION_ALIGNMENT = 4;
    public static final int ANNOTATION_SET_ALIGNMENT = 4;
    public static final int ANNOTATION_SET_LIST_ALIGNMENT = 4;
    public static final int ANNOTATION_DIRECTORY_ALIGNMENT = 4;
    public static final int HIDDENAPI_ALIGNMENT = 4;
    public static final int COMPACT_OFFSET_TABLE_ALIGNMENT = 4;

    // header offsets
    public static final int MAGIC_OFFSET = 0;
    public static final int CHECKSUM_OFFSET = 8;
    public static final int CHECKSUM_DATA_START_OFFSET = 12;
    public static final int SIGNATURE_OFFSET = 12;
    public static final int SIGNATURE_SIZE = 20;
    public static final int SIGNATURE_DATA_START_OFFSET = 32;
    public static final int FILE_SIZE_OFFSET = 32;
    public static final int HEADER_SIZE_OFFSET = 36;
    public static final int ENDIAN_TAG_OFFSET = 40;
    public static final int LINK_SIZE_OFFSET = 44;
    public static final int LINK_START_OFFSET = 48;
    public static final int MAP_OFFSET = 52;
    public static final int STRING_COUNT_OFFSET = 56;
    public static final int STRING_START_OFFSET = 60;
    public static final int TYPE_COUNT_OFFSET = 64;
    public static final int TYPE_START_OFFSET = 68;
    public static final int PROTO_COUNT_OFFSET = 72;
    public static final int PROTO_START_OFFSET = 76;
    public static final int FIELD_COUNT_OFFSET = 80;
    public static final int FIELD_START_OFFSET = 84;
    public static final int METHOD_COUNT_OFFSET = 88;
    public static final int METHOD_START_OFFSET = 92;
    public static final int CLASS_COUNT_OFFSET = 96;
    public static final int CLASS_START_OFFSET = 100;
    public static final int DATA_SIZE_OFFSET = 104;
    public static final int DATA_START_OFFSET = 108;

    public static final int CONTAINER_SIZE_OFFSET = 112;
    public static final int HEADER_OFF_OFFSET = 116;

    public static final int FEATURE_FLAGS_OFFSET = 112;
    public static final int DEBUG_INFO_OFFSETS_POS_OFFSET = 116;
    public static final int DEBUG_INFO_OFFSETS_TABLE_OFFSET = 120;
    public static final int DEBUG_INFO_BASE_OFFSET = 124;

    // m5 constants
    public static final int M5_HEADER_SIZE = 0x7c;
    public static final int M5_STRING_COUNT_OFFSET = 0x30;
    public static final int M5_STRING_START_OFFSET = 0x34;
    public static final int M5_TYPE_COUNT_OFFSET = 0x3c;
    public static final int M5_TYPE_START_OFFSET = 0x40;
    public static final int M5_FIELD_COUNT_OFFSET = 0x44;
    public static final int M5_FIELD_START_OFFSET = 0x48;
    public static final int M5_METHOD_COUNT_OFFSET = 0x4c;
    public static final int M5_METHOD_START_OFFSET = 0x50;
    public static final int M5_CLASS_COUNT_OFFSET = 0x54;
    public static final int M5_CLASS_START_OFFSET = 0x58;

    // m5 dex element sizes
    public static final int M5_STRING_ID_SIZE = 8;
    public static final int M5_FIELD_ID_SIZE = 12;
    public static final int M5_METHOD_ID_SIZE = 12;
    public static final int M5_CLASS_DEF_SIZE = 36;

    // m5 dex element alignments
    public static final int M5_STATIC_FIELD_DEF_ALIGNMENT = 8;
    public static final int M5_INSTANCE_FIELD_DEF_ALIGNMENT = 4;

    // m3 constants
    public static final int M3_HEADER_SIZE = 0x5c;
    public static final int M3_STRING_COUNT_OFFSET = 0x30;
    public static final int M3_STRING_START_OFFSET = 0x34;
    public static final int M3_TYPE_COUNT_OFFSET = 0x3c;
    public static final int M3_TYPE_START_OFFSET = 0x40;
    public static final int M3_FIELD_COUNT_OFFSET = 0x44;
    public static final int M3_FIELD_START_OFFSET = 0x48;
    public static final int M3_METHOD_COUNT_OFFSET = 0x4c;
    public static final int M3_METHOD_START_OFFSET = 0x50;
    public static final int M3_CLASS_COUNT_OFFSET = 0x54;
    public static final int M3_CLASS_START_OFFSET = 0x58;

    // m3 dex element sizes
    public static final int M3_STRING_ID_SIZE = 8;
    public static final int M3_FIELD_ID_SIZE = 12;
    public static final int M3_METHOD_ID_SIZE = 12;
    public static final int M3_CLASS_DEF_SIZE = 32;

    // m3 dex element alignments
    public static final int M3_STATIC_FIELD_DEF_ALIGNMENT = 8;
    public static final int M3_INSTANCE_FIELD_DEF_ALIGNMENT = 4;

    // m4 constants (dex 012): every field of the m5 layout at the
    // same offsets — the header, the id tables, the class definition and
    // the four data areas are identical; only the magic differs
    public static final int M4_HEADER_SIZE = 0x7c;
    public static final int M4_STRING_COUNT_OFFSET = 0x30;
    public static final int M4_STRING_START_OFFSET = 0x34;
    public static final int M4_TYPE_COUNT_OFFSET = 0x3c;
    public static final int M4_TYPE_START_OFFSET = 0x40;
    public static final int M4_FIELD_COUNT_OFFSET = 0x44;
    public static final int M4_FIELD_START_OFFSET = 0x48;
    public static final int M4_METHOD_COUNT_OFFSET = 0x4c;
    public static final int M4_METHOD_START_OFFSET = 0x50;
    public static final int M4_CLASS_COUNT_OFFSET = 0x54;
    public static final int M4_CLASS_START_OFFSET = 0x58;

    // m4 dex element sizes
    public static final int M4_STRING_ID_SIZE = 8;
    public static final int M4_FIELD_ID_SIZE = 12;
    public static final int M4_METHOD_ID_SIZE = 12;
    public static final int M4_CLASS_DEF_SIZE = 36;

    // m4 dex element alignments
    public static final int M4_STATIC_FIELD_DEF_ALIGNMENT = 8;
    public static final int M4_INSTANCE_FIELD_DEF_ALIGNMENT = 4;

    // m1 constants (dex 007): the header and the id tables have the
    // m3 layout; the data area is uniformly 4-aligned, so the static
    // field list needs no padding and its items are only 4-aligned
    public static final int M1_HEADER_SIZE = 0x5c;
    public static final int M1_STRING_COUNT_OFFSET = 0x30;
    public static final int M1_STRING_START_OFFSET = 0x34;
    public static final int M1_TYPE_COUNT_OFFSET = 0x3c;
    public static final int M1_TYPE_START_OFFSET = 0x40;
    public static final int M1_FIELD_COUNT_OFFSET = 0x44;
    public static final int M1_FIELD_START_OFFSET = 0x48;
    public static final int M1_METHOD_COUNT_OFFSET = 0x4c;
    public static final int M1_METHOD_START_OFFSET = 0x50;
    public static final int M1_CLASS_COUNT_OFFSET = 0x54;
    public static final int M1_CLASS_START_OFFSET = 0x58;

    // m1 dex element sizes
    public static final int M1_STRING_ID_SIZE = 8;
    public static final int M1_FIELD_ID_SIZE = 12;
    public static final int M1_METHOD_ID_SIZE = 12;
    public static final int M1_CLASS_DEF_SIZE = 32;
}
