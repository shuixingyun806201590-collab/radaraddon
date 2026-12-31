package com.yourname.radaraddon.bread.block;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.ai.ground.ChunkLineLoaded;
import com.yourname.radaraddon.ai.ship.core.ShipCores;
import com.yourname.radaraddon.campaign.soldier.SoldierBody;
import com.yourname.radaraddon.campaign.soldier.SoldierSide;
import com.yourname.radaraddon.combat.HitMarkerServer;
import com.yourname.radaraddon.combat.LaunchIdentity;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.crew.backend.CrewCampaignUnits;
import com.yourname.radaraddon.limb.StalkerShot;
import com.yourname.radaraddon.vs2.ShipRayQuery;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayTarget;
import java.util.ArrayList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Resolve only living contacts for marked HMG shots, before CBC moves the real round. */
public final class BreadHmgImpact {
    private static final String MARK="radaraddon_hmg_round", SIDE="radaraddon_hmg_side";
    private static final float DAMAGE=8;
    private static final int MAX_SHIPS=16;
    private static final EntityTypeTest<Entity,LivingEntity> LIVING=EntityTypeTest.forClass(LivingEntity.class);
    private static final ThreadLocal<BreadHmgImpact> LOCAL=ThreadLocal.withInitial(BreadHmgImpact::new);
    private final ArrayList<WorldShipRayTarget> ships=new ArrayList<>();
    private LivingEntity victim;
    private Vec3 contact;
    private double first;

    private BreadHmgImpact() {}

    static boolean mark(ServerLevel level,Projectile round,long ship,Entity owner) {
        if (!round.addTag(MARK)) return false;
        int side=StalkerShot.side(ship);
        if (owner instanceof SoldierBody soldier) side=soldier.side();
        else if (owner instanceof ServerPlayer) side=SoldierSide.FRIENDLY;
        else if (side==SoldierSide.NONE && ship>0) {
            if (CrewCampaignUnits.campaignUnit(level,ship)) side=SoldierSide.ENEMY;
            else if (ShipCores.ownerOf(level,ship)!=null || TaovAllyIff.isPlayerSideAi(level,ship))
                side=SoldierSide.FRIENDLY;
        }
        round.getPersistentData().putBoolean(MARK,true);
        round.getPersistentData().putInt(SIDE,side);
        return true;
    }

