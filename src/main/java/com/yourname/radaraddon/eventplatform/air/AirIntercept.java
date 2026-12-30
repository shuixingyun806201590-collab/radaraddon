package com.yourname.radaraddon.eventplatform.air;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.MissileChaseChunkSupport;
import com.yourname.radaraddon.aps.CiwsVsTargeting;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.destruction.WeaponDestructionService;
import com.yourname.radaraddon.testflight.craft.CraftSessions;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** An event round cannot retarget or deliver an area blast into a friendly runway. */
final class AirIntercept {
    final AirTarget target;
    private Vec3 pos, direction;
    private int age;

    AirIntercept(AirTarget target,Vec3 origin,Vec3 direction) {
        this.target=target;
        this.pos=origin;
        this.direction=direction;
    }

    boolean advance(ServerLevel level, AirNode node) {
        if (++age>320) return false;
        Vec3 aim=target.point(level,node);
        if (aim==null) return false;
        Vec3 delta=aim.subtract(pos);
        if (age>2) direction=direction.lerp(delta.normalize(),age<8?.3:.65).normalize();
        double step=Math.min(CombatRangeConfig.VLS_SAM_MAX_BPT,1+age*.42);
        Vec3 next=pos.add(direction.scale(step));
        WorldShipRayHit hit=age<=2?null:WorldShipRayClip.clip(level,pos,next,0);
        boolean collision=hit!=null && !hit.miss();
        if (collision && (target.ship()==0 || hit.shipId()!=target.ship())) return false;
        if (collision || age>2 && delta.lengthSqr()<=step*step) {
            Vec3 point=collision?hit.location():aim;
            if (target.ship()!=0) {
                var impact=collision?hit:WorldShipRayClip.clipShip(level,target.ship(),pos,aim.add(direction.scale(12)));
                if (impact!=null && !impact.miss() && impact.shipId()==target.ship() && impact.blockPos()!=null) {
                    BlockPos cell=impact.blockPos();
                    WeaponDestructionService.damageCell(level,cell,170,false);
                    for (var d:Direction.values()) {
                        BlockPos neighbor=cell.relative(d);
                        Object adjacent=VsPhysics.shipAt(level,neighbor);
                        if (adjacent!=null && VsPhysics.shipId(adjacent)==target.ship())
                            WeaponDestructionService.damageCell(level,neighbor,75,false);
                    }
                } else CiwsVsTargeting.applyHit(level,pos,aim,target.ship(),true);
                CraftSessions.missileDamage(level,target.ship());
            } else {
                var contact=target.contact(level,node);
                if (contact==null) return false;
                if (contact instanceof ServerPlayer person) person.hurt(level.damageSources().generic(),16);
                else {
                    ActiveMissileIndex.remove(level,contact.getUUID());
                    MissileChaseChunkSupport.notifyDestroyed(level,contact.getId());
                    contact.discard();
                }
            }
            level.sendParticles(ParticleTypes.EXPLOSION,point.x,point.y,point.z,2,.3,.3,.3,0);
            level.playSound(null,point.x,point.y,point.z,SoundEvents.GENERIC_EXPLODE,SoundSource.BLOCKS,2,.91f);
            return false;
        }
        for (var observer:level.players()) {
            if (VsPhysics.viewerPosition(observer).distanceToSqr(pos)>320*320) continue;
            level.sendParticles(observer,ParticleTypes.FLAME,true,pos.x,pos.y,pos.z,1,.06,.06,.06,.015);
            level.sendParticles(observer,ParticleTypes.CLOUD,true,pos.x,pos.y,pos.z,2,.24,.24,.24,.008);
        }
        pos=next;
        return true;
    }
}
