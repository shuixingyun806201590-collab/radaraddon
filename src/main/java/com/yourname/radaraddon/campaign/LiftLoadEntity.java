package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.para.ParaContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.registries.RegisterEvent;

/** A visible and damageable descending load. The manifest owns the final soldier/vehicle,
 * so changing the observer or unloading a chunk cannot spawn another squad. */
@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.MOD)
public final class LiftLoadEntity extends Entity {
    public static EntityType<LiftLoadEntity> ARMOR,PARA;
    private LiftCargo cargo;
    private int seat;
    private long refreshed;
    @SubscribeEvent public static void register(RegisterEvent e){
        e.register(Registries.ENTITY_TYPE,h->{
            ARMOR=EntityType.Builder.<LiftLoadEntity>of(LiftLoadEntity::new,MobCategory.MISC)
                    .sized(4,3).noSummon().noSave().clientTrackingRange(24).updateInterval(1).build("radaraddon:lift_armor");
            PARA=EntityType.Builder.<LiftLoadEntity>of(LiftLoadEntity::new,MobCategory.MISC)
                    .sized(.6f,1.95f).noSummon().noSave().clientTrackingRange(24).updateInterval(1).build("radaraddon:lift_para");
            h.register(ParaContent.id("lift_armor"),ARMOR);h.register(ParaContent.id("lift_para"),PARA);
        });
    }
    public LiftLoadEntity(EntityType<? extends LiftLoadEntity> type,Level level){
        super(type,level);noPhysics=true;setNoGravity(true);
    }
    static void watch(ServerLevel l,LiftCargo c,long now){
        boolean visible=false;
        for(var p:l.players()){
            Vec3 at=CampaignIntel.playerPos(p);
            if(Math.hypot(at.x-c.pad.x,at.z-c.pad.z)<480){visible=true;break;}
        }
        if(!visible){c.removeBodies();return;}
        for(int i=0;i<Math.max(c.people,1);i++){
            if(c.destroyed(i))continue;
            Vec3 p=c.at(now,i);
            var body=c.bodies[i];
            if(!CampaignChunks.loaded(l,BlockPos.containing(p))){
                if(body!=null)body.discard();
                c.bodies[i]=null;continue;
            }
            if(body==null || body.isRemoved()){
                body=(c.people==0?ARMOR:PARA).create(l);
                if(body==null)continue;
                body.cargo=c;body.seat=i;body.setPos(p);body.refreshed=l.getGameTime();
                if(l.addFreshEntity(body))c.bodies[i]=body;
            }else{
                body.refreshed=l.getGameTime();body.setPos(p);
            }
        }
    }
    @Override public void tick(){
        super.tick();
        if(!level().isClientSide && (cargo==null || cargo.bodies[seat]!=this || level().getGameTime()-refreshed>5))discard();
    }
    @Override public boolean isPickable(){return isAlive();}
    @Override public boolean hurt(DamageSource source,float amount){
        if(cargo==null || isRemoved() || cargo.bodies[seat]!=this || amount<=0 || isInvulnerableTo(source))return false;
        if(cargo.takeHit(seat,amount))discard();
        return true;
    }
    @Override public boolean shouldRenderAtSqrDistance(double distance){return distance<512*512;}
    @Override public AABB getBoundingBoxForCulling(){return getBoundingBox().inflate(15).expandTowards(0,40,0);}
    @Override protected void defineSynchedData(){}
    @Override protected void readAdditionalSaveData(CompoundTag t){}
    @Override protected void addAdditionalSaveData(CompoundTag t){}
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(){return NetworkHooks.getEntitySpawningPacket(this);}
}
