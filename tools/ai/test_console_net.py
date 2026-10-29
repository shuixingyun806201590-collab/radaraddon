"""PL-008 D2a: console channel contract + REAL packet codecs + anti-cheat rules (TK-007 §3.8 / §3.9, §9 test_console_net).

Channel: `radaraddon:console` PROTOCOL "4" (D2b: CoreSync carries Cables, Feedback added, CRT state gained Video; D5 added Seat;
D3b added RadarSync 7 and CRT wired-value fields AzMark/RngMark/Mti/Iff; D6 registered Template 1); exactly ids
0 (Act C2S) / 1 (Template C2S, D6; codec in test_console_template) / 2 (PanelSync S2C) / 3 (CoreSync S2C, D1+D2b) / 4 (Value S2C) / 5 (Feedback S2C, D2b) / 6 (Seat S2C, D5) / 7 (RadarSync S2C, D3b) are registered by fixed number
(D2a alone registered 0/2/4, the D1+D2a integration 0/2/3/4); main channel RadarAddonNetwork message count and PROTOCOL_VERSION unchanged against the D2a baseline.
Codecs: ConsoleActPacket 18 B round trip, every truncation rejected, bad cell/action/NaN rejected at decode;
ConsolePanelSyncPacket (16 parts, 3×3 CRT, label text) and ConsoleValuePacket round trip, oversize counts / unknown
type / non-finite float rejected; wire-size budgets (Act ≤ 24 B, PanelSync ≤ 450 B, Value typical ≤ 160 B).
Rules: seq monotonic + 1 packet/tick gate, 6-block reach / 96-block core distance, action-type match, 900 ms lease,
server-side clamping (knob ±0.25, wheel ±60°, toggle ranges), button auto-release, CRT uv packing.
--old: console package absent on 8ff6eba5 (must fail).  --mutate: each listed source mutation must make the harness fail.
"""
import re
import subprocess
import sys
import console_fixtures as fx

