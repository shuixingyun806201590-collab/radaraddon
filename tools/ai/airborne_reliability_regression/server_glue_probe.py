#!/usr/bin/env python3
"""Execute selected *actual* BE methods and observation loop against explicit API fixtures.

The methods are extracted unchanged from the current production source. This
checks the server wiring (mixed search, profile, memory, packet estimates and
reset), rather than reimplementing those decisions in a test. The surrounding
Minecraft/Forge class is a fixture: this is not a full Forge compilation.
"""
from pathlib import Path
import argparse
import tempfile
from track_probe import compile_probe, run
from ui_probe import PARSER
from wire_probe import BUFFER


def method(source, marker):
    start = source.index(marker)
    opening = source.index("{", start)
    depth, state, i = 1, "code", opening + 1
    while depth:
        c, nxt = source[i], source[i:i + 2]
        if state == "line":
            if c == "\n": state = "code"
        elif state == "block":
            if nxt == "*/": state, i = "code", i + 1
        elif state in ('"', "'"):
            if c == "\\": i += 1
            elif c == state: state = "code"
        elif nxt == "//": state, i = "line", i + 1
        elif nxt == "/*": state, i = "block", i + 1
        elif c in ('"', "'"): state = c
        elif c == "{": depth += 1
        elif c == "}": depth -= 1
        i += 1
    return source[start:i]


VECTOR = r"""
package net.minecraft.world.phys;
public final class Vec3 {
 public static final Vec3 ZERO=new Vec3(0,0,0);
 public final double x,y,z;
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public Vec3 add(Vec3 v){return new Vec3(x+v.x,y+v.y,z+v.z);}
 public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}
 public Vec3 subtract(Vec3 v){return new Vec3(x-v.x,y-v.y,z-v.z);}
 public Vec3 scale(double s){return new Vec3(x*s,y*s,z*s);}
 public double lengthSqr(){return x*x+y*y+z*z;} public double length(){return Math.sqrt(lengthSqr());}
 public double horizontalDistanceSqr(){return x*x+z*z;} public double horizontalDistance(){return Math.sqrt(horizontalDistanceSqr());}
 public Vec3 normalize(){double n=length();return n<1e-10?ZERO:scale(1/n);}
 public double dot(Vec3 v){return x*v.x+y*v.y+z*v.z;}
 public Vec3 cross(Vec3 v){return new Vec3(y*v.z-z*v.y,z*v.x-x*v.z,x*v.y-y*v.x);}
 public double distanceTo(Vec3 v){return subtract(v).length();}
 public double distanceToSqr(Vec3 v){return subtract(v).lengthSqr();}
}
"""

