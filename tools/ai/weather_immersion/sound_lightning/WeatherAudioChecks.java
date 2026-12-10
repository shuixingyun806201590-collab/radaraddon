package com.yourname.radaraddon.dhground.client.cloud;

import com.yourname.radaraddon.weather.*;
import com.yourname.radaraddon.weather.client.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;

/** Calls actual event subscribers, source scheduler, weather field and visual prepare entry. */
public final class WeatherAudioChecks {
    private static final TickEvent.ClientTickEvent END=new TickEvent.ClientTickEvent(TickEvent.Phase.END);
    private static final Minecraft MC=Minecraft.getInstance();
    private static int checks;
    private static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
    private static void reset(){
        MC.level=null;RegionalRainAudio.tick(END);StormThunderAudio.tick(END);StormWeatherVisual.release();
        MC.getSoundManager().reset();MC.level=new ClientLevel();
        MC.gameRenderer.getMainCamera().position=new Vec3(0,64,0);
        RegionalPrecipitationRenderer.enabled=RegionalPrecipitationRenderer.available=true;
        RegionalPrecipitationRenderer.above=false;RegionalPrecipitationRenderer.queries=0;
        CumulusRenderer.enabled=WeatherClientState.enabled=RegionalWeatherAccess.enabled=true;
    }
    private static void rainTick(long tick){MC.level.time=tick;MC.getSoundManager().at(tick);RegionalRainAudio.tick(END);}
    private static void thunderTick(long tick){MC.level.time=tick;MC.getSoundManager().at(tick);StormThunderAudio.tick(END);}
    private static StormFlash flash(long born,int id,int seed){
        var f=new StormFlash();f.born=born;f.cellX=id;f.cellZ=-id;f.seed=seed;
        f.x=100;f.y=400;f.z=-340;f.span=300;return f;
    }
    private static SoundInstance unrelated(){return new SimpleSoundInstance(SoundEvents.LIGHTNING_BOLT_THUNDER,SoundSource.WEATHER,1,1,SoundInstance.createUnseededRandom(),4,5,6);}
    private static void rain(){
        reset();var sounds=MC.getSoundManager();
        for(int t=0;t<200;t++)rainTick(t);
        ok(sounds.played.size()>=40,"continuous rain must schedule overlapping one-shots before the previous sample ends");
        ok(sounds.peak>1&&sounds.peak<=16,"rain overlap and bounded voice count");
        ok(sounds.interrupted==0,"continuous rain never cuts a playing sample");
        java.util.Set<String> points=new java.util.HashSet<>();
        for(var s:sounds.played){
            ok(!s.isLooping(),"vanilla rain clips must not be forced to loop");
            ok(s.getLocation().equals(SoundEvents.WEATHER_RAIN.getLocation()),"outdoor vanilla sound event");
            ok(s.getSource()==SoundSource.WEATHER&&s.getPitch()==1&&Math.abs(s.getVolume()-.2f)<1e-6,"vanilla outdoor source, gain and pitch");
            ok(!s.isRelative()&&s.getAttenuation()==SoundInstance.Attenuation.LINEAR,"rain belongs to its surface position");
            points.add(s.getX()+":"+s.getZ());
        }
        ok(points.size()>4,"rain sound positions vary");
        for(int i=1;i<sounds.playTicks.size();i++)ok(sounds.playTicks.get(i)-sounds.playTicks.get(i-1)<=4,"no wait for clip completion or restart gap");
        int played=sounds.played.size(),queries=RegionalPrecipitationRenderer.queries;
        for(int i=0;i<100;i++)RegionalRainAudio.tick(END);
        ok(sounds.played.size()==played&&RegionalPrecipitationRenderer.queries==queries,"paused/same game tick cannot schedule again");
        ok(queries<=200*4,"bounded cache lookups, no additional world sampling");
        RegionalPrecipitationRenderer.above=true;
        for(int t=200;t<240;t++)rainTick(t);
        var roof=sounds.played.get(sounds.played.size()-1);
        ok(roof.getLocation().equals(SoundEvents.WEATHER_RAIN_ABOVE.getLocation())&&roof.getPitch()==.5f&&Math.abs(roof.getVolume()-.1f)<1e-6,"vanilla sheltered sample and pitch");
        RegionalPrecipitationRenderer.available=false;played=sounds.played.size();queries=RegionalPrecipitationRenderer.queries;
        for(int t=240;t<280;t++)rainTick(t);
        ok(sounds.played.size()==played&&sounds.active.isEmpty(),"dry/snow/unknown surface boundary stops new layers and tails finish");
        ok(RegionalPrecipitationRenderer.queries-queries==160,"invalid surface cache probing stays at four per tick");
        RegionalPrecipitationRenderer.available=true;
        for(int t=280;t<320;t++)rainTick(t);
        played=sounds.played.size();sounds.active.clear(); // Real device/resource reload discards voices.
        for(int t=320;t<345;t++)rainTick(t);
        ok(sounds.played.size()>played&&!sounds.active.isEmpty(),"device detach recovers with fresh bounded one-shots");
        RegionalPrecipitationRenderer.enabled=false;rainTick(346);
        ok(sounds.active.isEmpty(),"disable retires owned rain voices");
        reset();sounds=MC.getSoundManager();sounds.duration=100000;
        for(int t=0;t<120;t++)rainTick(t);
        ok(sounds.played.size()==16&&sounds.peak==16&&sounds.interrupted==0,"saturated rain drops new layers without truncating playing voices");
        var other=unrelated();sounds.play(other);MC.level=new ClientLevel();rainTick(121);
        ok(sounds.active.size()==1&&sounds.isActive(other),"world switch stops only weather-owned sources");
        reset();sounds=MC.getSoundManager();sounds.detached=true;
        for(int t=0;t<80;t++)rainTick(t);
        int attempts=sounds.played.size();ok(attempts>16&&sounds.active.isEmpty(),"failed starts retry after finite startup grace");
        sounds.detached=false;for(int t=80;t<105;t++)rainTick(t);
        ok(!sounds.active.isEmpty()&&sounds.peak<=16,"sound device return resumes without leaked loops");
        System.out.println("PASS rain assertions="+checks+" overlap, vanilla variants, randomized position, bounded recovery and lifecycle");
    }
    private static void thunder(){
        reset();var sounds=MC.getSoundManager();var f=flash(100,1,0);
        StormThunderAudio.offer(f,340,100);
        for(int t=100;t<120;t++)thunderTick(t);
        ok(sounds.played.isEmpty(),"thunder waits for sound travel time");thunderTick(120);
        ok(sounds.played.size()==1,"one delayed thunder event");var s=sounds.played.get(0);
        ok(Math.abs(s.getPitch()-.8f)<1e-6,"thunder uses vanilla event-specific pitch instead of a fixed pitch");
        ok(s.getLocation().equals(SoundEvents.LIGHTNING_BOLT_THUNDER.getLocation())&&s.getSource()==SoundSource.WEATHER,"vanilla thunder asset and category");
        ok(!s.isRelative()&&s.getX()==f.x&&s.getZ()==f.z&&Math.abs(s.getY()-(f.y-f.span*.4))<1e-5,"thunder retains its actual world-space direction");
        ok(!s.isLooping()&&s.getAttenuation()==SoundInstance.Attenuation.NONE&&s.getVolume()>0&&s.getVolume()<.7f,"finite one-shot with regional attenuation");
        for(int i=0;i<100;i++)StormThunderAudio.offer(f,340,120);
        thunderTick(121);ok(sounds.played.size()==1,"the same visible flash cannot replay thunder");
        var high=flash(122,2,65535);StormThunderAudio.offer(high,0,122);thunderTick(122);
        ok(sounds.played.get(1).getPitch()==1,"deterministic vanilla pitch upper bound");
        var old=flash(1,3,8);StormThunderAudio.offer(old,340,1000);thunderTick(1000);
        ok(sounds.played.size()==2,"late join does not replay expired thunder");
        reset();sounds=MC.getSoundManager();sounds.duration=100000;
        for(int i=0;i<20;i++)StormThunderAudio.offer(flash(100,i,1000*i),0,100);
        thunderTick(100);ok(sounds.played.size()==8&&sounds.peak==8,"eight pending and eight playing slots bound thunder");
        for(int i=0;i<20;i++)StormThunderAudio.offer(flash(101,100+i,i),0,101);
        thunderTick(101);ok(sounds.played.size()==8&&sounds.interrupted==0,"saturated thunder never cuts off existing rumbles");
        var other=unrelated();sounds.play(other);MC.level=new ClientLevel();thunderTick(102);
        ok(sounds.active.size()==1&&sounds.isActive(other),"thunder world cleanup preserves unrelated sound");
        var pending=flash(110,300,7);StormThunderAudio.offer(pending,3400,110);
        CumulusRenderer.enabled=false;thunderTick(111);CumulusRenderer.enabled=true;thunderTick(400);
        ok(sounds.played.size()==9,"disabled weather cannot release stale queued thunder later");
        StormThunderAudio.offer(flash(401,301,7),Double.NaN,401);thunderTick(401);
        StormThunderAudio.offer(flash(402,302,7),-1,402);thunderTick(402);
        ok(sounds.played.size()==9,"invalid range cannot queue non-finite audio");
        System.out.println("PASS thunder assertions="+checks+" birth delay, dedupe, direction, vanilla pitch, bounds and lifecycle");
    }
    private static StormFlash[] slots(){var a=new StormFlash[4];for(int i=0;i<a.length;i++)a[i]=new StormFlash();return a;}
    private static void field(boolean dump){
        var a=slots();var b=slots();var weather=new WeatherSample();var other=new WeatherSample();int low=0,high=0;boolean printed=false;
        for(long t=1000;t<5000;t++){
            int n=StormFlashField.fill(t,-494802,-247838,a,weather);
            int m=StormFlashField.fill(t,-494802,-247838,b,other);
            if(!dump)ok(n==m&&n<=4,"deterministic bounded visible field");
            for(int i=0;i<n;i++){
                var e=a[i];RegionalWeatherField.sample(e.born,0,e.x,e.z,weather);
                boolean expectedLow=((e.seed>>>8)&3)!=0;
                if(!dump){
                    ok(e.x==b[i].x&&e.y==b[i].y&&e.z==b[i].z&&e.born==b[i].born,"late clients share event identity and geometry");
                    if(expectedLow){low++;ok(e.y-e.span<weather.cloudBase-100,"cloud-base fork emerges below the opaque cloud deck");}
                    else high++;
                    ok(e.intensity(e.born+20,0)==0&&e.intensity(e.born-1,0)==0,"flash lifetime cannot revive");
                }
                if(dump&&!printed&&expectedLow&&e.intensity(t,.5)>.28){
                    System.out.printf(java.util.Locale.ROOT,"{\"tick\":%d,\"born\":%d,\"cellX\":%d,\"cellZ\":%d,\"seed\":%d,\"x\":%.9f,\"y\":%.9f,\"z\":%.9f,\"span\":%.9f,\"base\":%.9f,\"intensity\":%.9f}%n",t,e.born,e.cellX,e.cellZ,e.seed,e.x,e.y,e.z,(double)e.span,weather.cloudBase,(double)e.intensity(t,.5));printed=true;return;
                }
            }
        }
        if(dump)throw new AssertionError("no shared storm event for GPU fixture");
        ok(low>0&&high>0,"both cloud-base and intracloud variants remain");
        for(long t:new long[]{Long.MIN_VALUE+1,Long.MAX_VALUE-1,-1,0,239,240})ok(StormFlashField.fill(t,29999900,-29999900,a,weather)<=4,"time and coordinate boundaries");
        System.out.println("PASS field assertions="+checks+" lowSamples="+low+" intracloudSamples="+high);
    }
    private static void visual(){
        reset();var a=slots();var sample=new WeatherSample();long selected=-1;StormFlash pick=null;
        for(long t=1000;t<5000&&pick==null;t++){
            int n=StormFlashField.fill(t,-494802,-247838,a,sample);
            for(int i=0;i<n;i++)if(a[i].intensity(t,.5)>.28){pick=a[i];selected=t;break;}
        }
        ok(pick!=null,"actual field provides a strong visual event");
        MC.gameRenderer.getMainCamera().position=new Vec3(pick.x,64,pick.z+1500);MC.level.time=selected;
        var event=new net.minecraftforge.client.event.RenderLevelStageEvent();StormWeatherVisual.prepare(event);
        ok(MC.level.flash==2&&MC.level.writes==1,"regional lightning drives vanilla's short sky/lightmap flash");
        int writes=MC.level.writes;
        for(int i=0;i<200;i++)StormWeatherVisual.prepare(event);
        ok(MC.level.writes==writes,"render FPS cannot lengthen a flash or repeat sky writes");
        ok(StormWeatherVisual.program()!=null,"visible lightning survives absent compute prefix support");
        MC.level=new ClientLevel();MC.level.time=selected;MC.level.flash=9;StormWeatherVisual.prepare(event);
        ok(MC.level.flash==9&&MC.level.writes==0,"a stronger vanilla flash is never shortened");
        CumulusRenderer.enabled=false;StormWeatherVisual.prepare(event);
        ok(StormWeatherVisual.program()==null,"inactive owner stops regional lightning");
        try{var world=StormWeatherVisual.class.getDeclaredField("world");world.setAccessible(true);
            ok(world.get(null)==null,"inactive visual owner releases its old world reference");
        }catch(ReflectiveOperationException failure){throw new AssertionError(failure);}
        StormWeatherVisual.release();ok(StormWeatherVisual.program()==null,"reload drops old visual event/program");
        System.out.println("PASS visual-entry assertions="+checks+" actual prepare, vanilla sky, render-rate gate, fallback and owner cleanup");
    }
    public static void main(String[] args){switch(args[0]){case "rain"->rain();case "thunder"->thunder();case "field"->field(false);case "dump"->field(true);case "visual"->visual();default->throw new IllegalArgumentException(args[0]);}}
}
