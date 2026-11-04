"""ECS-2 protocol: REAL Ecs2FramePacket / Ecs2HudPacket codecs (byte-exact FriendlyByteBuf fixture).

Round trip of a full frame and HUD picture; every truncation length is rejected; oversized list counts,
unknown codes and non-finite floats are rejected. Channel contract: main channel message count is unchanged
against ddd81f49 and its protocol moved 365 -> 366; the ECS-2 channel registers ids 0..2 under version 1.
--old: the ECS-2 codec does not exist on ddd81f49 (must fail).
"""
import re
import subprocess
import sys
import test_ecs_radar as base
import ecs2_fixtures as fx

HARNESS = r'''
import com.yourname.radaraddon.ecs2.*;import com.yourname.radaraddon.aps.ApsMode;import net.minecraft.core.*;import net.minecraft.network.*;import java.util.*;
public class NetChecks {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 static boolean rejects(byte[] b,boolean frame){try{if(frame)Ecs2FramePacket.decode(new FriendlyByteBuf(b));else Ecs2HudPacket.decode(new FriendlyByteBuf(b));}catch(RuntimeException e){return true;}return false;}
 static byte[] enc(Ecs2FramePacket p){FriendlyByteBuf o=new FriendlyByteBuf();Ecs2FramePacket.encode(p,o);return o.bytes();}
 public static void main(String[] a){
  UUID t1=new UUID(1,2),t2=Ecs2Station.airId(42);
  var frame=new Ecs2Frame(EcsDoctrine.preset(EcsDoctrine.PRESET_MAX).encode(),ApsMode.SEMI.ordinal(),true,
   List.of(new EcsFrameTrack(t1,EcsThreatClass.CRUISE.code,140,EcsRejectReason.WAIT_RESULT.code,5,1,2,1),new EcsFrameTrack(t2,EcsThreatClass.AIRCRAFT.code,77,EcsRejectReason.PENDING.code,2,0,-1,0)),
   List.of(new EcsFrameCard(t2,EcsShooterKind.FLEET_SAM.code,3,EcsThreatClass.AIRCRAFT.code,40,200,false)),
   List.of(new EcsShooterState(0,EcsShooterKind.VLS,123456789L,"VLS",1.5,2,-3,2,4,0,0,100,true,0f,false,30,400,null),new EcsShooterState(1,EcsShooterKind.CIWS,99L,"CIWS",-4,1,6,96,96,0,0,20,false,-45f,true,0,180,t1)),
   List.of(new EcsFrameInterceptor(t1,0,10,20,30,1,2,true,50,60)),List.of(new EcsFlash(EcsLogCode.HIT,1,2,3,99)),
   List.of(new EcsLogEntry(5,EcsLogCode.AUTO_FIRE,0,1,"1A2B",2),new EcsLogEntry(6,EcsLogCode.MODE,-1,-1,"----",2)),
   new long[]{1,2,3,4,5,6,7,8,9,64},new int[]{0,3,0,7},
   List.of(new EcsAntennaOption(new BlockPos(1,2,3).asLong(),"SEA-01",12.5f,1800,0,true,true,false,true,true,700,0)),42);
  byte[] b=enc(new Ecs2FramePacket(BlockPos.ZERO,frame));
  var back=Ecs2FramePacket.decode(new FriendlyByteBuf(b)).frame;
  req(Arrays.equals(back.doctrine(),frame.doctrine())&&back.mode()==frame.mode()&&back.customSaved(),"doctrine/mode round trip");
  req(back.tracks().equals(frame.tracks())&&back.cards().equals(frame.cards()),"tracks/cards round trip");
  req(back.shooters().get(1).target().equals(t1)&&back.shooters().get(0).key()==123456789L&&back.shooters().get(1).firing(),"shooters round trip");
  req(back.interceptors().equals(frame.interceptors())&&back.flashes().equals(frame.flashes())&&back.log().equals(frame.log()),"interceptors/flashes/log round trip");
  req(Arrays.equals(back.stats(),frame.stats())&&Arrays.equals(back.tally(),frame.tally())&&back.antennas().equals(frame.antennas())&&back.logSeq()==42,"stats/tally/antennas round trip");
  // v2 hull plan round trip / truncation / bad shape
  var hp=new EcsHullPlan(3,2,2f,-4f,-3f,1f,1f,0f,0f,1f,new byte[]{0,3,5,1,0,9});
  byte[] hb0=enc(new Ecs2FramePacket(BlockPos.ZERO,frame.withHull(hp)));
  req(Ecs2FramePacket.decode(new FriendlyByteBuf(hb0)).frame.hull().equals(hp),"hull plan round trip");
  for(int i=b.length-1;i<hb0.length;i++)req(rejects(Arrays.copyOf(hb0,i),true),"truncated hull at "+i+" rejected");
  byte[] hx=hb0.clone();hx[b.length-3]=(byte)49;req(rejects(hx,true),"hull cols above 48 rejected");
  hx=hb0.clone();hx[b.length-2]=0;req(rejects(hx,true),"hull with zero rows rejected");
  req(!back.hull().present(),"no hull = ground console");
  byte[] vf=enc(new Ecs2FramePacket(BlockPos.ZERO,frame.withVsFlags(3)));req(Ecs2FramePacket.decode(new FriendlyByteBuf(vf)).frame.vsFlags()==3,"VS switch flags round trip");
  byte[] vb=vf.clone();vb[vb.length-1]=4;req(rejects(vb,true),"unknown VS flag bit rejected");
  for(int i=0;i<b.length;i++)req(rejects(Arrays.copyOf(b,i),true),"truncated frame at "+i+" rejected");
  // doctrine length byte sits after the 8-byte position
  byte[] bad=b.clone();bad[8]=5;req(rejects(bad,true),"wrong doctrine length");
  int afterDoctrine=8+1+EcsDoctrine.LENGTH*4;bad=b.clone();bad[afterDoctrine]=9;req(rejects(bad,true),"mode out of range");
  bad=b.clone();bad[afterDoctrine+2]=65;req(rejects(bad,true),"track count above 64");
  bad=b.clone();bad[afterDoctrine+3+16]=(byte)EcsThreatClass.COUNT;req(rejects(bad,true),"unknown threat class");
  // a shooter float set to NaN
  var nan=new Ecs2Frame(frame.doctrine(),0,false,List.of(),List.of(),List.of(new EcsShooterState(0,EcsShooterKind.VLS,1,"V",Double.NaN,0,0,0,0,0,0,0,true,0,false,0,1,null)),List.of(),List.of(),List.of(),new long[10],new int[0],List.of(),0);
  req(rejects(enc(new Ecs2FramePacket(BlockPos.ZERO,nan)),true),"non-finite shooter position rejected");
  // encoder caps oversize lists instead of writing an undecodable packet
  List<EcsFrameTrack> many=new ArrayList<>();for(int i=0;i<100;i++)many.add(new EcsFrameTrack(new UUID(9,i),0,1,0,0,0,0,0));
  var big=new Ecs2Frame(frame.doctrine(),0,false,many,List.of(),List.of(),List.of(),List.of(),List.of(),new long[10],new int[0],List.of(),0);
  req(Ecs2FramePacket.decode(new FriendlyByteBuf(enc(new Ecs2FramePacket(BlockPos.ZERO,big)))).frame.tracks().size()==Ecs2Frame.MAX_TRACKS,"encoder caps at 64 tracks");
  // HUD
  var hud=new Ecs2Hud(ApsMode.AUTO.ordinal(),3,2,7,List.of(new EcsHudThreat(45f,300f,2.5f,EcsThreatClass.ANTI_SHIP.code,140,true),new EcsHudThreat(270f,900f,-1f,EcsThreatClass.AIRCRAFT.code,60,false)));
  FriendlyByteBuf o=new FriendlyByteBuf();Ecs2HudPacket.encode(new Ecs2HudPacket(BlockPos.ZERO,hud),o);byte[] hb=o.bytes();
  var hb2=Ecs2HudPacket.decode(new FriendlyByteBuf(hb)).hud;req(hb2.equals(hud),"HUD round trip");
  for(int i=0;i<hb.length;i++)req(rejects(Arrays.copyOf(hb,i),false),"truncated HUD at "+i+" rejected");
  bad=hb.clone();bad[9]=7;req(rejects(bad,false),"HUD alert above 3");
  bad=hb.clone();bad[19]=9;req(rejects(bad,false),"HUD threat count above 8");
  System.out.println("PASS ECS-2 net "+n+" assertions (frame/HUD codecs)");
 }
}
'''