HEADER = r"""
package com.yourname.radaraddon.block.entity;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.radar.*;
import com.yourname.radaraddon.network.*;
import com.yourname.radaraddon.vs2.VsShipCache;
public class AirborneRadarBlockEntity {
 public enum AirborneMode {TWS,SCR,STT,HMS}
 private AirborneMode mode=AirborneMode.TWS;
 private boolean powered=true,rfReady=true,scanAuto=true,scanVolumeConfigured,manualCueHeld,trackDwell,lockPainted,eoAim,profileKnown;
 private AirborneRadarProfile radarProfile=AirborneRadarProfile.AESA;
 private static final int IFF_SEARCH_RANGE=8000;
 private final AirborneTrackFile trackFile=new AirborneTrackFile();
 private final AirborneScanCue scanCue=new AirborneScanCue();
 private final Map<Long,Long> decoyHoldUntil=new HashMap<>();
 private final List<AirborneRadarTarget> searchResults=new ArrayList<>();
 private final List<Long> candidateShipIds=new ArrayList<>(),lockedShipIds=new ArrayList<>();
 private float scanAzHalf=60,scanElHalf=20,scrScanAngle,scrScanEl,userAzWorld,userElWorld,volAzWorld,volElWorld,volAzHalfEff,volElHalfEff;
 private int paintSerial,iffCode,threatDirection,missileThreatDir,changes,sends;
 private boolean isLocked,missileThreatActive,headTrackEnabled;
 private BlockPos worldPosition=new BlockPos(),linkedLaserPod;
 private Level level=new ServerLevel();
 private long eoLockId;
 private AirborneMode guidanceMode=AirborneMode.TWS;
 private com.yourname.radaraddon.sensor.RadarFrame lastSensorFrame;
 private com.yourname.radaraddon.sensor.RadarJamVerdict lastJam=com.yourname.radaraddon.sensor.RadarJamVerdict.NONE;
 private void setChanged(){changes++;} private void syncToClients(ServerLevel sl){sends++;}
 private void publishLocks(ServerLevel sl){} private void removeLockInternal(long id){}
 private Vec3 airborneOrigin(ServerLevel sl){return Vec3.ZERO;} private Vec3 noseDir(ServerLevel sl){return new Vec3(1,0,0);}
 private void replaceContact(AirborneRadarTarget t){searchResults.removeIf(x->x.shipId()==t.shipId());searchResults.add(t);}
 private com.yourname.radaraddon.sensor.RadarJamVerdict getLastJam(){return lastJam;}
 private List<Long> getLockedShipIds(){return new ArrayList<>(lockedShipIds);}
 private float getScrScanAngle(){return userAzWorld;}
 private Vec3 getTargetWorldPos(ServerLevel sl,long id){throw new AssertionError("RF packet requested hidden live position");}
 private List<Object> pylonSnaps(){return List.of();} private Object ewSnap(){return null;}
 private int ownIff(ServerLevel sl,long own){return iffCode;}
 private boolean isIffFriend(ServerLevel sl,long own,long other){return other>=300;}
 private boolean radarAccepts(ServerLevel sl,long id){return true;}
 private boolean isOwnAirframe(long id){return id==1;}
"""

