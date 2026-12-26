package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.combat.LaunchIdentity;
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

    public static boolean authorize(ServerLevel level,long ship,Entity round,LivingEntity target) {
        var owner=StalkerCore.bound(ship);
        if (owner==null || !owner.owns(level,VsPhysics.loadedShipById(level,ship))
                || !StalkerUnit.authorized(ship,target) || !round.addTag(MARK)) return false;
        var tag=round.getPersistentData();
        tag.putUUID(TARGET,target.getUUID());
        tag.putUUID(SESSION,owner.session);
        return true;
    }

    private static boolean mayHit(Entity round,Entity other) {
        if (!(round.level() instanceof ServerLevel level) || !(other instanceof LivingEntity body)) return false;
        var tag=round.getPersistentData();
        if (!tag.hasUUID(TARGET) || !body.getUUID().equals(tag.getUUID(TARGET)) || !tag.hasUUID(SESSION)) return false;
        long id=tag.getLong(LaunchIdentity.NBT_HOST_SHIP);
        var owner=StalkerCore.bound(id);
        return owner!=null && owner.session.equals(tag.getUUID(SESSION))
                && owner.owns(level,VsPhysics.loadedShipById(level,id)) && StalkerUnit.authorized(id,body);
    }
}
