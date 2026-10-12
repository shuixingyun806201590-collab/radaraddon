package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 武器官反喊 / 移交绿锁 / 驾驶员接受。
 * 0=CUE 1=HANDOFF 2=ACCEPT 3=CLEAR 4=CYCLE_ARM 5=MARK_ARM
 */
public class CrewHandoffPacket {
    public static final byte CUE = 0;
    public static final byte HANDOFF = 1;
    public static final byte ACCEPT = 2;
    public static final byte CLEAR = 3;
    public static final byte CYCLE_ARM = 4;
    public static final byte MARK_ARM = 5;

    public final BlockPos pos;
    public final byte action;
    public final long shipId;

    public CrewHandoffPacket(BlockPos pos, byte action, long shipId) {
        this.pos = pos;
        this.action = action;
        this.shipId = shipId;
    }

    public static void encode(CrewHandoffPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeByte(p.action);
        buf.writeLong(p.shipId);
    }

    public static CrewHandoffPacket decode(FriendlyByteBuf buf) {
        return new CrewHandoffPacket(buf.readBlockPos(), buf.readByte(), buf.readLong());
    }

    public static void handle(CrewHandoffPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null || !(player.level() instanceof ServerLevel sl)) return;
            if (!NetworkGuards.requireNearBlock(player, pkt.pos, NetworkGuards.DEFAULT_BLOCK_RANGE)) return;
            BlockEntity be = sl.getBlockEntity(pkt.pos);
            if (be instanceof AirborneFcrBlockEntity fcr) {
                switch (pkt.action) {
                    case CUE -> fcr.designateFromLook(sl, player, pkt.shipId);
                    case HANDOFF -> {
                        boolean ok = fcr.handoffToPilot(sl);
                        player.displayClientMessage(Component.literal(ok ? "§a已移交绿锁" : "§c移交失败"), true);
                    }
                    case CLEAR -> fcr.clearDesignation(sl);
                    case CYCLE_ARM -> fcr.cycleArm(pkt.shipId >= 0 ? 1 : -1);
                    case MARK_ARM -> {
                        boolean ok = fcr.markSelectedArmOnPilot(sl);
                        player.displayClientMessage(Component.literal(ok ? "§cARM 源已标给驾驶员雷达" : "§c无可用辐射源"), true);
                    }
                    default -> {
                    }
                }
                return;
            }
            if (be instanceof AirborneRadarBlockEntity radar && pkt.action == ACCEPT) {
                long id = pkt.shipId != 0L ? pkt.shipId : radar.peekWsoCue();
                boolean ok = radar.acceptWsoHandoff(id, sl);
                player.displayClientMessage(Component.literal(ok ? "§a已接手武器官目标" : "§c无法接手"), true);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
