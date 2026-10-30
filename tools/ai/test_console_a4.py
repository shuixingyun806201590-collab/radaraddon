"""PL-008 A4: the 10 parts added after comparing with SAM Simulator's fire-control cabin and our own search / FCR windows.

REAL ConsolePartType / ConsolePartTypes / ConsoleAct / ConsoleCorePorts compiled against console_fixtures stubs:
  A  table: 23 types, the A4 ten appended in order (registry / packet typeIdx append-only), sizes, ports, action masks.
  B  behaviour: guarded button (press only with cover open, closing releases, armed port), lit button (press + lamp IN),
     selector (Count 2..8 via CONFIG_TO, KNOB_TO bounded, Pos clamped when Count shrinks), key switch, annunciator
     (on / blink IN, colour), buzzer, joystick (STICK_TO pack/unpack, deadband, spring back after STICK_HOLD_TICKS),
     slider (WHEEL_DELTA clamp), lamp row (on1..on4 bits), crt_e (video kind E accepted).
  C  wire: every A4 state round-trips the packet-2/4 compact encoding; STICK_TO is action 8, COUNT 9; video E = 4 on the
     back face cell 3; console protocol 5.
--old: GUARDED_BUTTON absent on 792bf38c (must fail).  --mutate: each source mutation must make the harness fail.
"""
import sys
import console_fixtures as fx

