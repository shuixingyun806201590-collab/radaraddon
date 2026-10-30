"""PL-008 FC-1 fire-control seat: REAL ConsoleFireControl + ConsoleFireControlPorts + ConsoleCorePorts + ConsoleCoreInputs
+ ConsoleRadarPorts against a fake FCR / level / seats (boundary stubs below).

  A  port table: left face = 16 ext.fc_* ports (IN 0..7, OUT 8..15); ConsoleRadarPorts never hands ext.* to the radar driver.
  B  binding: same ship, <= 48 blocks, nearest, ties by asLong; other-ship / far FCRs ignored; rebinding when it vanishes.
  C  inputs act only when WIRED (an unwired console never touches an FCR it found): power, TWS, guidance, unlock, lock
     (= the console's own set.mark selection; switches a different lock).
  D  fire: verdict order (no FCR / not armed / no seated operator / FCR off / no weapon / IFF hold); success calls the FCR's
     own fire path with console=true and the seated operator, lights ext.fc_away for 60 ticks; failures tell the operator.
  E  OUT snapshot: on / locked / track (settled) / quality / slant range / hold / ready rounds of the selected weapon.
--old: ConsoleFireControl absent on 0e86475d (must fail).  --mutate: each source mutation must make the harness fail.
"""
import sys
import console_fixtures as fx

OLD = "0e86475d"

