package com.yourname.radaraddon;

import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.ShipAimSelector;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.AntiRadiationHelper;
import com.yourname.radaraddon.GuidanceMode;
import com.yourname.radaraddon.LaserPodRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class ServerEvents {

    // ── 世界加载：恢复中队 ──

    @SubscribeEvent
    public static void onWorldLoad(LevelEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        com.yourname.radaraddon.deadlystrike.learn.DsLearnPilot.open(level);
        // QoS 冻结在关服时已放回（ShipQosManager.releaseOwnFreezes）；这里不再对全服船清 static / 清速度：
        // VS 把 static 存进存档，玩家自己设 static 的船每次进世界都会被放掉（10-21 审查）
        // 趁 jar 还开着把卸载清理类装进内存，避免退出世界时 CNF 打断存档
        try {
            Class.forName("com.yourname.radaraddon.magazine.MagazineHitIndex");
            Class.forName("com.yourname.radaraddon.ship.AirshipCombatHooks");
            Class.forName("com.yourname.radaraddon.vs2.TaovHelmIndex");
            Class.forName("com.yourname.radaraddon.vs2.TaovHelmPenaltyFix");
            Class.forName("com.yourname.radaraddon.bread.cannon.RackLoadMap");
            Class.forName("com.yourname.radaraddon.bread.cannon.ContraptionRackAccess");
            Class.forName("com.yourname.radaraddon.bread.cannon.MountReload");
            Class.forName("com.yourname.radaraddon.cannon.CannonStackPenalty");
            Class.forName("com.yourname.radaraddon.firecontrol.FireControlPrediction");
            Class.forName("com.yourname.radaraddon.minefield.GhostMineSavedData");
            Class.forName("com.yourname.radaraddon.minefield.GhostMinePulse");
        } catch (Throwable ignored) {}
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            com.yourname.radaraddon.radio.RadioCommsHub.close(sp.getUUID());
            if (sp.level() instanceof ServerLevel sl) {
                com.yourname.radaraddon.MissileChaseChunkSupport.release(sl, sp.getUUID());
            }
            LaserPodRegistry.clearOperator(sp.getUUID());
            com.yourname.radaraddon.cannon.CannonScopeInteract.forgetPlayer(sp.getUUID());   // CREW-P3S: refusal-log throttle entry
            try {
                com.yourname.radaraddon.cannon.CannonScopeOccupancy.releasePlayer(sp.getUUID());
            } catch (Throwable ignored) {}
            try {
                com.yourname.radaraddon.cannon.ScopeTaovBridge.releasePlayer(sp.getUUID());
            } catch (Throwable ignored) {}
            try {
                com.yourname.radaraddon.cannon.BatteryTelescopeBridge.releasePlayer(sp.getUUID());
            } catch (Throwable ignored) {}
            sp.getPersistentData().putBoolean("missile_chase_cam", false);
            sp.getPersistentData().putBoolean("designator_rts_mode", false);
            sp.getPersistentData().remove("designator_rts_pos");
            sp.getPersistentData().remove("rts_cam_x");
            sp.getPersistentData().remove("rts_cam_y");
            sp.getPersistentData().remove("rts_cam_z");
            com.yourname.radaraddon.compat.ControlCraftCameras.resetServer(sp.getUUID());
        }
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            com.yourname.radaraddon.compat.ControlCraftCameras.resetServer(sp.getUUID());
            try {
                com.yourname.radaraddon.newspaper.NewsDailySync.sendTo(sp);
            } catch (Throwable ignored) {}
        }
    }

    /** 吊舱 EO 中禁止挖/放方块 */
    @SubscribeEvent
    public static void onBreak(net.minecraftforge.event.level.BlockEvent.BreakEvent event) {
        if (event.getPlayer() != null && LaserPodRegistry.isOperating(event.getPlayer().getUUID())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLeftClickBlock(net.minecraftforge.event.entity.player.PlayerInteractEvent.LeftClickBlock event) {
        if (LaserPodRegistry.isOperating(event.getEntity().getUUID())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRightClickBlock(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
        if (LaserPodRegistry.isOperating(event.getEntity().getUUID())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRightClickItem(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickItem event) {
        if (LaserPodRegistry.isOperating(event.getEntity().getUUID())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onWorldUnload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var dim = level.dimension();
        unloadClear(() -> com.yourname.radaraddon.ai.BvrAirGhost.closeWorld(level));
        unloadClear(() -> com.yourname.radaraddon.deadlystrike.learn.DsLearnPilot.close(level));
        unloadClear(() -> com.yourname.radaraddon.magazine.MagazineHitIndex.clearDimension(dim));
        unloadClear(() -> ActiveMissileIndex.clearDimension(dim));
        unloadClear(() -> VsShipCache.clearDimension(dim));
        unloadClear(() -> com.yourname.radaraddon.radar.SensorPlatform.clearDimension(dim));
        unloadClear(() -> com.yourname.radaraddon.RadarRegistry.clearDimension(dim));
        unloadClear(() -> com.yourname.radaraddon.IffRegistry.clearDimension(dim));
        unloadClear(() -> com.yourname.radaraddon.combat.StationIff.clearDimension(dim));
        unloadClear(() -> com.yourname.radaraddon.ecs2.EcsHullScan.clearDimension(dim));
        unloadClear(() -> com.yourname.radaraddon.guidance.TrackFile.clearDimension(dim));
        unloadClear(() -> com.yourname.radaraddon.guidance.SharedTargetPredict.clearDimension(dim));
        unloadClear(() -> com.yourname.radaraddon.guidance.EmitterWatch.clearDimension(dim));
        unloadClear(() -> com.yourname.radaraddon.guidance.aam.AamSalvoCoordinator.clearDimension(dim.location().toString()));
        unloadClear(() -> com.yourname.radaraddon.aps.ApsEngagementCoordinator.clearDimension(dim.location().toString()));
        unloadClear(() -> com.yourname.radaraddon.display.SensorFeedWatchRegistry.clearDimension(dim));
        unloadClear(() -> com.yourname.radaraddon.radar.SensorIdlePower.clearDimension(dim));
        unloadClear(() -> {
            try {
                Class<?> c = Class.forName("com.yourname.radaraddon.vs2.TaovHelmIndex", true,
                        ServerEvents.class.getClassLoader());
                c.getMethod("clearDimension", net.minecraft.resources.ResourceKey.class).invoke(null, dim);
            } catch (Throwable ignored) {}
        });
        unloadClear(() -> com.yourname.radaraddon.radar.AntennaIndex.clearDimension(dim));
        unloadClear(() -> com.yourname.radaraddon.radar.OwnAirframe.clearDimension(dim));
        unloadClear(() -> com.yourname.radaraddon.navalfc.NavalFcSlewBridge.clearDimension());
        unloadClear(() -> com.yourname.radaraddon.navalfc.CounterBatteryOps.clearDimension(dim));
        unloadClear(() -> com.yourname.radaraddon.munitions.NukeDetonationGuard.clearDimension(dim));
        unloadClear(() -> com.yourname.radaraddon.munitions.GhostMunitionSim.clearDimension(dim));
        unloadClear(() -> com.yourname.radaraddon.guidance.aam.DecoyCloudIndex.clearDimension(dim));
        unloadClear(() -> com.yourname.radaraddon.guidance.LaserIlluminationIndex.clearDimension(dim));
        unloadClear(() -> com.yourname.radaraddon.radionet.RadioNetIndex.clearDimension(dim));
        unloadClear(() -> com.yourname.radaraddon.torpedo.TorpedoAcousticIndex.clearDimension(dim));
        unloadClear(() -> com.yourname.radaraddon.cannon.CannonRecoilSystem.clearDimension(dim));
        unloadClear(() -> com.yourname.radaraddon.ew.EwPodIndex.clearDimension(level));
        unloadClear(() -> com.yourname.radaraddon.ew.GroundEwIndex.clearDimension(dim));
        unloadClear(() -> com.yourname.radaraddon.ew.AiGroundEwIndex.clearDimension(dim));
        unloadClear(() -> com.yourname.radaraddon.ai.AiRwrSense.clearDimension(dim));
        unloadClear(() -> com.yourname.radaraddon.ai.AiRadarEvade.clearDimension(dim));
        try {
            TRACKED.entrySet().removeIf(e -> e.getValue().level() == level
                    || e.getValue().level().dimension().equals(dim));
        } catch (Throwable ignored) {}
    }

    @SubscribeEvent
    public static void onServerStopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        unloadClear(com.yourname.radaraddon.ai.AiRwrSense::clearAll);
        unloadClear(com.yourname.radaraddon.ai.AiRadarEvade::clearAll);
    }

    /** 关服/退世界时 jar 可能已卸，未用过的类会 CNF；不能让一次失败打断后续清理。 */
    private static void unloadClear(Runnable r) {
        try {
            r.run();
        } catch (Throwable ignored) {}
    }

    // ── LevelTick：驱动中队AI ──

    private static volatile java.lang.reflect.Method helmTickStart, empCrippleHelms;

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        long tickT0 = System.nanoTime();
        if (event.phase == TickEvent.Phase.START && event.level instanceof ServerLevel level) {
            // 禁止硬引用 TaovHelmIndex：EventBus 类走 ModuleClassLoader 会 CNF（jar 里有也会）
            // Method found once (spark w3zWH1LOrx: forName + getMethod each tick, 0.09 %); a failed lookup is tried again next tick.
            try {
                java.lang.reflect.Method fn = helmTickStart;
                if (fn == null) {
                    Class<?> helm = Class.forName("com.yourname.radaraddon.vs2.TaovHelmPenaltyFix", true,
                            ServerEvents.class.getClassLoader());
                    helmTickStart = fn = helm.getMethod("tickStart", ServerLevel.class);
                }
                fn.invoke(null, level);
            } catch (Throwable ignored) {}
            try {
                java.lang.reflect.Method fn = empCrippleHelms;
                if (fn == null) {
                    Class<?> emp = Class.forName("com.yourname.radaraddon.munitions.EmpPulseTracker");
                    empCrippleHelms = fn = emp.getMethod("crippleActiveHelms", ServerLevel.class);
                }
                fn.invoke(null, level);
            } catch (Throwable ignored) {}
            // #region agent log
            com.yourname.radaraddon.debug.TickOccupancyProbe.addReflect(System.nanoTime() - tickT0);
            // #endregion
            return;
        }

        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;

        try {
            com.yourname.radaraddon.economy.MarketEngine.tickSample(level);
        } catch (Throwable ignored) {}

        // 旧 SquadronAI / 空袭 RTS 同步已停用；幽灵编队走 CarrierSession

        // === 原有逻辑（每20tick执行） ===
        if (level.getGameTime() % 2 == 0) {
            long t0 = System.nanoTime();
            try {
                ActiveMissileIndex.refresh(level);
            } catch (Throwable ignored) {}
            // #region agent log
            com.yourname.radaraddon.debug.TickOccupancyProbe.addIdx(System.nanoTime() - t0);
            // #endregion
            t0 = System.nanoTime();
            try {
                com.yourname.radaraddon.munition.MissileTrailPublish.tick(level);
            } catch (Throwable ignored) {}
            // #region agent log
            com.yourname.radaraddon.debug.TickOccupancyProbe.addTrail(System.nanoTime() - t0);
            // #endregion
        }
        // MITL/跟飞：每 tick 按弹药实体续临时区块票并回推位姿
        long tChase = System.nanoTime();
        MissileChaseChunkSupport.tickLevel(level);
        // #region agent log
        com.yourname.radaraddon.debug.TickOccupancyProbe.addChase(System.nanoTime() - tChase);
        // #endregion
        long tEcho = System.nanoTime();
        try {
            com.yourname.radaraddon.radar.EchoBake.tick(level);
        } catch (Throwable ignored) {}
        // #region agent log
        com.yourname.radaraddon.debug.TickOccupancyProbe.addEcho(System.nanoTime() - tEcho);
        // #endregion
        try {
            com.yourname.radaraddon.guidance.aam.DecoyCloudIndex.tick(level);
        } catch (Throwable ignored) {}
        // 火控/飞机需要更密的舰位；2 tick 一次（原 20）
        if (level.getGameTime() % 2 == 0) {
            long t0 = System.nanoTime();
            VsShipCache.update(level);
            // #region agent log
            com.yourname.radaraddon.debug.TickOccupancyProbe.addVs(System.nanoTime() - t0);
            com.yourname.radaraddon.debug.TickOccupancyProbe.noteShips(VsShipCache.cachedCount(level));
            // #endregion
        }
        try {
            com.yourname.radaraddon.ew.EwPodIndex.finishTick(level);
        } catch (Throwable ignored) {}
        try {
            com.yourname.radaraddon.radar.SensorPlatform.ingestShips(level);
        } catch (Throwable ignored) {}
        if (level.getGameTime() % 20 != 0) {
            // #region agent log
            com.yourname.radaraddon.debug.TickOccupancyProbe.addLvl(System.nanoTime() - tickT0);
            // #endregion
            return;
        }
        long tOther = System.nanoTime();
        JammingRegistry.cleanup(level);
        VirtualTargetRegistry.cleanup(level);
        com.yourname.radaraddon.ew.EwPodIndex.cleanup(level);
        DeceptionRegistry.cleanup(level);
        ScanExposureRegistry.cleanup(level);
        DataLinkRegistry.cleanup(level);
        ActiveMissileIndex.cleanup(level, 100);
        try {
            com.yourname.radaraddon.radar.SensorIlluminateIndex.prune(level);
        } catch (Throwable ignored) {}
        // #region agent log
        com.yourname.radaraddon.debug.TickOccupancyProbe.addOtherLvl(System.nanoTime() - tOther);
        com.yourname.radaraddon.debug.TickOccupancyProbe.addLvl(System.nanoTime() - tickT0);
        // #endregion
    }

    // ── ServerTick ──

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        long srvT0 = System.nanoTime();

        try {
            com.yourname.radaraddon.compat.create.KineticPropagatorGuard.endTick();
        } catch (Throwable ignored) {
        }
        try {
            com.yourname.radaraddon.rcws.RcwsShellFlight.tick(event.getServer());
        } catch (Throwable ignored) {
        }
        try {
            com.yourname.radaraddon.debug.WorldTelemetryTicker.tick(event.getServer());
        } catch (Throwable ignored) {
        }
        try {
            FcrStrikeTracker.tick();
        } catch (Throwable ignored) {
        }
        try {
            com.yourname.radaraddon.client.worldmap.WorldMapSaSync.tick(event.getServer());
        } catch (Throwable ignored) {
        }
        long fanT0 = System.nanoTime();
        try {
            for (ServerLevel level : event.getServer().getAllLevels()) {
                if (com.yourname.radaraddon.eventplatform.EventPlatform.continent(level)) continue;
                com.yourname.radaraddon.strike.StrikeZoneOps.tick(level);
                com.yourname.radaraddon.strike.BomberRaidOps.tick(level);
            }
        } catch (Throwable ignored) {
        }
        try {
            com.yourname.radaraddon.peek.PeekCamOps.tick(event.getServer());
        } catch (Throwable ignored) {
        }
        try {
            com.yourname.radaraddon.guidance.SeekerBrain.broadcastLamps(event.getServer());
        } catch (Throwable ignored) {
        }

        // 飞艇中央总线：全船螺旋桨能力 + 车钟/舵机 → 每船一合力/合力矩
        try {
            com.yourname.radaraddon.ship.AirshipForceBus.flushAll();
        } catch (Throwable ignored) {
        }

        for (ServerLevel level : event.getServer().getAllLevels()) {
            com.yourname.radaraddon.radio.RadioCommsHub.tickDebounce(level);
            com.yourname.radaraddon.munitions.EmpPulseTracker.tick(level);
            com.yourname.radaraddon.munitions.GasCloudTracker.tick(level);
            com.yourname.radaraddon.munitions.BreadSpreadFields.tick(level);
            com.yourname.radaraddon.cannon.CannonScopeOccupancy.tickSync(level);
            try {
                com.yourname.radaraddon.navalfc.NavalFcSlewBridge.tickLevel(level);
            } catch (Throwable ignored) {
            }
            try {
                com.yourname.radaraddon.island.IslandStructureRestore.tick(level);
            } catch (Throwable ignored) {
            }
        }
        // #region agent log
        com.yourname.radaraddon.debug.TickOccupancyProbe.addFan(System.nanoTime() - fanT0);
        // #endregion

        // 旧羊毛中队存档/清理已停用
        if (event.getServer().getTickCount() % 20 == 0) {
            // no-op
        }

        // === 原有导弹跟踪：每 2 tick 刷新面包坐标 NBT（制导由 MissileGuidanceSystem 主责） ===
        if (event.getServer().getTickCount() % 2 == 0) {
            long t0 = System.nanoTime();
            TRACKED.entrySet().removeIf(entry -> {
                ServerMissileJoinSnap track = entry.getValue();
                Entity entity = track.level().getEntity(entry.getKey());
                if (entity == null || entity.isRemoved()) {
                    ActiveMissileIndex.remove(track.level(), entry.getKey());
                    return true;
                }
                String currentName = entity.getClass().getName().toLowerCase();
                if (!track.className().startsWith("ai_") && !currentName.equals(track.className())) return true;

                ActiveMissileIndex.put(track.level(), entry.getKey(), entity.position());
                updateMissileTarget(track.level(), entity, track.shipId(), track.className(), false);
                return false;
            });
            // #region agent log
            com.yourname.radaraddon.debug.TickOccupancyProbe.addTrack(System.nanoTime() - t0);
            com.yourname.radaraddon.debug.TickOccupancyProbe.noteTracked(TRACKED.size());
            // #endregion
        }
        // #region agent log
        com.yourname.radaraddon.debug.TickOccupancyProbe.addSrv(System.nanoTime() - srvT0);
        com.yourname.radaraddon.debug.TickOccupancyProbe.tickEnd();
        // #endregion
    }

    // ── 原有导弹跟踪（保持不变） ──

    private static final Map<UUID, ServerMissileJoinSnap> TRACKED = new ConcurrentHashMap<>();

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide) return;
        if (!(event.getLevel() instanceof ServerLevel level)) return;

        Entity entity = event.getEntity();
        String className = entity.getClass().getName().toLowerCase();
        CompoundTag nbt = entity.getPersistentData();

        // 飞艇后坐只认本模组弹；毒气散布仍可套中毒 AI 船上的他模炮弹（世界规则，不是爆炸演出）
        if (className.contains("cannon") || className.contains("shell")
                || className.contains("munition") || className.contains("projectile")) {
            if (BreadMissileVsSafety.isRadaraddonEntity(entity)) {
                try {
                    Vec3 mov = entity.getDeltaMovement();
                    if (mov.lengthSqr() > 0.01) {
                        com.yourname.radaraddon.ship.AirshipCombatHooks.applyShotRecoil(
                                level, entity.blockPosition(), mov);
                    }
                } catch (Throwable ignored) {}
            }
            try {
                com.yourname.radaraddon.munitions.AiGasBlind.scatterProjectile(entity);
            } catch (Throwable ignored) {}
        }

        // 凡导弹类实体一律入索引，供 ESM/告警等使用（不依赖是否已被本模组制导）
        if (looksLikeMissileThreat(entity, className)) {
            ActiveMissileIndex.put(level, entity.getUUID(), entity.position());
            if (BreadMissileVsSafety.isRadaraddonEntity(entity)) {
                BreadMissileVsSafety.rememberLaunchContext(entity);
                MissileGuidanceSystem.queueLaunchInertia(entity);
            }
        }

        // A validated crew ARM factory binds its selected emitter only after native admission succeeds.
        // Keep threat indexing/inertia above, but do not borrow any nearby radar/player's lock during Join.
        if (com.yourname.radaraddon.crew.CrewArmLaunch.admitting(entity)) return;
        if (nbt.getBoolean("radaraddon_ghost_in")) {
            nbt.remove("radaraddon_ghost_in");
            long sid = nbt.getLong("target_ship");
            if (sid == 0L) sid = nbt.getLong("ai_target_ship");
            if (sid != 0L && !BreadMissileVsSafety.isSameAsLaunchShip(entity, sid)) {
                MissileGuidanceSystem.register(entity, sid);
            }
            return;
        }

        if (nbt.getBoolean("ai_controlled")) {
            long shipId = nbt.getLong("ai_target_ship");
            int mode = nbt.getInt("ai_missile_mode");
            if (shipId != 0) {
                BreadMissileVsSafety.rememberLaunchContext(entity);
                if (BreadMissileVsSafety.isSameAsLaunchShip(entity, shipId)) {
                    return;
                }
                String modeStr = com.yourname.radaraddon.ai.AiMissileKind.byId(mode).guidanceTag();
                TRACKED.put(entity.getUUID(), new ServerMissileJoinSnap(level, shipId, modeStr));
                entity.getPersistentData().putLong("target_ship", shipId);
                MissileGuidanceSystem.register(entity, shipId);
                if (className.contains("cruise") || className.contains("groundmissile")) {
                    if (entity.getDeltaMovement().length() < 0.2) {
                        entity.setDeltaMovement(new Vec3(0.2, 0.4, 0.2));
                    }
                }
                updateMissileTarget(level, entity, shipId, className, true);
            }
            return;
        }

        boolean isGuidedShell = className.contains("guidedshell");
        if (isGuidedShell) {
            long shipId = com.yourname.radaraddon.guidance.WeaponAssignment.assignFromRadarNear(level, entity);
            if (shipId != 0) {
                MissileGuidanceSystem.register(entity, shipId);
            }
            return;
        }

        boolean isNuke = className.contains("nuclear") || className.contains("nuke");

        if (isNuke) {
            return;
        }

        boolean isMissile = className.contains("agm")
                || className.contains("cruise")
                || className.contains("groundmissile")
                || className.contains("jdam2")
                || className.contains("jdam_2")
                || className.contains("closemissile")
                || className.contains("farmissile")
                || className.contains("armmissile")
                || className.contains("missile2")
                || className.contains("medium_missile")
                || className.contains("mediummissile")
                || className.contains("antiairmissiletanshe");

        if (!isMissile) return;
        if (!BreadMissileVsSafety.isRadaraddonEntity(entity)) return;

        if (com.yourname.radaraddon.guidance.aam.AamKind.isVlsClusterName(className)) {
            return;
        }
        if (className.contains("groundmissile")
                && !com.yourname.radaraddon.guidance.aam.AamKind.isVlsSamName(className)
                && hasVlsGpsAim(entity)) {
            return;
        }

        // 空空弹：不由附近火控自动挂锁（远距无锁发射曾被偷锁后误进「惯导」）
        if (isAamJoinSkip(entity, className)) {
            return;
        }

        // AGM：禁止 Join 从附近雷达偷锁（会抢走面包 GPS）；已有 GPS/任务锁舰则保留并跟船
        if (className.contains("agm")) {
            if (entity.getPersistentData().getBoolean("radaraddon_gps_only")) return;
            long sid = entity.getPersistentData().getLong("target_ship");
            if (sid == 0L) sid = entity.getPersistentData().getLong("ai_target_ship");
            if (sid == 0L) return;
            BreadMissileVsSafety.rememberLaunchContext(entity);
            if (BreadMissileVsSafety.isSameAsLaunchShip(entity, sid)) return;
            TRACKED.put(entity.getUUID(), new ServerMissileJoinSnap(level, sid, className));
            MissileGuidanceSystem.register(entity, sid);
            updateMissileTarget(level, entity, sid, className, true);
            return;
        }

        // 纯红外防空弹：不自动挂雷达锁
        if (className.contains("antiairmissiletanshe") && isIrOnlyJoinSkip(entity)) {
            return;
        }

        // ONX-1: a round re-joining mid-flight (chunk reload) keeps its own aim; it is not re-locked to whatever a
        // radar / designator near its current position holds (that rewrote the guidance contract in flight).
        double flown = Math.max(nbt.getDouble("fadongji"),
                entity instanceof com.yourname.radaraddon.fleet.FleetCruisemissileEntity fleetRound ? fleetRound.flightAge() : 0);
        if (com.yourname.radaraddon.guidance.RejoinAim.keepsOwnAim(flown, nbt.getLong("target_ship"),
                nbt.getLong("ai_target_ship"), nbt.getBoolean("坐标模式"), nbt.getBoolean("radaraddon_gps_only"))) {
            long own = com.yourname.radaraddon.guidance.RejoinAim.ownShip(nbt.getLong("target_ship"), nbt.getLong("ai_target_ship"));
            if (own == 0L) return;
            BreadMissileVsSafety.rememberLaunchContext(entity);
            if (BreadMissileVsSafety.isSameAsLaunchShip(entity, own)) return;
            TRACKED.put(entity.getUUID(), new ServerMissileJoinSnap(level, own, className));
            MissileGuidanceSystem.register(entity, own);
            updateMissileTarget(level, entity, own, className, true);
            return;
        }
        long shipId = com.yourname.radaraddon.guidance.WeaponAssignment.assignFromRadarNear(level, entity);
        if (shipId == 0) return;
        BreadMissileVsSafety.rememberLaunchContext(entity);
        if (BreadMissileVsSafety.isSameAsLaunchShip(entity, shipId)) return;
        TRACKED.put(entity.getUUID(), new ServerMissileJoinSnap(level, shipId, className));
        MissileGuidanceSystem.register(entity, shipId);

        if (className.contains("cruise") || className.contains("groundmissile")) {
            if (entity.getDeltaMovement().length() < 0.2) {
                entity.setDeltaMovement(new Vec3(0.2, 0.4, 0.2));
            }
        }

        updateMissileTarget(level, entity, shipId, className, true);
    }

    @SubscribeEvent
    public static void onExplosionDetonate(ExplosionEvent.Detonate event) {
        if(event.getExplosion() instanceof com.yourname.radaraddon.destruction.DestructionExplosion)return;
        Explosion explosion = event.getExplosion();
        Entity source = explosion.getExploder();

        // 飞艇部件：爆炸伤桨。缺类/晚加载 CNF 绝不能把爆炸事件打崩。
        try {
            if (event.getLevel() instanceof ServerLevel sl) {
                for (BlockPos p : event.getAffectedBlocks()) {
                    com.yourname.radaraddon.ship.AirshipCombatHooks.onExplosionAffect(sl, p, 0.28f);
                }
                com.yourname.radaraddon.strike.StrikeZoneOps.onForgeExplosion(sl, explosion);
            }
        } catch (Throwable ignored) {}

        if (source == null) return;
        if (com.yourname.radaraddon.diag.RadarDiagGate.on()
                && (source instanceof net.minecraft.world.entity.projectile.Projectile
                || com.yourname.radaraddon.munitions.WeaponFxGate.isOurWeapon(source))) {
            com.yourname.radaraddon.diag.RadarDiagWeapons.blast(source);
        }
        if (!com.yourname.radaraddon.munitions.WeaponFxGate.isOurWeapon(source)) return;

        String className = source.getClass().getName().toLowerCase();
        // 核弹自己有毁伤。钻地弹不要清方块表，否则 CBC/TAOV 炸完地面和船体都不掉块。
        boolean isNukeRelated = className.contains("nuclear")
                || className.contains("nuke")
                || className.contains("shrapnel");

        if (isNukeRelated) {
            event.getAffectedBlocks().clear();
        }
    }

    /** True when the receiver-owned observation path has handled this native-coordinate refresh. */
    private static boolean updateObservedRadarAim(ServerLevel level, Entity missile, long shipId) {
        com.yourname.radaraddon.guidance.RadarGuidanceLink.ensureBound(level, missile, shipId);
        if (com.yourname.radaraddon.guidance.RadarGuidanceLink.managed(missile)) {
            com.yourname.radaraddon.guidance.RadarGuidanceLink.writeAim(missile,
                    com.yourname.radaraddon.guidance.RadarGuidanceLink.effective(level, missile, shipId));
            return true;
        }
        return false;
    }

    private static void updateMissileTarget(ServerLevel level, Entity missile, long shipId, String className, boolean firstTime) {
        if (com.yourname.radaraddon.guidance.ir.IrSeekerFlight.owns(missile)) return; // 红外导引头不吃目标坐标
        if (updateObservedRadarAim(level, missile, shipId)) return;
        Vec3 targetPos = null;
        Vec3 targetVel = Vec3.ZERO;

        var cached = VsShipCache.get(level, shipId);
        if (cached.isPresent()) {
            targetPos = cached.get().predictedPos(level.getGameTime());
            targetVel = cached.get().vel();
        } else {
            for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
                if (VS2ReflectionHelper.getShipId(ship) == shipId) {
                    targetPos = VS2ReflectionHelper.getShipPos(ship);
                    targetVel = VS2ReflectionHelper.getShipVelocity(ship);
                    break;
                }
            }
        }

        if (targetPos == null) {
            var virOpt = VirtualTargetRegistry.getPos(level, shipId);
            if (virOpt.isPresent()) {
                targetPos = virOpt.get();
                targetVel = Vec3.ZERO;
            }
        }

        if (targetPos == null) {
            if (firstTime) RadarAddonMod.LOGGER.debug("[雷达附属] 找不到目标 #{}", shipId);
            return;
        }

        // 每枚弹固定到真实船坞体素；未加载/虚拟目标才回退旧 AABB 近面。
        double dx = 10, dy = 10, dz = 10;
        if (cached.isPresent()) {
            dx = cached.get().dx();
            dy = cached.get().dy();
            dz = cached.get().dz();
        }
        Vec3 fallback = MissileGuidanceSystem.shipImpactAim(
                missile.position(), targetPos, dx, dy, dz);
        Vec3 impact = ShipAimSelector.resolve(level, missile, shipId, fallback);
        targetVel = ShipAimSelector.pointVelocity(level, missile, shipId, targetVel);
        GuidanceMode mode = GuidanceMode.fromString(missile.getPersistentData().getString("radaraddon_guidance"));
        Vec3 aim = impact;
        if (mode.usesProNav()) {
            double speedMps = Math.max(missile.getDeltaMovement().length() * 20.0, 30.0);
            if (!Double.isNaN(speedMps) && !Double.isNaN(missile.getX())) {
                aim = MissileGuidanceSystem.computeInterceptPoint(missile.position(), speedMps, impact, targetVel);
                // 对舰/对地：限制提前点高度在船体附近；空空不压扁 Y，否则提前量看不见
                boolean airTarget = com.yourname.radaraddon.guidance.aam.AamKind.isAamClassName(className);
                if (!airTarget) {
                    double hy = Math.max(dy * 0.5, 2.0);
                    double minY = targetPos.y - hy;
                    double maxY = targetPos.y + Math.min(hy, 8.0);
                    aim = new Vec3(aim.x, Math.max(minY, Math.min(maxY, aim.y)), aim.z);
                }
            }
            if (Double.isNaN(aim.x) || Double.isNaN(aim.y) || Double.isNaN(aim.z)) {
                aim = impact;
            }
        }

		if ("ai_agm".equals(className)) {
			aim = new Vec3(aim.x, targetPos.y, aim.z);
		}
		if (className != null && (className.contains("farmissile") || className.contains("closemissile"))) {
			aim = com.yourname.radaraddon.ai.AiMissilePath.aboveSea(level, missile.position(), aim);
		}

        if (firstTime || missile.tickCount % 40 == 0) {
            Vec3 mpos = missile.position();
            // #region agent log
            try {
                double adx = aim.x - mpos.x;
                double ady = aim.y - mpos.y;
                double adz = aim.z - mpos.z;
                double dist = Math.sqrt(adx * adx + ady * ady + adz * adz);
                if (dist >= 1.0e5 || FarCoordEntityGuard.isLethalWorldPos(aim.x, aim.y, aim.z)
                        || FarCoordEntityGuard.isLethalWorldPos(targetPos.x, targetPos.y, targetPos.z)) {
                    com.yourname.radaraddon.debug.SessionCrashProbe.emit("D", "ServerEvents.MissileRadarAim", "far-aim",
                            "{\"shipId\":" + shipId + ",\"dist\":" + dist
                                    + ",\"aimX\":" + aim.x + ",\"aimY\":" + aim.y + ",\"aimZ\":" + aim.z
                                    + ",\"cx\":" + targetPos.x + ",\"cy\":" + targetPos.y + ",\"cz\":" + targetPos.z
                                    + "}");
                }
            } catch (Throwable ignored) {
            }
            // #endregion
            RadarAddonMod.LOGGER.info(
                    "[MissileRadarAim] {} ship#{} pos=({} {} {}) aim=({} {} {}) center=({} {} {}) aabb={}x{}x{} mode={}",
                    className, shipId,
                    String.format(java.util.Locale.ROOT, "%.2f", mpos.x),
                    String.format(java.util.Locale.ROOT, "%.2f", mpos.y),
                    String.format(java.util.Locale.ROOT, "%.2f", mpos.z),
                    String.format(java.util.Locale.ROOT, "%.2f", aim.x),
                    String.format(java.util.Locale.ROOT, "%.2f", aim.y),
                    String.format(java.util.Locale.ROOT, "%.2f", aim.z),
                    String.format(java.util.Locale.ROOT, "%.2f", targetPos.x),
                    String.format(java.util.Locale.ROOT, "%.2f", targetPos.y),
                    String.format(java.util.Locale.ROOT, "%.2f", targetPos.z),
                    String.format(java.util.Locale.ROOT, "%.1f", dx),
                    String.format(java.util.Locale.ROOT, "%.1f", dy),
                    String.format(java.util.Locale.ROOT, "%.1f", dz),
                    mode);
        }

        // ONX-1: never store a point at/below the world floor (or non-finite) as the bread aim; keep the last one.
        if (!com.yourname.radaraddon.fleet.FleetAimPoint.plausible(aim.x, aim.y, aim.z, level.getMinBuildHeight())) return;
        CompoundTag nbt = missile.getPersistentData();
        nbt.putLong("target_ship", shipId);
        nbt.putDouble("target_x", aim.x);
        nbt.putDouble("target_y", aim.y);
        nbt.putDouble("target_z", aim.z);
        nbt.putDouble("x_target", aim.x);
        nbt.putDouble("y_target", aim.y);
        nbt.putDouble("z_target", aim.z);
        nbt.putBoolean("\u5750\u6807\u6A21\u5F0F", true);

        boolean isAgm = className.contains("agm") || className.contains("top_attack") || className.contains("jdam");
        if (isAgm) {
            nbt.putBoolean("\u9501\u5B9A\u6A21\u5F0F", false);
        }
    }

    private static boolean hasVlsGpsAim(Entity entity) {
        if (entity == null) return false;
        CompoundTag nbt = entity.getPersistentData();
        // Channel mode turns coordinate mode off; a stale target_x left on the launcher is not a GPS aim.
        if (nbt.getBoolean("\u9501\u5B9A\u6A21\u5F0F") && !nbt.getBoolean("\u5750\u6807\u6A21\u5F0F")) return false;
        if (nbt.getBoolean("\u5750\u6807\u6A21\u5F0F") || nbt.getBoolean("radaraddon_gps_only")) {
            return true;
        }
        double tx = nbt.contains("x_target") ? nbt.getDouble("x_target") : nbt.getDouble("target_x");
        double tz = nbt.contains("z_target") ? nbt.getDouble("z_target") : nbt.getDouble("target_z");
        return tx * tx + tz * tz > 1.0;
    }

    /** AamKind 缺失时不能让挂架开火把整个服务器打崩。 */
    private static boolean isAamJoinSkip(Entity entity, String className) {
        try {
            return com.yourname.radaraddon.guidance.aam.AamKind.fromEntity(entity).isAam();
        } catch (Throwable ignored) {
            if (com.yourname.radaraddon.guidance.aam.AamKind.isVlsSamName(className)) return true;
            if (com.yourname.radaraddon.guidance.aam.AamKind.isVlsMunitionName(className)) return false;
            String tagged = entity.getPersistentData().getString("radaraddon_aam_kind");
            if (tagged != null && !tagged.isEmpty() && !"NONE".equals(tagged)
                    && !com.yourname.radaraddon.guidance.aam.AamKind.isVlsMunitionName(className)) {
                return true;
            }
            return com.yourname.radaraddon.guidance.aam.AamKind.isAamClassName(className);
        }
    }

    private static boolean isIrOnlyJoinSkip(Entity entity) {
        try {
            return com.yourname.radaraddon.guidance.aam.AamKind.fromEntity(entity).isIrOnly();
        } catch (Throwable ignored) {
            String tagged = entity.getPersistentData().getString("radaraddon_aam_kind");
            return tagged == null || tagged.isEmpty() || "IR_FOX2".equals(tagged);
        }
    }

    /** 与 ESM/告警关键字对齐：用于入 ActiveMissileIndex，不含箔条碎片、烟花、玩家 */
    private static boolean looksLikeMissileThreat(Entity entity, String className) {
        return com.yourname.radaraddon.combat.RwrScan.shouldIndex(entity);
    }
}
