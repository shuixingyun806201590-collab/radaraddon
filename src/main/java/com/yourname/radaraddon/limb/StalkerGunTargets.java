package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.campaign.soldier.SoldierMob;
import com.yourname.radaraddon.campaign.soldier.BionicSignals;
import com.yourname.radaraddon.campaign.soldier.SoldierSide;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Share one bounded search per S50, never a single aim point. Reserve candidates for each flank. */
final class StalkerGunTargets {
    private static final int PERIOD=6, PER_SIDE=8;
    private static final EntityTypeTest<net.minecraft.world.entity.Entity,SoldierMob> SOLDIERS=
            EntityTypeTest.forClass(SoldierMob.class);
    private final BlockPos core;
    private final ArrayList<SoldierMob> soldiers=new ArrayList<>(48);
    private final LivingEntity[] bodies=new LivingEntity[3*PER_SIDE];
    private final double[] costs=new double[bodies.length];
    private final int[] count=new int[3];
    private final int[] selected=new int[bodies.length];
    private ServerLevel level;
    private Object ship;
    private Vec3 hullCenter;
    private StalkerPerception sensor;
    private long armor;
    private UUID held,marked;
    private boolean friendly;
    private static final double RANGE_SQ=StalkerGunAim.RANGE*StalkerGunAim.RANGE;
    private final StalkerPerception armorSight=new StalkerPerception(true);
    private final StalkerSense armorSense=new StalkerSense();
    private int size,playerCursor;

    StalkerGunTargets(BlockPos core) { this.core=core; }
    int size() { return size; }
    boolean priority() { return size>0 && costs[selected[0]]<0; }
    LivingEntity get(int i) { return bodies[selected[i]]; }

    boolean allowed(LivingEntity entity) {
        return entity!=null && !entity.getUUID().equals(held)
                && StalkerPerception.mayHold(level,ship,friendly,entity)
                && com.yourname.radaraddon.ai.ground.ifv.GroundIff.entity(level,VsPhysics.shipId(ship),entity)
                ==com.yourname.radaraddon.ai.ground.ifv.GroundRelation.HOSTILE;
    }

    boolean inRange(Vec3 origin,LivingEntity target) {
        return origin!=null && target!=null && hullCenter!=null
                && StalkerGunAim.inRange(target.getX()-hullCenter.x,target.getZ()-hullCenter.z,
                         origin.distanceToSqr(target.getBoundingBox().getCenter()),RANGE_SQ);
    }

    // Only a surface revalidated by the selected sensor this tick can be used.
    long armor() { return armor; }
    Vec3 surface() { return sensor.target; }

    boolean authorizedHull(ServerLevel world,long id) {
        return id>0 && id==armor && level==world && sensor.hull()==id && sensor.target!=null
                && sensor.hostile(level,id,sensor.contact(),sensor.rider());
    }

    boolean inRange(Vec3 origin,long id) {
        return id>0 && armor==id && sensor.hull()==id && sensor.target!=null && hullCenter!=null
                && StalkerGunAim.inRange(sensor.target.x-hullCenter.x,sensor.target.z-hullCenter.z,
                         origin.distanceToSqr(sensor.target),RANGE_SQ);
    }

    void update(ServerLevel level,Object ship,Vec3 origin,boolean friendly,StalkerSense sense,UUID held,
                StalkerPerception contact) {
        UUID marked=contact.marked;
        boolean first=this.level!=level || this.friendly!=friendly || !java.util.Objects.equals(this.marked,marked);
        this.level=level;
        this.ship=ship;
        this.hullCenter=origin;
        this.held=held;
        this.marked=marked;
        this.friendly=friendly;
        // Retain a verified near hull. Distant contacts must never feed back into pursuit or the claw.
        if (sense.visible && sense.heavy && !sense.covered && contact.target!=null) sensor=contact;
        else {
            armorSight.update(level,ship,origin,friendly,armorSense);
            sensor=armorSight;
        }
        armor=sense.s50 && sensor.target!=null ? sensor.hull() : 0;
        if (!first && Math.floorMod(sense.now+VsPhysics.shipId(ship),PERIOD)!=0) return;
        java.util.Arrays.fill(bodies,null);
        java.util.Arrays.fill(count,0);
        size=0;
        if (marked!=null && level.getEntity(marked) instanceof LivingEntity body) consider(body,origin);
        if (!friendly && level.getServer().isPvpAllowed()) {
            var players=level.players();
            int n=players.size(), limit=Math.min(n,24);
            for (int i=0;i<limit;i++) consider(players.get((playerCursor+i)%n),origin);
            if (n>0) playerCursor=(playerCursor+limit)%n;
        }
        level.getEntities(SOLDIERS,new AABB(origin,origin).inflate(StalkerGunAim.SEARCH),
                friendly ? StalkerGunTargets::enemy : StalkerGunTargets::allied,soldiers,48);
        for (int i=0;i<soldiers.size();i++) consider(soldiers.get(i),origin);
        soldiers.clear();
        // Keep all three sectors interleaved inside each priority band.
        for (int tier=0;tier<3;tier++) for (int i=0;i<PER_SIDE;i++) for (int sector=0;sector<3;sector++) {
            int index=sector*PER_SIDE+i;
            if (i<count[sector] && tier==(costs[index]<-StalkerSensorRules.PRIORITY_BAND ? 0 : costs[index]<0 ? 1 : 2)) selected[size++]=index;
        }
    }

    private static boolean enemy(SoldierMob soldier) { return soldier.isAlive() && soldier.side()==SoldierSide.ENEMY; }
    private static boolean allied(SoldierMob soldier) { return soldier.isAlive() && soldier.side()==SoldierSide.FRIENDLY; }

    private void consider(LivingEntity e,Vec3 origin) {
        double dist=e.distanceToSqr(origin);
        if (dist>StalkerGunAim.SEARCH*StalkerGunAim.SEARCH || !allowed(e)) return;
        Vec3 pos=VsPhysics.pointToLocal(ship,e.position(),false);
        if (pos==null) return;
        double x=pos.x-core.getX()-.5, z=pos.z-core.getZ()-.5;
        int sector=-x>Math.abs(z) ? 0 : z<0 ? 1 : 2;
        int first=sector*PER_SIDE, end=first+count[sector];
        for (int k=first;k<end;k++) if (bodies[k]==e) return;
        double cost=StalkerSensorRules.priority(dist*(e instanceof ServerPlayer ? .85 : 1),
                e.getUUID().equals(marked),BionicSignals.shaken(e));
        int i=first;
        while (i<end && costs[i]<=cost) i++;
        if (i==first+PER_SIDE) return;
        int last=Math.min(first+PER_SIDE-1,end);
        for (int k=last;k>i;k--) {
            bodies[k]=bodies[k-1];
            costs[k]=costs[k-1];
        }
        bodies[i]=e;
        costs[i]=cost;
        if (count[sector]<PER_SIDE) count[sector]++;
    }
}
