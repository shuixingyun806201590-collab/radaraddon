package com.yourname.radaraddon.console;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 包 6（S2C，TK-007 3.8）：上 / 下席位。线上格式（34 B）：
 * {@code corePos(l), seatPos(l), enter(bool), facing(b 2D 0..3), basePitch(f), yawLim(f), pitchUp(f), pitchDown(f)}。
 * 角度全是<b>椅子局部</b>（船上 = 船坐标系），客户端不做世界换算。坏值解码即拒。
 */
public final class ConsoleSeatPacket {

    public final BlockPos core;
    public final BlockPos seat;
    public final boolean enter;
    public final int facing;
    public final float basePitch;
    public final float yawLim;
    public final float pitchUp;
    public final float pitchDown;

    public ConsoleSeatPacket(BlockPos core, BlockPos seat, boolean enter, int facing,
                             float basePitch, float yawLim, float pitchUp, float pitchDown) {
        this.core = core;
        this.seat = seat;
        this.enter = enter;
        this.facing = facing;
        this.basePitch = basePitch;
        this.yawLim = yawLim;
        this.pitchUp = pitchUp;
        this.pitchDown = pitchDown;
    }

    public static ConsoleSeatPacket enter(BlockPos core, BlockPos seat, int facing, float basePitch) {
        return new ConsoleSeatPacket(core, seat, true, facing, basePitch,
                ConsoleSeatRules.YAW_LIMIT, ConsoleSeatRules.PITCH_UP, ConsoleSeatRules.PITCH_DOWN);
    }

    public static ConsoleSeatPacket exit(BlockPos core, BlockPos seat) {
        return new ConsoleSeatPacket(core, seat, false, 0, 0f, 0f, 0f, 0f);
    }

    public static void encode(ConsoleSeatPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.core);
        buf.writeBlockPos(p.seat);
        buf.writeBoolean(p.enter);
        buf.writeByte(p.facing);
        buf.writeFloat(p.basePitch);
        buf.writeFloat(p.yawLim);
        buf.writeFloat(p.pitchUp);
        buf.writeFloat(p.pitchDown);
    }

    public static ConsoleSeatPacket decode(FriendlyByteBuf buf) {
        BlockPos core = buf.readBlockPos();
        BlockPos seat = buf.readBlockPos();
        boolean enter = buf.readBoolean();
        int facing = buf.readByte();
        float base = buf.readFloat(), yaw = buf.readFloat(), up = buf.readFloat(), down = buf.readFloat();
        if (facing < 0 || facing > 3) throw new IllegalArgumentException("console seat facing " + facing);
        if (!valid(base, -90f, 90f) || !valid(yaw, 0f, 90f) || !valid(up, -90f, 0f) || !valid(down, 0f, 90f)) {
            throw new IllegalArgumentException("console seat angles");
        }
        return new ConsoleSeatPacket(core, seat, enter, facing, base, yaw, up, down);
    }

    private static boolean valid(float v, float lo, float hi) {
        return Float.isFinite(v) && v >= lo && v <= hi;
    }

    public static void handle(ConsoleSeatPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.yourname.radaraddon.client.console.ConsoleSeatView.apply(p)));
        ctx.get().setPacketHandled(true);
    }
}
