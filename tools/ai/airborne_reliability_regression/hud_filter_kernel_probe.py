#!/usr/bin/env python3
"""Verify classification is produced by the real RF kernel, including missing terrain and integration copies."""
from pathlib import Path
import tempfile
from unified_kernel_probe import compile_suite
from kernel_probe import run

HARNESS=r'''
import com.yourname.radaraddon.sensor.*;
public class HudFilterKernelProbe {
 public static void main(String[] args){
  int checks=0;
  for(int domain=1;domain<=2;domain++)for(int size=1;size<=3;size++){
   var q=UnifiedKernelProbe.q();q.oy=200;q.halfAzDeg=80;q.halfElDeg=80;q.elBelowDeg=80;
   double width=size==1?10:size==2?40:90,y=domain==1?70:200;
   var body=new SensorBody(42,200,y,0,0,0,0,width,4,width,q.worldTick,
     SensorAabbFaces.box(width,4,width),true,false,false,null);
   var snapshot=UnifiedKernelProbe.snap(q,new SensorBody[]{body},new SensorJamSource[0],UnifiedKernelProbe.ridge(0,0,63),EmClimateSlice.EMPTY);
   var frame=RadarKernel.query(snapshot,q);var span=frame.spanOf(42);
   if(span==null)throw new AssertionError("missing real echo "+domain+" "+size);
   if(span.targetDomain!=domain)throw new AssertionError("kernel domain "+domain+" got "+span.targetDomain);
   if(RadarTargetClass.size(span.dx,span.dy,span.dz)!=size)throw new AssertionError("kernel size");
   if(span.integrated(.9f,true).targetDomain!=domain)throw new AssertionError("integrated span dropped class");
   checks+=4;
   var unknown=RadarKernel.query(UnifiedKernelProbe.snap(q,new SensorBody[]{body},new SensorJamSource[0],SensorHeightGrid.empty(63),EmClimateSlice.EMPTY),q).spanOf(42);
   if(unknown==null||unknown.targetDomain!=0)throw new AssertionError("unknown terrain guessed as air or ground");
   checks++;
  }
  System.out.println("PASS RF classification: "+checks+" production kernel checks");
 }
}
'''
def main():
    root=Path(__file__).resolve().parents[3]
    with tempfile.TemporaryDirectory(prefix='hud-filter-kernel-') as td:
        work=Path(td);out=compile_suite(root,work/'kernel')
        main=work/'HudFilterKernelProbe.java';main.write_text(HARNESS,encoding='utf-8')
        run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-encoding','UTF-8','-cp',str(out),'-d',str(out),str(main)])
        print(run(['java','-cp',str(out),'HudFilterKernelProbe']).stdout.strip())
        print('NOT_RUN live terrain/Forge; actual kernel uses explicit immutable terrain/body snapshots.')
if __name__=='__main__':main()
