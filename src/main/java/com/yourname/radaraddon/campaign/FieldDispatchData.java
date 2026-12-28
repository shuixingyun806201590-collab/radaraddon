package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.weather.RegionalWeatherAccess;
import com.yourname.radaraddon.weather.WeatherSample;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/** One press per overworld. All mutations and publication run on the server thread. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class FieldDispatchData {
    final FieldDispatchArchive archive=new FieldDispatchArchive();
    final DispatchDesk desk=new DispatchDesk();
    final java.util.Set<Long> raining=new java.util.HashSet<>();
    final Random random=new Random();
    CompoundTag today=new CompoundTag(), total=new CompoundTag();
    private long lastDay=-1, lastNight=-1, emptySince;
    private int nights, record;
    public int idleDays;
    private boolean closing;
    private String lastReport="";

    CompoundTag save() {
        var tag=new CompoundTag();
        tag.put("today",today.copy());
        tag.put("total",total.copy());
        tag.putLong("day",lastDay);
        tag.putLong("night",lastNight);
        tag.putLong("silent",emptySince);
        tag.putInt("nights",nights);
        tag.putInt("record",record);
        tag.putInt("idleDays",idleDays);
        tag.putString("lastReport",lastReport);
        archive.save(tag);
        desk.save(tag);
        return tag;
    }

    void load(CompoundTag tag) {
        today=tag.getCompound("today").copy();
        total=tag.getCompound("total").copy();
        lastDay=tag.contains("day")?tag.getLong("day"):-1;
        lastNight=tag.contains("night")?tag.getLong("night"):-1;
        emptySince=tag.getLong("silent");
        nights=tag.getInt("nights");
        record=tag.getInt("record");
        idleDays=tag.getInt("idleDays");
        lastReport=tag.getString("lastReport");
        archive.load(tag);
        desk.load(tag);
        raining.clear();
    }

    void add(String key,int count) {
        if (count<=0) return;
        today.putInt(key,(int)Math.min(Integer.MAX_VALUE,(long)today.getInt(key)+count));
        total.putInt(key,(int)Math.min(Integer.MAX_VALUE,(long)total.getInt(key)+count));
    }

    private static boolean live(ServerLevel l) {
        return l!=null && VsPhysics.isLiveLevel(l) && l==l.getServer().overworld() && l.getServer().isSameThread();
    }

    public static void hit(ServerLevel l,String key) { hit(l,key,1); }
    public static void hit(ServerLevel l,String key,int count) {
        if(!live(l) || count<=0) return;
        var data=CampaignSavedData.get(l);
        if(data.foreign!=null) return;
        calendar(l,data);
        data.dispatch.add(key,count);
        data.setDirty();
    }

    public static void combat(ServerLevel l) {
        if(!live(l)) return;
        long time=l.getDayTime(),hour=Math.floorMod(time,24000L);
        if(hour<13000 || hour>=23000) return;
        var data=CampaignSavedData.get(l);
        if(data.foreign!=null) return;
        long day=time/24000;
        if(data.dispatch.lastNight>=day) return;
        calendar(l,data);
        data.dispatch.night(day);
        data.setDirty();
    }

    void night(long day) {
        if(day<=lastNight) return;
        nights=day==lastNight+1?nights+1:1;
        lastNight=day;
        if(nights>=3) add("nights",1);
    }

    // Observe channel silence only. No offline orders, troop generation or changes to the AI clock.
    @SubscribeEvent public static void leaving(PlayerEvent.PlayerLoggedOutEvent e) {
        if(!(e.getEntity() instanceof ServerPlayer p)) return;
        var l=p.server.overworld();
        if(p.server.getPlayerList().getPlayers().stream().anyMatch(other->other!=p)) return;
        var data=CampaignSavedData.get(l);
        if(data.foreign==null && data.enabled && !data.paused) {
            data.dispatch.emptySince=System.currentTimeMillis();
            data.setDirty();
        }
    }
    @SubscribeEvent public static void arriving(PlayerEvent.PlayerLoggedInEvent e) {
        if(!(e.getEntity() instanceof ServerPlayer p)) return;
        var l=p.server.overworld();
        var data=CampaignSavedData.get(l);
        long start=data.dispatch.emptySince;
        if(start<=0 || data.foreign!=null) return;
        data.dispatch.emptySince=0;
        if(data.enabled && !data.paused && System.currentTimeMillis()-start>=40*60_000L) hit(l,"leave");
        data.setDirty();
    }

    boolean receive(ServerLevel l,CampaignSavedData data,DispatchEvent event) {
        calendar(l,data);
        var previous=desk.lead(event.tick());
        if(event.priority()>=4 && desk.promote(event)) freeze(l,data);
        boolean first=desk.accept(event);
        var lead=desk.lead(event.tick());
        if(first && event.priority()>=4) add(event.kind(),1);
        if(lead==event && event.priority()>=4) {
            print(l,data,event.story(total.getInt("nuclear")),true);
        } else if(lead!=null && lead!=previous) {
            // Ordinary losses must not mint extra signed issues or vouchers.
            archive.updateStory(lead.story(total.getInt("nuclear")));
        } else if(first && lead==null) archive.wirePhoto(event.kind());
        data.setDirty();
        return first;
    }

    List<String> wires(ServerLevel l,ServerPlayer reader,CampaignSavedData data,String body) {
        return desk.lines(l.getGameTime(),body,DispatchFront.bulletins(l,reader,data));
    }

    public static void urgent(ServerLevel l,String key,String detail) {
        if(!live(l)) return;
        var data=CampaignSavedData.get(l);
        if(data.foreign!=null) return;
        calendar(l,data);
        var d=data.dispatch;
        d.add(key,1);
        if(d.desk.lead(l.getGameTime())==null) {
            d.freeze(l,data);
            d.print(l,data,DispatchCopy.flash(key,detail,d.today,d.total),true);
        }
        else {
            d.desk.accept(new DispatchEvent(l.getGameTime(),l.getDayTime(),key,key+":"+l.getGameTime()+":"+detail,
                    "行动处",0,0,"战区通报",detail));
            data.setDirty();
        }
    }

    CompoundTag board(ServerLevel l,ServerPlayer reader,CampaignSavedData data) {
        var board=DispatchFront.board(l,reader,data);
        for(String key:List.of("ships","planes","armor","special","limbs")) board.putInt(key,total.getInt(key));
        return board;
    }

    boolean due(long solarTicks) {
        return !closing && DispatchDay.of(solarTicks)>lastDay;
    }

    // Called from the existing overworld scheduler and before counting each event at a day boundary.
    static void calendar(ServerLevel l,CampaignSavedData data) {
        var d=data.dispatch;
        long time=l.getDayTime();
        if(data.foreign!=null || !d.due(time)) return;
        long day=DispatchDay.of(time);
        d.closing=true;
        try {
            if(d.lastDay>=0) {
                DispatchFront.daily(l,data);
                if(l.players().stream().anyMatch(p->d.archive.pending(p.getUUID())>=5)) d.add("backlog",1);
            }
            // Never invent back issues or vouchers when a command skips across several dates.
            // The bulletin and the paper share the persisted day boundary, even after a reload.
            d.lastReport=data.enabled && data.initialized && !data.paused ? DispatchFront.situation(l,data) : "";
            d.print(l,data,null,false);
            d.lastDay=day;
            d.record=Math.max(d.record,d.today.getInt("bombs"));
            d.today=new CompoundTag();
        } finally { d.closing=false; }
    }

    // Always sample the same public reference point. No player's whereabouts go into a weather report.
    private static String weather(ServerLevel level) {
        if(!RegionalWeatherAccess.enabled(level))
            return level.isThundering()?"雷雨":level.isRaining()?"有雨":"晴";
        var spawn=level.getSharedSpawnPos();
        var sample=new WeatherSample();
        RegionalWeatherAccess.sample(level,0,spawn.getX(),spawn.getZ(),sample);
        return sample.rain>.75?"大雨":sample.rain>.32?"中雨":sample.rain>.08?"小雨":
                sample.coverage>.65?"阴":sample.coverage>.3?"多云":"晴";
    }

    private void freeze(ServerLevel l,CampaignSavedData data) {
        archive.freeze(board(l,null,data),desk,l.getGameTime(),DispatchFront.bulletins(l,null,data));
    }

    private void print(ServerLevel l,CampaignSavedData data,DispatchCopy flash,boolean urgent) {
        CompoundTag board=board(l,null,data);
        if(!urgent) archive.freeze(board,desk,l.getGameTime(),DispatchFront.bulletins(l,null,data));
        if(flash==null && desk.lead(l.getGameTime())!=null)
            flash=desk.lead(l.getGameTime()).story(total.getInt("nuclear"));
        DispatchCopy story=flash!=null?flash:DispatchCopy.daily(today,total,record,board);
        if(flash==null && story.category().equals("front") && story.headline().equals("第七频道战区综述")
                && data.enabled && !lastReport.isBlank())
            story=new DispatchCopy(story.headline(),story.body()+"本日侦察记录，"+lastReport,"front");
        archive.publish(l.getDayTime(),story,
                urgent,board,wires(l,null,data,story.body()),random);
        archive.weather(weather(l));
        data.setDirty();
        for(ServerPlayer p:l.getServer().getPlayerList().getPlayers()) FieldDispatchRequest.notice(p,this);
    }
}
