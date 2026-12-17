package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.worldgen.continent.EstuaryRoute;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.Map;

/** Explicit two-step operator repair for already generated V3 mouths. No tickets, no global retro-generation. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class CampaignEstuary {
    private CampaignEstuary() {}
    private record Edit(BlockPos pos,BlockState before,BlockState after){}
    private static final class Job {
        final CommandSourceStack source;
        final String confirm;
        final java.util.Iterator<Map.Entry<EstuaryRoute.Column,Integer>> columns;
        final ArrayDeque<Edit> edits=new ArrayDeque<>();
        final com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot snap;
        int minX=Integer.MAX_VALUE,minZ=minX,maxX=Integer.MIN_VALUE,maxZ=maxX;
        int hash,crust;
        boolean blocked,writing;
        Job(CommandSourceStack source,String confirm,Map<EstuaryRoute.Column,Integer> plan,TerrainWorldSnapshot snap){
            this.source=source;this.confirm=confirm;this.snap=snap;
            columns=plan.entrySet().iterator();hash=Long.hashCode(source.getLevel().getSeed());
        }
    }
    private static final Map<ServerLevel,Job> JOBS=new IdentityHashMap<>();

    private static LevelChunk loaded(ServerLevel l,int x,int z){
        LevelChunk chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);
        if(chunk==null)throw new IllegalArgumentException("请靠近河口并等区块加载完成，未加载位置 "+x+" "+z);
        return chunk;
    }

    // Natural crust in this pack often spans the entire beach. It is included in the preview.
    private static boolean salt(BlockState s){
        var id=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock());
        return id.getNamespace().equals("vintagedelight") && (id.getPath().equals("salt")||id.getPath().equals("salt_block"));
    }

    private static boolean beach(BlockState s){
        var id=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock());
        if(id.getNamespace().equals("farmersdelight") && (id.getPath().equals("sandy_shrub") || id.getPath().startsWith("wild_")))return true;
        if(s.is(net.minecraft.tags.BlockTags.FLOWERS)||s.is(net.minecraft.tags.BlockTags.LEAVES)
                ||s.is(Blocks.TALL_GRASS)||s.is(Blocks.FERN)||s.is(Blocks.LARGE_FERN)||s.is(Blocks.SUGAR_CANE)
                ||s.is(Blocks.GRANITE)||s.is(Blocks.DIORITE)||s.is(Blocks.TUFF)||s.is(Blocks.DEEPSLATE)
                ||s.is(Blocks.MUD)||s.is(Blocks.COARSE_DIRT)||s.is(Blocks.TALL_SEAGRASS))return true;
        return s.is(Blocks.SAND)||s.is(Blocks.GRAVEL)||s.is(Blocks.SANDSTONE)||s.is(Blocks.CLAY)
                ||s.is(Blocks.ANDESITE)||s.is(Blocks.DIRT)||s.is(Blocks.GRASS_BLOCK)||s.is(Blocks.STONE)||s.is(Blocks.GRASS)
                ||s.is(Blocks.SEAGRASS)||s.is(Blocks.DEAD_BUSH)||salt(s);
    }

    private static void guard(ServerLevel l,BlockPos pos,BlockState s,boolean pebble){
        if((!pebble&&!beach(s))||s.hasBlockEntity()||CampaignRoadGround.inBuiltTown(l,pos)
                ||CampaignRoads.placedByRoads(l,pos,s)||CampaignVillages.owns(l,pos)||CampaignProtection.locked(l,pos))
            throw new IllegalArgumentException("有建筑、保护或未知方块，停止于 "+pos.toShortString());
    }

    public static int plan(CommandSourceStack source,String confirm){
        ServerLevel l=source.getLevel();
        try{
            var snap=TerrainWorldSnapshot.capture(l.getServer(),l.getSeed());
            if(l.dimension()!=Level.OVERWORLD||snap==null||snap.guide()==null||snap.guide().version!=3||snap.table()==null)
                throw new IllegalArgumentException("仅用于旧 V3 大陆主世界");
            if(JOBS.containsKey(l))throw new IllegalArgumentException("已有疏通任务正在执行");
            var eye=source.getPosition();
            var columns=EstuaryRoute.cut(snap.guide(),eye.x,eye.z,(x,z)->{
                var c=loaded(l,x,z);
                return c.getBlockState(new BlockPos(x,62,z)).is(Blocks.WATER)
                        &&c.getBlockState(new BlockPos(x,63,z)).isAir();
            });
            JOBS.put(l,new Job(source,confirm,columns,snap));
            source.sendSuccess(()->Component.literal("正在逐段核对完整河宽与海床，请留在河口附近"),false);
            return 1;
        }catch(IllegalArgumentException e){
            source.sendFailure(Component.literal(e.getMessage()));return 0;
        }
    }

    // Survey the complete fan before touching the first block. Dense beaches can be hundreds
    // of thousands of cells, so neither the preview nor its second validation runs in one tick.
    private static void survey(ServerLevel l,Job job,long start){
        for(int n=0;n<96 && job.columns.hasNext();n++){
            var entry=job.columns.next();
            int x=entry.getKey().x(),z=entry.getKey().z();
            LevelChunk c=loaded(l,x,z);
            int top=c.getHeight(Heightmap.Types.WORLD_SURFACE,x&15,z&15);
            if(top>86 || top<62 || job.snap.table().distance(x,z)>com.yourname.radaraddon.worldgen.continent.ContinentRegion.INNER
                    || !l.getWorldBorder().isWithinBounds(new BlockPos(x,62,z)))
                throw new IllegalArgumentException("超出海滩或战区范围 "+x+" "+z);
            for(int y=top;y>entry.getValue();y--){
                BlockPos p=new BlockPos(x,y,z);
                BlockState s=c.getBlockState(p);
                if(s.is(Blocks.WATER)||s.isAir()&&y>62)continue;
                if(y<=60 && s.is(net.minecraftforge.common.Tags.Blocks.ORES))break;
                // V3's loose shore pebbles are also ordinary slabs. Restrict them to the
                // natural shore, with no waterlogging, road, claim or structure above them.
                boolean pebble=y==top && s.is(Blocks.COBBLESTONE_SLAB) && s.getFluidState().isEmpty()
                        && s.getValue(net.minecraft.world.level.block.SlabBlock.TYPE)==net.minecraft.world.level.block.state.properties.SlabType.BOTTOM
                        && com.yourname.radaraddon.worldgen.continent.ContinentNaturalSurface.ground(c.getBlockState(p.below()));
                guard(l,p,s,pebble);
                if(salt(s))job.crust++;
                if(y==62)job.blocked=true;
                job.edits.add(new Edit(p,s,(y>62?Blocks.AIR:Blocks.WATER).defaultBlockState()));
                job.hash=31*(31*job.hash+p.hashCode())+Block.getId(s);
                job.minX=Math.min(job.minX,x);job.minZ=Math.min(job.minZ,z);
                job.maxX=Math.max(job.maxX,x);job.maxZ=Math.max(job.maxZ,z);
                if(job.edits.size()>900000)throw new IllegalArgumentException("河口过大，已取消");
            }
            if(System.nanoTime()-start>=1_000_000L)return;
        }
        if(job.columns.hasNext())return;
        if(!job.blocked)throw new IllegalArgumentException("未发现阻塞海面的沙带");
        String code=Integer.toHexString(job.hash);
        if(job.confirm==null){
            JOBS.remove(l);
            String summary="全宽预览，尚未修改。X "+job.minX+"…"+job.maxX+" Z "+job.minZ+"…"+job.maxZ
                    +"，共 "+job.edits.size()+" 格，含盐层 "+job.crust+" 格。天然材料及露天圆石半砖可能是玩家放置的，请备份并检查。执行 /campaign estuary open "+code;
            job.source.sendSuccess(()->Component.literal(summary).withStyle(style->style.withClickEvent(
                    new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.SUGGEST_COMMAND,
                            "/campaign estuary open "+code))),false);
        }else{
            if(!code.equals(job.confirm))throw new IllegalArgumentException("预览已变化，请重新预览");
            job.writing=true;
            job.source.sendSuccess(()->Component.literal("开始全宽疏通，请留在附近"),true);
        }
    }

    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event){
        if(event.phase!=TickEvent.Phase.END||!(event.level instanceof ServerLevel l))return;
        Job job=JOBS.get(l);
        if(job==null)return;
        try{
            long start=System.nanoTime();
            if(!job.snap.isCurrent())throw new IllegalArgumentException("地形数据已变更");
            if(!job.writing){survey(l,job,start);return;}
            for(int i=0;i<96&&!job.edits.isEmpty();i++){
                Edit e=job.edits.remove();
                BlockPos p=e.pos;
                BlockState now=loaded(l,p.getX(),p.getZ()).getBlockState(p);
                if(now==e.after || now.is(Blocks.WATER) && e.after.isAir() && p.getY()==63)continue;
                if(now!=e.before)throw new IllegalArgumentException("方块发生变化 "+p.toShortString());
                guard(l,p,now,now.is(Blocks.COBBLESTONE_SLAB));
                if(!l.setBlock(p,e.after,Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE|Block.UPDATE_SUPPRESS_DROPS))
                    throw new IllegalArgumentException("写入失败 "+p.toShortString());
                if(p.getY()==63 && e.after.isAir()){
                    for(var d:net.minecraft.core.Direction.Plane.HORIZONTAL){
                        BlockPos q=p.relative(d);
                        var near=l.getChunkSource().getChunkNow(q.getX()>>4,q.getZ()>>4);
                        if(near!=null && near.getBlockState(q).is(Blocks.WATER))
                            l.scheduleTick(q,net.minecraft.world.level.material.Fluids.WATER,5);
                    }
                }
                if(System.nanoTime()-start>=1_000_000)break;
            }
            if(job.edits.isEmpty()){
                JOBS.remove(l);
                job.source.sendSuccess(()->Component.literal("河口疏通完成"),true);
            }
        }catch(IllegalArgumentException e){
            JOBS.remove(l);
            job.source.sendFailure(Component.literal((job.writing?"疏通中断，保留已完成部分。":"检查中止，未改动。")+e.getMessage()));
        }
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event){
        if(event.getLevel() instanceof ServerLevel l)JOBS.remove(l);
    }
}
