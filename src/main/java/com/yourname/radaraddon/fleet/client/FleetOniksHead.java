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
  shell(shell,-3.65f,-2.1f,-1.5f,7.3f,4.3f,3);
  shell(shell,-1.5f,-2.1f,-3.65f,3,4.3f,7.3f);
  shell(shell,-2.6f,-2.8f,-2.6f,5.2f,.7f,5.2f);
  head.addOrReplaceChild("shell",shell,PartPose.ZERO);
  var corners=CubeListBuilder.create();
  shell(corners,-3.65f,-2.1f,-1.5f,7.3f,4.3f,3);
  shell(corners,-1.5f,-2.1f,-3.65f,3,4.3f,7.3f);
  head.addOrReplaceChild("corner_panels",corners,PartPose.rotation(0,(float)Math.PI/4,0));
  for(int i=0;i<4;i++)head.addOrReplaceChild("nozzle_"+i,CubeListBuilder.create()
   .texOffs(2,2).addBox(3.3f,-.7f,-.65f,1.1f,1.4f,1.3f)
   .texOffs(129,2).addBox(4.4f,-.45f,-.4f,.15f,.9f,.8f)
   .texOffs(2,2).addBox(2.9f,-1.4f,-.9f,.7f,2.8f,1.8f),PartPose.rotation(0,(float)(i*Math.PI/2),0));
 }
}
