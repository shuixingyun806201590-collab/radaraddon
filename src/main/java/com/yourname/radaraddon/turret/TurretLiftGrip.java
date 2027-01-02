package com.yourname.radaraddon.turret;

import com.yourname.radaraddon.crane.rig.CranePartEntity;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

/** Only intercept a free grab while the tool is seeking, never a ship already held. */
final class TurretLiftGrip {
    private static final ResourceLocation TOOL = new ResourceLocation("the_vmod", "physgun");
    private static final Map<UUID, TurretLiftGrip> GRIPS = new HashMap<>();
    private static final Set<?> SEEKING;
    private static final Set<?> BUSY;

    static {
        Set<?> seeking = Set.of(), busy = Set.of();
        try {
            Class<?> type = Class.forName("net.spaceeye.vmod.physgun.ServerPhysgunState");
            Object state = type.getField("INSTANCE").get(null);
            busy = (Set<?>) type.getMethod("getActive").invoke(state);
            seeking = (Set<?>) type.getMethod("getActivelySeeking").invoke(state);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            // Optional tool absent. Cables still work.
        }
        SEEKING = seeking;
        BUSY = busy;
    }

    private final UUID target;
    private final double distance;
    private final Vec3 offset;

    private TurretLiftGrip(CranePartEntity part, Vec3 eye, Vec3 hit) {
        target = part.getUUID();
        distance = hit.distanceTo(eye);
        offset = hit.subtract(part.position());
    }

    static void clear() {
        GRIPS.clear();
    }

    static Map<UUID, Vec3> targets(MinecraftServer server, List<CranePartEntity> parts) {
        if (SEEKING.isEmpty()) {
            clear();
            return Map.of();
        }
        Map<UUID, Vec3> result = new HashMap<>();
        GRIPS.keySet().retainAll(SEEKING);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            UUID id = player.getUUID();
            TurretLiftGrip grip = GRIPS.remove(id);
            if (!SEEKING.contains(id) || BUSY.contains(id) || !player.isAlive() || player.isSpectator()
                    || !player.mayBuild() || !TOOL.equals(ForgeRegistries.ITEMS.getKey(player.getMainHandItem().getItem()))) continue;
            Vec3 eye = player.getEyePosition();
            Vec3 ray = player.getLookAngle();
            Vec3 end = player.level().clip(new ClipContext(eye, eye.add(ray.scale(24)),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getLocation();
            TurretLiftGrip best = null;
            for (CranePartEntity part : parts) {
                if (part.level() != player.level() || result.containsKey(part.getUUID())
                        || part.distanceToSqr(player) > 32*32 || TurretSoftLift.marker(part).hasUUID("HookId")) continue;
                if (grip != null) {
                    if (part.getUUID().equals(grip.target)) best = grip;
                    continue;
                }
                for (var cell : part.getContraption().getBlocks().values()) {
                    if (cell.state().isAir()) continue;
                    Vec3 center = part.renderPoint(Vec3.atCenterOf(cell.pos()), 1);
                    Vec3 hit = AABB.ofSize(center, 1, 1, 1).clip(eye, end).orElse(null);
                    if (hit != null) {
                        end = hit;
                        best = new TurretLiftGrip(part, eye, hit);
                    }
                }
            }
            if (best != null) {
                GRIPS.put(id, best);
                result.put(best.target, eye.add(ray.scale(Math.min(best.distance, end.distanceTo(eye)))).subtract(best.offset));
            }
        }
        return result;
    }
}
