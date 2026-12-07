"""Exact Gecko quad attribute equivalence and bounded post-stall flight lease recovery."""
from pathlib import Path
import os, shutil, subprocess, tempfile
ROOT=Path(__file__).resolve().parents[2]
JAVA=ROOT/'src/main/java/com/yourname/radaraddon'
JOML=Path(os.environ.get('JOML_JAR','C:/Users/3k9s/Desktop/mcmc/.minecraft/libraries/org/joml/joml/1.10.5/joml-1.10.5.jar'))
GECKO=ROOT/'libs/geckolib-forge-1.20.1-4.7.jar'
FILES={
'net/minecraft/core/Direction.java':'package net.minecraft.core; public enum Direction { NORTH }',
'com/mojang/blaze3d/vertex/VertexConsumer.java':'''package com.mojang.blaze3d.vertex;
public interface VertexConsumer { void vertex(float x,float y,float z,float r,float g,float b,float a,float u,float v,int overlay,int light,float nx,float ny,float nz); }''',
'Checks.java':'''import org.joml.*;import software.bernie.geckolib.cache.object.*;
import com.yourname.radaraddon.client.GearVertexWriter;
import com.yourname.radaraddon.testflight.craft.CraftActivityDeadline;
public class Checks {
 static int checks,at;static float[][] expected=new float[4][12];static int light,overlay;
 static void check(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
 static final com.mojang.blaze3d.vertex.VertexConsumer capture=(x,y,z,r,g,b,a,u,v,o,l,nx,ny,nz)->{
  float[] got={x,y,z,r,g,b,a,u,v,nx,ny,nz};float[] want=expected[at++];
  for(int i=0;i<got.length;i++)check(Float.floatToIntBits(got[i])==Float.floatToIntBits(want[i]),"vertex attribute "+i);
  check(o==overlay&&l==light,"overlay/light order");
 };
 public static void main(String[] args){
  var rand=new java.util.Random(742011);var writer=new GearVertexWriter();
  for(int n=0;n<10000;n++){
   var pose=new Matrix4f().translate(rand.nextFloat()*100,rand.nextFloat()*100,rand.nextFloat()*100)
     .rotateXYZ(rand.nextFloat()*6,rand.nextFloat()*6,rand.nextFloat()*6).scale(rand.nextFloat()*4-2,rand.nextFloat()*4-2,rand.nextFloat()*4-2);
   var normal=new Vector3f(rand.nextFloat(),rand.nextFloat(),rand.nextFloat()).normalize();
   GeoVertex[] vertices=new GeoVertex[4];float r=rand.nextFloat(),g=rand.nextFloat(),b=rand.nextFloat(),a=rand.nextFloat();
   light=rand.nextInt();overlay=rand.nextInt();
   for(int i=0;i<4;i++){
    var p=new Vector3f(rand.nextFloat(),rand.nextFloat(),rand.nextFloat());float u=rand.nextFloat(),v=rand.nextFloat();vertices[i]=new GeoVertex(p,u,v);
    var q=pose.transform(new Vector4f(p.x(),p.y(),p.z(),1));
    expected[i]=new float[]{q.x(),q.y(),q.z(),r,g,b,a,u,v,normal.x(),normal.y(),normal.z()};
   }
   at=0;writer.write(new GeoQuad(vertices,normal,net.minecraft.core.Direction.NORTH),pose,normal,capture,light,overlay,r,g,b,a);
   check(at==4,"quad vertex count");
  }
  long ms=1000000L;var normal=new CraftActivityDeadline(0);
  for(long t=0;t<=2000;t+=50)check(!normal.expired(t*ms,0,2000*ms),"normal timeout boundary");
  check(normal.expired(2050*ms,0,2000*ms),"real missing input still expires");
  var paused=new CraftActivityDeadline(0);paused.expired(50*ms,0,2000*ms);
  check(!paused.expired(3000*ms,0,2000*ms),"one recovery window after server stall");
  check(!paused.expired(3450*ms,0,2000*ms),"catch-up window remains bounded");
  check(paused.expired(3500*ms,0,2000*ms),"no input after recovery expires");
  check(paused.expired(9000*ms,0,2000*ms),"repeated stalls cannot perpetually renew missing input");
  check(!paused.expired(9050*ms,9050*ms,2000*ms),"actual fresh input resumes normally");
  check(!paused.expired(12500*ms,9050*ms,2000*ms),"fresh input permits a later independent recovery");
  check(paused.expired(13000*ms,9050*ms,2000*ms),"second independent recovery also bounded");
  System.out.println("PASS "+checks+" assertions; 40000 vertices bit-identical to Gecko 4.7 transform; no live game claim");
 }
}'''
}
with tempfile.TemporaryDirectory(prefix='flight-render-') as tmp:
    work=Path(tmp)
    for name,body in FILES.items():
        p=work/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf-8')
    cp=os.pathsep.join(map(str,[work/'out',JOML,GECKO]))
    sources=[JAVA/'client/GearVertexWriter.java',JAVA/'testflight/craft/CraftActivityDeadline.java',*work.rglob('*.java')]
    subprocess.run([shutil.which('javac'),'--release','17','-encoding','UTF-8','-cp',cp,'-d',str(work/'out'),*map(str,sources)],check=True)
    subprocess.run([shutil.which('java'),'-cp',cp,'Checks'],check=True)
