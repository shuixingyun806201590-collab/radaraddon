"""PL-008 D2b: the REAL ConsoleCorePorts table (TK-007 §4.1 / §4.2, §9 test_console_ports).

(face, cell) <-> id mapping has no duplicates and matches the §4.2 table literal below (id, dir, type, range, face, cell);
face 3 carries the FC-1 ext.fc_* fire-control ports; unwired IN defaults are all 0 (TK-007 invariant 2); V outputs carry the video kind;
face order = FACING then clockwise from above; core click -> (face, cell) for all four facings; id/cell cross-check in
ConsoleCorePorts.of; end <-> port record. --old: absent on feat/pl008-int. --mutate: each table/hit mutation must fail.
"""
import sys
import console_fixtures as fx

# TK-007 §4.2 copied by hand: face, cell, id, dir, type, min, max
TABLE = [
    (0, 0, "set.pwr", "IN", "B", 0, 1), (0, 1, "set.tx", "IN", "B", 0, 1), (0, 2, "set.range", "IN", "N", 0, 5),
    (0, 3, "set.gain", "IN", "N", 0, 1), (0, 4, "set.mti", "IN", "B", 0, 1), (0, 5, "set.tws", "IN", "B", 0, 1),
    (0, 6, "set.sector_ctr", "IN", "N", 0, 360), (0, 7, "set.sector_w", "IN", "N", 10, 75), (0, 8, "set.az_mark", "IN", "N", 0, 360),
    (0, 9, "set.rng_mark", "IN", "N", 0, 1), (0, 10, "set.iff_int", "IN", "E", 0, 1), (0, 11, "set.mark", "IN", "E", 0, 1),
    (0, 12, "set.send_fcr", "IN", "E", 0, 1), (0, 13, "set.dlink", "IN", "B", 0, 1), (0, 14, "set.bright", "IN", "N", 0, 1),
    (0, 15, "set.freq", "IN", "N", 0, 1),
    (1, 0, "out.pwr_ok", "OUT", "B", 0, 1), (1, 1, "out.warming", "OUT", "B", 0, 1), (1, 2, "out.tx_on", "OUT", "B", 0, 1),
    (1, 3, "out.ant_ok", "OUT", "B", 0, 1), (1, 4, "out.ant_az", "OUT", "N", 0, 360), (1, 5, "out.jammed", "OUT", "B", 0, 1),
    (1, 6, "out.contacts", "OUT", "N", 0, 1024), (1, 7, "out.range_m", "OUT", "N", 0, 9000), (1, 8, "out.dlink_ok", "OUT", "B", 0, 1),
    (1, 9, "out.iff_reply", "OUT", "E", 0, 1), (1, 10, "out.tgt_sel", "OUT", "T", 0, 1),
    # FC-3 火控席敌我识别（右面 11..14）
    (1, 11, "ext.fc_iff", "IN", "E", 0, 1), (1, 12, "ext.fc_iff_code", "IN", "N", 0, 9999),
    (1, 13, "ext.fc_iff_friend", "OUT", "B", 0, 1), (1, 14, "ext.fc_iff_unknown", "OUT", "B", 0, 1),
    (1, 15, "ext.fc_slave", "IN", "B", 0, 1),
    (2, 0, "out.video_ppi", "OUT", "V", 0, 3), (2, 1, "out.video_a", "OUT", "V", 0, 3), (2, 2, "out.video_b", "OUT", "V", 0, 3),
    (2, 3, "out.video_e", "OUT", "V", 0, 4),
    # FC-2：背面 4..15
    (2, 4, "ext.fc_man", "IN", "B", 0, 1), (2, 5, "ext.fc_az_rate", "IN", "N", -1, 1), (2, 6, "ext.fc_el_rate", "IN", "N", -1, 1),
    (2, 7, "ext.fc_gate", "IN", "N", 0, 1), (2, 8, "ext.fc_sel", "IN", "N", 0, 7), (2, 9, "ext.fc_ttg", "OUT", "N", 0, 600),
    (2, 10, "ext.fc_hit", "OUT", "B", 0, 1), (2, 11, "ext.fc_miss", "OUT", "B", 0, 1), (2, 12, "ext.fc_in_gate", "OUT", "B", 0, 1),
    (2, 13, "ext.fc_az", "OUT", "N", 0, 360), (2, 14, "ext.fc_el", "OUT", "N", -10, 90), (2, 15, "out.video_fc", "OUT", "V", 0, 5),
    # FC-1 火控席：左面 ext.fc_*（0..7 IN，8..15 OUT）
    (3, 0, "ext.fc_pwr", "IN", "B", 0, 1), (3, 1, "ext.fc_lock", "IN", "E", 0, 1), (3, 2, "ext.fc_unlock", "IN", "E", 0, 1),
    (3, 3, "ext.fc_tws", "IN", "B", 0, 1), (3, 4, "ext.fc_guid", "IN", "N", 0, 2), (3, 5, "ext.fc_wpn", "IN", "N", 0, 15),
    (3, 6, "ext.fc_arm", "IN", "B", 0, 1), (3, 7, "ext.fc_fire", "IN", "E", 0, 1),
    (3, 8, "ext.fc_on", "OUT", "B", 0, 1), (3, 9, "ext.fc_locked", "OUT", "B", 0, 1), (3, 10, "ext.fc_track", "OUT", "B", 0, 1),
    (3, 11, "ext.fc_quality", "OUT", "N", 0, 1), (3, 12, "ext.fc_range", "OUT", "N", 0, 20000), (3, 13, "ext.fc_hold", "OUT", "B", 0, 1),
    (3, 14, "ext.fc_ready", "OUT", "N", 0, 64), (3, 15, "ext.fc_away", "OUT", "B", 0, 1),
]

