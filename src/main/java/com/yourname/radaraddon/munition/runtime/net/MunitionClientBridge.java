package com.yourname.radaraddon.munition.runtime.net;

import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.world.entity.Entity;

/** Common-side bridge; client setup installs handlers without loading client types on servers. */
public final class MunitionClientBridge {
    private static Consumer<MunitionBatchPacket> receiver = p -> {};
    private static Predicate<UUID> tracking = id -> false;
    private static Predicate<Entity> poseWriter = e -> false;
    private MunitionClientBridge() {}
    public static void install(Consumer<MunitionBatchPacket> packetReceiver, Predicate<UUID> tracker,
                               Predicate<Entity> writer) {
        receiver = packetReceiver; tracking = tracker; poseWriter = writer;
    }
    public static void accept(MunitionBatchPacket p) { receiver.accept(p); }
    public static boolean tracked(UUID id) { return tracking.test(id); }
    public static boolean apply(Entity entity) { return poseWriter.test(entity); }
}
