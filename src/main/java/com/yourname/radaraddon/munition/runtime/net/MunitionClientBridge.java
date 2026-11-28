package com.yourname.radaraddon.munition.runtime.net;

import com.yourname.radaraddon.destruction.BackfaceFxPayload;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.world.entity.Entity;

/** Common-side bridge; client setup installs handlers without loading client types on servers. */
public final class MunitionClientBridge {
    private static Consumer<MunitionBatchPacket> receiver = p -> {};
    private static Predicate<UUID> tracking = id -> false;
    private static Predicate<Entity> poseWriter = e -> false;
    private static Consumer<BackfaceFxPayload> backfaceReceiver = p -> {};
    private static Consumer<MunitionTrailPacket> trailReceiver = p -> {};
    private static Consumer<MunitionEventPacket> eventReceiver = p -> {};
    public static void installEvent(Consumer<MunitionEventPacket> receiver) { eventReceiver=receiver; }
    public static void acceptEvent(MunitionEventPacket p) { eventReceiver.accept(p); }
    private static Consumer<com.yourname.radaraddon.weaponecho.WeaponEchoPacket> echoReceiver=p->{};
    public static void installEcho(Consumer<com.yourname.radaraddon.weaponecho.WeaponEchoPacket> receiver){echoReceiver=receiver;}
    public static void acceptEcho(com.yourname.radaraddon.weaponecho.WeaponEchoPacket p){echoReceiver.accept(p);}
    private static Consumer<com.yourname.radaraddon.weaponecho.NativeFlightPacket> nativeFlightReceiver = p -> {};
    public static void installNativeFlight(Consumer<com.yourname.radaraddon.weaponecho.NativeFlightPacket> receiver) { nativeFlightReceiver = receiver; }
    public static void acceptNativeFlight(com.yourname.radaraddon.weaponecho.NativeFlightPacket packet) { nativeFlightReceiver.accept(packet); }
    private MunitionClientBridge() {}
    public static void install(Consumer<MunitionBatchPacket> packetReceiver, Predicate<UUID> tracker,
                               Predicate<Entity> writer) {
        receiver = packetReceiver; tracking = tracker; poseWriter = writer;
    }
    public static void installBackface(Consumer<BackfaceFxPayload> effect) { backfaceReceiver = effect; }
    public static void installTrail(Consumer<MunitionTrailPacket> effect) { trailReceiver = effect == null ? p -> {} : effect; }
    public static void accept(MunitionBatchPacket p) { receiver.accept(p); }
    public static void backface(BackfaceFxPayload p) { backfaceReceiver.accept(p); }
    public static void acceptTrail(MunitionTrailPacket p) { trailReceiver.accept(p); }
    public static boolean tracked(UUID id) { return tracking.test(id); }
    public static boolean apply(Entity entity) { return poseWriter.test(entity); }
}
