package com.yourname.radaraddon.vs2;
import java.util.IdentityHashMap;
import java.util.function.IntFunction;
import java.util.function.ToIntFunction;

/** Classify each immutable section state once, in the original x-fastest voxel order. */
public final class VsAheadKinds {
    private VsAheadKinds() {}
    public static <T> byte[] classify(IntFunction<T> stateAt, ToIntFunction<T> kind) {
        byte[] out = new byte[4096];
        IdentityHashMap<T, Byte> memo = new IdentityHashMap<>();
        T last = null;
        byte lastKind = 0, first = -1;
        boolean same = true;
        for (int i=0; i<out.length; i++) {
            T state=stateAt.apply(i);
            if (i==0 || state!=last) {
                Byte cached=memo.get(state);
                if(cached==null) {
                    cached=(byte)kind.applyAsInt(state);
                    memo.put(state,cached);
                }
                last=state;
                lastKind=cached;
            }
            out[i]=lastKind;
            if(i==0) first=lastKind;
            else if(lastKind!=first) same=false;
        }
        return same ? new byte[]{first} : out;
    }
}
