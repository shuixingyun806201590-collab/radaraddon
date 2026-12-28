package com.yourname.radaraddon.radionet;

import com.verr1.taov.util.TaovAISpawningUtils;
import com.yourname.radaraddon.vs2.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.UUID;

/** One nonce on an existing aircraft block entity, never a marker on a player-built hull.
 * Do not recreate a missing tag while examining a recovered or reused ship number. */
final class AirSupportProof {
    private static final String KEY="radaraddon_industrial_flight";
    private AirSupportProof(){}
    static boolean identity(ServerLevel l,AirSupportSortie s,Object ship){
        if(!(ship instanceof org.valkyrienskies.core.api.ships.ServerShip vs) ||
                !VsPhysics.isShipInDimension(l,ship) || VsPhysics.shipId(ship)!=s.shipId ||
                !s.key.startsWith("default:") || s.logisticsUnit==null)return false;
        var network=vs.getAttachment(com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork.class);
        if(network==null)return false;
        var info=network.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
        if(info==null || !AirSupportIdentity.ok(s.team,info.team,info.allies,info.hired,info.isFriendly))return false;
        return s.key.substring(8).equalsIgnoreCase(info.name) ||
                s.key.equals("default:rseji-AGM") && "rsAGM".equalsIgnoreCase(info.name);
    }
    static void stamp(ServerLevel l,AirSupportSortie s,Object ship){
        if(s.proof!=null || s.recovering || s.purged || !identity(l,s,ship))return;
        var yard=VS2ReflectionHelper.resolveShipyardLevel(ship,l);
        if(yard==null)yard=l;
        var box=VS2ReflectionHelper.getShipyardAABB(ship);
        if(box==null || box.getXsize()>128 || box.getZsize()>128)return;
        BlockEntity choose=null;
        outer: for(int x=(int)Math.floor(box.minX)>>4;x<=(int)Math.floor(box.maxX)>>4;x++)
            for(int z=(int)Math.floor(box.minZ)>>4;z<=(int)Math.floor(box.maxZ)>>4;z++){
                var chunk=yard.getChunkSource().getChunkNow(x,z);
                if(chunk==null)continue;
                for(BlockEntity be:chunk.getBlockEntities().values()){
                    var pos=be.getBlockPos();
                    if(be.isRemoved() || !box.contains(pos.getCenter()) || VsPhysics.shipId(VsPhysics.shipAt(yard,pos))!=s.shipId)continue;
                    if(be instanceof com.yourname.radaraddon.rotor.HeliRotorBlockEntity){choose=be;break outer;}
                    if(choose==null && !be.getBlockState().getBlock().getDescriptionId().contains("rack"))choose=be;
                }
            }
        if(choose!=null){
            s.proof=UUID.randomUUID();s.proofPos=choose.getBlockPos().asLong();
            choose.getPersistentData().putUUID(KEY,s.proof);choose.setChanged();
        }
    }
    static boolean matches(ServerLevel l,AirSupportSortie s,Object ship){
        if(!identity(l,s,ship) || s.proof==null)return false;
        var yard=VS2ReflectionHelper.resolveShipyardLevel(ship,l);
        if(yard==null)yard=l;
        var pos=BlockPos.of(s.proofPos);
        if(yard.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)==null ||
                VsPhysics.shipId(VsPhysics.shipAt(yard,pos))!=s.shipId)return false;
        var be=yard.getExistingBlockEntity(pos);
        return be!=null && !be.isRemoved() && be.getPersistentData().hasUUID(KEY)
                && s.proof.equals(be.getPersistentData().getUUID(KEY));
    }
    static boolean empty(ServerLevel l,AirSupportSortie s,Object ship){
        if(!"ch53-lift".equals(s.blueprint) && !s.crewAtSave)return true;
        if(com.yourname.radaraddon.campaign.RegionOrders.remoteGroups(l).hasCargo("R"+s.id,s.owner))return false;
        var box=VsPhysics.worldBounds(ship);
        return box!=null && l.getEntitiesOfClass(LivingEntity.class,box.inflate(1)).isEmpty();
    }
}
