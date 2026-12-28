package com.yourname.radaraddon.eo.net;

import com.yourname.radaraddon.eo.LaserLockLedger;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;

/** Optional side channel, independent of optical and campaign packet versions. */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class LaserLockNetwork {
    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon", "laser_lock"), () -> VERSION,
            LaserLockNetwork::compatible, LaserLockNetwork::compatible);
    private LaserLockNetwork() {}
    private static boolean compatible(String v) {
        return VERSION.equals(v) || NetworkRegistry.ABSENT.equals(v) || NetworkRegistry.ACCEPTVANILLA.equals(v);
    }
    static void register() {
        CHANNEL.registerMessage(0, LaserLockPacket.class, LaserLockPacket::encode, LaserLockPacket::decode,
                LaserLockPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.player instanceof ServerPlayer player)) return;
        var level = player.serverLevel();
        LaserLockLedger ledger = LaserLockLedger.find(level, player.getUUID());
        if (ledger == null || player.connection == null || !ledger.due(level.getGameTime())) return;
        // The integrated client shares this registration, but Forge can omit the remote channel list locally.
        var connection = player.connection.connection;
        if (!connection.isMemoryConnection() && !CHANNEL.isRemotePresent(connection)) return;
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new LaserLockPacket(level.dimension().location(),
                level.getGameTime(), ledger.code(), ledger.active(), ledger.locks(), ledger.point(), ledger.reason()));
    }
}
