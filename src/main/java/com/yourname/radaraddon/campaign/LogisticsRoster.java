package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** A server-owned, persistent handle per industrial or hired unit. Only the FOB ledger
 * can spend supplies, finish a cooldown, or reissue a parked unit. Never accept a client tag. */
public final class LogisticsRoster {
    private LogisticsRoster() {}

    private static boolean usable(ServerLevel level) {
        return level != null && level.dimension() == Level.OVERWORLD && VsPhysics.isLiveLevel(level);
    }

    private static boolean inside(ServerLevel level, Vec3 point) {
        return CampaignIntel.inWorld(point) && Double.isFinite(point.y)
                && level.getWorldBorder().isWithinBounds(BlockPos.containing(point));
    }

    private static boolean foot(String model) {
        return "squad".equals(model) || "infantry".equals(model);
    }

    private static boolean deployed(CompoundTag state) {
        return state != null && state.hasUUID("lease") && state.hasUUID("owner") && state.hasUUID("unit");
    }

    /** The radio key identifies this deployment, not the permanent unit or a reusable VS id. */
    public static String key(CompoundTag state) {
        if (!deployed(state)) return "";
        return foot(state.getString("model")) ? "F" + state.getInt("squad") : "T" + state.getUUID("lease");
    }

    public static Vec3 position(CompoundTag state) {
        return state != null && state.contains("x") ? point(state) : null;
    }

    private static Vec3 point(CompoundTag tag) {
        return new Vec3(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z"));
    }

    public static void position(CompoundTag state, Vec3 point) {
        state.putDouble("x", point.x);
        state.putDouble("y", point.y);
        state.putDouble("z", point.z);
    }

    public static boolean start(ServerLevel level, CompoundTag state, UUID unit, UUID owner,
                                String model, Vec3 from, Vec3 target) {
        if (!usable(level) || state == null || unit == null || owner == null || model == null
                || state.hasUUID("lease") || state.getBoolean("lost") || !inside(level, from)
                || target != null && !inside(level, target)) return false;
        if (state.hasUUID("unit") && (!unit.equals(state.getUUID("unit")) || !state.hasUUID("owner")
                || !owner.equals(state.getUUID("owner")) || !model.equals(state.getString("model")))) return false;
        state.putUUID("unit", unit);
        state.putUUID("owner", owner);
        state.putString("model", model);
        state.putUUID("lease", UUID.randomUUID());
        position(state, from);
        if (target != null) {
            var goal = new CompoundTag();
            position(goal, target);
            state.put("destination", goal);
        }
        boolean started = foot(model)
                ? RegionOrders.remoteGroups(level).logistics.start(level, state, from, target)
                : LogisticsRosterArmor.start(level, state, from, target);
        if (!started) {
            state.remove("lease");
            state.remove("destination");
        }
        return started;
    }

    /** Recall takes priority over a stale map order. Normal field movement yields to the radio. */
    public static boolean recall(ServerLevel level, CompoundTag state, Vec3 destination) {
        if (!usable(level) || !deployed(state) || !inside(level, destination)) return false;
        state.putBoolean("recall", true);
        var goal = new CompoundTag();
        position(goal, destination);
        state.put("destination", goal);
        return true;
    }

    /** Once per second. RETRY is a failed build with no deployed hull. LOST is terminal. */
    public static String tick(ServerLevel level, CompoundTag state, Vec3 destination) {
        if (!usable(level) || !deployed(state)) return state != null && state.getBoolean("lost") ? "LOST" : "RETRY";
        Vec3 goal = destination != null ? destination
                : state.contains("destination") ? point(state.getCompound("destination")) : null;
        if (goal != null && !inside(level, goal)) return "ACTIVE";
        // The transport ledger supplies an explicit destination throughout a foot march.
        // An ordinary field dispatch passes null and remains available for radio commands.
        if (destination != null && foot(state.getString("model")) && !state.getBoolean("recall"))
            recall(level, state, destination);
        String status = foot(state.getString("model"))
                ? RegionOrders.remoteGroups(level).logistics.tick(level, state, goal)
                : LogisticsRosterArmor.tick(level, state, goal);
        if ("LOST".equals(status) || "RETRY".equals(status)) {
            clearDeployment(state);
            if ("LOST".equals(status)) state.putBoolean("lost", true);
        }
        return status;
    }

    private static void clearDeployment(CompoundTag state) {
        for (String key : new String[]{"lease", "squad", "body", "building", "recall", "destination", "damaged", "team"})
            state.remove(key);
    }

    public static boolean park(ServerLevel level, CompoundTag state, Vec3 destination) {
        return park(level, state, destination, false);
    }

    /** Only call serviced=true after validating the full cost, on the same server tick as
     * the debit. A rejected park must neither charge the player nor start a cooldown. */
    public static boolean park(ServerLevel level, CompoundTag state, Vec3 destination, boolean serviced) {
        return park(level,state,destination,serviced,false);
    }

    public static boolean park(ServerLevel level, CompoundTag state, Vec3 destination, boolean serviced,boolean force) {
        if (!usable(level) || !deployed(state) || !inside(level, destination)) return false;
        if(force&&!foot(state.getString("model")))return false;
        boolean parked = foot(state.getString("model"))
                ? RegionOrders.remoteGroups(level).logistics.park(level, state, destination, serviced,force)
                : serviced && LogisticsRosterArmor.park(level, state, destination);
        if (!parked) return false;
        clearDeployment(state);
        position(state, destination);
        return true;
    }

    public static boolean damaged(ServerLevel level, CompoundTag state) {
        return deployed(state) && state.getBoolean("damaged");
    }

    public static Map<String,Integer> ammo(ServerLevel level, CompoundTag state) {
        if (!deployed(state)) return Map.of();
        return LogisticsRosterAmmo.loadout(state.getString("model"));
    }
}
