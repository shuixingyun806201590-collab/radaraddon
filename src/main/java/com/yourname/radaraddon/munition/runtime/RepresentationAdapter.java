package com.yourname.radaraddon.munition.runtime;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

/** Creates optional world representation and detached legacy-interaction context. Never ticks physics. */
public final class RepresentationAdapter {
    public static final String LOGICAL="radaraddonLogicalMunition";
    public static final String TRANSFER="radaraddonRepresentationTransfer";
    private RepresentationAdapter() {}
    public static Entity prepare(ServerLevel level, MunitionRecord r) {
        Entity e=r.definition.create(level);
        if(!r.entityData.isEmpty())e.load(r.entityData.copy());
        e.setUUID(r.id);
        e.getPersistentData().putBoolean(LOGICAL,true);
        e.getPersistentData().remove(TRANSFER);
        if(r.owner!=null && e instanceof Projectile p) p.setOwner(level.getEntity(r.owner));
        apply(e,r);
        return e;
    }
    public static void apply(Entity e, MunitionRecord r) {
        e.xo=e.getX(); e.yo=e.getY(); e.zo=e.getZ();
        e.xOld=e.getX(); e.yOld=e.getY(); e.zOld=e.getZ();
        e.yRotO=e.getYRot(); e.xRotO=e.getXRot();
        e.setPos(r.state.positionX,r.state.positionY,r.state.positionZ);
        e.setDeltaMovement(r.state.velocityX/20,r.state.velocityY/20,r.state.velocityZ/20);
        double qx=r.state.quaternionX,qy=r.state.quaternionY,qz=r.state.quaternionZ,qw=r.state.quaternionW;
        Vec3 axis=new Vec3(2*(qx*qz+qw*qy),2*(qy*qz-qw*qx),1-2*(qx*qx+qy*qy));
        e.setYRot((float)Math.toDegrees(Math.atan2(axis.x,axis.z)));
        e.setXRot((float)Math.toDegrees(Math.atan2(axis.y,Math.hypot(axis.x,axis.z))));
        e.tickCount=r.initialAge+(int)Math.floor(r.state.elapsedSeconds*20+.00001);
        e.setNoGravity(true);
    }
    public static boolean change(ServerLevel level, MunitionRecord r, boolean virtual) {
        if(r.representation!=null && r.virtual==virtual)return false;
        long generation=r.generation;
        Entity old=r.representation;
        if(old!=null)r.entityData=old.saveWithoutId(new CompoundTag());
        Entity next=prepare(level,r);
        if(r.generation!=generation || r.terminated)return false;
        if(!virtual && !level.addFreshEntity(next))return false;
        if(r.generation!=generation || r.terminated || next.isRemoved()) {
            next.getPersistentData().putBoolean(TRANSFER,true);
            if(!next.isRemoved())next.discard();
            return false;
        }
        r.representation=next; r.virtual=virtual; r.generation++;
        if(old!=null) {
            old.getPersistentData().putBoolean(TRANSFER,true);
            if(!old.isRemoved())old.discard();
        }
        com.yourname.radaraddon.WeaponFlightChunkSupport.forget(level,r.id);
        return true;
    }
}
