"""Exercise real FrontActions + city dispatch in the city tests' isolated Java sandbox."""
from pathlib import Path
import sys, subprocess, tempfile

here = Path(__file__).resolve().parent
sys.path.insert(0, str(here.parent))
from test_city_flak_aim import REAL, STUBS, J, javac

def change(file, *pairs):
    key, = [k for k in STUBS if k.endswith('/' + file + '.java')]
    for old, new in pairs:
        assert old in STUBS[key], (key, old)
        STUBS[key] = STUBS[key].replace(old, new, 1)

change('Vec3', ('public class Vec3 {', '''public class Vec3 {
  public static Vec3 atCenterOf(net.minecraft.core.BlockPos p){return new Vec3(p.getX()+.5,p.getY()+.5,p.getZ()+.5);}
  public Vec3 lerp(Vec3 other,double f){return add(other.subtract(this).scale(f));}'''))
change('BlockPos', ('public class BlockPos {', 'public class BlockPos { public BlockPos above(){return new BlockPos(x,y+1,z);}'))
change('ServerPlayer', ('public class ServerPlayer {', '''public class ServerPlayer {
  public boolean exempt,dead; public long ship;
  public boolean isAlive(){return !dead;}
  public float getBbHeight(){return 1.8f;}
  public net.minecraft.world.phys.Vec3 position(){return new net.minecraft.world.phys.Vec3(24,69,0);}
  public net.minecraft.world.phys.Vec3 getDeltaMovement(){return net.minecraft.world.phys.Vec3.ZERO;}'''))
change('ServerLevel', ('public class ServerLevel {', '''public class ServerLevel {
  public ServerLevel getBlockState(net.minecraft.core.BlockPos p){return this;}
  public boolean open=true; public boolean isAir(){return open;}'''))
change('CampaignSavedData', ('public class CampaignSavedData {', '''public class CampaignSavedData {
  public CampaignSavedData config=this; public double get(String k){return 300;}'''))
change('CampaignIntel', ('return false;', 'return p.exempt;'), ('return 7;', 'return p.ship;'))
change('CampaignCiws', ('public class CampaignCiws {', '''public class CampaignCiws {
  static final double RANGE=300;
  static CiwsVsTargeting.Aim hull;
  static CiwsVsTargeting.Aim pickGround(net.minecraft.server.level.ServerLevel l, net.minecraft.world.phys.Vec3 m,
          long keep,double r,java.util.function.LongPredicate test) {
    return hull!=null && test.test(hull.shipId()) ? hull:null;
  }'''))
change('WorldShipRayHit', ('public boolean miss()', 'public long shipId(){return 0;} public boolean miss()'))
change('WorldShipRayClip', ('public final class WorldShipRayClip {','''public final class WorldShipRayClip {
  public static WorldShipRayHit clip(net.minecraft.server.level.ServerLevel l, Vec3 a, Vec3 b,long skip){return clipWorld(l,a,b);}'''))
change('CampaignGepardGun', ('static final double SPEED', 'static boolean blocked; static final double SPEED'),
       ('return false;', 'return blocked;'))
STUBS['net/minecraftforge/common/util/FakePlayer.java'] = '''package net.minecraftforge.common.util;
public class FakePlayer extends net.minecraft.server.level.ServerPlayer {}'''
root = 'com/yourname/radaraddon/campaign/'
for name in ('FrontActions', 'front/FrontRole'):
    REAL[root + name + '.java'] = J / ('campaign/' + name + '.java')
REAL[root + 'ActionsCheck.java'] = here / 'ActionsCheck.java'
with tempfile.TemporaryDirectory() as tmp:
    out = Path(tmp)
    files = []
    for name, file in {**STUBS, **REAL}.items():
        if '/' not in name: continue
        path = out / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(file if isinstance(file,str) else file.read_text(encoding='utf8'),encoding='utf8')
        files.append(path)
    subprocess.run([javac(), '-J-Xmx160m', '-J-XX:ActiveProcessorCount=2', '-J-Duser.language=en',
                    '-encoding','UTF-8','--release','17','-proc:none','-d',tmp,*files],check=True)
    subprocess.run(['java','-Xmx96m','-XX:ActiveProcessorCount=2','-ea','-cp',tmp,
                    'com.yourname.radaraddon.campaign.ActionsCheck'],check=True)
