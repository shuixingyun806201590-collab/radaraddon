package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.bread.entity.Seat2Entity;
import com.yourname.radaraddon.network.SafeClientDispatch;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;

/** Separate S2C channel. No changes to radar packet layout, main channel discriminators or controls. */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class CannonRadarNetwork {
    private static final String VERSION = "1";
    private static final SimpleChannel NET = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon", "cannon_radar"), () -> VERSION, VERSION::equals, VERSION::equals);

    private CannonRadarNetwork() {}

    @SubscribeEvent public static void setup(FMLCommonSetupEvent event) {
        NET.registerMessage(0, CannonRadarPage.class, CannonRadarPage::write,
                CannonRadarPage::read, (packet, supplier) -> {
                    var ctx = supplier.get();
                    ctx.enqueueWork(() -> SafeClientDispatch.run("com.yourname.radaraddon.cannon.client.CannonRadarClient",
                            "apply", CannonRadarPage.class, packet));
                    ctx.setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        MinecraftForge.EVENT_BUS.addListener(CannonRadarNetwork::seatTick);
    }

    /** Resolve the real radar on the server. The menu's alternate key is only for client lookup. */
    public static void send(ServerPlayer viewer, ServerLevel level, BlockPos radar, BlockPos key) {
        if (key == null || !VsPhysics.isLiveLevel(level)) return;
        var ship = VsPhysics.shipAt(level, radar);
        var data = CannonRadarScan.scan(level, ship);
        publish(viewer, data.keyed(key));
    }

    /** A seat's own guns stay visible when T view closes the radar menu or the radar is switched off. */
    private static void seatTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)
                || player.tickCount % 10 != 0 || !(player.getVehicle() instanceof Seat2Entity seat)
                || seat.getFirstPassenger() != player || !player.isAlive() || player.isSpectator()
                || player instanceof FakePlayer) return;
        var ship = VsPhysics.seatedShip(player);
        if (ship == null) return;
        var data = CannonRadarScan.scan(player.serverLevel(), ship);
        publish(player, data);
    }

    private static void publish(ServerPlayer player, CannonRadarSnapshot data) {
        var target = PacketDistributor.PLAYER.with(() -> player);
        // Always send the empty picture to retire guns removed since the last update.
        for (int i = 0; ; i += CannonRadarSnapshot.PAGE_SIZE) {
            var page = CannonRadarPage.of(data, i);
            NET.send(target, page);
            if (page.last()) return;
        }
    }
}
