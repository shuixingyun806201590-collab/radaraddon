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
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.IdentityHashMap;
import java.util.Map;
import static com.yourname.radaraddon.worldgen.continent.WonderColumn.Rock;

/** Operator-only retrofit for an existing wonder. Only fill air under its known roof,
 * never replace a saved floor or alter the silhouette. No requests for unloaded chunks. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class WonderLightRepair {
    private static final Map<ServerLevel,WonderLightRepair> ACTIVE=new IdentityHashMap<>();
    private final CommandSourceStack source;
    private final TerrainWorldSnapshot snapshot;
    private final WonderSite site;
    private final WonderColumn col=new WonderColumn();
    private final double[] water=new double[6];
    private final int x0,z0;
    private int cursor,placed;
    private static final int SIZE=192;

    private WonderLightRepair(CommandSourceStack source,TerrainWorldSnapshot snapshot,WonderSite site){
        this.source=source;this.snapshot=snapshot;this.site=site;
        x0=(int)Math.floor(source.getPosition().x)-SIZE/2;
        z0=(int)Math.floor(source.getPosition().z)-SIZE/2;
    }

    public static int start(CommandSourceStack source){
        ServerLevel level=source.getLevel();
        var snap=TerrainWorldSnapshot.capture(level.getServer(),level.getSeed());
        if(level.dimension()!=Level.OVERWORLD || snap==null || snap.guide()==null || snap.guide().version!=3
                || snap.table()==null || ACTIVE.containsKey(level)){
            source.sendFailure(Component.literal("仅限旧 V3 大陆，且不能同时执行两次"));return 0;
        }
        WonderSite site=WonderLayout.forGuide(snap.guide()).at((int)Math.floor(source.getPosition().x),
                (int)Math.floor(source.getPosition().z),0);
        if(site==null){source.sendFailure(Component.literal("请站到奇观下方"));return 0;}
        ACTIVE.put(level,new WonderLightRepair(source,snap,site));
        source.sendSuccess(()->Component.literal(site.name()+"，正在给附近已加载的洞底和洞顶补光"),true);
        return 1;
    }

    private void fill(ServerLevel level,int x,int z){
        var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
        if(chunk==null || !site.near(x,z,0) || !ContinentGenerationSurface.protectedColumn(snapshot,x,z)
                || snapshot.guide().water(x,z,water))return;
        col.sample(site,x,z,1);
        if(!WonderBloom.suitable(col)||col.waterTop>0||col.lintel-col.opening<10)return;
        int bottom=col.opening-1,top=col.lintel;
        BlockPos base=new BlockPos(x,bottom,z),cap=new BlockPos(x,top,z);
        var ceiling=chunk.getBlockState(cap);
        if(!ContinentNaturalSurface.ground(chunk.getBlockState(base))
                || !(ContinentNaturalSurface.ground(ceiling) || ceiling.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock)
                || CampaignVillages.owns(level,base)||CampaignVillages.owns(level,cap)
                || CampaignProtection.locked(level,base)||CampaignProtection.locked(level,cap))return;
        BlockPos.MutableBlockPos cursor=new BlockPos.MutableBlockPos();
        for(int y=bottom+1;y<top;y++)if(!chunk.getBlockState(cursor.set(x,y,z)).isAir())return;
        // Shift both anchors into the empty cavity. Keep only light sources, covers and their vines.
        WonderBloom.draw(site,x,z,bottom+1,top-1,true,true,(px,y,pz,rock)->{
            if(y==bottom+1 && rock==Rock.MOSS || y==top-2 && rock!=Rock.VINE && rock!=Rock.FRUIT && rock!=Rock.BERRIES)return;
            BlockPos p=new BlockPos(px,y,pz);
            if(!chunk.getBlockState(p).isAir()||CampaignVillages.owns(level,p)||CampaignProtection.locked(level,p))return;
            if(y==bottom+2 && chunk.getBlockState(p.below()).isAir())return;
            if((rock==Rock.VINE||rock==Rock.FRUIT||rock==Rock.BERRIES)&&chunk.getBlockState(p.above()).isAir())return;
            if(level.setBlock(p,WonderSurface.state(rock),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE))placed++;
        });
    }

    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event){
        if(event.phase!=TickEvent.Phase.END || !(event.level instanceof ServerLevel level))return;
        var job=ACTIVE.get(level);
        if(job==null)return;
        if(!job.snapshot.isCurrent()){ACTIVE.remove(level);return;}
        long start=System.nanoTime();
        for(int i=0;i<96&&job.cursor<SIZE*SIZE;i++){
            int index=job.cursor++;
            job.fill(level,job.x0+index%SIZE,job.z0+index/SIZE);
            if(System.nanoTime()-start>=850_000L)break;
        }
        if(job.cursor==SIZE*SIZE){
            ACTIVE.remove(level);
            job.source.sendSuccess(()->Component.literal("奇观补光完成，新增 "+job.placed+" 格，保留原地形"),true);
        }
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event){
        if(event.getLevel() instanceof ServerLevel level)ACTIVE.remove(level);
    }
}
