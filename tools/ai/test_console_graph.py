"""PL-008 D2b: the REAL ConsoleGraph / ConsoleCable / ConsoleSignal / ConsoleCorePorts / ConsolePartPorts / ConsoleCablePath
classes on a pure-Java fake host (TK-007 §3.2-3.5, §3.7, §9 test_console_graph).

Rules: type strict equality, OUT→IN only (click order free), fan-in 1, fan-out 8, 192 cables, same pair idempotent, cycle
rejected (only terminal chains can cycle; core OUT→part→core IN is NOT a cycle); evaluation: full pass every tick, order =
source-node topological order (not insertion order), deterministic, E pulse exactly one tick on the rising edge and shared by
fan-out, unconnected core IN = default, N clamped to the sink range, output parts written (lamp/meter/CRT video/terminal T
handle), changed flags; bad cables dropped at evaluate (part gone / terminal retyped / cycle in a hand-edited save), unloaded
panel skipped not dropped; NBT round trip with offsets, malformed entries dropped; wire codec limits; cable path + ray cut.
--old: classes absent on feat/pl008-int (adb5dfc6) -> EXPECTED-FAIL.  --mutate: each source mutation must make the harness fail.
"""
import sys
import console_fixtures as fx

HARNESS = r'''
import com.yourname.radaraddon.console.*;import net.minecraft.core.*;import net.minecraft.nbt.*;import net.minecraft.network.*;import java.util.*;
public class GraphChecks {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 static boolean near(double a,double b,double e){return Math.abs(a-b)<=e;}
 static final BlockPos CORE=new BlockPos(100,64,-20);
 /** fake world: parts keyed by (panel offset, anchor cell); panels may be "unloaded" */
 static class Host implements ConsoleGraphHost{
  final Map<Long,ConsolePart> parts=new HashMap<>();final Set<Long> unloadedPanels=new HashSet<>();final Map<String,Double> outs=new HashMap<>();
  final List<String> dropped=new ArrayList<>();final List<String> writes=new ArrayList<>();
  static long pk(int dx,int dy,int dz){return ((long)(dx+128)<<16)|((long)(dy+128)<<8)|(dz+128);}
  ConsolePart put(int dx,int dy,int dz,ConsolePartType t,int cx,int cy){ConsolePanelParts pp=new ConsolePanelParts();ConsolePart p=pp.place(t,cx,cy,t.w,t.h,null);parts.put(pk(dx,dy,dz)*16+p.cell,p);return p;}
  ConsolePart put(int dx,int dy,int dz,ConsolePartType t,int cx,int cy,int w,int h){ConsolePanelParts pp=new ConsolePanelParts();ConsolePart p=pp.place(t,cx,cy,w,h,null);parts.put(pk(dx,dy,dz)*16+p.cell,p);return p;}
  ConsolePort port(int dx,int dy,int dz,ConsolePart p,String id){return ConsolePartPorts.portOf(CORE,CORE.offset(dx,dy,dz),p,id);}
  ConsolePart partAt(ConsoleCableEnd e){return parts.get(pk(e.dx(),e.dy(),e.dz())*16+e.code());}
  public boolean unloaded(ConsoleCableEnd e){return !e.core()&&unloadedPanels.contains(pk(e.dx(),e.dy(),e.dz()));}
  public ConsolePort partPort(ConsoleCableEnd e){ConsolePart p=partAt(e);return p==null?null:ConsolePartPorts.portOf(CORE,CORE.offset(e.dx(),e.dy(),e.dz()),p,e.port());}
  public double readPart(ConsoleCableEnd e,ConsolePort port){ConsolePart p=partAt(e);if(p==null)return 0;return port.type()==ConsoleSignal.T?(double)p.type.readHandle(p.state,port.id()):p.type.read(p.state,port.id());}
  public void writePart(ConsoleCableEnd e,ConsolePort port,double v){ConsolePart p=partAt(e);if(p==null)return;boolean ch=port.type()==ConsoleSignal.T?p.type.setHandle(p.state,port.id(),(long)v):p.type.setInput(p.state,port.id(),(float)v);if(ch)writes.add(e.toString());}
  public double coreOut(ConsoleCorePorts.Spec s){return outs.getOrDefault(s.id(),(double)s.dflt());}
  public void dropped(ConsoleCable c,String why){dropped.add(why+": "+c);}
 }
 static ConsolePort core(String id){return ConsoleCorePorts.byId(id).port();}
 public static void main(String[] a){
  // ---- ConsoleSignal: append-only enum, same codes as ConsolePartPortSpec
  req(ConsoleSignal.B.ordinal()==ConsolePartPortSpec.SIG_B&&ConsoleSignal.N.ordinal()==ConsolePartPortSpec.SIG_N&&ConsoleSignal.E.ordinal()==ConsolePartPortSpec.SIG_E&&ConsoleSignal.V.ordinal()==ConsolePartPortSpec.SIG_V&&ConsoleSignal.T.ordinal()==ConsolePartPortSpec.SIG_T,"signal ordinals = port spec codes");
  req(ConsoleSignal.values().length==ConsolePartPortSpec.SIG_COUNT&&ConsoleSignal.D.ordinal()==5&&ConsoleSignal.P.ordinal()==6,"7 codes, D/P reserved at the end");
  req(ConsoleSignal.connectable(ConsoleSignal.T)&&!ConsoleSignal.connectable(ConsoleSignal.D)&&!ConsoleSignal.connectable(null),"only B/N/E/V/T wireable");
  Set<Integer> cols=new HashSet<>();for(ConsoleSignal s:ConsoleSignal.values())cols.add(s.body);req(cols.size()==ConsoleSignal.values().length,"every signal has its own body colour (A1 scheme A+ incl. dark violet T)");
  req(ConsoleSignal.V.ring!=0&&ConsoleSignal.V.width>ConsoleSignal.B.width,"V is the thick coax with amber rings");
  // ---- rules
  Host h=new Host();ConsoleGraph g=new ConsoleGraph();
  ConsolePart tog=h.put(1,0,0,ConsolePartTypes.TOGGLE2,0,0), tog2=h.put(1,0,0,ConsolePartTypes.TOGGLE2,1,0), knob=h.put(1,0,0,ConsolePartTypes.KNOB,2,0), lamp=h.put(2,0,0,ConsolePartTypes.LAMP,0,0);
  req(g.connect(h.port(1,0,0,tog,"on"),core("set.pwr"))==ConsoleFeedbackPacket.CONNECTED&&g.size()==1,"B OUT -> B IN connects");
  req(g.connect(core("set.pwr"),h.port(1,0,0,tog,"on"))==ConsoleFeedbackPacket.EXISTS&&g.size()==1,"same pair again (either click order) is idempotent");
  req(g.connect(h.port(1,0,0,knob,"val"),core("set.tx"))==ConsoleFeedbackPacket.TYPE_MISMATCH&&g.size()==1,"N -> B rejected: strict type equality, no implicit cast");
  req(g.connect(h.port(1,0,0,tog,"on"),h.port(1,0,0,tog2,"on"))==ConsoleFeedbackPacket.DIR_MISMATCH,"OUT -> OUT rejected");
  req(g.connect(core("set.pwr"),core("set.tx"))==ConsoleFeedbackPacket.DIR_MISMATCH,"IN -> IN rejected");
  req(g.connect(h.port(1,0,0,tog2,"on"),core("set.pwr"))==ConsoleFeedbackPacket.FANIN_FULL&&g.size()==1,"second cable into the same IN -> FANIN_FULL (cut first)");
  req(g.connect(core("set.mti"),h.port(1,0,0,tog,"on"))==ConsoleFeedbackPacket.CONNECTED,"IN clicked first then OUT connects");
  List<ConsolePart> lamps=new ArrayList<>();for(int i=0;i<9;i++)lamps.add(h.put(3+i,0,0,ConsolePartTypes.LAMP,0,0));
  for(int i=0;i<6;i++)req(g.connect(h.port(1,0,0,tog,"on"),h.port(3+i,0,0,lamps.get(i),"on"))==ConsoleFeedbackPacket.CONNECTED,"fan-out "+(i+3));
  req(g.fanOut(h.port(1,0,0,tog,"on").end())==8,"8 cables out of one port");
  req(g.connect(h.port(1,0,0,tog,"on"),h.port(9,0,0,lamps.get(6),"on"))==ConsoleFeedbackPacket.FANOUT_FULL&&g.fanOut(h.port(1,0,0,tog,"on").end())==8,"9th -> FANOUT_FULL");
  req(g.connect(h.port(1,0,0,knob,"val"),h.port(2,0,0,lamp,"dim"))==ConsoleFeedbackPacket.CONNECTED,"N knob -> lamp dim");
  // cycle: only terminal chains can loop; core OUT -> part -> core IN is not a loop
  ConsolePart ta=h.put(1,1,0,ConsolePartTypes.TERMINAL,0,0), tb=h.put(1,1,0,ConsolePartTypes.TERMINAL,1,0);
  req(g.connect(h.port(1,1,0,ta,"out"),h.port(1,1,0,ta,"in"))==ConsoleFeedbackPacket.CYCLE,"terminal to itself -> CYCLE");
  req(g.connect(h.port(1,1,0,ta,"out"),h.port(1,1,0,tb,"in"))==ConsoleFeedbackPacket.CONNECTED,"A -> B");
  req(g.connect(h.port(1,1,0,tb,"out"),h.port(1,1,0,ta,"in"))==ConsoleFeedbackPacket.CYCLE,"B -> A would loop -> CYCLE");
  req(g.connect(core("out.pwr_ok"),h.port(1,1,0,ta,"in"))==ConsoleFeedbackPacket.CONNECTED&&g.connect(h.port(1,1,0,tb,"out"),core("set.dlink"))==ConsoleFeedbackPacket.CONNECTED,"core OUT -> terminal chain -> core IN is allowed (core is source+sink, not a node)");
  // limit 192
  ConsoleGraph big=new ConsoleGraph();Host hb=new Host();int made=0;
  outer: for(int t=0;t<30;t++){ConsolePart tg=hb.put(1,0,t,ConsolePartTypes.TOGGLE2,0,0);for(int l=0;l<8;l++){ConsolePart lp=hb.put(2,l,t,ConsolePartTypes.LAMP,0,0);int r=big.connect(hb.port(1,0,t,tg,"on"),hb.port(2,l,t,lp,"on"));if(made<192){req(r==ConsoleFeedbackPacket.CONNECTED,"cable "+made);made++;}else{req(r==ConsoleFeedbackPacket.LIMIT&&big.size()==192,"193rd -> LIMIT");break outer;}}}
  req(big.size()==ConsoleGraph.MAX_CABLES&&ConsoleGraph.MAX_CABLES==192,"192 cap");
  // ---- evaluation: topological order, not insertion order (chain inserted sink-first)
  Host he=new Host();ConsoleGraph ge=new ConsoleGraph();
  ConsolePart sw=he.put(1,0,0,ConsolePartTypes.TOGGLE2,0,0), t1=he.put(1,0,0,ConsolePartTypes.TERMINAL,1,0), t2=he.put(1,0,0,ConsolePartTypes.TERMINAL,2,0), t3=he.put(2,0,0,ConsolePartTypes.TERMINAL,0,0);
  req(ge.connect(he.port(2,0,0,t3,"out"),core("set.pwr"))==0&&ge.connect(he.port(1,0,0,t2,"out"),he.port(2,0,0,t3,"in"))==0&&ge.connect(he.port(1,0,0,t1,"out"),he.port(1,0,0,t2,"in"))==0&&ge.connect(he.port(1,0,0,sw,"on"),he.port(1,0,0,t1,"in"))==0,"chain built sink first");
  sw.state.putByte("Pos",(byte)1);
  ConsoleCoreInputs in=ge.evaluate(he);
  req(in.bool("set.pwr")&&in.connected("set.pwr")&&t3.state.getFloat("Val")==1f,"one tick carries the level through 3 terminals (topological order)");
  int[] o1=ge.order();req(o1==ge.order(),"order cached until the graph changes");
  req(o1.length==4&&o1[0]==3&&o1[1]==2&&o1[2]==1&&o1[3]==0,"order = reverse of insertion here: "+Arrays.toString(o1));
  req(in.changed("set.pwr")&&in.changedCount()>0,"first evaluate marks ports changed (primed)");
  in=ge.evaluate(he);req(in.bool("set.pwr")&&!in.changed("set.pwr")&&in.changedCount()==0,"steady state: nothing changed");
  sw.state.putByte("Pos",(byte)0);in=ge.evaluate(he);req(!in.bool("set.pwr")&&in.changed("set.pwr")&&in.changedCount()==1&&t1.state.getFloat("Val")==0f,"switch off propagates, exactly one port changed");
  // determinism: another insertion order, same result each tick
  Host hd=new Host();ConsoleGraph gd=new ConsoleGraph();
  ConsolePart swd=hd.put(1,0,0,ConsolePartTypes.TOGGLE2,0,0), u1=hd.put(1,0,0,ConsolePartTypes.TERMINAL,1,0), u2=hd.put(1,0,0,ConsolePartTypes.TERMINAL,2,0), u3=hd.put(2,0,0,ConsolePartTypes.TERMINAL,0,0);
  gd.connect(hd.port(1,0,0,swd,"on"),hd.port(1,0,0,u1,"in"));gd.connect(hd.port(1,0,0,u1,"out"),hd.port(1,0,0,u2,"in"));gd.connect(hd.port(1,0,0,u2,"out"),hd.port(2,0,0,u3,"in"));gd.connect(hd.port(2,0,0,u3,"out"),core("set.pwr"));
  swd.state.putByte("Pos",(byte)1);sw.state.putByte("Pos",(byte)1);
  for(int k=0;k<5;k++){ConsoleCoreInputs x=gd.evaluate(hd),y=ge.evaluate(he);req(x.bool("set.pwr")==y.bool("set.pwr")&&x.connected("set.pwr")==y.connected("set.pwr")&&u3.state.getFloat("Val")==t3.state.getFloat("Val"),"deterministic across insertion orders, tick "+k);}
  // ---- unconnected IN = default, N clamp to the sink range, knob detents
  req(!in.connected("set.range")&&in.value("set.range")==0&&in.value("set.sector_w")==0,"unwired IN ports read their default (0) and are not 'connected'");
  ConsolePart kn=he.put(3,0,0,ConsolePartTypes.KNOB,0,0);kn.state.putByte("Detents",(byte)6);kn.state.putFloat("Val",0.6f);
  req(ge.connect(he.port(3,0,0,kn,"val"),core("set.range"))==0,"knob -> range");
  ConsolePart wh=he.put(3,0,0,ConsolePartTypes.WHEEL,1,1,2,2);wh.state.putFloat("Ang",350f);
  req(ge.connect(he.port(3,0,0,wh,"ang"),core("set.rng_mark"))==0&&ge.connect(he.port(3,0,0,wh,"ang"),core("set.az_mark"))==0,"wheel -> rng_mark (0..1) and az_mark (0..360)");
  in=ge.evaluate(he);
  req(in.value("set.range")==3&&in.connected("set.range")&&in.changed("set.range"),"detent knob 0.6*5 -> 3: "+in.value("set.range"));
  req(in.value("set.rng_mark")==1&&in.value("set.az_mark")==350,"N clamped to the sink port range (350 -> 1 on 0..1, kept on 0..360)");
  req(ConsolePartPorts.range(kn,"val")[1]==5f&&ConsolePartPorts.range(wh,"rate")[0]==-60f,"part N ranges for hover text");
  // ---- E pulse: exactly one tick on the rising edge, shared by fan-out
  Host hp=new Host();ConsoleGraph gp=new ConsoleGraph();
  ConsolePart btn=hp.put(1,0,0,ConsolePartTypes.BUTTON,0,0), te=hp.put(1,0,0,ConsolePartTypes.TERMINAL,1,0);te.state.putByte("Type",ConsolePartPortSpec.SIG_E);
  req(gp.connect(hp.port(1,0,0,btn,"press"),core("set.iff_int"))==0&&gp.connect(hp.port(1,0,0,btn,"press"),core("set.mark"))==0&&gp.connect(hp.port(1,0,0,btn,"press"),hp.port(1,0,0,te,"in"))==0&&gp.connect(hp.port(1,0,0,te,"out"),core("set.send_fcr"))==0,"press fans out to two core E ports and an E terminal chain");
  req(gp.connect(hp.port(1,0,0,btn,"held"),core("set.iff_int"))==ConsoleFeedbackPacket.TYPE_MISMATCH,"held (B) into an E port: type checked before fan-in");
  ConsoleCoreInputs e0=gp.evaluate(hp);req(!e0.pulse("set.iff_int")&&!e0.changed("set.iff_int"),"no pulse while released");
  btn.state.putBoolean("Down",true);
  ConsoleCoreInputs e1=gp.evaluate(hp);req(e1.pulse("set.iff_int")&&e1.pulse("set.mark")&&e1.pulse("set.send_fcr")&&e1.changed("set.iff_int")&&e1.changed("set.send_fcr"),"rising edge: pulse on both fan-out sinks and through the E terminal in the same tick");
  ConsoleCoreInputs e2=gp.evaluate(hp);req(!e2.pulse("set.iff_int")&&!e2.pulse("set.mark")&&!e2.pulse("set.send_fcr")&&!e2.changed("set.iff_int"),"held down: pulse lasts exactly one tick");
  btn.state.putBoolean("Down",false);gp.evaluate(hp);btn.state.putBoolean("Down",true);
  req(gp.evaluate(hp).pulse("set.mark"),"press again after release pulses again");
  // ---- output parts: lamp / meter / CRT video / terminal T handle
  Host ho=new Host();ConsoleGraph go=new ConsoleGraph();
  ConsolePart s2=ho.put(1,0,0,ConsolePartTypes.TOGGLE2,0,0), l2=ho.put(1,0,0,ConsolePartTypes.LAMP,1,0), k2=ho.put(1,0,0,ConsolePartTypes.KNOB,2,0), m2=ho.put(1,0,0,ConsolePartTypes.METER,3,0), crt=ho.put(2,0,0,ConsolePartTypes.CRT_PPI,0,0,3,3), tt=ho.put(1,1,0,ConsolePartTypes.TERMINAL,0,0);
  tt.state.putByte("Type",ConsolePartPortSpec.SIG_T);m2.state.putFloat("Max",10f);
  req(go.connect(ho.port(1,0,0,s2,"on"),ho.port(1,0,0,l2,"on"))==0&&go.connect(ho.port(1,0,0,k2,"val"),ho.port(1,0,0,m2,"val"))==0,"toggle->lamp, knob->meter");
  req(go.connect(core("out.video_ppi"),ho.port(2,0,0,crt,"video"))==0,"core V -> CRT video");
  req(go.connect(core("out.video_a"),ho.port(2,0,0,crt,"bright"))==ConsoleFeedbackPacket.TYPE_MISMATCH,"V into an N port rejected");
  req(go.connect(core("out.tgt_sel"),ho.port(1,1,0,tt,"in"))==0,"core T -> T terminal");
  req(go.connect(core("out.tgt_sel"),ho.port(1,0,0,l2,"dim"))==ConsoleFeedbackPacket.TYPE_MISMATCH,"T into N rejected");
  s2.state.putByte("Pos",(byte)1);k2.state.putFloat("Val",0.5f);ho.outs.put("out.tgt_sel",123456789012d);
  go.evaluate(ho);
  req(l2.state.getBoolean("On")&&near(m2.state.getFloat("Val"),0.5,1e-6)&&crt.state.getByte("Video")==ConsoleCorePorts.VIDEO_PPI&&tt.state.getLong("Ref")==123456789012L,"outputs written: lamp on, meter 0.5 (clamped to Min..Max), CRT video=PPI, T handle exact beyond float precision");
  req(ConsolePartTypes.CRT_PPI.read(crt.state,"video")==1f,"CRT video readable as a port value (D4 stub: {corePos, PPI})");
  req(ho.writes.size()==4,"4 part writes on the first tick: "+ho.writes);
  ho.writes.clear();go.evaluate(ho);req(ho.writes.isEmpty(),"no write when nothing changed (no packet storm)");
  // cut: input reset to default
  ConsoleCable lampCable=go.inbound(ho.port(1,0,0,l2,"on").end());
  req(go.remove(lampCable),"remove cable");ConsoleGraph.resetInput(ho,lampCable);
  req(!l2.state.getBoolean("On"),"cut cable -> lamp back to default off (unwired parts do nothing)");
  req(go.removePort(ho.port(1,0,0,m2,"val").end()).size()==1&&go.inbound(ho.port(1,0,0,m2,"val").end())==null,"removePort");
  req(go.removeOwner(ConsoleCableEnd.part(CORE,CORE.offset(2,0,0),crt.cell,"x")).size()==1,"removeOwner drops every cable on that part");
  int v0=go.version();req(go.removePanel(1,1,0).size()==1&&go.version()==v0+1&&go.size()==0,"removePanel (TK-007 1.5) + version bump");
  // ---- evaluate-time validation: part gone -> dropped; unloaded -> skipped and kept; terminal retyped -> dropped
  Host hv=new Host();ConsoleGraph gv=new ConsoleGraph();
  ConsolePart sv=hv.put(1,0,0,ConsolePartTypes.TOGGLE2,0,0), lv=hv.put(2,0,0,ConsolePartTypes.LAMP,0,0), tv=hv.put(3,0,0,ConsolePartTypes.TERMINAL,0,0);
  gv.connect(hv.port(1,0,0,sv,"on"),hv.port(2,0,0,lv,"on"));gv.connect(hv.port(1,0,0,sv,"on"),hv.port(3,0,0,tv,"in"));gv.connect(hv.port(1,0,0,sv,"on"),core("set.pwr"));
  sv.state.putByte("Pos",(byte)1);
  hv.unloadedPanels.add(Host.pk(2,0,0));int ver=gv.version();
  ConsoleCoreInputs iv=gv.evaluate(hv);
  req(gv.size()==3&&gv.version()==ver&&hv.dropped.isEmpty()&&!lv.state.getBoolean("On")&&iv.bool("set.pwr"),"unloaded panel: cable kept, not evaluated this tick, the rest evaluates");
  hv.unloadedPanels.clear();gv.evaluate(hv);req(lv.state.getBoolean("On"),"loaded again: evaluates");
  tv.state.putByte("Type",ConsolePartPortSpec.SIG_N);gv.evaluate(hv);
  req(gv.size()==2&&hv.dropped.size()==1&&hv.dropped.get(0).startsWith("sink port gone"),"terminal retyped B->N: cable dropped with reason: "+hv.dropped);
  hv.parts.remove(Host.pk(2,0,0)*16+lv.cell);gv.evaluate(hv);
  req(gv.size()==1&&hv.dropped.size()==2,"lamp removed from the panel: cable dropped");
  req(gv.cables().get(0).in().core()&&gv.evaluate(hv).bool("set.pwr"),"core cable survives");
  // hand-edited save with a loop: both loop cables dropped at evaluate, graph still works
  {ListTag loop=new ListTag();ConsoleCableEnd ao=ConsoleCableEnd.part(CORE,CORE.offset(1,1,0),0,"out"),ai=ConsoleCableEnd.part(CORE,CORE.offset(1,1,0),0,"in"),bo=ConsoleCableEnd.part(CORE,CORE.offset(1,1,0),1,"out"),bi=ConsoleCableEnd.part(CORE,CORE.offset(1,1,0),1,"in");
   loop.add(new ConsoleCable(ao,bi,ConsoleSignal.B).toNbt());loop.add(new ConsoleCable(bo,ai,ConsoleSignal.B).toNbt());
   Host hl=new Host();hl.put(1,1,0,ConsolePartTypes.TERMINAL,0,0);hl.put(1,1,0,ConsolePartTypes.TERMINAL,1,0);ConsoleGraph gl=new ConsoleGraph();
   req(gl.load(loop,null)==0&&gl.size()==2,"loop loads (pair/fan rules pass)");gl.evaluate(hl);req(gl.size()==0&&hl.dropped.size()==2&&hl.dropped.get(0).startsWith("cycle"),"loop in a save is dropped at evaluate, not crashed");}
  // ---- NBT: offsets relative to the core, order preserved, malformed dropped
  {ListTag nbt=ge.toNbt();req(nbt.size()==ge.size(),"toNbt count");
   CompoundTag c0=nbt.getCompound(0);req(c0.getInt("AX")==2&&c0.getInt("AY")==0&&c0.getInt("AZ")==0&&c0.getByte("AK")==0&&"out".equals(c0.getString("AP"))&&c0.getByte("BK")==1&&"set.pwr".equals(c0.getString("BP"))&&c0.getByte("BC")==0&&c0.getByte("T")==0,"TK-007 3.7 keys AX..AK/BX..BK/T, offsets relative to the core: "+c0);
   ConsoleGraph back=new ConsoleGraph();List<String> warn=new ArrayList<>();req(back.load(nbt,warn::add)==0&&back.cables().equals(ge.cables())&&warn.isEmpty(),"NBT round trip keeps every cable and the order");
   ListTag bad=nbt.copy();CompoundTag x=nbt.getCompound(0).copy();x.putByte("AK",(byte)7);bad.add(x);
   x=nbt.getCompound(0).copy();x.putByte("AC",(byte)16);bad.add(x);x=nbt.getCompound(0).copy();x.putByte("T",(byte)9);bad.add(x);x=nbt.getCompound(0).copy();x.putByte("T",(byte)5);bad.add(x);
   bad.add(nbt.getCompound(0).copy());x=nbt.getCompound(0).copy();x.putInt("AX",65);bad.add(x);x=nbt.getCompound(0).copy();x.putString("AP","Bad Port!");bad.add(x);
   ConsoleGraph gb=new ConsoleGraph();warn.clear();int dropped=gb.load(bad,warn::add);
   req(dropped==7&&gb.size()==ge.size()&&warn.size()==7,"bad kind / cell 16 / unknown type / reserved type D / duplicate pair / offset 65 / bad id dropped with warnings: "+dropped);
   ListTag over=new ListTag();for(int i=0;i<200;i++){over.add(new ConsoleCable(ConsoleCableEnd.part(CORE,CORE.offset(1,0,i%64),0,"on"),ConsoleCableEnd.part(CORE,CORE.offset(2,i/64,i%64),0,"on"),ConsoleSignal.B).toNbt());}
   ConsoleGraph gov=new ConsoleGraph();req(gov.load(over,null)==8&&gov.size()==192,"save with 200 cables: first 192 kept");}
  // ---- wire codec (packet 3 body)
  {FriendlyByteBuf b=new FriendlyByteBuf();ge.write(b);byte[] bytes=b.bytes();
   List<ConsoleCable> rd=ConsoleGraph.read(new FriendlyByteBuf(bytes));req(rd.equals(ge.cables()),"wire round trip");
   req(bytes.length<=1+ge.size()*32,"cable <= 32 B on the wire: "+bytes.length+" for "+ge.size());
   for(int i=0;i<bytes.length;i++){boolean rej=false;try{ConsoleGraph.read(new FriendlyByteBuf(Arrays.copyOf(bytes,i)));}catch(RuntimeException e){rej=true;}req(rej,"truncated at "+i+" rejected");}
   FriendlyByteBuf o=new FriendlyByteBuf();o.writeVarInt(193);boolean rej=false;try{ConsoleGraph.read(o);}catch(RuntimeException e){rej=true;}req(rej,"193 cables rejected");
   o=new FriendlyByteBuf();o.writeVarInt(1);o.writeByte(0);o.writeByte(0);o.writeByte(0);o.writeBoolean(true);o.writeByte(64);o.writeByte(0);o.writeByte(0);o.writeByte(0);o.writeBoolean(true);o.writeByte(0);o.writeByte(0);
   rej=false;try{ConsoleGraph.read(o);}catch(RuntimeException e){rej=true;}req(rej,"core port code 64 (past the 4x16 table) rejected (all 64 cells assigned since FC-3)");
   FriendlyByteBuf bb=new FriendlyByteBuf();big.write(bb);req(bb.bytes().length<=4096,"192 cables <= 4 KB: "+bb.bytes().length);}
  // ---- core port -> end mapping
  ConsoleCableEnd ce=core("set.freq").end();req(ce.core()&&ce.code()==15&&ce.dx()==0&&ConsoleCorePorts.of(ce).id().equals("set.freq"),"core end code = face*16+cell");
  req(ConsoleCorePorts.of(new ConsoleCableEnd(0,0,0,true,15,"set.gain"))==null,"id must match the cell");
  // ---- geometry: straight on one panel, catenary otherwise, cut ray
  {double[] s=ConsoleCablePath.points(new double[]{0,0,0},new double[]{0,0,1},new double[]{1,0,0},new double[]{0,0,1},true);req(s.length==6&&near(s[2],ConsoleCablePath.LIFT,1e-9),"straight = 2 points lifted off the face");
   double[] c=ConsoleCablePath.points(new double[]{0,1,0},new double[]{0,0,1},new double[]{4,1,0},new double[]{0,0,1},false);int m=c.length/3;
   req(m==ConsoleCablePath.segments(4)+1&&near(c[(m/2)*3+1],1-0.6,1e-6)&&c[1]==1&&c[(m-1)*3+1]==1,"catenary: sag capped at 0.6 in the middle, ends at the ports: "+m);
   req(near(ConsoleCablePath.sag(2),0.3,1e-9)&&ConsoleCablePath.segments(0.2)==3&&ConsoleCablePath.segments(100)==16,"sag 0.15 L, 3..16 segments");
   double t=ConsoleCablePath.rayHit(c,2,-2,0,0,1,0,6);req(!Double.isNaN(t)&&near(t,2.4,0.05),"ray from below hits the sagging middle at t≈2.4: "+t);
   req(Double.isNaN(ConsoleCablePath.rayHit(c,2,-2,0.25,0,1,0,6)),"ray 0.25 to the side misses (radius 0.1)");
   req(Double.isNaN(ConsoleCablePath.rayHit(c,2,-2,0,0,1,0,1.0)),"ray too short misses");}
  {ConsolePanelParts pp=new ConsolePanelParts();ConsolePart c3=pp.place(ConsolePartTypes.CRT_PPI,1,0,3,3,null);ConsoleFaceFrame f=ConsoleFaceFrame.of(ConsolePanelKind.WALL,Direction.NORTH,Direction.NORTH);
   double[] p0=ConsolePortGeometry.partLocal(f,c3,0,6),p5=ConsolePortGeometry.partLocal(f,c3,5,6);
   req(p0[1]<p5[1]+1e-9&&near(p0[1],(0+1.5)/4,1e-9)&&p0[0]>p5[0]&&near(p0[2],-1.0/16,1e-9),"6 CRT ports along the part centre line (A3 r5), left to right (north wall: +x is left), lifted 1/16");
   ConsoleHit hit=ConsoleHit.of(f,Direction.NORTH,1-(1+2.9)/4,0.1,-0.01);req(hit!=null&&ConsolePortGeometry.slotOf(c3,hit,6)==5,"click at the right end of the CRT -> slot 5");
   double[] cl=ConsolePortGeometry.coreLocal(Direction.NORTH,ConsoleCorePorts.code(1,5));req(near(cl[0],1+1.0/16,1e-9)&&near(cl[1],(1+0.5)/4,1e-9),"core right face (east for north-facing) cell 5 -> x=1+1/16, y=1.5/4");}
  // ---- feedback lang table complete
  for(int c=0;c<=13;c++)req(!ConsoleFeedbackPacket.langKey(c).equals("console.err.unknown"),"lang key for code "+c);
  for(int c=20;c<=23;c++)req(!ConsoleFeedbackPacket.langKey(c).equals("console.err.unknown"),"lang key for code "+c);
  System.out.println("PASS console graph "+n+" assertions (rules/topo/pulse/outputs/validation/NBT/wire/geometry; live Minecraft NOT_RUN)");
 }
}
'''

