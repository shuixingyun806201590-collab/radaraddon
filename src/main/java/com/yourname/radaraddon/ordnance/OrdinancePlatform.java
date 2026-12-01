package com.yourname.radaraddon.ordnance;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.verr1.taov.mixinduck.ICannonAccess;
import com.yourname.radaraddon.ai.ground.gun.GroundMountServo;
import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Native CBC/TEL discovery and servo bridge. It never fires a whole TEL tree. */
public final class OrdinancePlatform {
    private OrdinancePlatform() {}
    public static List<AbstractContraptionEntity> sources(BlockEntity be) {
        if(be==null || be.isRemoved() || !VsPhysics.isLiveLevel(be.getLevel())) return List.of();
        AbstractContraptionEntity root=be instanceof OrdinanceTelBlockEntity tel?tel.moved():CannonScopeAim.contraptionOf(be);
        if(root==null || root.isRemoved() || root.level()!=be.getLevel()) return List.of();
        var out=new LinkedHashSet<AbstractContraptionEntity>();out.add(root);out.addAll(OrdinanceTelNestOps.tree(root));
        out.removeIf(e->e.isRemoved() || e.level()!=be.getLevel() || e.getContraption()==null);
        return List.copyOf(out);
    }
    public static boolean hasMissile(BlockEntity be) {
        return sources(be).stream().anyMatch(e->e.getContraption().getBlocks().values().stream()
            .anyMatch(info->OrdinanceKind.of(info.state())==OrdinanceKind.MOTOR));
    }
    public static boolean missileOnly(BlockEntity be) {
        var sources=sources(be);
        return hasMissile(be) && sources.stream().noneMatch(e->e.getContraption() instanceof rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption
            || e.getContraption() instanceof rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption);
    }
    public static boolean handHeld(BlockEntity be) {
        return sources(be).stream().anyMatch(OrdinanceTelGunner::hasGunner);
    }
    /** Legacy redstone/FCR entry points yield for the entire native controller owning this source. */
    public static boolean crewOwned(AbstractContraptionEntity source) {
        if(source==null || !(source.level() instanceof net.minecraft.server.level.ServerLevel level)) return false;
        if(source instanceof rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity p
            && com.yourname.radaraddon.crew.CrewGun.crewOwnsMount(level,com.yourname.radaraddon.cannon.CannonScopeInteract.mountFromPoce(p))) return true;
        var root=OrdinanceTelNestOps.rootOf(source);var tel=root==null?null:OrdinanceTelNestOps.primaryOf(root);
        return tel!=null && com.yourname.radaraddon.crew.CrewGun.crewOwnsMount(level,tel.getBlockPos());
    }
    public static boolean aim(BlockEntity be,Object ship,Vec3 direction,Vec3 actual) {
        if(!(be instanceof ICannonAccess access) || !access.taov$isAssembled()) return false;
        var local=VsPhysics.directionToLocal(ship,direction,false);
        var axis=actual==null?null:VsPhysics.directionToLocal(ship,actual,false);
        if(local==null || axis==null || local.lengthSqr()<1.0e-8 || axis.lengthSqr()<1.0e-8) return false;
        // The TEL rest pose may have been baked from a different tube. Correct using this selected tube's actual axis.
        float yaw=access.taov$getYaw()+net.minecraft.util.Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(-local.x,local.z)-Math.atan2(-axis.x,axis.z)));
        float pitch=access.taov$getPitch()+(float)Math.toDegrees(Math.atan2(local.y,Math.hypot(local.x,local.z))-Math.atan2(axis.y,Math.hypot(axis.x,axis.z)));
        if(be instanceof OrdinanceTelBlockEntity tel) { tel.taov$setYaw(yaw);tel.taov$setPitch(pitch);return true; }
        var servo=new GroundMountServo();servo.command(yaw,pitch);
        var facing=access.taov$getInitialDirection();if(facing==null) return false;
        var omega=VsPhysics.angularVelocity(ship);
        var rates=servo.step(access.taov$getYaw(),access.taov$getPitch(),Math.toDegrees(omega.y),GroundMountServo.pitchFlip(facing.getStepX(),facing.getStepY(),facing.getStepZ()));
        if(access.taov$getYawInterface()!=null) access.taov$getYawInterface().setSpeed((float)rates[0]);
        if(access.taov$getPitchInterface()!=null) access.taov$getPitchInterface().setSpeed((float)rates[1]);
        return true;
    }
    public static void stop(BlockEntity be) {
        if(!(be instanceof ICannonAccess access)) return;
        if(be instanceof OrdinanceTelBlockEntity tel) {
            tel.taov$setYaw(tel.taov$getYaw());tel.taov$setPitch(tel.taov$getPitch());
        } else {
            if(access.taov$getYawInterface()!=null) access.taov$getYawInterface().setSpeed(0);
            if(access.taov$getPitchInterface()!=null) access.taov$getPitchInterface().setSpeed(0);
        }
    }
}
