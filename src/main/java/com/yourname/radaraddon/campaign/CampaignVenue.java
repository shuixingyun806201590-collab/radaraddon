package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.city.CityLandmarks;
import com.yourname.radaraddon.guidance.RadiatingEmitterIndex;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;

/** Per-save, non-persistent pause. No campaign region, site, city or unit is allocated for the venue. */
@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID)
public final class CampaignVenue {
    final boolean enabled,paused;
    private final TerrainWorldSnapshot terrain;
    private final Set<ServerPlayer> sent=Collections.newSetFromMap(new WeakHashMap<>());
    private final ArrayDeque<ChunkPos> sites=new ArrayDeque<>();
    private CompletableFuture<CompoundTag> relief;
    private CampaignSnapshotPacket chart;

    private CampaignVenue(CampaignSavedData d,TerrainWorldSnapshot terrain) {
        enabled=d.enabled;
        paused=d.paused;
        this.terrain=terrain;
        if(terrain!=null)relief=CompletableFuture.supplyAsync(()->OperationAtlas.sampleGuide(terrain.guide()));
    }

    public static void configure(ServerLevel l,boolean on,TerrainWorldSnapshot terrain) {
        var d=CampaignSavedData.get(l);
        if((d.venue!=null)==on)return;
        if(on) {
            d.venue=new CampaignVenue(d,terrain);
            d.enabled=false;
            d.paused=true;
            CampaignVillageFarWork.clear(l);
            VillageContinuation.clear(l);
            for(CampaignUnit u:d.units.values()) {
                if(u.kind==CampaignKind.RADAR)RadiatingEmitterIndex.remove(l,BlockPos.containing(u.pos));
                if(u.live() && CampaignAiPilots.flies(u.shipId))
                    CampaignAiPilots.release(l,u.shipId,VsPhysics.shipById(l,u.shipId),"venue");
            }
            CampaignBodies.holdAll(l,d,true);
            CampaignConvoys.hold(l,true);
            if(!l.players().isEmpty())com.yourname.radaraddon.network.RadarAddonNetwork.sendToAllPlayers(
                    new com.yourname.radaraddon.network.StrikeZoneSyncPacket(java.util.List.of()));
        } else {
            d.enabled=d.venue.enabled;
            d.paused=d.venue.paused;
            d.venue=null;
        }
        CampaignIntel.clear(l);
        for(ServerPlayer p:l.getServer().getPlayerList().getPlayers())CampaignNetwork.send(p,CampaignSnapshotPacket.cleared());
    }

    void tick(ServerLevel l,CampaignSavedData d) {
        if(l.getGameTime()%20==0) {
            CampaignBodies.holdAll(l,d,true);
            CampaignConvoys.hold(l,true);
        }
        if(terrain==null)return;
        if(!sites.isEmpty())build(l,sites.removeFirst());
        if(l.getGameTime()%10!=0)return;
        if(relief!=null && relief.isDone()) {
            if(!relief.isCompletedExceptionally()) {
                var region=new CampaignRegion();
                region.x=terrain.polygonX();
                region.z=terrain.polygonZ();
                var regions=new ListTag();
                var row=region.save();
                row.putBoolean("venue",true);
                regions.add(row);
                var t=new CompoundTag();
                t.put("venueRelief",relief.join());
                t.put("regions",regions);
                chart=new CampaignSnapshotPacket(t,false);
            }
            relief=null;
        }
        if(chart!=null)for(ServerPlayer p:l.players())if(l.getServer().getPlayerList().getPlayer(p.getUUID())==p && sent.add(p))CampaignNetwork.send(p,chart);
    }

    // Only new, naturally loaded chunks qualify. A pending site never holds a chunk ticket.
    @SubscribeEvent public static void fresh(ChunkEvent.Load event) {
        if(!event.isNewChunk() || !(event.getLevel() instanceof ServerLevel l) || l.dimension()!=Level.OVERWORLD
                || !l.getServer().isSameThread() || !VsPhysics.isLiveLevel(l))return;
        var pos=event.getChunk().getPos();
        long key=CampaignRuntime.mix(l.getSeed()^pos.toLong());
        if((key&63)!=0)return;
        var v=CampaignSavedData.get(l).venue;
        if(v==null || v.terrain==null || v.sites.size()>=16)return;
        double coast=v.terrain.guide().coast(pos.getMiddleBlockX(),pos.getMiddleBlockZ());
        if(coast>0 && (coast<400 || (key&511)==0))v.sites.addLast(pos);
    }

    private void build(ServerLevel l,ChunkPos pos) {
        var chunk=l.getChunkSource().getChunkNow(pos.x,pos.z);
        int x=pos.getMiddleBlockX(),z=pos.getMiddleBlockZ();
        if(chunk==null || CampaignTerrain.protectedArea(l,x,z))return;
        int floor=CampaignTerrain.surface(l,x,z)+1;
        if(floor<l.getSeaLevel() || floor+58>=l.getMaxBuildHeight())return;
        // Require a dry natural foundation and clear space. Never dig into existing blocks.
        int low=floor,high=floor;
        for(int i=x-5;i<=x+5;i++)for(int j=z-5;j<=z+5;j++) {
            int ground=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,i&15,j&15);
            var state=chunk.getBlockState(new BlockPos(i,ground,j));
            if(!state.is(Blocks.GRASS_BLOCK) && !state.is(Blocks.STONE) && !state.is(Blocks.SAND)
                    && !state.is(Blocks.GRAVEL) && !state.is(Blocks.DIRT))return;
            low=Math.min(low,ground+2);
            high=Math.max(high,ground+2);
        }
        if(high-low>3)return;
        int base=high-1;
        var plan=CityLandmarks.standalone(x,z,high,terrain.guide().coast(x,z)<400);
        plan.forEach((i,y,j,id)->{
            if(y==base)for(int k=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,i&15,j&15)+1;k<base;k++)
                l.setBlock(new BlockPos(i,k,j),Blocks.STONE_BRICKS.defaultBlockState(),18);
            if(!id.equals(com.yourname.radaraddon.campaign.city.CityPlan.AIR))
                l.setBlock(new BlockPos(i,y,j),CampaignCityBuild.state(id),18);
        });
    }
}
