"""Production rain controller/sound with deterministic sound-engine lifecycle fixtures."""
from pathlib import Path
import subprocess,tempfile,shutil
ROOT=Path(__file__).resolve().parents[2]
STUBS={
'net/minecraftforge/api/distmarker/Dist.java':'package net.minecraftforge.api.distmarker; public enum Dist {CLIENT}',
'net/minecraftforge/event/TickEvent.java':'package net.minecraftforge.event; public class TickEvent {public enum Phase{START,END} public static class ClientTickEvent{public Phase phase=Phase.END;}}',
'net/minecraftforge/eventbus/api/SubscribeEvent.java':'package net.minecraftforge.eventbus.api; public @interface SubscribeEvent {}',
'net/minecraftforge/fml/common/Mod.java':'package net.minecraftforge.fml.common; import net.minecraftforge.api.distmarker.Dist; public @interface Mod {public @interface EventBusSubscriber {String modid();Dist[] value();}}',
'net/minecraft/sounds/SoundEvents.java':'package net.minecraft.sounds; public class SoundEvents {public static final Object WEATHER_RAIN=new Object();}',
'net/minecraft/sounds/SoundSource.java':'package net.minecraft.sounds; public enum SoundSource {WEATHER}',
'net/minecraft/client/resources/sounds/SoundInstance.java':'package net.minecraft.client.resources.sounds; public interface SoundInstance {enum Attenuation{NONE} static Object createUnseededRandom(){return new Object();}}',
'net/minecraft/client/resources/sounds/AbstractTickableSoundInstance.java':'''package net.minecraft.client.resources.sounds; import net.minecraft.sounds.SoundSource; public abstract class AbstractTickableSoundInstance implements SoundInstance {protected boolean looping,relative;protected int delay;protected Attenuation attenuation;protected float volume,pitch;private boolean stopped;protected AbstractTickableSoundInstance(Object s,SoundSource c,Object r){}public boolean isStopped(){return stopped;}protected void stop(){stopped=true;}public boolean canStartSilent(){return false;}public float gain(){return volume;}public float pitch(){return pitch;}public abstract void tick();}''',
'net/minecraft/client/sounds/SoundManager.java':'''package net.minecraft.client.sounds; import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance; public final class SoundManager {public int plays;public boolean accepting=true;public final java.util.Set<AbstractTickableSoundInstance> active=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());public void play(AbstractTickableSoundInstance s){plays++;if(accepting)active.add(s);}public void stop(AbstractTickableSoundInstance s){active.remove(s);}public boolean isActive(AbstractTickableSoundInstance s){return active.contains(s);}public void tick(){for(var s:java.util.List.copyOf(active)){s.tick();if(s.isStopped())active.remove(s);}}}''',
'net/minecraft/client/Minecraft.java':'package net.minecraft.client; public class Minecraft {static final Minecraft INSTANCE=new Minecraft();public Object level=new Object();final net.minecraft.client.sounds.SoundManager manager=new net.minecraft.client.sounds.SoundManager();public static Minecraft getInstance(){return INSTANCE;}public net.minecraft.client.sounds.SoundManager getSoundManager(){return manager;}}',
'com/yourname/radaraddon/dhground/client/cloud/RegionalPrecipitationRenderer.java':'package com.yourname.radaraddon.dhground.client.cloud; public class RegionalPrecipitationRenderer {public static boolean enabled=true;public static float gain=.5f;public static boolean active(){return enabled;}public static float soundGain(){return enabled?gain:0;}}'
}
JAVA='''package com.yourname.radaraddon.weather.client;
import net.minecraft.client.Minecraft;import net.minecraftforge.event.TickEvent;import com.yourname.radaraddon.dhground.client.cloud.RegionalPrecipitationRenderer;
public class RainAudioProbe {
 static int checks;static void ok(boolean x,String why){checks++;if(!x)throw new AssertionError(why);}
 static void ticks(int n){var mc=Minecraft.getInstance();for(int i=0;i<n;i++){mc.getSoundManager().tick();RegionalRainAudio.tick(new TickEvent.ClientTickEvent());}}
 public static void main(String[] args){var mc=Minecraft.getInstance();var m=mc.getSoundManager();ticks(10000);ok(m.plays==1&&m.active.size()==1,"steady rain keeps one voice without restart");
  var voice=m.active.iterator().next();ok(voice.pitch()==1&&Math.abs(voice.gain()-.5)<.0001,"fixed pitch and stable gain");
  RegionalPrecipitationRenderer.gain=.15f;ticks(1);ok(voice.gain()>.15&&voice.gain()<.5,"drizzle gain fades without jumping");ticks(100);ok(m.plays==1,"intensity change does not restart voice");
  m.active.clear();ticks(25);ok(m.plays==2&&m.active.size()==1,"sound-engine reload repairs detached voice");
  m.active.clear();m.accepting=false;int start=m.plays;ticks(1000);ok(m.plays-start<=51,"unavailable output has bounded retry frequency");
  m.accepting=true;ticks(25);ok(m.active.size()==1,"output recovery resumes a single voice");
  start=m.plays;mc.level=new Object();ticks(1);ok(m.plays==start+1&&m.active.size()==1,"world change replaces old voice without overlap");
  RegionalPrecipitationRenderer.gain=0;ticks(100);ok(m.active.isEmpty(),"clear weather drains source");
  RegionalPrecipitationRenderer.gain=.5f;ticks(1);ok(m.active.size()==1,"next wet period starts sound");
  RegionalPrecipitationRenderer.enabled=false;ticks(1);ok(m.active.isEmpty(),"vanilla fallback stops regional sound");
  RegionalPrecipitationRenderer.enabled=true;ticks(1);mc.level=null;ticks(1);ok(m.active.isEmpty(),"logout releases source");
  System.out.println("PASS "+checks+" rain audio lifecycle checks; no audible quality claim");
 }
}'''
if __name__=='__main__':
 out=ROOT/'build/weather-tests';out.mkdir(parents=True,exist_ok=True)
 with tempfile.TemporaryDirectory(prefix='rain-audio-') as td:
  td=Path(td)
  for name,text in STUBS.items():
   p=td/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text,encoding='utf8')
  (td/'RainAudioProbe.java').write_text(JAVA,encoding='utf8')
  source=ROOT/'src/main/java/com/yourname/radaraddon/weather/client'
  r=subprocess.run([shutil.which('javac'),'--release','17','-d',str(td),str(source/'RegionalRainAudio.java'),str(source/'RegionalRainSound.java'),*[str(p) for p in td.rglob('*.java')]],capture_output=True,text=True);assert r.returncode==0,r.stderr
  r=subprocess.run([shutil.which('java'),'-cp',str(td),'com.yourname.radaraddon.weather.client.RainAudioProbe'],capture_output=True,text=True)
  (out/'rain-audio-test.txt').write_text(r.stdout+r.stderr,encoding='utf8');print(r.stdout+r.stderr,end='');assert r.returncode==0