TESTS = r"""
 private static int checks;
 private static void check(boolean ok,String text){checks++;if(!ok)throw new AssertionError(text);}
 private static void near(double a,double b,String text){check(Math.abs(a-b)<1e-6,text+" "+a+" != "+b);}
 public static void main(String[] args){
  AirborneRadarBlockEntity b=new AirborneRadarBlockEntity(); ServerLevel sl=(ServerLevel)b.level;
  b.applyRadarProfile(AirborneRadarProfile.SAPFIR_23);
  near(b.scanAzHalf,45,"new Sapfir default width");near(b.scanElHalf,15,"new Sapfir default height");
  check(b.getMaxCandidates()==2,"Sapfir actual BE candidates");near(b.lockRange(),2000,"Sapfir actual BE lock range");
  b.setScanVolume(60,30,sl);near(b.scanAzHalf,45,"server clamps az");near(b.scanElHalf,20,"server clamps el");
  b.applyRadarProfile(AirborneRadarProfile.N001);b.resetSearch(sl);
  near(b.scanAzHalf,60,"N001 reset width");near(b.scanElHalf,20,"N001 reset height");
  check(b.getMaxCandidates()==4,"N001 server candidate cap");near(b.lockRange(),3300,"N001 server lock range");
  b.setScanVolume(60,30,sl);near(b.scanElHalf,25,"N001 server maximum elevation");
  Set<Integer> n001Bars=new HashSet<>();
  for(long t=0;t<75;t+=15)n001Bars.add((int)Math.round(ScanContext.pitchOf(b.rasterContext(sl,new ScanContext(),t).beamDir)));
  check(n001Bars.size()==5,"N001 actual server raster visits all five bars at 15tick cadence");
  b.applyRadarProfile(AirborneRadarProfile.AESA); b.setScanVolume(60,20,sl);
  b.lockedShipIds.add(42L);b.scanCue.tick(0,42,true,true,25,0);
  ScanContext base=new ScanContext();int searches=0,tracks=0;Set<Integer> searchBars=new HashSet<>();
  for(long t=0;t<60;t+=10){
   ScanContext cell=b.rasterContext(sl,base,t);check(cell!=null,"real raster produces a query cell");
   if(b.trackDwell){tracks++;near(b.volAzHalfEff,15,"follow dwell narrow");}
   else {searches++;near(b.volAzHalfEff,60,"locked AESA still searches full azimuth");
    searchBars.add((int)Math.round(ScanContext.pitchOf(cell.beamDir)));}
   near(b.userAzWorld,0,"mixed broad az center stable");near(b.userElWorld,0,"mixed broad el center stable");
  }
  check(searches==4&&tracks==2,"two search dwells per track dwell");
  check(searchBars.size()==4,"all four broad elevation bars survive TWS tracking");
  b.scanAuto=false;b.scanCue.hold();b.rasterContext(sl,base,20);check(!b.trackDwell,"MAN disables followed dwell");
  b.scanAuto=true;b.scanCue.tick(60,42,true,true,25,0);b.applyRadarProfile(AirborneRadarProfile.SAPFIR_23);
  check(!b.interleavedSearch(),"Sapfir retains simpler track schedule");
  b.rasterContext(sl,base,60);check(b.trackDwell,"Sapfir follow is narrow");
  b.trackFile.clear();b.searchResults.clear();sl.setGameTime(100);
  b.observeFresh(List.of(new AirborneRadarTarget(42,new Vec3(1000,0,0),new Vec3(100,0,0),1000,false,false,0,1,0)),100);
  b.rebuildSearchResults(Vec3.ZERO,100);near(b.searchResults.get(0).pos().x,1000,"server picture uses initial observation");
  b.decoyBreak(42,110);check(!b.lockPainted,"decoy clears pending lock refresh");
  b.observeFresh(List.of(new AirborneRadarTarget(42,new Vec3(99999,0,0),Vec3.ZERO,99999,false,false,0,1,0)),120);
  check(b.trackFile.age(42,120)==20,"decoy hold cannot refresh reliable age");
  near(b.trackFile.get(42).x,1000,"decoy hold cannot snap to hidden position");
  b.rebuildSearchResults(Vec3.ZERO,160);near(b.searchResults.get(0).pos().x,1200,"server freezes at bounded estimate");
  check(b.searchResults.get(0).trackState()==AirborneTrackQuality.FROZEN,"server carries frozen state");
  check(b.searchResults.get(0).memoryAge()==60,"server carries reliable observation age");
  b.mode=AirborneMode.TWS;sl.setGameTime(160);
  AirborneRadarDataPacket p=b.buildPacket(Vec3.ZERO,new ArrayList<>(b.searchResults),List.of(),
   new Vec3(99999,0,0),new Vec3(99999,0,0),99999,false,42,"T",true,0,new BlockPos(),false);
  near(p.targetPos.x,1200,"RF primary packet overwrites hidden true input");
  near(p.targetVel.length(),0,"frozen primary packet has no live velocity");
  check(p.scan.profileId==3&&p.scan.rfReady,"real packet constructor carries Sapfir fit/readiness");
  check(p.targets.get(0).trackState()==3,"packet targets preserve state");
  AirborneRadarDataPacket missing=b.buildPacket(Vec3.ZERO,new ArrayList<>(),List.of(),
   new Vec3(99999,0,0),Vec3.ZERO,99999,false,42,"T",true,0,new BlockPos(),false);
  near(missing.targetPos.length(),0,"missing observation cannot leak primary true position");
  b.advanceTrackPicture(sl);check(b.searchResults.size()==1,"aged memory survives while no dwell arrives");
  sl.setGameTime(260);b.advanceTrackPicture(sl);check(b.searchResults.isEmpty(),"no-dwell path retires expired track");
  b.scanVolumeConfigured=true;b.scanAuto=false;b.mode=AirborneMode.STT;b.manualCueHeld=true;b.scrScanEl=20;
  b.candidateShipIds.add(9L);b.eoLockId=77;b.resetSearch(sl);
  check(b.mode==AirborneMode.TWS&&b.scanAuto&&!b.manualCueHeld,"reset restores broad auto search");
  near(b.scanAzHalf,45,"reset restores Sapfir width");near(b.scanElHalf,15,"reset restores Sapfir height");
  check(b.lockedShipIds.isEmpty()&&b.candidateShipIds.isEmpty(),"reset removes RF locks and cues");
  check(b.eoLockId==77,"reset preserves separate EO designation");
  b.rfReady=false;check(!b.isRfReady(),"no antenna is not ready");
  check(b.sends>=2,"volume/reset actually request client synchronization");
  List<Long> requested=new ArrayList<>();for(long id=100;id<120;id++)requested.add(id);
  AirborneRadarProfile[] added={AirborneRadarProfile.ZHUK_ME,AirborneRadarProfile.N011M_BARS,
   AirborneRadarProfile.N035_IRBIS,AirborneRadarProfile.N036_BYELKA};
  for(AirborneRadarProfile fit:added){
   b.applyRadarProfile(fit);b.resetSearch(sl);b.setCues(requested,sl);
   check(b.candidateShipIds.size()==fit.candidates,"actual BE server cue cap "+fit.name);
   near(b.lockRange(),fit.lockRange,"actual BE new lock range "+fit.name);
   b.lockedShipIds.add(42L);b.scanCue.tick(0,42,true,true,25,0);
   check(b.interleavedSearch()==fit.interleavedTws,"actual BE mixed capability "+fit.name);
   b.setScanVolume(60,fit.maxElHalf,sl);
   if(fit.interleavedTws){
    int frame=AirborneScanRaster.frameTicks(60,fit.maxElHalf,fit.dwellTicks);
    int mixed=AirborneScanSchedule.mixedFrameTicks(frame,fit.dwellTicks);
    Set<Integer> seen=new HashSet<>();int broad=0,narrow=0;
    for(long t=0;t<mixed;t+=fit.dwellTicks){
     ScanContext cell=b.rasterContext(sl,base,t);
     if(b.trackDwell){narrow++;near(b.volAzHalfEff,15,"new fit track dwell stays narrow");}
     else{broad++;near(b.volAzHalfEff,60,"new fit retains broad search");seen.add((int)Math.round(ScanContext.pitchOf(cell.beamDir)));}
    }
    check(seen.size()==6,"all six bars retained during new phased fit TWS "+fit.name);
    check(broad==6&&narrow==3,"one query cell per dwell, six search plus three tracking "+fit.name);
   }
   b.lockedShipIds.clear();
  }
  b.applyRadarProfile(AirborneRadarProfile.SAPFIR_23);
  check(b.candidateShipIds.size()==2,"hardware downgrade trims twelve cues to Sapfir two");
  b.mode=AirborneMode.STT;b.setCues(requested,sl);
  check(b.candidateShipIds.size()==1,"non TWS still has one cue");
  b.mode=AirborneMode.TWS;

  VsShipCache.cache.clear();com.yourname.radaraddon.carrier.GhostAircraftRegistry.cache.clear();
  VsShipCache.cache.add(new VsShipCache.CachedShip(501,new Vec3(10000,0,0),Vec3.ZERO));
  VsShipCache.cache.add(new VsShipCache.CachedShip(502,new Vec3(14000,0,0),Vec3.ZERO));
  com.yourname.radaraddon.carrier.GhostAircraftRegistry.cache.add(new com.yourname.radaraddon.carrier.GhostAircraftRegistry.Ghost(-601,501,new Vec3(10000,0,0),Vec3.ZERO));
  com.yourname.radaraddon.carrier.GhostAircraftRegistry.cache.add(new com.yourname.radaraddon.carrier.GhostAircraftRegistry.Ghost(-602,502,new Vec3(14000,0,0),Vec3.ZERO));
  ScanContext farContext=new ScanContext();farContext.maxRange=12000;
  check(b.scanLegacy(sl,farContext).size()==2,"actual legacy block includes 10km ship and ghost with Bars range");
  near(VsShipCache.lastRadius,12000,"legacy cache query receives effective Bars range");
  near(com.yourname.radaraddon.carrier.GhostAircraftRegistry.lastRadius,12000,"legacy ghost query receives Bars range");
  farContext.maxRange=16000;
  check(b.scanLegacy(sl,farContext).size()==4,"actual legacy block includes 14km ship and ghost with upper fit range");
  farContext.maxRange=8000;check(b.scanLegacy(sl,farContext).isEmpty(),"legacy old fit stays at 8km");
  VsShipCache.cache.clear();com.yourname.radaraddon.carrier.GhostAircraftRegistry.cache.clear();

  b.trackFile.clear();b.searchResults.clear();sl.setGameTime(1000);b.powered=true;
  b.observeFresh(List.of(new AirborneRadarTarget(700,new Vec3(10000,0,0),new Vec3(100,0,0),10000,false,true)),1000);
  b.rebuildSearchResults(Vec3.ZERO,1000);
  b.searchResults.add(new AirborneRadarTarget(701,new Vec3(11000,0,0),Vec3.ZERO,11000,false,true));
  b.refreshIffFriends(sl,farContext);
  check(b.searchResults.size()==1&&b.searchResults.get(0).shipId()==700,"8km IFF preserves observed far RF friend but drops unsupported far friend");
  near(VsShipCache.lastRadius,8000,"cooperative IFF query stays at 8km");
  sl.setGameTime(1020);b.advanceTrackPicture(sl);
  check(b.searchResults.get(0).memoryAge()==20,"far RF friend ages rather than reusing cached age zero");
  near(b.searchResults.get(0).pos().x,10100,"far RF friend moves by observed velocity rather than stale friendly cache");
  sl.setGameTime(1160);b.advanceTrackPicture(sl);
  check(b.searchResults.isEmpty(),"far RF friend expires at160 and cannot be revived by friendly cache");
  b.searchResults.add(new AirborneRadarTarget(700,new Vec3(10000,0,0),Vec3.ZERO,10000,false,true));
  b.refreshIffFriends(sl,farContext);check(b.searchResults.isEmpty(),"expired unsupported RF friend cannot return through IFF refresh");
  VsShipCache.cache.add(new VsShipCache.CachedShip(801,new Vec3(7000,0,0),Vec3.ZERO));
  b.lastJam=com.yourname.radaraddon.sensor.RadarJamVerdict.SUPPRESSED;b.refreshIffFriends(sl,farContext);
  check(b.searchResults.size()==1&&b.trackFile.get(801)==null,"near cooperative IFF exists independently of RF slot and jam");
  sl.setGameTime(1200);b.advanceTrackPicture(sl);
  check(b.searchResults.size()==1&&b.searchResults.get(0).shipId()==801,"near cooperative IFF survives no RF dwell");
  b.powered=false;b.refreshIffFriends(sl,farContext);check(b.searchResults.isEmpty(),"power off clears cooperative IFF");
  System.out.println("PASS "+checks+" extracted-production server wiring assertions (API fixtures, not Forge ABI)");
 }
}
"""


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[3])
    root = ap.parse_args().root
    src = root / "src/main/java/com/yourname/radaraddon"
    be = (src / "block/entity/AirborneRadarBlockEntity.java").read_text()
    names = ("public AirborneRadarProfile getRadarProfile(", "public boolean isRfReady(",
             "public Vec3 getObservedTargetPosition(", "private void applyRadarProfile(",
             "private boolean interleavedSearch(", "private void rebuildSearchResults(",
             "private void advanceTrackPicture(", "private void degradeTracks(", "private void decoyBreak(",
             "private int rasterStagger(", "private ScanContext rasterContext(", "public int getMaxCandidates(",
             "private void refreshIffFriends(", "public void setCues(",
             "public double lockRange(", "public void setScanVolume(", "public void resetSearch(",
             "private AirborneRadarDataPacket buildPacket(", "private List<com.yourname.radaraddon.sensor.RadarSpan> packetSpans(")
    methods = "\n".join(method(be, name) for name in names)
    scan = method(be, "private void performScan(")
    observation = scan[scan.index("long primary = lockedShipIds."):scan.index("        trackFile.prune(now);")]
    legacy = method(scan, "if (!usedCore)")
    context = (src / "radar/ScanContext.java").read_text()
    math = "\n".join(method(context, marker) for marker in (
        "public static Vec3 steer(", "public static Vec3 headingToDir(",
        "public static Vec3 dirFromHeadingPitch(", "public static double headingOf(",
        "public static double pitchOf(", "public static double normalizeAngle("))
    fixtures = {
        "com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity": HEADER + methods
            + "\nprivate void observeFresh(List<AirborneRadarTarget> fresh,long now){" + observation + "}\n"
            + "private List<AirborneRadarTarget> scanLegacy(ServerLevel level,ScanContext ctx){boolean usedCore=false;Vec3 radarPos=ctx.origin;long now=level.getGameTime(),myShipId=ctx.ownShipId;List<AirborneRadarTarget> fresh=new ArrayList<>();"
            + legacy + "return fresh;}\n" + TESTS,
        "net.minecraft.world.phys.Vec3": VECTOR,
        "net.minecraft.network.FriendlyByteBuf": BUFFER,
        "net.minecraft.core.BlockPos": "package net.minecraft.core; public final class BlockPos {public int hashCode(){return 0;}}",
        "net.minecraft.world.level.Level": "package net.minecraft.world.level; public class Level {protected long now;public long getGameTime(){return now;}}",
        "net.minecraft.server.level.ServerLevel": "package net.minecraft.server.level;public final class ServerLevel extends net.minecraft.world.level.Level {public void setGameTime(long t){now=t;}}",
        "net.minecraft.util.Mth": "package net.minecraft.util;public final class Mth {public static double clamp(double n,double a,double b){return Math.max(a,Math.min(b,n));}}",
        "com.yourname.radaraddon.block.entity.AesaArrayBlockEntity": "package com.yourname.radaraddon.block.entity;import net.minecraft.world.phys.Vec3;public class AesaArrayBlockEntity {public Vec3 boresightWorld(){return new Vec3(1,0,0);}public double headingDeg(){return 0;}}",
        "com.yourname.radaraddon.block.entity.AirborneMissileTrack": "package com.yourname.radaraddon.block.entity;public final class AirborneMissileTrack {}",
        "com.yourname.radaraddon.radar.AntennaIndex": "package com.yourname.radaraddon.radar;import net.minecraft.server.level.ServerLevel;import net.minecraft.core.BlockPos;import com.yourname.radaraddon.block.entity.AesaArrayBlockEntity;public final class AntennaIndex {public static AesaArrayBlockEntity findAesaForConsole(ServerLevel sl,BlockPos pos){return new AesaArrayBlockEntity();}}",
        "com.yourname.radaraddon.radar.ScanContext": "package com.yourname.radaraddon.radar;import net.minecraft.world.phys.Vec3;import net.minecraft.util.Mth;public final class ScanContext {public double headingDeg,maxRange=8000;public long ownShipId=1;public Vec3 beamDir,origin=Vec3.ZERO;public boolean isOwn(long id){return id==ownShipId;}public boolean targetVisible(Vec3 p){return true;}public boolean inSector(Vec3 p){return true;}public boolean rfDetect(Vec3 p){return p.distanceTo(origin)<=maxRange;} public ScanContext withBeam(Vec3 b,double az,double el){ScanContext c=new ScanContext();c.beamDir=b;return c;} public static long ownShipId(net.minecraft.server.level.ServerLevel sl,net.minecraft.core.BlockPos p){return 1;}\n" + math + "}",
        "com.yourname.radaraddon.radar.SensorScanOps": "package com.yourname.radaraddon.radar;public final class SensorScanOps {public static void ensureSuppressedContact(java.util.List<com.yourname.radaraddon.block.entity.AirborneRadarTarget> ts,net.minecraft.world.phys.Vec3 p,com.yourname.radaraddon.sensor.RadarJamVerdict jam){}}",
        "com.yourname.radaraddon.radar.AirborneRadarDiagnostics": "package com.yourname.radaraddon.radar;public final class AirborneRadarDiagnostics {public static void afterScan(com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity be,net.minecraft.server.level.ServerLevel sl){}}",
        "com.yourname.radaraddon.sensor.RadarFrame": "package com.yourname.radaraddon.sensor;public final class RadarFrame {public java.util.List<RadarSpan> spans;public java.util.List<Object> clutter;public SensorQuality quality;}",
        "com.yourname.radaraddon.sensor.SensorQuality": "package com.yourname.radaraddon.sensor;public final class SensorQuality {public boolean budgetExhausted,lookDown,raining,ducting,thunderNoise;}",
        "com.yourname.radaraddon.sensor.RadarJamVerdict": "package com.yourname.radaraddon.sensor;public enum RadarJamVerdict {NONE,SUPPRESSED}",
        "com.yourname.radaraddon.sensor.RadarJamRules": "package com.yourname.radaraddon.sensor;public final class RadarJamRules {public static boolean suppressed(RadarJamVerdict j){return j==RadarJamVerdict.SUPPRESSED;}}",
        "com.yourname.radaraddon.vs2.VsShipCache": "package com.yourname.radaraddon.vs2;import java.util.*;import net.minecraft.world.phys.Vec3;public final class VsShipCache {public static final List<CachedShip> cache=new ArrayList<>();public static double lastRadius;public record CachedShip(long id,Vec3 pos,Vec3 vel){public Vec3 predictedPos(long now){return pos;}}public static List<CachedShip> queryAround(net.minecraft.server.level.ServerLevel sl,Vec3 p,double radius,double unused){lastRadius=radius;return cache.stream().filter(s->s.pos().distanceTo(p)<=radius).toList();}public static Optional<VsShipCache> get(net.minecraft.server.level.ServerLevel sl,long id){throw new AssertionError(\"RF requested live ship\");}public Vec3 vel(){return Vec3.ZERO;}}",
        "com.yourname.radaraddon.carrier.GhostAircraftRegistry": "package com.yourname.radaraddon.carrier;import java.util.*;import net.minecraft.world.phys.Vec3;public final class GhostAircraftRegistry {public static final List<Ghost> cache=new ArrayList<>();public static double lastRadius;public record Ghost(long id,long hostShipId,Vec3 pos,Vec3 vel){}public static List<Ghost> inRange(net.minecraft.server.level.ServerLevel sl,Vec3 p,double radius){lastRadius=radius;return cache.stream().filter(g->g.pos().distanceTo(p)<=radius).toList();}}",
        "com.yourname.radaraddon.network.AirborneRadarDataPacket": "package com.yourname.radaraddon.network;import java.util.*;import net.minecraft.world.phys.Vec3;import com.yourname.radaraddon.block.entity.AirborneRadarTarget;public final class AirborneRadarDataPacket {public AirborneScanWire scan;public float scrScanEl;public boolean scanAuto;public Vec3 targetPos,targetVel;public List<AirborneRadarTarget> targets;@SuppressWarnings(\"unchecked\") public AirborneRadarDataPacket(Object... a){targets=(List<AirborneRadarTarget>)a[2];targetPos=(Vec3)a[6];targetVel=(Vec3)a[7];}}",
        "ClientSyntaxProbe": PARSER,
    }
    production = [src / path for path in (
        "radar/AirborneRadarProfile.java", "radar/AirborneTrackFile.java", "radar/AirborneTrackSlot.java",
        "radar/AirborneTrackQuality.java", "radar/AirborneScanCue.java", "radar/AirborneScanRaster.java",
        "radar/AirborneScanSchedule.java", "block/entity/AirborneRadarTarget.java",
        "network/AirborneScanWire.java", "sensor/RadarSpan.java")]
    with tempfile.TemporaryDirectory(prefix="airborne-server-glue-") as tmp:
        out = compile_probe(Path(tmp), production, {name.rsplit('.', 1)[-1]: code for name, code in fixtures.items()})
        print(run(["java", "-cp", str(out), "com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity"]).stdout.strip())
        # Parse all cached sources as a separate syntax check; unavailable dependencies do not affect parsing.
        print(run(["java", "-cp", str(out), "ClientSyntaxProbe", *(str(p) for p in sorted(src.rglob("*.java")))]).stdout.strip())


if __name__ == "__main__":
    main()
