package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.TacticalBuildingScorer;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.minecraftforge.registries.ForgeRegistries;

/** Only alter replaceable air or the natural top layer; never excavate a structure. */
public final class FieldWorks {
    private record Change(int town,int side,BlockState before,BlockState after){}
    private record Cell(BlockPos pos,int bag){}
    private static final Map<ServerLevel,Map<BlockPos,Change>> edits=new WeakHashMap<>();
    private final ArrayDeque<Cell> todo=new ArrayDeque<>();
    private int builder;
    private long next,again;
    private Direction front;
    private BlockPos anchor;
    static boolean bag(BlockState state){
        var id=ForgeRegistries.BLOCKS.getKey(state.getBlock());
        return id!=null && "radaraddon".equals(id.getNamespace()) && id.getPath().startsWith("sandbag_");
    }
    private boolean trench;

    private static boolean soil(BlockState b){
        return b.is(Blocks.GRASS_BLOCK) || b.is(Blocks.DIRT) || b.is(Blocks.SAND);
    }
    private static boolean allowed(ServerLevel l,SoldierMob m,BlockPos p){
        return l.hasChunkAt(p) && l.getWorldBorder().isWithinBounds(p)
            && net.minecraftforge.event.ForgeEventFactory.getMobGriefingEvent(l,m)
            && l.getBlockEntity(p)==null;
    }
    void stop(){todo.clear();}
    boolean working(SoldierMob m){return !todo.isEmpty() && builder==m.getId();}
    void build(ServerLevel l,SoldierMob m,int town,Vec3 toward,long now){
        if(now<next || !m.onGround())return;
        var changes=edits.computeIfAbsent(l,k->new HashMap<>());
        if(changes.size()>=256){stop();return;}
        if(todo.isEmpty()){
            if(now<again)return;
            again=now+600;
            anchor=m.blockPosition();
            if(TacticalBuildingScorer.reserved(town,anchor.getX(),anchor.getZ()) || !allowed(l,m,anchor))return;
            Vec3 delta=toward.subtract(m.position());
            front=Direction.getNearest(delta.x,0,delta.z);
            if(!front.getAxis().isHorizontal())return;
            Direction side=front.getClockWise();
            int width=(m.squad()&1)+1;
            trench=true;
            for(int x=-width;x<=width;x++)for(int z=0;z<2;z++){
                BlockPos p=anchor.relative(front,z).relative(side,x);
                if(TacticalBuildingScorer.reserved(town,p.getX(),p.getZ()) || !l.hasChunkAt(p)
                    || !l.getBlockState(p).isAir() || !l.getBlockState(p.above()).isAir()
                    || !l.getBlockState(p.below()).isFaceSturdy(l,p.below(),Direction.UP))return;
                trench&=soil(l.getBlockState(p.below())) && soil(l.getBlockState(p.below(2)));
            }
            builder=m.getId();
            for(int x=1-width;x<width;x++)if(trench)todo.add(new Cell(anchor.relative(side,x).below(),0));
            for(int x=-width;x<=width;x++){
                BlockPos p=anchor.relative(side,x);
                todo.add(new Cell(p.relative(front),trench?22:23));
                if(Math.abs(x)==width)todo.add(new Cell(p,24));
            }
        }
        if(m.getId()!=builder || m.distanceToSqr(Vec3.atCenterOf(anchor))>10){stop();return;}
        next=now+18;
        Cell cell=todo.remove();
        BlockPos p=cell.pos;
        if(!allowed(l,m,p) || changes.containsKey(p) || m.distanceToSqr(Vec3.atCenterOf(p))>12)return;
        BlockState old=l.getBlockState(p),put;
        if(cell.bag==0){
            if(!soil(old) || !soil(l.getBlockState(p.below())) || !l.getBlockState(p.above()).isAir()){stop();return;}
            put=Blocks.AIR.defaultBlockState();
        }else{
            if(!old.isAir() || !l.getBlockState(p.below()).isFaceSturdy(l,p.below(),Direction.UP)
                    || !l.noCollision(new AABB(p)) || !l.getEntities(m,new AABB(p)).isEmpty()
                    || m.getBoundingBox().intersects(new AABB(p)))return;
            Block block=ForgeRegistries.BLOCKS.getValue(new ResourceLocation("radaraddon","sandbag_"+cell.bag));
            if(block==null || block==Blocks.AIR)return;
            put=block.defaultBlockState();
            Vec3 eye=Vec3.atBottomCenterOf(anchor).add(0,trench?.62:1.62,0);
            Vec3 axis=Vec3.atLowerCornerOf(front.getNormal()).scale(6);
            for(int i=-1;i<=1;i++){
                Vec3 end=eye.add(axis.yRot((float)Math.toRadians(25*i)));
                if(put.getCollisionShape(l,p).clip(eye,end,p)!=null)return;
            }
        }
        if(!l.setBlock(p,put,3))return;
        changes.put(p,new Change(town,m.side(),old,put));
        m.swing(InteractionHand.MAIN_HAND);
        var sound=(cell.bag==0?old:put).getSoundType();
        l.playSound(null,p,cell.bag==0?sound.getBreakSound():sound.getPlaceSound(),SoundSource.BLOCKS,.7f,1f);
    }
    static BlockPos obstruction(ServerLevel l,SoldierMob m,Vec3 goal,boolean distant){
        var changes=edits.get(l);
        if(changes==null || changes.isEmpty())return null;
        Vec3 start=m.position().add(0,.4,0);
        Vec3 dir=goal.subtract(start).multiply(1,0,1).normalize();
        for(int i=1;i<=(distant?48:2);i++){
            BlockPos p=BlockPos.containing(start.add(dir.scale(i)));
            Change c=changes.get(p);
            if(c==null || c.side==m.side() || c.after.isAir() || !l.hasChunkAt(p) || !l.getBlockState(p).is(c.after.getBlock()))continue;
            if(!distant && allowed(l,m,p)){
                m.swing(InteractionHand.MAIN_HAND);
                if(l.destroyBlock(p,false,m))changes.remove(p);
            }
            return p;
        }
        return null;
    }
    public static void finish(ServerLevel l,int town){
        var changes=edits.get(l);
        if(changes==null)return;
        changes.entrySet().removeIf(e->{
            Change c=e.getValue();BlockPos p=e.getKey();
            if(c.town!=town)return false;
            if(l.hasChunkAt(p) && l.getBlockState(p)==c.after
                    && (!c.after.isAir() || l.getEntities((net.minecraft.world.entity.Entity)null,new AABB(p)).isEmpty()))
                l.setBlock(p,c.before,3);
            return true;
        });
    }
}
