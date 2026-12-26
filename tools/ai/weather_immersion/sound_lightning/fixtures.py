"""Explicit project/Forge boundary doubles; behavior mode also controls the client and audio device.

The separate API compilation uses real Minecraft client classes, not these client/device doubles.
SoundInstance/SimpleSoundInstance/AbstractTickableSoundInstance, ResourceLocation, Vec3 and JOML stay
real in executable checks. SoundEvent/Events registration is an explicit controlled boundary.
"""
from pathlib import Path


def write(root, api=False):
    access_type = 'net.minecraft.world.level.Level' if api else 'Object'
    sources = {
        'net/minecraftforge/api/distmarker/Dist.java': 'package net.minecraftforge.api.distmarker;public enum Dist {CLIENT,DEDICATED_SERVER}',
        'net/minecraftforge/eventbus/api/SubscribeEvent.java': 'package net.minecraftforge.eventbus.api;public @interface SubscribeEvent {}',
        'net/minecraftforge/fml/common/Mod.java': 'package net.minecraftforge.fml.common;public @interface Mod {public @interface EventBusSubscriber {String modid();net.minecraftforge.api.distmarker.Dist[] value();enum Bus {FORGE,MOD} Bus bus() default Bus.FORGE;}}',
        'net/minecraftforge/client/event/sound/SoundEngineLoadEvent.java': 'package net.minecraftforge.client.event.sound; public final class SoundEngineLoadEvent {}',
        'net/minecraftforge/client/event/ClientPlayerNetworkEvent.java': 'package net.minecraftforge.client.event; public class ClientPlayerNetworkEvent {public static class LoggingOut {}}',
        'com/yourname/radaraddon/weather/client/WeatherAtmosphere.java': '''package com.yourname.radaraddon.weather.client;
public final class WeatherAtmosphere {
 public static float rain=.2f,storm,shelter;
 public static float rain(){return rain;}public static float storm(){return storm;}public static float shelter(){return shelter;}
}''',
        'net/minecraftforge/event/TickEvent.java': 'package net.minecraftforge.event;public class TickEvent {public enum Phase{START,END}public static class ClientTickEvent {public final Phase phase;public ClientTickEvent(Phase p){phase=p;}}}',
        'com/yourname/radaraddon/weather/RegionalWeatherAccess.java': f'package com.yourname.radaraddon.weather;public final class RegionalWeatherAccess {{public static boolean enabled=true;public static boolean enabled({access_type} l){{return enabled&&l!=null;}}}}',
        'com/yourname/radaraddon/weather/client/WeatherClientState.java': 'package com.yourname.radaraddon.weather.client;public final class WeatherClientState {public static boolean enabled=true;public static boolean ready(){return enabled;}}',
        'com/yourname/radaraddon/dhground/client/cloud/CumulusRenderer.java': 'package com.yourname.radaraddon.dhground.client.cloud;public final class CumulusRenderer {public static boolean enabled=true;public static boolean active(){return enabled;}}',
        'com/yourname/radaraddon/dhground/client/cloud/RegionalPrecipitationRenderer.java': '''package com.yourname.radaraddon.dhground.client.cloud;
import com.yourname.radaraddon.weather.client.RainAudioSample;
import com.yourname.radaraddon.weather.PrecipitationLayout;
public final class RegionalPrecipitationRenderer {
 public static boolean enabled=true,available=true,above,submerged;public static int queries;public static float gain=.7f;
 public static boolean active(){return enabled;}public static boolean submerged(){return submerged;}public static float soundGain(){return gain;}
 public static boolean sampleRainSound(int slot,double x,double y,double z,RainAudioSample out){
  queries++;out.valid=available;out.amount=1;out.above=above;
  int cx=Math.floorDiv((int)Math.floor(x),4),cz=Math.floorDiv((int)Math.floor(z),4);
  int dx=Math.floorMod(slot%16-cx+8,16)-8,dz=Math.floorMod(slot/16-cz+8,16)-8;
  out.x=(cx+dx)*4+.5;out.y=above?y+3:y-1;out.z=(cz+dz)*4+.5;return out.valid;
 }
}''',
        'com/yourname/radaraddon/dhground/client/cloud/CloudPrefixVolume.java': '''package com.yourname.radaraddon.dhground.client.cloud;
public final class CloudPrefixVolume {public static boolean available;public static int requests;
 public static boolean supported(){return available;}public static void request(double d){requests++;}static void bind(CloudProgram p){} }''',
        'com/yourname/radaraddon/dhground/client/cloud/CloudProgram.java': '''package com.yourname.radaraddon.dhground.client.cloud;
class CloudProgram {CloudProgram(String a,String b) throws java.io.IOException{}void integer(String n,int v){}void scalar(String n,float v){}void pair(String n,float a,float b){}void quartet(String n,float a,float b,float c,float d){}void matrix(String n,org.joml.Matrix4f m){}void close(){} }''',
        'com/yourname/radaraddon/dhground/client/DhGroundComposite.java': 'package com.yourname.radaraddon.dhground.client;public final class DhGroundComposite {public static final int LIGHTNING=1;public static void gpuBegin(int a){}public static void gpuEnd(int a){}}',
    }
    if api:
        sources['net/minecraftforge/client/event/RenderLevelStageEvent.java'] = '''package net.minecraftforge.client.event;
public class RenderLevelStageEvent {public net.minecraft.client.Camera getCamera(){return null;}public org.joml.Matrix4f getProjectionMatrix(){return null;}public com.mojang.blaze3d.vertex.PoseStack getPoseStack(){return null;}public float getPartialTick(){return 0;}}'''
    else:
        sources.update({
            'net/minecraft/sounds/SoundEvent.java': '''package net.minecraft.sounds;
public final class SoundEvent {private final net.minecraft.resources.ResourceLocation location;private SoundEvent(net.minecraft.resources.ResourceLocation id){location=id;}public net.minecraft.resources.ResourceLocation getLocation(){return location;}public static SoundEvent createVariableRangeEvent(net.minecraft.resources.ResourceLocation id){return new SoundEvent(id);}}''',
            'net/minecraft/sounds/SoundEvents.java': '''package net.minecraft.sounds;
public final class SoundEvents {public static final SoundEvent WEATHER_RAIN=make("weather.rain"),WEATHER_RAIN_ABOVE=make("weather.rain.above"),LIGHTNING_BOLT_THUNDER=make("entity.lightning_bolt.thunder");private static SoundEvent make(String n){return SoundEvent.createVariableRangeEvent(new net.minecraft.resources.ResourceLocation("minecraft",n));}}''',
            'net/minecraft/client/Minecraft.java': '''package net.minecraft.client;
public final class Minecraft {private static final Minecraft INSTANCE=new Minecraft();public net.minecraft.client.multiplayer.ClientLevel level;
 public final Options options=new Options();
 public static final class Options {
  public float master=1,weather=1;
  public float getSoundSourceVolume(net.minecraft.sounds.SoundSource source){
   return source==net.minecraft.sounds.SoundSource.MASTER?master:weather;
  }
 }
 public final net.minecraft.client.renderer.GameRenderer gameRenderer=new net.minecraft.client.renderer.GameRenderer();
 private final net.minecraft.client.sounds.SoundManager sounds=new net.minecraft.client.sounds.SoundManager();
 private final com.mojang.blaze3d.pipeline.RenderTarget target=new com.mojang.blaze3d.pipeline.RenderTarget();
 public static Minecraft getInstance(){return INSTANCE;}public net.minecraft.client.sounds.SoundManager getSoundManager(){return sounds;}
 public com.mojang.blaze3d.pipeline.RenderTarget getMainRenderTarget(){return target;}}
''',
            'net/minecraft/client/multiplayer/ClientLevel.java': '''package net.minecraft.client.multiplayer;
public final class ClientLevel {public long time;public int flash,writes;public long getGameTime(){return time;}public int getSkyFlashTime(){return flash;}public void setSkyFlashTime(int n){flash=n;writes++;}}
''',
            'net/minecraft/client/Camera.java': 'package net.minecraft.client;public final class Camera {public net.minecraft.world.phys.Vec3 position=new net.minecraft.world.phys.Vec3(0,64,0);public net.minecraft.world.phys.Vec3 getPosition(){return position;}}',
            'net/minecraft/client/renderer/GameRenderer.java': 'package net.minecraft.client.renderer;public final class GameRenderer {private final net.minecraft.client.Camera camera=new net.minecraft.client.Camera();public net.minecraft.client.Camera getMainCamera(){return camera;}}',
            'com/mojang/blaze3d/pipeline/RenderTarget.java': 'package com.mojang.blaze3d.pipeline;public final class RenderTarget {public int width=512,height=256;}',
            'net/minecraftforge/client/event/RenderLevelStageEvent.java': '''package net.minecraftforge.client.event;
public final class RenderLevelStageEvent {public final org.joml.Matrix4f projection=new org.joml.Matrix4f().perspective((float)Math.toRadians(60),2,.05f,256);private final com.mojang.blaze3d.vertex.PoseStack pose=new com.mojang.blaze3d.vertex.PoseStack();
public net.minecraft.client.Camera getCamera(){return net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera();}public org.joml.Matrix4f getProjectionMatrix(){return projection;}public com.mojang.blaze3d.vertex.PoseStack getPoseStack(){return pose;}public float getPartialTick(){return .5f;}}''',
            'net/minecraft/client/sounds/SoundManager.java': '''package net.minecraft.client.sounds;
import java.util.*;import net.minecraft.client.resources.sounds.SoundInstance;
public final class SoundManager {
 public static final net.minecraft.resources.ResourceLocation INTENTIONALLY_EMPTY_SOUND_LOCATION=new net.minecraft.resources.ResourceLocation("fixture","empty");
 public WeighedSoundEvents getSoundEvent(net.minecraft.resources.ResourceLocation id){
  var event=new WeighedSoundEvents(id,null);
  event.addSound(new net.minecraft.client.resources.sounds.Sound(id.toString(),r->1,r->1,1,net.minecraft.client.resources.sounds.Sound.Type.FILE,false,false,16));return event;
 }
 public final List<SoundInstance> played=new ArrayList<>();public final List<Long> playTicks=new ArrayList<>();
 public final IdentityHashMap<SoundInstance,Long> active=new IdentityHashMap<>();public long now;public int duration=24,peak,interrupted;public boolean detached;
 public void at(long t){now=t;active.entrySet().removeIf(e->{
 if(e.getKey() instanceof net.minecraft.client.resources.sounds.TickableSoundInstance loop){
  loop.tick();return loop.isStopped();
 }
 return !e.getKey().isLooping()&&now-e.getValue()>=duration;
 });}
 public void play(SoundInstance s){s.resolve(this);played.add(s);playTicks.add(now);if(!detached)active.put(s,now);peak=Math.max(peak,active.size());}
 public void stop(SoundInstance s){if(active.remove(s)!=null)interrupted++;}
 public void stop(net.minecraft.resources.ResourceLocation id,net.minecraft.sounds.SoundSource category){
  active.keySet().removeIf(s->s.getSource()==category&&s.getLocation().equals(id));
 }
 public boolean isActive(SoundInstance s){return active.containsKey(s);}
 public void reset(){active.clear();played.clear();playTicks.clear();duration=24;peak=interrupted=0;detached=false;now=0;}
}
''',
        })
    files = []
    for relative, text in sources.items():
        path = Path(root) / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text + '\n')
        files.append(path)
    return files
