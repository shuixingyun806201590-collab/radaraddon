"""Kh-38 mount transform and asset contracts. Does not replace Minecraft flight/VS validation."""
from pathlib import Path
import json, math, re, subprocess, tempfile, shutil
import numpy as np
from PIL import Image
import fleet_art_geometry as geometry
ROOT=Path(__file__).resolve().parents[2]
SRC=ROOT/'src/main/java/com/yourname/radaraddon'
ART=ROOT/'docs/ai/assets/kh38mt'
RES=ROOT/'src/main/resources/assets/radaraddon'
boxes=json.loads((ART/'geometry.json').read_text())
points=np.concatenate([geometry.world_points(b) for b in boxes])
assert np.allclose((points.max(0)-points.min(0))/16,[1.14,4.2,1.14])
im=Image.open(RES/'textures/fleet/kh38mt.png').convert('RGBA')
java=(SRC/'fleet/client/model/ModelKh38mt.java').read_text()
exported=re.findall(r'\.texOffs\((\d+), (\d+)\)\.addBox\(([-0-9.F, ]+)',java)
assert len(exported)==len(boxes)==307
# Exporter batches rotations within groups. Recreate order, then compare every six float coordinate and UV pair.
batches={}
for b in boxes:batches.setdefault((b['group'],b['rotation']),[]).append(b)
for b,(u,v,vals) in zip([b for group in batches.values() for b in group],exported):
    x,y,z=b['lo'];xx,yy,zz=b['hi']
    values=[float(f.strip().removesuffix('F')) for f in vals.rstrip(', ').split(',')]
    assert np.allclose(values,[x,-yy,z,xx-x,yy-y,zz-z],atol=1e-6)
    assert [int(u),int(v)]==b['uv_offset']
    assert min(values[3:])>0
    for u0,v0,u1,v1 in b['faces'].values():
        for a in [.001,.25,.5,.75,.999]:
            for t in [.001,.25,.5,.75,.999]:
                assert im.getpixel((int(u0+(u1-u0)*a),int(v0+(v1-v0)*t)))[3]==255
assert len(json.loads((ART/'kh38mt.bbmodel').read_text())['elements'])==307
assert not any('fastener' in b['name'] for b in boxes)
assert len([b for b in boxes if b['name'].startswith('guidance_index_')])==4
for b in boxes:
    if b['material']=='shell':
        for u0,v0,u1,v1 in b['faces'].values():
            for u in range(math.ceil(u0),math.ceil(u1)):
                for v in range(math.ceil(v0),math.ceil(v1)):
                    assert im.getpixel((u,v))==(211,218,216,255),'shell contains stray dot mark'

print('PASS 307 Kh38 cubes: Java/BBModel geometry, 4.2 x 1.14 x 1.14 envelope, positive volume, opaque six-face UV')

