package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class LockAirborneTargetPacket {
    public final BlockPos pos;
    public final long shipId;
    public final boolean quiet;
    /** 协议 367（AR-1）：0 = 雷达锁，1 = 光电头瞄锁（不发射频、不进 RWR）。 */
    public final int source;
    public static final int SOURCE_RADAR = 0;
    public static final int SOURCE_EO = 1;
    public static final int SOURCE_HMS_SCAN = 2;

    public LockAirborneTargetPacket(BlockPos pos, long shipId) {
        this(pos, shipId, false);
    }

    public LockAirborneTargetPacket(BlockPos pos, long shipId, boolean quiet) {
        this(pos, shipId, quiet, SOURCE_RADAR);
    }

    public LockAirborneTargetPacket(BlockPos pos, long shipId, boolean quiet, int source) {
        this.pos = pos;
        this.shipId = shipId;
        this.quiet = quiet;
        this.source = source;
    }

    public static void encode(LockAirborneTargetPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeLong(pkt.shipId);
        buf.writeBoolean(pkt.quiet);
        buf.writeByte(pkt.source);
    }

    public static LockAirborneTargetPacket decode(FriendlyByteBuf buf) {
        try {
            if (buf.readableBytes() < 18) return discarded();
            return new LockAirborneTargetPacket(buf.readBlockPos(), buf.readLong(), buf.readBoolean(),
                    buf.readUnsignedByte());
        } catch (Throwable ignored) {
            return discarded();
        }
    }

    private static LockAirborneTargetPacket discarded() {
        return new LockAirborneTargetPacket(null, 0L, true);
    }

    public static void handle(LockAirborneTargetPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null || pkt.pos == null) return;
            var level = sender.level();
            if (level == null || level.isClientSide) return;
            BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.radarAction(sender, pkt.pos);
            if (!(be instanceof AirborneRadarBlockEntity)
                    && !(be instanceof com.yourname.radaraddon.wingman.DroneStationBlockEntity)) {
                AirborneRadarBlockEntity held = AirborneRadarBlockEntity.heldFor(sender.getUUID());
                if (held != null) be = held;
            }
            boolean held = be instanceof AirborneRadarBlockEntity radarBe
                    && radarBe == AirborneRadarBlockEntity.heldFor(sender.getUUID());
            if (!held && !com.yourname.radaraddon.world.ExistingBlockEntities.radarActionNear(sender, pkt.pos, be)) {
                return;
            }
            ServerLevel world = sender.serverLevel();
            ServerLevel sl = be.getLevel() instanceof ServerLevel yard ? yard : world;
            if (be instanceof com.yourname.radaraddon.wingman.DroneStationBlockEntity) {
                com.yourname.radaraddon.wingman.WingmanOps.setLock(sl, be.getBlockPos(), pkt.shipId);
                if (!pkt.quiet) {
                    sender.sendSystemMessage(Component.literal(pkt.shipId == 0L ? "§c僚机解锁" : "§a僚机锁定 #" + pkt.shipId));
                }
                return;
            }
            if (be instanceof AirborneRadarBlockEntity radar) {
                if (pkt.source == SOURCE_EO) {
                    int code = radar.lockEo(pkt.shipId, world, sender);
                    String msg = code < 0 ? "§7光电锁定解除" : com.yourname.radaraddon.radar.EoHeadAimRules.message(code);
                    sender.displayClientMessage(Component.literal(msg), true);
                    return;
                }
                if (pkt.source == SOURCE_HMS_SCAN) {
                    if (radar.getMode() != AirborneRadarBlockEntity.AirborneMode.HMS || pkt.shipId == 0) return;
                    radar.lockHms(pkt.shipId, world, sender);
                    sender.displayClientMessage(Component.literal(radar.getLockedShipIds().contains(pkt.shipId)
                            ? "§aHMS 锁定 #" + pkt.shipId : "§7HMS：目标未通过锁定检查"), true);
                    return;
                }
                if (pkt.shipId == 0) {
                    radar.unlockAll(sl);
                    radar.clearEoLock(sl, null);
                    if (!pkt.quiet) sender.sendSystemMessage(Component.literal("§c机载雷达已解除全部锁定"));
                } else if (pkt.shipId == radar.getEoLockId()) {
                    radar.clearEoLock(sl, null);
                    if (!pkt.quiet) sender.sendSystemMessage(Component.literal("§7光电锁定解除 #" + pkt.shipId));
                } else {
                    if (radar.getLockedShipIds().contains(pkt.shipId)) {
                        radar.unlock(pkt.shipId, sl);
                        if (!pkt.quiet) sender.sendSystemMessage(Component.literal("§c已解除目标 #" + pkt.shipId));
                    } else if (radar.peekWsoCue() != 0L && pkt.shipId == radar.peekWsoCue()) {
                        boolean ok = radar.acceptWsoHandoff(pkt.shipId, sl);
                        if (!pkt.quiet) {
                            sender.sendSystemMessage(Component.literal(ok ? "§a已接手武器官目标 #" + pkt.shipId : "§c无法接手"));
                        }
                    } else if (radar.getMode() == AirborneRadarBlockEntity.AirborneMode.HMS) {
                        radar.lockHms(pkt.shipId, world, sender);
                        if (!pkt.quiet) {
                            if (radar.getLockedShipIds().contains(pkt.shipId)) {
                                sender.sendSystemMessage(Component.literal("§a头瞄锁定 #" + pkt.shipId));
                            } else {
                                sender.sendSystemMessage(Component.literal("§c头瞄未锁上：超出 500 格或未对准准星框"));
                            }
                        }
                    } else {
                        radar.lock(pkt.shipId, world, sender);
                        if (radar.getLockedShipIds().contains(pkt.shipId)) {
                            if (!pkt.quiet) {
                                sender.sendSystemMessage(Component.literal("§a已锁定目标 #" + pkt.shipId));
                            }
                        } else {
                            sender.sendSystemMessage(Component.literal("§c无法锁定：无天线、超距、地形遮挡、低于安全高度或已被干扰"));
                        }
                    }
                }
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