OLD = "792bf38c"
HARNESS = r'''
import com.yourname.radaraddon.console.*;import net.minecraft.nbt.*;import net.minecraft.network.FriendlyByteBuf;import java.util.*;
public class A4Checks {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 static CompoundTag st(ConsolePartType t){CompoundTag s=new CompoundTag();t.initState(s);return s;}
 public static void main(String[] a){
  String[] ids={"guarded_button","lit_button","selector","key_switch","annunciator","buzzer","joystick","slider","lamp_row","crt_e"};
  int[][] sz={{1,1},{1,1},{1,1},{1,1},{2,1},{1,1},{2,2},{1,2},{2,1},{2,2}};
  List<ConsolePartType> all=new ArrayList<>(ConsolePartTypes.all());
  req(all.size()==25,"25 types (A4 + FC-3 iff_panel + FC-4 ant_panel)");req(all.get(23).id.equals("iff_panel")&&all.get(23).w==2&&all.get(23).h==1,"FC-3 iff_panel appended, 2x1");req(all.get(24).id.equals("ant_panel")&&all.get(24).w==2&&all.get(24).h==1,"FC-4 ant_panel appended last, 2x1");
  for(int i=0;i<ids.length;i++){ConsolePartType t=all.get(13+i);req(t.id.equals(ids[i])&&t.w==sz[i][0]&&t.h==sz[i][1],"A4 type "+i+" appended in order: "+t);}
  req(all.get(12).id.equals("label"),"phase-1 order untouched");
  // ---- guarded button
  ConsolePartType G=ConsolePartTypes.GUARDED_BUTTON;CompoundTag g=st(G);
  req(!G.write(g,ConsoleAct.PRESS,0,10)&&!g.getBoolean("Down"),"covered: press refused");
  req(G.read(g,"armed")==0f,"armed = 0 while covered");
  req(G.write(g,ConsoleAct.TOGGLE_TO,1,11)&&G.read(g,"armed")==1f,"open cover -> armed");
  req(G.write(g,ConsoleAct.PRESS,0,12)&&G.read(g,"press")==1f&&G.read(g,"held")==1f,"open: press works");
  req(!G.serverSettle(g,13)&&G.serverSettle(g,12+ConsoleAct.BUTTON_HOLD_TICKS+1)&&!g.getBoolean("Down"),"auto release like a button");
  G.write(g,ConsoleAct.PRESS,0,20);req(G.write(g,ConsoleAct.TOGGLE_TO,0,21)&&!g.getBoolean("Down")&&!g.getBoolean("Cover"),"closing the cover releases");
  req(!G.write(g,ConsoleAct.TOGGLE_TO,2,22),"cover only 0/1");
  req(G.port("press").signal()==ConsolePartPortSpec.SIG_E&&G.port("armed").signal()==ConsolePartPortSpec.SIG_B,"ports E/B");
  // ---- lit button
  ConsolePartType L=ConsolePartTypes.LIT_BUTTON;CompoundTag l=st(L);
  req(L.write(l,ConsoleAct.PRESS,0,1)&&L.read(l,"press")==1f,"lit button press");
  req(L.setInput(l,"lamp",1f)&&l.getBoolean("On")&&L.read(l,"lamp")==1f&&!L.setInput(l,"press",1f),"lamp IN lights; OUT not writable");
  req(L.write(l,ConsoleAct.CONFIG_TO,3,2)&&l.getByte("Color")==3&&!L.write(l,ConsoleAct.CONFIG_TO,4,3),"4 colours");
  // ---- selector
  ConsolePartType S=ConsolePartTypes.SELECTOR;CompoundTag s=st(S);
  req(s.getByte("Count")==3&&S.read(s,"val")==0f,"default 3 positions at 0");
  req(S.write(s,ConsoleAct.KNOB_TO,2,1)&&S.read(s,"val")==2f&&!S.write(s,ConsoleAct.KNOB_TO,3,2),"KNOB_TO bounded by Count");
  req(S.write(s,ConsoleAct.CONFIG_TO,6,3)&&s.getByte("Count")==8&&S.write(s,ConsoleAct.KNOB_TO,7,4),"Count 8 -> pos 7 ok");
  req(S.write(s,ConsoleAct.CONFIG_TO,0,5)&&s.getByte("Count")==2&&s.getByte("Pos")==1,"shrinking Count clamps Pos");
  req(!S.write(s,ConsoleAct.CONFIG_TO,7,6)&&S.configCount==7,"Count 2..8 only");
  req(!S.accepts(ConsoleAct.WHEEL_DELTA),"selector has detents only");
  // ---- key switch
  ConsolePartType K=ConsolePartTypes.KEY_SWITCH;CompoundTag k=st(K);
  req(K.write(k,ConsoleAct.TOGGLE_TO,1,1)&&K.read(k,"on")==1f&&!K.write(k,ConsoleAct.TOGGLE_TO,-1,2),"key 0/1");
  // ---- annunciator
  ConsolePartType N=ConsolePartTypes.ANNUNCIATOR;CompoundTag an=st(N);
  req(N.setInput(an,"on",1)&&an.getBoolean("On")&&N.setInput(an,"blink",1)&&an.getBoolean("Blink")&&!N.setInput(an,"on",1),"on / blink IN, idempotent");
  req(N.write(an,ConsoleAct.CONFIG_TO,1,1)&&an.getByte("Color")==1&&N.accepts(ConsoleAct.CONFIG_TO)&&!N.accepts(ConsoleAct.PRESS),"colour config only");
  ConsolePanelParts pp=new ConsolePanelParts();ConsolePart ap=pp.place(N,0,0,2,1,"LOCK ON");
  req(ap!=null&&"LOCK ON".equals(ap.state.getString("Text")),"legend from item name");
  // ---- buzzer
  ConsolePartType B=ConsolePartTypes.BUZZER;CompoundTag bz=st(B);
  req(B.setInput(bz,"on",1)&&B.read(bz,"on")==1f&&B.write(bz,ConsoleAct.CONFIG_TO,2,1)&&!B.write(bz,ConsoleAct.CONFIG_TO,3,1),"buzzer on + 3 tones");
  // ---- joystick
  ConsolePartType J=ConsolePartTypes.JOYSTICK;CompoundTag j=st(J);
  req(ConsoleAct.STICK_TO==8&&ConsoleAct.COUNT==9&&ConsoleAct.valid(8)&&!ConsoleAct.valid(9)&&"STICK_TO".equals(ConsoleAct.name(8)),"STICK_TO = 8 appended");
  req(J.write(j,ConsoleAct.STICK_TO,ConsoleAct.packUv(1f,0.25f),100)&&Math.abs(J.read(j,"x")-1f)<0.01&&Math.abs(J.read(j,"y")+0.5f)<0.01,"stick x=1 y=-0.5");
  req(J.write(j,ConsoleAct.STICK_TO,ConsoleAct.packUv(0.505f,0.5f),101)&&J.read(j,"x")==0f&&J.read(j,"y")==0f,"deadband to 0");
  J.write(j,ConsoleAct.STICK_TO,ConsoleAct.packUv(0f,1f),102);
  req(!J.serverSettle(j,102+ConsoleAct.STICK_HOLD_TICKS)&&J.read(j,"x")==-1f,"held while packets keep coming");
  req(J.serverSettle(j,103+ConsoleAct.STICK_HOLD_TICKS)&&J.read(j,"x")==0f&&J.read(j,"y")==0f,"spring back to centre");
  req(!J.write(j,ConsoleAct.STICK_TO,Float.NaN,104)&&!J.write(j,ConsoleAct.STICK_TO,-5f,104),"bad packed value refused");
  req(J.leased&&!J.accepts(ConsoleAct.WHEEL_DELTA),"joystick leased, STICK_TO only");
  req(ConsolePartPorts.range(new ConsolePart(0,J,2,2,j,null),"x")[0]==-1f,"x range -1..1");
  // ---- slider
  ConsolePartType D=ConsolePartTypes.SLIDER;CompoundTag d=st(D);
  req(D.write(d,ConsoleAct.WHEEL_DELTA,5f,1)&&Math.abs(D.read(d,"val")-ConsoleAct.KNOB_DELTA_MAX)<1e-6,"slider delta clamped");
  for(int i=0;i<10;i++)D.write(d,ConsoleAct.WHEEL_DELTA,0.25f,2);req(D.read(d,"val")==1f,"slider 0..1");
  // ---- lamp row
  ConsolePartType R=ConsolePartTypes.LAMP_ROW;CompoundTag r=st(R);
  req(R.setInput(r,"on1",1)&&R.setInput(r,"on3",1)&&r.getByte("Bits")==5&&R.read(r,"on3")==1f&&R.read(r,"on2")==0f,"bits 1 and 3");
  req(R.setInput(r,"on1",0)&&r.getByte("Bits")==4&&!R.setInput(r,"on5",1)&&!R.setInput(r,"on1",0),"clear bit; bad port refused; idempotent");
  // ---- crt_e + core video E
  ConsolePartType E=ConsolePartTypes.CRT_E;CompoundTag e=st(E);
  req(E.isCrt()&&E.setInput(e,"video",ConsoleCorePorts.VIDEO_E)&&E.read(e,"video")==4f&&!E.setInput(e,"video",6),"crt_e takes video kind E (5 = FC since FC-2)");
  ConsoleCorePorts.Spec ve=ConsoleCorePorts.byId("out.video_e");
  req(ve!=null&&ve.face()==ConsoleCorePorts.FACE_VIDEO&&ve.cell()==3&&ve.output()&&ve.type()==ConsoleSignal.V&&ve.dflt()==ConsoleCorePorts.VIDEO_E,"core out.video_e on back cell 3");
  // ---- wire round trip of every A4 state
  for(String id:ids){ConsolePartType t=ConsolePartTypes.byId(id);CompoundTag s0=st(t);
   if(id.equals("joystick")){s0.putFloat("X",0.5f);s0.putFloat("Y",-0.25f);}if(id.equals("annunciator"))s0.putString("Text","JAM");if(id.equals("lamp_row"))s0.putByte("Bits",(byte)9);
   FriendlyByteBuf buf=new FriendlyByteBuf();t.encodeState(buf,s0);byte[] by=buf.bytes();req(by.length<=t.wireBytes(),id+" wire size");
   CompoundTag back=t.decodeState(new FriendlyByteBuf(by));
   for(ConsolePartField f:t.fields)req(back.contains(f.key()),id+" decodes "+f.key());
   if(id.equals("joystick"))req(back.getFloat("X")==0.5f&&back.getFloat("Y")==-0.25f,"stick round trip");
   if(id.equals("annunciator"))req("JAM".equals(back.getString("Text")),"legend round trip");
   if(id.equals("lamp_row"))req(back.getByte("Bits")==9,"bits round trip");}
  // ---- FC-3 IFF panel
  {ConsolePartType I=ConsolePartTypes.IFF_PANEL;CompoundTag f=st(I);
   req(I.read(f,"code")==0f&&I.read(f,"interrogate")==0f,"fresh: code 0, not pressed");
   req(I.write(f,ConsoleAct.KNOB_TO,1234,1)&&I.read(f,"code")==1234f,"thumbwheels set the code");
   req(!I.write(f,ConsoleAct.KNOB_TO,10000,2)&&!I.write(f,ConsoleAct.KNOB_TO,-1,2)&&I.read(f,"code")==1234f,"code outside 0..9999 refused");
   req(I.write(f,ConsoleAct.PRESS,0,3)&&I.read(f,"interrogate")==1f,"button interrogates");
   req(!I.serverSettle(f,4)&&I.serverSettle(f,3+ConsoleAct.BUTTON_HOLD_TICKS+1)&&I.read(f,"interrogate")==0f,"auto release like a button");
   req(I.setInput(f,"friend",1f)&&I.read(f,"friend")==1f&&I.read(f,"unknown")==0f&&I.setInput(f,"unknown",1f)&&I.read(f,"unknown")==1f,"lamps driven by inputs");
   req(!I.setInput(f,"code",5f),"code is an output");
   req(I.port("code").signal()==ConsolePartPortSpec.SIG_N&&I.port("interrogate").signal()==ConsolePartPortSpec.SIG_E&&I.port("friend").signal()==ConsolePartPortSpec.SIG_B&&!I.port("friend").output(),"ports N/E/B");
   req(!I.write(f,ConsoleAct.TOGGLE_TO,1,5),"no toggle action");}
  // ---- FC-4 antenna selector
  {ConsolePartType A=ConsolePartTypes.ANT_PANEL;CompoundTag t=st(A);
   req(A.read(t,"bound")==0f&&A.read(t,"remote")==0f&&t.getString("Name").isEmpty(),"fresh: nothing bound, no name");
   req(!A.write(t,ConsoleAct.KNOB_TO,1,1),"no candidates: selector stays at 0");
   t.putByte("Count",(byte)3);req(A.write(t,ConsoleAct.KNOB_TO,2,2)&&t.getByte("Pos")==2&&!A.write(t,ConsoleAct.KNOB_TO,3,3),"selector bounded by the server's candidate count");
   t.putByte("Count",(byte)20);req(!A.write(t,ConsoleAct.KNOB_TO,8,3)&&A.write(t,ConsoleAct.KNOB_TO,7,3),"at most 8 positions");
   req(!A.write(t,ConsoleAct.PRESS,0,4)&&!A.write(t,ConsoleAct.PRESS,4,4),"press value must be SHR/EXC/CLR");
   req(A.write(t,ConsoleAct.PRESS,ConsoleAntMsg.BTN_EXC,5)&&t.getByte("Btn")==ConsoleAntMsg.BTN_EXC,"EXC pressed");
   req(!A.write(t,ConsoleAct.PRESS,ConsoleAntMsg.BTN_SHR,6),"one command at a time (no re-press while down)");
   req(!A.serverSettle(t,6)&&A.serverSettle(t,5+ConsoleAct.BUTTON_HOLD_TICKS+1)&&t.getByte("Btn")==0,"auto release");
   A.write(t,ConsoleAct.PRESS,ConsoleAntMsg.BTN_CLR,40);req(A.write(t,ConsoleAct.RELEASE,0,41)&&t.getByte("Btn")==0,"release");
   t.putString("Bound","ALPHA");t.putBoolean("Remote",true);req(A.read(t,"bound")==1f&&A.read(t,"remote")==1f,"lamps from server-written state");
   req(A.port("bound").output()&&A.port("remote").output()&&A.port("bound").signal()==ConsolePartPortSpec.SIG_B,"ports B out");
   req(!A.write(t,ConsoleAct.TOGGLE_TO,1,50)&&!A.write(t,ConsoleAct.CONFIG_TO,0,50),"no toggle / config");
   req(ConsoleAntMsg.text(ConsoleAntMsg.DENY_IFF).equals("IFF")&&ConsoleAntMsg.text(ConsoleAntMsg.NO_FCR).equals("NO FCR")&&ConsoleAntMsg.text(99).isEmpty()&&ConsoleAntMsg.text(ConsoleAntMsg.BUSY).length()<=6,"result texts fit the 6-char window");}
  System.out.println("A4 OK "+n+" checks");
 }
}
'''

