package com.yourname.radaraddon.aam;

import com.yourname.radaraddon.network.RackVisualShiftSyncPacket;
import com.yourname.radaraddon.network.SafeClientDispatch;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import java.util.Optional;

/** Separate handshake. The old main channel keeps its existing registration table. */
@Mod.EventBusSubscriber(modid="radaraddon", bus=Mod.EventBusSubscriber.Bus.MOD)
public final class MountShiftNetwork {
    private static final String VERSION = "2";
    private static final SimpleChannel NET = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon", "mount_shift"), () -> VERSION, VERSION::equals, VERSION::equals);

    private MountShiftNetwork() {}

    @SubscribeEvent public static void setup(FMLCommonSetupEvent event) {
        NET.registerMessage(0, RackVisualShiftSyncPacket.class, RackVisualShiftSyncPacket::encode,
                RackVisualShiftSyncPacket::decode, RackVisualShiftSyncPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        NET.registerMessage(1, MountShiftEdit.class, (p, buf) -> {
            buf.writeBlockPos(p.pos());
            buf.writeInt(p.packed());
            buf.writeBoolean(p.done());
            buf.writeVarInt(p.entityId());
        }, buf -> new MountShiftEdit(buf.readBlockPos(), buf.readInt(), buf.readBoolean(), buf.readVarInt()), (p, supplier) -> {
            var ctx = supplier.get();
            ctx.enqueueWork(() -> RackVisualShiftEvents.commit(ctx.getSender(), p));
            ctx.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        NET.registerMessage(2, MountShiftOpen.class, (p, buf) -> {
            buf.writeBlockPos(p.pos());
            buf.writeInt(p.packed());
            buf.writeVarInt(p.entityId());
            buf.writeBoolean(p.reply());
        }, buf -> new MountShiftOpen(buf.readBlockPos(), buf.readInt(), buf.readVarInt(), buf.readBoolean()), (p, supplier) -> {
            var ctx = supplier.get();
            ctx.enqueueWork(() -> SafeClientDispatch.run("com.yourname.radaraddon.client.RackVisualShiftClient",
                    "open", MountShiftOpen.class, p));
            ctx.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    static void send(ServerPlayer player, Object packet) {
        NET.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }

    public static void update(BlockPos pos, int packed, boolean done) {
        update(pos, packed, done, 0);
    }

    public static void update(BlockPos pos, int packed, boolean done, int entityId) {
        NET.sendToServer(new MountShiftEdit(pos, packed, done, entityId));
    }
}

record MountShiftEdit(BlockPos pos, int packed, boolean done, int entityId) {}
