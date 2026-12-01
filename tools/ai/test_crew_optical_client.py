"""Actual crew EO client bridge and shared geometry; Minecraft/camera/input/network are explicit doubles.

No rendered UI, camera smoothness or game lifecycle claim. EO camera math is tested separately.
"""
from pathlib import Path
import shutil,subprocess,tempfile
from test_crew_optical import S as BASE, JAVA, P
from test_crew_fixed_native import method

S={k:v for k,v in BASE.items() if k.startswith(('net/','com/simibubi/')) or k in [P+x+'.java' for x in (
    'crew/CrewSeatEntity','crew/CrewSeatAssign','crew/CrewNetwork','network/SafeClientDispatch','vs2/VsPhysics',
    'bread/procedures/RackVsLaunch','bread/procedures/RackLaunchSpawn','fleet/FleetLauncherBlock','fleet/FleetLauncherKind','fleet/Kh38Mount')]}
def stub(path,body):S[path+'.java']='package '+path.rsplit('/',1)[0].replace('/','.')+';\n'+body
stub('com/simibubi/create/content/contraptions/Contraption','''public class Contraption {
 public net.minecraft.core.BlockPos anchor;public final java.util.Map<net.minecraft.core.BlockPos,Info> blocks=new java.util.HashMap<>();
 public record Info(net.minecraft.world.level.block.state.BlockState state){}
 public java.util.Map<net.minecraft.core.BlockPos,Info> getBlocks(){return blocks;}}''')
S['com/simibubi/create/content/contraptions/AbstractContraptionEntity.java']=S['com/simibubi/create/content/contraptions/AbstractContraptionEntity.java'].replace('public Object getContraption(){return missing?null:this;}', 'public final Contraption c=new Contraption();public Contraption getContraption(){return missing?null:c;}')
S['net/minecraft/server/level/ServerLevel.java']=S['net/minecraft/server/level/ServerLevel.java'].replace('public Entity getEntity(UUID id)', 'public final Map<Integer,Object> byId=new HashMap<>();public Object getEntity(int id){return byId.get(id);} public Entity getEntity(UUID id)')
S['net/minecraft/server/level/ServerPlayer.java']=S['net/minecraft/server/level/ServerPlayer.java'].replace('public boolean isAlive()', 'public int messages;public void displayClientMessage(net.minecraft.network.chat.Component c,boolean action){messages++;} public boolean isAlive()')
S[P+'crew/CrewSeatEntity.java']=S[P+'crew/CrewSeatEntity.java'].replace('{}','{public net.minecraft.core.BlockPos seatCell(){return seatPos;}}')
stub(P+'client/MissileChaseCamController','public class MissileChaseCamController {public static boolean active;public static int exits;public static boolean isActive(){return active;}public static void exit(){active=false;exits++;}}')
stub('net/minecraft/network/chat/Component','public class Component {public static Component translatable(String s){return new Component();}}')
stub('net/minecraft/client/Minecraft','''public class Minecraft {
 public static final Minecraft INSTANCE=new Minecraft();public static Minecraft getInstance(){return INSTANCE;}
 public Object screen;public void setScreen(Object s){screen=s;}
 public final Options options=new Options();public static class Options{public final Key keyUse=new Key();}public static class Key{public boolean down;public boolean isDown(){return down;}}
 public net.minecraft.server.level.ServerLevel level;public net.minecraft.server.level.ServerPlayer player;}''')
S['net/minecraftforge/event/TickEvent.java']=S['net/minecraftforge/event/TickEvent.java'].replace('public enum Phase', 'public static class ClientTickEvent{public Phase phase=Phase.END;} public enum Phase')
stub(P+'crew/client/CrewGunKeys','''public class CrewGunKeys {
 public static final Key WEAPONS=new Key(),NEXT_WEAPON=new Key(),AMMO=new Key(),AIM_MODE=new Key(),DESIGNATE=new Key();public static class Key{public boolean down;public int clicks;public boolean isDown(){return down;}public boolean consumeClick(){if(clicks<=0)return false;clicks--;return true;}}}''')
