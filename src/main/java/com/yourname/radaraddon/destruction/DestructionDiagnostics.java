package com.yourname.radaraddon.destruction;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Read-only telemetry; no hidden test explosions or destructive clear-queue command. */
@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID)
public final class DestructionDiagnostics {
    private DestructionDiagnostics(){}
    @SubscribeEvent public static void register(RegisterCommandsEvent event){
        event.getDispatcher().register(Commands.literal("radar_destruction").requires(s->s.hasPermission(2))
            .then(Commands.literal("status").executes(c->{
                var level=c.getSource().getLevel();String report=WeaponDestructionService.get(level).diagnostics()+" serverAverageMSPT="+level.getServer().getAverageTickTime();
                c.getSource().sendSuccess(()->Component.literal(report),false);
                RadarAddonMod.LOGGER.info("[weapon-destruction] {} {}",level.dimension().location(),report);return 1;
            })));
    }
}
