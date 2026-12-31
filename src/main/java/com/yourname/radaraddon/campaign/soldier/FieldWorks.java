package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.TacticalBuildingScorer;
import java.util.*;
import java.util.function.IntPredicate;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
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
@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid="radaraddon")
public final class FieldWorks {
    private record Change(int town,int side,BlockState before,BlockState after,int platformSquad){}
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
        changes.put(p,new Change(town,m.side(),old,put,-1));
        m.swing(InteractionHand.MAIN_HAND);
        var sound=(cell.bag==0?old:put).getSoundType();
        l.playSound(null,p,cell.bag==0?sound.getBreakSound():sound.getPlaceSound(),SoundSource.BLOCKS,.7f,1f);
    }
    // Half-block units. Never build for an already clear line, or settle for a blocked flank.
    static int rise(IntPredicate room,IntPredicate clear) {
        if(clear.test(0))return 0;
        for(int height=1;height<=2;height++){
            if(!room.test(height))return 0;
            if(clear.test(height))return height;
        }
        return 0;
    }

    private static boolean passage(ServerLevel l,BlockPos p){
        for(Direction d:Direction.Plane.HORIZONTAL){
            BlockPos q=p.relative(d);
            for(int y=-1;y<=1;y++){
                Block b=l.getBlockState(q.above(y)).getBlock();
                if(b instanceof DoorBlock || b instanceof StairBlock || b instanceof TrapDoorBlock
                        || b instanceof FenceGateBlock)return true;
            }
        }
        return l.getBlockState(p.below()).getBlock() instanceof StairBlock;
    }

    static boolean trenchPost(SoldierMob m,SoldierSquad squad){
        return squad!=null && squad.id==m.squad() && m.front!=null && m.front.posted(m)
                && m.front.squad(m)==squad;
    }
    static boolean onStep(ServerLevel l,SoldierMob m){
        var changes=edits.get(l);
        if(changes==null)return false;
        for(int y=0;y<=1;y++){
            Change c=changes.get(m.blockPosition().below(y));
            if(c!=null && c.platformSquad==m.squad())return true;
        }
        return false;
    }
    // A recessed post can have an earthen side step. Require an actual timber walk
    // in the same cross section before permitting a temporary platform there.
    private static boolean boards(ServerLevel l,BlockPos feet){
        for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++){
            if(dx!=0 && dz!=0)continue;
            var b=l.getBlockState(feet.offset(dx,-1,dz));
            if(b.is(Blocks.SPRUCE_PLANKS) || b.is(Blocks.DARK_OAK_PLANKS))return true;
        }
        return false;
    }
    boolean platform(ServerLevel l,SoldierMob m,int town,Vec3 threat,long now,double distance){
        boolean trenchPost=m.front!=null && m.front.posted(m);
        if(m.front!=null && !trenchPost || town<0 && !trenchPost || threat==null || m.squad()<0 || !m.onGround() || m.isPassenger() || m.isInWater()
                || working(m) || m.bleedingOut() || m.traverse.active())return false;
        if(trenchPost)town=-1;
        BlockPos p=m.blockPosition();
        if(Math.abs(m.getY()-p.getY())>.001 || !allowed(l,m,p) || !l.getBlockState(p).isAir()
                || !SoldierGrenadeWorld.loaded(l,m.position(),m.position(),2)
                || trenchPost && !boards(l,p)
                || !l.getBlockState(p.below()).isFaceSturdy(l,p.below(),Direction.UP) || passage(l,p))return false;
        var changes=edits.computeIfAbsent(l,k->new HashMap<>());
        var prior=changes.get(p);
        if(prior!=null && (prior.town!=town || !prior.after.isAir()))return false;
        var base=changes.get(p.below());
        if(base!=null && base.platformSquad>=0 || changes.size()>=256)return false;
        int count=0;
        for(Change c:changes.values())
            if(c.town==town && c.side==m.side() && c.platformSquad==m.squad() && ++count>=2)return false;

        Vec3 eye=m.position().add(0,1.62,0),delta=threat.subtract(eye);
        double range=delta.horizontalDistance();
        if(!(range>=2) || !SoldierGrenadeWorld.loaded(l,eye,eye.add(delta.scale(Math.min(1,6/range))),4)
                || !SoldierPathBudget.ray(now,1,distance))return false;
        var obstruction=WorldShipRayClip.clip(l,eye,eye.add(delta.scale(Math.min(1,3/range))),0);
        if(obstruction==null || obstruction.miss() || obstruction.shipId()!=0 || obstruction.blockPos()==null)return false;
        var standing=SoldierTraverse.clearance(m.getType().getDimensions(),m.position());
        if(!l.getEntities(m,new AABB(p).minmax(standing.expandTowards(0,1,0))).isEmpty())return false;
        double fraction=Math.min(1,6/range);
        int h=rise(i->l.noCollision(m,standing.expandTowards(0,i*.5,0)),i->{
            if(i==0)return false; // Centre ray already hit the near wall.
            if(!SoldierPathBudget.ray(now,trenchPost?1:3,distance))return false;
            Vec3 high=eye.add(0,i*.5,0),axis=threat.subtract(high).scale(fraction);
            for(int side=trenchPost?0:-1;side<=(trenchPost?0:1);side++){
                var ray=WorldShipRayClip.clip(l,high,high.add(axis.yRot((float)Math.toRadians(25*side))),0);
                if(ray==null || !ray.miss())return false;
            }
            return true;
        });
        if(h==0)return false;
        BlockState put=h==1?Blocks.OAK_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE,SlabType.BOTTOM)
                :Blocks.OAK_PLANKS.defaultBlockState();
        BlockState before=prior==null?l.getBlockState(p):prior.before;
        if(!l.setBlock(p,put,3))return false;
        changes.put(p,new Change(town,m.side(),before,put,m.squad()));
        if(trenchPost)m.getNavigation().stop();
        m.setPos(m.getX(),p.getY()+h*.5,m.getZ());
        m.resetFallDistance();
        m.swing(InteractionHand.MAIN_HAND);
        l.playSound(null,p,put.getSoundType().getPlaceSound(),SoundSource.BLOCKS,.6f,1f);
        return true;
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
    // Do not load chunks to restore a step. Keep its original block until that column returns.
    private static final Map<ServerLevel,Map<BlockPos,Change>> pending=new WeakHashMap<>();
    private static boolean restore(ServerLevel l,BlockPos p,Change c){
        if(!l.hasChunkAt(p))return false;
        if(l.getBlockState(p)!=c.after)return true;
        if(!c.before.isAir() && !l.getEntities((net.minecraft.world.entity.Entity)null,new AABB(p)).isEmpty())return false;
        return l.setBlock(p,c.before,3);
    }

    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void retry(net.minecraftforge.event.TickEvent.LevelTickEvent e){
        if(e.phase!=net.minecraftforge.event.TickEvent.Phase.END || !(e.level instanceof ServerLevel l)
                || pending.isEmpty() || l.getGameTime()%20!=0)return;
        var work=pending.get(l);
        if(work==null)return;
        work.entrySet().removeIf(change->restore(l,change.getKey(),change.getValue()));
        if(work.isEmpty())pending.remove(l);
    }

    static void finishTrench(ServerLevel l,int base,int count){
        finish(l,-1,base,count);
    }
    public static void finish(ServerLevel l,int town){finish(l,town,0,0);}
    private static void finish(ServerLevel l,int town,int base,int count){
        var changes=edits.get(l);
        if(changes==null)return;
        changes.entrySet().removeIf(e->{
            Change c=e.getValue();BlockPos p=e.getKey();
            if(c.town!=town || count>0 && (c.platformSquad<base || c.platformSquad>=base+count))return false;
            if(!restore(l,p,c))pending.computeIfAbsent(l,k->new HashMap<>()).put(p,c);
            return true;
        });
    }
}