stub(P+'crew/client/CrewWeaponScreen','public class CrewWeaponScreen {public CrewWeaponScreen(long ship){}}')
stub(P+'crew/CrewWeaponPacket','public class CrewWeaponPacket {public static final int NEXT=1,QUERY=0;}')
key_tick=method((JAVA/(P+'crew/client/CrewWeaponsClient.java')).read_text(encoding='utf-8'),'public static void tick(')
stub(P+'crew/client/CrewWeaponKeyProbe','''import net.minecraft.client.Minecraft;import net.minecraftforge.event.TickEvent;import com.yourname.radaraddon.crew.CrewWeaponPacket;
 public class CrewWeaponKeyProbe {
 static net.minecraft.world.level.Level receivedWorld;static Entry list(){return list;}static boolean openDown,nextDown;static long requestedShip=1,requestedAt;static int requests,last;static Entry list=new Entry();
 static class Entry{long ship(){return 1;}int page(){return 0;}}static long ship(){return 1;}
 static void request(int action,String id,int page){requests++;last=action;}
 '''+key_tick+'}')
optical_keys=method((JAVA/(P+'crew/client/CrewGunView.java')).read_text(encoding='utf-8'),'private static void opticalKeys(')
stub(P+'crew/client/CrewOpticalKeyProbe','''import net.minecraft.client.Minecraft;public class CrewOpticalKeyProbe {
 static int held=5,resets;static boolean manual=true,attackBlocked,sendLase=true,sendDump=true;
 static void m1Keys(Minecraft mc){resets++;}static void run(){opticalKeys(Minecraft.getInstance());}
 '''+optical_keys+'}')
stub(P+'RadarAddonMod','public class RadarAddonMod {public static final Logger LOGGER=new Logger();public static class Logger{public void info(Object...args){}}}')
stub(P+'crew/client/CrewGunnerCam','public class CrewGunnerCam {public static Object seatShip(Object mc){return 1L;}}')
stub(P+'crew/CrewDesignateRules','public class CrewDesignateRules {public static final int OVERRIDE_EVERY=4;}')
stub(P+'crew/CrewDesignatePacket','public record CrewDesignatePacket(int seq,double x,double y,double z,boolean clear){}')
S[P+'crew/CrewNetwork.java']=S[P+'crew/CrewNetwork.java'].replace('public static Object last;', 'public static Object last;public static int sent;public static void sendToServer(Object p){sent++;last=p;}')
designate=method((JAVA/(P+'crew/client/CrewDesignateClient.java')).read_text(encoding='utf-8'),'public static void tick(')
stub(P+'crew/client/CrewDesignateProbe','''import net.minecraft.client.Minecraft;import net.minecraftforge.event.TickEvent;import net.minecraft.world.phys.Vec3;
 import com.yourname.radaraddon.crew.*;import com.yourname.radaraddon.RadarAddonMod;import com.yourname.radaraddon.vs2.VsPhysics;
 public class CrewDesignateProbe {static int seq,heldTicks;static boolean override;static Vec3 lastSent;
 static boolean commander(Minecraft mc){return true;}static Vec3 point(Minecraft mc,long ship){return Vec3.ZERO;}
 '''+designate+'}')
stub(P+'client/LaserPodClientController','''public class LaserPodClientController {
 public static boolean isActive;public static net.minecraft.core.BlockPos activePodPos;public static int enters,exits;
 public static void enter(net.minecraft.core.BlockPos p,int x,int z,float zoom,float yaw,float pitch,long lock,boolean lase){isActive=true;activePodPos=p;enters++;}
 public static void exit(){isActive=false;exits++;}public static float getLookYaw(){return 37;}public static float getLookPitch(){return -12;}}''')
stub(P+'crew/CrewGunStatusPacket','public class CrewGunStatusPacket {public long shipId=1,weaponEpoch=8;}')
stub(P+'crew/client/CrewGunView','''public class CrewGunView {
 public static com.yourname.radaraddon.crew.CrewGunStatusPacket status=new com.yourname.radaraddon.crew.CrewGunStatusPacket();
 public static int closed,sends;public static boolean view;public static float yaw,pitch;public static long epoch;
 public static com.yourname.radaraddon.crew.CrewGunStatusPacket status(){return status;}static void beginOptical(){closed++;}
 static void opticalInput(boolean v,float y,float p,long e){sends++;view=v;yaw=y;pitch=p;epoch=e;}}''')

