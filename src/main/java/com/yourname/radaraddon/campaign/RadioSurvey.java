package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.network.RadioNetChannel;
import com.yourname.radaraddon.network.RegionRequest;
import com.yourname.radaraddon.network.RegionSnapshot;
import com.yourname.radaraddon.radionet.*;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

/** One non-ticking surface ticket per flight. Never wait on generation or transmit entity data. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class RadioSurvey {
    private static final TicketType<UUID> TYPE=TicketType.create("radaraddon_survey",UUID::compareTo,100);
    private static final Map<UUID,RadioSurvey> active=new LinkedHashMap<>();
    private static final Map<UUID,Long> last=new HashMap<>();
    private final Deque<ChunkPos> path=new ArrayDeque<>();
    private final RegionRequest request;
    private final UUID owner;
    private final ServerLevel level;
    private long pulse, since;
    private ChunkPos current;
    private int total, skipped;

    private RadioSurvey(ServerPlayer p,RegionRequest r){
        request=r;owner=p.getUUID();level=p.serverLevel();pulse=level.getGameTime();
    }
    static void handle(ServerPlayer p,RegionRequest r){
        long now=p.serverLevel().getGameTime();
        RadioSurvey old=active.get(p.getUUID());
        if(old!=null && old.request.screen().equals(r.screen())){
            if(r.action().equals("read"))old.pulse=now;
            if(r.action().equals("surveyStop")){
                old.release();active.remove(p.getUUID());old.send("已停止",null);
            }
        }
        if(!r.action().equals("survey"))return;
        RadioSurvey job=new RadioSurvey(p,r);
        if(old!=null || active.size()>=3 || now-last.getOrDefault(p.getUUID(),-100L)<60){
            job.send("航线繁忙，请稍后重试",null);return;
        }
        last.put(p.getUUID(),now);
        try{
            String[] end=r.arg().split(",");
            int x=Integer.parseInt(end[0]),z=Integer.parseInt(end[1]);
            if(end.length!=2 || Math.hypot((double)x-r.x(),(double)z-r.z())>1536)throw new IllegalArgumentException();
            var observer=CampaignIntel.playerPos(p);
            for(long key:SurveyStrip.cells(r.x(),r.z(),x,z)){
                ChunkPos c=new ChunkPos(key);
                ServerLevel l=job.level;
                if(Math.hypot(observer.x-c.getMiddleBlockX(),observer.z-c.getMiddleBlockZ())>65536
                    || !l.getWorldBorder().isWithinBounds(c.getBlockAt(0,0,0))
                    || !l.getWorldBorder().isWithinBounds(c.getBlockAt(15,0,15))
                    || VS2ReflectionHelper.chunkRegionTouchesShipyard(l,c.x,c.z,2))throw new IllegalArgumentException();
                job.path.add(c);
            }
        }catch(IllegalArgumentException|IndexOutOfBoundsException bad){job.send("航线越界或超过 1536 米",null);return;}
        job.total=job.path.size();active.put(job.owner,job);job.send("航测中",null);
    }
    private void send(String status,int[] data){
        ServerPlayer p=level.getServer().getPlayerList().getPlayer(owner);
        if(p==null || p.serverLevel()!=level)return;
        CompoundTag tag=new CompoundTag();
        tag.putString("survey",status);tag.putInt("total",total);tag.putInt("skip",skipped);
        tag.putInt("count",total-path.size());
        if(data!=null){tag.putInt("cx",current.x);tag.putInt("cz",current.z);tag.putIntArray("surface",data);}
        RadioNetChannel.sendTo(p,new RegionSnapshot(request.screen(),tag));
    }
    private void release(){
        if(current!=null){level.getChunkSource().removeRegionTicket(TYPE,current,0,owner);current=null;}
    }
    private boolean step(long now){
        ServerPlayer p=level.getServer().getPlayerList().getPlayer(owner);
        if(now-pulse>45 || p==null || p.serverLevel()!=level || !p.isAlive() || p.isSpectator()
            || !RegionOrders.get(level).enabled || !RadioNetOps.nearRadio(p,request.station())){
            send("侦察中断",null);return true;
        }
        var source=level.getChunkSource();
        if(current==null){
            current=path.removeFirst();since=now;
            source.addRegionTicket(TYPE,current,0,owner);
        }
        var chunk=source.getChunkNow(current.x,current.z);
        int[] samples=null;
        if(chunk==null){
            if(now-since<80)return false;
            skipped++;
        }else{
            samples=new int[512];
            var pos=new BlockPos.MutableBlockPos();
            for(int i=0;i<256;i++){
                int x=i&15,z=i>>4;
                int y=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x,z);
                if(y<level.getMinBuildHeight())continue;
                pos.set(current.getMinBlockX()+x,y,current.getMinBlockZ()+z);
                int color=chunk.getBlockState(pos).getMapColor(chunk,pos).col;
                if(color==0)continue;
                samples[i]=0xff000000|color;samples[i+256]=y;
            }
        }
        send(path.isEmpty()?"航测结束":"航测中",samples);
        release();return path.isEmpty();
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e){
        if(e.phase!=TickEvent.Phase.END || active.isEmpty())return;
        long now=e.getServer().overworld().getGameTime();
        for(var it=active.values().iterator();it.hasNext();){
            var job=it.next();
            if(job.current==null && e.getServer().getAverageTickTime()>48 && now%5!=0)continue;
            try{if(!job.step(now))continue;}
            catch(RuntimeException error){job.send("地表读取失败",null);}
            job.release();it.remove();
        }
        if(last.size()>128)last.values().removeIf(t->now-t>60);
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent e){active.clear();last.clear();}
}
