package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.campaign.CampaignProtection;
import com.yourname.radaraddon.campaign.CampaignVillages;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.ArrayList;
import java.util.Comparator;

/** Operator-only retrofit for an existing wonder. Only fill air under its known roof,
 * never replace a saved floor or alter the silhouette. No requests for unloaded chunks. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class WonderLightRepair {
    private static final Map<ServerLevel,WonderLightRepair> ACTIVE=new IdentityHashMap<>();
    private final CommandSourceStack source;
    private final TerrainWorldSnapshot snapshot;
    private final WonderSite site;
    private final WonderColumn[] columns=new WonderColumn[18*18];
    private final boolean[] wet=new boolean[18*18];
    private final double[] water=new double[6];
    private final ArrayList<ChunkPos> chunks=new ArrayList<>();
    private int current,cursor,placed,finished,ticks;

    private WonderLightRepair(CommandSourceStack source,TerrainWorldSnapshot snapshot,WonderSite site){
        this.source=source;this.snapshot=snapshot;this.site=site;
        for(int i=0;i<columns.length;i++)columns[i]=new WonderColumn();
        int r=site.radius();
        var origin=new ChunkPos(BlockPos.containing(source.getPosition()));
        for(int z=(site.z()-r)>>4;z<=(site.z()+r)>>4;z++)
            for(int x=(site.x()-r)>>4;x<=(site.x()+r)>>4;x++){
                if(Math.hypot((x<<4)+8-site.x(),(z<<4)+8-site.z())<=r+12)
                    chunks.add(new ChunkPos(x,z));
            }
        chunks.sort(Comparator.comparingInt(c->c.getChessboardDistance(origin)));
    }

    public static int start(CommandSourceStack source){
        ServerLevel level=source.getLevel();
        var snap=TerrainWorldSnapshot.capture(level.getServer(),level.getSeed());
        if(level.dimension()!=Level.OVERWORLD || snap==null || snap.guide()==null || snap.guide().version<3
                || snap.table()==null || ACTIVE.containsKey(level)){
            source.sendFailure(Component.literal("仅限 V3 及以上大陆主世界，且不能同时执行两次"));return 0;
        }
        WonderSite site=WonderLayout.forGuide(snap.guide()).at((int)Math.floor(source.getPosition().x),
                (int)Math.floor(source.getPosition().z),0);
        if(site==null){source.sendFailure(Component.literal("请站到奇观下方"));return 0;}
        ACTIVE.put(level,new WonderLightRepair(source,snap,site));
        source.sendSuccess(()->Component.literal(site.name()+"，正在从近到远补种整处奇观已加载的拱顶、岩壁和河岸"),true);
        return 1;
    }

    private void advance(ServerLevel level){
        long start=System.nanoTime();
        int initial=placed,budget=384;
        while(current<chunks.size() && budget>0 && placed-initial<160 && System.nanoTime()-start<900_000L){
            var c=chunks.get(current);
            var chunk=level.getChunkSource().getChunkNow(c.x,c.z);
            if(chunk==null){current++;cursor=0;budget--;continue;}
            var garden=new WonderSurface.Garden(chunk){
                @Override boolean reserved(BlockPos p){
                    return CampaignVillages.owns(level,p)||CampaignProtection.locked(level,p);
                }
                @Override boolean write(BlockPos p,BlockState block){
                    if(!level.setBlock(p.immutable(),block,Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE))return false;
                    placed++;
                    return true;
                }
            };
            // Sample a single chunk and its analytic rim incrementally, without holding loaded chunks.
            while(cursor<columns.length+256 && budget>0 && placed-initial<160){
                int i=cursor++;
                budget--;
                if(i<columns.length){
                    int x=c.getMinBlockX()+i%18-1,z=c.getMinBlockZ()+i/18-1;
                    wet[i]=snapshot.guide().water(x,z,water);
                    columns[i].sample(site,x,z,WonderLayout.bank(wet[i],water));
                }else{
                    int j=i-columns.length,dx=j%16,dz=j/16,k=19+dx+18*dz;
                    int x=c.getMinBlockX()+dx,z=c.getMinBlockZ()+dz;
                    if(!wet[k] && WonderBloom.suitable(columns[k]) && ContinentGenerationSurface.protectedColumn(snapshot,x,z))
                        garden.grow(site,x,z,columns,k);
                }
                if(System.nanoTime()-start>=900_000L)break;
            }
            if(cursor==columns.length+256){finished++;current++;cursor=0;}
        }
    }

    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event){
        if(event.phase!=TickEvent.Phase.END || !(event.level instanceof ServerLevel level))return;
        var job=ACTIVE.get(level);
        if(job==null)return;
        if(!job.snapshot.isCurrent()){
            ACTIVE.remove(level);
            job.source.sendFailure(Component.literal("大陆数据已切换，停止补种"));
            return;
        }
        job.advance(level);
        if(job.current==job.chunks.size()){
            ACTIVE.remove(level);
            job.source.sendSuccess(()->Component.literal("奇观补种完成，检查 "+job.finished+" 个已加载区块，新增 "
                    +job.placed+" 格。未加载区块可走近后再次执行"),true);
        }else if(++job.ticks%400==0){
            job.source.sendSuccess(()->Component.literal(job.site.name()+" 正在补种，已检查 "+job.finished
                    +" 个已加载区块，新增 "+job.placed+" 格"),false);
        }
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event){
        if(event.getLevel() instanceof ServerLevel level)ACTIVE.remove(level);
    }
}
