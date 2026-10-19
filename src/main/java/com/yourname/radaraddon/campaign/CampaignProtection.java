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
        if(p==null||!(world instanceof ServerLevel l)||!active(l))return false;
        return CampaignBases.at(l,p)!=null||CampaignBodies.member(l,com.yourname.radaraddon.vs2.VsPhysics.shipId(com.yourname.radaraddon.vs2.VsPhysics.shipAt(l,p)));
    }
    @SubscribeEvent public static void piston(net.minecraftforge.event.level.PistonEvent.Pre e){
        var helper=e.getStructureHelper();if(helper==null)return;helper.resolve();
        for(var p:helper.getToPush())if(e.getLevel() instanceof net.minecraft.world.level.Level world&&locked(world,p)){e.setCanceled(true);return;}
        for(var p:helper.getToDestroy())if(e.getLevel() instanceof net.minecraft.world.level.Level world&&locked(world,p)){e.setCanceled(true);return;}
    }
    /** Live overworld with the campaign enabled: after /campaign disable the leftovers can be dismantled. FakeLevel never reaches SavedData. */
    static boolean active(ServerLevel l){return com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(l)&&l.dimension()==net.minecraft.world.level.Level.OVERWORLD&&CampaignSavedData.get(l).enabled;}
    @SubscribeEvent public static void breakBlock(BlockEvent.BreakEvent e){if(locked(e.getPlayer().level(),e.getPos()))e.setCanceled(true);}
    @SubscribeEvent public static void use(PlayerInteractEvent.RightClickBlock e){if(locked(e.getLevel(),e.getPos()))e.setCanceled(true);}
    @SubscribeEvent public static void explode(ExplosionEvent.Detonate e){if(!(e.getLevel() instanceof ServerLevel l)||!active(l))return;Set<CampaignUnit> hit=new HashSet<>();e.getAffectedBlocks().removeIf(p->{CampaignUnit u=CampaignBases.at(l,p);if(u==null)return false;hit.add(u);return true;});
        for(CampaignUnit u:hit){var source=e.getExplosion().getDirectSourceEntity();UUID receipt=source==null?UUID.randomUUID():UUID.nameUUIDFromBytes((source.getUUID()+":base:"+u.id).getBytes(java.nio.charset.StandardCharsets.UTF_8));CampaignCollision.commit(l,receipt,u,60,CampaignCombat.owner(source));}}
}