MUTATIONS = {
    "ant selector unbounded": ("console/ConsolePartType.java", 'Math.max(0, Math.min(ConsoleAntMsg.MAX_CHOICES, s.getByte("Count")) - 1)', '7'),
    "ant re-press": ("console/ConsolePartType.java", '|| s.getByte("Btn") != 0) return false;', ') return false;'),
    "iff code unbounded": ("console/ConsolePartType.java", "if (code < 0 || code > 9999) return false;", "if (code < 0) return false;"),
    "cover ignored": ("console/ConsolePartType.java", 'if (action == ConsoleAct.PRESS && !s.getBoolean("Cover")) return false;', 'if (false) return false;'),
    "stick never springs": ("console/ConsolePartType.java", 'tick - s.getLong("StickAt") > ConsoleAct.STICK_HOLD_TICKS', 'tick < 0'),
    "selector unbounded": ("console/ConsolePartType.java", 'setByteIfValid(s, "Pos", Math.round(value), 0, Math.max(2, s.getByte("Count")) - 1)', 'setByteIfValid(s, "Pos", Math.round(value), 0, 7)'),
    "lamp row wrong bit": ("console/ConsolePartType.java", "int b = port.charAt(2) - '1';", "int b = port.charAt(2) - '0';"),
    "video E refused": ("console/ConsolePartType.java", 'setByteIfValid(s, "Video", Math.round(value), 0, 5)', 'setByteIfValid(s, "Video", Math.round(value), 0, 3)'),
}


def main():
    if "--old" in sys.argv:
        src = fx.source("console/ConsolePartTypes.java", OLD) or ""
        ok = "GUARDED_BUTTON" in src
        print(("UNEXPECTED-PASS" if ok else "EXPECTED-FAIL") + " A4 parts absent on " + OLD)
        sys.exit(0 if ok else 1)
    if "--mutate" in sys.argv:
        killed = fx.run_mutations("A4Checks", HARNESS, MUTATIONS)
        print(f"MUTATION-KILLED {killed}/{len(MUTATIONS)}")
        sys.exit(0 if killed == len(MUTATIONS) else 3)
    t = fx.real_tree()
    t.files["A4Checks.java"] = HARNESS
    ok, out = fx.compile_run(t, "A4Checks")
    print(out.strip())
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
