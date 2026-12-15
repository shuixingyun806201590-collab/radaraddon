package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.coordination.*;
import com.yourname.radaraddon.campaign.soldier.FriendlySoldier;
import com.yourname.radaraddon.crew.CrewContent;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class DeckSeat extends Entity {
    private static final EntityDataAccessor<Integer> FRAME=SynchedEntityData.defineId(DeckSeat.class,EntityDataSerializers.INT);
    private long ship,until;
    private DeckSpot spot;
    private Vec3 ground;
    private boolean exiting,cabin;
    static DeckSeat boardCabin(ServerLevel l,long ship,DeckSpot spot,FriendlySoldier s,Vec3 ground){
        DeckSeat seat=mount(l,ship,spot,s,ground);
        if(seat!=null)seat.cabin=true;
        return seat;
    }
    private int previous;
    private long exitAttempt;
    public DeckSeat(EntityType<? extends DeckSeat> type,Level l){
        super(type,l);noPhysics=true;setNoGravity(true);
    }
    static DeckSeat mount(ServerLevel l,long ship,DeckSpot spot,FriendlySoldier s,Vec3 ground){
        DeckSeat seat=new DeckSeat(CrewContent.DECK,l);
        seat.ship=ship;seat.spot=spot;seat.ground=ground;seat.setPos(ground);
        seat.renew();
        s.getNavigation().stop();
        if(!l.addFreshEntity(seat))return null;
        if(!s.startRiding(seat,true)){seat.discard();return null;}
        return seat;
    }
    void renew(){until=level().getGameTime()+20;}
    void release(){until=-1;}
    boolean descending(){return exiting;}
    boolean seated(){return !exiting && entityData.get(FRAME)==MarchPath.CLIMB;}
    @Override protected void defineSynchedData(){entityData.define(FRAME,0);}
    @Override protected boolean canAddPassenger(Entity e){return e instanceof FriendlySoldier && !isVehicle();}
    @Override public double getPassengersRidingOffset(){return 0;}
    @Override protected void positionRider(Entity e,Entity.MoveFunction move){
        if(!hasPassenger(e))return;
        move.accept(e,getX(),getY(),getZ());
        e.fallDistance=0;
        if(e instanceof LivingEntity s){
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
        if(!(getFirstPassenger() instanceof FriendlySoldier s) || !s.isAlive()){discard();return;}
        Object body=VsPhysics.loadedShipById(l,ship);
        Vec3 top=body==null || spot==null?null:spot.top(body);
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
            if(at!=null){ground=at;exiting=true;}
        }
        // A direct manual order can move the vehicle while the passenger is stepping down.
        // Detach at the last safe landing rather than dragging the rider between two frames.
        if(exiting && top.distanceToSqr(ground)>64 && l.noCollision(s,DeckSpot.space(ground))){
            leave(s,ground);return;
        }
        int frame=Math.max(0,Math.min(MarchPath.CLIMB,previous+(exiting?-1:1)));
        if(exiting && frame==0){
            Vec3 check=com.yourname.radaraddon.crew.CrewSeats.stand(l,ground.x,ground.y,ground.z);
            if(ground.equals(check) && l.noCollision(s,DeckSpot.space(ground)) && l.getEntities(s,DeckSpot.space(ground),e->e instanceof LivingEntity).isEmpty()){
                leave(s,ground);return;
            }
            Vec3 free=cabin?AirLift.step(l,top,out,s,true):DeckSpot.ground(l,top,out,s,true);
            if(free!=null)ground=free;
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
    private void leave(FriendlySoldier s,Vec3 at){
        s.stopRiding();s.setPos(at);s.setDeltaMovement(Vec3.ZERO);s.fallDistance=0;discard();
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
