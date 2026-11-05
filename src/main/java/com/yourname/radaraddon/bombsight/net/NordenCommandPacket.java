package com.yourname.radaraddon.bombsight.net;

import com.yourname.radaraddon.bombsight.NordenSightBlockEntity;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** C2S (bombsight protocol 1): operator command; value = the new count / interval / mode where it applies. Top-level class. */
public final class NordenCommandPacket {
    public static final int EXIT = 0, ARM = 1, SAFE = 2, MANUAL_RELEASE = 3, STICK_COUNT = 4, STICK_INTERVAL = 5, MODE = 6;
    /** Protocol 6 (CLU-1): cycle the cluster height of burst setting (value ignored). */
    public static final int HOB_NEXT = 7;
    public final BlockPos sight;
    public final int cmd, value;

    public NordenCommandPacket(BlockPos sight, int cmd, int value) { this.sight = sight; this.cmd = cmd; this.value = value; }

    public static void encode(NordenCommandPacket p, FriendlyByteBuf b) { b.writeBlockPos(p.sight); b.writeByte(p.cmd); b.writeVarInt(p.value); }

    public static NordenCommandPacket decode(FriendlyByteBuf b) { return new NordenCommandPacket(b.readBlockPos(), b.readUnsignedByte(), b.readVarInt()); }

    public static void handle(NordenCommandPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sp = ctx.get().getSender();
            if (sp == null || p.sight == null) return;
            if (!(ExistingBlockEntities.get(sp.serverLevel(), p.sight) instanceof NordenSightBlockEntity be)) return;
            if (p.cmd != EXIT && !NetworkGuards.requireNearBlock(sp, p.sight, NordenSightBlockEntity.OPERATOR_RANGE)) return;
            be.onCommand(sp, p.cmd, p.value);
        });
        ctx.get().setPacketHandled(true);
    }
}
