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
    private record Job(CommandSourceStack source,ArrayDeque<Edit> edits){}
    private static final Map<ServerLevel,Job> JOBS=new IdentityHashMap<>();

    private static LevelChunk loaded(ServerLevel l,int x,int z){
        LevelChunk chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);
        if(chunk==null)throw new IllegalArgumentException("请靠近沙带并等区块加载完成");
        return chunk;
    }

    // Natural crust in this pack often spans the entire beach. It is included in the preview.
    private static boolean salt(BlockState s){
        var id=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock());
        return id.getNamespace().equals("vintagedelight") && (id.getPath().equals("salt")||id.getPath().equals("salt_block"));
    }

    private static boolean beach(BlockState s){
        return s.is(Blocks.SAND)||s.is(Blocks.GRAVEL)||s.is(Blocks.SANDSTONE)||s.is(Blocks.CLAY)
                ||s.is(Blocks.ANDESITE)||s.is(Blocks.DIRT)||s.is(Blocks.GRASS_BLOCK)||s.is(Blocks.STONE)||s.is(Blocks.GRASS)
                ||s.is(Blocks.SEAGRASS)||s.is(Blocks.DEAD_BUSH)||salt(s);
    }

    private static void guard(ServerLevel l,BlockPos pos,BlockState s){
        if(!beach(s)||s.hasBlockEntity()||CampaignRoadGround.inBuiltTown(l,pos)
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
            ArrayDeque<Edit> edits=new ArrayDeque<>();
            int minX=Integer.MAX_VALUE,minZ=minX,maxX=Integer.MIN_VALUE,maxZ=maxX;
            int hash=Long.hashCode(l.getSeed());
            boolean blocked=false;
            int crust=0;
            for(var entry:columns.entrySet()){
                int x=entry.getKey().x(),z=entry.getKey().z();
                LevelChunk c=loaded(l,x,z);
                int top=c.getHeight(Heightmap.Types.WORLD_SURFACE,x&15,z&15);
                if(top>69 || top<62 || snap.table().distance(x,z)>com.yourname.radaraddon.worldgen.continent.ContinentRegion.INNER || !l.getWorldBorder().isWithinBounds(new BlockPos(x,62,z)))
                    throw new IllegalArgumentException("超出低矮海滩或战区范围，已取消 "+x+" "+z);
                for(int y=top;y>entry.getValue();y--){
                    BlockPos p=new BlockPos(x,y,z);
                    BlockState s=c.getBlockState(p);
                    if(s.is(Blocks.WATER)||s.isAir()&&y>62)continue;
                    if(y<=60 && s.is(net.minecraftforge.common.Tags.Blocks.ORES))break;
                    guard(l,p,s);
                    if(salt(s))crust++;
                    if(y==62)blocked=true;
                    edits.add(new Edit(p,s,(y>62?Blocks.AIR:Blocks.WATER).defaultBlockState()));
                    hash=31*(31*hash+p.hashCode())+Block.getId(s);
                    minX=Math.min(minX,x);minZ=Math.min(minZ,z);maxX=Math.max(maxX,x);maxZ=Math.max(maxZ,z);
                    if(edits.size()>24000)throw new IllegalArgumentException("所需改动超过 24000 格，已取消");
                }
            }
            if(!blocked)throw new IllegalArgumentException("未发现阻塞海面的沙带");
            String code=Integer.toHexString(hash);
            if(confirm==null){
                String summary="预览，尚未修改。范围 X "+minX+"…"+maxX+" Z "+minZ+"…"+maxZ+"，共 "+edits.size()
                        +" 格，含盐层 "+crust+" 格。无法识别玩家铺的天然材料，请确认已备份并检查范围。执行 /campaign estuary open "+code;
                source.sendSuccess(()->Component.literal(summary).withStyle(style->style.withClickEvent(
                        new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.SUGGEST_COMMAND,
                                "/campaign estuary open "+code))),false);
            }else{
                if(!code.equals(confirm))throw new IllegalArgumentException("预览已变化，请重新预览");
                JOBS.put(l,new Job(source,edits));
                source.sendSuccess(()->Component.literal("开始逐段疏通，请留在附近"),true);
            }
            return edits.size();
        }catch(IllegalArgumentException e){
            source.sendFailure(Component.literal(e.getMessage()));return 0;
        }
    }

    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event){
        if(event.phase!=TickEvent.Phase.END||!(event.level instanceof ServerLevel l))return;
        Job job=JOBS.get(l);
        if(job==null)return;
        try{
            long start=System.nanoTime();
            for(int i=0;i<96&&!job.edits.isEmpty();i++){
                Edit e=job.edits.remove();
                BlockPos p=e.pos;
                BlockState now=loaded(l,p.getX(),p.getZ()).getBlockState(p);
                if(now==e.after || now.is(Blocks.WATER) && e.after.isAir() && p.getY()==63)continue;
                if(now!=e.before)throw new IllegalArgumentException("方块发生变化 "+p.toShortString());
                guard(l,p,now);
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
            job.source.sendFailure(Component.literal("疏通中断，保留已完成部分。"+e.getMessage()));
        }
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event){
        if(event.getLevel() instanceof ServerLevel l)JOBS.remove(l);
    }
}
