package com.yourname.radaraddon.diag;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.CommandDispatcher;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.AiRwrSense;
import com.yourname.radaraddon.combat.ShipDamageLedger;
import com.yourname.radaraddon.sensor.RadarKernelStats;
import com.yourname.radaraddon.vs2.LookupStats;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RadarDiagCommands {

    private RadarDiagCommands() {}

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> d = event.getDispatcher();
        d.register(Commands.literal("radardiag")
                .requires(s -> s.hasPermission(2))
                .then(Commands.literal("pack").executes(ctx -> pack(ctx.getSource(), false)))
                .then(Commands.literal("profile").executes(ctx -> pack(ctx.getSource(), true)))
                .then(Commands.literal("irtrace")
                        .then(Commands.literal("on").executes(ctx -> irTrace(ctx.getSource(), true)))
                        .then(Commands.literal("off").executes(ctx -> irTrace(ctx.getSource(), false)))
                        .executes(ctx -> irDump(ctx.getSource()))));
        d.register(Commands.literal("radar_diag")
                .requires(s -> s.hasPermission(2))
                .then(Commands.literal("shipdamage")
                        .then(Commands.argument("id", LongArgumentType.longArg(1))
                                .executes(ctx -> shipDamage(ctx.getSource(), LongArgumentType.getLong(ctx, "id")))))
                .then(Commands.literal("kernel")
                        .executes(ctx -> kernel(ctx.getSource(), false))
                        .then(Commands.literal("reset")
                                .executes(ctx -> kernel(ctx.getSource(), true))))
                .then(Commands.literal("vslookup")
                        .executes(ctx -> vslookup(ctx.getSource(), false))
                        .then(Commands.literal("reset")
                                .executes(ctx -> vslookup(ctx.getSource(), true)))
                        .then(Commands.literal("selftest")
                                .then(Commands.argument("n", IntegerArgumentType.integer(1, 200000))
                                        .executes(ctx -> vslookupSelftest(ctx.getSource(),
                                                IntegerArgumentType.getInteger(ctx, "n"))))))
                .then(Commands.literal("airwr")
                        .then(Commands.literal("on").executes(ctx -> airwr(ctx.getSource(), true)))
                        .then(Commands.literal("off").executes(ctx -> airwr(ctx.getSource(), false)))));
        // selftest runs on the server thread; n=200000 can stall it. Client-thread lookups also increment LookupStats. Run vslookup reset before a spark sample.
    }

    private static int vslookup(CommandSourceStack source, boolean reset) {
        if (reset) LookupStats.reset();
        String text = LookupStats.report() + " api=" + VS2ReflectionHelper.vsApiResolved();
        source.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static int vslookupSelftest(CommandSourceStack source, int n) {
        ServerLevel level = source.getLevel();
        Vec3 at = source.getPosition();
        BlockPos origin = BlockPos.containing(at.x, at.y, at.z);
        String text = VS2ReflectionHelper.lookupSelftest(level, origin, n)
                + " | synchronous on the server thread (n=200000 can stall); client-thread lookups also increment LookupStats; run vslookup reset before a spark sample";
        source.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static int airwr(CommandSourceStack source, boolean on) {
        AiRwrSense.setTrace(on);
        source.sendSuccess(() -> Component.literal(on ? "§a[ai-rwr] 开" : "§e[ai-rwr] 关"), false);
        return 1;
    }

    private static int kernel(CommandSourceStack source, boolean reset) {
        if (reset) RadarKernelStats.reset();
        String text = RadarKernelStats.report();
        source.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static int shipDamage(CommandSourceStack source, long shipId) {
        ServerLevel level = source.getLevel();
        long now;
        String world;
        try {
            now = level.getGameTime();
            world = level.dimension().location().toString();
        } catch (Throwable ignored) {
            source.sendFailure(Component.literal("读不到这个世界的船体账本"));
            return 0;
        }
        String text = ShipDamageLedger.describe(world, shipId, now);
        source.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static int pack(CommandSourceStack source, boolean profile) {
        ServerPlayer player = source.getEntity() instanceof ServerPlayer sp ? sp : null;
        if (profile && !RadarDiagGate.on()) {
            source.sendSuccess(() -> Component.literal("§e诊断记录是关的。打开 /vsphys gui 的开关页后再采样。"), false);
            return 0;
        }
        if (profile) {
            source.sendSuccess(() -> Component.literal("§e正在采样，大约 20 秒，服务端会短暂停顿。"), false);
        } else if (RadarDiagPack.wantsBuild()) {
            source.sendSuccess(() -> Component.literal("§e正在打包。"), false);
            return 0;
        } else {
            source.sendSuccess(() -> Component.literal("§a正在打包，完成后送到本机 radaraddon/inbox。"), false);
        }
        RadarDiagPack.request(player, source.getServer(), profile);
        return 1;
    }

    private static int irTrace(CommandSourceStack source, boolean on) {
        com.yourname.radaraddon.guidance.aam.IrShotTrace.setEnabled(on);
        source.sendSuccess(() -> Component.literal(on ? "§a红外追踪开" : "§e红外追踪关"), false);
        return 1;
    }

    private static int irDump(CommandSourceStack source) {
        String text = com.yourname.radaraddon.guidance.aam.IrShotTrace.dump();
        // IR-R2: scan budget counters (scans / deferred by budget) so lag reports can be checked against the seeker load.
        String stats = com.yourname.radaraddon.guidance.ir.IrScanBudget.stats();
        source.sendSuccess(() -> Component.literal((text.isEmpty() ? "§e没有红外追踪" : text) + "\n§7" + stats), false);
        return 1;
    }
}
