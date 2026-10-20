package com.yourname.radaraddon.fleet.client;

import net.minecraft.client.model.geom.ModelPart;

/** One orientation for inventory, suspended ammunition and flight. Suspension lugs stay dorsal. */
public final class FleetSuspensionPose {
 private static final float QUARTER=(float)Math.PI/4;
 private FleetSuspensionPose(){}
 public static void apply(FleetVisual visual,ModelPart root){
  switch(visual){
   case KH31P,KH58,LD10,AIM54,AIM260,R37M -> {
    root.yRot+=QUARTER;
    if(root.hasChild("mounts"))root.getChild("mounts").yRot-=QUARTER;
   }
   case HARPOON -> {rotate(root,"main_wings");rotate(root,"tail_fins");}
   case KH38MT -> {for(int i=1;i<=4;i++){rotate(root,"wing_"+i);rotate(root,"tail_"+i);}}
   default -> {}
  }
 }
 private static void rotate(ModelPart root,String name){if(root.hasChild(name))root.getChild(name).yRot+=QUARTER;}
}

