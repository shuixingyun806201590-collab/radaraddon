package com.yourname.radaraddon.cannon.client;

import com.yourname.radaraddon.block.SensorDisplayWrench;
import com.yourname.radaraddon.cannon.AircraftCannonBlockEntity;
import com.yourname.radaraddon.cannon.CannonSupplyItem;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** A side ray through an overhanging barrel need not traverse the block containing its mount. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class CannonBarrelUse {
    // Reach 8 plus up to 7 blocks along a single axis, or 9.5 along the shifted diagonal.
    private static final int SEARCH_XZ = 16, SEARCH_RADIUS = 18;
    private final Level level;
    private final Vec3 eye, end;
    private double nearest;
    private BlockHitResult mount;

    private CannonBarrelUse(Level level, Vec3 eye, Vec3 end, double nearest) {
        this.level = level;
        this.eye = eye;
        this.end = end;
        this.nearest = nearest;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void use(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND) return;
        var mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null || player.isSpectator() || player.isPassenger() || mc.getCameraEntity() != player
                || mc.screen != null || mc.level == null
                || mc.gameMode == null || mc.hitResult == null || !VsPhysics.isLiveLevel(mc.level)) return;
        var held = player.getMainHandItem();
        if (!held.isEmpty() && !(held.getItem() instanceof CannonSupplyItem)
                && (player.isShiftKeyDown() || !SensorDisplayWrench.isWrench(held))) return;

        Vec3 eye = player.getEyePosition();
        double reach = Math.min(8, mc.gameMode.getPickRange());
        double limit = reach * reach;
        if (mc.hitResult.getType() != HitResult.Type.MISS) {
            Vec3 obstacle = mc.hitResult.getLocation();
            var pos = BlockPos.containing(obstacle);
            if (VsPhysics.isShipyardBlock(mc.level, pos))
                obstacle = VsPhysics.pointToWorld(VsPhysics.shipAt(mc.level, pos), obstacle, true);
            if (obstacle == null) return;
            limit = Math.min(limit, eye.distanceToSqr(obstacle));
        }
        var pick = new CannonBarrelUse(mc.level, eye, eye.add(player.getLookAngle().scale(reach)), limit);
        pick.search(null);
        int examined = 0;
        for (var ship : VsPhysics.clientShips(mc.level)) {
            if (++examined > 128) break;
            var bounds = VsPhysics.worldBounds(ship);
            if (bounds != null && bounds.distanceToSqr(eye) <= SEARCH_RADIUS * SEARCH_RADIUS) pick.search(ship);
        }
        if (pick.mount == null) return;
        // Preserve the normal hand, reach, protection and block-use checks. Vanilla validates
        // packet coordinates relative to the owning cell even for a shape outside that cell.
        event.setCanceled(true);
        event.setSwingHand(false);
        var result = mc.gameMode.useItemOn(player, event.getHand(), pick.mount);
        if (result.shouldSwing()) player.swing(event.getHand());
    }

    private void search(Object ship) {
        Vec3 from = ship == null ? eye : VsPhysics.pointToLocal(ship, eye, true);
        Vec3 to = ship == null ? end : VsPhysics.pointToLocal(ship, end, true);
        if (from == null || to == null) return;
        // Only on use, at most nine already-loaded chunks per frame of reference.
        var origin = BlockPos.containing(from);
        for (int x = (origin.getX()-SEARCH_XZ)>>4; x <= (origin.getX()+SEARCH_XZ)>>4; ++x)
            for (int z = (origin.getZ()-SEARCH_XZ)>>4; z <= (origin.getZ()+SEARCH_XZ)>>4; ++z) {
                var chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (var be : chunk.getBlockEntities().values()) {
                    if (!(be instanceof AircraftCannonBlockEntity gun) || gun.isRemoved()) continue;
                    BlockPos pos = gun.getBlockPos();
                    if (!pos.closerToCenterThan(from, SEARCH_RADIUS) || (ship != null && VsPhysics.shipAt(level, pos) != ship)) continue;
                    var hit = gun.getBlockState().getCollisionShape(level, pos).clip(from, to, pos);
                    if (hit == null || BlockPos.containing(hit.getLocation()).equals(pos)) continue;
                    Vec3 point = ship == null ? hit.getLocation() : VsPhysics.pointToWorld(ship, hit.getLocation(), true);
                    if (point == null) continue;
                    double distance = point.distanceToSqr(eye);
                    if (!Double.isFinite(distance) || distance > nearest + 1e-7) continue;
                    nearest = distance;
                    mount = new BlockHitResult(Vec3.atCenterOf(pos), hit.getDirection(), pos, false);
                }
            }
    }
}
