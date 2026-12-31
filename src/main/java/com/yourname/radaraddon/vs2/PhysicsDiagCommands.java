package com.yourname.radaraddon.vs2;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.arena.ArenaOps;
import com.yourname.radaraddon.network.PhysDiagActionPacket;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * /vsphys — 物理遥测；/vsphys gui — 打开智能诊断界面。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class PhysicsDiagCommands {

    /** 重遥测/实验默认关；/vsphys diag on 或跑分时开启 */
    public static volatile boolean heavyDiagEnabled = false;

    private static int islandUntil;
    private static final java.util.Map<String, java.util.List<String>> islandPages = new java.util.HashMap<>();

    private PhysicsDiagCommands() {}

    private static int lod(CommandSourceStack source,Boolean value) {
        if (value!=null) IslandControl.enable(value);
        source.sendSuccess(()->Component.literal(IslandControl.status()),false);
        return 1;
    }

    private static int isolate(CommandSourceStack source,long id) {
        boolean ok=PhysAttributionExperiment.start(source.getLevel(),id,false);
        source.sendSuccess(()->Component.literal(PhysAttributionExperiment.conclusion()),false);
        return ok?1:0;
    }

    private static int idle(CommandSourceStack src, Boolean value) {
        if (value != null) ShipQosManager.setAutoSleep(value);
        if (Boolean.FALSE.equals(value)) IdleShipGate.releaseDisabled();
        double tps = VS2ReflectionHelper.samplePipeline(src.getServer()).tps();
        String reading = String.format(java.util.Locale.ROOT, " · PhysTPS %s · MSPT %.2f",
                tps < 0 ? "未知" : String.format(java.util.Locale.ROOT, "%.1f", tps),
                src.getServer().getAverageTickTime());
        String counts = IdleShipGate.counts(src.getServer());
        src.sendSuccess(() -> Component.literal("[vsphys] " + IdleShipGate.status() + reading
                + " · 远停/唤醒 " + VSPhysicsSoftTuner.farShipSleepDist + "/" + VSPhysicsSoftTuner.farShipWakeDist
                + " 格 · 轮组跳过 " + VsPhysics.skippedWheels()), false);
        src.sendSuccess(() -> Component.literal(counts), false);
        return 1;
    }

    private static int islands(CommandSourceStack src, int page) {
        int tick = src.getServer().getTickCount();
        islandUntil = tick + 1200;
        PhysicsIslandTelemetry.configure(true, true);
        String key = src.getTextName();
        if (page == 1 || !islandPages.containsKey(key)) {
            var rows = new java.util.ArrayList<String>();
            var snap = PhysicsIslandTelemetry.peek();
            int frames = PhysicsIslandTelemetry.frames();
            if (frames == 0) {
                src.sendSuccess(() -> Component.literal("[vsphys] 已开启 60 秒采样，请 1 秒后重试。持续无帧请检查 VS 版本和物理线程。"), false);
                islandPages.remove(key);
                return 0;
            }
            rows.add(String.format(java.util.Locale.ROOT,
                    "tick %d · %d 世界步 · 分岛累计 %.3f ms · 施力队列 %d 次 · 各世界峰值帧内耗时占比",
                    tick, frames, snap.worldPreNs()/1e6, snap.forceFlushHits()));
            for (IslandCost r : PhysicsIslandTelemetry.details()) {
                String name = "W" + r.world() + " 岛 " + r.island();
                rows.add(String.format(java.util.Locale.ROOT, "%s · %d 刚体 · %.3f ms · %.1f%% · 已映射 %d",
                        name, r.bodies(), r.nanos()/1e6, 100.0*r.nanos()/r.frameWork(), r.ships().size()));
                for (int i = 0; i < r.ships().size(); i += 12)
                    rows.add(name + " 船 " + r.ships().subList(i, Math.min(i+12, r.ships().size())));
            }
            if (rows.size() == 1) rows.add(snap.islandCount() == 0
                    ? "此窗口未观测到非空动态岛" : "详细采样刚开启，请 1 秒后重试");
            islandPages.put(key, rows);
        }
        var rows = islandPages.get(key);
        int pages = (rows.size()+7)/8;
        if (page > pages) {
            src.sendFailure(Component.literal("本次采样共 " + pages + " 页"));
            return 0;
        }
        src.sendSuccess(() -> Component.literal("[vsphys] " + page + "/" + pages
                + (page < pages ? " · /vsphys islands " + (page+1) : "")), false);
        for (String line : rows.subList((page-1)*8, Math.min(page*8, rows.size())))
            src.sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    private static void changed(Object world, net.minecraft.core.BlockPos pos) {
        if (world instanceof ServerLevel level && (IdleShipGate.tracking() || IslandControl.enabled()) && VsPhysics.isLiveLevel(level)
                && VsPhysics.isShipyardBlock(level, pos)) VsPhysics.wake(VsPhysics.shipAt(level, pos));
    }

    @SubscribeEvent
    public static void onChunkUnload(net.minecraftforge.event.level.ChunkEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        GiantTerrain.unload(level,event.getChunk().getPos());
        if (!IdleShipGate.hasSleepers()) return;
        var pos = event.getChunk().getPos().getWorldPosition();
        if (VsPhysics.isShipyardBlock(level, pos)) VsPhysics.beforeShipUnload(VsPhysics.shipId(VsPhysics.shipAt(level, pos)));
    }

    @SubscribeEvent
    public static void onPlace(net.minecraftforge.event.level.BlockEvent.EntityPlaceEvent event) {
        changed(event.getLevel(), event.getPos());
    }

    @SubscribeEvent
    public static void onBreak(net.minecraftforge.event.level.BlockEvent.BreakEvent event) {
        changed(event.getLevel(), event.getPos());
    }

    @SubscribeEvent
    public static void onInteract(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
        changed(event.getLevel(), event.getPos());
    }

    @SubscribeEvent
    public static void onMount(net.minecraftforge.event.entity.EntityMountEvent event) {
        var seat = event.getEntityBeingMounted();
        if (event.isMounting() && seat != null && seat.level() instanceof ServerLevel level
                && (IdleShipGate.tracking() || IslandControl.enabled()) && VsPhysics.isLiveLevel(level)) {
            VsPhysics.wake(VsPhysics.entityShip(seat));
            changed(level, seat.blockPosition());
        }
    }

    @SubscribeEvent
    public static void onDamage(com.yourname.radaraddon.combat.ShipDamageEvent event) {
        if (event.targetShipId <= 0 || !(event.amount > 0)) return;
        GiantBuoyancy.shock(event.targetShipId);
        GiantBuoyancy.shock(event.attackerShipId);
        if (DockAnchor.watching(event.targetShipId)) ShipQosManager.ensureAwakeForControl(event.targetShipId);
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START && VS2ReflectionHelper.isVS2Present()) {
            GiantTerrain.tick(event.getServer());
            if (event.getServer().getTickCount()%10 == 0) GiantBuoyancy.publish(event.getServer());
        }
        if (event.phase != TickEvent.Phase.END) return;
        int tc = event.getServer().getTickCount();
        boolean scoreBusy = PhysScoreRunner.busy();

        // 物理线程施力只排队唤醒，这里在服务端线程执行（不在物理线程遍历维度/改 static）
        ShipQosManager.drainPendingControlWakes();
        if (DockAnchor.monitoring()) {
            for (var player : event.getServer().getPlayerList().getPlayers()) {
                if (!player.isPassenger() || (player.xxa == 0 && player.zza == 0)) continue;
                long id = VsPhysics.shipId(VsPhysics.seatedShip(player));
                if (DockAnchor.watching(id)) ShipQosManager.ensureAwakeForControl(id);
            }
        }
        if (VS2ReflectionHelper.isVS2Present()) {
            if (tc % 5 == 0) {
                boolean profiling=IslandProfiler.active(tc);
                if (profiling!=ShipCostMeter.enabled()) ShipCostMeter.configure(profiling);
                boolean detail = heavyDiagEnabled || scoreBusy || tc < islandUntil;
                if (tc >= islandUntil && !islandPages.isEmpty()) islandPages.clear();
                PhysicsIslandTelemetry.configure(detail || profiling || IslandControl.enabled() || ShipQosManager.isAutoSleep() || DockAnchor.enabled(), detail);
                PhysicsIslandTelemetry.publish();
                try {
                    PhysAttributionExperiment.tick(event.getServer());
                    IslandControl.tick(event.getServer());
                    IslandProfiler.sample(event.getServer(),tc);
                } catch (RuntimeException failure) {
                    PhysAttributionExperiment.clear(event.getServer().overworld());
                    IslandProfiler.clear();
                    RadarAddonMod.LOGGER.error("[vsphys] reset profile and island schedule",failure);
                }
            }
            IdleShipGate.tick(event.getServer());
        }

        // 跑分施力：仅忙碌时每 tick；空闲几乎零开销
        for (ServerLevel level : event.getServer().getAllLevels()) {
            PhysScoreRunner.tick(level);
        }

        // QoS / 告警：轻量常开（降频），与重遥测解耦
        // tickCount 和 gameTime 差一个存档决定的常数：两边各取模会让巡检只在约 1/10 的开服里运行
        if (tc % ShipQosManager.CHECK_INTERVAL == 0) {
            for (ServerLevel level : event.getServer().getAllLevels()) {
                ShipQosManager.serverTick(level);
            }
        }
        if (tc % 20 == 0) {
            PhysAutoRemediation.tick(event.getServer());
            try {
                PhysicsHistoryLog.ensureLoaded();
                var pipe = VS2ReflectionHelper.samplePipeline(event.getServer());
                if (!heavyDiagEnabled && !scoreBusy) {
                    PhysicsHistoryLog.onPipelineSample(pipe, event.getServer());
                }
                PhysTpsHudPush.tick(event.getServer(), pipe);
                com.yourname.radaraddon.debug.AgentDebugLog.vsphysSample(
                        pipe, VS2ReflectionHelper.lastPipePath());
            } catch (Throwable t) {
                com.yourname.radaraddon.debug.AgentDebugLog.error(
                        com.yourname.radaraddon.debug.AgentDebugLog.CAT_VSPHYS,
                        "PhysicsDiagCommands.onTick", "UNCAUGHT",
                        "pipeline sample failed", t, "{}");
            }
        }

        // 重诊断默认关：/vsphys diag on 或跑分中才开遥测/实验/线程提权
        if (!heavyDiagEnabled && !scoreBusy) return;

        if (tc % 5 != 0) return;
        for (ServerLevel level : event.getServer().getAllLevels()) {
            PhysicsTelemetry.tick(level);
            TaovControlLoadGovernor.tick(level);
            try {
                PhysBenchExperiment.tick(level);
            } catch (Throwable t) {
                RadarAddonMod.LOGGER.warn("[vsphys] bench tick failed: {}", t.toString());
            }
        }
        // 每 5 秒：历史 + 扫物理线程提权
        if (tc % 100 == 0) {
            PhysicsHistoryLog.ensureLoaded();
            PhysicsThreadBooster.ensureLoaded();
            PhysicsThreadBooster.sweepNamedThreads();
            for (ServerLevel level : event.getServer().getAllLevels()) {
                PhysicsHistoryLog.onTelemetry(level, PhysicsTelemetry.snapshot(level));
            }
        }
        if (tc % 40 == 0) {
            PhysicsThreadBooster.sweepNamedThreads();
        }
    }

    @SubscribeEvent
    public static void onStart(ServerStartingEvent event) {
        IslandProfiler.clear();
        VSPhysicsSoftTuner.ensureLoaded();
        IdleShipGate.clear();
        islandUntil = 0;
        islandPages.clear();
        try {
            VsPhysInvasiveToggles.migrateOnce(event.getServer());
        } catch (Throwable ignored) {
        }
        try {
            PhysicsVoxelGovernor.resetBaseline();
        } catch (Throwable ignored) {
        }
        try {
            com.yourname.radaraddon.debug.WorldTelemetry.start(event.getServer());
        } catch (Throwable ignored) {
        }
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        GiantTerrain.clear();
        GiantBuoyancy.clear();
        // 静态锁/排队唤醒按船 id 记：集成服换存档 id 会复用，不能带过去。
        // QoS 自己冻住的船放回可动（临时冻结不能随存档变成永久 static）；别人设的 static 不碰。
        try {
            ShipQosManager.releaseOwnFreezes(event.getServer());
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.warn("[vsphys] releaseOwnFreezes failed", t);
        }
        PhysAttributionExperiment.clear(event.getServer().overworld());
        IslandProfiler.clear();
        PhysicsIslandTelemetry.configure(false, false);
        islandPages.clear();
        VsPhysics.releaseAllStaticHolds();
        ShipQosManager.clearPendingControlWakes();
        ShipForceLedger.endSession();
        try {
            com.yourname.radaraddon.debug.WorldTelemetry.stop();
        } catch (Throwable ignored) {
        }
        try {
            PhysicsHistoryLog.saveQuiet();
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.warn("[vsphys] PhysicsHistoryLog.saveQuiet failed: {}", t.toString());
            com.yourname.radaraddon.debug.AgentDebugLog.error(
                    com.yourname.radaraddon.debug.AgentDebugLog.CAT_VSPHYS,
                    "PhysicsDiagCommands.onStop", "UNCAUGHT",
                    "saveQuiet failed", t, "{}");
        }
        try {
            for (ServerLevel level : event.getServer().getAllLevels()) {
                PhysBenchExperiment.clear(level);
                PhysScoreRunner.clear(level);
            }
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.warn("[vsphys] shutdown clear failed: {}", t.toString());
        }
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("vsphys")
                        .requires(s -> s.hasPermission(3))
                        .then(Commands.literal("giant").executes(ctx -> {
                            for (String line : java.util.List.of(GiantTerrain.status(),GiantVoxels.status(),
                                    GiantBuoyancy.status(),DockAnchor.status()))
                                ctx.getSource().sendSuccess(() -> Component.literal("[vsphys] " + line),false);
                            return 1;
                        }))
                        .then(Commands.literal("profile")
                                .then(Commands.literal("heat").then(Commands.argument("ship",LongArgumentType.longArg(1))
                                        .then(Commands.argument("token",LongArgumentType.longArg(1))
                                        .executes(ctx -> IslandSourceTrace.heat(ctx.getSource(),LongArgumentType.getLong(ctx,"ship"),
                                                LongArgumentType.getLong(ctx,"token"))))))
                                .then(Commands.literal("trace").then(Commands.argument("ship",LongArgumentType.longArg(1))
                                        .executes(ctx -> IslandSourceTrace.request(ctx.getSource(),LongArgumentType.getLong(ctx,"ship")))))
                                .executes(ctx -> IslandProfiler.open(ctx.getSource(),0,false))
                                .then(Commands.literal("watch").executes(ctx -> IslandProfiler.open(ctx.getSource(),0,true)))
                                .then(Commands.argument("ship",LongArgumentType.longArg(1)).executes(ctx ->
                                        IslandProfiler.open(ctx.getSource(),LongArgumentType.getLong(ctx,"ship"),false))))
                        .then(Commands.literal("locate").then(Commands.argument("ship",LongArgumentType.longArg(1)).executes(ctx -> {
                            var p=ctx.getSource().getPlayerOrException();
                            String err=VS2ShipOps.teleportPlayerToShip(p,LongArgumentType.getLong(ctx,"ship"),"",0,0,0);
                            if(err!=null) ctx.getSource().sendFailure(Component.literal(err));
                            return err==null?1:0;
                        })))
                        .then(Commands.literal("export").executes(ctx -> IslandProfiler.export(ctx.getSource())))
                        .then(Commands.literal("lod")
                                .executes(ctx -> lod(ctx.getSource(),null))
                                .then(Commands.literal("on").executes(ctx -> lod(ctx.getSource(),true)))
                                .then(Commands.literal("off").executes(ctx -> lod(ctx.getSource(),false))))
                        .then(Commands.literal("isolate")
                                .executes(ctx -> {
                                    ctx.getSource().sendSuccess(()->Component.literal(PhysAttributionExperiment.conclusion()),false);
                                    return 1;
                                })
                                .then(Commands.literal("cancel").executes(ctx -> {
                                    PhysAttributionExperiment.clear(ctx.getSource().getLevel());return 1;
                                }))
                                .then(Commands.argument("ship",LongArgumentType.longArg(1)).executes(ctx ->
                                        isolate(ctx.getSource(),LongArgumentType.getLong(ctx,"ship")))))
                        .then(Commands.literal("idle")
                                .executes(ctx -> idle(ctx.getSource(), null))
                                .then(Commands.literal("on").executes(ctx -> idle(ctx.getSource(), true)))
                                .then(Commands.literal("off").executes(ctx -> idle(ctx.getSource(), false))))
                        .then(Commands.literal("islands")
                                .executes(ctx -> islands(ctx.getSource(), 1))
                                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                        .executes(ctx -> islands(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "page")))))
                        .then(Commands.literal("gui").executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            PhysDiagActionPacket.open(p);
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    "§a已打开 VS 物理诊断台（重遥测仍关，需要时 /vsphys diag on）"), false);
                            return 1;
                        }))
                        .then(Commands.literal("diag")
                                .executes(ctx -> {
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§b[vsphys] heavyDiag=" + heavyDiagEnabled
                                                    + " · /vsphys diag on|off"), false);
                                    return 1;
                                })
                                .then(Commands.literal("on").executes(ctx -> {
                                    heavyDiagEnabled = true;
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§a[vsphys] 重诊断已开（遥测/实验/线程提权）"), false);
                                    return 1;
                                }))
                                .then(Commands.literal("off").executes(ctx -> {
                                    heavyDiagEnabled = false;
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§e[vsphys] 重诊断已关（QoS/告警仍降频运行，PhysTPS 仍轻量记录）"), false);
                                    return 1;
                                })))
                        .then(Commands.literal("hud")
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    boolean on = PhysTpsHudPush.toggle(p);
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            on ? "§a已开启服务端 PhysTPS 覆盖层（左上角）"
                                                    : "§7已关闭服务端 PhysTPS 覆盖层"), false);
                                    return 1;
                                })
                                .then(Commands.literal("on").executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    PhysTpsHudPush.set(p, true);
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§a已开启服务端 PhysTPS 覆盖层"), false);
                                    return 1;
                                }))
                                .then(Commands.literal("off").executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    PhysTpsHudPush.set(p, false);
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§7已关闭服务端 PhysTPS 覆盖层"), false);
                                    return 1;
                                })))
                        .then(Commands.literal("tps").executes(ctx -> {
                            var m = VS2ReflectionHelper.samplePipeline(ctx.getSource().getServer());
                            ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                                    java.util.Locale.ROOT,
                                    "§b[vsphys] 服务端管线 hooked=%s PhysTPS=%s RUN=%s voxels=%s path=%s",
                                    m.hooked(),
                                    m.tps() < 0 ? "—" : String.format(java.util.Locale.ROOT, "%.1f", m.tps()),
                                    m.running(),
                                    m.voxels() < 0 ? "—" : Integer.toString(m.voxels()),
                                    VS2ReflectionHelper.lastPipePath())), false);
                            return 1;
                        }))
                        .then(Commands.literal("log").executes(ctx -> {
                            var p = com.yourname.radaraddon.debug.AgentDebugLog.gameFile();
                            var telem = com.yourname.radaraddon.debug.WorldTelemetry.dir();
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    "§b[vsphys] agent NDJSON: "
                                            + (p == null ? "unavailable" : p.toAbsolutePath())), false);
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    "§b[vsphys] world telem: "
                                            + (telem == null ? "(not started)" : telem.toAbsolutePath())
                                            + "  pointer radaraddon/debug/current-world.txt"), false);
                            return 1;
                        }))
                        .then(Commands.literal("telem")
                                .executes(ctx -> {
                                    var telem = com.yourname.radaraddon.debug.WorldTelemetry.dir();
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§b[vsphys] telem="
                                                    + (com.yourname.radaraddon.debug.WorldTelemetry.enabled()
                                                    ? "on" : "off")
                                                    + "  dir="
                                                    + (telem == null ? "(not started)" : telem.toAbsolutePath())),
                                            false);
                                    return 1;
                                })
                                .then(Commands.literal("on").executes(ctx -> {
                                    com.yourname.radaraddon.debug.WorldTelemetry.setEnabled(true);
                                    try {
                                        com.yourname.radaraddon.debug.WorldTelemetry.start(
                                                ctx.getSource().getServer());
                                    } catch (Throwable ignored) {
                                    }
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§a[vsphys] world telemetry on"), false);
                                    return 1;
                                }))
                                .then(Commands.literal("off").executes(ctx -> {
                                    com.yourname.radaraddon.debug.WorldTelemetry.setEnabled(false);
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§e[vsphys] world telemetry off（不再写存档 telemetry）"), false);
                                    return 1;
                                })))
                        .then(Commands.literal("report").executes(ctx -> {
                            String msg = PhysicsHistoryLog.exportReport(ctx.getSource().getServer());
                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                            return 1;
                        }))
                        .then(Commands.literal("imports").executes(ctx -> {
                            var lines = com.yourname.radaraddon.shipyard.BlueprintImportOps.vsphysLines(
                                    ctx.getSource().getServer(), 40);
                            if (lines.isEmpty()) {
                                ctx.getSource().sendSuccess(() -> Component.literal(
                                        "§7[vsphys] 近 7 天无蓝图上传审查记录"), false);
                                return 1;
                            }
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    "§6[vsphys] 蓝图上传审查（新→旧，约 7 天）"), false);
                            for (String line : lines) {
                                ctx.getSource().sendSuccess(() -> Component.literal(line), false);
                            }
                            return lines.size();
                        }))
                        .then(Commands.literal("myship")
                                .executes(ctx -> {
                                    boolean on = com.yourname.radaraddon.shipyard.ShipYardPlayerAccess
                                            .isAllowed(ctx.getSource().getServer());
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§b[vsphys] 普通玩家 /myship = " + (on ? "开" : "关")
                                                    + "  · /vsphys myship on|off"), false);
                                    return 1;
                                })
                                .then(Commands.literal("on").executes(ctx -> {
                                    com.yourname.radaraddon.shipyard.ShipYardPlayerAccess
                                            .setAllowed(ctx.getSource().getServer(), true);
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§a[vsphys] 普通玩家可以使用 /myship 与船坞界面"), false);
                                    return 1;
                                }))
                                .then(Commands.literal("off").executes(ctx -> {
                                    com.yourname.radaraddon.shipyard.ShipYardPlayerAccess
                                            .setAllowed(ctx.getSource().getServer(), false);
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§e[vsphys] 已禁止普通玩家 /myship（OP 仍可用）"), false);
                                    return 1;
                                })))
                        .then(Commands.literal("echo")
                                .executes(ctx -> {
                                    boolean on = com.yourname.radaraddon.ops.ServerOpsControl
                                            .echoSightEnabled(ctx.getSource().getServer());
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            (on ? "§a[vsphys] 回波透视：开" : "§e[vsphys] 回波透视：关")
                                                    + (on ? "  · 玩家 /radarsight mode echo" : "  · 总闸关着，玩家也开不了")
                                                    + "  · /vsphys echo on|off"), false);
                                    return 1;
                                })
                                .then(Commands.literal("on").executes(ctx -> {
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            com.yourname.radaraddon.ops.ServerOpsControl.setEchoSight(
                                                    ctx.getSource().getServer(), true)), false);
                                    return 1;
                                }))
                                .then(Commands.literal("off").executes(ctx -> {
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            com.yourname.radaraddon.ops.ServerOpsControl.setEchoSight(
                                                    ctx.getSource().getServer(), false)), false);
                                    return 1;
                                })))
                        .then(Commands.literal("baseraid")
                                .executes(ctx -> {
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            com.yourname.radaraddon.campaign.CampaignRaids.status(ctx.getSource().getServer())), false);
                                    return 1;
                                })
                                .then(Commands.literal("on").executes(ctx -> {
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            com.yourname.radaraddon.campaign.CampaignRaids.setEnabled(ctx.getSource().getServer(), true)), true);
                                    return 1;
                                }))
                                .then(Commands.literal("off").executes(ctx -> {
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            com.yourname.radaraddon.campaign.CampaignRaids.setEnabled(ctx.getSource().getServer(), false)), true);
                                    return 1;
                                }))
                                .then(Commands.literal("approve").executes(ctx -> {
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            com.yourname.radaraddon.campaign.CampaignRaids.approve(ctx.getSource().getServer())), true);
                                    return 1;
                                }))
                                .then(Commands.literal("deny").executes(ctx -> {
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            com.yourname.radaraddon.campaign.CampaignRaids.deny(ctx.getSource().getServer())), true);
                                    return 1;
                                }))
                                .then(Commands.literal("plan")
                                        .then(Commands.argument("player", net.minecraft.commands.arguments.EntityArgument.player()).executes(ctx -> {
                                            ServerPlayer target = net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "player");
                                            ctx.getSource().sendSuccess(() -> Component.literal(
                                                    com.yourname.radaraddon.campaign.CampaignRaids.plan(ctx.getSource().getServer(), target)), true);
                                            return 1;
                                        }))))
                        .then(Commands.literal("strikezone")
                                .executes(ctx -> {
                                    var src = ctx.getSource();
                                    var sl = src.getServer().overworld();
                                    src.sendSuccess(() -> Component.literal(
                                            "§b[vsphys] " + com.yourname.radaraddon.strike.StrikeZoneOps.statusLine(sl)
                                                    + "  · /vsphys strikezone on|off"), false);
                                    return 1;
                                })
                                .then(Commands.literal("on").executes(ctx -> {
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            com.yourname.radaraddon.strike.StrikeZoneOps.setEnabledMessage(
                                                    ctx.getSource().getServer(), true)), false);
                                    return 1;
                                }))
                                .then(Commands.literal("off").executes(ctx -> {
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            com.yourname.radaraddon.strike.StrikeZoneOps.setEnabledMessage(
                                                    ctx.getSource().getServer(), false)), false);
                                    return 1;
                                })))
                        .then(Commands.literal("boost").executes(ctx -> {
                            PhysicsThreadBooster.ensureLoaded();
                            String msg = PhysicsThreadBooster.sweepNamedThreads();
                            double tps = -1;
                            try {
                                ServerLevel lvl = ctx.getSource().getLevel();
                                if (lvl == null) lvl = ctx.getSource().getServer().overworld();
                                var snap = PhysicsTelemetry.snapshot(lvl);
                                if (snap != null) tps = snap.physTps();
                            } catch (Throwable ignored) {}
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    "§b[PhysBoost] §f" + msg), false);
                            final double tpsF = tps;
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    "§a" + PhysicsThreadBooster.optimizedSummary(tpsF)), false);
                            ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                                    "§7cfg pri=%s aff=%s core=%d | hooks=%d applied=%d | %s",
                                    PhysicsThreadBooster.isBoostPriority(),
                                    PhysicsThreadBooster.isAffinityEnabled(),
                                    PhysicsThreadBooster.affinityCore(),
                                    PhysicsThreadBooster.hookHits(),
                                    PhysicsThreadBooster.appliedThreads(),
                                    PhysicsHistoryLog.recentTpsDeltaText(60))), false);
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    "§8已优化率=措施落地；PhysTPS达成=相对60目标。配置: config/radaraddon/phys_thread.json"), false);
                            return 1;
                        }))
                        .then(Commands.literal("status").executes(ctx -> status(ctx.getSource())))
                        .then(Commands.literal("top")
                                .executes(ctx -> top(ctx.getSource(), 5))
                                .then(Commands.argument("n", IntegerArgumentType.integer(1, 20))
                                        .executes(ctx -> top(ctx.getSource(),
                                                IntegerArgumentType.getInteger(ctx, "n")))))
                        .then(Commands.literal("ship")
                                .then(Commands.argument("id", LongArgumentType.longArg())
                                        .executes(ctx -> ship(ctx.getSource(),
                                                LongArgumentType.getLong(ctx, "id")))))
                        .then(Commands.literal("threads").executes(ctx -> threads(ctx.getSource())))
                        .then(Commands.literal("extreme").executes(ctx -> {
                            boolean next = !PhysicsLoadGovernor.isExtremeMode();
                            PhysicsLoadGovernor.setExtremeMode(next);
                            ctx.getSource().sendSuccess(() -> Component.literal(next
                                    ? "§a极致外围优化：开"
                                    : "§e极致外围优化：关"), false);
                            return 1;
                        }))
                        .then(Commands.literal("soft")
                                .executes(ctx -> {
                                    VSPhysicsSoftTuner.ensureLoaded();
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§b[SoftTuner] §f" + VSPhysicsSoftTuner.detailLine()), false);
                                    Boolean sync = VSPhysicsSoftTuner.getSynchronizePhysics();
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§7synchronizePhysics=" + (sync == null ? "?" : sync)
                                                    + " | SafeAndSound="
                                                    + (VSPhysicsSoftTuner.isSafeAndSoundPresent() ? "已装" : "未检测到")
                                                    + " | cfg config/radaraddon/phys_soft.json"), false);
                                    return 1;
                                })
                                .then(Commands.literal("on").executes(ctx -> {
                                    VSPhysicsSoftTuner.setEnabled(true);
                                    ctx.getSource().sendSuccess(() -> Component.literal("§a软调档：开"), false);
                                    return 1;
                                }))
                                .then(Commands.literal("off").executes(ctx -> {
                                    VSPhysicsSoftTuner.setEnabled(false);
                                    ctx.getSource().sendSuccess(() -> Component.literal("§e软调档：关（已恢复基线）"), false);
                                    return 1;
                                }))
                                .then(Commands.literal("sync")
                                        .then(Commands.literal("on").executes(ctx -> {
                                            ctx.getSource().sendSuccess(() -> Component.literal(
                                                    VSPhysicsSoftTuner.setSynchronizePhysics(true)), false);
                                            return 1;
                                        }))
                                        .then(Commands.literal("off").executes(ctx -> {
                                            ctx.getSource().sendSuccess(() -> Component.literal(
                                                    VSPhysicsSoftTuner.setSynchronizePhysics(false)), false);
                                            return 1;
                                        }))))
                        .then(Commands.literal("score")
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    boolean ok = PhysScoreRunner.start(p.serverLevel(), p, 100);
                                    ctx.getSource().sendSuccess(() -> Component.literal(ok
                            ? "§b[跑分] §f真服逐档已开始：巡航→混合→互撞→究极→回升曲线 ×A/B。"
                            : "§e" + PhysScoreRunner.statusLine()), false);
                                    return ok ? 1 : 0;
                                })
                                .then(Commands.literal("ab")
                                        .executes(ctx -> {
                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                            boolean ok = PhysScoreRunner.start(p.serverLevel(), p, 100);
                                            ctx.getSource().sendSuccess(() -> Component.literal(ok
                                                    ? "§b[跑分] §f多人逐档 A/B"
                                                    : "§e" + PhysScoreRunner.statusLine()), false);
                                            return ok ? 1 : 0;
                                        })
                                        .then(Commands.argument("seconds", IntegerArgumentType.integer(60, 180))
                                                .executes(ctx -> {
                                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                                    int sec = IntegerArgumentType.getInteger(ctx, "seconds");
                                                    boolean ok = PhysScoreRunner.start(p.serverLevel(), p, sec);
                                                    ctx.getSource().sendSuccess(() -> Component.literal(ok
                                                            ? "§b[跑分] §f权威A/B 每段 " + sec + "s"
                                                            : "§e" + PhysScoreRunner.statusLine()), false);
                                                    return ok ? 1 : 0;
                                                })))
                                .then(Commands.literal("solo")
                                        .executes(ctx -> {
                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                            boolean ok = PhysScoreRunner.startSolo(p.serverLevel(), p, 90);
                                            ctx.getSource().sendSuccess(() -> Component.literal(ok
                                                    ? "§b[跑分] §f单段对照90s（外围全关）。测第三方mod后请再跑一次并 /vsphys score diff"
                                                    : "§e" + PhysScoreRunner.statusLine()), false);
                                            return ok ? 1 : 0;
                                        })
                                        .then(Commands.argument("seconds", IntegerArgumentType.integer(60, 180))
                                                .executes(ctx -> {
                                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                                    int sec = IntegerArgumentType.getInteger(ctx, "seconds");
                                                    boolean ok = PhysScoreRunner.startSolo(p.serverLevel(), p, sec);
                                                    ctx.getSource().sendSuccess(() -> Component.literal(ok
                                                            ? "§b[跑分] §f单段对照 " + sec + "s"
                                                            : "§e" + PhysScoreRunner.statusLine()), false);
                                                    return ok ? 1 : 0;
                                                })))
                                .then(Commands.literal("diff").executes(ctx -> {
                                    String d = PhysScoreRunner.diffText();
                                    ctx.getSource().sendSuccess(() -> Component.literal("§a[跑分·证明] §f" + d), false);
                                    return 1;
                                }))
                                .then(Commands.literal("status").executes(ctx -> {
                                    String line = PhysScoreRunner.guiLine();
                                    if (line.isEmpty()) line = "尚无跑分；/vsphys score =权威A/B";
                                    String finalLine = line;
                                    ctx.getSource().sendSuccess(() -> Component.literal("§b[跑分] §f" + finalLine), false);
                                    if (!PhysScoreRunner.lastVerdict().isEmpty()) {
                                        ctx.getSource().sendSuccess(() -> Component.literal(
                                                "§7结论: " + PhysScoreRunner.lastVerdict()), false);
                                    }
                                    return 1;
                                }))
                                .then(Commands.literal("cancel").executes(ctx -> {
                                    PhysScoreRunner.clear(ctx.getSource().getPlayerOrException().serverLevel());
                                    ctx.getSource().sendSuccess(() -> Component.literal("§e跑分已取消"), false);
                                    return 1;
                                })))
                        .then(Commands.literal("calm").executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            int n = ShipQosManager.forceCalmAll(p.serverLevel());
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    "§b[vsphys] §f救急收尾：清速休眠 " + n + " 艘。恢复: /vsphys unfreeze"), false);
                            return 1;
                        }))
                        .then(Commands.literal("unfreeze").executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            int n = ShipQosManager.unfreezeAll(p.serverLevel());
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    "§a[vsphys] §f已解冻 " + n + " 次（QoS 冻结 + 活动/竞技场静态锁；玩家自设 static 的船不动）"), false);
                            return 1;
                        }))
                        .then(Commands.literal("safe").executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            int n = PhysicsAdvisor.executeAllSafe(p.serverLevel(), p, false);
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    n > 0
                                            ? "§a[vsphys] §f已执行 " + n + " 项 SAFE（不含删船/跑分）"
                                            : "§7[vsphys] 无可执行 SAFE 项"), false);
                            return 1;
                        }))
                        .then(Commands.literal("voxel")
                                .executes(ctx -> {
                                    PhysicsVoxelGovernor.ensureLoaded();
                                    ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                                            "§b[体素] §f当前%d 基线≈%.0f (样本%d) 暴涨线%d | %s",
                                            PhysicsVoxelGovernor.lastVoxelChunks(),
                                            PhysicsVoxelGovernor.baselineVoxels(),
                                            PhysicsVoxelGovernor.baselineSamples(),
                                            PhysicsVoxelGovernor.effectiveAbsoluteSpike(),
                                            PhysicsVoxelGovernor.lastNote().isEmpty()
                                                    ? "ok" : PhysicsVoxelGovernor.lastNote())), false);
                                    return 1;
                                })
                                .then(Commands.literal("reset").executes(ctx -> {
                                    PhysicsVoxelGovernor.resetBaseline();
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§e[体素] §f基线已重置，将按本局 PhysTPS 正常时重学"), false);
                                    return 1;
                                })))
                        .then(Commands.literal("bench")
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    ServerLevel lvl = p.serverLevel();
                                    boolean ok = PhysBenchExperiment.start(lvl, p, 40);
                                    ctx.getSource().sendSuccess(() -> Component.literal(ok
                                            ? "§b[对比] §f已开始（约 " + (40 * 2 + 16) + " 秒）。请尽量让船保持活动。"
                                            : "§e" + PhysBenchExperiment.statusLine()), false);
                                    return ok ? 1 : 0;
                                })
                                .then(Commands.argument("seconds", IntegerArgumentType.integer(15, 90))
                                        .executes(ctx -> {
                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                            int sec = IntegerArgumentType.getInteger(ctx, "seconds");
                                            boolean ok = PhysBenchExperiment.start(p.serverLevel(), p, sec);
                                            ctx.getSource().sendSuccess(() -> Component.literal(ok
                                                    ? "§b[对比] §f已开始，每段 " + sec + "s。保持船活动。"
                                                    : "§e" + PhysBenchExperiment.statusLine()), false);
                                            return ok ? 1 : 0;
                                        }))
                                .then(Commands.literal("status").executes(ctx -> {
                                    String line = PhysBenchExperiment.guiLine();
                                    if (line.isEmpty()) line = "尚无对比结果；/vsphys bench 开始";
                                    String finalLine = line;
                                    ctx.getSource().sendSuccess(() -> Component.literal("§b[对比] §f" + finalLine), false);
                                    if (!PhysBenchExperiment.conclusion().isEmpty()) {
                                        ctx.getSource().sendSuccess(() -> Component.literal(
                                                "§7" + PhysBenchExperiment.conclusion()), false);
                                    }
                                    return 1;
                                }))
                                .then(Commands.literal("cancel").executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    PhysBenchExperiment.clear(p.serverLevel());
                                    ctx.getSource().sendSuccess(() -> Component.literal("§e对比已取消，设置已恢复"), false);
                                    return 1;
                                })))
                        .then(Commands.literal("advice").executes(ctx -> advice(ctx.getSource())))
                        .then(Commands.literal("arena")
                                .then(Commands.literal("status").executes(ctx -> {
                                    ctx.getSource().sendSuccess(() ->
                                            Component.literal(ArenaOps.adminStatus()), false);
                                    return 1;
                                }))
                                .then(Commands.literal("abort").executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    ctx.getSource().sendSuccess(() ->
                                            Component.literal(ArenaOps.adminAbort(p)), false);
                                    return 1;
                                }))
                                .then(Commands.literal("kick")
                                        .then(Commands.argument("player", StringArgumentType.word())
                                                .executes(ctx -> {
                                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                                    String name = StringArgumentType.getString(ctx, "player");
                                                    ctx.getSource().sendSuccess(() ->
                                                            Component.literal(ArenaOps.adminKick(p, name)), false);
                                                    return 1;
                                                })))
                                .then(Commands.literal("open").executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    ArenaOps.openGui(p);
                                    return 1;
                                }))
                                .then(Commands.literal("devmode")
                                        .then(Commands.literal("on").executes(ctx -> {
                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                            ctx.getSource().sendSuccess(() ->
                                                    Component.literal(ArenaOps.setDevToolsEnabled(p, true)), false);
                                            return 1;
                                        }))
                                        .then(Commands.literal("off").executes(ctx -> {
                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                            ctx.getSource().sendSuccess(() ->
                                                    Component.literal(ArenaOps.setDevToolsEnabled(p, false)), false);
                                            return 1;
                                        })))
                                .executes(ctx -> {
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§8/vsphys arena status|abort|kick <名>|open|devmode on|off"), false);
                                    ctx.getSource().sendSuccess(() ->
                                            Component.literal(ArenaOps.adminStatus()), false);
                                    return 1;
                                }))
                        .then(Commands.literal("ops")
                                .executes(ctx -> {
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§b[ops] §f" + com.yourname.radaraddon.ops.ServerOpsControl.statusLine(
                                                    ctx.getSource().getServer())), false);
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§8/vsphys ops ai <100-400> | items | mobs | autoitems | automobs | hot | map"), false);
                                    return 1;
                                })
                                .then(Commands.literal("ai")
                                        .then(Commands.argument("pct", IntegerArgumentType.integer(100, 400))
                                                .executes(ctx -> {
                                                    int v = com.yourname.radaraddon.ops.ServerOpsControl.setAiBoost(
                                                            ctx.getSource().getServer(),
                                                            IntegerArgumentType.getInteger(ctx, "pct"));
                                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                                            "§aTAOV 刷怪加速 " + v + "%（间隔缩短，只加快不降低）"), false);
                                                    return 1;
                                                })))
                                .then(Commands.literal("vanilla")
                                        .then(Commands.argument("pct", IntegerArgumentType.integer(0, 100))
                                                .executes(ctx -> {
                                                    int v = com.yourname.radaraddon.ops.ServerOpsControl.setVanillaPercent(
                                                            ctx.getSource().getServer(),
                                                            IntegerArgumentType.getInteger(ctx, "pct"));
                                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                                            "§a原版实体刷怪 " + v + "%"), false);
                                                    return 1;
                                                })))
                                .then(Commands.literal("items").executes(ctx -> {
                                    var src = ctx.getSource();
                                    int n = com.yourname.radaraddon.ops.ServerOpsControl.clearItems(
                                            src.getLevel(),
                                            com.yourname.radaraddon.ops.ServerOpsControl.data(src.getServer()),
                                            true);
                                    src.sendSuccess(() -> Component.literal(
                                            "§e已扫掉落 " + n + " → 回收站（优先最久的；刚丢约 5 秒内跳过）"), false);
                                    return 1;
                                }))
                                .then(Commands.literal("mobs").executes(ctx -> {
                                    int n = com.yourname.radaraddon.ops.ServerOpsControl.clearFarMobs(
                                            ctx.getSource().getLevel(), true);
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§e已清远离玩家的敌对实体 " + n), false);
                                    return 1;
                                }))
                                .then(Commands.literal("autoitems").executes(ctx -> {
                                    boolean on = com.yourname.radaraddon.ops.ServerOpsControl.toggleAutoItems(
                                            ctx.getSource().getServer());
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            on ? "§a自动清掉落：开" : "§e自动清掉落：关"), false);
                                    return 1;
                                }))
                                .then(Commands.literal("automobs").executes(ctx -> {
                                    boolean on = com.yourname.radaraddon.ops.ServerOpsControl.toggleAutoMobs(
                                            ctx.getSource().getServer());
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            on ? "§a自动清敌对：开（远离玩家）" : "§e自动清敌对：关"), false);
                                    return 1;
                                }))
                                .then(Commands.literal("hot").executes(ctx -> {
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§b[ops] §f" + com.yourname.radaraddon.ops.ServerOpsControl.hotSummary()), false);
                                    return 1;
                                }))
                                .then(Commands.literal("map").executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    if (!com.yourname.radaraddon.ops.ServerOpsControl.isOp(p)) {
                                        ctx.getSource().sendFailure(Component.literal("需要 OP"));
                                        return 0;
                                    }
                                    com.yourname.radaraddon.ops.ServerOpsControl.watchMap(p, true);
                                    com.yourname.radaraddon.ops.ServerOpsControl.syncTo(p, true);
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§a已打开运维 GPS（J 键同图，仅 OP；火控 GPS 仍从雷达屏进）"), false);
                                    return 1;
                                })))
                        .executes(ctx -> {
                            try {
                                ServerPlayer p = ctx.getSource().getPlayerOrException();
                                PhysDiagActionPacket.open(p);
                                return 1;
                            } catch (Exception e) {
                                return status(ctx.getSource());
                            }
                        })
        );
    }

    private static int status(CommandSourceStack src) {
        ServerLevel level = src.getLevel();
        PhysicsTelemetrySnap snap = PhysicsTelemetry.snapshot(level);
        String color = switch (snap.severity()) {
            case CRITICAL -> "§c";
            case WARN -> "§e";
            default -> "§a";
        };
        src.sendSuccess(() -> Component.literal(color + "[vsphys] " + snap.verdict()), false);
        src.sendSuccess(() -> Component.literal(String.format(
                "§7船只 %d | 停滞 %d | NaN %d | 管线 %d | PhysTPS %s | 体素 %s | PhysEnt %d | CPU~%s | %s",
                snap.shipCount(), snap.stalledCount(), snap.nanCount(),
                snap.pipelineStallTicks(),
                snap.physTps() < 0 ? "—" : String.format(java.util.Locale.ROOT, "%.0f", snap.physTps()),
                snap.voxelChunks() < 0 ? "—" : Integer.toString(snap.voxelChunks()),
                snap.physEntityCount(),
                snap.physThreadCpuPct() < 0 ? "—" : String.format(java.util.Locale.ROOT, "%.0f%%", snap.physThreadCpuPct()),
                snap.severity())), false);
        if (!snap.topSuspects().isEmpty()) {
            var s = snap.topSuspects().get(0);
            src.sendSuccess(() -> Component.literal("§6高危: " + PhysicsTelemetry.formatShip(s)), false);
        }
        src.sendSuccess(() -> Component.literal("§8/vsphys gui | ops | report | arena | status top ship threads advice"), false);
        return 1;
    }

    private static int top(CommandSourceStack src, int n) {
        PhysicsTelemetrySnap snap = PhysicsTelemetry.snapshot(src.getLevel());
        src.sendSuccess(() -> Component.literal("§b[vsphys] 嫌疑排名 (top " + n + ")"), false);
        int i = 0;
        for (var s : snap.topSuspects()) {
            if (i++ >= n) break;
            int rank = i;
            src.sendSuccess(() -> Component.literal("§f" + rank + ". " + PhysicsTelemetry.formatShip(s)), false);
        }
        if (snap.topSuspects().isEmpty()) {
            src.sendSuccess(() -> Component.literal("§7无采样数据"), false);
        }
        return 1;
    }

    private static int ship(CommandSourceStack src, long id) {
        PhysicsTelemetryShipSample s = PhysicsTelemetry.find(src.getLevel(), id);
        Object shipObj = VS2ReflectionHelper.getShipById(src.getLevel(), id);
        if (shipObj == null && s == null) {
            src.sendFailure(Component.literal("找不到 ship #" + id));
            return 0;
        }
        if (s != null) {
            src.sendSuccess(() -> Component.literal("§b[vsphys] " + PhysicsTelemetry.formatShip(s)), false);
            src.sendSuccess(() -> Component.literal("§e风险 " + s.risk() + " 标签 " + s.riskTag()), false);
            return 1;
        }
        src.sendSuccess(() -> Component.literal("§7船存在但尚无停滞采样，请稍候或 /vsphys gui"), false);
        return 1;
    }

    private static int threads(CommandSourceStack src) {
        var list = PhysicsTelemetry.listPhysLikeThreads();
        src.sendSuccess(() -> Component.literal("§b[vsphys] phys-like threads: " + list.size()), false);
        for (String line : list) {
            src.sendSuccess(() -> Component.literal("§7" + line), false);
        }
        return 1;
    }

    private static int advice(CommandSourceStack src) {
        PhysicsTelemetrySnap snap = PhysicsTelemetry.snapshot(src.getLevel());
        src.sendSuccess(() -> Component.literal("§b[vsphys] " + snap.verdict()), false);
        for (String a : snap.advice()) {
            src.sendSuccess(() -> Component.literal("§e• " + a), false);
        }
        for (String k : snap.knowledge()) {
            src.sendSuccess(() -> Component.literal("§8" + k), false);
        }
        return 1;
    }
}
