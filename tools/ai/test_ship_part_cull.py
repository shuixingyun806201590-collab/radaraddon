"""Real clip/helper code against real JOML; integration boundaries use small client stubs."""
from pathlib import Path
import os,subprocess,tempfile,shutil
ROOT=Path(__file__).resolve().parents[2]
JOML=Path('C:/Users/3k9s/Desktop/mcmc/.minecraft/libraries/org/joml/joml/1.10.5/joml-1.10.5.jar')
STUBS={
'net/minecraft/world/level/block/entity/BlockEntity.java':'package net.minecraft.world.level.block.entity;public class BlockEntity {public Object level;public Object getLevel(){return level;}}',
'net/minecraft/client/Minecraft.java':'package net.minecraft.client;public class Minecraft {static final Minecraft MC=new Minecraft();public Object level=new Object();public static Minecraft getInstance(){return MC;}}',
'com/mojang/blaze3d/vertex/PoseStack.java':'package com.mojang.blaze3d.vertex;public class PoseStack {public org.joml.Matrix4f matrix=new org.joml.Matrix4f();public Pose last(){return new Pose(matrix);}public record Pose(org.joml.Matrix4f pose){}}',
'com/mojang/blaze3d/systems/RenderSystem.java':'package com.mojang.blaze3d.systems;public class RenderSystem {public static org.joml.Matrix4f projection=new org.joml.Matrix4f(),view=new org.joml.Matrix4f();public static org.joml.Matrix4f getProjectionMatrix(){return projection;}public static org.joml.Matrix4f getModelViewMatrix(){return view;}}',
'com/yourname/radaraddon/RadarAddonLog.java':'package com.yourname.radaraddon;public class RadarAddonLog {public static void warn(String s,Throwable t){}}',
'com/yourname/radaraddon/client/ShaderPipelineCompat.java':'package com.yourname.radaraddon.client;public class ShaderPipelineCompat {public static boolean shadow;public static boolean shadowPass(){return shadow;}}',
'com/yourname/radaraddon/client/vsr/ShipRenderHealConfig.java':'package com.yourname.radaraddon.client.vsr;public class ShipRenderHealConfig {public static boolean enabled=true;public static boolean shipPartCullingEnabled(){return enabled;}}',
'com/verr1/controlcraft/content/blocks/jet/JetRudderBlockEntity.java':'package com.verr1.controlcraft.content.blocks.jet;public class JetRudderBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {}',
'com/verr1/controlcraft/content/blocks/flap/CompactFlapBlockEntity.java':'package com.verr1.controlcraft.content.blocks.flap;public class CompactFlapBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {public double width=1,offset;public double clientFlapWidth(){return width;}public double clientRenderOffset(){return offset;}}',
'Probe.java':r"""import org.joml.*;
import com.yourname.radaraddon.client.embeddium.*;
import com.yourname.radaraddon.client.vsr.ShipRenderHealConfig;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import com.verr1.controlcraft.content.blocks.jet.JetRudderBlockEntity;
import com.verr1.controlcraft.content.blocks.flap.CompactFlapBlockEntity;
public class Probe {
 static int checks;static void ck(boolean x,String s){checks++;if(!x)throw new AssertionError(s);}
 public static void main(String[]args){
  Matrix4f projection=new Matrix4f().perspective((float)java.lang.Math.toRadians(70),16f/9,.1f,8192);
  ck(!PartClipBounds.outside(new Matrix4f(projection).translate(0,0,-80),10),"front retained");
  ck(PartClipBounds.outside(new Matrix4f(projection).translate(0,0,80),10),"behind rejected");
  ck(!PartClipBounds.outside(projection,10),"camera inside retained");
  ck(!PartClipBounds.outside(new Matrix4f().m00(Float.NaN),10),"NaN fails open");
  ck(!PartClipBounds.outside(new Matrix4f().m33(Float.POSITIVE_INFINITY),10),"infinite matrix fails open");
  ck(!PartClipBounds.outside(projection,Float.NaN),"invalid bounds fail open");
  java.util.Random random=new java.util.Random(20261203);int rejected=0;
  for(int i=0;i<20000;i++){
   Matrix4f m=new Matrix4f(projection).translate(random.nextFloat()*800-400,random.nextFloat()*400-200,random.nextFloat()*800-400)
    .rotateXYZ(random.nextFloat()*6,random.nextFloat()*6,random.nextFloat()*6).scale(.1f+random.nextFloat()*4);
   float r=.1f+random.nextFloat()*60;boolean ours=PartClipBounds.outside(m,r);
   boolean visible=new FrustumIntersection(m).testAab(-r,-r,-r,1+r,1+r,1+r);
   ck(!ours||!visible,"never reject JOML-visible bound at "+i);if(ours)rejected++;
  }
  ck(rejected>5000,"not disabled");
  var pose=new PoseStack();pose.matrix.translate(0,0,80);RenderSystem.projection.set(projection);
  var jet=new JetRudderBlockEntity();jet.level=Minecraft.getInstance().level;
  ck(ShipPartCull.shouldSkip(jet,pose),"actual helper behind");
  ShaderPipelineCompat.shadow=true;ck(!ShipPartCull.shouldSkip(jet,pose),"shadow retained");ShaderPipelineCompat.shadow=false;
  ShipRenderHealConfig.enabled=false;ck(!ShipPartCull.shouldSkip(jet,pose),"switch retained");ShipRenderHealConfig.enabled=true;
  jet.level=new Object();ck(!ShipPartCull.shouldSkip(jet,pose),"virtual level retained");jet.level=Minecraft.getInstance().level;
  RenderSystem.view.rotationY((float)java.lang.Math.PI);ck(!ShipPartCull.shouldSkip(jet,pose),"current global model view included");RenderSystem.view.identity();
  pose.matrix.identity().translate(0,0,-80);ck(!ShipPartCull.shouldSkip(jet,pose),"front helper retained");
  var flap=new CompactFlapBlockEntity();flap.level=Minecraft.getInstance().level;pose.matrix.identity().translate(200,0,-80);
  ck(ShipPartCull.shouldSkip(flap,pose),"small offscreen flap");flap.width=300;ck(!ShipPartCull.shouldSkip(flap,pose),"wide flap reaches view");
  flap.width=1;flap.offset=300;ck(!ShipPartCull.shouldSkip(flap,pose),"displaced flap retained");
  flap.offset=Double.NaN;ck(!ShipPartCull.shouldSkip(flap,pose),"invalid dynamic bound retained");
  var unknown=new net.minecraft.world.level.block.entity.BlockEntity();unknown.level=jet.level;ck(!ShipPartCull.shouldSkip(unknown,pose),"unknown renderer retained");
  System.out.println("PASS "+checks+" clip/integration checks; random rejected="+rejected);
 }
}"""
}
with tempfile.TemporaryDirectory() as directory:
 t=Path(directory)
 for name,text in STUBS.items():
  p=t/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text,encoding='utf8')
 for name in ['PartClipBounds','ShipPartCull']:
  src=ROOT/'src/main/java/com/yourname/radaraddon/client/embeddium'/(name+'.java');dest=t/'com/yourname/radaraddon/client/embeddium'/(name+'.java');dest.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(src,dest)
 subprocess.run([shutil.which('javac'),'--release','17','-encoding','UTF-8','-cp',str(JOML),'-d',str(t/'out'),*[str(p) for p in t.rglob('*.java')]],check=True)
 subprocess.run([shutil.which('java'),'-cp',str(t/'out')+os.pathsep+str(JOML),'Probe'],check=True)
