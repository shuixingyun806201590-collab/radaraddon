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
        RegionalPrecipitationRenderer.submerged=false;
        MC.options.master=MC.options.weather=1;
        WeatherAtmosphere.rain=.2f;WeatherAtmosphere.storm=WeatherAtmosphere.shelter=0;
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
    private static SoundInstance voice(String key){
        for(var s:MC.getSoundManager().active.keySet())
            if(s.getLocation().toString().equals("radaraddon:weather."+key))return s;
        return null;
    }
    private static void rainClockSync(){
        reset();
        var sounds=MC.getSoundManager();
        WeatherAtmosphere.rain=.92f;
        WeatherAtmosphere.storm=1;
        for(int t=0;t<40;t++)rainTick(t);
        var rain=voice("rain_heavy_loop");
        var wind=voice("sad_wind_loop");
        ok(rain!=null&&wind!=null&&rain.isLooping()&&rain.getDelay()==0&&wind.isLooping()
                &&wind.getDelay()==0,"both storm beds use immediate native looping");
        // Same level. Time sync can correct the client backwards while audio keeps running.
        for(int t=40;t<2040;t++)rainTick(t-2*(t/20));
        ok(sounds.interrupted==0&&sounds.played.size()==2&&rain==voice("rain_heavy_loop")
                &&wind==voice("sad_wind_loop"),"clock sync restarted steady storm, plays="+sounds.played.size()
                +", stops="+sounds.interrupted);
    }
    private static void rain(){
        rainClockSync();
        reset();var sounds=MC.getSoundManager();
        for(int t=0;t<200;t++)rainTick(t);
        var light=voice("rain_light_loop");
        ok(sounds.played.size()==1&&light!=null,"steady drizzle loops without restarting the buffer");
        ok(light.isLooping()&&light.getSource()==SoundSource.WEATHER&&light.isRelative()
                &&light.getAttenuation()==SoundInstance.Attenuation.NONE
                &&light.getPitch()>=.98f&&light.getPitch()<=1.02f,"loop properties");
        ok(sounds.interrupted==0&&RegionalPrecipitationRenderer.queries==0,"dry roofs are never scanned outdoors");
        float before=light.getVolume();WeatherAtmosphere.rain=.35f;rainTick(200);rainTick(201);
        ok(voice("rain_moderate_loop")!=null&&voice("rain_light_loop")==light
                &&light.getVolume()<before&&light.getVolume()>before*.8f,"light-to-medium smooth overlap");
        WeatherAtmosphere.rain=.53f;
        for(int t=202;t<260;t++)rainTick(t);
        ok(sounds.active.size()==1&&voice("rain_moderate_loop")!=null,"retire outgoing layer");
        WeatherAtmosphere.rain=.70f;
        for(int t=260;t<280;t++)rainTick(t);
        ok(voice("rain_moderate_loop")!=null&&voice("rain_heavy_loop")!=null,"medium-to-heavy overlap");
        WeatherAtmosphere.rain=.92f;WeatherAtmosphere.storm=1;
        for(int t=280;t<340;t++)rainTick(t);
        ok(voice("rain_heavy_loop")!=null&&voice("sad_wind_loop")!=null,"storm wind follows heavy rain");
        float wind=voice("sad_wind_loop").getVolume();
        WeatherAtmosphere.shelter=1;RegionalPrecipitationRenderer.available=false;
        for(int t=340;t<580;t++)rainTick(t);
        var direct=voice("rain_heavy_loop");var roof=voice("rain_muffled_loop");
        ok(direct!=null&&roof!=null&&direct.getVolume()>.2f&&direct.getVolume()<roof.getVolume()
                &&roof.getPitch()>=.82f&&roof.getPitch()<=.85f
                &&voice("sad_wind_loop").getVolume()<wind*.3f,"high roof keeps clear rain below the enclosed recording");
        ok(RegionalPrecipitationRenderer.queries<=16&&voice("roof_drip")==null,"missing roof cache cannot create a drip");
        RegionalPrecipitationRenderer.available=true;RegionalPrecipitationRenderer.above=true;
        for(int t=580;t<820;t++)rainTick(t);
        ok(sounds.played.stream().noneMatch(s->s.getLocation().getPath().equals("weather.roof_drip")),"no eave drip deep indoors");
        RegionalPrecipitationRenderer.above=false;
        for(int t=820;t<1220;t++)rainTick(t);
        var drops=sounds.played.stream().filter(s->s.getLocation().getPath().equals("weather.roof_drip")).toList();
        ok(drops.size()>=2&&drops.size()<=6&&!drops.get(0).isRelative()&&!drops.get(0).isLooping()
                &&drops.get(0).getAttenuation()==SoundInstance.Attenuation.LINEAR,"occasional directional eave drip");
        ok(sounds.peak<=4,"loops, fades and drip share four slots");
        WeatherAtmosphere.rain=0;
        for(int t=1220;t<1280;t++)rainTick(t);
        ok(sounds.active.isEmpty(),"dry, snowy and above-cloud listeners fade to silence");
        reset();sounds=MC.getSoundManager();
        WeatherAtmosphere.storm=1;WeatherAtmosphere.shelter=1;
        for(int t=0;t<1800;t++){
            WeatherAtmosphere.rain=switch(t/37%4){case 0->.35f;case 1->.70f;case 2->.95f;default->.18f;};
            rainTick(t);
            if(sounds.played.size()>1&&sounds.playTicks.get(sounds.playTicks.size()-1)==t)
                ok(t-sounds.playTicks.get(sounds.playTicks.size()-2)>=(sounds.active.size()>2?15:8),
                        "new rain voices staggered even under abrupt changes");
            ok(sounds.active.keySet().stream().map(SoundInstance::getLocation).distinct().count()==sounds.active.size(),
                    "never duplicate a recording");
        }
        ok(sounds.peak==4,"hard ceiling includes overlapping tails");
        RegionalPrecipitationRenderer.enabled=false;
        ok(!RegionalRainAudio.ownsRainTick()&&sounds.active.isEmpty(),"release before vanilla tickRain plays");
        var keep=unrelated();sounds.play(keep);
        for(var event:new net.minecraft.sounds.SoundEvent[]{SoundEvents.WEATHER_RAIN,SoundEvents.WEATHER_RAIN_ABOVE})
            sounds.play(new SimpleSoundInstance(event,SoundSource.WEATHER,1,1,SoundInstance.createUnseededRandom(),1,2,3));
        RegionalPrecipitationRenderer.enabled=true;rainTick(1800);
        ok(sounds.active.size()==3,"renderer change before END cannot start a second rain source");
        ok(RegionalRainAudio.ownsRainTick()&&sounds.active.size()==1&&sounds.isActive(keep),"only vanilla rain tails stop");
        rainTick(1801);ok(sounds.active.size()==2&&sounds.isActive(keep),"regional takeover restarts cleanly");
        reset();sounds=MC.getSoundManager();sounds.detached=true;
        for(int t=0;t<100;t++)rainTick(t);
        ok(sounds.played.size()==5&&sounds.active.isEmpty(),"missing device retries at most once a second");
        sounds.detached=false;rainTick(100);var first=voice("rain_light_loop");
        ok(first!=null,"device recovery");
        sounds.active.clear();
        for(int t=101;t<=120;t++)rainTick(t);
        ok(voice("rain_light_loop")!=null&&first!=voice("rain_light_loop"),"discarded voice recovers");
        var other=unrelated();sounds.play(other);var old=voice("rain_light_loop");
        RegionalRainSound.loaded(null);rainTick(121);
        ok(voice("rain_light_loop")!=null&&!sounds.isActive(old)&&sounds.isActive(other),"reload retires only owned loops");
        MC.options.weather=0;rainTick(121);
        ok(sounds.active.size()==1&&sounds.isActive(other),"muting weather is immediate even on a paused tick");
        MC.options.weather=1;rainTick(122);
        ok(voice("rain_light_loop")!=null,"unmute resumes");
        MC.options.master=0;rainTick(123);
        ok(voice("rain_light_loop")==null,"master mute");
        MC.options.master=1;rainTick(124);
        RegionalPrecipitationRenderer.submerged=true;rainTick(125);
        ok(voice("rain_light_loop")==null,"underwater listener");
        RegionalPrecipitationRenderer.submerged=false;rainTick(126);
        old=voice("rain_light_loop");MC.level=new ClientLevel();rainTick(127);
        ok(!sounds.isActive(old)&&sounds.isActive(other)&&voice("rain_light_loop")!=null,"dimension switch");
        RegionalPrecipitationRenderer.enabled=false;rainTick(128);
        ok(sounds.active.size()==1&&sounds.isActive(other),"cloud fallback releases rain");
        RegionalPrecipitationRenderer.enabled=true;rainTick(129);RegionalRainAudio.logout(null);
        ok(sounds.active.size()==1&&sounds.isActive(other),"logout releases only owned voices");
        System.out.println("PASS rain assertions="+checks+" crossfade, roof, wind, device and lifecycle");
    }
    private static void thunder(){
        reset();var sounds=MC.getSoundManager();var f=flash(100,1,0);
        StormThunderAudio.offer(f,340,100);
        for(int t=100;t<120;t++)thunderTick(t);
        ok(sounds.played.isEmpty(),"thunder waits for sound travel time");thunderTick(120);
        ok(sounds.played.size()==1,"one delayed thunder event");var s=sounds.played.get(0);
        ok(s.getLocation().toString().equals("radaraddon:weather.thunder_low")&&s.getSource()==SoundSource.WEATHER,"low thunder recording and category");
        ok(Math.abs(s.getPitch()-.88f)<1e-6,"event-specific low pitch");
        ok(!s.isRelative()&&s.getX()==f.x&&s.getZ()==f.z&&Math.abs(s.getY()-(f.y-f.span*.4))<1e-5,"thunder retains its actual world-space direction");
        ok(!s.isLooping()&&s.getAttenuation()==SoundInstance.Attenuation.NONE&&s.getVolume()>0&&s.getVolume()<.7f,"finite one-shot with regional attenuation");
        for(int i=0;i<100;i++)StormThunderAudio.offer(f,340,120);
        thunderTick(121);ok(sounds.played.size()==1,"the same visible flash cannot replay thunder");
        var high=flash(122,2,65535);StormThunderAudio.offer(high,0,122);thunderTick(122);
        ok(sounds.played.get(1).getPitch()==1,"deterministic pitch upper bound");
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
        reset();sounds=MC.getSoundManager();
        StormThunderAudio.offer(flash(101,1,3),340,101);MC.options.weather=0;thunderTick(102);
        MC.options.weather=1;thunderTick(121);
        ok(sounds.played.isEmpty(),"mute cancels pending rumbles");
        StormThunderAudio.offer(flash(141,2,3),340,141);RegionalRainSound.loaded(null);thunderTick(161);
        ok(sounds.played.isEmpty(),"reload discards pending rumbles");
        StormThunderAudio.offer(flash(162,3,3),0,162);thunderTick(162);
        ok(sounds.active.size()==1,"thunder resumes after reload");
        StormThunderAudio.logout(null);ok(sounds.active.isEmpty(),"logout stops current thunder");
        System.out.println("PASS thunder assertions="+checks+" birth delay, dedupe, direction, pitch, bounds and lifecycle");
    }
    private static StormFlash[] slots(){var a=new StormFlash[4];for(int i=0;i<a.length;i++)a[i]=new StormFlash();return a;}
    private static void field(boolean dump){
        var a=slots();var b=slots();var weather=new WeatherSample();var other=new WeatherSample();int low=0,high=0;boolean printed=false;
        // The original core has no intracloud event left at the stronger rain threshold.
        // Keep its GPU scene and add a second core for the two-geometry assertion.
        for(int x=-494802;x>=-594802;x-=100000)for(long t=1000;t<5000;t++){
            int n=StormFlashField.fill(t,x,-247838,a,weather);
            int m=StormFlashField.fill(t,x,-247838,b,other);
            if(!dump)ok(n==m&&n<=4,"deterministic bounded visible field");
            for(int i=0;i<n;i++){
                var e=a[i];RegionalWeatherField.sample(e.born,0,e.x,e.z,weather);
                boolean expectedLow=((e.seed>>>8)&3)!=0;
                if(!dump){
                    ok(e.x==b[i].x&&e.y==b[i].y&&e.z==b[i].z&&e.born==b[i].born,"late clients share event identity and geometry");
                    ok(weather.storm>=.86&&weather.rain>=.70,"lightning restricted to severe cores");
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
        ok(MC.level.flash==0&&MC.level.writes==0,"a regional flash leaves vanilla global lighting alone");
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
        System.out.println("PASS visual-entry assertions="+checks+" actual prepare, no global flash, render-rate gate, fallback and owner cleanup");
    }
    public static void main(String[] args){switch(args[0]){case "rain"->rain();case "thunder"->thunder();case "field"->field(false);case "dump"->field(true);case "visual"->visual();default->throw new IllegalArgumentException(args[0]);}}
}
