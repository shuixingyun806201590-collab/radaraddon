#!/usr/bin/env python3
"""Run the production Java contact-display rules and parse the changed client sources.

This verifies measurement-only motion, finite fade, scan-window math and the STT
empty-lock range regression. It does not replace a Forge client visual test.
"""
from pathlib import Path
import argparse
import tempfile

from track_probe import compile_probe, run

BEHAVIOR = r"""
import com.yourname.radaraddon.client.display.AirborneContactStyle;
import com.yourname.radaraddon.client.display.AirborneDisplayRange;
import com.yourname.radaraddon.client.display.AirborneHudControls;
import com.yourname.radaraddon.radar.AirborneTrackQuality;
import com.yourname.radaraddon.radar.AirborneRadarProfile;
import com.yourname.radaraddon.radar.AirborneScanRaster;
import com.yourname.radaraddon.radar.AirborneScanSchedule;
public final class ContactDisplayProbe {
 private static int checks;
 private static void check(boolean ok,String name){checks++;if(!ok)throw new AssertionError(name);}
 private static void near(double a,double b,String name){check(Math.abs(a-b)<1e-9,name+": "+a+" != "+b);}
 private static double motion(int state,int age,long elapsed){
  return AirborneContactStyle.extrapolationSeconds(state,age,elapsed);}
 private static float alpha(int state,int age,long elapsed,long now){
  return AirborneContactStyle.opacity(42,state,.7f,state!=0,age,elapsed,now,
   AirborneTrackQuality.FADE_START_TICKS,AirborneTrackQuality.MEMORY_TICKS);}
 public static void main(String[] args){
  near(motion(0,0,350),.35,"fresh packet motion");
  near(motion(0,0,8000),.35,"stalled connection cannot move forever");
  near(motion(0,0,-100),0,"backward client clock");
  near(motion(3,0,350),0,"explicit frozen state never moves");
  near(motion(3,120,100000),0,"frozen state remains fixed after arbitrarily long wait");
  near(motion(0,60,350),0,"LIVE scan grace cannot restart a frozen estimate");
  near(motion(0,90,350),0,"Sapfir full-frame grace stays still after coast limit");
  near(motion(2,60,350),0,"coast cap never restarts motion");
  check(motion(2,40,350)<motion(2,20,350),"coast visibly decelerates");
  check(motion(2,59,350)>0 && motion(2,59,350)<.05,"last coast interval has no overshoot");
  for(int age=0;age<=160;age++){
   double server=AirborneTrackQuality.coastSeconds(age);
   double velocityScale=age<=20?1:age>=60?0:(60-age)/40.0;
   double display=server+velocityScale*motion(0,age,350);
   near(display,AirborneTrackQuality.coastSeconds(age+7.0),"server/client interpolation continuity age "+age);
   check(display>=server && display<=2.0+1e-9,"estimated track remains within finite coast path");
  }
  double oldDoubleCoast=.5*(AirborneTrackQuality.coastSeconds(47)-AirborneTrackQuality.coastSeconds(40));
  double correctCoast=.5*motion(2,40,350);
  check(correctCoast>oldDoubleCoast,"instantaneous server velocity is not decayed a second time");
  check(alpha(1,10,0,0)>alpha(1,10,0,460),"weak/jam track flashes");
  check(alpha(1,10,0,460)>0,"blink trough retains a readable cue");
  check(alpha(3,100,0,0)>alpha(3,130,0,0),"frozen track fades");
  check(alpha(3,130,0,0)>alpha(3,159,0,0),"fade keeps decreasing");
  near(alpha(3,160,0,0),0,"memory expires");
  near(alpha(0,0,8000,0),0,"stale network frame expires");
  check(AirborneContactStyle.label(1,.7f,false).equals("WEAK"),"weak label");
  check(AirborneContactStyle.label(2,.7f,true).equals("JAM COAST"),"jam coast label");
  check(AirborneContactStyle.label(3,1,false).equals("LOST"),"lost label");
  check(AirborneContactStyle.selectable(3,0,80,160),"visible frozen memory may request reacquisition without declaring a lock");
  check(!AirborneContactStyle.selectable(3,1,160,160),"expired memory cannot be selected");
  check(!AirborneContactStyle.selectable(4,1,80,160),"invalid motion state cannot be selected");
  check(!AirborneContactStyle.selectable(0,1,Double.NaN,160),"invalid observation age cannot be selected");
  check(AirborneContactStyle.captureLabel(0,1).equals("CAND"),"candidate does not become tracking from high progress");
  check(AirborneContactStyle.captureLabel(1,.37f).equals("ACQ 37%"),"acquisition progress stays distinct");
  check(AirborneContactStyle.captureLabel(2,0).equals("TRACK"),"tracking is the server state");
  check(AirborneContactStyle.captureLabel(3,1).equals("MEM"),"memory is not a fire-control solution");
  check(AirborneContactStyle.captureLabel(4,1).equals("LOST"),"lost capture label");
  check(AirborneContactStyle.captureLabel(99,1).equals("LOST"),"invalid capture labels fail closed");
  check(AirborneContactStyle.freshForStable(40,1000),"stable display includes sixty ticks of total age");
  check(!AirborneContactStyle.freshForStable(40,1001),"network latency can withdraw a stale stable indicator");
  check(!AirborneContactStyle.freshForStable(61,0),"old observed age cannot show stable even with a fresh packet");
  check(AirborneContactStyle.selectable(3,0,80,160),"withdrawing stable indication does not discard visible memory");
  check(AirborneContactStyle.selectable(0,1,20,160),"reliable point remains selectable");
  near(AirborneContactStyle.displayRange(8000,true,false,0),8000,"STT without lock keeps 8 km search display");
  near(AirborneContactStyle.displayRange(4000,true,false,0),4000,"STT without lock keeps chosen 4 km");
  near(AirborneContactStyle.displayRange(8000,true,true,1500),3000,"existing acquired-target zoom");
  near(AirborneContactStyle.displayRange(8000,false,true,1500),8000,"TWS range is independent of a lock");
  near(AirborneContactStyle.relativeAz(95,90),5,"steered scan is centered");
  near(AirborneContactStyle.relativeAz(2,358),4,"north crossing does not jump");
  near(AirborneContactStyle.relativeAz(358,2),-4,"reverse north crossing");
  near(AirborneContactStyle.cycleWithinProfile(45,60,10,45),10,"Sapfir azimuth cycles after 45 degrees");
  near(AirborneContactStyle.cycleWithinProfile(20,30,5,20),5,"Sapfir elevation cycles after 20 degrees");
  near(AirborneContactStyle.cycleWithinProfile(30,45,10,45),45,"Sapfir reaches its final azimuth step");
  near(AirborneContactStyle.cycleWithinProfile(45,60,10,60),60,"AESA retains its wider last step");
  near(AirborneContactStyle.cycleWithinProfile(60,10,10,60),10,"AESA still wraps to minimum");
  AirborneRadarProfile n001=AirborneRadarProfile.fromId(4);
  check(n001==AirborneRadarProfile.N001,"N001 wire id resolves to its own profile");
  check(AirborneRadarProfile.shortLabelOf(4).equals("N001"),"N001 PPI label");
  check(AirborneRadarProfile.labelOf(4).contains("N001"),"N001 full status label");
  check(n001.candidates==4,"N001 HUD candidate budget is four");
  check(n001.dwellTicks==15,"N001 UI receives its 15-tick dwell");
  float volume=20f;
  volume=AirborneContactStyle.cycleWithinProfile(volume,AirborneScanRaster.stepElHalf(volume,0),
      AirborneScanRaster.EL_HALF_MIN,n001.maxElHalf);
  near(volume,25,"N001 can select the nonstandard 25-degree final elevation step");
  volume=AirborneContactStyle.cycleWithinProfile(volume,AirborneScanRaster.stepElHalf(volume,0),
      AirborneScanRaster.EL_HALF_MIN,n001.maxElHalf);
  near(volume,5,"N001 final 25-degree step wraps back to five");
  for(float expected:new float[]{10,15,20,25,5}){
   volume=AirborneContactStyle.cycleWithinProfile(volume,AirborneScanRaster.stepElHalf(volume,0),
       AirborneScanRaster.EL_HALF_MIN,n001.maxElHalf);
   near(volume,expected,"N001 complete elevation cycle reaches each profile step");
  }
  float[] halfBeam=AirborneScanRaster.beamAt(7.5,n001.defaultAzHalf,n001.defaultElHalf,n001.dwellTicks);
  near(halfBeam[0],0,"N001 display beam reaches center after half of its own dwell");
  near(AirborneScanRaster.beamAt(14.9,60,20,n001.dwellTicks)[2],0,"N001 display remains in first bar before tick fifteen");
  near(AirborneScanRaster.beamAt(15,60,20,n001.dwellTicks)[2],1,"N001 display switches bar at tick fifteen");
  near(AirborneScanRaster.frameTicks(60,25,n001.dwellTicks),75,"N001 maximum-height display frame uses five 15-tick bars");
  int[] candidates={6,8,10,12}, dwells={12,12,10,8};
  String[] names={"ZHUK-ME","BARS","N035","N036"};
  for(int id=5;id<=8;id++){
   AirborneRadarProfile profile=AirborneRadarProfile.fromId(id);
   check(AirborneRadarProfile.isKnownId(id)&&profile.id==id,"new UI profile is recognised "+id);
   check(AirborneRadarProfile.shortLabelOf(id).equals(names[id-5]),"new PPI short model label "+id);
   check(profile.candidates==candidates[id-5],"new HUD candidate budget "+id);
   check(profile.dwellTicks==dwells[id-5],"new scan display dwell "+id);
   near(AirborneScanRaster.beamAt(profile.dwellTicks*.5,60,20,profile.dwellTicks)[0],0,
       "each new model reaches beam center at half its actual dwell "+id);
   near(AirborneScanRaster.beamAt(profile.dwellTicks-.01,60,20,profile.dwellTicks)[2],0,
       "each new model holds the first bar until its own dwell ends "+id);
   near(AirborneScanRaster.beamAt(profile.dwellTicks,60,20,profile.dwellTicks)[2],1,
       "each new model advances at its own dwell boundary "+id);
   near(AirborneScanRaster.frameTicks(60,20,profile.dwellTicks),4*profile.dwellTicks,
       "new scan display frame does not retain the legacy ten-tick floor "+id);
   if(profile.interleavedTws){
    double search=AirborneScanSchedule.searchTick(profile.dwellTicks*2.5,profile.dwellTicks);
    near(search,profile.dwellTicks*2,"PESA/AESA tracking dwell pauses broad sweep clock "+id);
    near(AirborneScanRaster.beamAt(search,60,20,profile.dwellTicks)[2],2,
        "mixed display keeps the next search bar without skipping it "+id);
   }
  }
  near(AirborneContactStyle.cycleWithinProfile(20,AirborneScanRaster.stepElHalf(20,0),5,
      AirborneRadarProfile.ZHUK_ME.maxElHalf),25,"Zhuk reaches its nonstandard final elevation step");
  near(AirborneContactStyle.cycleWithinProfile(25,AirborneScanRaster.stepElHalf(25,0),5,
      AirborneRadarProfile.ZHUK_ME.maxElHalf),5,"Zhuk final elevation step wraps");
  check(AirborneDisplayRange.DEFAULT_METERS==8000,"every model uses the same startup/reset range");
  for(double extent:new double[]{0,10000,40000,45000,80000,81000}){
   java.util.List<Integer> expected=extent>80000?java.util.List.of(2000,4000,8000,10000,20000,40000,80000,160000)
       :extent>40000?java.util.List.of(2000,4000,8000,10000,20000,40000,80000)
       :java.util.List.of(2000,4000,8000,10000,20000,40000);
   check(AirborneDisplayRange.steps(extent).equals(expected),"observation/query extent extends display options "+extent);
   near(AirborneDisplayRange.snap(16000,extent),20000,"old sixteen-km selection rounds outward rather than clipping contacts "+extent);
   near(AirborneDisplayRange.snap(4000,extent),4000,"extent changes preserve manual near range "+extent);
   near(AirborneDisplayRange.snap(8000,extent),8000,"reset eight stays available "+extent);
   near(AirborneDisplayRange.cycleFar(2000,extent),8000,"third key enters far range from two "+extent);
   near(AirborneDisplayRange.cycleFar(4000,extent),8000,"third key enters far range from four "+extent);
   for(int i=0;i<expected.size();i++){
    int selected=expected.get(i),next=expected.get((i+1)%expected.size());
    int previous=expected.get(Math.floorMod(i-1,expected.size()));
    near(AirborneDisplayRange.cycle(selected,extent,1),next,"header/scroll up range cycle "+extent+":"+selected);
    near(AirborneDisplayRange.cycle(selected,extent,-1),previous,"reverse wheel cycle "+extent+":"+selected);
    near(AirborneDisplayRange.cycle(selected,extent,0),selected,"zero step preserves range "+extent+":"+selected);
    check(AirborneDisplayRange.label(selected,extent).equals(selected/1000+"KM"),"actual numeric range label "+extent+":"+selected);
    check(AirborneDisplayRange.farSelected(selected,extent)==(selected>=8000),"third key selected state "+extent+":"+selected);
    String far=(Math.max(8000,selected)/1000)+"+";
    check(AirborneDisplayRange.farLabel(selected,extent,true).equals(far),"third key label follows selected far range "+extent+":"+selected);
   }
   int far=8000;
   for(int i=2;i<expected.size();i++){
    int next=i+1<expected.size()?expected.get(i+1):8000;
    far=AirborneDisplayRange.cycleFar(far,extent);
    near(far,next,"compact far key visits every available step and wraps "+extent+":"+i);
   }
   String tooltip=AirborneDisplayRange.farTooltip(extent);
   check(tooltip.contains("当前档位：2 / 4 / 8 / 10 / 20 / 40"),"tooltip lists display choices, not a model detection cap "+extent);
   check(tooltip.contains("再次点击切换远程显示量程"),"every radar and unknown WSO source has extended display scales "+extent);
   check(tooltip.contains("不代表保证探测距离"),"display scales are never advertised as guaranteed performance "+extent);
  }
  for(double invalid:new double[]{-1,Double.NaN,Double.POSITIVE_INFINITY}){
   near(AirborneDisplayRange.maximum(invalid),40000,"unknown/invalid extent retains usable base scales "+invalid);
   near(AirborneDisplayRange.snap(80000,invalid),80000,"bad metadata does not shrink a manual far scale "+invalid);
  }
  near(AirborneDisplayRange.snap(80000,10000),80000,"weaker current echo cannot reset a manual display scale");
  near(AirborneDisplayRange.snap(12000,0),20000,"old twelve-km selection also rounds outward");
  near(AirborneDisplayRange.maximum(2000000),2560000,"far observations extend well beyond old sixteen-km display cap");
  check(AirborneDisplayRange.maximum(Double.MAX_VALUE)==Integer.MAX_VALUE,"hostile extent is bounded only by integer representation");
  near(AirborneDisplayRange.cycle(Integer.MAX_VALUE,Double.MAX_VALUE,1),2000,"largest representable scale cycles safely without overflow");
  near(AirborneDisplayRange.snap(2999,1),2000,"legacy lower threshold unchanged");
  near(AirborneDisplayRange.snap(3000,1),4000,"legacy four-km threshold unchanged");
  near(AirborneDisplayRange.snap(6999,1),4000,"legacy upper threshold unchanged");
  near(AirborneDisplayRange.snap(7000,1),8000,"legacy eight-km threshold unchanged");
  near(AirborneDisplayRange.snap(Double.NaN,8),8000,"invalid range returns default");
  boolean immutable=false;
  try{AirborneDisplayRange.steps(8).set(0,16000);}catch(UnsupportedOperationException expected){immutable=true;}
  check(immutable&&AirborneDisplayRange.steps(8).get(0)==2000,"one UI cannot mutate another UI's range table");
  for(int limit:new int[]{2,4,6,8,10,12}){
   java.util.List<Long> cues=new java.util.ArrayList<>();
   for(long id=1;id<=limit;id++)cues.add(id);
   AirborneContactStyle.prioritizeCue(cues,900L,limit);
   check(cues.size()==limit&&cues.get(0)==900L,"WSO handoff has priority without adding an extra HUD box "+limit);
   check(!cues.contains((long)limit),"last ranked candidate yields to new WSO cue "+limit);
   AirborneContactStyle.prioritizeCue(cues,900L,limit);
   check(cues.size()==limit&&cues.get(0)==900L,"repeated WSO handoff does not duplicate candidate "+limit);
   AirborneContactStyle.prioritizeCue(cues,0L,limit);
   check(cues.size()==limit&&!cues.contains(0L),"missing WSO cue leaves bounded candidate list "+limit);
  }
  java.util.List<Long> fullCues=new java.util.ArrayList<>();for(long id=1;id<=12;id++)fullCues.add(id);
  AirborneContactStyle.prioritizeCue(fullCues,0L,4);
  check(fullCues.equals(java.util.List.of(1L,2L,3L,4L)),"candidate downgrade removes excess local boxes");
  near(AirborneContactStyle.tableOffset(4,12,8),4,"twelve candidates retain their last visible page");
  near(AirborneContactStyle.tableOffset(4,10,8),2,"ten candidates clamp to their last visible page");
  near(AirborneContactStyle.tableOffset(4,4,8),0,"downgrade from twelve to four cannot strand the table below its rows");
  near(AirborneContactStyle.tableOffset(4,0,8),0,"empty candidates reset scroll");
  near(AirborneContactStyle.tableSelection(12L,fullCues),-1,"removed selected candidate clears selection");
  near(AirborneContactStyle.tableSelection(3L,java.util.List.of(3L,1L,2L)),0,"reordered candidates preserve selection by ID");
  near(AirborneContactStyle.tableSelection(0L,fullCues),-1,"unselected table remains unselected");
  for(int row=0;row<8;row++){
   int top=AirborneContactStyle.tableRowTop(100,row,11);
   near(AirborneContactStyle.tableRowAt(top,100,11,8),row,"painted row top selects that row "+row);
   near(AirborneContactStyle.tableRowAt(top+10,100,11,8),row,"painted row bottom pixel selects that row "+row);
   near(AirborneContactStyle.tableRowAt(top+10.999,100,11,8),row,"fractional pointer stays in painted row "+row);
   near(AirborneContactStyle.tableRowAt(top+11,100,11,8),row==7?-1:row+1,"half-open row border "+row);
  }
  near(AirborneContactStyle.tableRowAt(100,100,11,8),-1,"top table padding is not a target row");
  near(AirborneContactStyle.tableRowAt(188,100,11,8),7,"eighth row bottom never selects unseen ninth candidate");
  near(AirborneContactStyle.tableRowAt(189,100,11,8),-1,"bottom separator cannot select a ninth row");
  near(AirborneContactStyle.tableRowAt(Double.NaN,100,11,8),-1,"invalid pointer cannot select a target");
  for(int scroll:new int[]{0,2,4}){
   near(AirborneContactStyle.tableRowAt(188,100,11,8)+scroll,7+scroll,"last visible candidate remains correct after scrolling "+scroll);
   near(AirborneContactStyle.tableRowAt(189,100,11,8),-1,"no hidden next candidate at lower edge after scrolling "+scroll);
  }
  for(int width:new int[]{120,150,166,168,183,184,188,190,220,320}){
   check(AirborneHudControls.compactModes(width)==(width<184),"mode-key compaction threshold "+width);
   check(AirborneHudControls.modeKeyCount(width)==(width<184?1:4),"all modes keep either direct or cycle access "+width);
   int x=4;
   for(int i=0;i<AirborneHudControls.modeKeyCount(width);i++)x+=AirborneHudControls.modeKeyWidth(width,i)+AirborneHudControls.GAP;
   x+=2*(AirborneHudControls.NEAR_KEY_WIDTH+AirborneHudControls.GAP);
   near(x,AirborneHudControls.farX(width),"actual sequential key widths reach the tested far-key origin "+width);
   for(int textWidth:new int[]{6,12,18}){
    int shownWidth=AirborneHudControls.cycleHintFits(width,textWidth)?textWidth:Math.min(textWidth,12);
    int farEnd=x+AirborneHudControls.farWidth(shownWidth),unlock=AirborneHudControls.unlockX(width);
    check(farEnd+AirborneHudControls.GAP<=unlock,"far and ULK hitboxes never overlap at actual supported width "+width+":"+textWidth);
    check(x>=0&&unlock+22<=width,"both key hitboxes stay inside the HUD "+width+":"+textWidth);
   }
   for(int textWidth:new int[]{6,12,18,24,30,36,42,48}){
    int count=AirborneHudControls.modeKeyCount(width,textWidth),at=4;
    check(count==0||count==1||count==4,"dynamic mode layout preserves header-cycle access "+width+":"+textWidth);
    for(int i=0;i<count;i++)at+=AirborneHudControls.modeKeyWidthForCount(count,i)+AirborneHudControls.GAP;
    at+=2*(AirborneHudControls.NEAR_KEY_WIDTH+AirborneHudControls.GAP);
    near(at,AirborneHudControls.farX(width,textWidth),"dynamic far geometry matches actual draw sequence "+width+":"+textWidth);
    check(at+AirborneHudControls.farWidth(textWidth)+AirborneHudControls.GAP<=AirborneHudControls.unlockX(width),
      "dynamic far scale up to integer range never overlaps unlock "+width+":"+textWidth);
   }
  }
  near(AirborneContactStyle.quality(Float.NaN),0,"invalid quality is bounded");
  System.out.println("PASS "+checks+" contact display assertions");
 }
}
"""

