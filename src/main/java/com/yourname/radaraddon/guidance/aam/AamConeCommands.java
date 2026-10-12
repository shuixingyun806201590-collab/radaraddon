package com.yourname.radaraddon.guidance.aam;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** /aamcone [true|false] — 客户端画红色导引头视场锥。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AamConeCommands {

    private static final Map<UUID, Boolean> ENABLED = new ConcurrentHashMap<>();

    private AamConeCommands() {}

    public static boolean isEnabled(UUID player) {
        return Boolean.TRUE.equals(ENABLED.get(player));
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("aamcone")
                        .executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            boolean next = !isEnabled(p.getUUID());
                            ENABLED.put(p.getUUID(), next);
                            sync(p, next);
                            p.sendSystemMessage(Component.literal(
                                    next ? "§a导引头视场锥：开（红锥：空空+反辐射）" : "§e导引头视场锥：关"));
                            return 1;
                        })
                        .then(Commands.argument("on", BoolArgumentType.bool()).executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            boolean on = BoolArgumentType.getBool(ctx, "on");
                            ENABLED.put(p.getUUID(), on);
                            sync(p, on);
                            p.sendSystemMessage(Component.literal(
                                    on ? "§a导引头视场锥：开（红锥：空空+反辐射）" : "§e导引头视场锥：关"));
                            return 1;
                        }))
        );
    }

    private static void sync(ServerPlayer p, boolean on) {
        RadarAddonNetwork.INSTANCE.send(
                PacketDistributor.PLAYER.with(() -> p),
                new AamConeDebugPacket(on));
    }
}
