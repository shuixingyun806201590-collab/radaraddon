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
import com.yourname.radaraddon.radar.AirborneTrackQuality;
import com.yourname.radaraddon.radar.AirborneRadarProfile;
import com.yourname.radaraddon.radar.AirborneScanRaster;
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
  check(motion(2,59,350)>0 && motion(2,59,350)<.01,"last coast interval has no overshoot");
  for(int age=0;age<=160;age++){
   double server=AirborneTrackQuality.coastSeconds(age);
   double display=server+motion(0,age,350);
   near(display,AirborneTrackQuality.coastSeconds(age+7.0),"server/client interpolation continuity age "+age);
   check(display>=server && display<=2.0+1e-9,"estimated track remains within finite coast path");
  }
  check(alpha(1,10,0,0)>alpha(1,10,0,460),"weak/jam track flashes");
  check(alpha(1,10,0,460)>0,"blink trough retains a readable cue");
  check(alpha(3,100,0,0)>alpha(3,130,0,0),"frozen track fades");
  check(alpha(3,130,0,0)>alpha(3,159,0,0),"fade keeps decreasing");
  near(alpha(3,160,0,0),0,"memory expires");
  near(alpha(0,0,8000,0),0,"stale network frame expires");
  check(AirborneContactStyle.label(1,.7f,false).equals("WEAK"),"weak label");
  check(AirborneContactStyle.label(2,.7f,true).equals("JAM COAST"),"jam coast label");
  check(AirborneContactStyle.label(3,1,false).equals("LOST"),"lost label");
  check(!AirborneContactStyle.selectable(3,1,80,160),"frozen point cannot masquerade as a fresh lock selection");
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
    "display/AirborneContactStyle.java", "display/AirborneContactView.java",
    "display/AirbornePpiGeom.java", "display/AirborneScopeMarks.java",
    "display/AirbornePpiPainter.java", "display/SensorDisplayClientInteract.java",
    "display/SensorFeedCache.java", "display/AirborneContactCommands.java",
    "display/GuiPpiBlit.java",
    "hmd/HudRadarScope.java", "hmd/AirborneHmdHud.java", "screen/AirborneRadarScreen.java",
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
            source / "client/display/AirborneContactStyle.java",
        ], {"ContactDisplayProbe": BEHAVIOR, "ClientSyntaxProbe": PARSER})
        print(run(["java", "-cp", str(output), "ContactDisplayProbe"]).stdout.strip())
        print(run(["java", "-cp", str(output), "ClientSyntaxProbe",
                   *(str(source / "client" / item) for item in CLIENT_FILES)]).stdout.strip())


if __name__ == "__main__":
    main()
