"""PL-008 D6 (TK-007 §4.4 / §11 / §17): console manual templates, layout snapshot repair, layout record, carried core data.

Compiles the REAL ConsoleTemplate (JSON -> blueprint + validation), ConsoleTemplates (loader), ConsoleBlueprint (layout NBT,
rotation), ConsoleBuild (place / wire / repair / paste), ConsoleTemplatePacket (console packet 1) and the whole console core /
panel / part / graph layer on the test_console_members fake world (extended with block states). The world-editing glue
(ConsoleBuildWorld: Minecraft setBlock / canBeReplaced) is replaced by a fake ConsoleBuildSite that overwrites BLINDLY, so any
"never overwrite" or "all-or-nothing" guarantee checked here comes from ConsoleBuild itself. Gson comes from a local jar.

  A  the shipped data/radaraddon/console_templates/search_operator.json: loads, 8 panels + 4 frames + 2 seats, every TK-007 4.2
     IN port wired (set.sector_w included), every OUT port wired, range = 6-detent knob, sector/azimuth = hand wheels
  B  template validation rejects (format, kind, disconnected, overlap, bounds, unknown type/port, from IN / to OUT, fan-in,
     type mismatch, cycle, > 6 CRT, > 128 parts, > 32 panels, > 192 cables, seat not facing a panel, bad state field)
  C  one-click placement on empty ground (north and east facing cores): blocks, parts, cables, seats, inputs after a tick
  D  TEMPLATE_SPACE: one occupied / unloaded cell -> nothing placed, blocker untouched; LIMIT: 32 panels -> nothing placed
  E  re-placing on a finished console changes nothing (SAME slots, parts kept, cables idempotent)
  F  wire-only: cut console rewired; player-built console matched by label then by type order; occupied IN port not stolen
  G  repair from the snapshot after blocks are blown away (panels, parts with state, cables, seat), blocked cell skipped;
     a missing chair alone freezes the snapshot; "set as intact" adopts a deliberately smaller console
  H  layout record: current layout -> paste on another core (same / rotated facing), round trip equal, never overwrites
  I  core item carried data: break + place back restores all cables; placed elsewhere -> repair rebuilds from the carried Layout
  J  packet 1 codec (4 ops, size, every truncation, bad op / id), feedback codes 14..16 / 24..30
Nothing here runs Minecraft: "stub harness passes", never "game verified".
Run: python tools/ai/test_console_template.py [--old] [--mutate]
"""
import glob
import json
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

import console_fixtures as fx
import test_console_members as tm

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon/console'
TEMPLATE_JSON = ROOT / 'src/main/resources/data/radaraddon/console_templates/search_operator.json'
FC_JSON = ROOT / 'src/main/resources/data/radaraddon/console_templates/fire_control.json'
BASE_REV = 'b6dd3b45'  # feat/pl008-int head when D6 started (D3b merged): no ConsoleTemplate / ConsoleBuild
PROD = tm.PROD + ['ConsoleTemplate', 'ConsoleTemplates', 'ConsoleBuild', 'ConsoleBuildSite']


def gson_jar():
    env = os.environ.get('GSON_JAR')
    if env and Path(env).is_file():
        return env
    pats = ['/opt/gradle*/lib/gson-*.jar', '/opt/apache-maven*/lib/gson-*.jar',
            str(Path.home() / '.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar'),
            str(Path.home() / '.m2/repository/com/google/code/gson/gson/*/gson-*.jar')]
    for p in pats:
        hits = sorted(h for h in glob.glob(p) if 'sources' not in h)
        if hits:
            return hits[-1]
    raise SystemExit('FAIL no gson jar (set GSON_JAR)')


STUBS = dict(tm.STUBS)
_SL = 'net/minecraft/server/level/ServerLevel.java'
STUBS[_SL] = STUBS[_SL].replace(
    'public void clear(BlockPos p){kinds.remove(p);bes.remove(p);}}',
    'public final Map<BlockPos,net.minecraft.world.level.block.state.BlockState> states=new HashMap<>();'
    'public void clear(BlockPos p){kinds.remove(p);bes.remove(p);states.remove(p);}}')
assert 'states' in STUBS[_SL]
STUBS.update({
    # block states carry facing (desk: orientation) so the layout snapshot round-trips like vanilla NbtUtils
    'net/minecraft/nbt/NbtUtils.java': '''package net.minecraft.nbt;public class NbtUtils{public static CompoundTag writeBlockState(net.minecraft.world.level.block.state.BlockState s){
CompoundTag t=new CompoundTag();t.putString("Name",s.name());String n=s.name();CompoundTag p=new CompoundTag();String f=s.facing().name().toLowerCase();
if(n.endsWith("console_panel_desk")){p.putString("facing","up");p.putString("orientation",f);}else if(!n.endsWith("console_frame")&&n.startsWith("radaraddon:"))p.putString("facing",f);
if(!p.isEmpty())t.put("Properties",p);return t;}}''',
    'com/yourname/radaraddon/console/ConsoleWorld.java': '''package com.yourname.radaraddon.console;import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;import net.minecraft.world.level.block.state.BlockState;import java.util.function.Function;
public final class ConsoleWorld{
public static Function<BlockPos,ConsoleNodeKind> probe(Level level){ServerLevel s=(ServerLevel)level;return p->s.unloaded.contains(p)?ConsoleNodeKind.UNLOADED:s.kinds.getOrDefault(p,ConsoleNodeKind.NONE);}
public static BlockState stateIfLoaded(Level level,BlockPos p){ServerLevel s=(ServerLevel)level;if(s.unloaded.contains(p))return null;BlockState st=s.states.get(p);if(st!=null)return st;
ConsoleNodeKind k=s.kinds.getOrDefault(p,ConsoleNodeKind.NONE);return new BlockState(k==ConsoleNodeKind.NONE?"minecraft:air":"radaraddon:"+k.name().toLowerCase());}
public static net.minecraft.core.Direction seatFacing(Level level,BlockPos p){ServerLevel s=(ServerLevel)level;if(s.unloaded.contains(p))return null;BlockState st=s.states.get(p);return st!=null&&st.name().equals("radaraddon:console_seat")?st.facing():null;}
public static ConsoleCoreBlockEntity core(Level level,BlockPos p){ServerLevel s=(ServerLevel)level;return !s.unloaded.contains(p)&&s.bes.get(p) instanceof ConsoleCoreBlockEntity c&&!c.isRemoved()?c:null;}
public static ConsolePanelBlockEntity panel(Level level,BlockPos p){ServerLevel s=(ServerLevel)level;return !s.unloaded.contains(p)&&s.bes.get(p) instanceof ConsolePanelBlockEntity c&&!c.isRemoved()?c:null;}}''',
    # loader base class (Minecraft data pack plumbing)
    'net/minecraft/resources/ResourceLocation.java': 'package net.minecraft.resources;public class ResourceLocation{final String p;public ResourceLocation(String n,String p){this.p=p;}public String getPath(){return p;}}',
    'net/minecraft/server/packs/resources/ResourceManager.java': 'package net.minecraft.server.packs.resources;public interface ResourceManager{}',
    'net/minecraft/util/profiling/ProfilerFiller.java': 'package net.minecraft.util.profiling;public interface ProfilerFiller{}',
    'net/minecraft/server/packs/resources/SimpleJsonResourceReloadListener.java': '''package net.minecraft.server.packs.resources;
public abstract class SimpleJsonResourceReloadListener{public SimpleJsonResourceReloadListener(com.google.gson.Gson g,String dir){}
protected abstract void apply(java.util.Map<net.minecraft.resources.ResourceLocation,com.google.gson.JsonElement> m,ResourceManager rm,net.minecraft.util.profiling.ProfilerFiller p);}''',
    # fake ConsoleBuildSite: overwrites BLINDLY when asked (the builder alone must avoid occupied cells)
    'com/yourname/radaraddon/console/FakeSite.java': '''package com.yourname.radaraddon.console;import net.minecraft.core.BlockPos;import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.block.state.BlockState;import java.util.*;
public class FakeSite implements ConsoleBuildSite{public final ServerLevel w;public final ConsoleCoreBlockEntity core;public final List<BlockPos> placedAt=new ArrayList<>();public int refreshes;
public FakeSite(ServerLevel w,ConsoleCoreBlockEntity c){this.w=w;core=c;}
public static BlockState stateFor(ConsoleBlueprint.Piece p){return new BlockState("radaraddon:"+p.kind().path,p.dir()==null?Direction.NORTH:p.dir());}
public Slot slot(BlockPos p,ConsoleBlueprint.Piece want){if(w.unloaded.contains(p))return Slot.UNLOADED;BlockState s=w.states.get(p);if(s==null&&!w.kinds.containsKey(p))return Slot.FREE;
return stateFor(want).equals(s)?Slot.SAME:Slot.BLOCKED;}
public boolean place(BlockPos p,ConsoleBlueprint.Piece want){BlockState st=stateFor(want);
 if(want.kind()==ConsoleBlueprint.Kind.SEAT){w.states.put(p,st);placedAt.add(p);return seatRegister(p,want.dir());}
 if(ConsoleMembers.judge(p,want.kind().node(),ConsoleWorld.probe(w))!=ConsolePlaceVerdict.OK)return false;
 w.states.put(p,st);if(want.kind().panel()){ConsolePanelBlockEntity be=new ConsolePanelBlockEntity(p,st);be.setLevel(w);w.put(p,ConsoleNodeKind.PANEL,be);}else w.put(p,ConsoleNodeKind.FRAME,null);
 placedAt.add(p);return true;}
/** same rule as ConsoleSeats.placed: a powered panel of this core faces the chair -> register (<= 4) */
boolean seatRegister(BlockPos seat,Direction f){for(int[] c:ConsoleSeatRules.panelCandidates(f.getStepX(),f.getStepZ())){BlockPos q=seat.offset(c[0],c[1],c[2]);
 ConsolePanelBlockEntity pe=ConsoleWorld.panel(w,q);BlockState s=w.states.get(q);if(pe==null||s==null||!core.getBlockPos().equals(pe.corePos()))continue;
 boolean desk=s.name().endsWith("desk");Direction n=desk?Direction.UP:s.facing();
 if(!ConsoleSeatRules.faces(desk?ConsolePanelKind.DESK:ConsolePanelKind.WALL,n.getStepX(),n.getStepY(),n.getStepZ(),f.getStepX(),f.getStepZ(),c[1]))continue;
 BlockPos k=core.getBlockPos();return ConsoleSeatRules.add(core.rawSeats(),seat.getX()-k.getX(),seat.getY()-k.getY(),seat.getZ()-k.getZ())!=ConsoleSeatRules.FULL;}
 return false;}
public void refreshMembers(){refreshes++;core.recomputeMembers(w);}}''',
})

