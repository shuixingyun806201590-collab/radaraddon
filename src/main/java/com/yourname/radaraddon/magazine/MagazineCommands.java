package com.yourname.radaraddon.magazine;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.MagazineBlockEntity;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * /maglog — 弹药库诊断日志与测试伤害/殉爆。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MagazineCommands {

    private MagazineCommands() {}

    @SubscribeEvent
    public static void onStart(ServerStartingEvent event) {
        MagazineDiagLog.ensureOpen(event.getServer());
        MagazineDiagLog.info("CTRL", "server starting; " + MagazineDiagLog.statusLine());
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        MagazineDiagLog.info("CTRL", "server stopping");
        MagazineDiagLog.close();
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("maglog")
                        .requires(s -> s.hasPermission(2))
                        .then(Commands.literal("on").executes(ctx -> {
                            MagazineDiagLog.ensureOpen(ctx.getSource().getServer());
                            MagazineDiagLog.setEnabled(true);
                            ctx.getSource().sendSuccess(() -> Component.literal(MagazineDiagLog.statusLine()), true);
                            return 1;
                        }))
                        .then(Commands.literal("off").executes(ctx -> {
                            MagazineDiagLog.setEnabled(false);
                            ctx.getSource().sendSuccess(() -> Component.literal(MagazineDiagLog.statusLine()), true);
                            return 1;
                        }))
                        .then(Commands.literal("status").executes(ctx -> {
                            ctx.getSource().sendSuccess(() -> Component.literal(MagazineDiagLog.statusLine()), false);
                            return 1;
                        }))
                        .then(Commands.literal("flush").executes(ctx -> {
                            MagazineDiagLog.flush();
                            ctx.getSource().sendSuccess(() -> Component.literal("flushed " + MagazineDiagLog.statusLine()), true);
                            return 1;
                        }))
                        .then(Commands.literal("watch")
                                .then(Commands.literal("on").executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    MagazineDiagLog.ensureOpen(ctx.getSource().getServer());
                                    MagazineDiagLog.setEnabled(true);
                                    MagazineDiagLog.setChatWatch(true, p);
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "watch ON — HURT/COOKOFF/CBC 会打到聊天。 " + MagazineDiagLog.statusLine()), true);
                                    return 1;
                                }))
                                .then(Commands.literal("off").executes(ctx -> {
                                    MagazineDiagLog.setChatWatch(false, null);
                                    ctx.getSource().sendSuccess(() -> Component.literal("watch OFF"), true);
                                    return 1;
                                })))
                        .then(Commands.literal("snap").executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            MagazineBlockEntity mag = lookingMagazine(p);
                            if (mag == null) {
                                ctx.getSource().sendFailure(Component.literal("请准心对准弹药库（或先 /maglog near）"));
                                return 0;
                            }
                            MagazineBlockEntity c = mag.getController();
                            if (c == null) return 0;
                            if (!(p.level() instanceof ServerLevel sl)) return 0;
                            String line = MagazineDiagSnapshots.format(c);
                            MagazineDiagSnapshots.writeSnap(sl, c, "look@" + p.getGameProfile().getName());
                            ctx.getSource().sendSuccess(() -> Component.literal("[SNAP] " + line), false);
                            return 1;
                        }))
                        .then(Commands.literal("near")
                                .executes(ctx -> near(ctx.getSource().getPlayerOrException(), 16))
                                .then(Commands.argument("radius", IntegerArgumentType.integer(4, 48))
                                        .executes(ctx -> near(
                                                ctx.getSource().getPlayerOrException(),
                                                IntegerArgumentType.getInteger(ctx, "radius")))))
                        .then(Commands.literal("mark")
                                .then(Commands.argument("note", StringArgumentType.greedyString())
                                        .executes(ctx -> {
                                            String note = StringArgumentType.getString(ctx, "note");
                                            MagazineDiagLog.banner("MARK " + note);
                                            MagazineDiagLog.info("MARK", note);
                                            MagazineDiagLog.flush();
                                            ctx.getSource().sendSuccess(() -> Component.literal("marked: " + note), true);
                                            return 1;
                                        })))
                        .then(Commands.literal("hurt")
                                .then(Commands.argument("amount", IntegerArgumentType.integer(1, 500))
                                        .executes(ctx -> {
                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                            int amt = IntegerArgumentType.getInteger(ctx, "amount");
                                            MagazineBlockEntity mag = lookingMagazine(p);
                                            if (mag == null) {
                                                ctx.getSource().sendFailure(Component.literal("请准心对准弹药库"));
                                                return 0;
                                            }
                                            MagazineBlockEntity c = mag.getController();
                                            if (c == null) return 0;
                                            c.applyDamage(amt, "cmd_hurt by " + p.getGameProfile().getName());
                                            String line = MagazineDiagSnapshots.format(c);
                                            ctx.getSource().sendSuccess(() -> Component.literal(
                                                    "hurt " + amt + " → " + line), true);
                                            return 1;
                                        })))
                        .then(Commands.literal("cookoff").executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            MagazineBlockEntity mag = lookingMagazine(p);
                            if (mag == null) {
                                ctx.getSource().sendFailure(Component.literal("请准心对准弹药库"));
                                return 0;
                            }
                            MagazineBlockEntity c = mag.getController();
                            if (c == null) return 0;
                            MagazineDiagLog.info("CMD", "force cookoff " + c.getBlockPos()
                                    + " vol=" + c.getVolume());
                            MagazineCookoff.detonate(c);
                            ctx.getSource().sendSuccess(() -> Component.literal("cookoff forced"), true);
                            return 1;
                        })
                        .then(Commands.literal("large").executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            MagazineBlockEntity mag = lookingMagazine(p);
                            if (mag == null) {
                                ctx.getSource().sendFailure(Component.literal("请准心对准弹药库"));
                                return 0;
                            }
                            MagazineBlockEntity c = mag.getController();
                            if (c == null) return 0;
                            MagazineDiagLog.info("CMD", "force LARGE cookoff (nuke FX + missile power) "
                                    + c.getBlockPos());
                            MagazineCookoff.detonate(c, true);
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    "large cookoff: nuke particles/sound/shake, missile-tier blast (no TNT)"), true);
                            return 1;
                        })))
        );
    }

    private static int near(ServerPlayer p, int radius) {
        if (!(p.level() instanceof ServerLevel sl)) return 0;
        List<MagazineBlockEntity> list = MagazineDiagSnapshots.findNear(p, radius);
        MagazineDiagLog.banner("NEAR r=" + radius + " n=" + list.size()
                + " by " + p.getGameProfile().getName());
        if (list.isEmpty()) {
            MagazineDiagLog.event(sl, "SNAP", "near: none found (try on ship deck / larger radius)");
            MagazineDiagLog.flush();
            p.sendSystemMessage(Component.literal("[maglog] near: 附近没有弹药库控制器"));
            return 0;
        }
        int i = 0;
        for (MagazineBlockEntity c : list) {
            String line = MagazineDiagSnapshots.format(c);
            MagazineDiagLog.event(sl, "SNAP", "#" + (++i) + " " + line);
            p.sendSystemMessage(Component.literal("[SNAP #" + i + "] " + line));
        }
        MagazineDiagLog.flush();
        return list.size();
    }

    private static MagazineBlockEntity lookingMagazine(ServerPlayer p) {
        HitResult hit = p.pick(8.0, 0f, false);
        if (!(hit instanceof BlockHitResult bh)) return null;
        BlockPos pos = bh.getBlockPos();
        if (!(p.level() instanceof ServerLevel sl)) return null;
        BlockEntity be = sl.getBlockEntity(pos);
        return be instanceof MagazineBlockEntity m ? m : null;
    }
}
