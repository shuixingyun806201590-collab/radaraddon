"""Exercise production weapon custody/cache against fake indices; not missile flight or native VS acceptance."""
from pathlib import Path
import subprocess,tempfile
ROOT=Path(__file__).resolve().parents[2]
SRC=ROOT/'src/main/java/com/yourname/radaraddon/campaign'
S={
'net/minecraft/nbt/CompoundTag.java':'''package net.minecraft.nbt;public class CompoundTag extends java.util.HashMap<String,Long>{public long getLong(String s){return getOrDefault(s,0L);}}''',
'net/minecraft/world/entity/Entity.java':'''package net.minecraft.world.entity;public class Entity{public boolean alive=true,removed=false;public net.minecraft.nbt.CompoundTag data=new net.minecraft.nbt.CompoundTag();public boolean isAlive(){return alive;}public boolean isRemoved(){return removed;}public net.minecraft.nbt.CompoundTag getPersistentData(){return data;}}''',
'net/minecraft/server/level/ServerLevel.java':'''package net.minecraft.server.level;public class ServerLevel{public long now;public boolean live=true,thread=true;public double distance=10000;public java.util.List<com.yourname.radaraddon.campaign.CampaignShot> shots=new java.util.ArrayList<>();public java.util.Map<java.util.UUID,net.minecraft.world.entity.Entity> missiles=new java.util.HashMap<>();public long getGameTime(){return now;}public ServerLevel getServer(){return this;}public boolean isSameThread(){return thread;}}''',
'com/yourname/radaraddon/RadarAddonMod.java':'package com.yourname.radaraddon;public class RadarAddonMod{public static final String MOD_ID="test";}',
'com/yourname/radaraddon/BreadMissileVsSafety.java':'package com.yourname.radaraddon;public class BreadMissileVsSafety{public static long launchShipId(net.minecraft.world.entity.Entity e){return e.data.getLong("launch_ship");}}',
'com/yourname/radaraddon/ActiveMissileSnap.java':'package com.yourname.radaraddon;public record ActiveMissileSnap(java.util.UUID id){}',
'com/yourname/radaraddon/ActiveMissileIndex.java':'''package com.yourname.radaraddon;import net.minecraft.server.level.ServerLevel;public class ActiveMissileIndex{public static int scans;public static java.util.List<ActiveMissileSnap> all(ServerLevel l){scans++;return l.missiles.keySet().stream().map(ActiveMissileSnap::new).toList();}public static net.minecraft.world.entity.Entity resolve(ServerLevel l,java.util.UUID id){return l.missiles.get(id);}}''',
'com/yourname/radaraddon/vs2/VsPhysics.java':'package com.yourname.radaraddon.vs2;public class VsPhysics{public static boolean isLiveLevel(net.minecraft.server.level.ServerLevel l){return l!=null&&l.live;}}',
'com/yourname/radaraddon/campaign/CampaignUnit.java':'''package com.yourname.radaraddon.campaign;public class CampaignUnit{public boolean living=true,live=true;public CampaignKind kind=CampaignKind.FIGHTER;public long shipId=77,contact=-55;public Object pos;public boolean alive(){return living;}public boolean live(){return live;}}''',
'com/yourname/radaraddon/campaign/CampaignRuntime.java':'''package com.yourname.radaraddon.campaign;public class CampaignRuntime{public static boolean committed(CampaignUnit u){return false;}public static double near(net.minecraft.server.level.ServerLevel l,Object p){return l.distance;}}''',
'com/yourname/radaraddon/campaign/CampaignShot.java':'package com.yourname.radaraddon.campaign;public class CampaignShot{public boolean ended;public long target,source;}',
'com/yourname/radaraddon/campaign/CampaignCombat.java':'package com.yourname.radaraddon.campaign;public class CampaignCombat{public static java.util.Collection<CampaignShot> shots(net.minecraft.server.level.ServerLevel l){return l.shots;}}',
'net/minecraftforge/event/level/LevelEvent.java':'package net.minecraftforge.event.level;public class LevelEvent{public record Unload(Object level){public Object getLevel(){return level;}}}',
'net/minecraftforge/event/server/ServerStoppedEvent.java':'package net.minecraftforge.event.server;public class ServerStoppedEvent{}',
'net/minecraftforge/eventbus/api/SubscribeEvent.java':'package net.minecraftforge.eventbus.api;public @interface SubscribeEvent{}',
'net/minecraftforge/fml/common/Mod.java':'package net.minecraftforge.fml.common;public @interface Mod{public @interface EventBusSubscriber{String modid();}}',
'com/yourname/radaraddon/campaign/WeaponProbe.java':'''package com.yourname.radaraddon.campaign;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.Entity;import com.yourname.radaraddon.ActiveMissileIndex;import java.util.UUID;
public class WeaponProbe{static int n;static void check(boolean ok,String why){n++;if(!ok)throw new AssertionError(why);}public static void main(String[] args){
 ServerLevel l=new ServerLevel();CampaignUnit u=new CampaignUnit();UUID id=UUID.randomUUID();
 check(!CampaignWeaponRetention.holds(l,u),"no weapon");int before=ActiveMissileIndex.scans;
 for(int i=0;i<8;i++)check(!CampaignWeaponRetention.holds(l,u),"cached negative");
 check(ActiveMissileIndex.scans==before,"one ordinary scan per level/tick");
 Entity missile=new Entity();missile.data.put("target_ship",77L);l.missiles.put(id,missile);
 check(!CampaignWeaponRetention.holds(l,u),"ordinary cache deliberately stable this tick");
 check(CampaignWeaponRetention.holdsNow(l,u),"late same-tick launch blocks final teardown");
 check(ActiveMissileIndex.scans==before+1,"final negative guard refreshes once");
 l.now++;missile.data.put("target_ship",88L);check(!CampaignWeaponRetention.holds(l,u),"retarget releases old target");
 missile.data.put("launch_ship",77L);check(CampaignWeaponRetention.holdsNow(l,u),"launcher retained for in-flight support");
 l.now++;missile.removed=true;check(!CampaignWeaponRetention.holds(l,u),"removed entity cannot pin");
 l.now++;missile.removed=false;missile.alive=false;check(!CampaignWeaponRetention.holds(l,u),"dead entity cannot pin");
 l.now++;l.missiles.put(id,null);check(!CampaignWeaponRetention.holds(l,u),"unresolved index entry cannot pin");
 CampaignShot shot=new CampaignShot();shot.target=77;l.shots.add(shot);check(CampaignWeaponRetention.holdsNow(l,u),"logical missile target retained");
 l.now++;shot.target=0;shot.source=-55;check(CampaignWeaponRetention.holds(l,u),"logical source contact retained");
 l.now++;shot.ended=true;check(!CampaignWeaponRetention.holds(l,u),"ended logical missile releases source");
 l.now++;shot.ended=false;l.distance=20500;check(CampaignWeaponRetention.holds(l,u),"inclusive encounter boundary");
 l.distance=20501;check(!CampaignWeaponRetention.holds(l,u),"no unlimited weapon pin beyond encounter");
 l.distance=Double.NaN;check(!CampaignWeaponRetention.holds(l,u),"invalid distance");l.distance=10000;
 u.live=false;check(!CampaignWeaponRetention.holds(l,u),"no spawning from weapon dependency");u.live=true;
 u.living=false;check(!CampaignWeaponRetention.holds(l,u),"destroyed unit cleanup allowed");u.living=true;
 u.kind=CampaignKind.RADAR;check(!CampaignWeaponRetention.holds(l,u),"fixed component lifecycle unchanged");u.kind=CampaignKind.FIGHTER;
 l.live=false;check(!CampaignWeaponRetention.holds(l,u),"fake level rejected");l.live=true;l.thread=false;check(!CampaignWeaponRetention.holds(l,u),"server thread only");l.thread=true;
 ServerLevel other=new ServerLevel();other.now=l.now;check(!CampaignWeaponRetention.holds(other,u),"dimension isolation");
 shot.ended=true;l.now--;check(!CampaignWeaponRetention.holds(l,u),"time rewind rebuilds cache");
 shot.ended=false;CampaignWeaponRetention.unload(new net.minecraftforge.event.level.LevelEvent.Unload(l));check(CampaignWeaponRetention.holds(l,u),"unload drops same-tick cache");
 shot.ended=true;CampaignWeaponRetention.stopped(new net.minecraftforge.event.server.ServerStoppedEvent());check(!CampaignWeaponRetention.holds(l,u),"server stop clears cache");
 System.out.println("PASS campaign weapon retention "+n+" checks; native physics pending");
}}'''
}
with tempfile.TemporaryDirectory(prefix='campaign-weapon-') as tmp:
    root=Path(tmp)
    for name in ('CampaignKind','CampaignEncounter','CampaignWeaponPins','CampaignWeaponRetention'):
        S['com/yourname/radaraddon/campaign/'+name+'.java']=(SRC/(name+'.java')).read_text(encoding='utf-8')
    files=[]
    for name,body in S.items():
        p=root/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf-8');files.append(str(p))
    subprocess.run(['javac','-J-Xmx128m','--release','17','-encoding','UTF-8','-d',str(root/'out'),*files],check=True)
    subprocess.run(['java','-Xmx128m','-cp',str(root/'out'),'com.yourname.radaraddon.campaign.WeaponProbe'],check=True)
bodies=(SRC/'CampaignBodies.java').read_text(encoding='utf-8');shell=(SRC/'CampaignShell.java').read_text(encoding='utf-8')
virt=bodies.split('private static boolean virtualize(')[1].split('static boolean spawnChunksReady(')[0]
assert virt.index('CampaignWeaponRetention.holdsNow')<virt.index('CampaignAiPilots.release')
assert 'if(CampaignShell.enter(l,d,u,hull))live--;' in bodies
assert 'static boolean enter(' in shell and 'CampaignWeaponRetention.holdsNow(l,u)) return false;' in shell
assert '!CampaignWeaponRetention.holds(l,x)' in bodies and '!CampaignWeaponRetention.holds(l,u)' in shell
print('PASS weapon dependency teardown/static-transition wiring')
