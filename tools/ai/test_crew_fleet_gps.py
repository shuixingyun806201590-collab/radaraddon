"""Original Fleet request/advance plus shipping CrewRackGps: delayed coordinates and receipts.

World, registry, optical service, radar-release internals and serialization lifecycle are
boundary doubles. The serializer explicitly deep-copies NBT and recreates an entity;
real Minecraft NBT is separately exercised by test_crew_rack_gps/data.
"""
from pathlib import Path
import subprocess,tempfile
from test_crew_fleet_launch import S as BASE,SRC,P,native

S=dict(BASE)
S.pop(P+'bread/cannon/CrewRackGps.java')
S['net/minecraft/core/BlockPos.java']=S['net/minecraft/core/BlockPos.java'].replace('public static final BlockPos ZERO','public BlockPos immutable(){return this;}public static final BlockPos ZERO')
S['net/minecraft/nbt/CompoundTag.java']=S['net/minecraft/nbt/CompoundTag.java'].replace('public java.util.Map<String,Object> values=', '''public CompoundTag copy(){var n=new CompoundTag();values.forEach((k,v)->n.values.put(k,v instanceof CompoundTag c?c.copy():v));return n;}
 public void remove(String k){values.remove(k);}public boolean contains(String k){return values.containsKey(k);}
 public java.util.Map<String,Object> values=''')
S['net/minecraft/world/entity/Entity.java']=S['net/minecraft/world/entity/Entity.java'].replace('public class Entity{','''public class Entity{
 public net.minecraft.server.level.ServerLevel l;public net.minecraft.world.level.Level level(){return l;}''')
S['net/minecraft/world/entity/projectile/Projectile.java']=S['net/minecraft/world/entity/projectile/Projectile.java'].replace('tag.entity=this;tag.values.put("ForgeData",data);','tag.entity=this;tag.values.put("ForgeData",data.copy());')
S['net/minecraft/world/entity/EntityType.java']='''package net.minecraft.world.entity;
 public class EntityType {public static Entity loadEntityRecursive(net.minecraft.nbt.CompoundTag n,net.minecraft.server.level.ServerLevel l,java.util.function.Function<Entity,Entity> f){
 if(!l.load)return null;var e=new net.minecraft.world.entity.projectile.Projectile();e.l=l;e.data=n.getCompound("ForgeData").copy();e.owner=((net.minecraft.world.entity.projectile.Projectile)n.entity).owner;return f.apply(e);}}'''
S['net/minecraft/server/level/ServerPlayer.java']=S['net/minecraft/server/level/ServerPlayer.java'].replace('extends net.minecraft.world.entity.Entity{}','''extends net.minecraft.world.entity.Entity{
 public ServerLevel serverLevel(){return l;}public boolean isAlive(){return true;}public boolean isSpectator(){return false;}}''')
S['net/minecraft/server/level/ServerLevel.java']=S['net/minecraft/server/level/ServerLevel.java'].replace('public ServerPlayer player=', 'public ServerLevel(){player.l=this;}public ServerPlayer player=')
S[P+'crew/CrewGun.java']=S[P+'crew/CrewGun.java'].replace('public static boolean held=true;', 'public static boolean held=true;public static boolean crewHolds(Object l,Object p){return held;}')
S[P+'airborne/PendingPgBind.java']=S[P+'airborne/PendingPgBind.java'].replace('public class PendingPgBind {','public class PendingPgBind {public static boolean active(){return false;}')
S[P+'fleet/FleetLaunch.java']=S[P+'fleet/FleetLaunch.java'].replace('return l.create?new net.minecraft.world.entity.projectile.Projectile():null;', 'if(!l.create)return null;var e=new net.minecraft.world.entity.projectile.Projectile();e.l=l;return e;')
S[P+'eo/WeaponSeekerMode.java']='package com.yourname.radaraddon.eo;public enum WeaponSeekerMode{GPS,LASER}'
S[P+'eo/OpticalWeaponService.java']=S[P+'eo/OpticalWeaponService.java'].replace('public class OpticalWeaponService {','''public class OpticalWeaponService {
 public record Context(WeaponSeekerMode mode,net.minecraft.world.phys.Vec3 aim){}public static Context flightContext(Object e){return null;}''')
S[P+'MissileGuidanceSystem.java']='''package com.yourname.radaraddon;public class MissileGuidanceSystem {
 public static void releaseToBreadGps(net.minecraft.world.entity.Entity e){e.data.remove("target_ship");e.data.remove("ai_target_ship");}}'''
S[P+'airborne/AirbornePgBoard.java']='''package com.yourname.radaraddon.airborne;public class AirbornePgBoard {
 public static void applyGps(net.minecraft.world.entity.Entity e,net.minecraft.world.phys.Vec3 p){e.data.putBoolean("坐标模式",true);e.data.putDouble("target_x",p.x);e.data.putDouble("target_y",p.y);e.data.putDouble("target_z",p.z);}}'''
