package com.yourname.radaraddon.beampd;

import com.yourname.radaraddon.ActiveMissileSnap;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.campaign.FriendlyArmor;
import com.yourname.radaraddon.cannon.CannonStackPenalty;
import com.yourname.radaraddon.combat.LaunchIdentity;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.combat.RwrScan;
import com.yourname.radaraddon.firecontrol.FireControlShellTrace;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;

import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

/** Server-thread supplement for rounds absent from the shared missile / big cannon index. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class BeamPdAi {
    private BeamPdAi() {}
    private static final String ARMOR_SIDE = "RadarArmorSide";

    private static void recordCannon(ServerLevel sl, Entity e) {
        var data = e.getPersistentData();
        long launch = BreadMissileVsSafety.launchShipId(e);
        if (launch == 0L) {
            var gun = CannonStackPenalty.peekPoce();
            if (gun == null || gun.level() != sl) return;
            var pos = CannonStackPenalty.mountPosOf(gun);
            launch = VsPhysics.shipId(VsPhysics.shipAt(sl, pos == null ? gun.blockPosition() : pos));
            if (launch == 0L) return;
            data.putLong(BreadMissileVsSafety.NBT_LAUNCH_SHIP, launch);
        }
        LaunchIdentity.stampAtLaunch(sl, e);
        if (!data.contains(ARMOR_SIDE)) {
            int side = FriendlyArmor.armorSide(sl, launch);
            if (side != 0) data.putInt(ARMOR_SIDE, side);
        }
    }

    // More Shells dual/flak rounds extend the CBC base directly. Its rack ordnance,
    // torpedoes and rockets also use that base, but are not incoming cannon rounds.
    static boolean cannon(Entity e) {
        if (!(e instanceof AbstractCannonProjectile)) return false;
        String type = e.getClass().getName();
        if (type.contains(".cbcmoreshells.") && (type.contains(".racked_projectile.")
                || type.contains("Torpedo") || type.contains("Rocket"))) return false;
        return e instanceof AbstractAutocannonProjectile || FireControlShellTrace.isCiwsCannonShellType(e);
    }

    // Same-side and unidentifiable rounds must not arm a hull or get lased.
    static boolean protectedRound(ServerLevel sl, long owner, Entity e) {
        long launch = BreadMissileVsSafety.launchShipId(e);
        long host = LaunchIdentity.hostShip(e), from = LaunchIdentity.fromShip(e);
        int side = FriendlyArmor.armorSide(sl, owner);
        int stamp = e.getPersistentData().getInt(ARMOR_SIDE);
        if (side != 0 && (stamp == side || FriendlyArmor.armorSide(sl, launch) == side
                || FriendlyArmor.armorSide(sl, host) == side || FriendlyArmor.armorSide(sl, from) == side)) return true;
        // Unknown CBC origin is not proof of hostility, especially when another mod spawned it.
        return cannon(e)
                && launch == 0L && host == 0L && from == 0L && stamp == 0
                && LaunchIdentity.stampCode(e) == 0 && LaunchIdentity.ownerPlayer(e) == null;
    }
    private static final TagKey<EntityType<?>> EXEMPT = TagKey.create(Registries.ENTITY_TYPE,
            new ResourceLocation(RadarAddonMod.MOD_ID, "no_effect_by_aps"));
    private static final IdentityHashMap<ServerLevel, LinkedHashMap<UUID, Entity>> EXTRA = new IdentityHashMap<>();

    static boolean powered(long ship) {
        return ship > 0 && AiCombatMass.isTaovAi(ship) && !TaovAiBridge.pooled(ship);
    }

    private static boolean bomb(Entity e) {
        return e instanceof AbstractArrow && e.getClass().getName().startsWith("com.yourname.radaraddon.")
                && BeamPdKill.isBomb(e);
    }

    static boolean inbound(Vec3 center, Entity e) {
        Vec3 d=center.subtract(e.position()), v=e.getDeltaMovement();
        return BeamPdTuning.shellWindow(d.lengthSqr(),d.dot(v),v.lengthSqr());
    }

    static int priorityNeed(Entity e) {
        if (e == null || !e.isAlive() || e.isRemoved() || e.getType().is(EXEMPT)) return 0;
        if (cannon(e)) return ((AbstractCannonProjectile) e).isInGround() ? 0 : BeamPdTuning.NEED_SHELL;
        return bomb(e) ? BeamPdTuning.NEED_BOMB : 0;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void join(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel sl)) return;
        Entity e = event.getEntity();
        boolean auto = e instanceof AbstractAutocannonProjectile;
        boolean big = !auto && cannon(e);
        if (!auto && !big && !(bomb(e) && !RwrScan.shouldIndex(e))) return;
        if (!VsPhysics.isLiveLevel(sl)) return;
        if (auto || big) recordCannon(sl, e);
        if (big) return;
        var map = EXTRA.computeIfAbsent(sl, unused -> new LinkedHashMap<>());
        map.put(e.getUUID(), e);
        if (map.size() > 512) map.remove(map.keySet().iterator().next());
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel sl) {
            var map = EXTRA.get(sl);
            if (map != null) map.remove(event.getEntity().getUUID(), event.getEntity());
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel sl) {
            EXTRA.remove(sl);
            BeamPdSalvo.unload(sl);
        }
    }

    static void supplement(ServerLevel sl, Vec3 center, List<ActiveMissileSnap> snaps) {
        var map = EXTRA.get(sl);
        if (map == null) return;
        for (Entity e : map.values()) {
            if (e.isAlive() && e.position().distanceToSqr(center) <= BeamPdTuning.RANGE * BeamPdTuning.RANGE)
                snaps.add(new ActiveMissileSnap(e.getUUID(), e.position(), sl.getGameTime()));
        }
    }
}
