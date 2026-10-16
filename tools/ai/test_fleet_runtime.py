"""Model swatches + production hinge/footprint rules. Does not replace Minecraft/CBC/VS tests."""
from pathlib import Path
import json, re, tempfile, subprocess, shutil
from PIL import Image

ROOT=Path(__file__).resolve().parents[2]
JAVA=ROOT/'src/main/java/com/yourname/radaraddon/fleet'
RES=ROOT/'src/main/resources/assets/radaraddon'
cubes=0
old_missing=0
for model in (JAVA/'client/model').glob('*.java'):
    text=model.read_text(encoding='utf-8')
    # Per-face exports are verified against original geometry/UV in test_fleet_catalog.
    if model.name in __import__('install_naval_assets').SETS_CLASSES | {c+'.java' for _,c,_ in __import__('install_fleet_catalog').MODELS.values()}: continue
    visual=re.search(r'"fleet/(\w+)"',text)[1]
    image=Image.open(RES/f'textures/fleet/{visual}.png').convert('RGBA')
    paths={'root':''}
    expected={}
    pattern=r'(?:(?:PartDefinition)\s+(\w+)\s*=\s*)?(\w+)\.addOrReplaceChild\("([^"]+)",\s*CubeListBuilder.create\(\)(.*?),\s*PartPose\.(.*?)\);'
    for m in re.finditer(pattern,text,re.S):
        var,parent,name,content,_=m.groups()
        path=paths[parent]+'/'+name
        if var:paths[var]=path
        values=[]
        for box in re.finditer(r'\.texOffs\((\d+),\s*(\d+)\)\.addBox\(([-\d.F, ]+),\s*(?:new CubeDeformation|PartPose)',content):
            u,v=map(int,box.group(1,2))
            dims=[float(x.strip().removesuffix('F')) for x in box[3].split(',')][3:6]
            dx,dy,dz=dims
            # Sample all six legacy box-UV faces, including near-edge texels.
            f=[u,u+dz,u+dz+dx,u+dz+dx+dx,u+dz+dx+dz,u+2*(dx+dz)]
            faces=[(f[1],v,f[2],v+dz),(f[2],v,f[3],v+dz),(f[0],v+dz,f[1],v+dz+dy),(f[1],v+dz,f[2],v+dz+dy),(f[2],v+dz,f[4],v+dz+dy),(f[4],v+dz,f[5],v+dz+dy)]
            for left,top,right,bottom in faces:
                for a in [.001,.25,.5,.75,.999]:
                    for b in [.001,.25,.5,.75,.999]:
                        sx=int(left+(right-left)*a);sy=int(top+(bottom-top)*b)
                        if sx>=image.width or sy>=image.height or image.getpixel((sx,sy))[3]!=255:old_missing+=1
            assert image.getpixel((u,v))[3]==255,(visual,path,u,v)
            values.append([u,v]);cubes+=1
        if values:expected[path]=values
    assert sum(map(len,expected.values()))==text.count('.addBox('),visual
assert old_missing==0,old_missing
print(f'PASS {cubes} cubes: all six original UV faces have opaque sampled texels; UV-overrun hypothesis rejected')

