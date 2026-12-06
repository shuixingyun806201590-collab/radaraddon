package com.yourname.radaraddon.vs2;
import java.nio.file.*;
import jdk.jfr.*;
import jdk.jfr.consumer.*;
public class VsAheadTickSampleCheck {
 public static void main(String[] args)throws Exception {
  if(VsAheadTickSample.enabled() || VsAheadTickSample.start("none",1,0)!=null)throw new AssertionError("enabled without recording");
  Path out=Files.createTempFile("vsahead-event-",".jfr");
  try(var recording=new Recording()) {
   recording.enable("radaraddon.VsAheadTick");recording.start();
   var event=VsAheadTickSample.start("minecraft:overworld",742011,128);
   if(event==null)throw new AssertionError("missing recording event");
   event.giveMs=22.5;event.askMs=3.5;event.pendingAfter=5;event.workerSections=12;event.inlineSections=0;
   Thread.sleep(30);event.end();event.commit();recording.stop();recording.dump(out);
  }
  try(var events=new RecordingFile(out)) {
   boolean found=false;
   while(events.hasMoreEvents()) {var e=events.readEvent();if(!e.getEventType().getName().equals("radaraddon.VsAheadTick"))continue;
    if(e.getLong("gameTick")!=742011 || e.getDouble("giveMs")!=22.5 || e.getInt("pendingAfter")!=5 || e.getLong("workerSections")!=12)throw new AssertionError("wrong fields");
    found=true;
   }
   if(!found)throw new AssertionError("threshold lost event");
  } finally {Files.deleteIfExists(out);}
  if(VsAheadTickSample.enabled())throw new AssertionError("enabled after recording");
  System.out.println("PASS JFR disabled/recording/fields/threshold/stop");
 }
}
