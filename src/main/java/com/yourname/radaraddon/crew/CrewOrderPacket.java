package com.yourname.radaraddon.crew;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * CREW-UI1: a crew command from the wheel (C2S, {@link CrewNetwork} id 0). {@code op} = {@link CrewCommandRules}.OP_*;
 * {@code target} = one crew member, or null = the whole crew; {@code pos} = the pointed block (OP_POINT only). Intent only:
 * the server checks everything ({@link CrewCommandOps}). Top-level.
 */
public final class CrewOrderPacket {
    final byte op;
    @Nullable final UUID target;
    @Nullable final BlockPos pos;

    public CrewOrderPacket(byte op, @Nullable UUID target, @Nullable BlockPos pos) {
        this.op = op;
        this.target = target;
        this.pos = pos;
    }

    public static void encode(CrewOrderPacket p, FriendlyByteBuf b) {
        b.writeByte(p.op);
        b.writeBoolean(p.target != null);
        if (p.target != null) b.writeUUID(p.target);
        b.writeBoolean(p.pos != null);
        if (p.pos != null) b.writeBlockPos(p.pos);
    }

    public static CrewOrderPacket decode(FriendlyByteBuf b) {
        byte op = b.readByte();
        UUID t = b.readBoolean() ? b.readUUID() : null;
        BlockPos pos = b.readBoolean() ? b.readBlockPos() : null;
        return new CrewOrderPacket(op, t, pos);
    }

    public static void handle(CrewOrderPacket p, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        ServerPlayer sender = c.getSender();
        c.enqueueWork(() -> {
            if (sender != null) CrewCommandOps.apply(sender, p.op, p.target, p.pos);
        });
        c.setPacketHandled(true);
    }
}