STUBS = {
    "net.minecraft.core.BlockPos": fx.BLOCKPOS.replace("public String toShortString()", "public double distSqr(BlockPos o){double a=x-o.x,b=y-o.y,c=z-o.z;return a*a+b*b+c*c;}\n public String toShortString()"),
    "net.minecraft.world.phys.Vec3": "public class Vec3{public final double x,y,z;public Vec3(double a,double b,double c){x=a;y=b;z=c;}public double distanceTo(Vec3 o){return Math.sqrt((x-o.x)*(x-o.x)+(y-o.y)*(y-o.y)+(z-o.z)*(z-o.z));}}",
    "net.minecraft.network.chat.Component": "public class Component{public final String key;Component(String k){key=k;}public static Component translatable(String k){return new Component(k);}}",
    "net.minecraft.server.level.ServerPlayer": "public class ServerPlayer{public net.minecraft.core.BlockPos seatedAt;public java.util.List<String> msgs=new java.util.ArrayList<>();public void displayClientMessage(net.minecraft.network.chat.Component c,boolean bar){msgs.add(c.key);}}",
    "net.minecraft.world.level.block.entity.BlockEntity": "public class BlockEntity{protected net.minecraft.core.BlockPos pos;public boolean removed;public net.minecraft.core.BlockPos getBlockPos(){return pos;}public boolean isRemoved(){return removed;}}",
    "net.minecraft.world.level.chunk.LevelChunk": "import java.util.*;public class LevelChunk{public final Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> bes=new LinkedHashMap<>();public Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> getBlockEntities(){return bes;}}",
    "net.minecraft.server.level.ServerChunkCache": "import java.util.*;public class ServerChunkCache{public final Map<Long,net.minecraft.world.level.chunk.LevelChunk> chunks=new HashMap<>();public net.minecraft.world.level.chunk.LevelChunk getChunkNow(int x,int z){return chunks.get(((long)x<<32)^(z&0xFFFFFFFFL));}}",
    "net.minecraft.server.level.ServerLevel": "import java.util.*;public class ServerLevel extends net.minecraft.world.level.Level{public long time;public final List<ServerPlayer> players=new ArrayList<>();public final ServerChunkCache cache=new ServerChunkCache();"
        "public long getGameTime(){return time;}public List<ServerPlayer> players(){return players;}public ServerChunkCache getChunkSource(){return cache;}"
        "public void put(net.minecraft.world.level.block.entity.BlockEntity be){net.minecraft.core.BlockPos p=be.getBlockPos();long k=((long)(p.getX()>>4)<<32)^((p.getZ()>>4)&0xFFFFFFFFL);cache.chunks.computeIfAbsent(k,q->new net.minecraft.world.level.chunk.LevelChunk()).bes.put(p,be);}}",
    "com.yourname.radaraddon.world.ExistingBlockEntities": "public final class ExistingBlockEntities{public static net.minecraft.world.level.block.entity.BlockEntity get(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){"
        "if(!(l instanceof net.minecraft.server.level.ServerLevel sl))return null;var c=sl.cache.getChunkNow(p.getX()>>4,p.getZ()>>4);return c==null?null:c.bes.get(p);}}",
    "com.yourname.radaraddon.radar.ScanContext": "import java.util.*;public final class ScanContext{public static final Map<net.minecraft.core.BlockPos,Long> SHIP=new HashMap<>();public static long ownShipId(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return SHIP.getOrDefault(p,0L);}}",
    "com.yourname.radaraddon.IffRegistry": "import java.util.*;public final class IffRegistry{public static final Set<Long> FRIENDS=new HashSet<>();public static boolean isFriend(net.minecraft.server.level.ServerLevel l,long a,long b){return FRIENDS.contains(b);}}",
    "com.yourname.radaraddon.console.ConsoleSeats": "public final class ConsoleSeats{public static boolean isSeatedAt(net.minecraft.server.level.ServerPlayer p,net.minecraft.core.BlockPos c){return p!=null&&c!=null&&c.equals(p.seatedAt);}}",
    "com.yourname.radaraddon.console.ConsoleCoreBlockEntity": "public class ConsoleCoreBlockEntity{public final net.minecraft.core.BlockPos pos;public final com.yourname.radaraddon.radar.RadarSetState set=new com.yourname.radaraddon.radar.RadarSetState();public ConsoleFcLive live=ConsoleFcLive.NONE;"
        "public ConsoleCoreBlockEntity(net.minecraft.core.BlockPos p){pos=p;}public net.minecraft.core.BlockPos getBlockPos(){return pos;}public com.yourname.radaraddon.radar.RadarSetState radarSet(){return set;}void setFcLive(ConsoleFcLive l){live=l;}}",
    "com.yourname.radaraddon.network.FcrWeaponListEntry": "public record FcrWeaponListEntry(net.minecraft.core.BlockPos rackPos,boolean ready,byte readyCount){public boolean fireReady(){return ready;}}",
    "com.yourname.radaraddon.network.FcrWeaponActionPacket": "import java.util.*;public class FcrWeaponActionPacket{public static List<FcrWeaponListEntry> LIST=new ArrayList<>();public static List<String> FIRED=new ArrayList<>();public static boolean OK=true;"
        "public static List<FcrWeaponListEntry> buildList(net.minecraft.server.level.ServerLevel sl,net.minecraft.core.BlockPos p){return new ArrayList<>(LIST);}"
        "public static boolean fire(net.minecraft.server.level.ServerLevel sl,net.minecraft.server.level.ServerPlayer pl,com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity f,net.minecraft.core.BlockPos fp,net.minecraft.core.BlockPos rp,boolean console){FIRED.add(rp+\"|\"+console+\"|\"+(pl!=null));return OK;}}",
    "com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity": "import java.util.*;public class TrackingRadarBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity{public enum TrackMode{STT,TWS}"
        "public boolean powered,warming,cooling,settled;public long locked;public float quality;public TrackMode mode=TrackMode.STT;public com.yourname.radaraddon.GuidanceMode guid=com.yourname.radaraddon.GuidanceMode.PROPORTIONAL;public List<String> log=new ArrayList<>();public net.minecraft.world.phys.Vec3 target;"
        "public TrackingRadarBlockEntity(net.minecraft.core.BlockPos p){pos=p;}public void setPowered(boolean b){powered=b;log.add(\"pwr\"+b);}public void setTrackMode(TrackMode m){mode=m;log.add(\"mode\"+m);}"
        "public void setGuidanceMode(com.yourname.radaraddon.GuidanceMode g){guid=g;log.add(\"guid\"+g);}public void unlock(){locked=0;log.add(\"unlock\");}public void addToQueue(long id){log.add(\"q\"+id);}"
        "public void lock(long id,Object actor){if(powered){locked=id;log.add(\"lock\"+id);}}public boolean isPowered(){return powered;}public boolean isWarmingUp(){return warming;}public boolean isCoolingDown(){return cooling;}"
        "public boolean isLocked(){return locked!=0;}public long getLockedShipId(){return locked;}public boolean isLockSettled(){return locked!=0&&settled;}public float getTrackQuality(){return quality;}"
        "public net.minecraft.world.phys.Vec3 lockedTargetPos(net.minecraft.server.level.ServerLevel sl){return locked==0?null:target;}public net.minecraft.world.phys.Vec3 getWorldPos(){return new net.minecraft.world.phys.Vec3(pos.getX(),pos.getY(),pos.getZ());}}",
}