PARSER = r"""
import java.util.*;
import java.io.*;
import javax.tools.*;
import com.sun.source.util.JavacTask;
public final class ClientSyntaxProbe {
 public static void main(String[] paths)throws Exception{
  JavaCompiler compiler=ToolProvider.getSystemJavaCompiler();
  DiagnosticCollector<JavaFileObject> diagnostics=new DiagnosticCollector<>();
  try(StandardJavaFileManager manager=compiler.getStandardFileManager(diagnostics,null,null)){
   var inputs=manager.getJavaFileObjectsFromStrings(Arrays.asList(paths));
   JavacTask task=(JavacTask)compiler.getTask(null,manager,diagnostics,List.of("-proc:none"),null,inputs);
   for(var ignored:task.parse()){}
   long errors=diagnostics.getDiagnostics().stream().filter(d->d.getKind()==Diagnostic.Kind.ERROR).count();
   if(errors!=0){for(var d:diagnostics.getDiagnostics())System.err.println(d);throw new AssertionError("Java parse errors");}
   System.out.println("PASS Java parser: "+paths.length+" source files (syntax only)");
  }
 }
}
"""

CLIENT_FILES = (
    "display/AirborneContactStyle.java", "display/AirborneContactView.java", "display/AirborneDisplayRange.java",
    "display/AirborneHudControls.java",
    "display/AirbornePpiGeom.java", "display/AirborneScopeMarks.java",
    "display/AirbornePpiPainter.java", "display/SensorDisplayClientInteract.java",
    "display/SensorFeedCache.java", "display/AirborneContactCommands.java",
    "display/GuiPpiBlit.java",
    "hmd/HudRadarScope.java", "hmd/AirborneHmdHud.java", "screen/AirborneRadarScreen.java",
    "screen/HeadTrackRenderer.java",
)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[3])
    args = parser.parse_args()
    source = args.root / "src/main/java/com/yourname/radaraddon"
    with tempfile.TemporaryDirectory(prefix="airborne-ui-probe-") as tmp:
        output = compile_probe(Path(tmp), [
            source / "radar/AirborneTrackSlot.java",
            source / "radar/AirborneTrackQuality.java",
            source / "radar/AirborneRadarProfile.java",
            source / "radar/AirborneScanRaster.java",
            source / "radar/AirborneScanSchedule.java",
            source / "client/display/AirborneContactStyle.java",
            source / "client/display/AirborneDisplayRange.java",
            source / "client/display/AirborneHudControls.java",
            source / "radar/AirborneCaptureState.java",
        ], {"ContactDisplayProbe": BEHAVIOR, "ClientSyntaxProbe": PARSER})
        print(run(["java", "-cp", str(output), "ContactDisplayProbe"]).stdout.strip())
        print(run(["java", "-cp", str(output), "ClientSyntaxProbe",
                   *(str(source / "client" / item) for item in CLIENT_FILES)]).stdout.strip())


if __name__ == "__main__":
    main()
