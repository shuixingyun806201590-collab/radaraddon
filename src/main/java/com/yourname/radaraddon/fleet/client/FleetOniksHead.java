package com.yourname.radaraddon.fleet.client;

import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;

/** Art approximation from supplied launch frames; uses verified opaque swatches in both atlases. */
public final class FleetOniksHead {
 private FleetOniksHead(){}
 private static CubeListBuilder shell(CubeListBuilder b,float x,float y,float z,float w,float h,float d){
  // Small joined panels keep every cube UV inside the same opaque 12x9 swatch.
  int nx=(int)Math.ceil(w/2.6f),nz=(int)Math.ceil(d/2.6f);
  for(int i=0;i<nx;i++)for(int j=0;j<nz;j++)b.texOffs(2,2).addBox(x+i*w/nx,y,z+j*d/nz,w/nx,h,d/nz);
  return b;
 }
 public static void add(PartDefinition root){
  var head=root.addOrReplaceChild("launch_head",CubeListBuilder.create(),PartPose.offset(0,-41.5f,0));
  var shell=CubeListBuilder.create();
  // Stay within the 3S14 octagonal bore; the former projecting ports cut through its collar.
  shell(shell,-3.45f,-2.1f,-1.4f,6.9f,4.3f,2.8f);
  shell(shell,-1.4f,-2.1f,-3.45f,2.8f,4.3f,6.9f);
  shell(shell,-2.6f,-2.8f,-2.6f,5.2f,.7f,5.2f);
  head.addOrReplaceChild("shell",shell,PartPose.ZERO);
  var corners=CubeListBuilder.create();
  shell(corners,-3.45f,-2.1f,-1.4f,6.9f,4.3f,2.8f);
  shell(corners,-1.4f,-2.1f,-3.45f,2.8f,4.3f,6.9f);
  head.addOrReplaceChild("corner_panels",corners,PartPose.rotation(0,(float)Math.PI/4,0));
  for(int i=0;i<4;i++)head.addOrReplaceChild("nozzle_"+i,CubeListBuilder.create()
   .texOffs(2,2).addBox(3.2f,-.7f,-.65f,.45f,1.4f,1.3f)
   .texOffs(129,2).addBox(3.65f,-.45f,-.4f,.12f,.9f,.8f)
   .texOffs(2,2).addBox(2.9f,-1.4f,-.9f,.55f,2.8f,1.8f),PartPose.rotation(0,(float)(i*Math.PI/2),0));
 }
}