HARNESS_HEAD = r'''
import com.yourname.radaraddon.console.*;import net.minecraft.core.*;import java.util.*;
public class PortChecks {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 static boolean near(double a,double b,double e){return Math.abs(a-b)<=e;}
 static final String[][] TABLE = {
'''
HARNESS_TAIL = r'''
 };
 public static void main(String[] a){
  req(ConsoleCorePorts.count()==TABLE.length&&TABLE.length==64,"64 ports = 16 IN + 11 OUT + 4 video + 16 ext.fc (FC-1) + 12 back (FC-2) + 4 right IFF + 1 slave (FC-3); all 4 faces full");
  Set<String> ids=new HashSet<>();Set<Integer> codes=new HashSet<>();
  for(ConsoleCorePorts.Spec s:ConsoleCorePorts.all()){req(ids.add(s.id()),"duplicate id "+s.id());req(codes.add(s.code()),"duplicate cell "+s.face()+"/"+s.cell());}
  for(String[] row:TABLE){int face=Integer.parseInt(row[0]),cell=Integer.parseInt(row[1]);ConsoleCorePorts.Spec s=ConsoleCorePorts.at(face,cell);
   req(s!=null&&s.id().equals(row[2]),"cell ("+face+","+cell+") = "+row[2]+" got "+(s==null?null:s.id()));
   req(s.output()==row[3].equals("OUT"),row[2]+" dir "+row[3]);
   req(s.type().code.equals(row[4]),row[2]+" type "+row[4]);
   req(s.min()==Float.parseFloat(row[5])&&s.max()==Float.parseFloat(row[6]),row[2]+" range "+row[5]+".."+row[6]+" got "+s.min()+".."+s.max());
   req(ConsoleCorePorts.byId(row[2])==s&&ConsoleCorePorts.byCode(ConsoleCorePorts.code(face,cell))==s,row[2]+" id/code lookups agree");
   if(!s.output())req(s.dflt()==0,"unwired IN default is 0/off (invariant 2): "+row[2]);
  }
  for(int c=0;c<16;c++)req(ConsoleCorePorts.at(3,c)!=null&&ConsoleCorePorts.at(3,c).id().startsWith("ext.fc_")&&ConsoleCorePorts.at(3,c).output()==(c>=8),"left face cell "+c+" = ext.fc_* (IN 0..7, OUT 8..15)");
  for(int f=0;f<4;f++)for(int c=0;c<16;c++)req(ConsoleCorePorts.at(f,c)!=null,"core full after FC-3: face "+f+" cell "+c);
  for(int c=4;c<16;c++)req(ConsoleCorePorts.at(2,c)!=null,"back face cell "+c+" used by FC-2");
  req(ConsoleCorePorts.at(4,0)==null&&ConsoleCorePorts.at(-1,0)==null&&ConsoleCorePorts.byCode(64)==null&&ConsoleCorePorts.byId("ext.x")==null,"out of table -> null");
  req(ConsoleCorePorts.byId("out.video_ppi").dflt()==ConsoleCorePorts.VIDEO_PPI&&ConsoleCorePorts.byId("out.video_a").dflt()==ConsoleCorePorts.VIDEO_A&&ConsoleCorePorts.byId("out.video_b").dflt()==ConsoleCorePorts.VIDEO_B,"V outputs carry their kind (1/2/3)");
  req(ConsoleCorePorts.RANGE_STEPS==6&&ConsoleCorePorts.byId("set.range").max()==5,"range 0..5 = 6 steps");
  // port record / end
  ConsolePort p=ConsoleCorePorts.byId("set.sector_w").port();
  req(p.end().core()&&p.end().code()==7&&p.end().dx()==0&&"set.sector_w".equals(p.end().port())&&"core".equals(p.owner())&&p.labelKey().equals("console.port.core.set.sector_w"),"spec -> port record");
  req(p.clamp(5)==10&&p.clamp(80)==75&&p.clamp(Double.NaN)==0,"clamp to 10..75, NaN -> default");
  req(ConsoleCorePorts.of(p.end())!=null&&ConsoleCorePorts.of(new ConsoleCableEnd(0,0,0,true,7,"set.gain"))==null&&ConsoleCorePorts.of(new ConsoleCableEnd(1,0,0,false,7,"set.sector_w"))==null,"of(end) needs code+id match and a core end");
  // faces: FACING then clockwise from above
  req(ConsoleCorePorts.faceDirection(Direction.NORTH,0)==Direction.NORTH&&ConsoleCorePorts.faceDirection(Direction.NORTH,1)==Direction.EAST&&ConsoleCorePorts.faceDirection(Direction.NORTH,2)==Direction.SOUTH&&ConsoleCorePorts.faceDirection(Direction.NORTH,3)==Direction.WEST,"north: N/E/S/W");
  req(ConsoleCorePorts.faceDirection(Direction.WEST,1)==Direction.NORTH&&ConsoleCorePorts.faceOf(Direction.WEST,Direction.NORTH)==1&&ConsoleCorePorts.faceOf(Direction.WEST,Direction.UP)==-1,"west: right = north; top is no face");
  // click -> (face, cell) for every facing: cell (0,0) is bottom-left when looking at the face
  for(Direction f:new Direction[]{Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST}){
   for(int face=0;face<4;face++){Direction side=ConsoleCorePorts.faceDirection(f,face);ConsoleFaceFrame fr=ConsoleCorePorts.frame(f,face);
    double[] bl=fr.faceToLocal(0.125,0.125,0.0),tr=fr.faceToLocal(0.875,0.875,0.0);
    ConsoleCorePorts.Spec s0=ConsoleCorePorts.hit(f,side,bl[0],bl[1],bl[2]);ConsoleCorePorts.Spec s15=ConsoleCorePorts.hit(f,side,tr[0],tr[1],tr[2]);
    req(s0==ConsoleCorePorts.at(face,0),"facing "+f+" face "+face+" bottom-left -> cell 0");
    req(s15==ConsoleCorePorts.at(face,15),"facing "+f+" face "+face+" top-right -> cell 15 ("+(s15==null?"null":s15.id())+")");
    req(bl[1]<tr[1],"up is +y on every side");
   }
   req(ConsoleCorePorts.hit(f,Direction.UP,0.5,1.0,0.5)==null,"top face -> no port");
  }
  // north-facing core, front face: cell 2 (set.range) is the third from the left when looking south at the north face
  ConsoleFaceFrame front=ConsoleCorePorts.frame(Direction.NORTH,0);double[] c2=front.faceToLocal((2+0.5)/4,0.125,0);
  req(near(c2[2],0.0,1e-9)&&near(c2[0],1-(2.5/4),1e-9)&&ConsoleCorePorts.hit(Direction.NORTH,Direction.NORTH,c2[0],c2[1],c2[2]).id().equals("set.range"),"front face cell 2 = set.range at x="+c2[0]);
  System.out.println("PASS console ports "+n+" assertions (table vs TK-007 4.2 / faces / click mapping; live Minecraft NOT_RUN)");
 }
}
'''


