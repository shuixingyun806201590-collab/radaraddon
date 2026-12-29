package com.yourname.radaraddon.ai.ground.ifv;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignIntel;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Operator diagnostics; the combat switch lasts for this loaded runtime (default on after load). */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GroundIfvCommands {
    private GroundIfvCommands() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("radar_ai").requires(s -> s.hasPermission(2))
                .then(Commands.literal("ifv8")
                        .then(Commands.literal("status").executes(c -> status(c.getSource())))
                        .then(Commands.literal("combat")
                                .then(Commands.literal("on").executes(c -> set(c.getSource(), true)))
                                .then(Commands.literal("off").executes(c -> set(c.getSource(), false))))));
    }

    private static GroundIfvCombatState nearest(CommandSourceStack source, boolean diagnostic) {
        Vec3 at = source.getEntity() instanceof ServerPlayer player ? CampaignIntel.playerPos(player) : source.getPosition();
        GroundIfvCombatState state = GroundIfvCombat.nearest(source.getLevel(), at);
        String offline = diagnostic || state == null ? GroundIfvLoss.nearer(source.getLevel(), at, state) : null;
        if (offline != null) {
            source.sendFailure(Component.literal(offline));
            return null;
        }
        if (state == null) source.sendFailure(Component.literal((int) GroundIfvCombat.RANGE
                + "格内没有找到八轮步战车"));
        return state;
    }

    private static int status(CommandSourceStack source) {
        GroundIfvCombatState state = nearest(source, true);
        if (state == null) return 0;
        source.sendSuccess(() -> Component.literal(state.describe()), false);
        return 1;
    }

    private static int set(CommandSourceStack source, boolean enabled) {
        GroundIfvCombatState state = nearest(source, false);
        if (state == null) return 0;
        state.enabled = enabled;
        state.clearTarget(enabled ? "重新索敌" : "调试停火");
        source.sendSuccess(() -> Component.literal(state.describe() + "；此开关在卸载/重进后恢复默认开启"), false);
        return 1;
    }
}