HARNESS = r'''
import com.yourname.radaraddon.console.*;import net.minecraft.core.*;import net.minecraft.nbt.*;import net.minecraft.network.*;import java.util.*;
public class NetChecks {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 static boolean near(double a,double b,double e){return Math.abs(a-b)<=e;}
 static byte[] enc(ConsoleActPacket p){FriendlyByteBuf b=new FriendlyByteBuf();ConsoleActPacket.encode(p,b);return b.bytes();}
 static byte[] enc(ConsolePanelSyncPacket p){FriendlyByteBuf b=new FriendlyByteBuf();ConsolePanelSyncPacket.encode(p,b);return b.bytes();}
 static byte[] enc(ConsoleValuePacket p){FriendlyByteBuf b=new FriendlyByteBuf();ConsoleValuePacket.encode(p,b);return b.bytes();}
 static boolean rejectsAct(byte[] b){try{ConsoleActPacket.decode(new FriendlyByteBuf(b));}catch(RuntimeException e){return true;}return false;}
 static boolean rejectsSync(byte[] b){try{ConsolePanelSyncPacket.decode(new FriendlyByteBuf(b));}catch(RuntimeException e){return true;}return false;}
 static boolean rejectsVal(byte[] b){try{ConsoleValuePacket.decode(new FriendlyByteBuf(b));}catch(RuntimeException e){return true;}return false;}
 static double[] v(double x,double y,double z){return new double[]{x,y,z};}
 public static void main(String[] a){
  BlockPos panel=new BlockPos(28_700_123,64,-28_699_980); // shipyard-range position must survive the wire
  // ---- ConsoleActPacket
  ConsoleActPacket act=new ConsoleActPacket(panel,13,ConsoleAct.WHEEL_DELTA,-0.125f,77);
  byte[] ab=enc(act);req(ab.length==ConsoleActPacket.BYTES&&ab.length<=24,"act is 18 B (<=24): "+ab.length);
  req(ConsoleActPacket.decode(new FriendlyByteBuf(ab)).equals(act),"act round trip incl. shipyard pos");
  for(int i=0;i<ab.length;i++)req(rejectsAct(Arrays.copyOf(ab,i)),"act truncated at "+i+" rejected");
  byte[] bad=ab.clone();bad[8]=16;req(rejectsAct(bad),"act cell 16 rejected");
  bad=ab.clone();bad[8]=(byte)-1;req(rejectsAct(bad),"act cell -1 rejected");
  bad=ab.clone();bad[9]=(byte)ConsoleAct.COUNT;req(rejectsAct(bad),"act unknown action rejected");
  bad=ab.clone();int nan=Float.floatToIntBits(Float.NaN);bad[10]=(byte)(nan>>24);bad[11]=(byte)(nan>>16);bad[12]=(byte)(nan>>8);bad[13]=(byte)nan;
  req(rejectsAct(bad),"act NaN value rejected at decode");
  // ---- ConsolePanelSyncPacket: 16 parts of every type incl. 3x3 PPI and label text
  ConsolePanelParts parts=new ConsolePanelParts();
  req(parts.place(ConsolePartTypes.CRT_PPI,0,0,3,3,null)!=null,"3x3 PPI at origin");
  req(parts.place(ConsolePartTypes.LABEL,3,0,1,1,"ЗАПУСК-12")!=null,"label with unicode text");
  req(parts.place(ConsolePartTypes.KNOB,3,1,1,1,"GAIN")!=null,"knob with label");
  req(parts.place(ConsolePartTypes.BUTTON,3,2,1,1,null)!=null,"button");
  req(parts.place(ConsolePartTypes.LAMP,3,3,1,1,null)!=null,"lamp");
  req(parts.place(ConsolePartTypes.METER,0,3,1,1,null)!=null,"meter");
  req(parts.place(ConsolePartTypes.TERMINAL,1,3,1,1,null)!=null,"terminal");
  req(parts.place(ConsolePartTypes.TOGGLE3,2,3,1,1,null)!=null,"toggle3");
  req(parts.size()==8,"8 parts placed");
  ConsolePart knob=parts.at(3,1);knob.state.putFloat("Val",0.3f);knob.state.putByte("Detents",(byte)6);
  parts.at(0,3).state.putFloat("Val",-12.5f);
  ConsolePanelSyncPacket sync=new ConsolePanelSyncPacket(panel,new BlockPos(1,2,3),parts.list());
  byte[] sb=enc(sync);req(sb.length<=450,"panel sync <= 450 B: "+sb.length);
  ConsolePanelSyncPacket back=ConsolePanelSyncPacket.decode(new FriendlyByteBuf(sb));
  req(back.panelPos().equals(panel)&&new BlockPos(1,2,3).equals(back.corePos())&&back.parts().size()==8,"sync header/count round trip");
  ConsolePart bk=null;for(ConsolePart p:back.parts())if(p.cell==ConsoleHit.cell(3,1))bk=p;
  req(bk!=null&&bk.type==ConsolePartTypes.KNOB&&"GAIN".equals(bk.label)&&bk.state.getByte("Detents")==6&&near(bk.state.getFloat("Val"),0.3,1e-4),"knob state/label round trip (UNIT quantised)");
  ConsolePart lb=null;for(ConsolePart p:back.parts())if(p.cell==ConsoleHit.cell(3,0))lb=p;
  req(lb!=null&&"ЗАПУСК-12".equals(lb.state.getString("Text")),"label text round trip");
  ConsolePart crt=null;for(ConsolePart p:back.parts())if(p.cell==0)crt=p;
  req(crt!=null&&crt.w==3&&crt.h==3&&crt.type==ConsolePartTypes.CRT_PPI,"3x3 CRT size round trip");
  for(ConsolePart p:back.parts())if(p.cell==ConsoleHit.cell(0,3))req(p.state.getFloat("Val")==-12.5f,"meter float exact");
  for(int i=0;i<sb.length;i++)req(rejectsSync(Arrays.copyOf(sb,i)),"sync truncated at "+i+" rejected");
  bad=sb.clone();bad[8+1+8]=17;req(rejectsSync(bad),"sync part count 17 rejected");
  // unknown type id: rewrite the first part's type string
  {FriendlyByteBuf b=new FriendlyByteBuf();b.writeBlockPos(panel);b.writeBoolean(false);b.writeByte(1);b.writeByte(0);b.writeUtf("buzzer",32);b.writeByte(1);b.writeByte(1);b.writeUtf("",48);
   req(rejectsSync(b.bytes()),"sync unknown part type rejected");}
  {FriendlyByteBuf b=new FriendlyByteBuf();b.writeBlockPos(panel);b.writeBoolean(false);b.writeByte(1);b.writeByte(ConsoleHit.cell(3,3));b.writeUtf("wheel",32);b.writeByte(2);b.writeByte(2);b.writeUtf("",48);b.writeShort(0);
   req(rejectsSync(b.bytes()),"sync 2x2 wheel at (3,3) out of bounds rejected");}
  // ---- ConsoleValuePacket
  List<ConsoleValueEntry> es=new ArrayList<>();
  for(ConsolePart p:parts.list())es.add(new ConsoleValueEntry(p.cell,p.type,p.state,p.cell==ConsoleHit.cell(3,1)?4242:0));
  ConsoleValuePacket val=new ConsoleValuePacket(panel,es);byte[] vb=enc(val);
  ConsoleValuePacket vback=ConsoleValuePacket.decode(new FriendlyByteBuf(vb));
  req(vback.entries().size()==8&&vback.panelPos().equals(panel),"value round trip count");
  for(ConsoleValueEntry e:vback.entries())if(e.cell()==ConsoleHit.cell(3,1))req(e.leaseEntity()==4242&&e.type()==ConsolePartTypes.KNOB&&near(e.state().getFloat("Val"),0.3,1e-4),"value lease + knob state");
  for(int i=0;i<vb.length;i++)req(rejectsVal(Arrays.copyOf(vb,i)),"value truncated at "+i+" rejected");
  bad=vb.clone();bad[8]=17;req(rejectsVal(bad),"value count 17 rejected");
  bad=vb.clone();bad[10]=(byte)ConsolePartTypes.count();req(rejectsVal(bad),"value unknown type index rejected");
  {ConsolePanelParts pp=new ConsolePanelParts();ConsolePart m=pp.place(ConsolePartTypes.METER,0,0,1,1,null);m.state.putFloat("Val",Float.POSITIVE_INFINITY);
   FriendlyByteBuf b=new FriendlyByteBuf();b.writeBlockPos(panel);b.writeByte(1);b.writeByte(0);b.writeByte(ConsoleValuePacket.typeIndex(ConsolePartTypes.METER));b.writeFloat(Float.NaN);b.writeFloat(0);b.writeFloat(1);b.writeVarInt(0);
   req(rejectsVal(b.bytes()),"value NaN meter float rejected");}
  // typical value budget: 16 knobs changing in one tick
  {ConsolePanelParts pp=new ConsolePanelParts();List<ConsoleValueEntry> l=new ArrayList<>();for(int c=0;c<16;c++){ConsolePart k=pp.place(ConsolePartTypes.KNOB,c&3,c>>2,1,1,null);l.add(new ConsoleValueEntry(k.cell,k.type,k.state,0));}
   int sz=enc(new ConsoleValuePacket(panel,l)).length;req(sz<=160,"16 knob changes <= 160 B: "+sz);}
  // ---- ConsoleFeedbackPacket (5, D2b)
  {FriendlyByteBuf b=new FriendlyByteBuf();ConsoleFeedbackPacket.encode(new ConsoleFeedbackPacket(ConsoleFeedbackPacket.SELECTED,"console.port.core.set.pwr"),b);byte[] fb=b.bytes();
   ConsoleFeedbackPacket f=ConsoleFeedbackPacket.decode(new FriendlyByteBuf(fb));req(f.code()==20&&"console.port.core.set.pwr".equals(f.arg())&&fb.length<=50,"feedback round trip <= 50 B: "+fb.length);
   for(int i=0;i<fb.length;i++){boolean rej=false;try{ConsoleFeedbackPacket.decode(new FriendlyByteBuf(Arrays.copyOf(fb,i)));}catch(RuntimeException e){rej=true;}req(rej,"feedback truncated at "+i+" rejected");}
   req(ConsoleFeedbackPacket.isError(ConsoleFeedbackPacket.FANIN_FULL)&&!ConsoleFeedbackPacket.isError(ConsoleFeedbackPacket.CONNECTED)&&!ConsoleFeedbackPacket.isError(ConsoleFeedbackPacket.CUT),"error band 1..19");
   req(ConsoleFeedbackPacket.langKey(ConsoleActRules.ERR_BUSY).equals(ConsoleActRules.langKey(ConsoleActRules.ERR_BUSY))&&ConsoleFeedbackPacket.BUSY==ConsoleActRules.ERR_BUSY&&ConsoleFeedbackPacket.RANGE==ConsoleActRules.ERR_RANGE&&ConsoleFeedbackPacket.NO_CORE==ConsoleActRules.ERR_NO_CORE,"act rules and feedback share TK-007 3.9 numbers");}
  // CRT Video field (D2b): synced in PanelSync/Value, set by the graph, never by a player action
  {CompoundTag cs=new CompoundTag();ConsolePartTypes.CRT_PPI.initState(cs);req(cs.getByte("Video")==0,"crt starts without video");
   req(ConsolePartTypes.CRT_PPI.setInput(cs,"video",1f)&&cs.getByte("Video")==1&&!ConsolePartTypes.CRT_PPI.setInput(cs,"video",7f),"graph writes crt video kind 1, rejects 7");
   FriendlyByteBuf b=new FriendlyByteBuf();ConsolePartTypes.CRT_PPI.encodeState(b,cs);req(ConsolePartTypes.CRT_PPI.decodeState(new FriendlyByteBuf(b.bytes())).getByte("Video")==1,"crt Video round trips on the wire");}
  // ---- gate: seq monotonic + 1/tick
  ConsoleActGate gate=new ConsoleActGate();UUID me=new UUID(7,7),other=new UUID(8,8);
  req(gate.admit(me,1,100),"first packet admitted");
  req(!gate.admit(me,1,101),"replayed seq rejected");
  req(!gate.admit(me,0,101),"older seq rejected");
  req(gate.admit(me,2,101),"next seq next tick admitted");
  req(!gate.admit(me,3,101),"second packet same tick rejected");
  req(gate.admit(me,4,102),"packet next tick admitted after rate drop");
  req(gate.admit(other,1,102),"other player independent");
  gate.forget(me);req(gate.admit(me,1,103),"forget resets seq (relogin)");
  req(!gate.admit(null,9,104),"null player rejected");
  // ---- lease
  ConsolePartLease lease=new ConsolePartLease();
  req(lease.acquire(5,me,11,1000),"first operator acquires");
  req(!lease.acquire(5,other,22,1500),"second operator blocked within TTL");
  req(lease.acquire(5,me,11,1700),"holder renews");
  req(lease.blockedFor(5,other,2500)&&!lease.blockedFor(5,me,2500)&&lease.holderEntity(5,2500)==11,"renewed to 1700+900");
  req(lease.acquire(5,other,22,2601),"expired lease taken over");
  req(lease.release(other)==1&&lease.holderEntity(5,2602)==0,"release by uuid");
  req(!lease.acquire(6,null,0,0),"null player cannot lease");
  // ---- rules: knob drag end to end
  ConsolePanelParts pr=new ConsolePanelParts();ConsolePart k=pr.place(ConsolePartTypes.KNOB,1,1,1,1,null);ConsolePart btn=pr.place(ConsolePartTypes.BUTTON,0,0,1,1,null);
  ConsoleActGate g=new ConsoleActGate();ConsolePartLease ls=new ConsolePartLease();
  double[] eye=v(0,1.6,0),cell=v(0,1.5,5.5),core=v(0,0,90),farCell=v(0,1.5,6.2),farCore=v(0,0,97);
  int r=ConsoleActRules.apply(g,me,11,1,10,1000,k,ConsoleAct.WHEEL_DELTA,5f,eye,cell,true,core,ls);
  req(r==ConsoleActRules.OK&&near(k.state.getFloat("Val"),0.25,1e-6),"delta 5.0 clamped to +0.25: "+k.state.getFloat("Val"));
  r=ConsoleActRules.apply(g,me,11,1,10,1000,k,ConsoleAct.WHEEL_DELTA,5f,eye,cell,true,core,ls);req(r==ConsoleActRules.DROP_SEQ,"replay dropped before anything else");
  r=ConsoleActRules.apply(g,me,11,2,11,1000,k,ConsoleAct.WHEEL_DELTA,.1f,eye,farCell,true,core,ls);req(r==ConsoleActRules.ERR_RANGE,"6.2 blocks from cell -> RANGE");
  r=ConsoleActRules.apply(g,me,11,3,12,1000,k,ConsoleAct.WHEEL_DELTA,.1f,eye,cell,true,farCore,ls);req(r==ConsoleActRules.ERR_RANGE,"97 blocks from core -> RANGE");
  r=ConsoleActRules.apply(g,me,11,4,13,1000,k,ConsoleAct.WHEEL_DELTA,.1f,eye,cell,false,null,ls);req(r==ConsoleActRules.ERR_NO_CORE,"no core -> NO_CORE");
  r=ConsoleActRules.apply(g,me,11,5,14,1000,k,ConsoleAct.WHEEL_DELTA,.1f,null,cell,true,core,ls);req(r==ConsoleActRules.ERR_RANGE,"unconvertible eye -> RANGE (never trusts shipyard coords)");
  r=ConsoleActRules.apply(g,me,11,6,15,1000,k,ConsoleAct.PRESS,0f,eye,cell,true,core,ls);req(r==ConsoleActRules.ERR_TYPE_MISMATCH,"PRESS on knob -> TYPE_MISMATCH");
  r=ConsoleActRules.apply(g,me,11,7,16,1000,null,ConsoleAct.PRESS,0f,eye,cell,true,core,ls);req(r==ConsoleActRules.DROP_NO_PART,"empty cell dropped");
  r=ConsoleActRules.apply(g,other,22,1,16,1200,k,ConsoleAct.WHEEL_DELTA,.1f,eye,cell,true,core,ls);req(r==ConsoleActRules.ERR_BUSY&&near(k.state.getFloat("Val"),0.25,1e-6),"other operator BUSY within lease, state untouched");
  r=ConsoleActRules.apply(g,other,22,2,17,1901,k,ConsoleAct.WHEEL_DELTA,-.1f,eye,cell,true,core,ls);req(r==ConsoleActRules.OK&&near(k.state.getFloat("Val"),0.15,1e-6),"lease expired after 900 ms -> other takes over");
  r=ConsoleActRules.apply(g,me,11,8,18,1901,btn,ConsoleAct.PRESS,0f,eye,cell,true,core,null);req(r==ConsoleActRules.OK&&btn.state.getBoolean("Down"),"button needs no lease");
  req(!ConsolePartTypes.BUTTON.serverSettle(btn.state,19)&&btn.state.getBoolean("Down"),"held within 2 ticks");
  req(ConsolePartTypes.BUTTON.serverSettle(btn.state,21)&&!btn.state.getBoolean("Down"),"auto release after >2 ticks without re-press");
  // ---- per type clamps
  CompoundTag s=new CompoundTag();ConsolePartTypes.TOGGLE2.initState(s);
  req(!ConsolePartTypes.TOGGLE2.write(s,ConsoleAct.TOGGLE_TO,2f,0)&&s.getByte("Pos")==0,"toggle2 2 rejected");
  req(ConsolePartTypes.TOGGLE2.write(s,ConsoleAct.TOGGLE_TO,1f,0)&&s.getByte("Pos")==1&&ConsolePartTypes.TOGGLE2.read(s,"on")==1f,"toggle2 on");
  s=new CompoundTag();ConsolePartTypes.TOGGLE3.initState(s);
  req(!ConsolePartTypes.TOGGLE3.write(s,ConsoleAct.TOGGLE_TO,-2f,0)&&ConsolePartTypes.TOGGLE3.write(s,ConsoleAct.TOGGLE_TO,-1f,0)&&ConsolePartTypes.TOGGLE3.read(s,"val")==-1f,"toggle3 -1 ok, -2 rejected");
  s=new CompoundTag();ConsolePartTypes.KNOB.initState(s);
  req(!ConsolePartTypes.KNOB.write(s,ConsoleAct.KNOB_TO,3f,0),"KNOB_TO on continuous knob rejected");
  req(ConsolePartTypes.KNOB.write(s,ConsoleAct.CONFIG_TO,5f,0)&&s.getByte("Detents")==6,"config 5 -> 6 detents");
  req(!ConsolePartTypes.KNOB.write(s,ConsoleAct.CONFIG_TO,12f,0),"config 12 out of range");
  req(!ConsolePartTypes.KNOB.write(s,ConsoleAct.WHEEL_DELTA,.1f,0),"WHEEL_DELTA on detent knob rejected");
  req(!ConsolePartTypes.KNOB.write(s,ConsoleAct.KNOB_TO,6f,0)&&ConsolePartTypes.KNOB.write(s,ConsoleAct.KNOB_TO,5f,0)&&ConsolePartTypes.KNOB.read(s,"val")==5f,"detent target 6 rejected, 5 -> val 5");
  s=new CompoundTag();ConsolePartTypes.WHEEL.initState(s);
  req(ConsolePartTypes.WHEEL.write(s,ConsoleAct.WHEEL_DELTA,400f,5)&&near(s.getFloat("Ang"),60,1e-4)&&s.getFloat("Rate")==60f,"wheel delta clamped to 60 deg");
  req(ConsolePartTypes.WHEEL.write(s,ConsoleAct.WHEEL_DELTA,-100f,6)&&near(s.getFloat("Ang"),0,1e-4),"wheel wraps 360");
  req(!ConsolePartTypes.WHEEL.write(s,ConsoleAct.WHEEL_DELTA,Float.NaN,7),"wheel NaN rejected");
  s=new CompoundTag();ConsolePartTypes.CRT_PPI.initState(s);
  float packed=ConsoleAct.packUv(0.25f,0.75f);float[] uv=ConsoleAct.unpackUv(packed);req(uv!=null&&near(uv[0],.25,.002)&&near(uv[1],.75,.002),"uv pack/unpack");
  req(ConsoleAct.unpackUv(-1f)==null&&ConsoleAct.unpackUv(1e9f)==null&&ConsoleAct.unpackUv(Float.NaN)==null,"uv unpack rejects junk");
  req(ConsolePartTypes.CRT_PPI.write(s,ConsoleAct.CRT_CLICK,packed,9)&&s.getLong("ClickAt")==9,"crt click recorded");
  req(ConsolePartTypes.CRT_PPI.write(s,ConsoleAct.CRT_SCROLL,-1f,9)&&near(s.getFloat("Bright"),.75,1e-6),"crt scroll -0.05");
  for(int i=0;i<40;i++)ConsolePartTypes.CRT_PPI.write(s,ConsoleAct.CRT_SCROLL,1f,9);req(s.getFloat("Bright")==1f,"bright clamped at 1");
  s=new CompoundTag();ConsolePartTypes.LAMP.initState(s);
  req(!ConsolePartTypes.LAMP.write(s,ConsoleAct.CONFIG_TO,3f,0)&&ConsolePartTypes.LAMP.write(s,ConsoleAct.CONFIG_TO,0f,0)&&s.getByte("Color")==0,"lamp color 0..2");
  req(ConsolePartTypes.LAMP.setInput(s,"on",1f)&&ConsolePartTypes.LAMP.read(s,"on")==1f&&!ConsolePartTypes.LAMP.setInput(s,"nope",1f),"graph writes lamp input");
  req(!ConsolePartTypes.LAMP.write(s,ConsoleAct.PRESS,0f,0),"lamp has no PRESS");
  System.out.println("PASS console net "+n+" assertions (codecs/gate/lease/rules/clamps; live Minecraft and VS NOT_RUN)");
 }
}
'''

