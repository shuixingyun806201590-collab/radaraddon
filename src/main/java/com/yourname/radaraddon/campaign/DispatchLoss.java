package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.ground.guards.GroundGuardRules;
import com.yourname.radaraddon.combat.ShipLostEvent;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.limb.StalkerCore;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Server-side terminal events only. No credit for unloading, scrapping, visual bursts or debris. */
public final class DispatchLoss {
    private DispatchLoss() {}

    private static String model(String key) {
        if (key == null) return "";
        return key.substring(key.lastIndexOf(':') + 1).toLowerCase(Locale.ROOT);
    }

    // Bundled ground blueprints use TAOV's generic "ship" type, even the S50 and the N1000.
    static String armor(String key) {
        return switch (model(key)) {
            case "s50" -> "S50 猎杀蛛";
            case "n1000" -> "N1000 坦克";
            case "n54" -> "N54 坦克";
            case "n90m" -> "N90M 坦克";
            case "z90m" -> "Z90M 装甲车";
            case "t72", "t-72" -> "T-72 坦克";
            case "ifv", "ifvw", "ifv8" -> "步兵战车";
            default -> "";
        };
    }

    static byte nativeVisual(byte visual, String name, boolean flightController) {
        if (!armor(name).isEmpty()) return 6;
        if ("truck".equals(model(name))) return 4;
        if (flightController && (visual == 3 || visual == 4 || visual == 5)) return 0;
        return visual;
    }

    private static Vec3 position(ServerLevel level, long id, Vec3 fallback) {
        if (id > 0) {
            Vec3 center = VsPhysics.worldPos(VsPhysics.loadedShipById(level, id));
            if (CampaignIntel.inWorld(center)) return center;
        }
        return CampaignIntel.inWorld(fallback) ? fallback : null;
    }

    private static void terminal(ServerLevel level, String identity, byte visual, String name, UUID top, Vec3 at) {
        String kind, result;
        switch (visual) {
            case 0, 1, 2 -> {
                kind = "plane";
                result = visual == 2 ? "敌方直升机被击落" : visual == 1 ? "敌方轰炸机被击落" : "敌机被击落";
            }
            case 3, 5 -> {
                kind = "ship";
                result = visual == 5 ? "敌方战列舰沉没" : "敌舰沉没";
            }
            case 6 -> {
                kind = "armor";
                String label = armor(name);
                result = (label.isEmpty() ? "敌方装甲车" : label) + "被摧毁";
            }
            default -> { return; }
        }
        DispatchWire.report(level, kind, identity, DispatchWire.actor(level, top), at, result);
    }

    // CampaignRewards owns the one settlement for both a physical and a virtual campaign unit.
    static void campaign(ServerLevel level, CampaignUnit unit, UUID top) {
        if (level == null) return;
        byte visual = CampaignKillPacket.visual(unit);
        if (visual == 4) return;
        terminal(level, identity(unit), visual, unit.blueprint, top, position(level, unit.shipId, unit.pos));
    }

    private static String identity(CampaignUnit unit) {
        return unit.shipId > 0 ? "hull:" + unit.shipId : "unit:" + unit.contact;
    }

    // The old T72 enum also represents walkers and IFVs. Live guards have their own physical ammo-rack event.
    static boolean campaignRack(String key, long shipId) {
        return "t72".equals(key) || "t-72".equals(key) || shipId <= 0 && GroundGuardRules.supports(key);
    }

    static void campaignCookoff(ServerLevel level, CampaignUnit unit, Vec3 at) {
        if (unit.kind != CampaignKind.T72) return;
        String key = model(unit.blueprint);
        if (armor(key).isEmpty()) key = CampaignGroundTanks.hullModel(unit);
        if (!campaignRack(key, unit.shipId)) return;
        DispatchWire.report(level, "cookoff", identity(unit), "", at, armor(key) + "弹药殉爆");
    }

    // Called at TAOV NO_MASS, before a surviving native hull can be returned to the pool.
    static void nativeKill(ServerLevel level, long id, byte visual, String name, UUID top, BlockPos pos) {
        if (!VsPhysics.isLiveLevel(level) || !level.getServer().isSameThread()) return;
        byte type = nativeVisual(visual, name, (visual == 3 || visual == 4 || visual == 5)
                && TaovAllyIff.hasFlightController(level, id));
        if (top != null) DispatchCombat.kill(level, type, top);
        Vec3 fallback = pos == null || VsPhysics.isShipyardBlock(level, pos) ? null : Vec3.atCenterOf(pos);
        terminal(level, "hull:" + id, type, name, top, position(level, id, fallback));
    }

    /** Actual guard ammo-rack explosion. The independent reward/NO_MASS path owns all kill credit. */
    public static void cookoff(ServerLevel level, long id, String model, Vec3 at, Entity hit) {
        if (id <= 0 || !VsPhysics.isLiveLevel(level) || !level.getServer().isSameThread()
                || TaovAllyIff.isPlayerSideAi(level, id)) return;
        DispatchWire.report(level, "cookoff", "hull:" + id, DispatchWire.actor(level, CampaignCombat.owner(hit)),
                at, armor(model) + "弹药架殉爆");
    }

    /** A leg or tail becomes unusable once. Breaking another segment off its stump is not another limb. */
    public static void severed(ServerLevel level, long id, BlockPos base, Vec3 at, Entity projectile) {
        if (id <= 0 || !VsPhysics.isLiveLevel(level) || !level.getServer().isSameThread()) return;
        StalkerCore core = StalkerCore.bound(id);
        if (core == null || core.targetSide(level, VsPhysics.loadedShipById(level, id)) != -1) return;
        int limb = core.limbIndex(base);
        if (limb < 0) return;
        String key = "limb:" + id + ":" + limb + ":" + level.getGameTime();
        String actor = DispatchWire.actor(level, CampaignCombat.owner(projectile));
        String result = limb == 4 ? "S50 猎杀蛛尾爪被击断" : "S50 猎杀蛛一条机械腿被击断";
        if (DispatchWire.report(level, "limb", key, actor, at, result)) {
            FieldDispatchData.hit(level, "limbs");
            FieldDispatchData.combat(level);
        }
    }

    /** Capture ownership before the native AI manager returns its aircraft to the pool. */
    public static boolean independentEnemy(ServerLevel level, long id) {
        return id > 0 && VsPhysics.isLiveLevel(level) && level.getServer().isSameThread()
                && level == level.getServer().overworld() && CampaignRuntime.unit(level, id) == null
                && !TaovAllyIff.isPlayerSideAi(level, id);
    }

    /** A fleet SAM can discard a non-campaign aircraft directly, without a TAOV NO_MASS callback. */
    public static void intercepted(ServerLevel level, long id, Entity source, Vec3 at) {
        UUID owner = CampaignCombat.owner(source);
        if (DispatchWire.report(level, "plane", "hull:" + id, DispatchWire.actor(level, owner), at, "防空导弹击落敌机")
                && owner != null) DispatchCombat.kill(level, (byte) 0, owner);
    }

    static void claimedSunk(ShipLostEvent event, BlockPos afloat) {
        ServerLevel level = event.level;
        long id = event.targetShipId;
        UUID crew = CampaignCombat.crew(level, event.attackerShipId, id, event.gameTime);
        DispatchWire.report(level, "ship", "hull:" + id, DispatchWire.actor(level, crew),
                position(level, id, Vec3.atCenterOf(afloat)), "我方舰船沉没");
    }
}
