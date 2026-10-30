"""PL-008 D2a: REAL part table, panel placement rules, hit mapping (wall / desk / 30° slant) and console-level limits.

TK-007 §2: all 13 part types with their cell sizes and port tables; 14 items (3×3 PPI variant). §1.1: click → cell via
right/up axes, slant projected back onto the 30° plane, wrong face rejected, cell (0,0) is bottom-left for the viewer on
every facing. §2 placement: bounds, overlap, 16 cells, NBT round trip, unknown type dropped with a warning (§3.7).
§1.4: 128 parts / 6 CRT per console.
--old: console package absent on 8ff6eba5 (must fail).  --mutate: each listed source mutation must make the harness fail.
"""
import sys
import console_fixtures as fx

HARNESS = r'''
import com.yourname.radaraddon.console.*;import net.minecraft.core.*;import net.minecraft.nbt.*;import java.util.*;
public class PartChecks {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 static boolean near(double a,double b,double e){return Math.abs(a-b)<=e;}
 static ConsoleHit hitLocal(ConsoleFaceFrame f,Direction side,double[] l){return ConsoleHit.of(f,side,l[0],l[1],l[2]);}
 public static void main(String[] a){
  // ---- TK-007 §2 table
  String[][] table={{"button","1","1"},{"toggle2","1","1"},{"toggle3","1","1"},{"knob","1","1"},{"wheel","2","2"},{"lamp","1","1"},
   {"meter","1","1"},{"digits","2","1"},{"terminal","1","1"},{"crt_ppi","2","2"},{"crt_a","2","1"},{"crt_b","2","2"},{"label","1","1"},
   // A4 追加（只追加，序号 13..22）
   {"guarded_button","1","1"},{"lit_button","1","1"},{"selector","1","1"},{"key_switch","1","1"},{"annunciator","2","1"},
   {"buzzer","1","1"},{"joystick","2","2"},{"slider","1","2"},{"lamp_row","2","1"},{"crt_e","2","2"},
   // FC-3 追加（序号 23）
   {"iff_panel","2","1"},
   // FC-4 追加（序号 24）
   {"ant_panel","2","1"}};
  req(ConsolePartTypes.count()==25,"25 part types (13 + A4 10 + FC-3 iff_panel + FC-4 ant_panel): "+ConsolePartTypes.count());
  int i=0;for(ConsolePartType t:ConsolePartTypes.all()){req(t.id.equals(table[i][0])&&t.w==Integer.parseInt(table[i][1])&&t.h==Integer.parseInt(table[i][2]),"type "+i+" = "+table[i][0]+" "+table[i][1]+"x"+table[i][2]+" got "+t);i++;}
  req(ConsolePartTypes.CRT_PPI.allowsSize(2,2)&&ConsolePartTypes.CRT_PPI.allowsSize(3,3)&&!ConsolePartTypes.CRT_PPI.allowsSize(2,3)&&!ConsolePartTypes.KNOB.allowsSize(2,2),"PPI 2x2|3x3 only");
  int items=0;for(ConsolePartType t:ConsolePartTypes.all())items+=t.sizes.length;req(items==26,"26 items (25 + PPI 3x3): "+items);
  req("console_part_crt_ppi_3".equals(ConsolePartTypes.itemId(ConsolePartTypes.CRT_PPI,3,3))&&"console_part_knob".equals(ConsolePartTypes.itemId(ConsolePartTypes.KNOB,1,1)),"item ids");
  // ports per TK-007 §2 (id, dir, type)
  String[][] ports={{"button","press","out","E"},{"button","held","out","B"},{"toggle2","on","out","B"},{"toggle3","val","out","N"},{"knob","val","out","N"},
   {"wheel","ang","out","N"},{"wheel","rate","out","N"},{"lamp","on","in","B"},{"lamp","dim","in","N"},{"meter","val","in","N"},{"digits","val","in","N"},
   {"terminal","in","in","?"},{"terminal","out","out","?"},{"crt_ppi","video","in","V"},{"crt_a","video","in","V"},{"crt_b","video","in","V"},{"crt_ppi","az_mark","in","N"},{"crt_ppi","bright","in","N"},{"crt_ppi","mti","in","B"}};
  for(String[] p:ports){ConsolePartType t=ConsolePartTypes.byId(p[0]);ConsolePartPortSpec spec=t.port(p[1]);
   req(spec!=null&&spec.output()==p[2].equals("out"),"port "+p[0]+"."+p[1]+" "+p[2]);
   if(!p[3].equals("?"))req(ConsolePartPortSpec.signalName(spec.signal()).equals(p[3]),"port "+p[0]+"."+p[1]+" type "+p[3]);
   else req(spec.signal()==ConsolePartType.SIG_DYNAMIC,"terminal ports dynamic");}
  req(ConsolePartTypes.LABEL.ports.isEmpty(),"label has no ports");
  req(ConsolePartPortSpec.SIG_B==0&&ConsolePartPortSpec.SIG_N==1&&ConsolePartPortSpec.SIG_E==2&&ConsolePartPortSpec.SIG_V==3&&ConsolePartPortSpec.SIG_T==4,"signal codes in TK-007 §3.2 order");
  CompoundTag ts=new CompoundTag();ConsolePartTypes.TERMINAL.initState(ts);ts.putByte("Type",ConsolePartPortSpec.SIG_V);
  req(ConsolePartTypes.TERMINAL.portSignal(ts,ConsolePartTypes.TERMINAL.port("out"))==ConsolePartPortSpec.SIG_V,"terminal signal follows Type");
  for(ConsolePartType t:ConsolePartTypes.all()){req(ConsolePartTypes.byId(t.id)==t,"byId "+t.id);req(t.leased==(t.id.equals("knob")||t.id.equals("wheel")||t.isCrt()||t.id.equals("joystick")||t.id.equals("slider")),"leased set = knob/wheel/crt/joystick/slider: "+t.id);
   CompoundTag s=new CompoundTag();t.initState(s);for(ConsolePartField f:t.fields)req(s.contains(f.key())||f.kind()==ConsolePartField.Kind.TEXT12,"init state has wire field "+t.id+"."+f.key());}
  req(ConsolePartTypes.byId("printer")==null&&ConsolePartTypes.byId(null)==null,"unknown ids null (buzzer exists since A4)");
  // ---- placement
  ConsolePanelParts pp=new ConsolePanelParts();
  for(int c=0;c<16;c++)req(pp.place(ConsolePartTypes.BUTTON,c&3,c>>2,1,1,null)!=null,"button at cell "+c);
  req(pp.size()==16&&pp.place(ConsolePartTypes.BUTTON,0,0,1,1,null)==null,"16 cells full");
  pp.clear();
  req(pp.place(ConsolePartTypes.WHEEL,2,2,2,2,null)!=null,"2x2 wheel at (2,2)");
  req(pp.place(ConsolePartTypes.WHEEL,3,3,2,2,null)==null&&pp.place(ConsolePartTypes.WHEEL,-1,0,2,2,null)==null,"wheel out of bounds rejected");
  req(pp.place(ConsolePartTypes.KNOB,3,3,1,1,null)==null&&pp.place(ConsolePartTypes.KNOB,2,3,1,1,null)==null,"overlap with wheel rejected");
  req(pp.place(ConsolePartTypes.CRT_PPI,0,0,3,3,null)==null,"3x3 at (0,0) overlaps wheel corner (2,2)");
  req(pp.place(ConsolePartTypes.CRT_PPI,0,0,2,2,null)!=null,"2x2 PPI at (0,0) fits");
  req(pp.at(1,1)!=null&&pp.at(1,1).type==ConsolePartTypes.CRT_PPI&&pp.at(3,2).type==ConsolePartTypes.WHEEL&&pp.at(0,3)==null,"covering lookup");
  req(pp.atCell(ConsoleHit.cell(3,3))==pp.anchored(ConsoleHit.cell(2,2)),"atCell by covered cell, anchored by origin");
  req(pp.place(ConsolePartTypes.DIGITS,0,3,2,1,null)!=null&&pp.place(ConsolePartTypes.CRT_A,2,0,2,1,null)!=null,"2x1 parts");
  req(pp.remove(3,3)!=null&&pp.at(2,2)==null&&pp.size()==3,"remove by any covered cell");
  // NBT round trip + corrupt entries dropped with a warning
  pp.at(0,0).state.putFloat("Bright",0.33f);
  ListTag nbt=pp.toNbt();List<String> warns=new ArrayList<>();ConsolePanelParts back=new ConsolePanelParts();back.fromNbt(nbt,warns::add);
  req(back.size()==3&&warns.isEmpty()&&near(back.at(0,0).state.getFloat("Bright"),0.33,1e-6)&&back.at(2,0).type==ConsolePartTypes.CRT_A,"NBT round trip");
  CompoundTag junk=new CompoundTag();junk.putByte("Cell",(byte)12);junk.putString("Type","buzzer");junk.putByte("W",(byte)1);junk.putByte("H",(byte)1);nbt.add(junk);
  CompoundTag dup=pp.at(0,0).toNbt();nbt.add(dup); // same cell twice -> overlap dropped
  CompoundTag oob=new CompoundTag();oob.putByte("Cell",(byte)ConsoleHit.cell(3,2));oob.putString("Type","wheel");oob.putByte("W",(byte)2);oob.putByte("H",(byte)2);nbt.add(oob);
  warns.clear();back.fromNbt(nbt,warns::add);
  req(back.size()==3&&warns.size()==3,"unknown type / duplicate / out-of-bounds dropped with 3 warnings: "+warns);
  CompoundTag noSize=new CompoundTag();noSize.putByte("Cell",(byte)ConsoleHit.cell(2,3));noSize.putString("Type","knob");
  req(ConsolePart.fromNbt(noSize)!=null&&ConsolePart.fromNbt(noSize).w==1,"missing W/H falls back to type default");
  // label text from item name, clamped to 12
  ConsolePanelParts lp=new ConsolePanelParts();ConsolePart lab=lp.place(ConsolePartTypes.LABEL,0,0,1,1,"ABCDEFGHIJKLMNOP");
  req("ABCDEFGHIJKL".equals(lab.state.getString("Text"))&&"ABCDEFGHIJKL".equals(lab.label),"label clamped to 12");
  // ---- hit mapping
  for(Direction f:new Direction[]{Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST}){
   ConsoleFaceFrame wall=ConsoleFaceFrame.of(ConsolePanelKind.WALL,f,f);
   // viewer stands in front (towards f), their right hand is f.getCounterClockWise(): cell (0,0) = bottom-left
   Direction right=f.getCounterClockWise();
   double[] bl=wall.faceToLocal(0.125,0.125,0);ConsoleHit h=hitLocal(wall,f,bl);req(h!=null&&h.cx==0&&h.cy==0,"wall "+f+" bottom-left cell");
   double[] tr=wall.faceToLocal(0.875,0.875,0);h=hitLocal(wall,f,tr);req(h!=null&&h.cx==3&&h.cy==3,"wall "+f+" top-right cell");
   req(near(tr[0]-bl[0],right.getStepX()*0.75,1e-9)&&near(tr[2]-bl[2],right.getStepZ()*0.75,1e-9)&&near(tr[1]-bl[1],0.75,1e-9),"wall "+f+" right axis = facing ccw, up = +Y");
   req(hitLocal(wall,f.getOpposite(),bl)==null&&hitLocal(wall,Direction.UP,bl)==null,"wall "+f+" other faces rejected");
   // per-cell sweep: every sample maps to its own cell
   for(int cx=0;cx<4;cx++)for(int cy=0;cy<4;cy++){double[] l=wall.faceToLocal((cx+.5)/4,(cy+.5)/4,0);ConsoleHit hh=hitLocal(wall,f,l);req(hh!=null&&hh.cx==cx&&hh.cy==cy&&near(hh.u,.5,1e-6)&&near(hh.v,.5,1e-6),"wall "+f+" cell "+cx+","+cy);}
   // face edge: exactly 1.0 collapses into the last cell, 1.01 is outside
   double[] edge=wall.faceToLocal(1.0,1.0,0);h=hitLocal(wall,f,edge);req(h!=null&&h.cx==3&&h.cy==3,"wall "+f+" edge 1.0 -> last cell");
   req(hitLocal(wall,f,wall.faceToLocal(1.01,0.5,0))==null,"wall "+f+" 1.01 outside");
   double[] c=wall.cellCenterLocal(1,2);for(double d:c)req(d>-0.05&&d<1.05,"cell center inside block "+f);
  }
  // desk: FACING=UP, orientation = screen up; right = orientation.getClockWise()
  for(Direction o:new Direction[]{Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST}){
   ConsoleFaceFrame desk=ConsoleFaceFrame.of(ConsolePanelKind.DESK,Direction.UP,o);
   double[] bl=desk.faceToLocal(0.125,0.125,0),up=desk.faceToLocal(0.125,0.875,0),rt=desk.faceToLocal(0.875,0.125,0);
   req(near(bl[1],1,1e-9)&&near(up[0]-bl[0],o.getStepX()*.75,1e-9)&&near(up[2]-bl[2],o.getStepZ()*.75,1e-9),"desk "+o+" up axis = orientation on the top face");
   Direction r=o.getClockWise();req(near(rt[0]-bl[0],r.getStepX()*.75,1e-9)&&near(rt[2]-bl[2],r.getStepZ()*.75,1e-9),"desk "+o+" right = orientation cw");
   ConsoleHit h=hitLocal(desk,Direction.UP,up);req(h!=null&&h.cx==0&&h.cy==3,"desk "+o+" top-left cell");
   req(hitLocal(desk,o,up)==null&&hitLocal(desk,Direction.DOWN,up)==null,"desk "+o+" only the top face");
  }
  // slant: 30° plane, hit points come from the stepped collision box (UP or FACING faces) and are projected back
  for(Direction f:new Direction[]{Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST}){
   ConsoleFaceFrame sl=ConsoleFaceFrame.of(ConsolePanelKind.SLANT,f,f);
   req(near(sl.upLen,1/Math.cos(Math.toRadians(30)),1e-9),"slant face length 1/cos30");
   req(near(sl.ny,Math.sin(Math.toRadians(30)),1e-9)&&near(sl.nx*f.getStepX()+sl.nz*f.getStepZ(),Math.cos(Math.toRadians(30)),1e-9),"slant normal tilts up 30");
   for(int cx=0;cx<4;cx++)for(int cy=0;cy<4;cy++){
    double[] on=sl.faceToLocal((cx+.5)/4,(cy+.5)/4,0);
    req(on[1]>=0&&on[1]<=1.0001&&on[0]>=-1e-9&&on[0]<=1+1e-9&&on[2]>=-1e-9&&on[2]<=1+1e-9,"slant plane stays inside the block "+f+" "+cx+","+cy);
    for(double off:new double[]{0,0.06,-0.06}){ // step surface is within ~1.5 px of the plane
     double[] l=sl.faceToLocal((cx+.5)/4,(cy+.5)/4,off);
     ConsoleHit h=hitLocal(sl,Direction.UP,l);req(h!=null&&h.cx==cx&&h.cy==cy,"slant "+f+" step-top hit off="+off+" -> "+cx+","+cy+" got "+h);
     h=hitLocal(sl,f,l);req(h!=null&&h.cx==cx&&h.cy==cy,"slant "+f+" step-front hit -> "+cx+","+cy);
    }
   }
   // flat top behind the slope: y=1, deep inside the block -> projects to t>1 -> rejected
   double[] behind={0.5,1.0,0.5};behind[0]-=f.getStepX()*0.45;behind[2]-=f.getStepZ()*0.45;
   req(hitLocal(sl,Direction.UP,behind)==null,"slant "+f+" flat top behind the slope rejected");
   req(hitLocal(sl,f.getOpposite(),sl.faceToLocal(.5,.5,0))==null,"slant "+f+" back face rejected");
   double[] bl=sl.faceToLocal(0.125,0.125,0),tr=sl.faceToLocal(0.875,0.875,0);
   req(tr[1]>bl[1]&&(tr[0]-bl[0])*f.getStepX()+(tr[2]-bl[2])*f.getStepZ()<0,"slant "+f+" up goes up and back into the block");
  }
  req(ConsoleHit.of(null,Direction.UP,0,0,0)==null,"null frame safe");
  ConsoleFaceFrame w=ConsoleFaceFrame.of(ConsolePanelKind.WALL,Direction.NORTH,Direction.NORTH);
  req(ConsoleHit.of(w,Direction.NORTH,Double.NaN,0.5,0)==null&&ConsoleHit.of(w,Direction.NORTH,5,0.5,0)==null,"NaN / far-off local rejected");
  req(ConsoleHit.cell(3,2)==11&&ConsoleHit.cx(11)==3&&ConsoleHit.cy(11)==2&&ConsoleHit.validCell(15)&&!ConsoleHit.validCell(16)&&!ConsoleHit.validCell(-1),"cell = cy*4+cx");
  // ---- console limits
  req(ConsolePartTypes.MAX_PER_CONSOLE==128&&ConsolePartTypes.MAX_CRT_PER_CONSOLE==6,"TK-007 §1.4 limits");
  req(ConsolePartCensus.allows(127,0,false)&&!ConsolePartCensus.allows(128,0,false),"128th part allowed, 129th not");
  req(ConsolePartCensus.allows(10,5,true)&&!ConsolePartCensus.allows(10,6,true)&&ConsolePartCensus.allows(10,6,false),"6 CRT cap only for CRTs");
  System.out.println("PASS console parts "+n+" assertions (types/ports/placement/NBT/hit/limits; live Minecraft and VS NOT_RUN)");
 }
}
'''