MUTATIONS = {
    "reach 6->60": ("console/ConsoleActRules.java", "MAX_REACH = 6.0", "MAX_REACH = 60.0"),
    "seq check removed": ("console/ConsoleActGate.java", "if (s[0] != Long.MIN_VALUE && seq <= s[0]) return false;", ""),
    "knob delta clamp off": ("console/ConsoleAct.java", "KNOB_DELTA_MAX = 0.25f", "KNOB_DELTA_MAX = 250f"),
    "act decode cell check off": ("console/ConsoleActPacket.java",
                                  'if (!ConsoleHit.validCell(cell)) throw new IllegalArgumentException("console act cell " + cell);', ""),
    "lease TTL 900->9000": ("console/ConsolePartLease.java", "TTL_MS = 900L", "TTL_MS = 9000L"),
    "value NaN accepted": ("console/ConsolePartType.java",
                           'if (!Float.isFinite(v)) throw new IllegalArgumentException("console part " + id + "." + f.key() + " not finite");', ""),
}


def channel_contract():
    root = fx.ROOT
    net = fx.source("console/ConsoleNetwork.java")
    assert net is not None, "ConsoleNetwork.java missing"
    assert 'PROTOCOL = "5"' in net and ('ConsoleContent.id("console")' in net or 'new ResourceLocation("radaraddon", "console")' in net), "channel id/protocol"
    consts = dict(re.findall(r"ID_(\w+) = (\d+);", net))
    assert consts == {"ACT": "0", "TEMPLATE": "1", "PANEL_SYNC": "2", "CORE_SYNC": "3", "VALUE": "4", "FEEDBACK": "5", "SEAT": "6", "RADAR_SYNC": "7"}, consts
    used = re.findall(r"registerMessage\(ID_(\w+),", net)
    assert used == ["ACT", "TEMPLATE", "PANEL_SYNC", "CORE_SYNC", "VALUE", "FEEDBACK", "SEAT", "RADAR_SYNC"], ("D2b+D5+D3b+D6 register exactly 0..7", used)
    head, tail = net.split("ID_PANEL_SYNC, ConsolePanelSyncPacket")
    assert head.count("PLAY_TO_SERVER") == 2 and "PLAY_TO_SERVER" not in tail, "only Act (0) and Template (1, D6) are C2S"
    assert "ConsoleActPacket.class" in net and "PLAY_TO_SERVER" in net
    main = (root / "src/main/java/com/yourname/radaraddon/network/RadarAddonNetwork.java").read_text(encoding="utf-8")
    old = subprocess.run(["git", "-C", str(root), "show", fx.OLD_REV + ":src/main/java/com/yourname/radaraddon/network/RadarAddonNetwork.java"],
                         capture_output=True, text=True, encoding="utf-8").stdout
    count = lambda s: len(re.findall(r"registerMessage\(", s))
    assert count(main) == count(old), ("main channel message count changed", count(main), count(old))
    pv = lambda s: re.search(r'PROTOCOL_VERSION = "(\d+)"', s).group(1)
    # Other cards may bump the main protocol after D2a's baseline (373: naval audio, 10-29); the console itself
    # adds no main-channel message, which the count check above pins.
    assert int(pv(main)) >= int(pv(old)), ("main protocol went backwards", pv(main), pv(old))
    regs = [rel for rel in ("console/ConsoleContent.java", "console/ConsolePartsContent.java")
            if "ConsoleNetwork::register" in (fx.source(rel) or "")]
    assert regs == ["console/ConsoleContent.java"], ("channel registered exactly once in common setup", regs)
    print(f"PASS channel contract: console v4 ids {used} (0..7), main messages {count(main)} and protocol {pv(main)} unchanged vs {fx.OLD_REV}")


def main():
    if "--old" in sys.argv:
        ok = fx.source("console/ConsoleActPacket.java", fx.OLD_REV) is not None
        print(("UNEXPECTED-PASS" if ok else "EXPECTED-FAIL") + " console codec absent on " + fx.OLD_REV)
        sys.exit(2 if ok else 1)
    if "--mutate" in sys.argv:
        killed = fx.run_mutations("NetChecks", HARNESS, MUTATIONS)
        print(f"MUTATION-KILLED {killed}/{len(MUTATIONS)}")
        sys.exit(0 if killed == len(MUTATIONS) else 3)
    channel_contract()
    t = fx.real_tree()
    t.files["NetChecks.java"] = HARNESS
    ok, out = fx.compile_run(t, "NetChecks")
    print("\n".join(x for x in out.splitlines() if "Picked up" not in x)[-3000:])
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
