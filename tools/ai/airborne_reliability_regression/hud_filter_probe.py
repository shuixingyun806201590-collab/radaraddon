#!/usr/bin/env python3
"""Run production HUD render/click/pick bodies and classification/track classes; drawing/world are fixtures."""
from pathlib import Path
import tempfile
import hud_render_probe as hud
from contact_adapter_probe import java_block
from track_probe import compile_probe, run

CHECKS = r'''
 static int filterChecks;
 static void verify(boolean ok,String message){filterChecks++;if(!ok)throw new AssertionError(message);}
 static Set<Long> hits(){Set<Long> ids=new TreeSet<>();for(var h:HudRadarScope.lastLayout().hits)if(h.id().equals("TGT"))ids.add(h.shipId());return ids;}
 static HudRadarHit hit(String id){return HudRadarScope.lastLayout().hits.stream().filter(h->h.id().equals(id)).findFirst().orElseThrow();}
 static void press(HudRadarHit h){HudRadarScope.click(MC,POS,(h.x0()+h.x1())/2,(h.y0()+h.y1())/2,0);}
 static void filterTests()throws Exception{
  verify(com.yourname.radaraddon.sensor.RadarTargetClass.size(29.99,1,1)==1,"small boundary");
  verify(com.yourname.radaraddon.sensor.RadarTargetClass.size(1,30,1)==2,"medium boundary");
  verify(com.yourname.radaraddon.sensor.RadarTargetClass.size(1,1,79.99)==2,"medium upper bound");
  verify(com.yourname.radaraddon.sensor.RadarTargetClass.size(1,1,80)==3,"large boundary");
  verify(com.yourname.radaraddon.sensor.RadarTargetClass.size(Double.NaN,1,1)==0,"invalid size unknown");
  verify(com.yourname.radaraddon.sensor.RadarTargetClass.domain(70,2,63,63,false)==1,"six metre clearance is surface");
  verify(com.yourname.radaraddon.sensor.RadarTargetClass.domain(72,2,63,63,false)==2,"above clearance is air");
  verify(com.yourname.radaraddon.sensor.RadarTargetClass.domain(300,2,Integer.MIN_VALUE,63,false)==0,"missing terrain unknown");
  verify(com.yourname.radaraddon.sensor.RadarTargetClass.domain(300,2,Integer.MIN_VALUE,63,true)==2,"known ghost aircraft");
  var track=new com.yourname.radaraddon.radar.AirborneTrackFile();
  track.observe(1,0,100,0,0,0,0,10,false,false,1f,5,1,1,1,3);
  track.setRevisitTicks(30);track.observe(1,0,100,0,0,0,0,11,true,false,.3f,0,1,1,2,1);
  verify(track.get(1).targetDomain==1&&track.get(1).sizeClass==3,"jamming and revisit preserve observed class");
  track.observe(1,0,100,0,0,0,0,9,false,false,1f,5,1,1,2,2);
  verify(track.get(1).targetDomain==1,"old observation cannot change class");
  track.loseObservations();verify(track.get(1).sizeClass==3,"receiver loss retains class");
  track.observe(1,0,100,0,0,0,0,20,false,false,1f,5,1,1,2,2);
  verify(track.get(1).targetDomain==2&&track.get(1).sizeClass==2,"new accepted observation updates class");
  var copied=target(7,2).withClassification(1,3).withMemoryAge(4).withObservation(6,.6f,1);
  verify(copied.targetDomain==1&&copied.sizeClass==3,"client observation transforms retain class");
  for(int width:new int[]{120,220,400})for(int domain=0;domain<=2;domain++)for(int size=0;size<=3;size++){
   var f=reset(7);HudLayoutPrefs.DATA.radarW=width;HudLayoutPrefs.DATA.radarH=100;
   f.lockedShipIds.clear();Set<Long> expected=new TreeSet<>();
   for(int i=0;i<7;i++){
    int d=i<6?i/3+1:0,s=i<6?i%3+1:0;
    f.targets.set(i,target(7+i,2).withClassification(d,s));f.lockedShipIds.add(7L+i);
    if((domain==0||domain==d)&&(size==0||size==s))expected.add(7L+i);
   }
   HudLayoutPrefs.DATA.targetDomainFilter=domain;HudLayoutPrefs.DATA.targetSizeFilter=size;
   Record.clear();drawScope(f,true,true,false);
   verify(hits().equals(expected),"scope intersection "+width+" "+domain+" "+size+" "+hits()+" expected "+expected);
   var a=hit("FILTER_DOMAIN");var b=hit("FILTER_SIZE");var layout=HudRadarScope.lastLayout();
   verify(a.x0()>=layout.x&&a.x1()<=b.x0()&&b.x1()<=layout.x+layout.w&&b.y1()<layout.gy-8,"filter buttons fit smallest panel");
   verify(layout.gy+layout.gh<=layout.y+layout.h-34,"plot stays above bottom controls");
   Record.clear();AirborneHmdHud.render(new GuiGraphics(),MC,POS,0,0,0,true,-100,-100);
   long boxes=Record.calls.stream().filter(x->x.get("layer").equals("drawTargets")&&x.get("type").equals("tdbox")).count();
   verify(boxes==expected.size(),"world boxes match filter, including hidden primary "+domain+" "+size+" got "+boxes);
   long picked=AirborneHmdHud.pickTdBox(MC,f,false);
   verify(picked==0||expected.contains(picked),"F target must be visible");
  }
  var f=reset(2);f.targets.set(0,target(7,2).withClassification(1,3));f.targets.set(1,target(8,2).withClassification(2,3));
  drawScope(f,true,true,false);var stale=HudRadarScope.lastLayout().hits.stream().filter(h->h.id().equals("TGT")&&h.shipId()==8).findFirst().orElseThrow();
  Record.clear();press(hit("FILTER_DOMAIN"));press(hit("FILTER_SIZE"));
  verify(HudTargetFilter.domain()==1&&HudTargetFilter.size()==3,"one click each selects ground large");
  press(stale);verify(Record.commands.isEmpty(),"stale hidden hit sends no network selection");
  drawScope(f,true,true,false);verify(hits().equals(Set.of(7L)),"ground large example");
  HudTargetFilter.reset();verify(!HudTargetFilter.active(),"reset restores all");
  HudLayoutPrefs.DATA.targetDomainFilter=99;HudLayoutPrefs.DATA.targetSizeFilter=-1;
  verify(!HudTargetFilter.active(),"invalid stored preferences default to all");
  System.out.println("PASS HUD filter: "+filterChecks+" production rule/track/render/click/pick checks");
 }
'''

def main():
    hud.HMD_METHODS.add('pickTdBox')
    with tempfile.TemporaryDirectory(prefix='radar-hud-filter-') as td:
        work=Path(td)
        paths,_,_=hud.build_sources(hud.ROOT,work)
        harness=hud.HARNESS
        old=java_block(harness,'public static void main(String[] args)throws Exception')
        harness=harness.replace(old,'public static void main(String[] args)throws Exception {filterTests();}')
        harness=harness.replace(' public static void main(',CHECKS+'\n public static void main(')
        harness=harness.replace('__LANG_SETUP__','').replace('System.currentTimeMillis()','probe.Clock.millis()')
        out=compile_probe(work,paths,{'HudRenderProbe':harness})
        print(run(['java','-cp',str(out),'com.yourname.radaraddon.client.hmd.HudRenderProbe']).stdout.strip())
        print('NOT_RUN Forge, actual fonts/GL, scaled game HUD and multiplayer; world/font/packet boundaries are fixtures.')

if __name__=='__main__':main()

