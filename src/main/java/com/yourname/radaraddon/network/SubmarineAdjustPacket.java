package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.SubmersibleControllerBlockEntity;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * GUI / 红石以外的深度控制指令。
 * <ul>
 *   <li>delta ≠ 0 且 mode=0：目标海拔 += delta</li>
 *   <li>delta == 0 且 mode=0：切换自动</li>
 *   <li>mode=1：目标设为绝对值 delta/10（0.1 格精度）</li>
 *   <li>mode=2：水面 Y=63</li>
 *   <li>mode=3：下潜到水面以下 |delta| 格</li>
 * </ul>
 */
public class SubmarineAdjustPacket {
    public static final int MODE_DELTA_OR_TOGGLE = 0;
    public static final int MODE_SET_ABS = 1;
    public static final int MODE_SURFACE = 2;
    public static final int MODE_DIVE = 3;

    public final BlockPos pos;
    public final int delta;
    public final int mode;

    public SubmarineAdjustPacket(BlockPos pos, int delta) {
        this(pos, delta, MODE_DELTA_OR_TOGGLE);
    }

    public SubmarineAdjustPacket(BlockPos pos, int delta, int mode) {
        this.pos = pos;
        this.delta = delta;
        this.mode = mode;
    }

    public static void encode(SubmarineAdjustPacket p, FriendlyByteBuf b) {
        b.writeBlockPos(p.pos);
        b.writeInt(p.delta);
        b.writeVarInt(p.mode);
    }

    public static SubmarineAdjustPacket decode(FriendlyByteBuf b) {
        return new SubmarineAdjustPacket(b.readBlockPos(), b.readInt(), b.readVarInt());
    }

    public static void handle(SubmarineAdjustPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer s = ctx.get().getSender();
            if (s == null) return;
            var l = s.serverLevel();
            if (!ShipBlockAccess.isPlayerNear(s, l, p.pos, 12.0)) return;
            BlockEntity be = l.getBlockEntity(p.pos);
            if (!(be instanceof SubmersibleControllerBlockEntity c)) return;
            switch (p.mode) {
                case MODE_SET_ABS -> c.setTargetAltitude(p.delta / 10.0);
                case MODE_SURFACE -> c.setTargetSurface();
                case MODE_DIVE -> c.setTargetDive(Math.abs(p.delta));
                default -> {
                    if (p.delta == 0) c.toggleAuto();
                    else c.adjustTargetAltitude(p.delta);
                }
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
