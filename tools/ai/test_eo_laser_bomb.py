"""Run the real EO station, mode selection, launch scope and projectile tagging with a fake world."""
from pathlib import Path
import subprocess, tempfile
from test_eo_weapons import S as weapons, P, JAVA
from test_eo_environment import jdk_tools
from eo_laser_hold_20261213.server.check_runtime import fixtures

PROBE = """import java.util.*;
import com.yourname.radaraddon.*;
import com.yourname.radaraddon.eo.*;
import com.yourname.radaraddon.eo.net.*;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.entity.BlockEntity;
public class BombProbe {
 static int checks;
 static void ok(boolean condition,String label){checks++;if(!condition)throw new AssertionError(label);}
 public static void main(String[] args){
  for(byte kind:new byte[]{3,4,6,30,7}){
   if(kind!=7){
    ok(!EoOptics.canFire(true,kind,false,0,false),"no source lamp: "+kind);
    ok(EoOptics.canFire(true,kind,true,0,false),"laser lamp: "+kind);
    ok(EoOptics.canFire(true,kind,false,0,true)==(kind!=3),"GPS lamp: "+kind);
    ok(!EoOptics.canFire(false,kind,true,0,true),"empty lamp: "+kind);
   }
   ServerLevel l=new ServerLevel();ServerPlayer owner=new ServerPlayer(l);
   LaserTargetingPodBlockEntity pod=new LaserTargetingPodBlockEntity();
   EoStationRuntime station=new EoStationRuntime(pod);pod.runtime=station;pod.setUser(owner.id);
   OpticalVisibilityService.reset();LaserPodRackScan.kind=kind;
   BlockEntity mount=new BlockEntity();l.blocks.put(pod.rack,mount);
   OpticalWeaponService.configure(l,pod.rack,WeaponSeekerMode.GPS);
   station.begin(owner,UUID.randomUUID());
   for(int i=0;i<4;i++){l.time++;station.tick(l);}
   ok(station.launchContext(l.time)==null,"no source: "+kind);
   OpticalVisibilityService.laserBlocked=true;station.setLaserEnabled(owner,true);
   for(int i=0;i<4;i++){l.time++;station.tick(l);}
   ok(station.launchContext(l.time)==null,"switch alone cannot arm: "+kind);
   OpticalVisibilityService.laserBlocked=false;
   for(int i=0;i<4;i++){l.time++;station.tick(l);}
   WeaponLaunchContext c=station.launchContext(l.time);
   if(kind==7){ok(c==null,"GPS AGM retains explicit mode");continue;}
   ok(c!=null&&c.mode()==WeaponSeekerMode.LASER&&station.sourceId().equals(c.laserSourceId()),"live spot without GPS: "+kind);
   Entity shot=new Entity(l);shot.n.putBoolean("坐标模式",true);shot.n.putBoolean("radaraddon_gps_only",true);
   Entity accepted=OpticalWeaponService.fireUsing(l,pod.rack,c,()->{OpticalWeaponService.bindBeforeSpawn(shot,pod.rack);return l.addFreshEntity(shot);});
   ok(accepted==shot&&!shot.n.getBoolean("坐标模式")&&!shot.n.getBoolean("radaraddon_gps_only"),"bound projectile clears GPS: "+kind);
   OpticalWeaponService.rememberBombLaser(shot,kind,c,station.laserGroup());
   ok(shot.n.getBoolean("fromPod")&&c.laserSourceId().equals(shot.n.getUUID("spot"))
        &&shot.n.getInt("code")==c.laserCode()&&shot.n.getInt("group")==station.laserGroup(),"exact live station tags: "+kind);
   OpticalLaserSpot s=OpticalLaserSources.get(l,c.laserSourceId(),c.laserCode());
   OpticalLaserSources.publish(l,new OpticalLaserSpot(s.sourceId(),s.code(),s.group()+1,s.origin(),s.point(),s.target(),s.tick(),s.operator(),s.ownerShip(),true));
   ok(station.launchContext(l.time)==null,"stale group must not fire: "+kind);
   station.setLaserEnabled(owner,false);
   if(kind==3)continue;
   station.setLaserEnabled(owner,true);
   OpticalVisibilityService.laserBlocked=true;
   station.holdLaserPoint(owner,new Vec3(0,0,100));
   for(int i=0;i<4;i++){l.time++;station.tick(l);}
   ok(station.launchContext(l.time)==null,"blocked pin cannot silently become GPS: "+kind);
   station.setLaserEnabled(owner,false);OpticalVisibilityService.laserBlocked=false;
   mount.n.putBoolean("坐标模式",false);
   mount.n.putDouble("target_x",0);mount.n.putDouble("target_y",0);mount.n.putDouble("target_z",0);
   for(int i=0;i<4;i++){l.time++;station.tick(l);}
   ok(station.launchContext(l.time)==null,"cleared GPS fields do not authorize an origin drop: "+kind);
   mount.n.putBoolean("坐标模式",true);
   mount.n.putDouble("target_x",10);mount.n.putDouble("target_y",12);mount.n.putDouble("target_z",15);
   for(int i=0;i<4;i++){l.time++;station.tick(l);}
   WeaponLaunchContext gps=station.launchContext(l.time);
   ok(gps!=null&&gps.mode()==WeaponSeekerMode.GPS&&gps.aim().equals(new Vec3(10,12,15)),"GPS alone: "+kind);
   ok(station.sourceId().equals(gps.laserSourceId()),"saved GPS remembers selected station: "+kind);
   Entity b=new Entity(l);OpticalWeaponService.rememberBombLaser(b,kind,gps,42);
   ok(b.n.getInt("group")==42&&b.n.getInt("code")==gps.laserCode()&&!b.n.getBoolean("fromPod"),"channel does not fake illumination: "+kind);
   station.setLaserEnabled(owner,true);
   for(int i=0;i<4;i++){l.time++;station.tick(l);}
   ok(station.launchContext(l.time).mode()==WeaponSeekerMode.LASER,"laser wins over GPS: "+kind);
  }
  System.out.println("PASS "+checks+" laser-only, dual-mode and GPS release checks");
 }
}
"""

