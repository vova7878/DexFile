package com.v7878.dex;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

class OpcodeCandidatesTest {
    private static final int SWEEP_MAX_API = 64;

    private static ReadOptions optionsOf(int api, int bits) {
        return ReadOptions.defaultOptions()
                .withTargetApi(api)
                .withTargetForArt((bits & 1) != 0)
                .withOdexInstructions((bits & 2) != 0)
                .withExpandedInstructions((bits & 4) != 0)
                .withLambdaInstructions((bits & 8) != 0);
    }

    private static List<ReadOptions> validOptions(DexVersion dex) {
        var out = new ArrayList<ReadOptions>();
        for (int api = dex.getMinApi(); api <= Math.min(dex.getMaxApi(), SWEEP_MAX_API); api++) {
            for (int bits = 0; bits < 16; bits++) {
                var options = optionsOf(api, bits);
                if (options.getTargetApi() != api) {
                    continue;
                }
                try {
                    options.validate();
                    dex.checkApi(api);
                } catch (IllegalArgumentException ignored) {
                    continue;
                }
                out.add(options);
            }
        }
        return out;
    }

    private static final Map<DexVersion, Map<Integer, EnumSet<Opcode>>> REACHABLE =
            new EnumMap<>(DexVersion.class);

    private static final List<String> COLLISIONS = new ArrayList<>();

    static {
        for (var dex : DexVersion.values()) {
            var reachable = new HashMap<Integer, EnumSet<Opcode>>();
            for (var options : validOptions(dex)) {
                var seen = new HashMap<Integer, Opcode>();
                for (var opcode : Opcode.values()) {
                    Integer value = opcode.getValue(dex, options);
                    if (value == null) {
                        continue;
                    }
                    var previous = seen.put(value, opcode);
                    if (previous != null) {
                        COLLISIONS.add(dex + " api=" + options.getTargetApi() + " value=0x"
                                + Integer.toHexString(value) + ": " + previous + ", " + opcode);
                    }
                    reachable.computeIfAbsent(value, k -> EnumSet.noneOf(Opcode.class)).add(opcode);
                }
            }
            REACHABLE.put(dex, reachable);
        }
    }

    private static TreeSet<Integer> allValues() {
        var values = new TreeSet<Integer>();
        for (int i = 0; i < 256; i++) {
            values.add(i);
        }
        for (var reachable : REACHABLE.values()) {
            values.addAll(reachable.keySet());
        }
        return values;
    }

    private static EnumSet<Opcode> reachable(DexVersion dex, int value) {
        var set = REACHABLE.get(dex).get(value);
        return set == null ? EnumSet.noneOf(Opcode.class) : EnumSet.copyOf(set);
    }

    private static String describe(DexVersion dex, int value) {
        return dex + ", value 0x" + Integer.toHexString(value);
    }

    private static void assertExact(DexVersion dex) {
        for (int value : allValues()) {
            assertEquals(reachable(dex, value), Opcode.candidates(value, dex), describe(dex, value));
        }
    }

    @Test
    void candidatesNeverMissAReachableOpcode() {
        for (var dex : DexVersion.values()) {
            for (int value : allValues()) {
                var missing = reachable(dex, value);
                missing.removeAll(Opcode.candidates(value, dex));
                assertEquals(EnumSet.noneOf(Opcode.class), missing, describe(dex, value));
            }
        }
    }

    @Test
    void dex035CandidatesAreExact() {
        assertExact(DexVersion.DEX035);
    }

    @Test
    void candidatesFilterByDexVersionOnly() {
        for (var dex : DexVersion.values()) {
            var expected = new HashMap<Integer, EnumSet<Opcode>>();
            for (int api = DexConstants.API_M1; api <= SWEEP_MAX_API; api++) {
                for (int bits = 0; bits < 16; bits++) {
                    var options = optionsOf(api, bits);
                    if (options.getTargetApi() != api) {
                        continue;
                    }
                    for (var opcode : Opcode.values()) {
                        Integer value = opcode.getValue(dex, options);
                        if (value != null) {
                            expected.computeIfAbsent(value, k -> EnumSet.noneOf(Opcode.class)).add(opcode);
                        }
                    }
                }
            }
            var values = allValues();
            values.addAll(expected.keySet());
            for (int value : values) {
                var want = expected.getOrDefault(value, EnumSet.noneOf(Opcode.class));
                assertEquals(want, Opcode.candidates(value, dex), describe(dex, value));
            }
        }
    }

    @Test
    void optionSetsNeverMapTwoOpcodesToOneValue() {
        assertEquals(List.of(), COLLISIONS);
    }

    @Test
    void prereleaseEncodingsDoNotLeakIntoStandardDex() {
        assertEquals(EnumSet.of(Opcode.CONST_HIGH16), Opcode.candidates(0x15, DexVersion.DEX035));
        assertEquals(EnumSet.of(Opcode.THROW_VERIFICATION_ERROR, Opcode.IPUT_CHAR_QUICK),
                Opcode.candidates(0xed, DexVersion.DEX035));
    }
}