    /** Called through CBC's onClip bridge. The start is the spawn point on the first tick. */
    public static boolean clip(Entity entity,Vec3 start,Vec3 end) {
        if (!(entity instanceof Projectile round) || !(round.level() instanceof ServerLevel level)
                || !VsPhysics.isLiveLevel(level) || !round.isAlive() || !round.getPersistentData().getBoolean(MARK)
                || !(start.distanceToSqr(end)<=64*64)) return false;
        BreadHmgImpact work=LOCAL.get();
        LivingEntity victim;
        Vec3 contact;
        work.first=Double.POSITIVE_INFINITY;
        try {
            // Visit only intersecting world sections. Retain one result even in a dense formation.
            level.getEntities().get(LIVING,new AABB(start,end).inflate(HmgCapsule.RADIUS+1.e-7),body -> {
                work.consider(level,round,start,end,body);
                return AbortableIterationConsumer.Continuation.CONTINUE;
            });
            victim=work.victim;
            contact=work.contact;
        } finally {
            work.victim=null;
            work.contact=null;
            work.ships.clear();
        }
        if (victim==null) return false;
        // Spend the projectile even if armour, a shield, or invulnerability frames absorb this hit.
        try {
            var damage=level.damageSources().thrown(round,round.getOwner());
            HitMarkerServer.directImpact(victim,damage,contact);
            if (victim.hurt(damage,DAMAGE)) {
                victim.knockback(.18,start.x-end.x,start.z-end.z);
            }
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK,contact.x,contact.y,contact.z,5,.06,.06,.06,.04);
            level.playSound(null,contact.x,contact.y,contact.z,SoundEvents.ARROW_HIT,SoundSource.HOSTILE,.55F,1.55F);
        } finally {
            round.discard();
        }
        return true;
    }

    private void consider(ServerLevel level,Projectile round,Vec3 start,Vec3 end,LivingEntity body) {
        if (!body.isAlive() || body.isRemoved() || body.isSpectator() || body.isInvulnerable()
                || body instanceof ServerPlayer player && player.isCreative()) return;
        AABB b=body.getBoundingBox();
        double t=HmgCapsule.first(start.x,start.y,start.z,end.x,end.y,end.z,
                b.minX,b.minY,b.minZ,b.maxX,b.maxY,b.maxZ);
        if (!(t<first) || !mayHit(level,round,body)) return;
        Vec3 point=start.lerp(end,t);
        Vec3 surface=new Vec3(Mth.clamp(point.x,b.minX,b.maxX),Mth.clamp(point.y,b.minY,b.maxY),
                Mth.clamp(point.z,b.minZ,b.maxZ));
        // Also check radial reach, so the .35 cap cannot hit through a pane or around a VS hull.
        try (ShipRayQuery ignored=ShipRayQuery.open()) {
            if (!clear(level,null,round.position(),point,ships) || !clear(level,null,point,surface,ships)) return;
        }
        victim=body;
        contact=surface;
        first=t;
    }

    private static boolean mayHit(ServerLevel level,Projectile round,LivingEntity body) {
        int side=round.getPersistentData().getInt(SIDE);
        if (body.level()!=level || body instanceof SoldierBody soldier && soldier.side()==side) return false;
        if (round.getTags().contains("radar_s50_auto")) return StalkerShot.eligible(round,body);
        Entity owner=round.getOwner();
        if (body==owner || owner!=null && (owner.isAlliedTo(body) || owner.isPassengerOfSameVehicle(body))) return false;
        long ship=LaunchIdentity.hostShip(round);
        if (ship>0) {
            long aboard=VsPhysics.shipId(VsPhysics.entityShip(body));
            if (aboard>0 && (aboard==ship || IffRegistry.isFriend(level,ship,aboard)
                    || TaovAllyIff.isSameTeamOrAlly(level,ship,aboard))) return false;
            if (body.getUUID().equals(ShipCores.ownerOf(level,ship))) return false;
        }
        return !(body instanceof ServerPlayer player) || level.getServer().isPvpAllowed()
                && !TaovAllyIff.isFriendlyPlayer(level,ship,player)
                && (!(owner instanceof ServerPlayer gunner) || gunner.canHarmPlayer(player));
    }

    /** Shared line check from barrel to muzzle, and at a capsule contact. Only loaded voxels count. */
    public static boolean clear(ServerLevel level,WorldShipRayTarget own,Vec3 a,Vec3 b,ArrayList<WorldShipRayTarget> ships) {
        return firstShip(level,own,a,b,ships)==0;
    }

    /** 0 for a clear segment, positive for a hull, -1 for terrain or incomplete data. */
    public static long firstShip(ServerLevel level,WorldShipRayTarget own,Vec3 a,Vec3 b,ArrayList<WorldShipRayTarget> ships) {
        if (!ChunkLineLoaded.all(a.x,a.z,b.x,b.z,(x,z) -> level.getChunkSource().getChunkNow(x,z)!=null)) return -1;
        if (a.distanceToSqr(b)<1.e-12) return 0;
        ships.clear();
        if (own!=null) ships.add(own);
        for (Object ship:VsPhysics.rayShips(level,a,b)) {
            long id=VsPhysics.shipId(ship);
            if (own!=null && id==own.id()) continue;
            if (id<=0 || ships.size()>=MAX_SHIPS) return -1;
            ships.add(new WorldShipRayTarget(ship,id,VsPhysics.worldBounds(ship)));
        }
        var hit=WorldShipRayClip.clipMunition(level,a,b,0,ships);
        if (!hit.complete()) return -1;
        return hit.hit().miss() ? 0 : hit.hit().shipId()>0 ? hit.hit().shipId() : -1;
    }
}
