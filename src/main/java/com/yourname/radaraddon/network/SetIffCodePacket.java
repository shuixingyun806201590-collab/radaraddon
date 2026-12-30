package com.yourname.radaraddon.network;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.radionet.RadioStationPublish;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 搜索/火控/近防：输入 0–9999 数字码并绑定为本舰 IFF。0 = 清除。 */
public class SetIffCodePacket {
    public final BlockPos pos;
    public final int code;

    public SetIffCodePacket(BlockPos pos, int code) {
        this.pos = pos;
        this.code = IffRegistry.clamp(code);
    }

    public static void encode(SetIffCodePacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeVarInt(pkt.code);
    }

    public static SetIffCodePacket decode(FriendlyByteBuf buf) {
        return new SetIffCodePacket(buf.readBlockPos(), buf.readVarInt());
    }

    public static void handle(SetIffCodePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null || !(sender.level() instanceof ServerLevel sl)) return;
            BlockEntity be = sl.getBlockEntity(pkt.pos);
            if (be == null || be instanceof com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity) {
                // AR-2: an airborne radar panel on a VS ship often keys the menu by a world position, not the
                // shipyard block; the raw lookup found nothing and the code silently went nowhere. Resolve it the
                // way the other airborne radar packets do (menu / picture / head-track fallbacks).
                BlockEntity air = be != null ? be
                        : com.yourname.radaraddon.world.ExistingBlockEntities.radarAction(sender, pkt.pos);
                if (!(air instanceof com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity)) {
                    air = com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity.heldFor(sender.getUUID());
                }
                if (air instanceof com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity radar
                        && radar.getLevel() instanceof ServerLevel yard) {
                    if (!com.yourname.radaraddon.world.ExistingBlockEntities.radarActionNear(sender, pkt.pos, radar)) {
                        return;
                    }
                    long sid = com.yourname.radaraddon.radar.ScanContext.ownShipId(yard, radar.getBlockPos());
                    if (com.yourname.radaraddon.eventplatform.air.EventAir.lockedCode(yard, sid) != 0) {
                        sender.displayClientMessage(Component.literal("活动阵营识别码已锁定"), true);
                        return;
                    }
                    radar.setIffCode(pkt.code, sid, sender);
                    sender.sendSystemMessage(Component.literal(pkt.code == 0 ? "§eIFF 已清除"
                            : sid == 0L ? String.format("§aIFF %04d 已写入雷达（上船后自动绑本舰）", pkt.code)
                            : String.format("§aIFF 已绑定 %04d（双方同码=友军）", pkt.code)));
                    return;
                }
                if (be == null) {
                    sender.sendSystemMessage(Component.literal("§c没找到这块雷达，IFF 未写入（请重新打开面板）"));
                    return;
                }
            }
            boolean near = NetworkGuards.allowSensorC2S(sender, pkt.pos);
            if (!SensorC2SGate.allow(near, near)) return;
            long shipId = 0L;
            if (VS2ReflectionHelper.isVS2Present()) {
                Object ship = VS2ReflectionHelper.getShipManagingPos(sl, pkt.pos);
                if (ship != null) shipId = VS2ReflectionHelper.getShipId(ship);
            }
            if (com.yourname.radaraddon.eventplatform.air.EventAir.lockedCode(sl, shipId) != 0) {
                sender.displayClientMessage(Component.literal("活动阵营识别码已锁定"), true);
                return;
            }
            if (be instanceof SearchRadarBlockEntity search) {
                search.setIffCode(pkt.code, shipId);
            } else if (be instanceof TrackingRadarBlockEntity track) {
                track.setIffCode(pkt.code, shipId);
            } else if (be instanceof com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity fcr) {
                RadioStationPublish.bindFcrIff(sl, fcr, pkt.code);
            } else if (be instanceof com.yourname.radaraddon.block.entity.CiwsBlockEntity ciws) {
                ciws.setIffCode(pkt.code, shipId);
            } else if (be instanceof com.yourname.radaraddon.wingman.DroneStationBlockEntity station) {
                station.setIffCode(pkt.code);
            } else if (be instanceof com.yourname.radaraddon.block.entity.GroundEwBlockEntity groundEw) {
                groundEw.setIffCode(pkt.code);
                if (pkt.code == 0) {
                    sender.sendSystemMessage(Component.literal("§e地面干扰站 IFF 已清除"));
                } else {
                    sender.sendSystemMessage(Component.literal(
                            String.format("§a地面干扰站 IFF %04d（同码飞机不致盲）", pkt.code)));
                }
                return;
            } else {
                return;
            }
            // 再解析一次（造船后可能刚挂上）
            if (shipId == 0L && VS2ReflectionHelper.isVS2Present()) {
                Object ship = VS2ReflectionHelper.getShipManagingPos(sl, pkt.pos);
                if (ship != null) shipId = VS2ReflectionHelper.getShipId(ship);
            }
            if (pkt.code == 0) {
                sender.sendSystemMessage(Component.literal("§eIFF 已清除"));
            } else if (shipId == 0L) {
                sender.sendSystemMessage(Component.literal(
                        String.format("§aIFF %04d 已写入雷达（上船后自动绑本舰）", pkt.code)));
            } else {
                sender.sendSystemMessage(Component.literal(
                        String.format("§aIFF 已绑定 %04d（双方同码=友军）", pkt.code)));
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