def channel_contract():
    root = fx.ROOT
    main = (root / "src/main/java/com/yourname/radaraddon/network/RadarAddonNetwork.java").read_text(encoding="utf-8")
    old = subprocess.run(["git", "-C", str(root), "show", fx.OLD_REV + ":src/main/java/com/yourname/radaraddon/network/RadarAddonNetwork.java"],
                         capture_output=True, text=True, encoding="utf-8").stdout
    count = lambda s: len(re.findall(r"registerMessage\(", s))
    assert count(main) == count(old), ("main channel message count changed", count(main), count(old))
    pv = int(re.search(r'PROTOCOL_VERSION = "(\d+)"', main).group(1))
    # >= : ECS-2 needs its 366 bump; later tasks bump again (AR-1 went to 367 on the same main channel).
    assert pv >= 366, ("main protocol", pv)
    ecs2 = (root / "src/main/java/com/yourname/radaraddon/ecs2/Ecs2Network.java").read_text(encoding="utf-8")
    assert 'VERSION = "2"' in ecs2 and '"ecs2"' in ecs2  # v2 = ECS-UI hull plan on the frame tail
    ids = re.findall(r"registerMessage\((\d+),", ecs2)
    assert ids == ["0", "1", "2"], ids
    mod = (root / "src/main/java/com/yourname/radaraddon/RadarAddonMod.java").read_text(encoding="utf-8")
    assert "ecs2.Ecs2Network.register()" in mod, "channel registered in common setup"
    print(f"PASS channel contract: main messages {count(main)} (= {fx.OLD_REV}), main protocol {pv} (>= 366), ecs2 v2 ids 0..2")


if __name__ == "__main__":
    if "--old" in sys.argv:
        ok = fx.source("ecs2/Ecs2FramePacket.java", fx.OLD_REV) is not None
        print(("UNEXPECTED-PASS" if ok else "EXPECTED-FAIL") + " ECS-2 codec absent on " + fx.OLD_REV)
        sys.exit(2 if ok else 1)
    channel_contract()
    f = base.tree()
    f['NetChecks.java'] = HARNESS
    r = base.run(f, 'NetChecks')
    print("\n".join(x for x in (r.stdout + r.stderr).splitlines() if "Picked up" not in x)[-2500:])
    sys.exit(r.returncode)