TEST='''package com.yourname.radaraddon.crew.client;
import com.yourname.radaraddon.crew.*;import com.yourname.radaraddon.client.*;import net.minecraft.core.*;import net.minecraft.client.*;import net.minecraft.server.level.*;
import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.*;import com.simibubi.create.content.contraptions.*;
public class OpticalClientTest {
 static int checks;static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 public static void main(String[] args){
  var mc=Minecraft.getInstance();mc.level=new ServerLevel();mc.player=new ServerPlayer(mc.level);var p=new BlockPos(1000000,4,8);mc.player.seat=new CrewSeatEntity(p,1);var state=new BlockState(new Block());
  var ace=new AbstractContraptionEntity(mc.level);ace.c.anchor=p;ace.c.blocks.put(BlockPos.ZERO,new Contraption.Info(state));mc.level.byId.put(7,ace);
  var packet=new CrewOpticalEnterPacket(1,8,p,7,BlockPos.ZERO);CrewOpticalClient.enter(packet);
  ok(CrewOpticalClient.active()&&CrewGunView.closed==1&&LaserPodClientController.enters==1,"crew sight yields before EO entry");
  ok(CrewOpticalClient.frame(.5f)!=null,"local-zero carried source with air world cell");
  ok(CrewOpticalClient.tick()&&CrewGunView.view&&CrewGunView.epoch==8&&CrewGunView.yaw==37&&CrewGunView.pitch==-12,"heartbeat carries EO world aim");
  CrewWeaponKeyProbe.receivedWorld=mc.level;var event=new net.minecraftforge.event.TickEvent.ClientTickEvent();CrewGunKeys.NEXT_WEAPON.down=true;CrewWeaponKeyProbe.tick(event);
  ok(CrewWeaponKeyProbe.requests==0,"thermal N cannot switch crew weapon");
  CrewGunKeys.AMMO.clicks=3;CrewGunKeys.AIM_MODE.clicks=2;CrewOpticalKeyProbe.run();
  ok(CrewGunKeys.AMMO.clicks==0&&CrewGunKeys.AIM_MODE.clicks==0,"EO drains ordinary ammo and V click queues");
  ok(CrewOpticalKeyProbe.attackBlocked&&!CrewOpticalKeyProbe.manual&&!CrewOpticalKeyProbe.sendLase&&!CrewOpticalKeyProbe.sendDump&&CrewOpticalKeyProbe.held==0&&CrewOpticalKeyProbe.resets==1,"ordinary fire latch and key edges reset");
  CrewDesignateProbe.override=true;mc.options.keyUse.down=true;CrewGunKeys.DESIGNATE.clicks=1;CrewDesignateProbe.tick(event);
  ok(CrewNetwork.sent==1&&((CrewDesignatePacket)CrewNetwork.last).clear()&&!CrewDesignateProbe.override,"EO releases old commander override without new designation");
  CrewGunKeys.DESIGNATE.clicks=1;CrewDesignateProbe.tick(event);ok(CrewNetwork.sent==1&&CrewGunKeys.DESIGNATE.clicks==0,"EO G and right button cannot redirect turret");mc.options.keyUse.down=false;
  CrewGunKeys.WEAPONS.down=true;CrewWeaponKeyProbe.tick(event);ok(mc.screen instanceof CrewWeaponScreen,"U still opens weapon menu during EO");mc.screen=null;CrewGunKeys.WEAPONS.down=false;
  CrewGunView.status.weaponEpoch=9;ok(CrewOpticalClient.tick()&&!CrewOpticalClient.active()&&!CrewGunView.view,"weapon epoch change closes EO");
  CrewWeaponKeyProbe.tick(event);ok(CrewWeaponKeyProbe.requests==0,"held thermal key not replayed after EO exit");
  CrewGunKeys.NEXT_WEAPON.down=false;CrewWeaponKeyProbe.tick(event);CrewGunKeys.NEXT_WEAPON.down=true;CrewWeaponKeyProbe.tick(event);
  ok(CrewWeaponKeyProbe.requests==1&&CrewWeaponKeyProbe.last==1,"fresh N outside EO still switches weapon");CrewGunKeys.NEXT_WEAPON.down=false;
  ok(!CrewOpticalClient.tick(),"normal control resumes after cleanup");int entered=LaserPodClientController.enters;
  CrewGunKeys.DESIGNATE.clicks=1;CrewDesignateProbe.tick(event);ok(CrewNetwork.sent==2&&!((CrewDesignatePacket)CrewNetwork.last).clear(),"fresh commander G outside EO preserved");
  CrewOpticalClient.enter(packet);ok(LaserPodClientController.enters==entered,"late packet denied");CrewGunView.status.weaponEpoch=8;
  ace.c.anchor=BlockPos.ZERO;CrewOpticalClient.enter(packet);ok(!CrewOpticalClient.active()&&mc.player.messages==1,"wrong exact anchor refuses camera");ace.c.anchor=p;
  ace.c.blocks.clear();CrewOpticalClient.enter(packet);ok(!CrewOpticalClient.active(),"missing exact carried cell refused");ace.c.blocks.put(BlockPos.ZERO,new Contraption.Info(state));
  CrewOpticalClient.enter(packet);mc.level.loaded=false;ok(CrewOpticalClient.tick()&&!CrewOpticalClient.active(),"unloaded source closes");mc.level.loaded=true;
  CrewOpticalClient.enter(packet);mc.player.seat=null;ok(CrewOpticalClient.tick()&&!CrewOpticalClient.active(),"leave vehicle closes");mc.player.seat=new CrewSeatEntity(p,1);
  CrewOpticalClient.enter(packet);ace.removed=true;ok(CrewOpticalClient.tick()&&!CrewOpticalClient.active(),"removed entity closes");ace.removed=false;
  CrewOpticalClient.enter(packet);mc.level.ship=2;ok(CrewOpticalClient.tick()&&!CrewOpticalClient.active(),"other vehicle closes");mc.level.ship=1;
  mc.level.states.put(p,state);CrewOpticalClient.enter(new CrewOpticalEnterPacket(1,8,p,0,p));ok(CrewOpticalClient.active()&&CrewOpticalClient.frame(1)!=null,"fixed physical source works");
  CrewOpticalClient.reset();ok(!CrewOpticalClient.active()&&!CrewOpticalClient.tick(),"disconnect clears old source identity");
  int closed=CrewGunView.closed;CrewOpticalClient.flightEntered();MissileChaseCamController.active=true;
  ok(CrewGunView.closed==closed+1&&CrewOpticalClient.inputOwned(),"crew sight yields before native chase captures return camera");
  CrewGunView.status.weaponEpoch=19;LaserPodClientController.isActive=false;
  ok(CrewOpticalClient.flightTick()&&!CrewGunView.view&&CrewGunView.epoch==19,"in-flight heartbeat releases turret despite spent rack epoch");
  CrewGunKeys.NEXT_WEAPON.down=true;int requests=CrewWeaponKeyProbe.requests;CrewWeaponKeyProbe.tick(event);
  ok(CrewWeaponKeyProbe.requests==requests,"in-flight N cannot change weapon after rack closed");
  CrewGunKeys.DESIGNATE.clicks=1;int sent=CrewNetwork.sent;CrewDesignateProbe.tick(event);
  ok(CrewNetwork.sent==sent,"in-flight G cannot designate turret");
  mc.level=new ServerLevel();CrewWeaponKeyProbe.receivedWorld=mc.level;ok(CrewOpticalClient.flightTick()&&!MissileChaseCamController.active,"same ship id in another world ends chase");
  CrewWeaponKeyProbe.tick(event);ok(CrewWeaponKeyProbe.requests==requests,"held flight N not replayed after exit");
  CrewOpticalClient.flightEntered();MissileChaseCamController.active=true;mc.player.seat=null;
  ok(CrewOpticalClient.flightTick()&&!MissileChaseCamController.active,"leaving crew seat ends chase");
  CrewOpticalClient.flightEntered();MissileChaseCamController.active=true;
  ok(!CrewOpticalClient.flightTick()&&MissileChaseCamController.active,"ordinary non-crew native chase remains supported");
  MissileChaseCamController.active=false;CrewOpticalClient.reset();
  System.out.println("PASS "+checks+" actual crew optical client ownership/source/heartbeat checks (camera transport fixture)");
 }
}'''

