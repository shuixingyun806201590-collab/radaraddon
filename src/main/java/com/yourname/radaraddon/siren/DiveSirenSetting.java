package com.yourname.radaraddon.siren;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.network.NetworkEvent;

public record DiveSirenSetting(ResourceLocation dimension, BlockPos pos, DiveSirenConfig config) {
    static void encode(DiveSirenSetting p, FriendlyByteBuf b) {
        b.writeResourceLocation(p.dimension);
        b.writeBlockPos(p.pos);
        b.writeByte(p.config.triggerSpeedMps());
        b.writeByte(p.config.diveAngleDeg());
        b.writeEnum(p.config.mode());
        b.writeEnum(p.config.style());
        b.writeFloat(p.config.volumeScale());
    }

    static DiveSirenSetting decode(FriendlyByteBuf b) {
        return new DiveSirenSetting(b.readResourceLocation(), b.readBlockPos(),
                new DiveSirenConfig(b.readUnsignedByte(), b.readUnsignedByte(), b.readEnum(DiveSirenMode.class),
                        b.readEnum(DiveSirenStyle.class), b.readFloat()));
    }

    static void handle(DiveSirenSetting packet, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        ServerPlayer player = ctx.getSender();
        if (player != null) ctx.enqueueWork(() -> packet.apply(player));
        ctx.setPacketHandled(true);
    }

    private void apply(ServerPlayer player) {
        var level = player.serverLevel();
        if (player instanceof FakePlayer || !player.isAlive() || player.isSpectator() || !player.mayBuild()
                || !dimension.equals(level.dimension().location()) || !VsPhysics.isLiveLevel(level)
                || level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null
                || !(level.getBlockEntity(pos) instanceof DiveSirenBlockEntity device)) return;
        var ship = VsPhysics.deviceCarrier(level, pos);
        Vec3 at = Vec3.atCenterOf(pos);
        if (ship != null) at = VsPhysics.deviceWorldPoint(ship, at.x, at.y, at.z);
        if (VsPhysics.viewerPosition(player).distanceToSqr(at) <= 64
                && level.mayInteract(player, pos)) device.configure(config);
    }
}
