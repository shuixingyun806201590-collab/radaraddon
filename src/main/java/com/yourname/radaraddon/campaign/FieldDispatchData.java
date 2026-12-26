package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.vs2.VsPhysics;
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

    public static void nuclear(ServerLevel l,boolean empty,boolean close) {
        if(empty) hit(l,"emptyNuke");
        if(close) hit(l,"closeNuke");
        urgent(l,"nuclear",(empty?"empty":"")+(close?"close":""));
    }

    public static void urgent(ServerLevel l,String key,String detail) {
        if(!live(l)) return;
        var data=CampaignSavedData.get(l);
        if(data.foreign!=null) return;
        calendar(l,data);
        var d=data.dispatch;
        d.add(key,1);
        d.print(l,data,DispatchCopy.flash(key,detail,d.today,d.total),true);
    }

    CompoundTag board(ServerLevel l,ServerPlayer reader,CampaignSavedData data) {
        var board=DispatchFront.board(l,reader,data);
        for(String key:List.of("ships","planes","armor","special")) board.putInt(key,total.getInt(key));
        return board;
    }

    static void recon(ServerLevel l,CampaignSavedData data) {
        data.dispatch.lastReport=DispatchFront.situation(l,data);
        data.setDirty();
    }

    // Called from the existing overworld scheduler and before counting each event at a day boundary.
    static void calendar(ServerLevel l,CampaignSavedData data) {
        var d=data.dispatch;
        long day=Math.max(0,l.getDayTime()/24000);
        if(data.foreign!=null || d.closing || day<=d.lastDay) return;
        d.closing=true;
        try {
            if(d.lastDay>=0) {
                DispatchFront.daily(l,data);
                if(l.players().stream().anyMatch(p->d.archive.pending(p.getUUID())>=5)) d.add("backlog",1);
            }
            // Never invent back issues or vouchers when a command skips across several dates.
            d.print(l,data,null,false);
            d.lastDay=day;
            d.record=Math.max(d.record,d.today.getInt("bombs"));
            d.today=new CompoundTag();
        } finally { d.closing=false; }
    }

    private void print(ServerLevel l,CampaignSavedData data,DispatchCopy flash,boolean urgent) {
        CompoundTag board=board(l,null,data);
        List<String> wires=DispatchFront.bulletins(l,null,data);
        DispatchCopy story=flash!=null?flash:DispatchCopy.daily(today,total,record,board);
        if(flash==null && story.category().equals("front") && story.headline().equals("第七频道战区综述")
                && data.enabled && !lastReport.isBlank())
            story=new DispatchCopy(story.headline(),story.body()+"上轮侦察记录，"+lastReport,"front");
        archive.publish(l.getDayTime(),story,
                urgent,board,wires,random);
        data.setDirty();
        for(ServerPlayer p:l.getServer().getPlayerList().getPlayers()) FieldDispatchRequest.notice(p,this);
    }
}