# Real mounted/launch geometry. FACING rotation checked against each arrow spawn direction and actual model tip.
JOML=next(Path('C:/Users/3k9s/.gradle/caches/modules-2/files-2.1/org.joml/joml/1.10.5').rglob('joml-1.10.5.jar'))
from test_fleet_flight import STUBS
files={
 'net/minecraft/core/BlockPos.java':'package net.minecraft.core;public record BlockPos(int x,int y,int z){public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}}',
 'net/minecraft/core/Direction.java':'package net.minecraft.core;public enum Direction{NORTH(0,0,-1),SOUTH(0,0,1),EAST(1,0,0),WEST(-1,0,0),UP(0,1,0),DOWN(0,-1,0);int x,y,z;Direction(int x,int y,int z){this.x=x;this.y=y;this.z=z;}public int getStepX(){return x;}public int getStepY(){return y;}public int getStepZ(){return z;}}',
 'net/minecraft/world/phys/Vec3.java':STUBS['net/minecraft/world/phys/Vec3.java'],
 'com/yourname/radaraddon/fleet/FleetLauncherKind.java':'package com.yourname.radaraddon.fleet;public enum FleetLauncherKind{HARPOON_RACK,SPIKE_BOX,SPIKE_TWIN,ONIKS_TUBE,ONIKS_TWIN,VLS,TERMIT_RACK,TERMIT_BOX,ESSM_CELL,ESSM_VLS,SM6_CELL,SM6_VLS,SM6_TUBE,MK62_RACK,KH38MT_RACK;public final Round round=new Round();public static class Round{public boolean newRackRound(){return false;}public double halfLength(){return 0;}}}',
 'Kh38MountProbe.java':'''import com.yourname.radaraddon.fleet.*;import net.minecraft.core.*;import net.minecraft.world.phys.*;import org.joml.Vector3d;
public class Kh38MountProbe {
 public static void main(String[] args){int checks=0;
  var rack=new BlockPos(23,67,-19);
  Vector3d nose=new Vector3d(0,-Kh38Mount.HALF_LENGTH,0).rotateZ(Math.toRadians(Kh38Mount.MODEL_Z_ROTATION)).rotateX(-Math.PI/2);
  Vector3d lug=new Vector3d(0,0,3d/16).rotateZ(Math.toRadians(Kh38Mount.MODEL_Z_ROTATION)).rotateX(-Math.PI/2);
  if(lug.y<=0)throw new AssertionError("mounting lug faces away from rack");checks++;
  var off=FleetLaunchGeometry.offset(FleetLauncherKind.KH38MT_RACK,0);
  if(Math.abs(nose.z-off.z)>1e-8||Math.abs(off.y+.5-Kh38Mount.CENTER_Y)>1e-8)throw new AssertionError("mesh nose and muzzle disagree");checks++;
  for(var f:new Direction[]{Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST}){
   var muzzle=FleetLaunchGeometry.rotate(off,f);var camera=Kh38Mount.seekerOrigin(rack,f);
   var actual=new Vec3(rack.x()+.5+muzzle.x,rack.y()+.5+muzzle.y,rack.z()+.5+muzzle.z);
   if(Math.abs(camera.distanceTo(actual)-.03)>1e-8)throw new AssertionError("camera not just ahead of actual nose "+f);checks++;
   if(Math.abs(muzzle.x-f.getStepX()*Kh38Mount.HALF_LENGTH)>1e-8||Math.abs(muzzle.z-f.getStepZ()*Kh38Mount.HALF_LENGTH)>1e-8)throw new AssertionError("wrong facing "+f);checks++;
  }
  System.out.println("PASS "+checks+" actual mount geometry checks: four facings, muzzle/seeker/model alignment, dorsal attachment");
 }
}'''
}
with tempfile.TemporaryDirectory(prefix='kh38-mount-') as td:
    t=Path(td)
    for name,body in files.items():
        p=t/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body)
    subprocess.run([shutil.which('javac'),'-encoding','UTF-8','-cp',str(JOML),'-d',td,*map(str,t.rglob('*.java')),str(SRC/'fleet/Kh38Mount.java'),str(SRC/'fleet/FleetLaunchGeometry.java')],check=True)
    subprocess.run([shutil.which('java'),'-cp',td+';'+str(JOML),'Kh38MountProbe'],check=True)
for lang in ['zh_cn','en_us']:
    names=json.loads((RES/f'lang/{lang}.json').read_text(encoding='utf-8'))
    for k in ['item.radaraddon.kh38mt','block.radaraddon.kh38mt_rack','entity.radaraddon.kh38mt_missile','fleet.radaraddon.kh38mt_help']:assert names[k]
for k in ['kh38mt','kh38mt_rack']:assert json.loads((RES/f'models/item/{k}.json').read_text())['parent']=='builtin/entity'
loot=json.loads((ROOT/'src/main/resources/data/radaraddon/loot_tables/blocks/kh38mt_rack.json').read_text())
assert loot['pools'][0]['entries'][0]['name']=='radaraddon:rack'
assert loot['pools'][1]['entries'][0]['name']=='radaraddon:kh38mt'
assert not (ROOT/'src/main/resources/data/radaraddon/recipes/kh38mt_rack.json').exists()
# Wiring assertions are source evidence, distinct from executable rules above.
scan=(SRC/'LaserPodRackScan.java').read_text(encoding='utf-8')
assert 'KIND_KH38MT = 46' in scan and 'if (kind == KIND_KH38MT) return mode == com.yourname.radaraddon.eo.WeaponSeekerMode.INFRARED;' in scan
be=(SRC/'fleet/FleetLauncherBlockEntity.java').read_text(encoding='utf-8')
assert be.index('!OpticalWeaponService.canLaunchInfrared')<be.index('AbstractArrow arrow=FleetLaunch.create')
assert 'kind().round!=FleetRound.KH38MT&&!OpticalWeaponService.owns' in be
assert be.index('if(!FleetLaunch.spawn')<be.index('mask=FleetMagazine.commit')
launch=(SRC/'fleet/FleetLaunch.java').read_text(encoding='utf-8')
assert launch.index('OpticalWeaponService.canLaunchInfrared')<launch.index('long ship=')<launch.index('if(!l.addFreshEntity(arrow))')
print('PASS source/resource wiring: fixed IR kind, no radar intent copy, gate before consume, universal pylon/loot')
print('NOT_RUN Minecraft rendering, CBC/VS live launch, actual optical acquisition and target hit rate')
