package com.yourname.radaraddon.ecs2;

import com.yourname.radaraddon.block.entity.MissileWarningBlockEntity;
import com.yourname.radaraddon.network.NetworkGuards;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/** Operator command to one ECS console. Same range / live-world guard as the other ECS packets. */
public final class Ecs2CommandPacket {
    public static final int SET_MODE = 0, SET_DOCTRINE = 1, PRESET = 2, SAVE_CUSTOM = 3, CONFIRM = 4, VETO = 5,
            REASSIGN = 6, CONFIRM_ALL = 7, ENGAGE = 8, TOGGLE_SHOOTER = 9, BIND_RECOMMENDED = 10, RESET_STATS = 11,
            /** ECS-2 v2: arg 0/1 = the console's "近防打未知VS" switch off / on. */
            SET_UNKNOWN_VS = 12;
    public static final int OP_COUNT = 13;
    public static final int MAX_ARRAY = 32;

    public final BlockPos console;
    public final int op;
    public final UUID target;
    public final int arg;
    public final long key;
    public final int[] array;

    public Ecs2CommandPacket(BlockPos console, int op, UUID target, int arg, long key, int[] array) {
        if (op < 0 || op >= OP_COUNT) throw new IllegalArgumentException("ECS-2 op");
        if (array != null && array.length > MAX_ARRAY) throw new IllegalArgumentException("ECS-2 array");
        this.console = console;
        this.op = op;
        this.target = target;
        this.arg = arg;
        this.key = key;
        this.array = array == null ? new int[0] : array.clone();
    }

    public static Ecs2CommandPacket simple(BlockPos console, int op) {
        return new Ecs2CommandPacket(console, op, null, 0, 0L, null);
    }

    public static Ecs2CommandPacket target(BlockPos console, int op, UUID id, int arg) {
        return new Ecs2CommandPacket(console, op, id, arg, 0L, null);
    }

    public static void encode(Ecs2CommandPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.console);
        buf.writeByte(p.op);
        buf.writeBoolean(p.target != null);
        if (p.target != null) buf.writeUUID(p.target);
        buf.writeInt(p.arg);
        buf.writeLong(p.key);
        buf.writeByte(p.array.length);
        for (int v : p.array) buf.writeInt(v);
    }

    public static Ecs2CommandPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int op = buf.readUnsignedByte();
        UUID id = buf.readBoolean() ? buf.readUUID() : null;
        int arg = buf.readInt();
        long key = buf.readLong();
        int n = buf.readUnsignedByte();
        if (n > MAX_ARRAY) throw new IllegalArgumentException("ECS-2 array length");
        int[] arr = new int[n];
        for (int i = 0; i < n; i++) arr[i] = buf.readInt();
        return new Ecs2CommandPacket(pos, op, id, arg, key, arr);
    }

    public static void handle(Ecs2CommandPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sp = ctx.get().getSender();
            if (sp == null || !NetworkGuards.allowSensorC2S(sp, p.console)) return;
            var be = com.yourname.radaraddon.world.ExistingBlockEntities.sensorFor(sp, p.console);
            if (be instanceof MissileWarningBlockEntity ecs) ecs.ecs2Command(sp, p);
        });
        ctx.get().setPacketHandled(true);
    }
}
