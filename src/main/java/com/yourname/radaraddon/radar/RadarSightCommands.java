package com.yourname.radaraddon.radar;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * /radarsight — 电磁透视给 OP。mode echo 普通玩家可用，但 /vsphys echo 总闸关掉就谁都开不了。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RadarSightCommands {

    public static final byte MODE_ALL = 0;
    public static final byte MODE_SWEEP = 1;
    public static final byte MODE_LOS = 2;
    public static final byte MODE_ATLAS = 3;
    public static final byte MODE_LOCK = 4;
    public static final byte MODE_EM = 5;
    public static final byte MODE_RF = 6;
    public static final byte MODE_ECHO = 7;

    public static final int LAYER_RAIN = 1;
    public static final int LAYER_FOG = 2;
    public static final int LAYER_DUCT = 4;
    public static final int LAYER_SKIP = 8;
    public static final int LAYER_FRESNEL = 16;
    public static final int LAYER_CLUTTER = 32;
    public static final int LAYER_MTI = 64;
    public static final int LAYER_EW = 128;
    public static final int LAYER_ATLAS = 256;
    public static final int LAYER_SAG = 512;
    public static final short LAYER_ALL = (short) (LAYER_RAIN | LAYER_FOG | LAYER_DUCT | LAYER_SKIP
            | LAYER_FRESNEL | LAYER_CLUTTER | LAYER_MTI | LAYER_EW | LAYER_ATLAS | LAYER_SAG);

    private RadarSightCommands() {}

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("radarsight")
                        .requires(s -> s.hasPermission(0))
                        .executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            if (!ctx.getSource().hasPermission(2)) {
                                p.sendSystemMessage(Component.literal(
                                        "§e回波用 §a/radarsight mode echo§e。其它模式要 OP。"));
                                return 0;
                            }
                            return toggle(p, null);
                        })
                        .then(Commands.argument("on", BoolArgumentType.bool())
                                .requires(s -> s.hasPermission(2))
                                .executes(ctx -> {
                            boolean on = BoolArgumentType.getBool(ctx, "on");
                            return set(ctx.getSource().getPlayerOrException(), on, null);
                        }))
                        .then(Commands.literal("help").requires(s -> s.hasPermission(2)).executes(ctx -> {
                            ctx.getSource().getPlayerOrException().sendSystemMessage(Component.literal(
                                    "§a/radarsight [true|false]  §7OP 电磁透视\n"
                                            + "§a/radarsight mode all|sweep|los|atlas|lock|em|rf|echo\n"
                                            + "§7echo 普通玩家可用；§e/vsphys echo off§7 后谁都开不了\n"
                                            + "§a/radarsight layer rain|fog|duct|skip|fresnel|clutter|mti|ew|atlas|sag|all on|off\n"
                                            + "§a/radarsight xray true|false  §7关深度测试看穿地形\n"
                                            + "§e波段色§7 L绿S黄C橙X红Ku粉  §bHPBW/2§7 锥张角  §c泄漏§7 红晕  §d品红§7 EA锥\n"
                                            + "§6琥珀§7 刀刃山脊  §5紫板§7 波导 DUCT  §3青环§7 SKIP\n"
                                            + "§c雨红§7 / §7雾灰  §6橙§7 陆杂波  §b海蓝§7 GIT  §e黄箭§7 MTI\n"
                                            + "§c红§7 火控锁  §a绿柱§7 atlas  §dHDN绿箭§7 vs 品红雪"));
                            return 1;
                        }))
                        .then(Commands.literal("mode")
                                .then(Commands.literal("echo").executes(ctx ->
                                        echoMode(ctx.getSource().getPlayerOrException())))
                                .then(Commands.literal("rcs").executes(ctx ->
                                        echoMode(ctx.getSource().getPlayerOrException())))
                                .then(Commands.argument("which", StringArgumentType.word())
                                        .requires(s -> s.hasPermission(2))
                                        .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    byte m = parseMode(StringArgumentType.getString(ctx, "which"));
                                    if (m < 0) {
                                        p.sendSystemMessage(Component.literal(
                                                "§cmode: all / sweep / los / atlas / lock / em / rf / echo"));
                                        return 0;
                                    }
                                    if (m == MODE_ECHO) return echoMode(p);
                                    RadarSightServer.setMode(p.getUUID(), m);
                                    if (!RadarSightServer.isOn(p.getUUID())) {
                                        RadarSightServer.setOn(p.getUUID(), true);
                                        RadarSightServer.syncEmpty(p, true, m);
                                    }
                                    p.sendSystemMessage(Component.literal("§a雷达透视 mode=" + name(m)));
                                    return 1;
                                })))
                        .then(Commands.literal("layer").requires(s -> s.hasPermission(2))
                                .then(Commands.argument("which", StringArgumentType.word())
                                        .then(Commands.argument("on", BoolArgumentType.bool()).executes(ctx -> {
                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                            String which = StringArgumentType.getString(ctx, "which");
                                            boolean on = BoolArgumentType.getBool(ctx, "on");
                                            int bit = parseLayer(which);
                                            if (bit == Integer.MIN_VALUE) {
                                                p.sendSystemMessage(Component.literal(
                                                        "§clayer: rain fog duct skip fresnel clutter mti ew atlas sag all"));
                                                return 0;
                                            }
                                            int cur = RadarSightServer.layers(p.getUUID());
                                            int next;
                                            if (bit == -1) {
                                                next = on ? (LAYER_ALL & 0xFFFF) : 0;
                                            } else {
                                                next = on ? (cur | bit) : (cur & ~bit);
                                            }
                                            RadarSightServer.setLayers(p.getUUID(), (short) next);
                                            if (!RadarSightServer.isOn(p.getUUID())) {
                                                RadarSightServer.setOn(p.getUUID(), true);
                                                RadarSightServer.syncEmpty(p, true, RadarSightServer.mode(p.getUUID()));
                                            }
                                            p.sendSystemMessage(Component.literal(
                                                    "§a雷达透视 layer " + which.toLowerCase() + "=" + (on ? "on" : "off")
                                                            + "  mask=" + Integer.toBinaryString(next & 0xFFFF)));
                                            return 1;
                                        }))))
                        .then(Commands.literal("xray").requires(s -> s.hasPermission(2))
                                .then(Commands.argument("on", BoolArgumentType.bool()).executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    boolean on = BoolArgumentType.getBool(ctx, "on");
                                    RadarSightServer.setXray(p.getUUID(), on);
                                    if (!RadarSightServer.isOn(p.getUUID())) {
                                        RadarSightServer.setOn(p.getUUID(), true);
                                        RadarSightServer.syncEmpty(p, true, RadarSightServer.mode(p.getUUID()));
                                    }
                                    p.sendSystemMessage(Component.literal("§a雷达透视 xray=" + on));
                                    return 1;
                                })))
        );
    }

    /** 普通玩家开关。总闸关着时打不开；已经开着再打一次就关掉。 */
    private static int echoMode(ServerPlayer p) {
        if (!com.yourname.radaraddon.ops.ServerOpsControl.echoSightEnabled(p.getServer())) {
            if (RadarSightServer.isOn(p.getUUID())
                    && RadarSightServer.mode(p.getUUID()) == MODE_ECHO) {
                RadarSightServer.setOn(p.getUUID(), false);
                RadarSightServer.syncEmpty(p, false, MODE_ECHO);
            }
            p.sendSystemMessage(Component.literal("§e回波透视已关。OP 用 /vsphys echo on 打开"));
            return 0;
        }
        if (RadarSightServer.isOn(p.getUUID())
                && RadarSightServer.mode(p.getUUID()) == MODE_ECHO) {
            RadarSightServer.setOn(p.getUUID(), false);
            RadarSightServer.syncEmpty(p, false, MODE_ECHO);
            p.sendSystemMessage(Component.literal("§e回波透视：关"));
            return 1;
        }
        RadarSightServer.setMode(p.getUUID(), MODE_ECHO);
        RadarSightServer.setOn(p.getUUID(), true);
        RadarSightServer.syncEmpty(p, true, MODE_ECHO);
        p.sendSystemMessage(Component.literal("§a雷达透视 mode=echo"));
        return 1;
    }

    private static int toggle(ServerPlayer p, Byte mode) {
        boolean next = !RadarSightServer.isOn(p.getUUID());
        return set(p, next, mode);
    }

    private static int set(ServerPlayer p, boolean on, Byte mode) {
        if (mode != null) RadarSightServer.setMode(p.getUUID(), mode);
        RadarSightServer.setOn(p.getUUID(), on);
        byte m = RadarSightServer.mode(p.getUUID());
        RadarSightServer.syncEmpty(p, on, m);
        if (on) {
            p.sendSystemMessage(Component.literal(
                    "§a雷达透视：开  mode=" + name(m)
                            + "  §e波段色 §bHPBW/2锥 §5波导 §3skip §c雨  §7/radarsight help"));
        } else {
            p.sendSystemMessage(Component.literal("§e雷达透视：关"));
        }
        return 1;
    }

    private static byte parseMode(String s) {
        if (s == null) return -1;
        return switch (s.toLowerCase()) {
            case "all" -> MODE_ALL;
            case "sweep", "scan", "beam" -> MODE_SWEEP;
            case "los", "terrain", "ridge" -> MODE_LOS;
            case "atlas", "stamp", "seen" -> MODE_ATLAS;
            case "lock", "contact", "paint" -> MODE_LOCK;
            case "em", "climate", "wx", "weather" -> MODE_EM;
            case "rf", "feed", "aperture", "hpbw" -> MODE_RF;
            case "echo", "rcs" -> MODE_ECHO;
            default -> -1;
        };
    }

    /** @return bit, -1 for all, MIN_VALUE if unknown */
    private static int parseLayer(String s) {
        if (s == null) return Integer.MIN_VALUE;
        return switch (s.toLowerCase()) {
            case "rain" -> LAYER_RAIN;
            case "fog" -> LAYER_FOG;
            case "duct", "waveguide" -> LAYER_DUCT;
            case "skip" -> LAYER_SKIP;
            case "fresnel", "knife" -> LAYER_FRESNEL;
            case "clutter", "git" -> LAYER_CLUTTER;
            case "mti" -> LAYER_MTI;
            case "ew", "jam" -> LAYER_EW;
            case "atlas", "stamp" -> LAYER_ATLAS;
            case "sag", "k", "earth" -> LAYER_SAG;
            case "all" -> -1;
            default -> Integer.MIN_VALUE;
        };
    }

    public static boolean layerOn(int layers, int bit) {
        return (layers & bit) != 0;
    }

    public static String name(byte m) {
        return switch (m) {
            case MODE_SWEEP -> "sweep";
            case MODE_LOS -> "los";
            case MODE_ATLAS -> "atlas";
            case MODE_LOCK -> "lock";
            case MODE_EM -> "em";
            case MODE_RF -> "rf";
            case MODE_ECHO -> "echo";
            default -> "all";
        };
    }
}