def main():
    names=['crew/client/CrewOpticalClient','crew/CrewOpticalFrame','crew/CrewOpticalGeometry','crew/CrewOpticalEnterPacket']
    files={name:(JAVA/(P+name+'.java')).read_text(encoding='utf-8') for name in names};files['crew/client/OpticalClientTest']=TEST
    javac=shutil.which('javac');java=str(Path(javac).with_name('java.exe'))
    with tempfile.TemporaryDirectory(prefix='crew-eo-client-') as tmp:
        out=Path(tmp);paths=[]
        for path,body in {**S,**{P+k+'.java':v for k,v in files.items()}}.items():
            f=out/path;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(body,encoding='utf-8');paths.append(str(f))
        r=subprocess.run([javac,'-encoding','UTF-8','-d',str(out/'classes'),*paths],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
        run=[java,'-cp',str(out/'classes'),'com.yourname.radaraddon.crew.client.OpticalClientTest']
        r=subprocess.run(run,capture_output=True,text=True,encoding='utf-8');print(r.stdout,end='');assert not r.returncode,r.stderr
        for old in ['if(!ace.getContraption().anchor.offset(entry.local()).equals(entry.position()))return null;', ' || status.weaponEpoch!=entry.epoch()', 'mc.level!=flightWorld || ', ' || MissileChaseCamController.isActive()']:
            name='crew/client/CrewOpticalClient';f=out/(P+name+'.java');assert old in files[name];f.write_text(files[name].replace(old,'',1),encoding='utf-8')
            r=subprocess.run([javac,'-encoding','UTF-8','-cp',str(out/'classes'),'-d',str(out/'classes'),str(f)],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
            r=subprocess.run(run,capture_output=True,text=True,encoding='utf-8');assert r.returncode and 'AssertionError' in r.stderr,(old,r.stdout,r.stderr);print('KILLED',old)
            f.write_text(files[name],encoding='utf-8')
            r=subprocess.run([javac,'-encoding','UTF-8','-cp',str(out/'classes'),'-d',str(out/'classes'),str(f)],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
        path=P+'crew/client/CrewWeaponKeyProbe.java';probe=out/path
        old=' && !CrewOpticalClient.inputOwned()';assert old in S[path];probe.write_text(S[path].replace(old,'',1),encoding='utf-8')
        r=subprocess.run([javac,'-encoding','UTF-8','-cp',str(out/'classes'),'-d',str(out/'classes'),str(probe)],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
        r=subprocess.run(run,capture_output=True,text=True,encoding='utf-8');assert r.returncode and 'thermal N cannot switch crew weapon' in r.stderr,r.stderr
        print('KILLED actual CrewWeaponsClient tick: thermal N also changes weapon')
        probe.write_text(S[path],encoding='utf-8')
        r=subprocess.run([javac,'-encoding','UTF-8','-cp',str(out/'classes'),'-d',str(out/'classes'),str(probe)],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
        path=P+'crew/client/CrewDesignateProbe.java';probe=out/path;assert ' && !optical' in S[path];probe.write_text(S[path].replace(' && !optical',''),encoding='utf-8')
        r=subprocess.run([javac,'-encoding','UTF-8','-cp',str(out/'classes'),'-d',str(out/'classes'),str(probe)],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
        r=subprocess.run(run,capture_output=True,text=True,encoding='utf-8');assert r.returncode and 'EO releases old commander override' in r.stderr,r.stderr
        print('KILLED actual CrewDesignateClient tick: EO G/right-button also redirects turret')
    controller=(JAVA/(P+'client/LaserPodClientController.java')).read_text(encoding='utf-8')
    assert controller.count('crew.client.CrewOpticalClient.active()')==5
    view=(JAVA/(P+'crew/client/CrewGunView.java')).read_text(encoding='utf-8')
    assert 'if(CrewOpticalClient.tick()) { opticalKeys(mc);return; }' in view and 'CrewOpticalClient.reset();' in view
    assert view.index('while(CrewGunKeys.RADAR.consumeClick())')<view.index('if(CrewOpticalClient.tick())')
    assert 'if(CrewOpticalClient.inputOwned())return null;' in (JAVA/(P+'crew/client/CrewAmmoHud.java')).read_text(encoding='utf-8')
    assert view.index('if(CrewOpticalClient.flightTick())')<view.index('if(CrewOpticalClient.tick())')
    assert 'fireSeq,ammoSeq,false,false,false,false,false' in view
    screen=(JAVA/(P+'crew/client/CrewWeaponToolsScreen.java')).read_text(encoding='utf-8')
    assert 'CrewWeaponTools.OPTICAL' in screen and 'CrewWeaponsClient.tool(action)' in screen
    print('PASS exact camera and no-second-trigger integration source guards')

if __name__=='__main__':main()