def harness():
    rows = ",\n".join("  {" + ", ".join('"%s"' % v for v in row) + "}" for row in TABLE)
    return HARNESS_HEAD + rows + HARNESS_TAIL


MUTATIONS = {
    "tx/range cells swapped": ("console/ConsoleCorePorts.java", 'in(1, "set.tx", ConsoleSignal.B, 0, 1);\n        in(2, "set.range", ConsoleSignal.N, 0, RANGE_STEPS - 1);',
                               'in(2, "set.tx", ConsoleSignal.B, 0, 1);\n        in(1, "set.range", ConsoleSignal.N, 0, RANGE_STEPS - 1);'),
    "gain type N->B": ("console/ConsoleCorePorts.java", 'in(3, "set.gain", ConsoleSignal.N, 0, 1);', 'in(3, "set.gain", ConsoleSignal.B, 0, 1);'),
    "sector_w range": ("console/ConsoleCorePorts.java", 'in(7, "set.sector_w", ConsoleSignal.N, 10, 75);', 'in(7, "set.sector_w", ConsoleSignal.N, 0, 90);'),
    "pwr default on": ("console/ConsoleCorePorts.java", 'reg(new Spec(FACE_IN, cell, id, false, type, min, max, 0));', 'reg(new Spec(FACE_IN, cell, id, false, type, min, max, id.equals("set.pwr") ? 1 : 0));'),
    "faces counter-clockwise": ("console/ConsoleCorePorts.java", 'd = d.getClockWise();', 'd = d.getCounterClockWise();'),
    "id renamed": ("console/ConsoleCorePorts.java", '"out.tgt_sel"', '"out.target"'),
}


def main():
    if "--old" in sys.argv:
        ok = fx.source("console/ConsoleCorePorts.java", fx.OLD_REV_D2B) is not None
        print(("UNEXPECTED-PASS" if ok else "EXPECTED-FAIL") + " ConsoleCorePorts absent on " + fx.OLD_REV_D2B)
        sys.exit(2 if ok else 1)
    if "--mutate" in sys.argv:
        killed = fx.run_mutations("PortChecks", harness(), MUTATIONS)
        print(f"MUTATION-KILLED {killed}/{len(MUTATIONS)}")
        sys.exit(0 if killed == len(MUTATIONS) else 3)
    t = fx.real_tree()
    t.files["PortChecks.java"] = harness()
    ok, out = fx.compile_run(t, "PortChecks")
    print("\n".join(x for x in out.splitlines() if "Picked up" not in x)[-3000:])
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