HARNESS = r'''
package com.yourname.radaraddon.console;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;import com.yourname.radaraddon.network.*;import com.yourname.radaraddon.radar.ScanContext;import com.yourname.radaraddon.IffRegistry;
import net.minecraft.core.BlockPos;import net.minecraft.server.level.*;import java.util.*;
public class FcChecks {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 static ConsoleCoreInputs in(){return new ConsoleCoreInputs();}
 /** wire (fed) a port with a value; changed = true */
 static void set(ConsoleCoreInputs i,String id,double v){ConsoleCorePorts.Spec s=ConsoleCorePorts.byId(id);i.values[s.code()]=v;i.fed[s.code()]=true;i.changed[s.code()]=true;}
 static void quiet(ConsoleCoreInputs i){Arrays.fill(i.changed,false);for(ConsoleCorePorts.Spec s:ConsoleCorePorts.all())if(s.type()==ConsoleSignal.E)i.values[s.code()]=0;}
 static TrackingRadarBlockEntity fcr(ServerLevel sl,BlockPos p,long ship){TrackingRadarBlockEntity t=new TrackingRadarBlockEntity(p);sl.put(t);ScanContext.SHIP.put(p,ship);return t;}
 public static void main(String[] a){
  // ---------------- A: port table
  int ins=0,outs=0;for(int c=0;c<16;c++){ConsoleCorePorts.Spec s=ConsoleCorePorts.at(ConsoleCorePorts.FACE_EXT,c);req(s!=null&&s.id().startsWith("ext.fc_"),"ext cell "+c);if(s.output())outs++;else ins++;req(s.output()==(c>=8),"IN 0..7 / OUT 8..15");}
  req(ins==8&&outs==8,"8 in / 8 out");
  ConsoleCoreInputs ri=in();set(ri,"ext.fc_pwr",1);set(ri,"set.pwr",1);Map<String,Object> drv=ConsoleRadarPorts.changedInputs(ri,null);
  req(drv.containsKey("set.pwr")&&drv.keySet().stream().noneMatch(k->k.startsWith("ext.")),"radar driver never sees ext.*: "+drv.keySet());
  // ---------------- B: binding
  ServerLevel sl=new ServerLevel();BlockPos core=new BlockPos(0,64,0);ScanContext.SHIP.put(core,7L);
  ConsoleCoreBlockEntity cb=new ConsoleCoreBlockEntity(core);ConsoleFireControl fc=new ConsoleFireControl(cb);
  fcr(sl,new BlockPos(5,64,0),9L);           // other ship, closest
  TrackingRadarBlockEntity far=fcr(sl,new BlockPos(60,64,0),7L); // same ship, beyond 48
  TrackingRadarBlockEntity b1=fcr(sl,new BlockPos(0,64,12),7L);
  TrackingRadarBlockEntity b2=fcr(sl,new BlockPos(12,64,0),7L);   // same distance as b1: asLong tie-break
  sl.time=100;fc.tick(sl,in());
  BlockPos expect=b1.getBlockPos().asLong()<b2.getBlockPos().asLong()?b1.getBlockPos():b2.getBlockPos();
  req(expect.equals(fc.fcrPos()),"nearest same-ship FCR, tie by asLong: "+fc.fcrPos());
  req(cb.live.bound()&&!cb.live.on(),"bound snapshot, FCR off");
  TrackingRadarBlockEntity bound=expect.equals(b1.getBlockPos())?b1:b2,other=bound==b1?b2:b1;
  bound.removed=true;sl.time=101;fc.tick(sl,in());req(fc.fcrPos()==null||fc.fcrPos().equals(other.getBlockPos()),"vanished FCR dropped");
  sl.time=101+ConsoleFireControl.REBIND_TICKS;fc.tick(sl,in());req(other.getBlockPos().equals(fc.fcrPos()),"rebinds to the next one");
  TrackingRadarBlockEntity f=other;
  // ---------------- C: inputs act only when wired
  ConsoleCoreInputs un=in();Arrays.fill(un.changed,true);sl.time++;fc.tick(sl,un);req(f.log.isEmpty(),"unwired console never touches the FCR: "+f.log);
  ConsoleCoreInputs w=in();set(w,"ext.fc_pwr",1);set(w,"ext.fc_tws",1);set(w,"ext.fc_guid",2);sl.time++;fc.tick(sl,w);
  req(f.powered&&f.mode==TrackingRadarBlockEntity.TrackMode.TWS&&f.guid==com.yourname.radaraddon.GuidanceMode.PURSUIT,"power / TWS / guidance applied: "+f.log);
  quiet(w);f.log.clear();sl.time++;fc.tick(sl,w);req(f.log.isEmpty(),"levels act on change only");
  cb.set.selected=0;set(w,"ext.fc_lock",1);sl.time++;fc.tick(sl,w);req(!f.isLocked(),"lock with nothing marked does nothing");
  quiet(w);cb.set.selected=4242;set(w,"ext.fc_lock",1);sl.time++;fc.tick(sl,w);req(f.getLockedShipId()==4242&&f.log.contains("q4242"),"lock = console's marked target");
  quiet(w);cb.set.selected=5151;set(w,"ext.fc_lock",1);sl.time++;fc.tick(sl,w);req(f.getLockedShipId()==5151&&f.log.contains("unlock"),"lock switches to a new mark");
  quiet(w);set(w,"ext.fc_unlock",1);sl.time++;fc.tick(sl,w);req(!f.isLocked(),"unlock");
  // ---------------- D: fire gate
  ServerPlayer op=new ServerPlayer();sl.players.add(op);
  FcrWeaponActionPacket.LIST=new ArrayList<>(List.of(new FcrWeaponListEntry(new BlockPos(3,64,3),true,(byte)4),new FcrWeaponListEntry(new BlockPos(4,64,3),false,(byte)0)));
  quiet(w);set(w,"ext.fc_fire",1);sl.time++;fc.tick(sl,w);req(FcrWeaponActionPacket.FIRED.isEmpty(),"not armed: no fire");
  quiet(w);set(w,"ext.fc_arm",1);set(w,"ext.fc_fire",1);sl.time++;fc.tick(sl,w);req(FcrWeaponActionPacket.FIRED.isEmpty(),"armed but nobody seated: no fire");
  op.seatedAt=core;f.powered=false;quiet(w);set(w,"ext.fc_fire",1);sl.time++;fc.tick(sl,w);req(FcrWeaponActionPacket.FIRED.isEmpty()&&op.msgs.contains("console.fc.fcr_off"),"FCR off refused + told: "+op.msgs);
  f.powered=true;f.locked=777;IffRegistry.FRIENDS.add(777L);ScanContext.SHIP.put(f.getBlockPos(),7L);quiet(w);set(w,"ext.fc_fire",1);sl.time++;fc.tick(sl,w);
  req(FcrWeaponActionPacket.FIRED.isEmpty()&&op.msgs.contains("console.fc.hold_fire"),"IFF friend -> hold fire");
  IffRegistry.FRIENDS.clear();quiet(w);set(w,"ext.fc_wpn",9);set(w,"ext.fc_fire",1);sl.time++;fc.tick(sl,w);req(FcrWeaponActionPacket.FIRED.isEmpty()&&op.msgs.contains("console.fc.no_weapon"),"weapon index past the list");
  quiet(w);set(w,"ext.fc_wpn",0);set(w,"ext.fc_fire",1);sl.time=5000;fc.tick(sl,w);
  req(FcrWeaponActionPacket.FIRED.size()==1&&FcrWeaponActionPacket.FIRED.get(0).equals(new BlockPos(3,64,3)+"|true|true"),"fires the selected rack via the FCR path, console=true, with the operator: "+FcrWeaponActionPacket.FIRED);
  ConsoleCorePorts.Spec away=ConsoleCorePorts.byId("ext.fc_away");
  req(ConsoleFireControlPorts.out(away,cb.live,5001)==1&&ConsoleFireControlPorts.out(away,cb.live,5000+ConsoleFireControlPorts.AWAY_TICKS)==0,"MSL AWAY for 60 ticks");
  FcrWeaponActionPacket.OK=false;quiet(w);set(w,"ext.fc_fire",1);sl.time=6000;fc.tick(sl,w);req(cb.live.firedTick()==5000,"failed fire keeps the last away time");
  req(ConsoleFireControlPorts.fireVerdict(false,false,false,false,false,true)==ConsoleFireControlPorts.NO_FCR&&ConsoleFireControlPorts.fireVerdict(true,false,false,false,false,true)==ConsoleFireControlPorts.NOT_ARMED
   &&ConsoleFireControlPorts.fireVerdict(true,true,false,false,false,true)==ConsoleFireControlPorts.NO_OPERATOR&&ConsoleFireControlPorts.fireVerdict(true,true,true,false,false,true)==ConsoleFireControlPorts.FCR_OFF
   &&ConsoleFireControlPorts.fireVerdict(true,true,true,true,false,true)==ConsoleFireControlPorts.NO_WEAPON&&ConsoleFireControlPorts.fireVerdict(true,true,true,true,true,true)==ConsoleFireControlPorts.HOLD_FIRE
   &&ConsoleFireControlPorts.fireVerdict(true,true,true,true,true,false)==ConsoleFireControlPorts.OK,"verdict order");
  // ---------------- E: OUT snapshot
  f.locked=31;f.settled=true;f.quality=0.75f;f.target=new net.minecraft.world.phys.Vec3(f.getBlockPos().getX()+300,f.getBlockPos().getY()+400,f.getBlockPos().getZ());
  quiet(w);sl.time=7000;fc.tick(sl,w);
  java.util.function.Function<String,Double> o=id->ConsoleFireControlPorts.out(ConsoleCorePorts.byId(id),cb.live,7000);
  req(o.apply("ext.fc_on")==1&&o.apply("ext.fc_locked")==1&&o.apply("ext.fc_track")==1&&Math.abs(o.apply("ext.fc_quality")-0.75)<1e-6,"on / locked / track / quality");
  req(Math.abs(o.apply("ext.fc_range")-500)<1e-3,"slant range 500 m: "+o.apply("ext.fc_range"));
  req(o.apply("ext.fc_ready")==4&&o.apply("ext.fc_hold")==0,"ready rounds of weapon 0");
  quiet(w);set(w,"ext.fc_wpn",1);sl.time=7001;fc.tick(sl,w);req(ConsoleFireControlPorts.out(ConsoleCorePorts.byId("ext.fc_ready"),cb.live,7001)==0,"not-ready weapon -> 0");
  f.warming=true;sl.time=7002;fc.tick(sl,w);req(ConsoleFireControlPorts.out(ConsoleCorePorts.byId("ext.fc_on"),cb.live,7002)==0,"warming is not on");
  req(ConsoleFireControlPorts.out(ConsoleCorePorts.byId("ext.fc_on"),ConsoleFcLive.NONE,0)==0&&ConsoleFireControlPorts.out(ConsoleCorePorts.byId("ext.fc_pwr"),cb.live,0)==0,"unbound / IN ports -> 0");
  req(ConsoleFireControlPorts.guidanceIndex(1.6)==2&&ConsoleFireControlPorts.guidanceIndex(-3)==0&&ConsoleFireControlPorts.guidanceIndex(Double.NaN)==0&&ConsoleFireControlPorts.weaponIndex(99)==15,"index clamps");
  System.out.println("FC OK "+n+" checks");
 }
}
'''