PROBE = r'''
import com.yourname.radaraddon.console.*;
import com.google.gson.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import java.nio.file.*;
import java.util.*;

public class Probe {
 static int n; static void ok(boolean v, String why){ n++; if(!v) throw new AssertionError(why); }
 static BlockPos p(int x,int y,int z){ return new BlockPos(x,y,z); }
 static ServerLevel world;
 static ConsoleCoreBlockEntity core(BlockPos q, Direction f){ BlockState s=new BlockState("radaraddon:console_core",f); ConsoleCoreBlockEntity b=new ConsoleCoreBlockEntity(q,s); b.setLevel(world); world.put(q,ConsoleNodeKind.CORE,b); world.states.put(q,s); return b; }
 static void tick(ConsoleCoreBlockEntity c){ world.gameTime++; ConsoleCoreBlockEntity.serverTick(world,c.getBlockPos(),c.getBlockState(),c); }
 static void ticks(ConsoleCoreBlockEntity c,int k){ for(int i=0;i<k;i++) tick(c); }
 static JsonObject json(String s){ return JsonParser.parseString(s).getAsJsonObject(); }
 static ConsoleTemplate tpl(String id,String s){ return ConsoleTemplate.parse(id,json(s)); }
 static String rejects(String s){ try{ tpl("bad",s); return null; }catch(IllegalArgumentException e){ return e.getMessage()==null?"":e.getMessage(); } }
 static ConsolePanelBlockEntity panelAt(BlockPos q){ return ConsoleWorld.panel(world,q); }
 static ConsolePart partLabeled(ConsoleCoreBlockEntity c,String label){ for(BlockPos m:c.members()){ ConsolePanelBlockEntity pe=panelAt(m); if(pe==null) continue; for(ConsolePart pt:pe.parts().list()) if(pt.label.equals(label)) return pt; } return null; }
 static BlockPos panelOf(ConsoleCoreBlockEntity c,ConsolePart part){ for(BlockPos m:c.members()){ ConsolePanelBlockEntity pe=panelAt(m); if(pe!=null&&pe.parts().list().contains(part)) return m; } return null; }
 static Set<String> coreEnds(ConsoleCoreBlockEntity c,boolean in){ Set<String> s=new TreeSet<>(); for(ConsoleCable k:c.graph().cables()){ ConsoleCableEnd e=in?k.in():k.out(); if(e.core()) s.add(e.port()); } return s; }
 static ConsoleCable inboundCore(ConsoleCoreBlockEntity c,String id){ ConsoleCorePorts.Spec s=ConsoleCorePorts.byId(id); return c.graph().inbound(ConsoleCableEnd.core(s.face(),s.cell(),id)); }
 static void blowUp(BlockPos q){ world.clear(q); }
 /** layout blocks as a set; part State dropped (evaluation writes Video / meter values after the snapshot) */
 static Set<String> blockSet(CompoundTag lay){ Set<String> s=new TreeSet<>(); ListTag b=lay.getList("Blocks",10); for(int i=0;i<b.size();i++){ CompoundTag t=b.getCompound(i).copy(); ListTag ps=t.getList("Parts",10); for(int k=0;k<ps.size();k++) ps.getCompound(k).remove("State"); s.add(t.toString()); } return s; }

 public static void main(String[] a) throws Exception {
  Map<String,String> fx=new LinkedHashMap<>();
  for(String line:Files.readAllLines(Paths.get(a[1]))){ int i=line.indexOf('\t'); fx.put(line.substring(0,i), line.substring(i+1)); }

  // ================= A: the shipped search operator template
  Map<String,JsonElement> files=new LinkedHashMap<>(); files.put("search_operator", JsonParser.parseString(Files.readString(Paths.get(a[0]))));
  files.put("broken", JsonParser.parseString("{\"format\":2}"));
  boolean hasFc=a.length>2&&Files.exists(Paths.get(a[2]));
  if(hasFc)files.put("fire_control", JsonParser.parseString(Files.readString(Paths.get(a[2]))));
  Map<String,ConsoleTemplate> loaded=ConsoleTemplates.load(files);
  ok(loaded.containsKey("search_operator") && !loaded.containsKey("broken"), "loader keeps the good template, skips the broken one");
  ok(com.yourname.radaraddon.RadarAddonLog.LINES.stream().anyMatch(l->l.contains("template broken rejected")), "broken template logged once with reason");
  ConsoleTemplate so=loaded.get("search_operator"); ConsoleBlueprint bp=so.blueprint;
  ok(bp.coreFacing==Direction.NORTH && bp.panelCount()==8 && bp.frameCount()==4 && bp.seats.size()==2, "search operator: 8 panels + 4 frames + 2 seats: "+bp.panelCount()+"/"+bp.frameCount());
  ok(bp.partCount()==40 && bp.cables.size()==32, "40 parts, 32 cables: "+bp.partCount()+"/"+bp.cables.size());
  ok(ConsoleTemplates.BUILTIN.contains("search_operator"), "manual lists search_operator");
  if(hasFc&&ConsoleCorePorts.byId("ext.fc_fire")!=null){ // FC-1 火控席模板
   ConsoleTemplate fc=loaded.get("fire_control");
   ok(fc!=null,"fire_control template loads and validates");
   ConsoleBlueprint fb=fc.blueprint;
   ok(fb.panelCount()==8&&fb.frameCount()==4&&fb.seats.size()==1&&fb.partCount()==42&&fb.cables.size()==43,"fire_control (FC-1..3 + FC-4 ANT + FC-6 ANT CTL): 8 panels + 4 frames + 1 seat, 42 parts, 43 cables (one part-to-part): "+fb.panelCount()+"/"+fb.frameCount()+"/"+fb.partCount()+"/"+fb.cables.size());
   Set<String> fcIn=new TreeSet<>(),fcOut=new TreeSet<>(),fcAll=new TreeSet<>();
   for(ConsoleCable c:fb.cables){if(c.in().core())fcIn.add(c.in().port());if(c.out().core())fcOut.add(c.out().port());}
   for(ConsoleCorePorts.Spec sp:ConsoleCorePorts.all())if(sp.face()==ConsoleCorePorts.FACE_EXT)fcAll.add(sp.id());
   Set<String> wired=new TreeSet<>(fcIn);wired.addAll(fcOut);
   ok(wired.containsAll(fcAll)&&fcAll.size()==16,"fire_control wires all 16 ext.fc_* ports: missing "+diff(fcAll,wired));
   if(ConsoleCorePorts.byId("ext.fc_man")!=null){Set<String> fc2=new TreeSet<>(List.of("ext.fc_man","ext.fc_az_rate","ext.fc_el_rate","ext.fc_gate","ext.fc_sel","ext.fc_ttg","ext.fc_hit","ext.fc_miss","ext.fc_in_gate","out.video_fc"));
    ok(wired.containsAll(fc2)||(fcIn.containsAll(fc2.stream().filter(x->!ConsoleCorePorts.byId(x).output()).toList())&&fcOut.containsAll(fc2.stream().filter(x->ConsoleCorePorts.byId(x).output()).toList())),"fire_control wires the FC-2 ports: missing "+diff(fc2,wired));
    Set<String> w2=new TreeSet<>(fcIn);w2.addAll(fcOut);ok(w2.containsAll(fc2),"FC-2 ports wired: missing "+diff(fc2,w2));}
   ok(ConsoleTemplates.BUILTIN.contains("fire_control"),"manual lists fire_control");}
  Set<String> ins=new TreeSet<>(), outs=new TreeSet<>(), allIn=new TreeSet<>(), allOut=new TreeSet<>();
  for(ConsoleCable c:bp.cables){ if(c.in().core()) ins.add(c.in().port()); if(c.out().core()) outs.add(c.out().port()); }
  for(ConsoleCorePorts.Spec s:ConsoleCorePorts.all()) if(s.face()!=ConsoleCorePorts.FACE_EXT&&!s.id().startsWith("ext.")&&!s.id().equals("out.video_fc")) (s.output()?allOut:allIn).add(s.id()); // ext.fc_* / 火控画面属火控席模板
  ok(ins.equals(allIn) && allIn.size()==16, "every TK-007 4.2 IN port is wired (16): missing "+diff(allIn,ins));
  allOut.remove("out.video_e"); // A4 追加的 E 显视频不属第一期搜索员模板
  ok(outs.equals(allOut) && allOut.size()==14, "every OUT port is wired (14): missing "+diff(allOut,outs));
  ok(ins.contains("set.sector_w"), "set.sector_w wired (unwired = 10 deg, D3b note)");
  // what drives range / sector / azimuth
  Map<String,String> driver=new HashMap<>(); Map<String,CompoundTag> driverState=new HashMap<>();
  for(ConsoleCable c:bp.cables){ if(!c.in().core()||c.out().core()) continue; ConsoleBlueprint.Piece pc=bp.blockAt(c.out().dx(),c.out().dy(),c.out().dz());
   for(int i=0;i<pc.parts().size();i++){ ConsolePart pt=ConsolePart.fromNbt(pc.parts().getCompound(i)); if(pt.cell==c.out().code()){ driver.put(c.in().port(),pt.type.id); driverState.put(c.in().port(),pt.state); } } }
  ok("knob".equals(driver.get("set.range")) && driverState.get("set.range").getByte("Detents")==6, "set.range <- 6-detent knob");
  ok("wheel".equals(driver.get("set.sector_ctr")) && "wheel".equals(driver.get("set.sector_w")) && "wheel".equals(driver.get("set.az_mark")), "sector centre / width / azimuth mark <- hand wheels");
  ok("toggle2".equals(driver.get("set.pwr")) && driverState.get("set.pwr").getByte("Pos")==1 && driverState.get("set.tx").getByte("Pos")==1, "creative template starts with PWR/TX switched on (only templates may, invariant 2)");
  ok(driverState.get("set.sector_w").getFloat("Ang")>=10 && driverState.get("set.sector_w").getFloat("Ang")<=75, "sector width wheel starts inside 10..75");
  int crts=0; for(ConsoleBlueprint.Piece pc:bp.blocks) for(int i=0;i<pc.parts().size();i++) if(ConsolePart.fromNbt(pc.parts().getCompound(i)).type.isCrt()) crts++;
  ok(crts==3, "PPI + A + B scopes");
  for(ConsoleBlueprint.Piece s:bp.seats) ok(ConsoleTemplate.seatPanel(bp.blocks,s)!=null, "seat faces a template panel");

  // ================= B: validation rejects (fixtures generated by the python side)
  for(Map.Entry<String,String> e:fx.entrySet()){
   String[] kv=e.getKey().split("\\|",2); String expect=kv[1];
   String msg=rejects(e.getValue());
   if(expect.equals("OK")) ok(msg==null, "fixture "+kv[0]+" should parse: "+msg);
   else ok(msg!=null && msg.contains(expect), "fixture "+kv[0]+" rejected with '"+expect+"': got "+msg);
  }

  // ================= C: one-click placement on empty ground
  world=new ServerLevel();
  BlockPos c0=p(0,64,0); ConsoleCoreBlockEntity core=core(c0,Direction.NORTH);
  FakeSite site=new FakeSite(world,core);
  ConsoleBuild.Result r=ConsoleBuild.apply(world,core,site,bp,ConsoleBuild.Mode.TEMPLATE);
  ok(r.ok() && r.blocks()==14 && r.parts()==40 && r.cables()==32 && r.skipped()==0, "template placed: "+r);
  ok(r.arg().equals("14,40,32,0"), "feedback arg blocks,parts,cables,skipped");
  ok(core.members().size()==12 && core.panelCount()==8 && core.frameCount()==4, "members after placement: "+core.members().size());
  ok(core.rawSeats().size()==2, "both seats registered with the core");
  ok(world.states.get(c0.offset(-1,1,0)).name().equals("radaraddon:console_panel_slant") && world.states.get(c0.offset(-1,1,0)).facing()==Direction.NORTH, "upper row = 30-degree slant at (-1,1,0) facing north (A3 trapezoid, user 10-30)");
  ok(world.states.get(c0.offset(-2,0,-1)).name().endsWith("console_panel_desk") && world.states.get(c0.offset(-2,0,-1)).facing()==Direction.SOUTH, "desk orientation south");
  ConsolePart ppi=partLabeled(core,"PPI");
  ok(ppi!=null && ppi.type==ConsolePartTypes.CRT_PPI && ppi.w==3 && ppi.h==3, "3x3 PPI placed");
  ok(core.graph().size()==32, "32 cables in the core graph");
  ok(!core.layout().isEmpty() && core.layout().getList("Blocks",10).size()==12 && core.layout().getList("Cables",10).size()==32
     && core.layout().getList("Seats",10).size()==2, "snapshot advanced once, complete (12 blocks, 32 cables, 2 seats)");
  ticks(core,3);
  ConsoleCoreInputs in=core.inputs();
  ok(in.bool("set.pwr") && in.bool("set.tx") && in.connected("set.sector_w"), "after a tick PWR/TX on via the template toggles");
  ok(Math.abs(in.value("set.range")-3)<1e-6 && Math.abs(in.value("set.sector_w")-45)<1e-3, "range detent 3, sector width 45: "+in.value("set.range")+"/"+in.value("set.sector_w"));
  ok(core.graph().size()==32, "no cable dropped by evaluation (all ports resolve)");
  ConsolePart crtB=partLabeled(core,"B-SCOPE"); ok(crtB.type==ConsolePartTypes.CRT_B && crtB.state.getByte("Video")==ConsoleCorePorts.VIDEO_B, "B scope receives video kind B after evaluation");
  ok(ppi.state.getByte("Video")==ConsoleCorePorts.VIDEO_PPI, "PPI receives video kind PPI");
  // east-facing core: everything rotated clockwise (north -> east: (x,z) -> (-z,x))
  BlockPos c1=p(100,64,0); ConsoleCoreBlockEntity east=core(c1,Direction.EAST);
  ConsoleBuild.Result re=ConsoleBuild.apply(world,east,new FakeSite(world,east),bp,ConsoleBuild.Mode.TEMPLATE);
  ok(re.ok() && re.blocks()==14 && re.cables()==32, "east core placed: "+re);
  ok(world.states.get(c1.offset(1,0,-1))!=null && world.states.get(c1.offset(1,0,-1)).name().endsWith("desk") && world.states.get(c1.offset(1,0,-1)).facing()==Direction.WEST,
     "desk (-1,0,-1) -> (1,0,-1), orientation south -> west");
  ok(world.states.get(c1.offset(0,1,-1)).facing()==Direction.EAST, "wall (-1,1,0) -> (0,1,-1) facing east");
  ok(world.states.get(c1.offset(2,0,-2))!=null && world.states.get(c1.offset(2,0,-2)).name().endsWith("seat") && world.states.get(c1.offset(2,0,-2)).facing()==Direction.WEST, "seat rotated with its facing");
  ok(east.rawSeats().size()==2 && east.members().size()==12, "rotated seats register and members complete");

  // ================= D: TEMPLATE_SPACE / LIMIT -> all or nothing
  BlockPos c2=p(0,64,100); ConsoleCoreBlockEntity cs=core(c2,Direction.NORTH);
  BlockPos blocker=c2.offset(-2,1,0); world.states.put(blocker,new BlockState("minecraft:stone")); world.kinds.put(blocker,ConsoleNodeKind.NONE);
  FakeSite s2=new FakeSite(world,cs);
  ConsoleBuild.Result rs=ConsoleBuild.apply(world,cs,s2,bp,ConsoleBuild.Mode.TEMPLATE);
  ok(rs.code()==ConsoleFeedbackPacket.TEMPLATE_SPACE && rs.arg().equals("1"), "one occupied cell -> TEMPLATE_SPACE arg 1: "+rs);
  ok(s2.placedAt.isEmpty() && cs.graph().isEmpty() && s2.refreshes==0, "nothing placed, nothing wired");
  ok(world.states.get(blocker).name().equals("minecraft:stone"), "blocker untouched (never overwrite)");
  world.clear(blocker); world.unloaded.add(c2.offset(-4,0,-1));
  rs=ConsoleBuild.apply(world,cs,s2,bp,ConsoleBuild.Mode.TEMPLATE);
  ok(rs.code()==ConsoleFeedbackPacket.TEMPLATE_SPACE && s2.placedAt.isEmpty(), "unloaded cell -> TEMPLATE_SPACE");
  world.unloaded.clear();
  // a seat cell occupied counts too
  BlockPos seatBlock=c2.offset(-2,0,-2); world.states.put(seatBlock,new BlockState("minecraft:stone"));
  ok(ConsoleBuild.apply(world,cs,s2,bp,ConsoleBuild.Mode.TEMPLATE).code()==ConsoleFeedbackPacket.TEMPLATE_SPACE && s2.placedAt.isEmpty(), "occupied seat cell -> TEMPLATE_SPACE");
  world.states.remove(seatBlock);
  // 30 panels already on the console -> +8 would exceed 32
  BlockPos c3=p(0,64,200); ConsoleCoreBlockEntity cl=core(c3,Direction.NORTH);
  for(int i=1;i<=30;i++){ BlockPos q=c3.offset(i,0,0); BlockState st=new BlockState("radaraddon:console_panel_wall",Direction.NORTH); ConsolePanelBlockEntity pe=new ConsolePanelBlockEntity(q,st); pe.setLevel(world); world.put(q,ConsoleNodeKind.PANEL,pe); world.states.put(q,st); }
  tick(cl); ok(cl.panelCount()==30, "30 panels already");
  FakeSite s3=new FakeSite(world,cl);
  ok(ConsoleBuild.apply(world,cl,s3,bp,ConsoleBuild.Mode.TEMPLATE).code()==ConsoleFeedbackPacket.LIMIT && s3.placedAt.isEmpty(), "32-panel limit -> LIMIT, nothing placed");
  // too many parts already (124 + 40 > 128)
  int put=0; for(int i=1;i<=30&&put<124;i++){ ConsolePanelBlockEntity pe=panelAt(c3.offset(i,0,0)); for(int k=0;k<16&&put<124;k++,put++) pe.parts().place(ConsolePartTypes.LAMP,k%4,k/4,1,1,null); }
  // trim panels to free the 32-limit but keep parts high: remove 10 empty-ish panels at the far end
  for(int i=21;i<=30;i++) world.clear(c3.offset(i,0,0)); cl.markMembersDirty(); tick(cl);
  ok(ConsoleBuild.apply(world,cl,s3,bp,ConsoleBuild.Mode.TEMPLATE).code()==ConsoleFeedbackPacket.LIMIT && s3.placedAt.isEmpty(), "128-part limit -> LIMIT, nothing placed");

  // ================= E: placing again on the finished console changes nothing
  int before=core.graph().size();
  ConsoleBuild.Result again=ConsoleBuild.apply(world,core,new FakeSite(world,core),bp,ConsoleBuild.Mode.TEMPLATE);
  ok(again.ok() && !again.changed() && again.skipped()==0 && core.graph().size()==before, "re-place = no-op: "+again);

  // ================= F: wire-only
  core.graph().clear(); ticks(core,2);
  ok(!core.inputs().bool("set.pwr") && core.graph().isEmpty(), "cables cut: radar input off");
  ConsoleBuild.Result rw=ConsoleBuild.wire(world,core,bp);
  ok(rw.ok() && rw.cables()==32 && rw.skipped()==0, "wire-only reconnects 32: "+rw);
  ticks(core,2); ok(core.inputs().bool("set.pwr"), "wired again: power on");
  ok(ConsoleBuild.wire(world,core,bp).cables()==0, "wire-only twice: idempotent");
  // player-built console: parts on other panels/cells, two labelled like the template, the rest unlabelled
  world=new ServerLevel();
  BlockPos c4=p(0,64,0); ConsoleCoreBlockEntity pb=core(c4,Direction.NORTH);
  ConsolePanelBlockEntity[] row=new ConsolePanelBlockEntity[3];
  for(int i=0;i<3;i++){ BlockPos q=c4.offset(i+1,0,0); BlockState st=new BlockState("radaraddon:console_panel_wall",Direction.NORTH); row[i]=new ConsolePanelBlockEntity(q,st); row[i].setLevel(world); world.put(q,ConsoleNodeKind.PANEL,row[i]); world.states.put(q,st); }
  // labels deliberately against type order: plain type order would give set.pwr the TX toggle (lower cell first)
  ConsolePart myTx=row[0].parts().place(ConsolePartTypes.TOGGLE2,2,0,1,1,"TX");
  ConsolePart myPwr=row[0].parts().place(ConsolePartTypes.TOGGLE2,3,3,1,1,"PWR");
  ConsolePart anon=row[1].parts().place(ConsolePartTypes.TOGGLE2,0,0,1,1,null);
  ConsolePart myPpi=row[2].parts().place(ConsolePartTypes.CRT_PPI,0,0,3,3,null);
  tick(pb);
  ConsoleBuild.Result rp=ConsoleBuild.wire(world,pb,bp);
  ok(rp.ok() && rp.cables()>=4, "player-built console gets wired: "+rp);
  ConsoleCable pwrIn=inboundCore(pb,"set.pwr"), txIn=inboundCore(pb,"set.tx");
  ok(pwrIn!=null && pwrIn.out().code()==myPwr.cell && pwrIn.out().dx()==1, "set.pwr <- the toggle labelled PWR (label match beats order)");
  ok(txIn!=null && txIn.out().code()==myTx.cell, "set.tx <- the toggle labelled TX");
  ConsoleCable tws=inboundCore(pb,"set.tws"); ok(tws!=null && tws.out().dx()==2 && tws.out().code()==anon.cell, "unlabelled toggle taken in type order for the next toggle port");
  ok(pb.graph().inbound(ConsoleCableEnd.part(c4,row[2].getBlockPos(),myPpi.cell,"video"))!=null, "PPI video wired by type");
  // occupied IN port is not stolen
  ConsoleBuild.Result rp2=ConsoleBuild.wire(world,pb,bp);
  ok(rp2.cables()==0 && inboundCore(pb,"set.pwr").out().code()==myPwr.cell, "second wire run keeps existing cables");

  // ================= G: repair from the snapshot
  world=new ServerLevel();
  BlockPos c5=p(0,64,0); ConsoleCoreBlockEntity rc=core(c5,Direction.NORTH);
  ok(ConsoleBuild.apply(world,rc,new FakeSite(world,rc),bp,ConsoleBuild.Mode.TEMPLATE).ok(), "repair scene built");
  ConsolePart ppiBefore=partLabeled(rc,"PPI"); ppiBefore.state.putFloat("Bright",0.35f); panelAt(c5.offset(-2,1,0)).partsChanged();
  ticks(rc,2);
  CompoundTag snap=rc.layout();
  ok(snap.getList("Blocks",10).size()==12, "snapshot complete before damage");
  blowUp(c5.offset(-2,1,0)); blowUp(c5.offset(-1,0,-1)); blowUp(c5.offset(-3,0,0)); blowUp(c5.offset(-2,0,-2));
  rc.markMembersDirty(); ticks(rc,2);
  ok(rc.members().size()==9 && rc.graph().size()<32, "damage: 3 blocks gone, cables on them dropped: "+rc.members().size()+"/"+rc.graph().size());
  ok(rc.layout().getList("Blocks",10).size()==12 && rc.layout().getList("Cables",10).size()==32, "snapshot stays at the last intact version");
  ok(!rc.captureLayoutIfIntact(world), "damaged console does not advance the snapshot (seat missing included)");
  BlockPos stone=c5.offset(-3,0,0); world.states.put(stone,new BlockState("minecraft:stone"));   // someone filled the frame hole
  FakeSite rs5=new FakeSite(world,rc);
  ConsoleBuild.Result rr=ConsoleBuild.apply(world,rc,rs5,ConsoleBlueprint.fromLayout(rc.layout(),null),ConsoleBuild.Mode.REPAIR);
  ok(rr.ok() && rr.blocks()==3 && rr.skipped()==1, "repair: 2 panels + seat back, blocked frame skipped: "+rr);
  ok(world.states.get(stone).name().equals("minecraft:stone") && !rs5.placedAt.contains(stone), "repair never overwrites the stone");
  ConsolePart ppiAfter=partLabeled(rc,"PPI");
  ok(ppiAfter!=null && ppiAfter.w==3 && Math.abs(ppiAfter.state.getFloat("Bright")-0.35f)<1e-6, "PPI back with its saved brightness");
  ok(partLabeled(rc,"PWR")!=null && partLabeled(rc,"PWR").state.getByte("Pos")==1, "desk parts back with switch positions");
  ok(rc.graph().size()==32, "all 32 cables back (the wall row still bridges the hole): "+rc.graph().size());
  ok(rc.rawSeats().size()==2, "seat back and registered");
  world.states.remove(stone);
  ConsoleBuild.Result rr2=ConsoleBuild.apply(world,rc,new FakeSite(world,rc),ConsoleBlueprint.fromLayout(rc.layout(),null),ConsoleBuild.Mode.REPAIR);
  ok(rr2.ok() && rr2.blocks()==1 && rr2.skipped()==0, "second repair fills the freed frame cell: "+rr2);
  ticks(rc,2);
  ok(rc.members().size()==12 && blockSet(rc.layout()).equals(blockSet(snap)), "intact again: snapshot advances and equals the pre-damage blocks");
  // only the chair destroyed: blocks intact, but the snapshot must still not advance (it would forget the seat)
  CompoundTag withSeat=rc.layout(); blowUp(c5.offset(-3,0,-2)); rc.markMembersDirty(); ticks(rc,2);
  ok(!rc.captureLayoutIfIntact(world) && rc.layout().getList("Seats",10).equals(withSeat.getList("Seats",10)), "missing chair alone keeps the snapshot (with both seats)");
  ConsoleBuild.Result rseat=ConsoleBuild.apply(world,rc,new FakeSite(world,rc),ConsoleBlueprint.fromLayout(rc.layout(),null),ConsoleBuild.Mode.REPAIR);
  ok(rseat.ok() && rseat.blocks()==1 && rseat.parts()==0 && rseat.cables()==0 && world.states.get(c5.offset(-3,0,-2)).facing()==Direction.SOUTH, "repair puts the chair back: "+rseat);
  // the player removes a panel on purpose and confirms the new layout ("set as intact")
  blowUp(c5.offset(-4,1,0)); rc.markMembersDirty(); ticks(rc,2);
  ok(rc.layout().getList("Blocks",10).size()==12 && rc.saveLayoutNow(world) && rc.layout().getList("Blocks",10).size()==11, "set-as-intact makes the smaller console the new snapshot");
  ConsoleBuild.Result rnone=ConsoleBuild.apply(world,rc,new FakeSite(world,rc),ConsoleBlueprint.fromLayout(rc.layout(),null),ConsoleBuild.Mode.REPAIR);
  ok(rnone.ok() && !rnone.changed(), "after set-as-intact, repair no longer rebuilds the removed panel: "+rnone);
  world.unloaded.add(c5.offset(-1,1,0)); rc.markMembersDirty(); ticks(rc,1);
  ok(!rc.saveLayoutNow(world), "set-as-intact refused while a member chunk is unloaded"); world.unloaded.clear(); rc.markMembersDirty(); ticks(rc,1);
  ConsoleBuild.Result refill=ConsoleBuild.apply(world,rc,new FakeSite(world,rc),bp,ConsoleBuild.Mode.TEMPLATE);
  ok(refill.ok() && refill.blocks()==1 && refill.parts()==3 && refill.cables()==3 && rc.graph().size()==32, "template on a partial console fills only the gap: "+refill);
  ok(ConsoleBuild.apply(world,rc,new FakeSite(world,rc),ConsoleBlueprint.fromLayout(new CompoundTag(),null),ConsoleBuild.Mode.REPAIR).code()==ConsoleFeedbackPacket.NO_LAYOUT,
     "no snapshot -> NO_LAYOUT");

  // ================= H: layout record (current layout -> paste elsewhere)
  CompoundTag rec=rc.buildLayout(world);
  ok(rec!=null && rec.getList("Blocks",10).size()==12 && rec.getList("Cables",10).size()==32 && rec.getList("Seats",10).size()==2, "record holds the whole console");
  BlockPos c6=p(300,64,0); ConsoleCoreBlockEntity dst=core(c6,Direction.NORTH);
  ConsoleBuild.Result rpz=ConsoleBuild.apply(world,dst,new FakeSite(world,dst),ConsoleBlueprint.fromLayout(rec,null),ConsoleBuild.Mode.PASTE);
  ok(rpz.ok() && rpz.blocks()==14 && rpz.parts()==40 && rpz.cables()==32, "paste on another core: "+rpz);
  CompoundTag rec2=dst.buildLayout(world);
  ok(blockSet(rec2).equals(blockSet(rec)) && rec2.getList("Cables",10).equals(rec.getList("Cables",10)) && rec2.getList("Seats",10).equals(rec.getList("Seats",10)),
     "layout round trip: pasted console records the identical layout");
  // rotated paste (south facing core) and back
  BlockPos c7=p(400,64,0); ConsoleCoreBlockEntity south=core(c7,Direction.SOUTH);
  ConsoleBuild.Result rso=ConsoleBuild.apply(world,south,new FakeSite(world,south),ConsoleBlueprint.fromLayout(rec,null),ConsoleBuild.Mode.PASTE);
  ok(rso.ok() && rso.blocks()==14 && rso.cables()==32 && south.members().size()==12, "paste on a south-facing core: "+rso);
  ok(world.states.get(c7.offset(1,1,0))!=null && world.states.get(c7.offset(1,1,0)).facing()==Direction.SOUTH, "wall (-1,1,0) -> (1,1,0) facing south");
  ConsoleBlueprint back=ConsoleBlueprint.fromLayout(south.buildLayout(world),null).rotatedTo(Direction.NORTH);
  ConsoleBlueprint orig=ConsoleBlueprint.fromLayout(rec,null);
  ok(pieceSet(back).equals(pieceSet(orig)) && new HashSet<>(back.cables).equals(new HashSet<>(orig.cables)), "rotate there and back = original pieces and cables");
  // paste never overwrites, keeps the rest
  BlockPos c8=p(500,64,0); ConsoleCoreBlockEntity dst2=core(c8,Direction.NORTH);
  BlockPos dirt=c8.offset(-4,1,0); world.states.put(dirt,new BlockState("minecraft:dirt"));
  FakeSite s8=new FakeSite(world,dst2);
  ConsoleBuild.Result rpd=ConsoleBuild.apply(world,dst2,s8,ConsoleBlueprint.fromLayout(rec,null),ConsoleBuild.Mode.PASTE);
  ok(rpd.ok() && rpd.blocks()==13 && !s8.placedAt.contains(dirt) && world.states.get(dirt).name().equals("minecraft:dirt"), "paste skips the dirt cell: "+rpd);
  ok(rpd.skipped()==1+3+3, "skipped = the cell + the 3 digit displays on that panel + their 3 cables: "+rpd.skipped());
  ok(dst2.graph().size()==29, "cables into the missing panel skipped, the other 29 wired: "+dst2.graph().size());
  ok(ConsoleBlueprint.quarterTurns(Direction.NORTH,Direction.EAST)==1 && ConsoleBlueprint.quarterTurns(Direction.EAST,Direction.NORTH)==3 && ConsoleBlueprint.quarterTurns(Direction.SOUTH,Direction.SOUTH)==0, "quarter turns");
  int[] xz=ConsoleBlueprint.rotateXZ(3,-1,1); ok(xz[0]==1 && xz[1]==3, "north->east (3,-1) -> (1,3)");
  ConsoleBlueprint r4=orig.rotatedTo(Direction.EAST).rotatedTo(Direction.SOUTH).rotatedTo(Direction.WEST).rotatedTo(Direction.NORTH);
  ok(pieceSet(r4).equals(pieceSet(orig)), "four quarter turns = identity");
  CompoundTag alien=rec.copy(); CompoundTag bad=new CompoundTag(); CompoundTag st=new CompoundTag(); st.putString("Name","minecraft:tnt"); bad.put("S",st); bad.putInt("DX",-9); alien.getList("Blocks",10).add(bad);
  List<String> warn=new ArrayList<>(); ok(ConsoleBlueprint.fromLayout(alien,warn).blocks.size()==12 && warn.size()==1, "foreign block in a layout item ignored (only console_* blocks are ever placed)");
  CompoundTag farAway=rec.copy(); CompoundTag fb=farAway.getList("Blocks",10).getCompound(0).copy(); fb.putInt("DX",5000); farAway.getList("Blocks",10).add(fb);
  List<String> warn2=new ArrayList<>(); ok(ConsoleBlueprint.fromLayout(farAway,warn2).blocks.size()==12 && warn2.size()==1, "hand-edited block 5000 away ignored");

  // ================= I: core item carried data
  world=new ServerLevel();
  BlockPos c9=p(0,64,0); ConsoleCoreBlockEntity dc=core(c9,Direction.NORTH);
  ok(ConsoleBuild.apply(world,dc,new FakeSite(world,dc),bp,ConsoleBuild.Mode.TEMPLATE).ok(), "drop scene built"); ticks(dc,2);
  CompoundTag carry=dc.carriedData();
  ok(carry!=null && carry.getList("Cables",10).size()==32 && carry.getCompound("Layout").getList("Blocks",10).size()==12, "core item carries 32 cables + layout");
  invokeBroken(dc); world.clear(c9);
  ok(panelAt(c9.offset(-1,1,0)).corePos()==null, "core broken: panels unpowered");
  ConsoleCoreBlockEntity back9=core(c9,Direction.NORTH);
  CompoundTag merged=back9.saveWithoutMetadata(); merged.merge(carry); back9.load(merged);    // vanilla BlockItem
  int warnBefore=(int)com.yourname.radaraddon.RadarAddonLog.LINES.stream().filter(l->l.contains("dropped")).count();
  ticks(back9,3);
  ok(back9.graph().size()==32 && back9.members().size()==12, "placed back: all 32 cables restored: "+back9.graph().size());
  ok(back9.inputs().bool("set.pwr") && Math.abs(back9.inputs().value("set.sector_w")-45)<1e-3, "restored cables drive the radar again");
  ok(com.yourname.radaraddon.RadarAddonLog.LINES.stream().filter(l->l.contains("dropped")).count()==warnBefore, "no cable dropped on restore");
  // placed somewhere else: cables cannot resolve (dropped), the carried Layout repairs the whole console there
  BlockPos far=p(0,64,50); ConsoleCoreBlockEntity moved=core(far,Direction.NORTH);
  CompoundTag m2=moved.saveWithoutMetadata(); m2.merge(carry); moved.load(m2); ticks(moved,2);
  ok(moved.graph().isEmpty() && !moved.layout().isEmpty(), "elsewhere: cables gone, carried layout kept");
  ConsoleBuild.Result rm=ConsoleBuild.apply(world,moved,new FakeSite(world,moved),ConsoleBlueprint.fromLayout(moved.layout(),null),ConsoleBuild.Mode.REPAIR);
  ok(rm.ok() && rm.blocks()==14 && rm.cables()==32, "repair at the new place rebuilds the console from the item's layout: "+rm);

  // ================= J: packet 1 codec + feedback codes
  for(int op=0;op<4;op++){
   ConsoleTemplatePacket pk=new ConsoleTemplatePacket(p(-12,70,33),op,op>=2?"":"search_operator");
   FriendlyByteBuf b=new FriendlyByteBuf(); ConsoleTemplatePacket.encode(pk,b); byte[] by=b.bytes();
   ok(by.length<=ConsoleTemplatePacket.MAX_BYTES, "packet 1 size "+by.length);
   ok(ConsoleTemplatePacket.decode(new FriendlyByteBuf(by)).equals(pk), "packet 1 round trip op "+op);
   for(int i=0;i<by.length;i++){ boolean rej=false; try{ ConsoleTemplatePacket.decode(new FriendlyByteBuf(Arrays.copyOf(by,i))); }catch(RuntimeException e){ rej=true; } ok(rej,"packet 1 truncated at "+i+" rejected"); }
  }
  ok(ConsoleTemplatePacket.MAX_BYTES==42, "max 42 B");
  ok(rejectsPk(4,"search_operator") && rejectsPk(-1,"search_operator") && rejectsPk(1,"") && rejectsPk(0,"") && rejectsPk(0,"Search") && rejectsPk(1,"a-b") && rejectsPk(2,"x y"), "bad op / template id rejected at decode");
  ok(!rejectsPk(2,"") && !rejectsPk(3,""), "repair / set-as-intact without template id accepted");
  for(int code:new int[]{14,15,16,24,25,26,27,28,29,30}) ok(!ConsoleFeedbackPacket.langKey(code).equals("console.err.unknown"), "feedback code "+code+" has a lang key");
  ok(ConsoleFeedbackPacket.isError(ConsoleFeedbackPacket.NO_LAYOUT) && ConsoleFeedbackPacket.isError(ConsoleFeedbackPacket.CREATIVE_ONLY) && ConsoleFeedbackPacket.isError(ConsoleFeedbackPacket.NO_TEMPLATE)
     && !ConsoleFeedbackPacket.isError(ConsoleFeedbackPacket.BUILT) && !ConsoleFeedbackPacket.isError(ConsoleFeedbackPacket.RECORDED), "error vs hint ranges");
  ok(ConsoleFeedbackPacket.TEMPLATE_SPACE==12 && ConsoleFeedbackPacket.langKey(12).equals("console.err.template_space"), "TEMPLATE_SPACE keeps TK code 12");

  System.out.println("PASS console template "+n+" assertions (A shipped template / B validation / C place / D space+limit / E idempotent / F wire / G repair / H record / I carried / J packet 1; live Minecraft NOT_RUN)");
 }
 static boolean rejectsPk(int op,String id){
  FriendlyByteBuf b=new FriendlyByteBuf(); b.writeBlockPos(new BlockPos(1,2,3)); b.writeByte(op); b.writeUtf(id,32);
  try{ ConsoleTemplatePacket.decode(new FriendlyByteBuf(b.bytes())); return false; }catch(RuntimeException e){ return true; }
 }
 static Set<String> pieceSet(ConsoleBlueprint b){ Set<String> s=new TreeSet<>(); for(ConsoleBlueprint.Piece p:b.blocks) s.add(p.dx()+","+p.dy()+","+p.dz()+","+p.kind()+","+p.dir()+","+p.parts()); for(ConsoleBlueprint.Piece p:b.seats) s.add("seat"+p.dx()+","+p.dy()+","+p.dz()+","+p.dir()); return s; }
 static Set<String> diff(Set<String> a,Set<String> b){ Set<String> d=new TreeSet<>(a); d.removeAll(b); return d; }
 static void invokeBroken(ConsoleCoreBlockEntity c){
  try{ var mth=ConsoleCoreBlockEntity.class.getDeclaredMethod("onBroken",ServerLevel.class); mth.setAccessible(true); mth.invoke(c,world); }
  catch(ReflectiveOperationException e){ throw new RuntimeException(e); }
 }
}
'''


