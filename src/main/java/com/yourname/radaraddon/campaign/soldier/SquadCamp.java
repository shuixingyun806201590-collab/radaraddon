package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.arena.ArenaRoom;
import com.yourname.radaraddon.block.SensorDisplayWrench;
import com.yourname.radaraddon.block.TacticalRadioBlock;
import com.yourname.radaraddon.campaign.RegionOrders;
import com.yourname.radaraddon.logistics.RadioInfantry;
import com.yourname.radaraddon.radionet.TacticalRadioBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackDamageFx;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import java.util.Arrays;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="radaraddon")
public final class SquadCamp extends SavedData {
    private final CompoundTag roster=new CompoundTag();
    private static SquadCamp get(ServerLevel l){
        return l.getServer().overworld().getDataStorage().computeIfAbsent(t->{
            var data=new SquadCamp();
            data.roster.merge(t);return data;
        },SquadCamp::new,"radaraddon_camps");
    }
    @Override public CompoundTag save(CompoundTag tag){return tag.merge(roster);}
    private CompoundTag entry(UUID owner){
        String key=owner.toString();
        if(!roster.contains(key))roster.put(key,new CompoundTag());
        return roster.getCompound(key);
    }
    private static void hint(ServerPlayer p,String msg){p.displayClientMessage(Component.literal(msg),true);}
    private static boolean ground(ServerLevel l,BlockPos pos){
        return l.getBlockState(pos.below()).isFaceSturdy(l,pos.below(),Direction.UP)
                && VS2ReflectionHelper.getShipManagingPos(l,pos)==null;
    }
    public static void build(TacticalRadioBlockEntity be,ServerPlayer p){
        ServerLevel l=p.serverLevel();
        BlockPos pos=be.getBlockPos();
        if(be.getLevel()!=l||be.getBlockState().getValue(TacticalRadioBlock.PACK)||p.isPassenger()
                ||!p.mayBuild()||!l.mayInteract(p,pos)||!SensorDisplayWrench.held(p)
                ||!(p.pick(5.5,1,false) instanceof BlockHitResult hit)||hit.getType()!=HitResult.Type.BLOCK||!hit.getBlockPos().equals(pos))return;
        if(l.dimension()!=Level.OVERWORLD||!ground(l,pos)){
            hint(p,"请将战术电台放在主世界的坚实地面上");return;
        }
        be.pulse(p,l);
    }
    public static void complete(TacticalRadioBlockEntity be,ServerPlayer p,ServerLevel l){
        BlockPos pos=be.getBlockPos();
        for(BlockPos q:BlockPos.betweenClosed(pos.offset(-1,0,-1),pos.offset(1,1,1))){
            if(!l.hasChunkAt(q)||(!q.equals(pos)&&(!l.getBlockState(q).canBeReplaced()||!l.getFluidState(q).isEmpty()))){
                hint(p,"队包需要 3×3 格空地，高 2 格");return;
            }
        }
        if(!l.setBlockAndUpdate(pos,be.getBlockState().setValue(TacticalRadioBlock.PACK,true)))return;
        com.yourname.radaraddon.radionet.RadioNetIndex.remove(l,pos);
        UUID token=UUID.randomUUID();
        CompoundTag tag=be.getPersistentData();
        tag.putUUID("CampOwner",p.getUUID());tag.putUUID("CampId",token);
        be.setChanged();
        SquadCamp data=get(l);
        CompoundTag row=data.entry(p.getUUID());
        row.putUUID("Active",token);
        row.putLong("CampPos",pos.asLong());
        row.putLong("Next",l.getGameTime()+600);
        data.setDirty();
        TrackDamageFx.repaired(l,pos,Vec3.atCenterOf(pos));
        p.sendSystemMessage(Component.literal("§a队包已建成 · 减员后每 30 秒检查附近军营，增援占用一个驻留班。空手右键绑定临时复活点，潜行右键解除。"));
    }
    public static void removed(ServerLevel l,TacticalRadioBlockEntity be){
        var tag=be.getPersistentData();
        if(!tag.hasUUID("CampOwner")||!tag.hasUUID("CampId"))return;
        SquadCamp data=get(l);
        CompoundTag row=data.entry(tag.getUUID("CampOwner"));
        if(row.hasUUID("Active")&&row.getUUID("Active").equals(tag.getUUID("CampId"))){
            row.remove("Active");row.remove("CampPos");row.remove("Lost");data.setDirty();
        }
    }
    public static void bind(ServerPlayer p,BlockPos pos){
        ServerLevel l=p.serverLevel();
        if(l.dimension()!=Level.OVERWORLD||!(l.getBlockEntity(pos) instanceof TacticalRadioBlockEntity be))return;
        var tag=be.getPersistentData();
        if(!tag.hasUUID("CampId"))return;
        SquadCamp data=get(l);
        CompoundTag row=data.entry(p.getUUID());
        if(p.isShiftKeyDown()){
            row.remove("SpawnId");row.remove("Spawn");
            hint(p,"已解除队包绑定，恢复原复活点");
        }else{
            row.putLong("Spawn",pos.asLong());row.putUUID("SpawnId",tag.getUUID("CampId"));
            hint(p,"已绑定队包 · 原床位保留"+(row.hasUUID("Active")&&row.getUUID("Active").equals(tag.getUUID("CampId"))?
                    " · 待补员 "+row.getIntArray("Lost").length:""));
        }
        data.setDirty();
    }
    /** Never use a guest's spawn binding as an extraction point. Only the active, loaded owner tent qualifies. */
    public static Vec3 rally(ServerLevel l,UUID owner){
        if(l.dimension()!=Level.OVERWORLD||owner==null)return null;
        var row=get(l).roster.getCompound(owner.toString());
        if(!row.hasUUID("Active")||!row.contains("CampPos"))return null;
        BlockPos pos=BlockPos.of(row.getLong("CampPos"));
        if(!l.getWorldBorder().isWithinBounds(pos)||l.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)==null
                ||!(l.getBlockEntity(pos) instanceof TacticalRadioBlockEntity be)
                ||!be.getBlockState().hasProperty(TacticalRadioBlock.PACK)||!be.getBlockState().getValue(TacticalRadioBlock.PACK))return null;
        var tag=be.getPersistentData();
        if(!tag.hasUUID("CampOwner")||!owner.equals(tag.getUUID("CampOwner"))||!tag.hasUUID("CampId")
                ||!row.getUUID("Active").equals(tag.getUUID("CampId"))||!ground(l,pos))return null;
        return Vec3.atBottomCenterOf(pos);
    }
    static void fallen(FriendlySoldier s){
        if(s.paratrooper())return;
        if(!(s.level() instanceof ServerLevel l)||s.owner==null||s.idle||l.dimension()!=Level.OVERWORLD)return;
        casualties(l,s.owner,s.kind(),1);
    }
    static void casualties(ServerLevel l,UUID owner,int role,int count){
        if(count<=0||owner==null||l.dimension()!=Level.OVERWORLD)return;
        SquadCamp data=get(l);
        CompoundTag row=data.roster.getCompound(owner.toString());
        if(!row.hasUUID("Active"))return;
        int[] lost=row.getIntArray("Lost");
        if(lost.length>=FriendRules.PER_OWNER)return;
        if(lost.length==0)row.putLong("Next",l.getGameTime()+600);
        int[] updated=Arrays.copyOf(lost,Math.min(FriendRules.PER_OWNER,lost.length+count));
        Arrays.fill(updated,lost.length,updated.length,SoldierKind.friendly(role));
        row.putIntArray("Lost",updated);
        data.setDirty();
    }
    static void command(ServerPlayer p,String mode,Vec3 point){
        if(p.serverLevel().dimension()!=Level.OVERWORLD)return;
        SquadCamp data=get(p.serverLevel());
        CompoundTag row=data.entry(p.getUUID());
        if(mode.equals("dismiss"))row.remove("Lost");
        row.putString("Mode",mode);
        if(point!=null)row.putLong("Goal",BlockPos.containing(point).asLong());
        else row.remove("Goal");
        data.setDirty();
    }
    private static BlockPos safe(ServerLevel l,BlockPos pos){
        SoldierWorld w=new SoldierWorld(l);
        for(int radius=2;radius<=4;radius++)for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++){
            if(Math.max(Math.abs(dx),Math.abs(dz))!=radius)continue;
            for(int dy=0;dy<=2;dy++){
                BlockPos q=pos.offset(dx,dy==2?-1:dy,dz);
                if(!l.getWorldBorder().isWithinBounds(q)||!w.standable(q.getX(),q.getY(),q.getZ()))continue;
                var floor=l.getBlockState(q.below());
                if(!floor.isValidSpawn(l,q.below(),net.minecraft.world.entity.EntityType.PLAYER)
                        || !l.getBlockState(q).isAir()||!l.getBlockState(q.above()).isAir())continue;
                AABB box=new AABB(q).expandTowards(0,1,0);
                if(l.noCollision(box)&&l.getEntities((net.minecraft.world.entity.Entity)null,box,e->e.isAlive()&&e.isPickable()).isEmpty())return q;
            }
        }
        return null;
    }
    public static void tick(TacticalRadioBlockEntity be,ServerLevel l){
        CompoundTag tag=be.getPersistentData();
        if(!tag.hasUUID("CampOwner")||!tag.hasUUID("CampId")||l.dimension()!=Level.OVERWORLD)return;
        UUID owner=tag.getUUID("CampOwner");
        SquadCamp data=get(l);
        CompoundTag row=data.entry(owner);
        if(!row.hasUUID("Active")||!row.getUUID("Active").equals(tag.getUUID("CampId")))return;
        if(!row.contains("CampPos")){row.putLong("CampPos",be.getBlockPos().asLong());data.setDirty();}
        if(l.getGameTime()<row.getLong("Next"))return;
        if(row.getIntArray("Lost").length==0)return;
        ServerPlayer p=l.getServer().getPlayerList().getPlayer(owner);
        BlockPos pos=be.getBlockPos();
        // Match the native foot-squad wake radius. A chunk loader must not spend the owner's stock.
        if(p==null||p.level()!=l||p.isSpectator()||!p.isAlive()||!pos.closerToCenterThan(p.position(),128)
                ||SoldierContent.FRIENDLY==null||!ground(l,pos))return;
        row.putLong("Next",l.getGameTime()+600);
        data.setDirty();
        BlockPos q=safe(l,pos);
        if(q==null)return;
        int room=FriendRules.room(FriendGroup.countOwner(owner)+RegionOrders.remote(l,owner,-1),
                FriendGroup.countAll()+RegionOrders.remote(l,null,-1),FriendRules.SQUAD);
        // One batch of losses is one request, even for legacy saves with several individual roles.
        if(RadioInfantry.reinforce(p,Vec3.atBottomCenterOf(q),room))row.remove("Lost");
    }
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent event){
        if(event.isEndConquered()||!(event.getEntity() instanceof ServerPlayer p)||ArenaRoom.get().isParticipant(p.getUUID()))return;
        ServerLevel l=p.serverLevel().getServer().overworld();
        SquadCamp data=get(l);
        CompoundTag row=data.roster.getCompound(p.getUUID().toString());
        if(!row.hasUUID("SpawnId"))return;
        BlockPos pos=BlockPos.of(row.getLong("Spawn"));
        if(l.getWorldBorder().isWithinBounds(pos)&&l.getBlockEntity(pos) instanceof TacticalRadioBlockEntity be
                &&be.getBlockState().hasProperty(TacticalRadioBlock.PACK)&&be.getBlockState().getValue(TacticalRadioBlock.PACK)
                &&be.getPersistentData().hasUUID("CampId")&&row.getUUID("SpawnId").equals(be.getPersistentData().getUUID("CampId"))){
            BlockPos q=ground(l,pos)?safe(l,pos):null;
            if(q!=null){p.teleportTo(l,q.getX()+.5,q.getY(),q.getZ()+.5,p.getYRot(),0);hint(p,"已在队包附近复活");return;}
        }
        row.remove("SpawnId");row.remove("Spawn");data.setDirty();
        hint(p,"队包失效或附近没有安全位置，已使用原复活点");
    }
}
