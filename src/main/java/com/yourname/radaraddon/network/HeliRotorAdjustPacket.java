package com.yourname.radaraddon.network;

import com.yourname.radaraddon.rotor.HeliRotorBlockEntity;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 旋翼 GUI（包形不变：pos + int + varint，协议不 bump）：
 * <ul>
 *   <li>mode=0 delta≠0：推力百分数 += delta</li>
 *   <li>mode=0 delta=0：忽略（旧 AUTO）</li>
 *   <li>mode=1：推力 = delta%（0..100）</li>
 *   <li>mode=2：推力=0</li>
 *   <li>mode=3：推力=100</li>
 *   <li>mode=4：水平倾角 = delta/10 度</li>
 *   <li>mode=5：垂直倾角 = delta/10 度</li>
 *   <li>mode=6：水平倾角 += delta 度</li>
 *   <li>mode=7：垂直倾角 += delta 度</li>
 * </ul>
 */
public class HeliRotorAdjustPacket {
    public static final int MODE_DELTA_OR_TOGGLE = 0;
    public static final int MODE_SET_PCT = 1;
    public static final int MODE_IDLE = 2;
    public static final int MODE_FULL = 3;
    public static final int MODE_SET_H_TILT = 4;
    public static final int MODE_SET_V_TILT = 5;
    public static final int MODE_DELTA_H = 6;
    public static final int MODE_DELTA_V = 7;

    public final BlockPos pos;
    public final int delta;
    public final int mode;

    public HeliRotorAdjustPacket(BlockPos pos, int delta) {
        this(pos, delta, MODE_DELTA_OR_TOGGLE);
    }

    public HeliRotorAdjustPacket(BlockPos pos, int delta, int mode) {
        this.pos = pos;
        this.delta = delta;
        this.mode = mode;
    }

    public static void encode(HeliRotorAdjustPacket p, FriendlyByteBuf b) {
        b.writeBlockPos(p.pos);
        b.writeInt(p.delta);
        b.writeVarInt(p.mode);
    }

    public static HeliRotorAdjustPacket decode(FriendlyByteBuf b) {
        return new HeliRotorAdjustPacket(b.readBlockPos(), b.readInt(), b.readVarInt());
    }

    public static void handle(HeliRotorAdjustPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer s = ctx.get().getSender();
            if (s == null) return;
            var l = s.serverLevel();
            if (!ShipBlockAccess.isPlayerNear(s, l, p.pos, 12.0)) return;
            BlockEntity be = l.getBlockEntity(p.pos);
            if (!(be instanceof HeliRotorBlockEntity rotor)) return;
            switch (p.mode) {
                case MODE_SET_PCT -> rotor.setTargetThrottlePct(p.delta);
                case MODE_IDLE -> rotor.setTargetThrottlePct(0);
                case MODE_FULL -> rotor.setTargetThrottlePct(100);
                case MODE_SET_H_TILT -> rotor.setHorizontalTiltDeg(p.delta / 10.0);
                case MODE_SET_V_TILT -> rotor.setVerticalTiltDeg(p.delta / 10.0);
                case MODE_DELTA_H -> rotor.adjustHorizontalTiltDeg(p.delta);
                case MODE_DELTA_V -> rotor.adjustVerticalTiltDeg(p.delta);
                default -> {
                    if (p.delta != 0) rotor.adjustTargetThrottlePct(p.delta);
                }
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
