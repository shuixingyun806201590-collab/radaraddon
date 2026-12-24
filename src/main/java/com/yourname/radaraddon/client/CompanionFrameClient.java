package com.yourname.radaraddon.client;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.contraption.weapon.TaovCompanionPose;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class CompanionFrameClient {
    private static final java.util.Set<AbstractContraptionEntity> shells=
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    @SubscribeEvent public static void join(EntityJoinLevelEvent event){
        if(event.getLevel().isClientSide && event.getEntity() instanceof AbstractContraptionEntity e
                && TaovCompanionPose.companion(e))shells.add(e);
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent event){
        if(event.getLevel().isClientSide && event.getEntity() instanceof AbstractContraptionEntity e)shells.remove(e);
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END || shells.isEmpty())return;
        var level=net.minecraft.client.Minecraft.getInstance().level;
        for(var it=shells.iterator();it.hasNext();){
            var shell=it.next();
            if(shell.level()!=level || shell.isRemoved()){it.remove();continue;}
            try{TaovCompanionPose.clientFrame(shell);}
            catch(ReflectiveOperationException|RuntimeException|LinkageError error){
                it.remove();
                com.mojang.logging.LogUtils.getLogger().warn("TAOV housing uses native animation",error);
            }
        }
    }
}