MUTATIONS = {
    "fan-out 8->80": ("console/ConsoleGraph.java", "MAX_FANOUT = 8", "MAX_FANOUT = 80"),
    "fan-in check removed": ("console/ConsoleGraph.java", "if (inbound(in.end()) != null) return ConsoleFeedbackPacket.FANIN_FULL;", ""),
    "type check removed": ("console/ConsoleGraph.java", "if (out.type() != in.type() || !ConsoleSignal.connectable(out.type())) return ConsoleFeedbackPacket.TYPE_MISMATCH;", ""),
    "cycle check removed": ("console/ConsoleGraph.java", "if (wouldCycle(out.end(), in.end())) return ConsoleFeedbackPacket.CYCLE;", ""),
    "limit 192->1920": ("console/ConsoleGraph.java", "MAX_CABLES = 192", "MAX_CABLES = 1920"),
    "E level instead of edge": ("console/ConsoleGraph.java", "v = seen != 0 && prev == 0 ? 1 : 0;", "v = seen != 0 ? 1 : 0;"),
    "topological sort removed": ("console/ConsoleGraph.java",
                                 "keyed.sort((x, y) -> x[0] != y[0] ? Integer.compare(x[0], y[0]) : Integer.compare(x[1], y[1]));", ""),
    "N clamp removed": ("console/ConsoleGraph.java", "v = dst.clamp(raw);", "v = raw;"),
    "offsets absolute": ("console/ConsoleCableEnd.java",
                         "return new ConsoleCableEnd(panelPos.getX() - corePos.getX(), panelPos.getY() - corePos.getY(),\n                panelPos.getZ() - corePos.getZ(), false, cell, port);",
                         "return new ConsoleCableEnd(panelPos.getX(), panelPos.getY(), panelPos.getZ(), false, cell, port);"),
}


def main():
    if "--old" in sys.argv:
        ok = fx.source("console/ConsoleGraph.java", fx.OLD_REV_D2B) is not None
        print(("UNEXPECTED-PASS" if ok else "EXPECTED-FAIL") + " ConsoleGraph absent on " + fx.OLD_REV_D2B)
        sys.exit(2 if ok else 1)
    if "--mutate" in sys.argv:
        killed = fx.run_mutations("GraphChecks", HARNESS, MUTATIONS)
        print(f"MUTATION-KILLED {killed}/{len(MUTATIONS)}")
        sys.exit(0 if killed == len(MUTATIONS) else 3)
    t = fx.real_tree()
    t.files["GraphChecks.java"] = HARNESS
    ok, out = fx.compile_run(t, "GraphChecks")
    print("\n".join(x for x in out.splitlines() if "Picked up" not in x)[-3000:])
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
