#!/usr/bin/env python3
"""Compile the real contact adapter/window geometry against small Minecraft boundary stubs.

Targets ESM timestamps, mixed-TWS/STT windows, HMS and FCR feed transitions. The real
AirborneFeed declaration and both complete packet update methods are extracted unchanged;
only their external packet/map/world boundaries are fixtures.
This does not test Minecraft rendering or Forge event registration.
"""
from pathlib import Path
import argparse
import re
import tempfile

from track_probe import compile_probe, run

STUBS = {
    "com/yourname/radaraddon/client/display/AirborneScopeMarks.java": """
package com.yourname.radaraddon.client.display;
import java.util.List;import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.radar.AirborneCaptureState;
public final class AirborneScopeMarks {
 /*ACTUAL_MARK_CONSTANTS*/
 /*ACTUAL_KIND*/
 /*ACTUAL_EO_KIND*/
 /*ACTUAL_FRESH_KIND*/
}
""",
    "org/jetbrains/annotations/Nullable.java": """
package org.jetbrains.annotations; public @interface Nullable {}
""",
    "net/minecraft/core/BlockPos.java": """
package net.minecraft.core; public record BlockPos(int x,int y,int z){public BlockPos immutable(){return this;}}
""",
    "net/minecraft/world/level/Level.java": """
package net.minecraft.world.level; public class Level {}
""",
    "net/minecraft/world/phys/Vec3.java": """
package net.minecraft.world.phys;
public class Vec3 {public static final Vec3 ZERO=new Vec3(0,0,0);public final double x,y,z;
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public Vec3 add(Vec3 v){return new Vec3(x+v.x,y+v.y,z+v.z);}
 public Vec3 scale(double s){return new Vec3(x*s,y*s,z*s);}}
""",
    "net/minecraft/client/player/LocalPlayer.java": """
package net.minecraft.client.player; public class LocalPlayer {public float getYRot(){return 0;}}
""",
    "net/minecraft/client/Minecraft.java": """
package net.minecraft.client; import net.minecraft.client.player.LocalPlayer;
public class Minecraft {public LocalPlayer player; public static Minecraft getInstance(){return new Minecraft();}}
""",
    "com/yourname/radaraddon/vs2/VS2ReflectionHelper.java": """
package com.yourname.radaraddon.vs2;
import net.minecraft.core.BlockPos;import net.minecraft.world.level.Level;import net.minecraft.world.phys.Vec3;
public class VS2ReflectionHelper {
 public static boolean isVS2Present(){return false;}
 public static Object getShipManagingPos(Level l,BlockPos p){throw new AssertionError("target world lookup");}
 public static Vec3 getShipForward(Object s){throw new AssertionError("target world lookup");}}
""",
    "com/yourname/radaraddon/client/display/PpiFx.java": """
package com.yourname.radaraddon.client.display;
public class PpiFx {public static float wrapDeg(float a){return (a%360+360)%360;}
 public static float worldDirToPpiHeading(double x,double z){return wrapDeg((float)Math.toDegrees(Math.atan2(z,x)));}
 public static float playerYawToPpiHeading(float yaw){return yaw+90;}}
""",
    "com/yourname/radaraddon/block/entity/AirborneRadarBlockEntity.java": """
package com.yourname.radaraddon.block.entity;
public class AirborneRadarBlockEntity {public enum AirborneMode{TWS,SCR,STT,HMS}}
""",
    "com/yourname/radaraddon/network/AirborneScanWire.java": """
package com.yourname.radaraddon.network;
public class AirborneScanWire {public float volAzWorld=Float.NaN,volElWorld,volAzHalf=60,volElHalf=20;
 public float userAzWorld=Float.NaN,userElWorld,userAzHalf=60,userElHalf=20,queryEnvelopeMeters;
 public boolean interleaved,following,rfReady=true;public long eoLockId;public int profileId=2;
 public static final AirborneScanWire EMPTY=new AirborneScanWire();static{EMPTY.profileId=0;EMPTY.rfReady=false;}}
""",
    "com/yourname/radaraddon/network/AirborneFcrDataPacket.java": """
package com.yourname.radaraddon.network;
import java.util.*;import net.minecraft.core.BlockPos;import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
public class AirborneFcrDataPacket {
 public BlockPos pos;public boolean powered,headTrackEnabled,linkedEo;public long slaveLock,gpsShipId,wsoCue;
 public List<AirborneRadarTarget> targets=List.of();public List<Long> cues=List.of();
 public List<AirbornePylonSnap> pylons=List.of();public com.yourname.radaraddon.ew.EwPodSnap ew;
}
""",
    "com/yourname/radaraddon/network/AirborneRadarDataPacket.java": """
package com.yourname.radaraddon.network;
import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.block.entity.*;
public class AirborneRadarDataPacket {
 public BlockPos pos,linkedLaserPod;public Vec3 radarPos=Vec3.ZERO,targetPos=Vec3.ZERO,targetVel=Vec3.ZERO;
 public List<AirborneRadarTarget> targets=List.of();public List<Long> lockedShipIds=List.of(),candidates=List.of();
 public long primaryLockedId;public List<AirborneMissileTrack> missiles=List.of();
 public boolean powered=true,scanAuto,burnThrough,isLocked,missileThreatActive,headTrackEnabled,aesa;
 public AirborneRadarBlockEntity.AirborneMode mode=AirborneRadarBlockEntity.AirborneMode.TWS;
 public float scrScanAngle,scrScanEl;public AirborneScanWire scan=AirborneScanWire.EMPTY;
 public double antennaAngle,targetDistance;public int threatDirection=-1,missileThreatDir=-1;
 public String guidanceMode="",channelShortName="";public List<AirbornePylonSnap> pylons=List.of();
 public List<com.yourname.radaraddon.sensor.RadarSpan> spans=List.of();
 public List<com.yourname.radaraddon.sensor.ClutterSample> clutter=List.of();
 public boolean budgetExhausted,lookDown,raining,ducting,thunderNoise;public com.yourname.radaraddon.ew.EwPodSnap ew;
}
""",
    "com/yourname/radaraddon/block/entity/AirborneMissileTrack.java": """
package com.yourname.radaraddon.block.entity; public class AirborneMissileTrack {}
""",
    "com/yourname/radaraddon/network/AirbornePylonSnap.java": """
package com.yourname.radaraddon.network; public class AirbornePylonSnap {}
""",
    "com/yourname/radaraddon/network/AirborneEsmPlotSnap.java": """
package com.yourname.radaraddon.network; public class AirborneEsmPlotSnap {}
""",
    "com/yourname/radaraddon/sensor/RadarSpan.java": """
package com.yourname.radaraddon.sensor; public class RadarSpan {}
""",
    "com/yourname/radaraddon/sensor/ClutterSample.java": """
package com.yourname.radaraddon.sensor; public class ClutterSample {}
""",
    "com/yourname/radaraddon/ew/EwPodSnap.java": """
package com.yourname.radaraddon.ew; public class EwPodSnap {public static final EwPodSnap EMPTY=new EwPodSnap();}
""",
    "com/yourname/radaraddon/client/display/SensorFeedCache.java": """
package com.yourname.radaraddon.client.display;
import java.util.*;import net.minecraft.world.phys.Vec3;import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.block.entity.*;import com.yourname.radaraddon.network.*;
public class SensorFeedCache {
 /*ACTUAL_FEED_DECLARATION*/
 private static final Map<BlockPos,AirborneFeed> AIRBORNE=new HashMap<>();
 public static void seed(BlockPos pos,AirborneFeed feed){AIRBORNE.put(pos,feed);}
 public static AirborneFeed getAirborne(BlockPos pos){return AIRBORNE.get(pos);}
 private static Vec3 worldPosOf(BlockPos pos){return new Vec3(pos.x(),pos.y(),pos.z());}
 /*ACTUAL_FCR_UPDATE*/
 /*ACTUAL_RADAR_UPDATE*/
}
""",
}