JOML=next(Path('C:/Users/3k9s/.gradle/caches/modules-2/files-2.1/org.joml/joml/1.10.5').rglob('joml-1.10.5.jar'))
STUBS={
 'net/minecraft/core/Direction.java':'package net.minecraft.core; public enum Direction {NORTH,SOUTH,EAST,WEST,UP,DOWN}',
 'net/minecraft/core/BlockPos.java':'package net.minecraft.core; public record BlockPos(int x,int y,int z) {public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}}',
 'com/yourname/radaraddon/fleet/FleetLauncherKind.java':'package com.yourname.radaraddon.fleet; public enum FleetLauncherKind {VLS,ONIKS_TUBE,ONIKS_TWIN,SPIKE_BOX,SPIKE_TWIN,TERMIT_RACK,TERMIT_BOX,HARPOON_RACK,ESSM_CELL,ESSM_VLS,SM6_CELL,SM6_VLS,SM6_TUBE,MK62_RACK,KH38MT_RACK,LD10_RACK,KH58_RACK,KH31P_RACK,AIM54_RACK,AIM260_RACK,R37M_RACK;public final int cells=name().endsWith("_VLS")?8:1; public boolean mk41(){return this==ESSM_CELL||this==ESSM_VLS||this==SM6_CELL||this==SM6_VLS;}}',
}
PROBE='''
import com.yourname.radaraddon.fleet.*;
import com.yourname.radaraddon.fleet.client.FleetHingePose;
import net.minecraft.core.*;
import org.joml.*;
import java.util.*;
public class FleetRuntimeProbe {
 static int checks;
 static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
 public static void main(String[] args){
  for(FleetLauncherKind kind:FleetLauncherKind.values()){
   var bounds=FleetFootprint.of(kind);
   int volume=(bounds.maxX()-bounds.minX()+1)*(bounds.maxY()-bounds.minY()+1)*(bounds.maxZ()-bounds.minZ()+1);
   for(Direction d:new Direction[]{Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST}){
    var cells=bounds.cells(d);check(cells.size()==volume);check(new HashSet<>(cells).size()==volume);check(cells.contains(new BlockPos(0,0,0)));
    for(var p:cells){var inverse=d==Direction.EAST?Direction.WEST:d==Direction.WEST?Direction.EAST:d;check(FleetFootprint.rotate(FleetFootprint.rotate(p,inverse),d).equals(p));}
    if(kind==FleetLauncherKind.VLS){check(volume==80);check(cells.stream().filter(p->p.y()==0).count()==8);check(cells.stream().allMatch(p->p.y()>=-9&&p.y()<=0));}
   }
  }
  // Main/tail wing hinge and Spike front-cap hinge stay attached throughout the animation.
  for(Vector3f h:new Vector3f[]{new Vector3f(3.35f,0,0),new Vector3f(0,-26.8f,-4.27f)}){
   for(int degree=0;degree<=110;degree++){
    var q=h.x==0?new Quaternionf().rotationX((float)java.lang.Math.toRadians(degree)):new Quaternionf().rotationY((float)java.lang.Math.toRadians(degree));
    var a=FleetHingePose.around(q,h);var baked=new Quaternionf().rotationZYX(a.zRot(),a.yRot(),a.xRot());
    var transformed=new Vector3f(h).rotate(baked).add(a.x(),a.y(),a.z());if(transformed.distance(h)>=.0001f)throw new AssertionError("hinge "+h+" angle="+degree+" error="+transformed.distance(h)+" pose="+a);check(true);
    var tip=new Vector3f(h).add(4,8,2);var rotated=new Vector3f(tip).rotate(baked).add(a.x(),a.y(),a.z());
    check(java.lang.Math.abs(rotated.distance(h)-tip.distance(h))<.0001f);
   }
  }
  System.out.println("PASS production footprint and hinge: "+checks+" checks");
 }
}
'''
with tempfile.TemporaryDirectory(prefix='fleet-runtime-') as temp:
    t=Path(temp)
    for name,code in STUBS.items():
        f=t/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(code)
    probe=t/'FleetRuntimeProbe.java';probe.write_text(PROBE)
    files=[str(t/n) for n in STUBS]+[str(JAVA/'FleetFootprint.java'),str(JAVA/'client/FleetHingePose.java'),str(probe)]
    subprocess.run([shutil.which('javac'),'-encoding','UTF-8','-cp',str(JOML),'-d',temp,*files],check=True)
    subprocess.run([shutil.which('java'),'-cp',temp+';'+str(JOML),'FleetRuntimeProbe'],check=True)
assert not (ROOT/'src/main/resources/data/radaraddon/recipes/rgm84_rack.json').exists()
loot=json.loads((ROOT/'src/main/resources/data/radaraddon/loot_tables/blocks/rgm84_rack.json').read_text())
assert loot['pools'][0]['entries'][0]['name']=='radaraddon:rack'
print('PASS universal Harpoon rack compatibility/loot; NOT_RUN Minecraft frames, physics, CBC assembly, save and network')
