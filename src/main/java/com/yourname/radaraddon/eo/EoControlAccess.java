package com.yourname.radaraddon.eo;

import com.yourname.radaraddon.block.LaserTargetingPodBlock;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.network.EnterLaserPodPacket;
import com.yourname.radaraddon.network.ExitLaserPodPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Main-thread occupation transaction. Passive displays never invoke this entry point. */
public final class EoControlAccess {
    private EoControlAccess() {}

    public static boolean enter(ServerPlayer player, LaserTargetingPodBlockEntity pod, boolean explicitTakeover) {
        if (!pod.eoCanUse(player)) {
            player.displayClientMessage(Component.literal("§c不在光电设备可操作范围内"), true);
            return false;
        }
        var previousId = pod.getUser();
        if (previousId != null && !previousId.equals(player.getUUID())) {
            ServerPlayer previous = player.server.getPlayerList().getPlayer(previousId);
            String who = previous == null ? "离线操作者" : previous.getDisplayName().getString();
            boolean allied = previous != null && player.getTeam() != null && player.isAlliedTo(previous);
            Object carrier = VsPhysics.shipAt(player.serverLevel(), pod.getBlockPos());
            boolean sameVehicle = previous != null && carrier != null
                    && aboard(player, carrier) && aboard(previous, carrier);
            if (!EoControlAccessPolicy.mayTakeover(explicitTakeover, true, player.hasPermissions(2), allied, sameVehicle)) {
                player.displayClientMessage(Component.literal(explicitTakeover
                        ? "§c仅同队、同载具成员或管理员可接管；当前操作者：" + who
                        : "§e当前操作者：" + who + "；Shift＋右键可明确接管"), true);
                return false;
            }
            if (previous != null) {
                RadarAddonNetwork.sendToClient(previous, new ExitLaserPodPacket(pod.getBlockPos()));
                previous.displayClientMessage(Component.literal("§e光电操作已由 " + player.getDisplayName().getString() + " 接管"), true);
            }
            // Closing rotates the session nonce before the new operator can send any intent.
            pod.setUser(null);
        }
        if (!pod.setUser(player.getUUID())) return false;
        var facing = pod.getBlockState().getValue(LaserTargetingPodBlock.FACING);
        RadarAddonNetwork.sendToClient(player, new EnterLaserPodPacket(pod.getBlockPos(), facing.getStepX(), facing.getStepZ(),
                pod.getZoom(), pod.getYawOffset(), pod.getPitchOffset(), pod.getLockedShipId(), pod.isLasing()));
        return true;
    }

    private static boolean aboard(ServerPlayer player, Object carrier) {
        long id = VsPhysics.shipId(carrier);
        Object direct = VsPhysics.shipAt(player.serverLevel(), player.blockPosition());
        if (direct != null && VsPhysics.shipId(direct) == id) return true;
        if (player.getVehicle() != null) {
            Object seat = VsPhysics.shipAt(player.serverLevel(), player.getVehicle().blockPosition());
            if (seat != null && VsPhysics.shipId(seat) == id) return true;
        }
        Vec3 feet = VsPhysics.pointToLocal(carrier, player.position(), false);
        if (feet == null) return false;
        BlockPos below = BlockPos.containing(feet).below();
        if (!player.serverLevel().hasChunkAt(below)) return false;
        Object owner = VsPhysics.shipAt(player.serverLevel(), below);
        return owner != null && VsPhysics.shipId(owner) == id
                && !player.serverLevel().getBlockState(below).getCollisionShape(player.serverLevel(), below).isEmpty();
    }
}