HARNESS = r"""
import java.util.*;
import com.yourname.radaraddon.client.display.*;
import com.yourname.radaraddon.block.entity.*;
import com.yourname.radaraddon.radar.AirborneRadarProfile;
import com.yourname.radaraddon.radar.AirborneTrackFile;
import com.yourname.radaraddon.radar.AirborneTrackQuality;
import com.yourname.radaraddon.radar.RadarObservation;
import com.yourname.radaraddon.network.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
public class ContactAdapterProbe {
 private static int checks;
 private static void check(boolean b,String n){checks++;if(!b)throw new AssertionError(n);}
 private static void near(double a,double b,String n){check(Math.abs(a-b)<1e-6,n);}
 public static void main(String[] args){
  SensorFeedCache.AirborneFeed f=new SensorFeedCache.AirborneFeed(new BlockPos(1,2,3));
  f.fromRadar=true;f.aesa=true;f.scan=new AirborneScanWire();
  f.updatedAtMs=10000;f.observationUpdatedAtMs=1000;
  near(AirborneContactView.elapsed(f,10000),9000,"unrelated fresh ESM packet does not renew RF observation");
  AirborneRadarTarget target=new AirborneRadarTarget(7,new Vec3(100,20,50),new Vec3(40,0,0),120,false,false,0,1,0);
  near(AirborneContactView.opacity(target,f,10000),0,"stale observation fades despite recent ESM timestamp");
  near(AirborneContactView.position(target,f,10000).x,114,"old contact never moves beyond capped interpolation");
  target=new AirborneRadarTarget(7,new Vec3(100,20,50),new Vec3(40,0,0),120,true,false,80,.4f,3);
  near(AirborneContactView.position(target,f,10000).x,100,"frozen RF adapter ignores velocity");
  check(AirborneContactView.degraded(target,f),"jammed enemy has degraded marker");
  check(AirborneContactView.label(target,f).equals("LOST"),"frozen adapter labels lost");
  f.scan.eoLockId=7;
  check(!AirborneContactView.degraded(target,f),"EO keeps its independent presentation rules");
  near(AirborneContactView.opacity(target,f,10000),1,"EO is not faded by the RF memory timer");
  f.scan.eoLockId=0;
  f.scan.interleaved=true;f.scan.userAzWorld=100;f.scan.userElWorld=32;
  f.scan.userAzHalf=60;f.scan.userElHalf=20;
  f.scan.volAzWorld=110;f.scan.volElWorld=42;f.scan.volAzHalf=15;f.scan.volElHalf=10;
  f.scan.following=true;
  near(AirbornePpiGeom.scanAzCenter(f,0),100,"mixed track dwell keeps broad search azimuth center");
  near(AirbornePpiGeom.scanElCenter(f),32,"mixed track dwell keeps broad search world elevation");
  near(AirbornePpiGeom.scanAzHalf(f),60,"mixed track dwell does not shrink display width");
  near(AirbornePpiGeom.scanElHalf(f),20,"mixed track dwell does not shrink display height");
  f.scan.following=false;f.scan.volAzWorld=100;f.scan.volElWorld=32;
  near(AirbornePpiGeom.scanAzCenter(f,0),100,"search/track dwell switch does not jump display");
  f.scan.interleaved=false;f.scan.volAzWorld=110;f.scan.volElWorld=42;
  near(AirbornePpiGeom.scanAzCenter(f,0),110,"nonmixed window follows effective server scan center");
  near(AirbornePpiGeom.scanElCenter(f),42,"climbing aircraft keeps world scan elevation");
  near(AirbornePpiGeom.scanAzHalf(f),15,"nonmixed actual scan width");
  f.scan.volAzWorld=Float.NaN;f.mode=AirborneRadarBlockEntity.AirborneMode.STT;
  near(AirbornePpiGeom.rangeMeters(f),8000,"actual STT geometry without lock retains selected range");
  f.primaryLockedId=7;f.targets=List.of(new AirborneRadarTarget(7,new Vec3(0,100,100),Vec3.ZERO,1500,false,false,0,1,0));
  f.antennaAngle=0;
  near(AirbornePpiGeom.scanAzCenter(f,0),90,"STT display follows observation rather than antenna boresight");
  near(AirbornePpiGeom.scanElCenter(f),45,"STT display elevation follows observation");
  near(AirbornePpiGeom.rangeMeters(f),3000,"existing STT acquired-target zoom retained");
  near(AirbornePpiGeom.scanAzHalf(f),15,"STT locked narrow window retained");
  check(!AirbornePpiGeom.inPpiView(f,8,0,100,0),"STT retained secondary is neither painted nor selectable");
  check(AirbornePpiGeom.inPpiView(f,7,0,100,0),"STT primary remains in shared display/pick view");
  f.mode=AirborneRadarBlockEntity.AirborneMode.TWS;f.scan.volAzWorld=0;f.scan.volAzHalf=10;
  check(AirbornePpiGeom.inPpiView(f,8,100,10,0),"steered narrow fan keeps a target near its center");
  check(!AirbornePpiGeom.inPpiView(f,8,100,30,0),"unpainted retained sector target cannot be selected");
  check(!AirbornePpiGeom.inPpiView(f,8,9000,0,0),"range clipping shared by painting and picking");
  f.scan.volAzWorld=90;
  check(AirbornePpiGeom.inPpiSector(f,0,100,0),"clutter and target sector follows steered scan");
  check(!AirbornePpiGeom.inPpiSector(f,100,0,0),"old nose sector does not leak clutter outside steered fan");
  // The fitted 120-degree fan is width-limited: floor(244 / sin(60 degrees)) = 281.
  int[] fanOrigin=AirbornePpiGeom.ppiOrigin(512,true);
  check(fanOrigin[0]==256 && fanOrigin[1]==312 && fanOrigin[2]==281,"wall AESA uses exact painter origin and radius");
  float[] fanUv=AirbornePpiGeom.ppiUv(4000,0,0,8000,512,true);
  near(fanUv[0],.5,"nose-axis target stays horizontally centered");
  near(fanUv[1],172.0/512,"half-range wall AESA pick is at the drawn point");
  float[] circleUv=AirbornePpiGeom.ppiUv(4000,0,0,8000,512,false);
  near(circleUv[1],136.0/512,"mechanical PPI uses its own centered circle radius");
  near(fanUv[1]-circleUv[1],36.0/512,"AESA and the centered circle retain distinct pick projections");
  f.fromRadar=false;f.scan.profileId=0;
  check(AirborneContactView.status(f).equals("WSO DATA"),"remote WSO feed is not mislabeled as disconnected RF hardware");
  f.powered=false;
  check(AirborneContactView.status(f).equals("WSO OFF"),"WSO off state stays explicit");
  // Production legacy aesa means a fixed nose-array mounting path, also used by Sapfir and N001.
  // Hardware identity/candidate/dwell rules come from profileId, independently of this layout flag.
  f.fromRadar=true;f.powered=true;f.aesa=true;f.primaryLockedId=0;
  f.scan.profileId=4;f.scan.volAzWorld=115;f.scan.volElWorld=35;f.scan.volAzHalf=60;f.scan.volElHalf=25;
  check(AirborneContactView.status(f).equals("倒卡雷达 SEARCH"),"N001 model is shown through the actual status adapter");
  near(AirbornePpiGeom.scanElHalf(f),25,"N001 final elevation setting survives the display adapter");
  near(AirbornePpiGeom.scanElCenter(f),35,"N001 pitched scan window stays centered on the real scan axis");
  double forwardX=3000*Math.cos(Math.toRadians(115)),forwardZ=3000*Math.sin(Math.toRadians(115));
  float[] n001Uv=AirbornePpiGeom.ppiUv(forwardX,forwardZ,115,8000,512,f.aesa);
  near(n001Uv[0],.5,"actual N001 fixed-nose layout centers a forward observation");
  near(n001Uv[1],207.0/512,"actual N001 uses the painter's front-fan origin/radius");
  check(AirbornePpiGeom.inPpiView(f,7,forwardX,forwardZ,115),"N001 forward target remains inside the actual fan");
  check(!AirbornePpiGeom.inPpiView(f,7,3000,0,115),"N001 fixed-nose fan clips a retained out-of-sector target");
  for(int fixedProfile:new int[]{2,3,4,5,6,7,8}){
   f.scan.profileId=fixedProfile;
   float[] fixedUv=AirbornePpiGeom.ppiUv(forwardX,forwardZ,115,8000,512,f.aesa);
   near(fixedUv[0],n001Uv[0],"fixed nose radar model changes do not jump the target horizontally");
   near(fixedUv[1],n001Uv[1],"fixed nose radar model changes do not jump the target vertically");
  }
  f.scan.profileId=4;
  check(AirborneContactView.status(f).startsWith("倒卡雷达"),"legacy aesa layout flag does not mislabel N001 as AESA");
  f.scan.profileId=1;f.aesa=false;
  float[] pdUv=AirbornePpiGeom.ppiUv(forwardX,forwardZ,115,8000,512,f.aesa);
  near(pdUv[1],166.0/512,"ordinary antenna PD retains the separate false-flag circular layout");
  near(n001Uv[1]-pdUv[1],41.0/512,"different antenna mounting layouts retain their measured separation");
  f.aesa=true;f.scan.volAzWorld=0;f.scan.volElWorld=0;f.scan.volAzHalf=60;f.scan.volElHalf=20;
  f.scan.userAzWorld=0;f.scan.userElWorld=0;f.scan.userAzHalf=60;f.scan.userElHalf=20;
  f.updatedAtMs=f.observationUpdatedAtMs=10000;
  AirborneRadarTarget weak=new AirborneRadarTarget(7,new Vec3(100,20,50),new Vec3(20,0,0),120,true,false,40,.4f,2,3,0,30,4);
  AirborneRadarTarget frozen=new AirborneRadarTarget(7,new Vec3(100,20,50),Vec3.ZERO,120,true,false,100,.4f,3,3,0,60,7);
  for(int id=1;id<=8;id++){
   f.scan.profileId=id;f.scan.interleaved=false;f.displayRange=16000;
   check(AirborneContactView.status(f).equals(AirborneRadarProfile.labelOf(id)+" SEARCH"),"actual new model status "+id);
   int range=20000;
   near(AirbornePpiGeom.rangeMeters(f),range,"PPI and wall share unbounded model-independent display scaling "+id);
   check(AirbornePpiGeom.inPpiView(f,7,range*.9,0,0),"new model far observation can be drawn and picked "+id);
   check(!AirbornePpiGeom.inPpiView(f,7,range+1,0,0),"new model clips beyond range for both draw and pick "+id);
   // Avoid the half-pixel rounding tie at exactly 50% of the odd 451-pixel radius.
   float[] plot=AirbornePpiGeom.ppiUv(range*.4,0,0,AirbornePpiGeom.rangeMeters(f),512,f.aesa);
   float[] sameFraction=AirbornePpiGeom.ppiUv(3200,0,0,8000,512,f.aesa);
   near(plot[1],sameFraction[1],"extended-range pick and painting keep the same normalized observation point "+id);
   check(AirborneContactView.degraded(weak,f),"new hardware retains jammed weak marker "+id);
   check(AirborneContactView.opacity(weak,f,10000)>0,"new hardware does not one-vote-hide degraded history "+id);
   check(AirborneContactView.label(weak,f).equals("JAM MEM"),"receiver capture memory label survives all hardware "+id);
   near(AirborneContactView.position(frozen,f,10350).x,100,"new hardware never re-pins frozen history "+id);
   near(AirborneContactView.opacity(frozen,f,13000),0,"new hardware still expires stale history "+id);
   f.mode=AirborneRadarBlockEntity.AirborneMode.STT;
   near(AirbornePpiGeom.rangeMeters(f),range,"empty STT preserves each model's extended display range "+id);
   f.mode=AirborneRadarBlockEntity.AirborneMode.TWS;
   if(AirborneRadarProfile.fromId(id).interleavedTws){
    f.scan.interleaved=true;f.scan.following=true;f.scan.volAzWorld=10;f.scan.volElWorld=12;f.scan.volAzHalf=15;
    near(AirbornePpiGeom.scanAzCenter(f,0),0,"PESA/AESA track dwell keeps broad window center "+id);
    near(AirbornePpiGeom.scanAzHalf(f),60,"PESA/AESA track dwell keeps broad window extent "+id);
    check(AirborneContactView.status(f).endsWith(" TWS FOLLOW"),"tracking dwell is distinct from stable capture "+id);
    f.scan.following=false;
    check(AirborneContactView.status(f).endsWith(" TWS SEARCH"),"broad search dwell status "+id);
    f.scan.interleaved=false;f.scan.volAzWorld=0;f.scan.volElWorld=0;f.scan.volAzHalf=60;
   }
  }
  f.scan.profileId=4;f.displayRange=16000;
  near(AirbornePpiGeom.rangeMeters(f),20000,"N001 inherits display scale without a nominal capability cap");
  f.scan.profileId=6;
  near(AirbornePpiGeom.rangeMeters(f),20000,"Bars uses the same display scales");
  f.displayRange=4000;f.scan.profileId=8;
  near(AirbornePpiGeom.rangeMeters(f),4000,"manual near setting survives hardware upgrade");
  f.fromRadar=false;f.scan.profileId=0;f.displayRange=16000;
  near(AirbornePpiGeom.rangeMeters(f),20000,"unknown WSO source has no hidden eight-km display ceiling");
  check(AirborneContactView.status(f).equals("WSO DATA"),"WSO remains explicitly separate from a named RF fit");
  f.fromRadar=true;f.scan.profileId=99;
  check(AirborneContactView.profileId(f)==0,"adapter normalizes unknown hardware ids");
  check(AirborneContactView.status(f).startsWith("未识别射频天线"),"unknown hardware does not masquerade as PD");
  BlockPos radar=new BlockPos(30,60,90),seat=new BlockPos(31,60,90);
  SensorFeedCache.AirborneFeed source=new SensorFeedCache.AirborneFeed(radar);
  source.fromRadar=true;source.aesa=true;source.scan=new AirborneScanWire();source.scan.profileId=8;
  source.scan.interleaved=true;source.scan.following=true;source.scan.eoLockId=999;
  source.scrScanAngle=120;source.scrScanEl=18;source.scanAuto=true;source.antennaAngle=230;source.displayRange=16000;
  source.burnThrough=true;source.threatDirection=45;source.budgetExhausted=true;
  source.spans=List.of(new com.yourname.radaraddon.sensor.RadarSpan());
  SensorFeedCache.seed(radar,source);SensorFeedCache.seed(seat,source);
  AirborneFcrDataPacket packet=new AirborneFcrDataPacket();packet.pos=seat;packet.powered=true;
  packet.headTrackEnabled=true;packet.linkedEo=true;packet.slaveLock=7;packet.wsoCue=8;
  packet.targets=List.of(weak);packet.cues=List.of(7L);packet.pylons=List.of(new AirbornePylonSnap());
  packet.ew=new com.yourname.radaraddon.ew.EwPodSnap();
  SensorFeedCache.putAirborneFromFcr(packet);
  SensorFeedCache.AirborneFeed wso=SensorFeedCache.getAirborne(seat);
  check(wso!=source&&wso.pos.equals(seat),"actual FCR update detaches a temporary source-radar alias");
  check(SensorFeedCache.getAirborne(radar)==source&&source.fromRadar&&source.scan.profileId==8,
      "clearing WSO metadata never clears the source radar's real fit");
  near(source.displayRange,16000,"source radar retains its selected sixteen-km range");
  check(!wso.fromRadar&&!wso.aesa&&wso.scan==AirborneScanWire.EMPTY,
      "actual FCR update resets source identity, fixed-nose geometry and scan wire");
  near(wso.scrScanAngle,0,"WSO does not inherit a previous radar's scan azimuth");
  near(wso.scrScanEl,0,"WSO does not inherit a previous radar's scan elevation");
  near(wso.antennaAngle,0,"WSO has no guessed antenna heading");
  check(!wso.scanAuto&&!wso.scan.interleaved&&!wso.scan.following&&!wso.scan.rfReady&&wso.scan.eoLockId==0,
      "unknown WSO fit has no inherited RF scheduling/readiness/EO lock flags");
  near(wso.displayRange,20000,"actual FCR update migrates inherited sixteen outward to twenty");
  near(AirborneDisplayRange.cycleFar(wso.displayRange,AirborneContactView.rangeExtent(wso)),40000,
      "WSO far control uses shared extended display scales");
  check(AirborneContactView.status(wso).equals("WSO DATA"),"actual FCR cache update has unknown WSO status");
  check(wso.spans.isEmpty()&&!wso.burnThrough&&wso.threatDirection==-1&&!wso.budgetExhausted,
      "unprovided RF-only fields stay at fresh unknown defaults after alias separation");
  check(wso.targets.equals(packet.targets)&&wso.targets!=packet.targets&&wso.primaryLockedId==7
      &&wso.lockedShipIds.equals(List.of(7L)),"actual FCR target and primary-lock data still populate the cache");
  check(wso.candidates.equals(List.of(8L,7L))&&wso.powered&&wso.headTrackEnabled&&wso.hasLinkedLaserPod,
      "actual FCR cues, WSO priority and available system flags stay intact");
  check(wso.pylons.equals(packet.pylons)&&wso.ew==packet.ew,"actual FCR payload keeps pylons and EW data");
  check(wso.generation==1&&wso.updatedAtMs>0&&wso.observationUpdatedAtMs==wso.updatedAtMs,
      "actual FCR target update renews observations exactly once");
  wso.displayRange=4000;wso.hasEsm=true;wso.esmPlots=List.of(new AirborneEsmPlotSnap());
  wso.scan=new AirborneScanWire();wso.scan.profileId=8;wso.aesa=true;wso.scrScanAngle=88;wso.scrScanEl=22;
  wso.scanAuto=true;wso.antennaAngle=77;
  SensorFeedCache.putAirborneFromFcr(packet);
  check(SensorFeedCache.getAirborne(seat)==wso,"normal WSO updates retain their own cache object");
  near(wso.displayRange,4000,"actual FCR refresh preserves a manually selected near range");
  check(wso.scan==AirborneScanWire.EMPTY&&!wso.aesa&&!wso.fromRadar&&wso.scrScanAngle==0&&wso.scrScanEl==0
      &&!wso.scanAuto&&wso.antennaAngle==0,"actual FCR refresh also clears stale RF fields on an existing WSO feed");
  check(wso.hasEsm&&wso.esmPlots.size()==1&&wso.generation==2,
      "independent WSO ESM data survives an ordinary FCR observation refresh");
  SensorFeedCache.putAirborneFromFcr(null);
  check(wso.generation==2,"null FCR update does not modify the feed");
  AirborneRadarDataPacket headPacket=new AirborneRadarDataPacket();headPacket.pos=new BlockPos(93,65,91);
  headPacket.mode=AirborneRadarBlockEntity.AirborneMode.HMS;headPacket.headTrackEnabled=true;
  headPacket.primaryLockedId=777;headPacket.lockedShipIds=List.of(777L);
  headPacket.targetPos=new Vec3(100,200,350);headPacket.targetVel=new Vec3(10,0,0);headPacket.targetDistance=400;
  headPacket.scan=new AirborneScanWire();headPacket.scan.rfReady=false;
  SensorFeedCache.putAirborne(headPacket);SensorFeedCache.AirborneFeed head=SensorFeedCache.getAirborne(headPacket.pos);
  AirborneRadarTarget headTarget=AirborneContactView.primary(head);
  check(head.targets.size()==1&&head.hmsLockId==777&&headTarget!=null,"actual HMS packet provides head observation even without an RF target list");
  check(headTarget.captureState()==0&&!head.scan.rfReady&&!AirborneContactView.stable(headTarget,head),
      "HMS display neither fabricates capture two nor enables disconnected RF hardware");
  check(AirborneContactView.hms(headTarget,head)&&AirborneContactView.label(headTarget,head).equals("HMS LOK"),
      "server-confirmed close-range head track retains independent lock indication");
  check(AirborneContactView.status(head).contains("HMS LOK")&&AirborneContactView.status(head).endsWith("NO RF"),
      "HMS head tracking and RF absence are both explicit");
  near(AirborneContactView.opacity(headTarget,head,head.observationUpdatedAtMs),1,"HMS box remains visible with no RF antenna");
  near(AirborneContactView.position(headTarget,head,head.observationUpdatedAtMs+350).x,103.5,
      "HMS projection uses only received head observation and bounded interpolation");
  check(AirborneScopeMarks.kind(headTarget,777,List.of(777L),false,false,AirborneContactView.hms(headTarget,head),
      AirborneContactView.stable(headTarget,head))==AirborneScopeMarks.LOCK,"actual shared symbol retains dedicated HMS lock box");
  head.observationUpdatedAtMs-=4000;head.updatedAtMs=System.currentTimeMillis();
  check(!AirborneContactView.hms(headTarget,head)&&!AirborneContactView.selectable(headTarget,head),
      "unrelated heartbeat cannot renew a stale HMS head observation");
  near(AirborneContactView.opacity(headTarget,head,System.currentTimeMillis()),0,"stale HMS body is not repurposed as an RF plot");
  headPacket.mode=AirborneRadarBlockEntity.AirborneMode.TWS;
  headPacket.targets=List.of(new AirborneRadarTarget(777,headPacket.targetPos,headPacket.targetVel,400,false,false));
  SensorFeedCache.putAirborne(headPacket);head=SensorFeedCache.getAirborne(headPacket.pos);headTarget=AirborneContactView.primary(head);
  check(head.hmsLockId==0&&!AirborneContactView.hms(headTarget,head)&&!AirborneContactView.stable(headTarget,head),
      "ordinary RF primary ID cannot inherit HMS lock authority or claim stable capture");
  head.mode=AirborneRadarBlockEntity.AirborneMode.HMS;
  check(!AirborneContactView.hms(headTarget,head),"optimistic client mode switch is not a server head-track confirmation");
  headPacket.mode=AirborneRadarBlockEntity.AirborneMode.HMS;headPacket.targetPos=new Vec3(Double.NaN,200,350);headPacket.targets=List.of();
  SensorFeedCache.putAirborne(headPacket);head=SensorFeedCache.getAirborne(headPacket.pos);
  check(head.hmsLockId==0&&head.targets.isEmpty(),"invalid HMS body cannot create a target box");
  headPacket.targetPos=new Vec3(100,200,350);headPacket.scan.eoLockId=777;
  headPacket.targets=List.of(new AirborneRadarTarget(777,headPacket.targetPos,headPacket.targetVel,400,false,false));
  SensorFeedCache.putAirborne(headPacket);head=SensorFeedCache.getAirborne(headPacket.pos);headTarget=AirborneContactView.primary(head);
  check(head.hmsLockId==0&&AirborneContactView.eo(headTarget,head)&&AirborneContactView.label(headTarget,head).equals("EO"),
      "EO remains independent while the panel is in HMS mode");
  wso.hmsLockId=777;SensorFeedCache.putAirborneFromFcr(packet);
  check(wso.hmsLockId==0,"FCR cache refresh cannot inherit an old HMS-only source marker");
  f.fromRadar=true;f.powered=true;f.scan=new AirborneScanWire();f.primaryLockedId=0;
  f.mode=AirborneRadarBlockEntity.AirborneMode.TWS;f.displayRange=8000;
  f.updatedAtMs=f.observationUpdatedAtMs=System.currentTimeMillis();
  f.targets=List.of(new AirborneRadarTarget(77,new Vec3(90000,0,0),Vec3.ZERO,90000,false,false,0,.9f,0));
  near(AirborneDisplayRange.maximum(AirborneContactView.rangeExtent(f)),160000,"received far contact extends scales beyond forty km");
  f.scan.queryEnvelopeMeters=330000;
  near(AirborneDisplayRange.maximum(AirborneContactView.rangeExtent(f)),640000,"public budget may expose a larger scale without world lookup");
  f.scan.queryEnvelopeMeters=0;
  f.targets=List.of(new AirborneRadarTarget(0,new Vec3(900000,0,0),Vec3.ZERO,900000,true,false,0,.9f,0),
      new AirborneRadarTarget(77,new Vec3(90000,0,0),Vec3.ZERO,90000,false,false,160,.9f,3));
  near(AirborneDisplayRange.maximum(AirborneContactView.rangeExtent(f)),40000,"snow and expired plots do not reveal far extent");
  AirborneRadarTarget memory=new AirborneRadarTarget(77,new Vec3(45000,0,0),Vec3.ZERO,45000,true,false,120,.2f,3,3,0,300,40);
  f.targets=List.of(memory);f.primaryLockedId=77;f.lockedShipIds=List.of(77L);
  check(AirborneContactView.selectable(memory,f),"visible memory may ask the server to reacquire");
  check(!AirborneContactView.stable(memory,f)&&AirborneContactView.label(memory,f).equals("JAM MEM"),"memory never masquerades as stable despite primary/locked IDs");
  near(AirborneDisplayRange.maximum(AirborneContactView.rangeExtent(f)),80000,"visible memory can extend display scale");
  for(int capture=0;capture<=4;capture++){
   AirborneRadarTarget observed=new AirborneRadarTarget(77,new Vec3(100,0,0),Vec3.ZERO,100,false,false,0,.9f,0,capture,.37f,20,2);
   f.targets=List.of(observed);
   check(AirborneContactView.stable(observed,f)==(capture==2),"only server capture two enables stable display "+capture);
   check(AirborneContactView.captureStatus(f).equals(AirborneContactStyle.captureLabel(capture,.37f)),"primary request cannot invent capture state "+capture);
   int mark=AirborneScopeMarks.kind(observed,77,List.of(77L),false,false);
   check(mark==(capture==2?AirborneScopeMarks.LOCK:capture>=3?AirborneScopeMarks.DEGRADED:AirborneScopeMarks.SELECT),
       "actual shared PPI/HUD symbol does not invent a stable box "+capture);
   check(AirborneScopeMarks.kind(observed,77,List.of(77L),false,false,true)==AirborneScopeMarks.LOCK,
       "explicit EO path keeps its independent box "+capture);
  }
  f.targets=List.of(new AirborneRadarTarget(77,new Vec3(100,0,0),Vec3.ZERO,100,false,false,0,1,0));
  check(!AirborneContactView.stable(f.targets.get(0),f)&&AirborneContactView.captureStatus(f).equals("CAND"),
      "legacy constructor plus locked IDs remains candidate");
  AirborneRadarTarget stale=new AirborneRadarTarget(77,new Vec3(100,0,0),Vec3.ZERO,100,false,false,40,.9f,0,2,1,20,2);
  f.targets=List.of(stale);f.observationUpdatedAtMs=System.currentTimeMillis()-1100;
  check(!AirborneContactView.stable(stale,f)&&AirborneContactView.label(stale,f).equals("STALE"),
      "packet age withdraws stable label without inventing a capture transition");
  check(stale.captureState()==2&&AirborneContactView.selectable(stale,f),"stale stable snapshot remains a selectable bounded memory");
  check(AirborneScopeMarks.kind(stale,77,List.of(77L),false,false,false,AirborneContactView.stable(stale,f))==AirborneScopeMarks.SELECT,
      "real symbol path withdraws a stale solid lock box");
  AirborneRadarTarget forcedMemory=new AirborneRadarTarget(77,new Vec3(100,0,0),new Vec3(40,0,0),100,false,false,10,.9f,0,3,0,20,2);
  f.observationUpdatedAtMs=30000;
  check(Math.abs(AirborneContactView.opacity(forcedMemory,f,30000)-AirborneContactView.opacity(forcedMemory,f,30460))>.1,
      "capture memory flashes even while its independent motion state still has LIVE grace");
  check(!forcedMemory.jammed()&&forcedMemory.trackState()==0&&forcedMemory.captureState()==3,
      "memory presentation does not fabricate jamming or change server motion/capture state");
  AirborneTrackFile tracks=new AirborneTrackFile();tracks.setSourceKey(22);
  tracks.observe(77,100,20,50,40,2,-3,1000,false,false,.99f,4.0,5,1);
  for(int age:new int[]{0,10,20,21,40,53,59,60,80,120}){
   RadarObservation observation=tracks.observation(77,1000+age),next=tracks.observation(77,1007+age);
   AirborneRadarTarget measured=new AirborneRadarTarget(77,new Vec3(observation.x,observation.y,observation.z),
       new Vec3(observation.vx,observation.vy,observation.vz),100,false,false,observation.ageTicks,observation.quality,
       AirborneTrackQuality.state(tracks.get(77),1000+age),observation.captureState,observation.captureProgress,
       observation.positionErrorMeters,observation.velocityErrorMps);
   f.observationUpdatedAtMs=20000;
   Vec3 interpolated=AirborneContactView.position(measured,f,20350);
   near(interpolated.x,next.x,"real track/observation packet interval x stays continuous "+age);
   near(interpolated.y,next.y,"real track/observation packet interval y stays continuous "+age);
   near(interpolated.z,next.z,"real track/observation packet interval z stays continuous "+age);
   if(age==40){
    double oldDoubleCoast=observation.x+observation.vx*(AirborneTrackQuality.coastSeconds(47)-AirborneTrackQuality.coastSeconds(40));
    check(interpolated.x>oldDoubleCoast+1,"real instantaneous velocity demonstrates the old double-decay error");
   }
  }
  System.out.println("PASS "+checks+" contact adapter/window assertions (Minecraft boundary stubs)");
 }
}
"""


