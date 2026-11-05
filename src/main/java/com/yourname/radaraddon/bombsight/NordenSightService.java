package com.yourname.radaraddon.bombsight;

import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * NB-1: who sits in which bombsight (one sight per player), logout / dimension change / server stop cleanup, and
 * {@code /radar_bombsight diag on|off} (OP; release / impact log lines, on by default). Static state is cleared on server stop.
 * Top-level class.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class NordenSightService {
    private static final Map<UUID, NordenSeat> SEATS = new ConcurrentHashMap<>();
    private static volatile boolean diag = true;

    private NordenSightService() {}

    static boolean diag() { return diag; }

    static void track(UUID player, ServerLevel level, BlockPos pos) { SEATS.put(player, new NordenSeat(level.dimension(), pos.immutable())); }

    static void untrack(UUID player) { SEATS.remove(player); }

    /** Leaving another sight before entering this one. */
    static void leaveOthers(ServerPlayer sp, NordenSightBlockEntity entering) {
        NordenSeat s = SEATS.get(sp.getUUID());
        if (s == null || s.pos().equals(entering.getBlockPos())) return;
        leave(sp, s);
    }

    private static void leave(ServerPlayer sp, NordenSeat s) {
        SEATS.remove(sp.getUUID());
        ServerLevel lv = sp.server.getLevel(s.dimension());
        if (lv != null && ExistingBlockEntities.get(lv, s.pos()) instanceof NordenSightBlockEntity be && be.isOperator(sp)) be.release();
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) {
            NordenSeat s = SEATS.get(sp.getUUID());
            if (s != null) leave(sp, s);
        }
    }

    @SubscribeEvent
    public static void onDimension(PlayerEvent.PlayerChangedDimensionEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) {
            NordenSeat s = SEATS.get(sp.getUUID());
            if (s != null) leave(sp, s);
        }
    }

    @SubscribeEvent
    public static void onStopping(ServerStoppingEvent e) { SEATS.clear(); diag = true; }

    @SubscribeEvent
    public static void onCommands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("radar_bombsight").requires(s -> s.hasPermission(2))
                .then(Commands.literal("diag")
                        .then(Commands.literal("on").executes(c -> { diag = true; c.getSource().sendSuccess(() -> Component.literal("bombsight diag on"), false); return 1; }))
                        .then(Commands.literal("off").executes(c -> { diag = false; c.getSource().sendSuccess(() -> Component.literal("bombsight diag off"), false); return 1; }))));
    }
}
