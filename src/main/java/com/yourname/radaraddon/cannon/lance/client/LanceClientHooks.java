package com.yourname.radaraddon.cannon.lance.client;

import com.yourname.radaraddon.cannon.lance.LanceBeamPacket;

/** 只经 SafeClientDispatch 反射进入，包类不引用客户端类。 */
public final class LanceClientHooks {
    private LanceClientHooks() {}

    public static void beam(LanceBeamPacket m) {
        LanceClientBeams.accept(m);
    }
}
