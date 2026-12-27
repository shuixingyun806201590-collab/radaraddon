package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.combat.LaunchIdentity;
import com.yourname.radaraddon.campaign.soldier.SoldierSide;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.function.BiPredicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** Only autonomous S50 shots are marked. CBC penetration must not hurt a second body. */
public final class StalkerShot {
    private static final String MARK="radar_s50_auto", TARGET="S50Target", SESSION="S50Session";
    public static final BiPredicate<Entity,Entity> MAY_HIT=StalkerShot::mayHit;
    private StalkerShot() {}

    public static int side(long ship) {
        var owner=StalkerCore.bound(ship);
        return owner==null ? SoldierSide.NONE : owner.friendly() ? SoldierSide.FRIENDLY : SoldierSide.ENEMY;
    }

    public static boolean authorize(ServerLevel level,long ship,Entity round,LivingEntity target) {
        var owner=StalkerCore.bound(ship);
        if (owner==null || !owner.owns(level,VsPhysics.loadedShipById(level,ship))
                || !StalkerUnit.authorized(ship,target) || !round.addTag(MARK)) return false;
        var tag=round.getPersistentData();
        tag.putUUID(TARGET,target.getUUID());
        tag.putUUID(SESSION,owner.session);
        return true;
    }

    /** Same session and IFF checks for an armour shot. No living entity is designated for CBC damage. */
    public static boolean authorizeHull(ServerLevel level,long ship,Entity round,long target) {
        var owner=StalkerCore.bound(ship);
        if (owner==null || !owner.owns(level,VsPhysics.loadedShipById(level,ship))
                || !StalkerUnit.authorizedHull(level,ship,target) || !round.addTag(MARK)) return false;
        round.getPersistentData().putUUID(SESSION,owner.session);
        return true;
    }

    private static boolean mayHit(Entity round,Entity other) {
        // Existing in-flight rounds without the capsule marker retain their original native gate.
        var tag=round.getPersistentData();
        return other instanceof LivingEntity body && tag.hasUUID(TARGET) && body.getUUID().equals(tag.getUUID(TARGET))
                && eligible(round,body);
    }

    /** The first hostile body crossing the flight path can differ from the original aim point. */
    public static boolean eligible(Entity round,LivingEntity body) {
        if (!(round.level() instanceof ServerLevel level)) return false;
        var tag=round.getPersistentData();
        if (!tag.hasUUID(SESSION)) return false;
        long id=tag.getLong(LaunchIdentity.NBT_HOST_SHIP);
        var owner=StalkerCore.bound(id);
        return owner!=null && owner.session.equals(tag.getUUID(SESSION))
                && owner.owns(level,VsPhysics.loadedShipById(level,id)) && StalkerUnit.authorized(id,body);
    }
}