S[P+'pbk/PbkBombEntity.java']='''package com.yourname.radaraddon.pbk;public class PbkBombEntity extends net.minecraft.world.entity.projectile.Projectile {public void setTarget(double x,double y,double z){}}'''
TEST='''package com.yourname.radaraddon.fleet;
import com.yourname.radaraddon.crew.*;import com.yourname.radaraddon.bread.cannon.CrewRackGps;
import net.minecraft.core.BlockPos;import net.minecraft.server.level.*;import net.minecraft.world.phys.Vec3;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
public class FleetGpsTest {
 static int checks;static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 public static void main(String[] args){
  for(var kind:FleetLauncherKind.values()){
   boolean gps=switch(kind.round){case HARPOON,ONIKS,TERMIT,KH35U,KH32,AIR_MEDIUM_ANTISHIP->true;default->false;};if(!gps)continue;
   for(boolean mounted:new boolean[]{false,true})for(boolean accepted:new boolean[]{false,true}){
    var l=new ServerLevel();l.admit=accepted;CrewGun.operator=l.player;CrewGun.held=true;
    var be=new FleetLauncherBlockEntity(l,kind);var ace=mounted?new AbstractContraptionEntity(l):null;int ammo=be.ammo();
    var point=new Vec3(0,64,-124);var pos=new BlockPos(17,8,31);var local=BlockPos.ZERO;
    var old=be.getPersistentData();old.putBoolean("坐标模式",true);old.putDouble("target_x",999);old.putDouble("target_y",88);old.putDouble("target_z",777);
    FleetLaunchTicket[] receipt={null};
    ok(CrewRackGps.fire(l,pos,l.player,point,()->{receipt[0]=be.requestCrew(ace,local,pos,l.player);return receipt[0].state()!=FleetLaunchTicket.REJECTED;})==(kind.openTicks>0||accepted),"actual request acceptance "+kind);
    if(kind.openTicks>0)ok(be.busy()&&be.ammo()==ammo&&l.attempts==0&&receipt[0].state()==FleetLaunchTicket.PENDING,"pending native lid retains ammo "+kind);
    // Even an external legacy writer must not retarget the already serialized projectile.
    old.putDouble("target_x",123456);old.putDouble("target_z",654321);
    for(int tick=0;tick<=kind.openTicks;tick++){l.tick++;be.advance(ace,local,pos);}
    ok(l.attempts==1&&be.ammo()==ammo-(accepted?1:0)&&receipt[0].state()==(accepted?FleetLaunchTicket.FIRED:FleetLaunchTicket.REJECTED),"actual acceptance/consumption receipt "+kind);
    if(accepted){var n=l.last.getPersistentData();ok(n.getBoolean("radaraddon_gps_only")&&n.getBoolean("坐标模式")&&n.getDouble("target_x")==0&&n.getDouble("target_y")==64&&n.getDouble("target_z")==-124&&l.last.owner==l.player,"restored native projectile keeps exact GPS/operator "+kind);}
   }
  }
  System.out.println("PASS "+checks+" original Fleet request/advance plus production GPS freeze checks (explicit lifecycle boundaries)");
 }
}'''

def main():
    files=['fleet/FleetLaunchTicket','fleet/FleetLauncherKind','fleet/FleetRound','fleet/FleetMagazine','fleet/FleetRackKinds','fleet/S25OPhysics','MissileFlightProfile','flight/FlightAeroCoeff','bread/cannon/CrewRackGps','bread/cannon/CrewRackGpsScope','crew/CrewWeaponTarget']
    spawn=(SRC/'fleet/FleetLaunch.java').read_text(encoding='utf-8')
    assert spawn.index('CrewRackGps.prepare(')<spawn.index('long ship=arrow.getPersistentData().getLong("target_ship")')
    assert 'CrewRackGps.admit(' in (SRC/'bread/cannon/RackNativeFire.java').read_text(encoding='utf-8')
    with tempfile.TemporaryDirectory(prefix='crew-fleet-gps-') as tmp:
        paths=[SRC/(name+'.java') for name in files]
        for name,text in {**S,P+'fleet/FleetGpsTest.java':TEST}.items():
            p=Path(tmp)/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text,encoding='utf-8');paths.append(p)
        build=['javac','-encoding','UTF-8','-d',tmp,*map(str,paths)]
        r=subprocess.run(build,capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
        cmd=['java','-cp',tmp,'com.yourname.radaraddon.fleet.FleetGpsTest']
        r=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8');print(r.stdout,end='');assert not r.returncode,r.stderr
        old='if(!com.yourname.radaraddon.bread.cannon.CrewRackGps.prepare(sl,original,arrow))return false;'
        assert old in native
        (Path(tmp)/(P+'fleet/FleetLauncherBlockEntity.java')).write_text(native.replace(old,''),encoding='utf-8')
        r=subprocess.run(build,capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
        r=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8');assert r.returncode and 'AssertionError' in r.stderr,(r.stdout,r.stderr)
        print('KILLED native Fleet GPS preparation removed before serialization')

if __name__=='__main__':main()
