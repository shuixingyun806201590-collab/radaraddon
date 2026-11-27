package com.yourname.radaraddon.world;

public final class ChunkFreePolicyChecks {
    private static int checks;
    private static void expect(boolean expected, boolean actual, String name) {
        if (expected != actual) throw new AssertionError(name);
        checks++;
    }
    public static void main(String[] args) {
        for (int bits = 0; bits < 64; bits++) {
            boolean on = (bits & 1) != 0, hooks = (bits & 2) != 0, own = (bits & 4) != 0;
            boolean tag = (bits & 8) != 0, logical = (bits & 16) != 0, live = (bits & 32) != 0;
            for (int count : new int[]{-1, 0, 300, 1023, 1024, 1025}) {
                boolean want = bits == 47 && count >= 0 && count <= 1023;
                expect(want, ChunkFreePolicy.admit(on, hooks, own, tag, logical, live, count), "admit " + bits + "/" + count);
            }
        }
        for (int flags = 0; flags < 4; flags++) {
            boolean server = (flags & 1) != 0, own = (flags & 2) != 0;
            for (int top : new int[]{0, 1, 2, 64, 65}) for (int free : new int[]{0, 1, 2})
                for (int strict : new int[]{0, 1}) for (int off : new int[]{0, 1}) {
                    boolean want = flags == 3 && top >= 1 && top <= 64 && free != 0 && strict + off == 0;
                    expect(want, ChunkFreePolicy.scope(server, top, 64, own, free, strict, off), "scope");
                }
        }
        expect(false, ChunkFreePolicy.contact(true, true, 10, 20), "loaded");
        expect(false, ChunkFreePolicy.contact(false, false, 10, 20), "unknown");
        expect(false, ChunkFreePolicy.contact(false, true, Double.NaN, 20), "nan");
        expect(false, ChunkFreePolicy.contact(false, true, Double.NEGATIVE_INFINITY, 20), "infinite");
        expect(false, ChunkFreePolicy.contact(false, true, 21, 20), "above");
        expect(true, ChunkFreePolicy.contact(false, true, 20, 20), "equal");
        expect(true, ChunkFreePolicy.contact(false, true, 19, 20), "below");
        expect(false, ChunkFreePolicy.expire(10, Long.MIN_VALUE), "not contacted");
        expect(false, ChunkFreePolicy.expire(9, 10), "clock before contact");
        expect(false, ChunkFreePolicy.expire(10, 10), "same tick");
        expect(false, ChunkFreePolicy.expire(11, 10), "one tick");
        expect(true, ChunkFreePolicy.expire(12, 10), "two ticks");
        expect(true, ChunkFreePolicy.expire(20, 10), "late");
        expect(false, ChunkFreeHookAudit.serverReady(), "empty server audit");
        expect(false, ChunkFreeHookAudit.clientReady(), "empty client audit");
        for (int bit : new int[]{1, 2, 4, 8, 16}) {
            ChunkFreeHookAudit.mark(bit);
            expect(false, ChunkFreeHookAudit.serverReady(), "partial server audit");
        }
        ChunkFreeHookAudit.mark(32);
        expect(true, ChunkFreeHookAudit.serverReady(), "all server hooks");
        expect(false, ChunkFreeHookAudit.clientReady(), "missing client hook");
        ChunkFreeHookAudit.mark(64);
        expect(true, ChunkFreeHookAudit.clientReady(), "all client hooks");
        System.out.println("HSE-FLY-1 policy: " + checks + " assertions passed");
    }
}