def java_block(source: str, marker: str) -> str:
    """Extract the actual declaration/method, including its complete balanced body."""
    start = source.index(marker)
    opening = source.index("{", start)
    depth = 0
    for index in range(opening, len(source)):
        if source[index] == "{":
            depth += 1
        elif source[index] == "}":
            depth -= 1
            if depth == 0:
                return source[start:index + 1]
    raise AssertionError("Unclosed actual Java body: " + marker)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[3])
    args = parser.parse_args()
    source = args.root / "src/main/java/com/yourname/radaraddon"
    cache_source = (source / "client/display/SensorFeedCache.java").read_text(encoding="utf-8")
    feed_declaration = java_block(cache_source, "public static final class AirborneFeed")
    fcr_update = java_block(cache_source, "public static void putAirborneFromFcr(")
    radar_update = java_block(cache_source, "public static void putAirborne(AirborneRadarDataPacket pkt)")
    mark_source = (source / "client/display/AirborneScopeMarks.java").read_text(encoding="utf-8")
    mark_constants = "\n".join(re.findall(r"    public static final int [A-Z_]+ = \d+;", mark_source))
    kind_marker = "public static int kind(AirborneRadarTarget t, long primary, List<Long> locked,\n                           boolean selected, boolean cue"
    mark_kind = java_block(mark_source, kind_marker + ")")
    mark_eo_kind = java_block(mark_source, kind_marker + ", boolean eo)")
    mark_fresh_kind = java_block(mark_source, kind_marker + ", boolean eo, boolean stableDisplay)")
    with tempfile.TemporaryDirectory(prefix="airborne-adapter-probe-") as tmp:
        work = Path(tmp)
        stubs = []
        for name, text in STUBS.items():
            if name.endswith("/SensorFeedCache.java"):
                text = text.replace("/*ACTUAL_FEED_DECLARATION*/", feed_declaration)
                text = text.replace("/*ACTUAL_FCR_UPDATE*/", fcr_update)
                text = text.replace("/*ACTUAL_RADAR_UPDATE*/", radar_update)
            if name.endswith("/AirborneScopeMarks.java"):
                text = text.replace("/*ACTUAL_MARK_CONSTANTS*/", mark_constants)
                text = text.replace("/*ACTUAL_KIND*/", mark_kind)
                text = text.replace("/*ACTUAL_EO_KIND*/", mark_eo_kind)
                text = text.replace("/*ACTUAL_FRESH_KIND*/", mark_fresh_kind)
            path = work / "stubs" / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding="utf-8")
            stubs.append(path)
        output = compile_probe(work, stubs + [
            source / "radar/AirborneTrackSlot.java", source / "radar/AirborneTrackFile.java",
            source / "radar/AirborneTrackQuality.java", source / "radar/AirborneRadarProfile.java",
            source / "radar/AirborneCaptureState.java", source / "radar/RadarObservation.java",
            source / "block/entity/AirborneRadarTarget.java",
            source / "client/display/AirborneContactStyle.java",
            source / "client/display/AirborneDisplayRange.java",
            source / "client/display/AirborneContactView.java",
            source / "client/display/AirbornePpiGeom.java",
        ], {"ContactAdapterProbe": HARNESS})
        print(run(["java", "-cp", str(output), "ContactAdapterProbe"]).stdout.strip())


if __name__ == "__main__":
    main()
