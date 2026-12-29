package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.network.RadioNetChannel;
import com.yourname.radaraddon.network.RegionRequest;
import com.yourname.radaraddon.network.RegionSnapshot;
import com.yourname.radaraddon.radionet.*;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.shipyard.ChequeCurrency;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

/** Server thread only. One row of non-ticking tickets per flight, no synchronous chunk requests. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class RadioSurvey {
    private static final TicketType<UUID> TYPE=TicketType.create("radaraddon_survey",UUID::compareTo,100);
    private static final Map<UUID,RadioSurvey> active=new LinkedHashMap<>();
    private static final Map<UUID,Long> last=new HashMap<>();
    private final List<ChunkPos> path=new ArrayList<>();
    private final Map<ChunkPos,Long> window=new LinkedHashMap<>();
    private final RegionRequest request;
    private final UUID owner;
    private final ServerLevel level;
    private long pulse;
    private int checked,next,skipped,price;
    private boolean paid;

    private RadioSurvey(ServerPlayer p,RegionRequest r){
        request=r;owner=p.getUUID();level=p.serverLevel();pulse=level.getGameTime();
    }
    static void reject(ServerPlayer p,RegionRequest r,String reason){
        CompoundTag tag=new CompoundTag();
        tag.putString("survey",reason);
        RadioNetChannel.sendTo(p,new RegionSnapshot(r.screen(),tag));
    }
    static void handle(ServerPlayer p,RegionRequest r){
        long now=p.serverLevel().getGameTime();
        RadioSurvey old=active.get(p.getUUID());
        if(old!=null && old.request.screen().equals(r.screen())){
            if(r.action().equals("read") && old.request.station().equals(r.station()))old.pulse=now;
            if(r.action().equals("surveyStop")){
                old.release();active.remove(p.getUUID());old.send("已停止",null);
            }
        }
        if(!r.action().equals("survey"))return;
        if(old!=null || active.size()>=3 || now-last.getOrDefault(p.getUUID(),-100L)<60){
            reject(p,r,"航线繁忙，请稍后重试");return;
        }
        RadioSurvey job=new RadioSurvey(p,r);
        try{
            String[] end=r.arg().split(",",-1);
            if(end.length!=2)throw new IllegalArgumentException();
            int x=Integer.parseInt(end[0]),z=Integer.parseInt(end[1]);
            var at=CampaignIntel.playerPos(p);
            if(at==null || !SurveyStrip.inRange(at.x,at.z,r.x(),r.z()) || !SurveyStrip.inRange(at.x,at.z,x,z))
                throw new IllegalArgumentException();
            double length=Math.hypot((double)x-r.x(),(double)z-r.z());
            if(length==0){reject(p,r,"请选择不同的起点和终点");return;}
            job.price=SurveyStrip.price(length);
            if(!ChequeCurrency.itemsPresent()){reject(p,r,"绿宝石券不可用");return;}
            if(ChequeCurrency.balanceInInventory(p.getInventory())<job.price){
                reject(p,r,"绿宝石券不足，需要 "+job.price+" 券");return;
            }
            // Rate-limit expensive route construction even for a rejected border or shipyard.
            last.put(job.owner,now);
            for(long key:SurveyStrip.cells(r.x(),r.z(),x,z)){
                ChunkPos c=new ChunkPos(key);
                if(!SurveyStrip.inRange(at.x,at.z,c.getMiddleBlockX(),c.getMiddleBlockZ()) || !job.inside(c))
                    throw new IllegalArgumentException();
                job.path.add(c);
            }
        }catch(IllegalArgumentException bad){reject(p,r,"航线越界或超出 65536 米范围");return;}
        active.put(job.owner,job);
        job.send("等待航测",null);
    }
    private boolean inside(ChunkPos c){
        return level.getWorldBorder().isWithinBounds(c.getBlockAt(0,0,0))
            && level.getWorldBorder().isWithinBounds(c.getBlockAt(15,0,15));
    }
    private void send(String status,ListTag tiles){
        ServerPlayer p=level.getServer().getPlayerList().getPlayer(owner);
        if(p==null || p.serverLevel()!=level)return;
        CompoundTag tag=new CompoundTag();
        tag.putString("survey",status);tag.putInt("total",path.size());tag.putInt("skip",skipped);
        tag.putInt("count",next-window.size());tag.putInt("paid",paid?price:0);
        if(tiles!=null && !tiles.isEmpty())tag.put("tiles",tiles);
        RadioNetChannel.sendTo(p,new RegionSnapshot(request.screen(),tag));
    }
    private void release(){
        for(var c:window.keySet())level.getChunkSource().removeRegionTicket(TYPE,c,0,owner);
        window.clear();
    }
    private void fill(long now){
        while(next<path.size() && window.size()<SurveyStrip.WIDTH){
            ChunkPos c=path.get(next++);
            window.put(c,now);
            level.getChunkSource().addRegionTicket(TYPE,c,0,owner);
        }
    }
    private CompoundTag sample(LevelChunk chunk,ChunkPos c){
        int[] samples=new int[512];
        boolean visible=false;
        var pos=new BlockPos.MutableBlockPos();
        // In 1.20.1 ChunkAccess.getHeight already subtracts one. Read first-free Y directly.
        var type=Heightmap.Types.WORLD_SURFACE;
        if(!chunk.hasPrimedHeightmap(type))chunk.getHeight(type,0,0);
        Heightmap heights=chunk.getOrCreateHeightmapUnprimed(type);
        for(int i=0;i<256;i++){
            int x=i&15,z=i>>4;
            int y=heights.getFirstAvailable(x,z)-1;
            if(y<level.getMinBuildHeight() || y>=level.getMaxBuildHeight())continue;
            pos.set(c.getMinBlockX()+x,y,c.getMinBlockZ()+z);
            int color=chunk.getBlockState(pos).getMapColor(chunk,pos).col;
            if(color==0)continue;
            samples[i]=0xff000000|color;samples[i+256]=y;
            visible=true;
        }
        if(!visible)return null;
        CompoundTag tile=new CompoundTag();
        tile.putInt("cx",c.x);tile.putInt("cz",c.z);tile.putIntArray("surface",samples);
        return tile;
    }
    private boolean step(long now,boolean pressure){
        ServerPlayer p=level.getServer().getPlayerList().getPlayer(owner);
        if(now-pulse>45 || p==null || p.serverLevel()!=level || !p.isAlive() || p.isSpectator()
            || !RegionOrders.get(level).enabled || !RadioNetOps.nearRadio(p,request.station())){
            send("侦察中断",null);return true;
        }
        if(pressure && now%5!=0)return false;
        // VS checks can enumerate ships. Bound each tick and finish validation before issuing any ticket.
        if(checked<path.size()){
            long until=System.nanoTime()+1_500_000;
            int end=Math.min(checked+128,path.size());
            do{
                var c=path.get(checked++);
                if(VS2ReflectionHelper.chunkRegionTouchesShipyard(level,c.x,c.z,2)){
                    send("航线经过船厂，已拒绝",null);return true;
                }
            }while(checked<end && System.nanoTime()<until);
            if(checked<path.size())return false;
        }
        fill(now);
        var source=level.getChunkSource();
        ListTag batch=new ListTag();
        int before=skipped,sampled=0;
        for(var it=window.entrySet().iterator();it.hasNext();){
            var entry=it.next();
            var c=entry.getKey();
            var chunk=source.getChunkNow(c.x,c.z);
            if(chunk==null){
                if(now-entry.getValue()<60)continue;
                skipped++;
            }else{
                if(sampled>=6)continue;
                if(!inside(c)){send("航线越界，侦察中断",null);return true;}
                sampled++;
                CompoundTag tile=sample(chunk,c);
                if(tile==null)skipped++;
                else batch.add(tile);
            }
            source.removeRegionTicket(TYPE,c,0,owner);
            it.remove();
        }
        // The first deliverable batch is the start of service. Closing, timeout or failure before it costs nothing.
        boolean starting=!paid && !batch.isEmpty();
        if(starting){
            if(!ChequeCurrency.tryTake(p,price)){send("绿宝石券不足，需要 "+price+" 券",null);return true;}
            paid=true;
        }
        boolean done=next==path.size() && window.isEmpty();
        if(!batch.isEmpty() || before!=skipped){
            String status=paid?"航测中":"等待航测";
            if(done)status=paid?"航测结束":"无可用地表，未扣券";
            try{send(status,batch);}
            catch(RuntimeException failure){
                if(starting){ChequeCurrency.giveChequePoints(p,price);paid=false;}
                throw failure;
            }
        }
        if(!done)fill(now);
        return done;
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e){
        if(e.phase!=TickEvent.Phase.END || active.isEmpty())return;
        long now=e.getServer().overworld().getGameTime();
        boolean pressure=e.getServer().getAverageTickTime()>48;
        for(var it=active.values().iterator();it.hasNext();){
            var job=it.next();
            try{
                if(!job.step(now,pressure))continue;
            }catch(RuntimeException error){
                com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Radio survey failed for {}",job.owner,error);
                job.release();it.remove();job.send("地表读取失败",null);continue;
            }
            job.release();it.remove();
        }
        if(last.size()>128)last.values().removeIf(t->now-t>60);
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent e){active.clear();last.clear();}
}