def main():
    fixtures_by_path, names = fixtures()
    files = {k: v for k,v in weapons.items() if not k.startswith((P+'flight/',P+'ai/tac/'))}
    files.update(fixtures_by_path)
    # This probe operates the station on foot. Keep the existing visibility and obstruction model.
    def extend(path, members):
        files[path] = files[path].rstrip()[:-1] + members + '}'
    extend('net/minecraft/server/level/ServerPlayer.java','public Object getVehicle(){return null;}')
    extend(P+'vs2/VsPhysics.java','public static Object seatedShip(net.minecraft.server.level.ServerPlayer p){return null;}')
    files[P+'radar/OwnAirframe.java'] = '''package com.yourname.radaraddon.radar;
        public class OwnAirframe {
            public static boolean isOwn(net.minecraft.server.level.ServerLevel l,long a,long b){return a>0 && a==b;}
        }'''
    extend(P+'eo/net/EoIntentPacket.java','public static final int TRACK_TURRET=0x100;')
    extend(P+'eo/EoStations.java','''
        static void acquired(net.minecraft.server.level.ServerLevel level, com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity pod){}
        static void released(com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity pod){}''')
    extend(P+'eo/OpticalVisibilityService.java','''
        static OpticalObservation acquire(ServerLevel l,Vec3 o,Vec3 d,double range,OpticalChannel c,long own,
                                          OpticalSensorSpec spec,boolean designation,boolean flight){
            return acquire(l,o,d,range,c,own,spec,designation);
        }
        static OpticalObservation observe(ServerLevel l,Vec3 o,OpticalTargetRef t,OpticalChannel c,long own,
                                          OpticalSensorSpec spec,boolean flight){
            return observe(l,o,t,c,own,spec);
        }''')
    for probe in ('StationProbe.java','LaserHoldProbe.java',P+'eo/OpticalWeaponService.java'):
        files.pop(probe)
    names += ['OpticalWeaponService','OpticalFlightState','OpticalLaunchScope']
    key = 'net/minecraft/server/level/ServerLevel.java'
    files[key] = weapons[key].replace('public long time=100;', '''
        public static ServerLevel latest; public ServerLevel(){latest=this;} public long time=100;
        public final Map<UUID,ServerPlayer> players=new HashMap<>();
        public ServerLevel getServer(){return this;} public ServerLevel getPlayerList(){return this;}
        public ServerPlayer getPlayer(UUID id){return players.get(id);}''')
    key = P+'crew/CrewOpticalStations.java'
    files[key] = weapons[key].replace('public static void mark','public static boolean configurationAllowed(Object... args){return true;} public static void mark')
    key = P+'LaserPodRackScan.java'
    scan = (JAVA/key).read_text(encoding='utf8')
    def method(name):
        start = scan.index('public static boolean '+name+'(')
        return scan[start:scan.index('\n    }',start)+6].replace('com.yourname.radaraddon.fleet.FleetRackKinds.base(kind)', 'kind')
    prefix = weapons[key].split('public static boolean isLaserSeekerKind')[0]
    files[key] = prefix + '''public static final byte KIND_VIKHR=47,KIND_FAR_ROCKET_GUIDED=32;
        public static byte kindOf(Object state){return kind;}
        public static boolean fire(Object... args){throw new AssertionError();}''' + ''.join(
        method(name) for name in ('isLmurKind','isDualModeBombKind','isLaserSeekerKind','supportsOpticalMode','isOpticalMitlKind')) + '}'
    checks = ('isRocketKind','isDecoyKind','isDumbBombKind','isOrdinanceKind','isLineChargeKind','isAtgmDualKind','isRadarSeekerKind')
    files[key] = files[key][:-1]+''.join('public static boolean '+name+'(byte k){return false;}' for name in checks)+'}'
    optics = (JAVA/(P+'EoOptics.java')).read_text(encoding='utf8')
    files[P+'EoOptics.java'] = ('package com.yourname.radaraddon; public class EoOptics {'
        'static boolean isGpsCoordKind(byte k){return k==4||k==6||k==30;}' + optics[optics.index('public static boolean canFire('):])
    files[P+'eo/OpticalSeekerAdapter.java']='package com.yourname.radaraddon.eo; public class OpticalSeekerAdapter {public static boolean guide(Object e){throw new AssertionError();}}'
    files['BombProbe.java']=PROBE
    javac,java=jdk_tools()
    with tempfile.TemporaryDirectory(prefix='eo-laser-bomb-') as tmp:
        work=Path(tmp)
        for rel,body in files.items():
            p=work/rel;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf8')
        production=[JAVA/(P+'eo/'+name+'.java') for name in names]
        production.append(JAVA/(P+'bread/entity/Lmur305TvguidedtansheEntity.java'))
        subprocess.run([javac,'-encoding','UTF-8','-d',str(work/'out'),*map(str,production),*map(str,work.rglob('*.java'))],check=True)
        subprocess.run([java,'-cp',str(work/'out'),'BombProbe'],check=True)

if __name__=='__main__':main()
