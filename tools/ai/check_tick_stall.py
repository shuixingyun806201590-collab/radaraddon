"""Isolated server lifecycle test with real JVM thread sampling and minimal event stubs."""
from pathlib import Path
import tempfile,subprocess
p=Path(__file__).resolve().parents[2]/'src/main/java/com/yourname/radaraddon/debug/ServerTickStallProbe.java'
s='\n'.join(line for line in p.read_text(encoding='utf8').splitlines() if not line.startswith(('package ','import net.', 'import com.')))
s+="""
class Mod { @interface EventBusSubscriber {String modid();} }
enum EventPriority { HIGHEST, LOWEST }
@interface SubscribeEvent {EventPriority priority() default EventPriority.LOWEST;}
class ServerStoppedEvent {}
class TickEvent {
 enum Phase { START, END }
 static class ServerTickEvent {
  Phase phase=Phase.START;
  ServerTickEvent getServer(){return this;}
  boolean isSameThread(){return true;}
 }
}
class RadarAddonMod {
 static final String MOD_ID="test";
 static final RadarAddonMod LOGGER=new RadarAddonMod();
 static volatile int reports;
 static volatile String last="";
 void warn(String f,Object... args){last=args[args.length-1].toString();reports++;}
}
class Test {
 public static void main(String[] args)throws Exception {
  Thread.currentThread().setName("Server thread");
  Thread physics=new Thread(()->{try{Thread.sleep(9000);}catch(InterruptedException done){}},"Physics thread");
  physics.setDaemon(true);physics.start();
  for(int i=0;i<2;i++){
   var event=new TickEvent.ServerTickEvent();
   ServerTickStallProbe.begin(event);
   event.phase=TickEvent.Phase.END;ServerTickStallProbe.end(event);
   Thread.sleep(400);
   if(RadarAddonMod.reports!=i)throw new AssertionError("idle");
   event.phase=TickEvent.Phase.START;ServerTickStallProbe.begin(event);
   Thread.sleep(700);
   event.phase=TickEvent.Phase.END;ServerTickStallProbe.end(event);
   ServerTickStallProbe.stop(new ServerStoppedEvent());
   if(RadarAddonMod.reports!=i+1||!RadarAddonMod.last.contains("Server thread")||!RadarAddonMod.last.contains("Physics thread"))
    throw new AssertionError(RadarAddonMod.last);
  }
  System.out.println("PASS idle / stall / paired thread stacks / restart");
 }
}
"""
with tempfile.TemporaryDirectory() as t:
 f=Path(t)/p.name
 f.write_text(s,encoding='utf8')
 subprocess.run(['javac','-encoding','utf8',str(f)],check=True)
 subprocess.run(['java','-cp',t,'Test'],check=True)
