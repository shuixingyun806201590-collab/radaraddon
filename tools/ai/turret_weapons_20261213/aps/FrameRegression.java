package com.yourname.radaraddon.bread.hardkill;
import com.yourname.radaraddon.contraption.weapon.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
/** Identical assertion with the current and unmodified baseline BreadApsFrame class. */
public final class FrameRegression {
 public static void main(String[] args){
  ServerLevel level=new ServerLevel();BlockPos local=new BlockPos(2,1,3),anchor=new BlockPos(100,40,100);
  WeaponMount mount=new WeaponMount(level,anchor,local,new Vec3(1000,80,2000));
  Vec3 p=ContraptionWeapons.call(mount,()->BreadApsFrame.worldPoint(level,mount.original(),Vec3.atCenterOf(mount.original())));
  if(p==null||p.distanceToSqr(new Vec3(996.5,81.5,2002.5))>1e-10)throw new AssertionError("captured APS world origin must follow the Create frame; actual="+p);
  System.out.println("FrameRegression PASS: captured APS world origin follows Create frame");
 }
}