REAL = ["console/ConsoleFireControl.java", "console/ConsoleFireControlPorts.java", "console/ConsoleFcLive.java",
        "console/ConsoleRadarPorts.java", "console/ConsoleRadarLive.java", "GuidanceMode.java", "radar/RadarSetState.java"]

MUTATIONS = {
    "unwired inputs act": ("console/ConsoleFireControl.java", "return in.connected(id) && in.changed(id);", "return in.changed(id);"),
    "no operator needed": ("console/ConsoleFireControl.java", "int verdict = ConsoleFireControlPorts.fireVerdict(true, armed, op != null,", "int verdict = ConsoleFireControlPorts.fireVerdict(true, armed, true,"),
    "other ship binds": ("console/ConsoleFireControlPorts.java", "if (c[1] == 0 || c[0] > r2) continue;", "if (c[0] > r2) continue;"),
    "hold fire ignored": ("console/ConsoleFireControlPorts.java", "        if (holdFire) return HOLD_FIRE;", ""),
    "ext leaks to radar": ("console/ConsoleRadarPorts.java", "            if (s.face() == ConsoleCorePorts.FACE_EXT) continue;", ""),
}


def tree(mutations=None, rev=None):
    t = fx.real_tree(rev)
    for k, v in STUBS.items():
        t.add(k, v)
    mutations = mutations or {}
    for rel in REAL:
        t.real(rel, rev, mutations.get(rel))
    t.files["com/yourname/radaraddon/console/FcChecks.java"] = HARNESS
    return t


def main():
    if "--old" in sys.argv:
        ok = fx.source("console/ConsoleFireControl.java", OLD) is not None
        print(("UNEXPECTED-PASS" if ok else "EXPECTED-FAIL") + " ConsoleFireControl absent on " + OLD)
        sys.exit(0 if ok else 1)
    if "--mutate" in sys.argv:
        killed = 0
        for label, (rel, old, new) in MUTATIONS.items():
            ok, out = fx.compile_run(tree({rel: (old, new)}), "com.yourname.radaraddon.console.FcChecks")
            tail = [x for x in out.strip().splitlines() if x.strip()][-1:] if out.strip() else []
            print(f"  mutation {label}: {'KILLED' if not ok else 'SURVIVED'} {' '.join(tail)[:150]}")
            killed += 0 if ok else 1
        print(f"MUTATION-KILLED {killed}/{len(MUTATIONS)}")
        sys.exit(0 if killed == len(MUTATIONS) else 3)
    ok, out = fx.compile_run(tree(), "com.yourname.radaraddon.console.FcChecks")
    print(out.strip())
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
