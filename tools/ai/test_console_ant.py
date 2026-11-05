#!/usr/bin/env python3
"""PL-008 FC-4 antenna selector: REAL ConsoleAntPanel / ConsoleAntChoice / ConsoleAntMsg + REAL part layer, stubbed world.

Scene (A shoots, B guides): the console's FCR sits on ship 7 (IFF 1234). Dishes: OWN1 on ship 7; BRAVO2 / BRAVO on ship 9
(IFF 1234, shared); ENEMY on ship 11 (IFF 4321); FAR beyond 10 km; TAKEN held exclusively by another console.
  A  candidates: own ship first, then distance; IFF / range / exclusive filters; cap 8.
  B  selector shows the chosen callsign; nothing bound -> lamps dark.
  C  buttons need the seat; SHR / EXC go through applyByCallsign, CLR through apply(UNBIND), each under the console grant.
  D  results land in the name window (BUSY / IFF ...), knob turn clears them; REMOTE lamp for another ship's dish.
  E  no FCR bound -> NO FCR; periodic refresh follows the FCR's own binding, writes only on change.
  F  the grant hook exists in AntennaBindOps.operatesConsole and the act hook in ConsoleActServer (source checks).
--mutate: each source mutation must make the harness fail. Stub harness only ("替身通过").
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import console_fixtures as fx  # noqa: E402

REAL = ["console/ConsoleAntPanel.java", "console/ConsoleAntChoice.java"]

STUBS = {
    "net.minecraft.server.level.ServerLevel": "public class ServerLevel extends net.minecraft.world.level.Level{public long time;public long getGameTime(){return time;}}",
    "net.minecraft.server.level.ServerPlayer": "public class ServerPlayer{}",
    "net.minecraft.world.level.block.entity.BlockEntity": "public class BlockEntity{}",
    "com.yourname.radaraddon.world.ExistingBlockEntities": "import java.util.*;public final class ExistingBlockEntities{public static final Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> BE=new HashMap<>();"
        "public static net.minecraft.world.level.block.entity.BlockEntity get(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return BE.get(p);}}",
    "com.yourname.radaraddon.radar.ScanContext": "import java.util.*;public final class ScanContext{public static final Map<net.minecraft.core.BlockPos,Long> SHIP=new HashMap<>();"
        "public static long ownShipId(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){Long s=SHIP.get(p);return s==null?0L:s;}}",
    "com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity": "public class RadarAntennaBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity{public boolean excl;public net.minecraft.core.BlockPos owner;"
        "public boolean isExclusive(){return excl;}public boolean isOwner(net.minecraft.core.BlockPos c){return c.equals(owner);}}",
    "com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity": "public class TrackingRadarBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity{public net.minecraft.core.BlockPos bound;"
        "public net.minecraft.core.BlockPos getBoundAntennaPos(){return bound;}}",
    "com.yourname.radaraddon.radar.AntennaIndex": "import java.util.*;public final class AntennaIndex{public static final double REMOTE_RANGE=10000.0;public record Entry(net.minecraft.core.BlockPos pos,long shipId,String callsign){}"
        "public static final List<Entry> E=new ArrayList<>();public static final Map<net.minecraft.core.BlockPos,com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity> ANT=new HashMap<>();"
        "public static Iterable<Entry> entries(net.minecraft.world.level.Level l){return E;}"
        "static double d2(net.minecraft.core.BlockPos a,net.minecraft.core.BlockPos b){double x=a.getX()-b.getX(),y=a.getY()-b.getY(),z=a.getZ()-b.getZ();return x*x+y*y+z*z;}"
        "public static double worldDist(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos a,net.minecraft.core.BlockPos b){return Math.sqrt(d2(a,b));}"
        "public static boolean inWorldRange(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos a,net.minecraft.core.BlockPos b){return d2(a,b)<=96*96;}"
        "public static com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity getIfPresent(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return ANT.get(p);}}",
    "com.yourname.radaraddon.radar.AntennaBindOps": "import java.util.*;public final class AntennaBindOps{public enum Mode{UNBIND,SHARE,EXCL}"
        "public enum Result{NONE(0),OK(1),DENY_IFF(2),DENY_RANGE(3),BUSY(4),LOST(5),NOT_FOUND(6),TAKEN(7);public final byte id;Result(int i){id=(byte)i;}}"
        "public static final Map<Long,Integer> IFF=new HashMap<>();public static final List<String> CALLS=new ArrayList<>();public static Result NEXT=Result.OK;"
        "public static com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity FCR;static net.minecraft.core.BlockPos grant;"
        "public static boolean iffAllows(net.minecraft.server.level.ServerLevel sl,net.minecraft.core.BlockPos c,net.minecraft.core.BlockPos d,net.minecraft.server.level.ServerPlayer p,boolean remote){"
        "long a=com.yourname.radaraddon.radar.ScanContext.ownShipId(sl,c),b=com.yourname.radaraddon.radar.ScanContext.ownShipId(sl,d);if(a==b&&a!=0)return true;if(a==0&&b==0&&!remote)return true;"
        "int ia=IFF.getOrDefault(a,0),ib=IFF.getOrDefault(b,0);return ia!=0&&ia==ib;}"
        "public static <T> T withConsoleGrant(net.minecraft.core.BlockPos c,java.util.function.Supplier<T> op){grant=c;try{return op.get();}finally{grant=null;}}"
        "public static Result apply(net.minecraft.server.level.ServerPlayer p,net.minecraft.core.BlockPos c,net.minecraft.core.BlockPos d,Mode m){CALLS.add(m+\":-\"+(c.equals(grant)?\"@grant\":\"\"));"
        "if(NEXT==Result.OK&&m==Mode.UNBIND)FCR.bound=null;return NEXT;}"
        "public static Result applyByCallsign(net.minecraft.server.level.ServerPlayer p,net.minecraft.core.BlockPos c,String cs,Mode m){CALLS.add(m+\":\"+cs+(c.equals(grant)?\"@grant\":\"\"));"
        "if(NEXT==Result.OK)for(com.yourname.radaraddon.radar.AntennaIndex.Entry e:com.yourname.radaraddon.radar.AntennaIndex.E)if(e.callsign().equals(cs))FCR.bound=e.pos();return NEXT;}}",
    "com.yourname.radaraddon.console.ConsoleSeats": "import java.util.*;public final class ConsoleSeats{public static final Set<net.minecraft.server.level.ServerPlayer> SEATED=new HashSet<>();"
        "public static boolean isSeatedAt(net.minecraft.server.level.ServerPlayer p,net.minecraft.core.BlockPos c){return SEATED.contains(p);}}",
    "com.yourname.radaraddon.console.ConsoleFireControl": "public final class ConsoleFireControl{public net.minecraft.core.BlockPos fcr;public net.minecraft.core.BlockPos fcrPos(){return fcr;}}",
    "com.yourname.radaraddon.console.ConsoleCoreBlockEntity": "import java.util.*;public class ConsoleCoreBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity{public final Set<net.minecraft.core.BlockPos> members=new HashSet<>();"
        "public final ConsoleFireControl fc=new ConsoleFireControl();public Set<net.minecraft.core.BlockPos> members(){return members;}public ConsoleFireControl fireControl(){return fc;}"
        "public net.minecraft.core.BlockPos bound;public net.minecraft.core.BlockPos getBoundAntennaPos(){return bound;}}",
    "com.yourname.radaraddon.console.ConsolePanelBlockEntity": "public class ConsolePanelBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity{public final ConsolePanelParts parts=new ConsolePanelParts();"
        "public net.minecraft.core.BlockPos core;public int dirty,changed;public ConsolePanelParts parts(){return parts;}public net.minecraft.core.BlockPos corePos(){return core;}"
        "public void markPartDirty(int c){dirty++;}public void setChanged(){changed++;}public net.minecraft.core.BlockPos getBlockPos(){return null;}}",
}

HARNESS = r'''
package com.yourname.radaraddon.console;
import com.yourname.radaraddon.radar.*;import com.yourname.radaraddon.block.entity.*;import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;import net.minecraft.nbt.CompoundTag;import net.minecraft.server.level.*;import java.util.*;
public class AntChecks {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 static void dish(String cs,int x,long ship){BlockPos p=new BlockPos(x,64,0);AntennaIndex.E.add(new AntennaIndex.Entry(p,ship,cs));AntennaIndex.ANT.put(p,new RadarAntennaBlockEntity());ScanContext.SHIP.put(p,ship);}
 static List<String> names(List<ConsoleAntChoice> l){List<String> o=new ArrayList<>();for(ConsoleAntChoice c:l)o.add(c.callsign());return o;}
 public static void main(String[] a){
  ServerLevel sl=new ServerLevel();BlockPos fcrPos=new BlockPos(0,64,0),corePos=new BlockPos(0,64,5);ScanContext.SHIP.put(fcrPos,7L);ScanContext.SHIP.put(corePos,7L);
  TrackingRadarBlockEntity fcr=new TrackingRadarBlockEntity();ExistingBlockEntities.BE.put(fcrPos,fcr);AntennaBindOps.FCR=fcr;
  AntennaBindOps.IFF.put(7L,1234);AntennaBindOps.IFF.put(9L,1234);AntennaBindOps.IFF.put(11L,4321);
  dish("BRAVO",2000,9);dish("OWN1",5,7);dish("ENEMY",1500,11);dish("FAR",12000,9);dish("BRAVO2",800,9);dish("TAKEN",100,9);
  RadarAntennaBlockEntity taken=AntennaIndex.ANT.get(new BlockPos(100,64,0));taken.excl=true;taken.owner=new BlockPos(9,9,9);
  // ---- A candidates
  List<ConsoleAntChoice> ch=ConsoleAntPanel.choices(sl,fcrPos);
  req(names(ch).equals(List.of("OWN1","BRAVO2","BRAVO")),"own ship first, then distance; enemy IFF / >10 km / exclusive-other dropped: "+names(ch));
  req(ch.get(0).own()&&!ch.get(1).own(),"own flag");
  taken.owner=fcrPos;req(names(ConsoleAntPanel.choices(sl,fcrPos)).contains("TAKEN"),"our own exclusive dish stays listed");taken.owner=new BlockPos(9,9,9);
  List<ConsoleAntChoice> many=new ArrayList<>();for(int i=0;i<12;i++)many.add(new ConsoleAntChoice(new BlockPos(i,0,0),"D"+(11-i),i==11,100+i));
  List<ConsoleAntChoice> r=ConsoleAntPanel.rank(many);req(r.size()==ConsoleAntPanel.MAX&&r.get(0).callsign().equals("D0")&&r.get(1).callsign().equals("D11"),"cap 8, own first: "+names(r));
  req(ConsoleAntPanel.eligible(true,true,false,9999)&&!ConsoleAntPanel.eligible(false,true,false,1)&&!ConsoleAntPanel.eligible(true,false,false,1)&&!ConsoleAntPanel.eligible(true,true,true,1)&&!ConsoleAntPanel.eligible(true,true,false,10001),"eligibility");
  req(ConsoleAntPanel.selected(ch,5)==null&&ConsoleAntPanel.selected(ch,-1)==null&&ConsoleAntPanel.selected(ch,1).callsign().equals("BRAVO2"),"selected index");
  // ---- B display
  ConsoleCoreBlockEntity core=new ConsoleCoreBlockEntity();ExistingBlockEntities.BE.put(corePos,core);core.fc.fcr=fcrPos;
  ConsolePanelBlockEntity panel=new ConsolePanelBlockEntity();panel.core=corePos;BlockPos panelPos=new BlockPos(1,64,5);ExistingBlockEntities.BE.put(panelPos,panel);core.members.add(panelPos);core.members.add(new BlockPos(2,64,5));
  ConsolePart part=panel.parts().place(ConsolePartTypes.ANT_PANEL,0,0,2,1,"ANT");req(part!=null,"placed");
  ServerPlayer op=new ServerPlayer();
  ConsoleAntPanel.refreshAll(sl,core,fcrPos);CompoundTag s=part.state;
  req(s.getByte("Count")==3&&s.getString("Name").equals("OWN1")&&s.getString("Bound").isEmpty()&&!s.getBoolean("Remote"),"refresh: 3 candidates, OWN1 shown, nothing bound");
  int d0=panel.dirty;ConsoleAntPanel.refreshAll(sl,core,fcrPos);req(panel.dirty==d0,"refresh writes only on change");
  req(part.type.write(s,ConsoleAct.KNOB_TO,2,1),"knob to 2");ConsoleAntPanel.onAct(sl,panel,part,op,ConsoleAct.KNOB_TO);
  req(s.getString("Name").equals("BRAVO")&&s.getByte("Msg")==0,"knob shows BRAVO");
  // ---- C buttons
  part.type.write(s,ConsoleAct.PRESS,ConsoleAntMsg.BTN_SHR,2);ConsoleAntPanel.onAct(sl,panel,part,op,ConsoleAct.PRESS);
  req(AntennaBindOps.CALLS.equals(List.of("SHARE:BRAVO@grant"))&&s.getByte("Msg")==ConsoleAntMsg.OK,"not seated (standing at the panel): SHR works: "+AntennaBindOps.CALLS);
  AntennaBindOps.CALLS.clear();part.type.serverSettle(s,100);ConsoleSeats.SEATED.add(op);
  part.type.write(s,ConsoleAct.PRESS,ConsoleAntMsg.BTN_SHR,101);ConsoleAntPanel.onAct(sl,panel,part,op,ConsoleAct.PRESS);
  req(AntennaBindOps.CALLS.equals(List.of("SHARE:BRAVO@grant")),"SHR = share-bind BRAVO by callsign under the console grant: "+AntennaBindOps.CALLS);
  req(s.getByte("Msg")==ConsoleAntMsg.OK&&s.getString("Bound").equals("BRAVO")&&s.getBoolean("Remote")&&part.type.read(s,"remote")==1f&&part.type.read(s,"bound")==1f,"bound to B's dish: BOUND + REMOTE lamps (RF REMOTE)");
  // ---- D results
  part.type.serverSettle(s,200);AntennaBindOps.NEXT=AntennaBindOps.Result.BUSY;part.type.write(s,ConsoleAct.PRESS,ConsoleAntMsg.BTN_EXC,201);ConsoleAntPanel.onAct(sl,panel,part,op,ConsoleAct.PRESS);
  req(AntennaBindOps.CALLS.get(1).equals("EXCL:BRAVO@grant")&&s.getByte("Msg")==ConsoleAntMsg.BUSY&&s.getString("Bound").equals("BRAVO"),"EXC refused BUSY: shown, binding unchanged");
  part.type.write(s,ConsoleAct.KNOB_TO,0,202);ConsoleAntPanel.onAct(sl,panel,part,op,ConsoleAct.KNOB_TO);req(s.getByte("Msg")==0&&s.getString("Name").equals("OWN1"),"knob clears the result");
  AntennaBindOps.NEXT=AntennaBindOps.Result.OK;part.type.serverSettle(s,300);part.type.write(s,ConsoleAct.PRESS,ConsoleAntMsg.BTN_SHR,301);ConsoleAntPanel.onAct(sl,panel,part,op,ConsoleAct.PRESS);
  req(s.getString("Bound").equals("OWN1")&&!s.getBoolean("Remote"),"own dish: BOUND, not REMOTE");
  part.type.serverSettle(s,400);part.type.write(s,ConsoleAct.PRESS,ConsoleAntMsg.BTN_CLR,401);ConsoleAntPanel.onAct(sl,panel,part,op,ConsoleAct.PRESS);
  req(AntennaBindOps.CALLS.get(AntennaBindOps.CALLS.size()-1).equals("UNBIND:-@grant")&&s.getString("Bound").isEmpty()&&part.type.read(s,"bound")==0f,"CLR = unbind under grant");
  // ---- E no FCR / follow the FCR
  fcr.bound=new BlockPos(2000,64,0);ConsoleAntPanel.refreshAll(sl,core,fcrPos);req(s.getString("Bound").equals("BRAVO")&&s.getBoolean("Remote"),"refresh follows a binding made in the FCR's own GUI");
  core.fc.fcr=null;part.type.serverSettle(s,500);part.type.write(s,ConsoleAct.PRESS,ConsoleAntMsg.BTN_SHR,501);int calls=AntennaBindOps.CALLS.size();ConsoleAntPanel.onAct(sl,panel,part,op,ConsoleAct.PRESS);
  req(AntennaBindOps.CALLS.size()==calls&&s.getByte("Msg")==ConsoleAntMsg.NO_FCR&&s.getString("Name").isEmpty()&&s.getByte("Count")==0,"no FCR: NO FCR, nothing sent");
  s.putByte("Msg",(byte)0);ConsoleAntPanel.refreshAll(sl,core,null);req(s.getString("Bound").isEmpty()&&s.getByte("Msg")==ConsoleAntMsg.NO_FCR,"unbound seat: lamps dark, window shows NO FCR without a press");
  core.fc.fcr=fcrPos;ConsoleAntPanel.refreshAll(sl,core,fcrPos);req(s.getByte("Msg")==0,"FCR found again: NO FCR cleared");
  // ---- F FC-5: the core itself is the fire-control radar -> the window shows the core's own dish
  core.fc.fcr=corePos;core.bound=new BlockPos(5,64,0);ConsoleAntPanel.refreshAll(sl,core,corePos);
  req(s.getString("Bound").equals("OWN1")&&!s.getBoolean("Remote")&&s.getByte("Msg")==0,"core as FCR: BOUND shows the core's own dish: "+s.getString("Bound"));
  core.bound=null;ConsoleAntPanel.refreshAll(sl,core,corePos);req(s.getString("Bound").isEmpty()&&part.type.read(s,"bound")==0f,"core without a dish: BOUND dark");
  // ---- G FC-6 ANT CTL (IN ctl): default / old saves = fire control drives the dish; any ANT CTL down releases it
  req(part.state.getBoolean("Ctl")&&ConsoleAntPanel.dishControl(part.state),"new ANT part: Ctl on");
  {CompoundTag old=part.state.copy();old.remove("Ctl");req(ConsoleAntPanel.dishControl(old),"old save without Ctl = drives the dish");}
  req(ConsolePartPorts.dflt(part,"ctl")==1f&&ConsolePartPorts.dflt(part,"bound")==0f,"cable removed -> ctl back to 1 (drives), other ports 0");
  req(ConsoleAntPanel.dishControl(sl,core),"all ANT CTL up: fire control drives the dish");
  req(part.type.setInput(part.state,"ctl",0f)&&!ConsoleAntPanel.dishControl(part.state)&&!ConsoleAntPanel.dishControl(sl,core),"ANT CTL down (IN ctl 0): released");
  req(!part.type.setInput(part.state,"ctl",0f),"same value: no change");
  req(part.type.setInput(part.state,"ctl",1f)&&ConsoleAntPanel.dishControl(sl,core),"back up: drives again");
  System.out.println("ANT OK "+n+" checks");
 }
}
'''

MUTATIONS = {
    "remote first": ("console/ConsoleAntPanel.java", "Comparator.comparing((ConsoleAntChoice c) -> !c.own())", "Comparator.comparing((ConsoleAntChoice c) -> c.own())"),
    "exclusive ignored": ("console/ConsoleAntPanel.java", "return present && iffOk && !exclusiveOther && dist <= AntennaIndex.REMOTE_RANGE;", "return present && iffOk && dist <= AntennaIndex.REMOTE_RANGE;"),
    "iff ignored": ("console/ConsoleAntPanel.java", "if (!eligible(ant != null, AntennaBindOps.iffAllows(sl, fcr, e.pos(), null, remote), exclOther, d)) continue;", "if (!eligible(ant != null, true, exclOther, d)) continue;"),
    "no grant": ("console/ConsoleAntPanel.java", "r = AntennaBindOps.withConsoleGrant(fcr, () -> AntennaBindOps.applyByCallsign(player, fcr, sel.callsign(), mode));", "r = AntennaBindOps.applyByCallsign(player, fcr, sel.callsign(), mode);"),
    "exc as share": ("console/ConsoleAntPanel.java", "AntennaBindOps.Mode mode = btn == BTN_EXC ? AntennaBindOps.Mode.EXCL : AntennaBindOps.Mode.SHARE;", "AntennaBindOps.Mode mode = AntennaBindOps.Mode.SHARE;"),
    "remote never": ("console/ConsoleAntPanel.java", "        if (sa != 0L || sb != 0L) return sa == sb;\n", "        if (sa != 0L || sb != 0L) return true;\n"),
    "knob keeps result": ("console/ConsoleAntPanel.java", "if (action == ConsoleAct.KNOB_TO) s.putByte(\"Msg\", (byte) ConsoleAntMsg.NONE);", ""),
    "no-fcr hint never shown": ("console/ConsoleAntPanel.java", "int want = fcr == null ? ConsoleAntMsg.NO_FCR :", "int want = fcr == null ? part.state.getByte(\"Msg\") :"),
    "core dish ignored": ("console/ConsoleAntPanel.java", "be instanceof ConsoleCoreBlockEntity c ? c.getBoundAntennaPos()", "be instanceof ConsoleCoreBlockEntity c ? null"),
    "ctl default off": ("console/ConsoleAntPanel.java", "return !s.contains(\"Ctl\") || s.getBoolean(\"Ctl\");", "return s.getBoolean(\"Ctl\");"),
    "any-ctl ignored": ("console/ConsoleAntPanel.java", "if (part.type == ConsolePartTypes.ANT_PANEL && !dishControl(part.state)) return false;", ""),
    "always dirty": ("console/ConsoleAntPanel.java", "                if (changed) {\n                    panel.markPartDirty(part.cell);", "                if (true) {\n                    panel.markPartDirty(part.cell);"),
}


def tree(mutations=None):
    t = fx.real_tree()
    for k, v in STUBS.items():
        t.add(k, v)
    mutations = mutations or {}
    for rel in REAL:
        t.real(rel, None, mutations.get(rel))
    t.files["com/yourname/radaraddon/console/AntChecks.java"] = HARNESS
    return t


def sources_ok():
    ops = (fx.JAVA / fx.PKG / "radar/AntennaBindOps.java").read_text(encoding="utf-8")
    act = (fx.JAVA / fx.PKG / "console/ConsoleActServer.java").read_text(encoding="utf-8")
    fc = (fx.JAVA / fx.PKG / "console/ConsoleFireControl.java").read_text(encoding="utf-8")
    bad = []
    if "if (cp.equals(CONSOLE_GRANT.get())) return true;" not in ops:
        bad.append("AntennaBindOps.operatesConsole lacks the console grant")
    if "CONSOLE_GRANT.remove()" not in ops:
        bad.append("console grant not cleared")
    if "ConsoleAntPanel.onAct(asl, panel, part, player, p.action());" not in act:
        bad.append("ConsoleActServer does not hand ant_panel acts to ConsoleAntPanel")
    if "ConsoleAntPanel.refreshAll(" not in fc:
        bad.append("fire-control tick does not refresh ant panels")
    return bad


def main():
    if "--mutate" in sys.argv:
        killed = 0
        for label, (rel, old, new) in MUTATIONS.items():
            ok, out = fx.compile_run(tree({rel: (old, new)}), "com.yourname.radaraddon.console.AntChecks")
            killed += not ok
            tail = [ln for ln in out.strip().splitlines() if "AssertionError" in ln or "COMPILE" in ln][:1]
            print(f"  mutation {label}: {'KILLED' if not ok else 'SURVIVED'} {' '.join(tail)[:150]}")
        print(f"MUTATION-KILLED {killed}/{len(MUTATIONS)}")
        sys.exit(0 if killed == len(MUTATIONS) else 3)
    bad = sources_ok()
    if bad:
        print("FAIL sources: " + "; ".join(bad))
        sys.exit(1)
    ok, out = fx.compile_run(tree(), "com.yourname.radaraddon.console.AntChecks")
    print(out.strip()[-3000:])
    if not ok:
        sys.exit(1)
    print("PASS console ant (candidates/display/seat/grant/results/remote/refresh; live Minecraft NOT_RUN)")


if __name__ == "__main__":
    main()