MUTATIONS = {
    "hit side check removed": ("console/ConsoleHit.java", "if (frame == null || !frame.acceptsHitSide(hitSide)) return null;",
                               "if (frame == null) return null;"),
    "overlap check removed": ("console/ConsolePanelParts.java", "for (ConsolePart p : parts) if (p.overlaps(cx, cy, w, h)) return false;", ""),
    "part cap 128->1280": ("console/ConsolePartTypes.java", "MAX_PER_CONSOLE = 128", "MAX_PER_CONSOLE = 1280"),
    "slant angle 30->22.5": ("console/ConsolePanelKind.java", "SLANT_DEG = 30.0", "SLANT_DEG = 22.5"),
    "wall right axis flipped": ("console/ConsoleFaceFrame.java",
                                "double[] right = vec(f.getCounterClockWise());\n                double[] up = {0, 1, 0};",
                                "double[] right = vec(f.getClockWise());\n                double[] up = {0, 1, 0};"),
}


def main():
    if "--old" in sys.argv:
        ok = fx.source("console/ConsolePartTypes.java", fx.OLD_REV) is not None
        print(("UNEXPECTED-PASS" if ok else "EXPECTED-FAIL") + " console parts absent on " + fx.OLD_REV)
        sys.exit(2 if ok else 1)
    if "--mutate" in sys.argv:
        killed = fx.run_mutations("PartChecks", HARNESS, MUTATIONS)
        print(f"MUTATION-KILLED {killed}/{len(MUTATIONS)}")
        sys.exit(0 if killed == len(MUTATIONS) else 3)
    t = fx.real_tree()
    t.files["PartChecks.java"] = HARNESS
    ok, out = fx.compile_run(t, "PartChecks")
    print("\n".join(x for x in out.splitlines() if "Picked up" not in x)[-3000:])
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
