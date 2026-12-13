package com.yourname.radaraddon.contraption.weapon;

import java.util.ArrayList;
import com.yourname.radaraddon.ai.ground.ChunkLineLoaded;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;

/** A short interaction ray reads only resident world/ship columns and the admitted structure snapshot. */
final class WeaponSight {
    private WeaponSight() {}
    static boolean clear(WeaponMount mount,ServerPlayer player,BlockPos clickedLocal,Vec3 localHit) {
        if(player==null || !player.isAlive() || player.isSpectator() || player.level()!=mount.level()
                || !(mount.level() instanceof ServerLevel level) || !finite(localHit))return false;
        var contraption=mount.entity().getContraption();
        var clicked=contraption.getBlocks().get(clickedLocal);
        if(clicked==null)return false;
        var shape=clicked.state().getShape(contraption.getContraptionWorld(),clickedLocal);
        Vec3 inCell=localHit.subtract(Vec3.atLowerCornerOf(clickedLocal));
        var nearest=shape.closestPointTo(inCell);
        if(nearest.isEmpty() || nearest.get().distanceToSqr(inCell)>.015625)return false;
        Vec3 eye=player.getEyePosition();
        Object playerShip=VS2ReflectionHelper.getShipManagingPos(level,BlockPos.containing(eye));
        if(playerShip!=null)eye=VsPhysics.pointToWorld(playerShip,eye,false);
        Vec3 hit=mount.localPoint(localHit);
        double reach=player.getAttributeValue(net.minecraftforge.common.ForgeMod.BLOCK_REACH.get());
        if(!finite(eye)||!finite(hit)||!Double.isFinite(reach)||reach<0||eye.distanceToSqr(hit)>(reach+.5)*(reach+.5))return false;
        Vec3 from=mount.worldToBuilt(eye).subtract(Vec3.atLowerCornerOf(contraption.anchor));
        Vec3 to=localHit;
        double hitDistance=from.distanceToSqr(to);
        // Use the complete captured block map, including neighbours with overhanging outlines.
        Boolean blocked=BlockGetter.traverseBlocks(from,to,Boolean.TRUE,(unused,walk)->{
            for(int index=-1;index<Direction.values().length;index++) {
                BlockPos pos=index<0?walk:walk.relative(Direction.values()[index]);
                if(pos.equals(clickedLocal))continue;
                var info=contraption.getBlocks().get(pos);
                if(info==null)continue;
                var clip=info.state().getShape(contraption.getContraptionWorld(),pos).clip(from,to,pos);
                if(clip!=null && from.distanceToSqr(clip.getLocation())+1.0e-6<hitDistance)return Boolean.TRUE;
            }
            return null;
        },unused->Boolean.FALSE);
        if(Boolean.TRUE.equals(blocked))return false;
        Vec3 end=hit.subtract(hit.subtract(eye).normalize().scale(.01));
        if(!ChunkLineLoaded.all(eye.x,eye.z,end.x,end.z,(x,z)->level.getChunkSource().getChunkNow(x,z)!=null))return false;
        var ships=new ArrayList<WorldShipRayTarget>();
        int count=VS2ReflectionHelper.prepareRayShips(level,eye,end);
        for(int i=0;i<count;i++) {
            Object ship=VS2ReflectionHelper.rayShip(i);
            if(ship==null)continue;
            var bounds=VS2ReflectionHelper.getShipAABB(ship);
            if(bounds==null)bounds=VS2ReflectionHelper.rayBox(i);
            ships.add(new WorldShipRayTarget(ship,VS2ReflectionHelper.getShipId(ship),bounds));
        }
        // Include the mother ship: a hull plate must not be usable as a window into a weapon GUI.
        var check=WorldShipRayClip.clipMunition(level,eye,end,0L,ships);
        return check.complete() && check.hit().miss();
    }
    private static boolean finite(Vec3 point) {
        return point!=null && Double.isFinite(point.x)&&Double.isFinite(point.y)&&Double.isFinite(point.z);
    }
}

