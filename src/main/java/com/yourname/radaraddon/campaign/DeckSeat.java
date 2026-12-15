package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.coordination.*;
import com.yourname.radaraddon.campaign.soldier.FriendlySoldier;
import com.yourname.radaraddon.crew.CrewContent;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.*;
import com.yourname.radaraddon.campaign.soldier.SoldierMob;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class DeckSeat extends Entity {
    private static final EntityDataAccessor<Integer> FRAME=SynchedEntityData.defineId(DeckSeat.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DESCENT=SynchedEntityData.defineId(DeckSeat.class,EntityDataSerializers.INT);
    private BlockPos rope;
    private long slideAt;
    private boolean sliding;
    private long ship,until;
    public int descent(){return entityData.get(DESCENT);}
    int lane(BlockPos origin){return spot.base().getZ()>=origin.getZ()-3?0:1;}
    boolean onLine(){return rope!=null;}
    boolean inAircraft(long id){return cabin && ship==id && isAlive() && isVehicle();}
    void rappel(BlockPos anchor,long start){
        if(rope!=null || exiting)return;
        rope=anchor;slideAt=start;
    }
    public static boolean arrive(ServerLevel l,long ship,BlockPos origin,SoldierMob s,int row){
        Object body=VsPhysics.loadedShipById(l,ship);
        if(body==null || row<0 || row>=6)return false;
        AirLift cabin=new AirLift(ship);cabin.origin=origin;
        DeckSpot spot=cabin.seat(l,body,row);
        BlockPos anchor=CabinRopes.anchor(origin,row<3?0:1);
        if(spot==null || CabinRopes.feet(l,CabinRopes.line(l,body,anchor),s)==null)return false;
        Vec3 at=spot.top(body);
        if(!CampaignIntel.inWorld(at))return false;
        s.setPos(at);
        if(!l.addFreshEntity(s))return false;
        DeckSeat seat=inCabin(l,ship,spot,s,at);
        if(seat==null){s.discard();return false;}
        seat.rappel(anchor,l.getGameTime()+4+row%3*24);
        return true;
    }

    static DeckSeat inCabin(ServerLevel l,long ship,DeckSpot spot,LivingEntity s,Vec3 at){
        DeckSeat seat=mount(l,ship,spot,s,at);
        if(seat!=null){
            seat.cabin=true;
            seat.entityData.set(FRAME,MarchPath.CLIMB);
        }
        return seat;
    }
    private DeckSpot spot;
    private Vec3 ground;
    private boolean exiting,cabin;
    static DeckSeat boardCabin(ServerLevel l,long ship,DeckSpot spot,FriendlySoldier s,Vec3 ground){
        DeckSeat seat=mount(l,ship,spot,s,ground);
        if(seat!=null)seat.cabin=true;
        return seat;
    }
    private int previous;
    private long exitAttempt,exitStarted;
    public DeckSeat(EntityType<? extends DeckSeat> type,Level l){
        super(type,l);noPhysics=true;setNoGravity(true);
    }
    static DeckSeat mount(ServerLevel l,long ship,DeckSpot spot,LivingEntity s,Vec3 ground){
        if(!(s instanceof SoldierMob))return null;
        DeckSeat seat=new DeckSeat(CrewContent.DECK,l);
        seat.ship=ship;seat.spot=spot;seat.ground=ground;seat.setPos(ground);
        seat.renew();
        if(s instanceof Mob mob)mob.getNavigation().stop();
        if(!l.addFreshEntity(seat))return null;
        if(!s.startRiding(seat,true)){seat.discard();return null;}
        return seat;
    }
    void renew(){until=level().getGameTime()+20;}
    void release(){until=-1;}
    boolean descending(){return exiting;}
    boolean occupies(DeckSpot slot){return slot.equals(spot);}
    boolean seated(){return !exiting && entityData.get(FRAME)==MarchPath.CLIMB;}
    @Override protected void defineSynchedData(){entityData.define(FRAME,0);entityData.define(DESCENT,0);}
    @Override protected boolean canAddPassenger(Entity e){return e instanceof SoldierMob && !isVehicle();}
    @Override public double getPassengersRidingOffset(){return 0;}
    @Override protected void positionRider(Entity e,Entity.MoveFunction move){
        if(!hasPassenger(e))return;
        move.accept(e,getX(),getY(),getZ());
        e.fallDistance=0;
        if(e instanceof SoldierMob s){
            s.setYRot(getYRot());s.setYBodyRot(getYRot());s.setYHeadRot(getYRot());
        }
    }
    public float progress(float partial){
        return (previous+(entityData.get(FRAME)-previous)*partial)/MarchPath.CLIMB;
    }
    @Override public void tick(){
        super.tick();
        previous=entityData.get(FRAME);
        if(!(level() instanceof ServerLevel l))return;
        if(!(getFirstPassenger() instanceof LivingEntity s) || !s.isAlive()){discard();return;}
        Object body=VsPhysics.loadedShipById(l,ship);
        Vec3 top=body==null || spot==null?null:spot.top(body);
        if(rope!=null && descend(l,body,s,top))return;
        if(!CampaignIntel.inWorld(top) || top.distanceToSqr(position())>144){
            Vec3 safe=DeckSpot.ground(l,position(),new Vec3(1,0,0),s,true);
            if(safe!=null)leave(s,safe);
            else if(cabin){
                Vec3 down=position().add(0,-.25,0);
                if(l.noCollision(s,DeckSpot.space(down)) && down.y>l.getMinBuildHeight()+1)setPos(down);
                else if(tickCount>60)leave(s,position());
            }else if(tickCount>60)leave(s,position());
            return;
        }
        Vec3 out=spot.normal(body);
        if(!exiting && l.getGameTime()>=exitAttempt && (l.getGameTime()>until || !cabin && tickCount%10==0 && !validRoof(l,body))){
            exitAttempt=l.getGameTime()+10;
            Vec3 at=cabin?AirLift.step(l,top,out,s,true):DeckSpot.ground(l,top,out,s,true);
            if(at!=null){ground=at;exiting=true;exitStarted=l.getGameTime();}
        }
        // A direct manual order can move the vehicle while the passenger is stepping down.
        // Detach at the last safe landing rather than dragging the rider between two frames.
        if(exiting && top.distanceToSqr(ground)>64 && l.noCollision(s,DeckSpot.space(ground))){
            leave(s,ground);return;
        }
        int frame=Math.max(0,Math.min(MarchPath.CLIMB,previous+(exiting?-1:1)));
        if(exiting && frame==0){
            Vec3 check=com.yourname.radaraddon.crew.CrewSeats.stand(l,ground.x,ground.y,ground.z);
            if(cabin && !ground.equals(check))check=CabinRopes.floor(l,ground);
            if(ground.equals(check) && l.noCollision(s,DeckSpot.space(ground)) && l.getEntities(s,DeckSpot.space(ground),e->e instanceof LivingEntity).isEmpty()){
                leave(s,ground);return;
            }
            Vec3 free=cabin?AirLift.step(l,top,out,s,true):DeckSpot.ground(l,top,out,s,true);
            if(free!=null && (!cabin || l.getGameTime()-exitStarted<=60))ground=free;
            else if(cabin && l.getGameTime()-exitStarted>60){
                // Reverse the animation back to the cabin so the pilot can try another stop.
                exiting=false;exitAttempt=l.getGameTime()+40;renew();
            }
            return;
        }
        entityData.set(FRAME,frame);
        float t=frame/(float)MarchPath.CLIMB;
        if(ground==null || frame==MarchPath.CLIMB)setPos(top);
        else {
            Vec3 v=ground.lerp(top,DeckMotion.cross(t));
            double y=ground.y+(top.y-ground.y)*DeckMotion.lift(t)+.12*Math.sin(Math.PI*DeckMotion.cross(t));
            setPos(v.x,y,v.z);
        }
        setYRot((float)Math.toDegrees(Math.atan2(-out.x,out.z))+180*(1-DeckMotion.turn(t)));
    }
    private boolean validRoof(ServerLevel l,Object body){
        if(!(VsPhysics.shipLevel(l,body) instanceof ServerLevel yard))return false;
        var st=com.yourname.radaraddon.world.LoadedBlocks.state(yard,spot.base());
        return st!=null && st.isFaceSturdy(yard,spot.base(),Direction.UP);
    }
    private boolean descend(ServerLevel l,Object body,LivingEntity s,Vec3 top){
        long now=l.getGameTime();
        if(now<slideAt && body!=null && top!=null){
            setPos(top);renew();return true;
        }
        var line=body==null?null:CabinRopes.line(l,body,rope);
        Vec3 at=CabinRopes.feet(l,line,s);
        if(!sliding && at==null){
            if(now-slideAt<30 && top!=null){setPos(top);return true;}
            rope=null;entityData.set(DESCENT,0);
            if(cabin && top!=null){
                setPos(top);entityData.set(FRAME,MarchPath.CLIMB);renew();return true;
            }
            release();return false;
        }
        if(!sliding){
            int frame=(int)(now-slideAt);
            Vec3 lip=line.top.add(0,-1.88,0);
            if(frame<14 && top!=null){
                double t=frame/14.;
                setPos(top.lerp(lip,t*t*(3-2*t)));
                entityData.set(FRAME,(int)(MarchPath.CLIMB*(1-t)));
                entityData.set(DESCENT,1+frame);return true;
            }
            sliding=true;ground=at;
        }
        if(at!=null && at.distanceToSqr(ground)<9)ground=at;
        double drop=Math.max(0,getY()-ground.y);
        if(drop<.22){
            Vec3 free=DeckSpot.ground(l,ground,new Vec3(1,0,0),s,true);
            if(l.noCollision(s,DeckSpot.space(ground)) && l.getEntities(s,DeckSpot.space(ground),e->e instanceof LivingEntity).isEmpty())
                leave(s,ground);
            else if(free!=null)leave(s,free);
            else if(now-slideAt>240)leave(s,position());
            return true;
        }
        double v=Math.min(.43,Math.max(.12,drop*.19));
        Vec3 next=new Vec3(ground.x,Math.max(ground.y,getY()-v),ground.z);
        if(!l.noCollision(s,DeckSpot.space(next))){
            Vec3 safe=DeckSpot.ground(l,position(),new Vec3(1,0,0),s,true);
            if(safe!=null)leave(s,safe);
            else if(now-slideAt>240)leave(s,position());
            return true;
        }
        setPos(next);entityData.set(DESCENT,drop<1.6?100:16+tickCount%24);
        return true;
    }
    private void leave(LivingEntity s,Vec3 at){
        s.stopRiding();
        s.setPos(at);
        s.setDeltaMovement(Vec3.ZERO);s.fallDistance=0;discard();
    }
    @Override protected void addAdditionalSaveData(CompoundTag tag){
        tag.putLong("Vehicle",ship);
        if(cabin)tag.putBoolean("Cabin",true);
        if(spot!=null){tag.putLong("Deck",spot.base().asLong());tag.putInt("Side",spot.outward().get3DDataValue());}
    }
    @Override protected void readAdditionalSaveData(CompoundTag tag){
        ship=tag.getLong("Vehicle");
        cabin=tag.getBoolean("Cabin");
        spot=new DeckSpot(BlockPos.of(tag.getLong("Deck")),Direction.from3DDataValue(tag.getInt("Side")));
        entityData.set(FRAME,MarchPath.CLIMB);release();
    }
}
