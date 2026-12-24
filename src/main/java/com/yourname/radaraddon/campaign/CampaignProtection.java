package com.yourname.radaraddon.campaign;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;
@Mod.EventBusSubscriber(modid="radaraddon")
public final class CampaignProtection {
    private CampaignProtection(){}
    public static boolean locked(net.minecraft.world.level.Level world,net.minecraft.core.BlockPos p){
        if(p==null||!(world instanceof ServerLevel l))return false;
        if(cityLive(l)&&CampaignCityLock.fixture(l,p))return true; // a standing city's Create/CBC fixtures stay locked with the campaign off too (/campaign cities undo frees them)
        if(!active(l))return false;
        return CampaignBases.at(l,p)!=null||CampaignFront.palletAt(l,p)||CampaignBodies.member(l,com.yourname.radaraddon.vs2.VsPhysics.shipId(com.yourname.radaraddon.vs2.VsPhysics.shipAt(l,p)));
    }
    @SubscribeEvent public static void piston(net.minecraftforge.event.level.PistonEvent.Pre e){
        var helper=e.getStructureHelper();if(helper==null)return;helper.resolve();
        for(var p:helper.getToPush())if(e.getLevel() instanceof net.minecraft.world.level.Level world&&locked(world,p)){e.setCanceled(true);return;}
        for(var p:helper.getToDestroy())if(e.getLevel() instanceof net.minecraft.world.level.Level world&&locked(world,p)){e.setCanceled(true);return;}
    }
    /** Live overworld with the campaign enabled: after /campaign disable the leftovers can be dismantled. FakeLevel never reaches SavedData. */
    /** Live overworld (cities live there; FakeLevel never reaches SavedData), campaign on or off. */
    static boolean cityLive(ServerLevel l){return com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(l)&&l.dimension()==net.minecraft.world.level.Level.OVERWORLD;}
    static boolean active(ServerLevel l){return com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(l)&&l.dimension()==net.minecraft.world.level.Level.OVERWORLD&&CampaignSavedData.get(l).enabled;}
    @SubscribeEvent public static void breakBlock(BlockEvent.BreakEvent e){if(locked(e.getPlayer().level(),e.getPos()))e.setCanceled(true);}
    @SubscribeEvent public static void use(PlayerInteractEvent.RightClickBlock e){if(locked(e.getLevel(),e.getPos()))e.setCanceled(true);}
    @SubscribeEvent public static void explode(ExplosionEvent.Detonate e){if(e.getLevel() instanceof ServerLevel l)explosion(l,e.getExplosion(),e.getAffectedBlocks());}
    /**
     * 任何爆炸（原版、CBC/CBCMS 炮弹、本模组弹药）打战役部件：部件方块不被炸掉，部件按爆炸半径和距离扣血（用户 10-20）。
     * 只看 toBlow 不够：部件方块抗爆高、或 CBC 关了破坏地形时 toBlow 里没有它，炮弹落在旁边也不掉血。
     * 也由 CbcExplosionHooks 在 CBC 没发 Detonate 时补调。
     */
    public static void explosion(ServerLevel l,net.minecraft.world.level.Explosion ex,List<net.minecraft.core.BlockPos> blocks){
        if(blocks!=null&&cityLive(l))blocks.removeIf(p->CampaignCityLock.fixture(l,p)); // a city's Create/CBC fixtures are not blown up, campaign on or off
        if(ex==null||!active(l))return;
        CampaignSavedData d=CampaignSavedData.get(l);Set<CampaignUnit> direct=new HashSet<>();
        if(blocks!=null)blocks.removeIf(p->{if(CampaignFront.palletAt(l,p))return true;CampaignUnit u=CampaignBases.at(l,p);if(u==null)return false;direct.add(u);return true;}); // the dropped supply pallet cannot be destroyed
        if(blocks!=null&&!blocks.isEmpty())CampaignSiegeData.get(l).fronts.sites.blast(blocks);
        if(blocks!=null)for(net.minecraft.core.BlockPos p:blocks)CampaignScars.noteBreak(l,p,l.getBlockState(p)); // craters at a node are put back later (CampaignScars)
        CampaignRoadCraters.explosion(l,ex.getPosition(),blocks); // RD-3 round 9: craters in a road get a road crew, then a repair
        CampaignCityRepair.explosion(l,blocks); // CITY-33: a town's broken blocks recorded; mended 24/48 h after everyone leaves
        net.minecraft.world.phys.Vec3 at=ex.getPosition();if(at==null||!Double.isFinite(at.lengthSqr()))return;
        float r=com.yourname.radaraddon.strike.StrikeZoneOps.explosionRadius(ex);if(r<.5f)r=4; // radius unreadable: count it as TNT
        double base=Math.max(20,Math.min(150,15*r)),reach=2*r;
        var source=ex.getDirectSourceEntity();UUID owner=CampaignCombat.owner(source);if(owner==null)owner=CampaignCombat.owner(ex.getIndirectSourceEntity());
        // Vanilla, CBC (including the old no-Detonate fallback) and third-party explosives.
        // DestructionExplosion is a compatibility descriptor: its authoritative request has already run.
        if(!(ex instanceof com.yourname.radaraddon.destruction.DestructionExplosion)){
            net.minecraft.world.phys.Vec3 point=com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(l,at);
            if(point!=null){
                UUID key=source==null?UUID.randomUUID():com.yourname.radaraddon.destruction.WeaponDestruction.mainBlastId(source.getUUID());
                RegionOrders.splash(l,point,reach,key,true);
            }
        }
        for(CampaignUnit u:new ArrayList<>(d.units.values())){
            // Prefilter on the component's own position: node vehicles stand 200-800 blocks from the node centre, and the old 128-block
            // node box skipped them, so bombs next to a Tor never hurt it while its block was still kept out of toBlow (user 10-22).
            if(!u.alive()||u.kind.mobile()||u.live())continue;CampaignNode n=d.nodes.get(u.node);if(n==null||!n.placed||Math.abs(u.pos.x-at.x)>16+reach||Math.abs(u.pos.z-at.z)>16+reach)continue;
            double dist=direct.contains(u)?0:CampaignCollision.distance(u,at);if(dist>reach)continue;
            double dmg=dist<=r?base:base*(2-dist/r);
            UUID receipt=source==null?UUID.randomUUID():UUID.nameUUIDFromBytes((source.getUUID()+":base:"+u.id+":"+l.getGameTime()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            CampaignCollision.commit(l,receipt,u,dmg,owner);
        }
    }
}
