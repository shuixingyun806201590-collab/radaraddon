package com.yourname.radaraddon.blueprint;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * 船级附件恢复（VS 2.3 / TAOV）：同步 TAOV FloaterAttachment 计数。
 */
public final class BlueprintShipAttachments {

    private BlueprintShipAttachments() {}

    public static void restoreAfterDeploy(Object ship, ServerLevel yardLevel) {
        restoreFloaterAttachment(ship, yardLevel);
    }

    public static void restoreFloaterAttachment(Object ship, ServerLevel yardLevel) {
        if (ship == null || yardLevel == null) return;
        tryRestoreTaovFloater(ship, yardLevel);
    }

    private static void tryRestoreTaovFloater(Object ship, ServerLevel yardLevel) {
        try {
            Class<?> serverShip = Class.forName("org.valkyrienskies.core.api.ships.ServerShip");
            if (!serverShip.isInstance(ship)) return;
            int count = countAdventureFloaters(ship, yardLevel);
            Class<?> attClz = Class.forName("com.verr1.taov.foundation.vs.attachments.FloaterAttachment");
            var getOrCreate = attClz.getMethod("getOrCreate", serverShip);
            Object att = getOrCreate.invoke(null, ship);
            if (att == null) return;
            int before = -8;
            try {
                Object n = attClz.getMethod("getFloaterCount").invoke(att);
                if (n instanceof Number num) before = num.intValue();
            } catch (Throwable ignored) {}
            try {
                attClz.getMethod("setFloaterCount", int.class).invoke(att, Math.max(0, count));
            } catch (NoSuchMethodException ignored) {
                try {
                    var f = attClz.getDeclaredField("floaterCount");
                    f.setAccessible(true);
                    f.setInt(att, Math.max(0, count));
                } catch (Throwable ignored2) {}
            }
            // 必须打回 -1，否则 applyForces 认为计数没变，不会重算浮力
            try {
                var last = attClz.getDeclaredField("lastFloaterCount");
                last.setAccessible(true);
                last.setInt(att, -1);
            } catch (Throwable ignored) {}
            try {
                var shipField = attClz.getDeclaredField("ship");
                shipField.setAccessible(true);
                shipField.set(att, ship);
            } catch (Throwable ignored) {}
            double mass = Double.NaN;
            double factor = Double.NaN;
            try {
                Object inertia = ship.getClass().getMethod("getInertiaData").invoke(ship);
                if (inertia != null) {
                    mass = ((Number) inertia.getClass().getMethod("getMass").invoke(inertia)).doubleValue();
                }
                if (mass > 1.0 && Double.isFinite(mass)) {
                    Object f = attClz.getMethod("calculateBuoyantFactor", double.class, double.class)
                            .invoke(null, mass, (double) Math.max(0, count));
                    if (f instanceof Number n) factor = n.doubleValue();
                }
            } catch (Throwable ignored) {}
            // #region agent log
            com.yourname.radaraddon.shipyard.MyshipPhysDebugLog.log(
                    "A,B",
                    "BlueprintShipAttachments.restoreFloaterAttachment",
                    "restore floater",
                    "{\"before\":" + before + ",\"scanned\":" + count
                            + ",\"mass\":" + com.yourname.radaraddon.shipyard.MyshipPhysDebugLog.fmt(mass)
                            + ",\"factor\":" + com.yourname.radaraddon.shipyard.MyshipPhysDebugLog.fmt(factor)
                            + ",\"snap\":" + com.yourname.radaraddon.shipyard.MyshipPhysDebugLog.shipSnap(ship) + "}");
            // #endregion
            try {
                attClz.getMethod("refresh").invoke(att);
            } catch (Throwable ignored) {}
        } catch (Throwable t) {
            System.err.println("[ShipAttachments] TAOV Floater restore skipped: " + t.getMessage());
        }
    }

    private static int countAdventureFloaters(Object ship, ServerLevel yardLevel) {
        AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
        if (yard == null) return 0;
        ResourceLocation taovId = new ResourceLocation("taov_core", "adventure_floater");
        ResourceLocation radarId = new ResourceLocation("radaraddon", "adventure_floater");
        Block taov = BuiltInRegistries.BLOCK.get(taovId);
        Block radar = BuiltInRegistries.BLOCK.get(radarId);
        int count = 0;
        int minX = (int) Math.floor(yard.minX);
        int minY = (int) Math.floor(yard.minY);
        int minZ = (int) Math.floor(yard.minZ);
        int maxX = (int) Math.ceil(yard.maxX);
        int maxY = (int) Math.ceil(yard.maxY);
        int maxZ = (int) Math.ceil(yard.maxZ);
        for (int x = minX; x < maxX; x++) {
            for (int y = minY; y < maxY; y++) {
                for (int z = minZ; z < maxZ; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (!yardLevel.isLoaded(pos)) continue;
                    BlockState st = yardLevel.getBlockState(pos);
                    if (st.isAir()) continue;
                    Block b = st.getBlock();
                    if (b == taov || b == radar) {
                        count++;
                        continue;
                    }
                    ResourceLocation id = BuiltInRegistries.BLOCK.getKey(b);
                    if (taovId.equals(id) || radarId.equals(id)) {
                        count++;
                        continue;
                    }
                    String cn = b.getClass().getName();
                    if (cn.contains("PlayerHelmFloater") || cn.contains("AdventureFloater")) count++;
                }
            }
        }
        return count;
    }

    public static void scheduleRestore(MinecraftServer server, Object ship, ServerLevel yardLevel) {
        if (server == null) return;
        server.tell(new TickTask(server.getTickCount() + 2, () -> restoreFloaterAttachment(ship, yardLevel)));
    }

    public static void schedulePostDeploy(MinecraftServer server, Object ship, ServerLevel yardLevel,
                                          Runnable extraAssemble) {
        if (server == null || ship == null) return;
        int now = server.getTickCount();
        for (int delay : new int[]{1, 5, 12, 25, 40}) {
            final int d = delay;
            server.tell(new TickTask(now + d, () -> {
                try {
                    // #region agent log
                    com.yourname.radaraddon.shipyard.MyshipPhysDebugLog.log(
                            "A,B",
                            "BlueprintShipAttachments.schedulePostDeploy",
                            "delayed restore tick",
                            "{\"delay\":" + d
                                    + ",\"snap\":" + com.yourname.radaraddon.shipyard.MyshipPhysDebugLog.shipSnap(ship) + "}");
                    // #endregion
                    restoreFloaterAttachment(ship, yardLevel);
                    if (extraAssemble != null) extraAssemble.run();
                    com.yourname.radaraddon.compat.create.CreateKineticRedeploy.reattachShip(yardLevel, ship);
                } catch (Exception e) {
                    System.err.println("[ShipAttachments] delayed tick+" + d + " failed: " + e.getMessage());
                }
            }));
        }
    }
}