def fixtures():
    """Template validation fixtures: name|expected-substring -> JSON (\"OK\" = must parse)."""
    base = json.loads(TEMPLATE_JSON.read_text(encoding='utf-8'))
    out = {}

    def case(name, expect, mutate):
        d = json.loads(json.dumps(base))
        mutate(d)
        out[f'{name}|{expect}'] = json.dumps(d)

    def wall_row(d, n):
        d['blocks'] = [{'id': f'w{i}', 'kind': 'wall', 'at': [-i, 0, 0], 'facing': 'north'} for i in range(1, n + 1)]
        d['parts'], d['cables'], d['seats'] = [], [], []

    case('shipped', 'OK', lambda d: None)
    case('format', 'format must be', lambda d: d.__setitem__('format', 2))
    case('kind', 'unknown block kind', lambda d: d['blocks'][0].__setitem__('kind', 'tnt'))
    case('core cell', 'position taken', lambda d: d['blocks'][0].__setitem__('at', [0, 0, 0]))
    case('disconnected', 'not connected to the core', lambda d: d['blocks'].append({'id': 'x', 'kind': 'wall', 'at': [-9, 0, 9], 'facing': 'north'}))
    case('overlap', 'overlaps', lambda d: d['parts'].append({'id': 'dup', 'on': 'd1', 'type': 'lamp', 'cell': [0, 3]}))
    case('bounds', 'out of bounds', lambda d: d['parts'].append({'id': 'ob', 'on': 'w4', 'type': 'wheel', 'cell': [3, 0]}))
    case('part type', 'unknown part type', lambda d: d['parts'].append({'id': 'pt', 'on': 'w4', 'type': 'laser', 'cell': [3, 0]}))
    case('part on frame', 'must name a panel', lambda d: d['parts'].append({'id': 'pf', 'on': 'f1', 'type': 'lamp', 'cell': [0, 0]}))
    case('port', 'has no port', lambda d: d['cables'].append({'from': 'pwr.nope', 'to': 'core.set.pwr'}))
    case('core port', 'unknown core port', lambda d: d['cables'].append({'from': 'pwr.on', 'to': 'core.set.warp'}))
    case('from IN', 'must be an OUT port', lambda d: d['cables'].__setitem__(0, {'from': 'core.set.pwr', 'to': 'pwr.on'}))
    case('to OUT', 'must be an IN port', lambda d: d['cables'].__setitem__(0, {'from': 'pwr.on', 'to': 'tx.on'}))
    case('fan-in', 'console.err.fanin', lambda d: d['cables'].append({'from': 'dlink.on', 'to': 'core.set.pwr'}))
    case('type', 'console.err.type_mismatch', lambda d: d['cables'].append({'from': 'pwr.on', 'to': 'pwr_ok.dim'}))

    def cycle(d):
        d['parts'] += [{'id': 't1', 'on': 'w4', 'type': 'terminal', 'cell': [3, 0], 'state': {'Type': 1}},
                       {'id': 't2', 'on': 'w4', 'type': 'terminal', 'cell': [2, 0], 'state': {'Type': 1}}]
        d['cables'] += [{'from': 't1.out', 'to': 't2.in'}, {'from': 't2.out', 'to': 't1.in'}]
    case('cycle', 'console.err.cycle', cycle)

    def crt7(d):
        for i, b in enumerate(['w1', 'w2', 'w3', 'w4']):
            pass
        d['blocks'] += [{'id': f'x{i}', 'kind': 'wall', 'at': [-i, 2, 0], 'facing': 'north'} for i in range(1, 5)]
        d['parts'] += [{'id': f'c{i}', 'on': f'x{i}', 'type': 'crt_b', 'cell': [0, 0]} for i in range(1, 5)]
    case('crt7', 'crt parts > 6', crt7)

    def parts129(d):
        wall_row(d, 9)
        d['parts'] = [{'id': f'l{k}', 'on': f'w{k // 16 + 1}', 'type': 'lamp', 'cell': [k % 4, (k // 4) % 4]} for k in range(129)]
    case('parts129', 'parts > 128', parts129)
    case('panels33', 'over panel/frame/depth limit', lambda d: wall_row(d, 33))
    case('panels32', 'OK', lambda d: wall_row(d, 32))

    def cables193(d):
        wall_row(d, 9)
        parts = []
        for k in range(20):
            parts.append({'id': f'tg{k}', 'on': f'w{k // 16 + 1}', 'type': 'toggle2', 'cell': [k % 4, (k // 4) % 4]})
        for k in range(20, 39):
            parts.append({'id': f'kn{k}', 'on': f'w{k // 16 + 1}', 'type': 'knob', 'cell': [k % 4, (k // 4) % 4]})
        for k in range(39, 127):
            parts.append({'id': f'lm{k}', 'on': f'w{k // 16 + 1}', 'type': 'lamp', 'cell': [k % 4, (k // 4) % 4]})
        parts.append({'id': 'crt', 'on': 'w9', 'type': 'crt_b', 'cell': [2, 2]})
        d['parts'] = parts
        cab = []
        lamps = [f'lm{k}' for k in range(39, 127)]
        for i, l in enumerate(lamps):
            cab.append({'from': f'tg{i % 20}.on', 'to': f'{l}.on'})
            cab.append({'from': f'kn{20 + i % 19}.val', 'to': f'{l}.dim'})
        for i, cp in enumerate(['set.pwr', 'set.tx', 'set.mti', 'set.tws', 'set.dlink']):
            cab.append({'from': f'tg{(i + 9) % 20}.on', 'to': f'core.{cp}'})
        for i, cp in enumerate(['set.gain', 'set.rng_mark', 'set.bright', 'set.freq', 'set.range', 'set.sector_ctr', 'set.sector_w', 'set.az_mark']):
            cab.append({'from': f'kn{20 + (i + 5) % 19}.val', 'to': f'core.{cp}'})
        cab += [{'from': 'core.out.video_b', 'to': 'crt.video'}, {'from': 'tg0.on', 'to': 'crt.mti'}, {'from': 'kn20.val', 'to': 'crt.bright'},
                {'from': 'kn21.val', 'to': 'crt.rng_mark'}, {'from': 'tg1.on', 'to': 'crt.iff'}, {'from': 'kn22.val', 'to': 'crt.az_mark'}]
        d['cables'] = cab
        assert len(cab) == 195, len(cab)
    case('cables193', 'console.err.limit', cables193)
    case('seat no panel', 'no template panel faces this seat', lambda d: d['seats'].append({'at': [3, 0, 3], 'facing': 'north'}))
    case('seat5', 'seats > 4', lambda d: d['seats'].extend({'at': [-1 - i, 0, -3], 'facing': 'south'} for i in range(3)))
    case('state field', 'has no field', lambda d: d['parts'][0].__setitem__('state', {'Warp': 1}))
    case('detents', 'Detents', lambda d: d['parts'][5].__setitem__('state', {'Detents': 1}))
    case('facing', 'expected north/south/west/east', lambda d: d['blocks'][5].__setitem__('facing', 'up'))
    case('dup part', 'duplicate id', lambda d: d['parts'].append(dict(d['parts'][0], cell=[3, 1])))
    return out


MUTATIONS = {
    'TEMPLATE_SPACE check off': ('console/ConsoleBuild.java',
                                 'if (blocked > 0) return Result.error(ConsoleFeedbackPacket.TEMPLATE_SPACE, blocked);', ''),
    'overwrite blocked cells': ('console/ConsoleBuild.java',
                                '                if (s == ConsoleBuildSite.Slot.FREE) {\n                    if (site.place(at(c, p), p)) blocks++;',
                                '                if (s != ConsoleBuildSite.Slot.SAME) {\n                    if (site.place(at(c, p), p)) blocks++;'),
    'rotation counter-clockwise': ('console/ConsoleBlueprint.java', 'rx = -rz;\n            rz = t;', 'rx = rz;\n            rz = -t;'),
    'wire: no label round': ('console/ConsoleBuild.java', 'case 1 -> !part.label.isEmpty() && part.label.equals(k.part.label);', 'case 1 -> false;'),
    'template: from may be IN': ('console/ConsoleTemplate.java',
                                 'if (!from.output()) throw new IllegalArgumentException(at + ": \\"from\\" must be an OUT port");', ''),
    'template: connectivity off': ('console/ConsoleTemplate.java', '        checkMembers(blocks);\n', ''),
    'desk orientation lost': ('console/ConsoleBlueprint.java', 'dir = horizontal(props.getString("orientation"));',
                              'dir = horizontal(props.getString("facing"));'),
    'packet op unchecked': ('console/ConsoleTemplatePacket.java',
                            'if (op < 0 || op >= OP_COUNT) throw new IllegalArgumentException("console template op " + op);', ''),
    'existing part not recognised': ('console/ConsoleBuild.java',
                                     '                    if (have != null && have.type == want.type && have.w == want.w && have.h == want.h) continue;\n', ''),
    'snapshot ignores seats': ('console/ConsoleCoreBlockEntity.java',
                               'if (ConsoleWorld.stateIfLoaded(sl, p) == null || ConsoleWorld.seatFacing(sl, p) == null) return false;', ''),
}


def build(out, mutate=None, rev=None):
    if out.exists():
        shutil.rmtree(out)
    for path, text in STUBS.items():
        f = out / 'src' / path
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text(text, encoding='utf-8')
    (out / 'src/Probe.java').write_text(PROBE, encoding='utf-8')
    prod = out / 'prod'
    for name in PROD:
        rel = f'console/{name}.java'
        text = fx.source(rel, rev)
        if text is None:
            return False, f'{rel} absent' + (f' on {rev}' if rev else '')
        if mutate and mutate[0] == rel:
            if mutate[1] not in text:
                raise AssertionError(f'mutation anchor missing in {rel}: {mutate[1]!r}')
            text = text.replace(mutate[1], mutate[2], 1)
        f = prod / rel
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text(text, encoding='utf-8')
    for name in tm.PROD_EXTRA:
        text = fx.source(f'{name}.java', rev)
        f = prod / f'{name}.java'
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text(text, encoding='utf-8')
    fixtures_file = out / 'fixtures.tsv'
    fixtures_file.write_text('\n'.join(f'{k}\t{v}' for k, v in fixtures().items()) + '\n', encoding='utf-8')
    gj = gson_jar()
    sources = [str(p) for p in (out / 'src').rglob('*.java')] + [str(p) for p in prod.rglob('*.java')]
    c = subprocess.run(['javac', '-encoding', 'UTF-8', '-nowarn', '-cp', gj, '-d', str(out / 'classes')] + sources,
                       capture_output=True, text=True)
    if c.returncode:
        return False, 'COMPILE\n' + c.stdout + c.stderr
    env = {k: v for k, v in os.environ.items() if k != 'JAVA_TOOL_OPTIONS'}
    r = subprocess.run(['java', '-ea', '-cp', str(out / 'classes') + os.pathsep + gj, 'Probe', str(TEMPLATE_JSON), str(fixtures_file), str(FC_JSON)],
                       capture_output=True, text=True, env=env, timeout=120)
    return r.returncode == 0, r.stdout + r.stderr


def main():
    if '--old' in sys.argv:
        with tempfile.TemporaryDirectory(prefix='console-tpl-old-') as d:
            ok, out = build(Path(d), rev=BASE_REV)
        print(('UNEXPECTED-PASS' if ok else 'EXPECTED-FAIL') + f' D6 on {BASE_REV}: ' + out.strip().splitlines()[-1][:160])
        sys.exit(2 if ok else 1)
    if '--mutate' in sys.argv:
        killed = 0
        for label, (rel, old, new) in MUTATIONS.items():
            with tempfile.TemporaryDirectory(prefix='console-tpl-mut-') as d:
                ok, out = build(Path(d), mutate=(rel, old, new))
            killed += 0 if ok else 1
            tail = [x for x in out.strip().splitlines() if x.strip() and 'Picked up' not in x][-1:]
            print(f"  mutation {label}: {'SURVIVED' if ok else 'KILLED'} {' '.join(tail)[:150]}")
        print(f'MUTATION-KILLED {killed}/{len(MUTATIONS)}')
        sys.exit(0 if killed == len(MUTATIONS) else 3)
    ok, out = build(ROOT / 'build/console-template-test')
    print('\n'.join(x for x in out.splitlines() if 'Picked up' not in x)[-4000:])
    sys.exit(0 if ok else 1)


if __name__ == '__main__':
    main()
