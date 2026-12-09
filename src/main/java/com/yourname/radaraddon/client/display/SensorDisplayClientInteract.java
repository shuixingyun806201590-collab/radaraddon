package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.block.SensorDisplayBlock;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.SensorDisplayBlockEntity;
import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.block.entity.SonarContact;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.client.PeriscopeClientController;
import com.yourname.radaraddon.display.SensorDisplayMode;
import com.yourname.radaraddon.network.LockAirborneTargetPacket;
import com.yourname.radaraddon.network.LockShipPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.SearchRadiusPacket;
import com.yourname.radaraddon.network.SetAirborneModePacket;
import com.yourname.radaraddon.network.SetRadarModePacket;
import com.yourname.radaraddon.network.SetScanAnglePacket;
import com.yourname.radaraddon.network.SetSensorDisplayModePacket;
import com.yourname.radaraddon.network.SonarActionPacket;
import com.yourname.radaraddon.client.sonar.SonarPpiHulls;
import com.yourname.radaraddon.vs2.ShipScanResult;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.InteractionResult;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.client.event.InputEvent;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * Client-side PPI click / scroll interaction on wall SensorDisplay assemblies.
 */
public final class SensorDisplayClientInteract {

    private static final int[] RADIUS_OPTIONS = {75, 500, 1500, 3500, 5000, 9000};
    private static final double BLIP_HIT_UV = 0.055;
    private static final double AIRBORNE_RANGE = 8000.0;

    public static long selectedShipId;
    public static boolean replayMode;
    public static long lastInteractMsgMs;

    private static boolean periDragging;
    private static double periDragLastX;
    private static double periDragLastY;
    private static double periDragAccum;
    private static float periClickU;
    private static float periClickV;
    @Nullable private static BlockPos periDragTarget;
    @Nullable private static BlockPos periClickSearch;
    @Nullable private static BlockPos periClickTracking;
    @Nullable private static BlockPos periClickSonar;

    private SensorDisplayClientInteract() {}

    public static void toggleReplay() {
        replayMode = !replayMode;
        PpiReplayBuffer.setActive(replayMode);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            msg(mc.player, replayMode ? "§e回放模式 §a开" : "§e回放模式 §c关");
        }
        PpiHudFlash.flashCode(replayMode ? "REPLAY ON" : "REPLAY OFF", 0xFFFFAA44);
    }

    /** 取消右键且不触发挥手（FAIL 不会 swing） */
    private static void quietCancel(PlayerInteractEvent.RightClickBlock event) {
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.FAIL);
        var p = event.getEntity();
        if (p != null) {
            p.swinging = false;
            p.swingTime = 0;
            p.attackAnim = 0f;
            p.oAttackAnim = 0f;
        }
    }

    public static void onRightClickDisplay(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getLevel().isClientSide()) return;
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        if (event.getEntity().isShiftKeyDown()) return;
        if (com.yourname.radaraddon.block.SensorDisplayWrench.held(event.getEntity())) return;

        if (isPendingBind()) {
            Block clicked = ExistingBlockEntities.blockState(event.getLevel(), event.getPos()).getBlock();
            if (!(clicked instanceof SensorDisplayBlock)) return;
        }

        BlockEntity be = ExistingBlockEntities.get(event.getLevel(), event.getPos());
        if (!(be instanceof SensorDisplayBlockEntity clicked)) return;
        if (com.yourname.radaraddon.block.SensorDisplayBlock.isHudGlass(clicked.getBlockState())) return;

        SensorDisplayBlockEntity master = clicked.resolveMaster();
        if (master == null) master = clicked;
        BlockPos source = master.getSourcePos();
        SensorDisplayMode peekMode = master.getMode();
        boolean helmOrTac = peekMode == SensorDisplayMode.HELM || peekMode == SensorDisplayMode.THREAT;
        if (source == null && master.getPeriscopePos() == null && !helmOrTac) return;

        BlockHitResult bhr = (BlockHitResult) event.getHitVec();
        float[] uv = SensorDisplayHitUtil.hitToPpiUv(bhr, clicked);
        if (uv == null) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        SensorDisplayMode mode = master.resolveEffectiveMode(mc.level);
        float u = uv[0];
        float v = uv[1];

        // 屏上软键优先（HUD 玻璃无软键条）
        if (!com.yourname.radaraddon.block.SensorDisplayBlock.isHudGlass(clicked.getBlockState())) {
            PpiModeButtons.Action btn = PpiModeButtons.hit(u, v, mode);
            if (btn != null) {
                if (handleModeButton(master, btn)) {
                    quietCancel(event);
                }
                return;
            }
        }

        if (source == null && mode != SensorDisplayMode.PERISCOPE && mode != SensorDisplayMode.THREAT
                && mode != SensorDisplayMode.HELM) return;

        BlockPos searchSrc = resolveSearchSource(master, mc.level);
        BlockPos sonarSrc = resolveSonarSource(master, mc.level);

        if (mode == SensorDisplayMode.PERISCOPE) {
            // 右键点在画面上：开始拖动转向；松手位移小则点选火控
            if (u < PpiModeButtons.STRIP_U0 && master.getPeriscopePos() != null
                    && !PeriscopeClientController.isActive) {
                if (PeriscopeClientController.isRemoteOperator(master.getPeriscopePos())) {
                    msg(mc.player, "§e潜望被占用 · 不可抢控");
                    PpiHudFlash.flashCode("OP BUSY", 0xFFFFAA44);
                    quietCancel(event);
                    return;
                }
                periDragging = true;
                periDragTarget = master.getPeriscopePos().immutable();
                periDragAccum = 0;
                periClickU = u / PpiModeButtons.STRIP_U0;
                periClickV = v;
                periClickSearch = searchSrc;
                periClickTracking = resolveTrackingSource(master, mc.level);
                periClickSonar = sonarSrc;
                double[] cx = new double[1];
                double[] cy = new double[1];
                GLFW.glfwGetCursorPos(mc.getWindow().getWindow(), cx, cy);
                periDragLastX = cx[0];
                periDragLastY = cy[0];
                quietCancel(event);
            }
            return;
        }

        if (mode == SensorDisplayMode.THREAT) {
            int tex = DisplayTexturePool.sizeForAssembly(
                    Math.max(1, master.getWidth()), Math.max(1, master.getHeight()));
            if (ThreatDesktop.onClick(master.getBlockPos(), u, v, tex)) quietCancel(event);
            return;
        }

        if (mode == SensorDisplayMode.HELM) {
            int tex = DisplayTexturePool.sizeForAssembly(
                    Math.max(1, master.getWidth()), Math.max(1, master.getHeight()));
            float contentU = u / PpiModeButtons.STRIP_U0;
            int[] hit = HelmWallPainter.hitControl(contentU, v, tex);
            if (hit != null) {
                RadarAddonNetwork.sendToServer(new com.yourname.radaraddon.network.AirshipHelmAdjustPacket(
                        master.getBlockPos(), hit[0], hit[1]));
                quietCancel(event);
            }
            return;
        }

        if (source == null) return;

        if (mode == SensorDisplayMode.SPLIT) {
            // 分屏内容在左侧 86% 内左右各半
            float contentU = u / PpiModeButtons.STRIP_U0;
            if (contentU < 0.5f) {
                if (searchSrc != null && handleSearchClick(event, searchSrc, contentU * 2f, v)) {
                    quietCancel(event);
                }
            } else {
                if (sonarSrc != null && handleSonarClick(event, sonarSrc, (contentU - 0.5f) * 2f, v)) {
                    quietCancel(event);
                }
            }
            return;
        }

        boolean handled = switch (mode) {
            // UV 与画家同一套 [0,1] 盘面坐标，勿再 /STRIP（会错位锁不上）
            case SEARCH -> handleSearchClick(event, searchSrc != null ? searchSrc : source, u, v);
            case SONAR -> handleSonarClick(event, sonarSrc != null ? sonarSrc : source, u, v);
            case AIRBORNE -> {
                BlockPos air = resolveAirborneSource(master, mc.level);
                yield handleAirborneClick(event, master, air != null ? air : source, u, v);
            }
            case TRACKING -> false;
            case PERISCOPE, THREAT -> false;
            default -> false;
        };
        if (handled) quietCancel(event);
    }

    /** 右键按住墙屏 OPT 画面时拖动转向 */
    public static void tickPeriWallDrag() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null) {
            periDragging = false;
            return;
        }
        long win = mc.getWindow().getWindow();
        boolean rmb = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
        if (!rmb) {
            if (periDragging && periDragAccum < 10.0) {
                tryOptClickLock();
            }
            periDragging = false;
            periDragTarget = null;
            periClickSearch = null;
            periClickTracking = null;
            periClickSonar = null;
            return;
        }
        if (!periDragging || periDragTarget == null) return;
        if (PeriscopeClientController.isActive) {
            periDragging = false;
            return;
        }
        mc.player.swinging = false;
        mc.player.swingTime = 0;
        mc.player.attackAnim = 0f;
        mc.player.oAttackAnim = 0f;

        SensorDisplayBlockEntity master = SensorDisplayHitUtil.resolveMasterLooking(mc);
        if (master == null || master.resolveEffectiveMode(mc.level) != SensorDisplayMode.PERISCOPE) {
            periDragging = false;
            return;
        }
        if (!periDragTarget.equals(master.getPeriscopePos())) {
            periDragging = false;
            return;
        }

        double[] cx = new double[1];
        double[] cy = new double[1];
        GLFW.glfwGetCursorPos(win, cx, cy);
        double dx = cx[0] - periDragLastX;
        double dy = cy[0] - periDragLastY;
        periDragLastX = cx[0];
        periDragLastY = cy[0];
        periDragAccum += Math.abs(dx) + Math.abs(dy);
        if (Math.abs(dx) < 0.01 && Math.abs(dy) < 0.01) return;

        float sens = mc.options.sensitivity().get().floatValue() * 0.6f + 0.2f;
        float f = sens * sens * sens * 0.35f;
        PeriscopeClientController.nudgeWallLook(periDragTarget, (float) (dx * f), (float) (dy * f));
    }

    /** OPT 短按点选：最近搜索/声纳叠标 → 火控锁 */
    private static void tryOptClickLock() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || periDragTarget == null) return;
        PeriscopeViewPose pose = PeriscopePoseHelper.resolve(mc.level, periDragTarget);
        if (pose == null || pose.tip == null) return;

        Long shipId = findOptBlip(pose, periClickU, periClickV, periClickSearch, periClickSonar);
        if (shipId == null) return;

        BlockPos lockSrc = periClickTracking != null ? periClickTracking
                : (periClickSearch != null ? periClickSearch : periDragTarget);
        RadarAddonNetwork.sendToServer(new LockShipPacket(lockSrc, shipId));
        selectedShipId = shipId;
        msg(mc.player, "§aOPT → 火控 #" + shipId);
        PpiHudFlash.flashCode("FC #" + (shipId % 10000), 0xFF3CFF9A);
    }

    @Nullable
    private static Long findOptBlip(PeriscopeViewPose pose, float u, float v,
                                    @Nullable BlockPos searchSrc, @Nullable BlockPos sonarSrc) {
        float look = pose.yaw % 360f;
        if (look < 0) look += 360f;
        float halfFov = 38f;
        Long best = null;
        double bestD = 0.07;

        var search = searchSrc != null ? SensorFeedCache.getSearch(searchSrc) : null;
        if (search != null && search.results != null) {
            for (ShipScanResult r : search.results) {
                if (r == null || r.center == null) continue;
                double[] uv = worldToOptUv(pose.tip, look, halfFov, r.center.x, r.center.y, r.center.z);
                if (uv == null) continue;
                double d = Math.hypot(uv[0] - u, uv[1] - v);
                if (d < bestD) {
                    bestD = d;
                    best = r.shipId;
                }
            }
        }
        var sn = sonarSrc != null ? SensorFeedCache.getSonar(sonarSrc) : null;
        if (sn != null && sn.contacts != null) {
            for (SonarContact ct : sn.contacts) {
                if (ct.shipId() == SonarBlockEntity.PERISCOPE_CUE_ID) continue;
                if (sn.ownShipId > 0 && ct.shipId() == sn.ownShipId) continue;
                if (ct.shipId() <= 0) continue;
                double[] uv = worldToOptUv(pose.tip, look, halfFov, ct.x(), ct.y(), ct.z());
                if (uv == null) continue;
                double d = Math.hypot(uv[0] - u, uv[1] - v);
                if (d < bestD) {
                    bestD = d;
                    best = ct.shipId();
                }
            }
        }
        return best;
    }

    @Nullable
    private static double[] worldToOptUv(net.minecraft.world.phys.Vec3 tip, float lookBrg, float halfFov,
                                         double x, double y, double z) {
        double dx = x - tip.x;
        double dy = y - tip.y;
        double dz = z - tip.z;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist < 2 || dist > 4000) return null;
        float brg = (float) Math.toDegrees(Math.atan2(-dx, dz));
        brg %= 360f;
        if (brg < 0) brg += 360f;
        float dBrg = brg - lookBrg;
        while (dBrg > 180f) dBrg -= 360f;
        while (dBrg < -180f) dBrg += 360f;
        if (Math.abs(dBrg) > halfFov) return null;
        float elev = (float) Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        return new double[]{0.5 + dBrg / (halfFov * 2f), 0.5 - elev / 50f};
    }

    private static boolean handleModeButton(SensorDisplayBlockEntity master, PpiModeButtons.Action btn) {
        BlockPos displayPos = master.getBlockPos();
        Minecraft mc = Minecraft.getInstance();
        return switch (btn) {
            case RETURN_TO_TAC -> {
                SensorDisplayMode cur = master.getMode() == SensorDisplayMode.AUTO
                        ? master.resolveEffectiveMode(mc.level) : master.getMode();
                if (cur == SensorDisplayMode.THREAT) {
                    PpiHudFlash.flashCode("TAC", 0xFF3CFF9A);
                    yield true;
                }
                master.setMode(SensorDisplayMode.THREAT);
                RadarAddonNetwork.sendToServer(new SetSensorDisplayModePacket(displayPos, SensorDisplayMode.THREAT));
                PpiHudFlash.flashCode("TAC", 0xFF3CFF9A);
                msg(mc.player, "§b显示 → 战术电脑");
                yield true;
            }
            case CYCLE_OPT_FX -> {
                boolean opt = master.resolveEffectiveMode(mc.level) == SensorDisplayMode.PERISCOPE;
                String label = opt ? OptClientSettings.cycleFxPreset() : OptClientSettings.cycleCrtOnly();
                msg(mc.player, "§b视效 → " + label);
                yield true;
            }
            case TOGGLE_OPT_HOLD -> {
                OptClientSettings.toggleFreeze(displayPos);
                msg(mc.player, OptClientSettings.frozen(displayPos) ? "§e本屏冻结" : "§a本屏解除冻结");
                yield true;
            }
            case TOGGLE_SENSOR_MODE -> {
                SensorDisplayMode cur = master.resolveEffectiveMode(mc.level);
                SensorDisplayMode soft = PpiModeButtons.softkeyMode(cur, buildCaps(master, mc.level));
                yield toggleSensorMode(master, soft, mc);
            }
            case MISSILE_FLY -> {
                com.yourname.radaraddon.client.MissileChaseCamController.enterNearest();
                yield true;
            }
        };
    }

    private static boolean toggleSensorMode(SensorDisplayBlockEntity master, SensorDisplayMode soft,
                                            Minecraft mc) {
        return switch (soft) {
            case SEARCH, AUTO -> {
                BlockPos searchSrc = resolveSearchSource(master, mc.level);
                if (searchSrc == null) {
                    PpiHudFlash.flashCode("NO SRCH", 0xFFFF6644);
                    yield true;
                }
                SensorFeedCache.SearchFeed feed = SensorFeedCache.getSearch(searchSrc);
                String next = (feed != null && feed.mode == SearchRadarBlockEntity.RadarMode.TWS)
                        ? "SCAN" : "TWS";
                if (feed != null) {
                    feed.mode = SearchRadarBlockEntity.RadarMode.valueOf(next);
                }
                RadarAddonNetwork.sendToServer(new SetRadarModePacket(searchSrc, next, false));
                PpiHudFlash.flashCode(next, 0xFF66CCFF);
                msg(mc.player, "§b搜索雷达 → " + next);
                yield true;
            }
            case AIRBORNE -> {
                BlockPos airSrc = resolveAirborneSource(master, mc.level);
                if (airSrc == null) {
                    PpiHudFlash.flashCode("NO AIR", 0xFFFF6644);
                    yield true;
                }
                SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(airSrc);
                AirborneRadarBlockEntity.AirborneMode cur = feed != null ? feed.mode : AirborneRadarBlockEntity.AirborneMode.TWS;
                AirborneRadarBlockEntity.AirborneMode nextM = cur.next();
                String next = nextM.name();
                float angle = feed != null ? feed.scrScanAngle : 0f;
                float el = feed != null ? feed.scrScanEl : 0f;
                if (feed != null) feed.mode = nextM;
                RadarAddonNetwork.sendToServer(new SetAirborneModePacket(airSrc, next, angle, el, true));
                PpiHudFlash.flashCode(next, 0xFF66CCFF);
                msg(mc.player, "§b机载雷达 → " + next);
                yield true;
            }
            case SONAR -> {
                BlockPos sonarSrc = resolveSonarSource(master, mc.level);
                if (sonarSrc == null) {
                    PpiHudFlash.flashCode("NO SONR", 0xFFFF6644);
                    yield true;
                }
                SensorFeedCache.SonarFeed feed = SensorFeedCache.getSonar(sonarSrc);
                SonarBlockEntity.Mode next = (feed != null && feed.mode == SonarBlockEntity.Mode.ACTIVE)
                        ? SonarBlockEntity.Mode.PASSIVE : SonarBlockEntity.Mode.ACTIVE;
                SensorFeedCache.setSonarMode(sonarSrc, next);
                RadarAddonNetwork.sendToServer(SonarActionPacket.mode(sonarSrc, next));
                String label = next == SonarBlockEntity.Mode.ACTIVE ? "ACTIVE" : "PASSIVE";
                PpiHudFlash.flashCode(next == SonarBlockEntity.Mode.ACTIVE ? "ACT" : "PAS", 0xFF66CCFF);
                msg(mc.player, "§b声纳 → " + label);
                yield true;
            }
            case TRACKING -> {
                BlockPos trSrc = resolveTrackingSource(master, mc.level);
                if (trSrc == null) {
                    PpiHudFlash.flashCode("NO TRK", 0xFFFF6644);
                    yield true;
                }
                SensorFeedCache.TrackingFeed feed = SensorFeedCache.getTracking(trSrc);
                String next = (feed != null && feed.trackMode == TrackingRadarBlockEntity.TrackMode.TWS)
                        ? "STT" : "TWS";
                if (feed != null) {
                    feed.trackMode = TrackingRadarBlockEntity.TrackMode.valueOf(next);
                }
                RadarAddonNetwork.sendToServer(new SetRadarModePacket(trSrc, next, true));
                PpiHudFlash.flashCode(next, 0xFF66CCFF);
                msg(mc.player, "§b跟踪雷达 → " + next);
                yield true;
            }
            default -> {
                PpiHudFlash.flashCode("—", 0xFF889988);
                yield true;
            }
        };
    }

    private static String modeZh(SensorDisplayMode m) {
        return switch (m) {
            case SEARCH, AUTO -> "搜索";
            case SONAR -> "声纳";
            case TRACKING -> "跟踪";
            case AIRBORNE -> "机载";
            case SPLIT -> "分屏";
            case PERISCOPE -> "潜望";
            case LASER_POD -> "激光吊舱";
            case DESIGNATOR_SAT -> "垂发卫星";
            case MISSILE_CHASE -> "导弹跟飞";
            case THREAT -> "战术电脑";
            case HELM -> "飞艇舵系";
        };
    }

    private static PpiModeButtons.Caps buildCaps(SensorDisplayBlockEntity master, net.minecraft.world.level.Level level) {
        PpiModeButtons.Caps caps = new PpiModeButtons.Caps();
        BlockPos p = master.getSourcePos();
        BlockPos s = master.getSecondarySourcePos();
        caps.search = isBlock(level, p, com.yourname.radaraddon.block.SearchRadarBlock.class)
                || isBlock(level, s, com.yourname.radaraddon.block.SearchRadarBlock.class);
        caps.sonar = isBlock(level, p, com.yourname.radaraddon.block.SonarBlock.class)
                || isBlock(level, s, com.yourname.radaraddon.block.SonarBlock.class);
        caps.tracking = isBlock(level, p, com.yourname.radaraddon.block.TrackingRadarBlock.class)
                || isBlock(level, s, com.yourname.radaraddon.block.TrackingRadarBlock.class);
        caps.airborne = isBlock(level, p, com.yourname.radaraddon.block.AirborneRadarBlock.class)
                || isBlock(level, s, com.yourname.radaraddon.block.AirborneRadarBlock.class);
        caps.split = caps.search && caps.sonar && s != null;
        caps.periscope = master.getPeriscopePos() != null;
        caps.threat = caps.search || caps.sonar || caps.tracking || caps.airborne || caps.periscope;
        BlockPos search = resolveSearchSource(master, level);
        var sf = SensorFeedCache.getSearch(search);
        if (sf != null) caps.radarMode = sf.mode;
        BlockPos sonar = resolveSonarSource(master, level);
        var snf = SensorFeedCache.getSonar(sonar);
        if (snf != null) caps.sonarMode = snf.mode;
        BlockPos air = resolveAirborneSource(master, level);
        var af = SensorFeedCache.getAirborne(air);
        if (af != null) caps.airborneMode = af.mode;
        BlockPos tr = resolveTrackingSource(master, level);
        var tf = SensorFeedCache.getTracking(tr);
        if (tf != null) caps.trackMode = tf.trackMode;
        return caps;
    }

    private static boolean isBlock(net.minecraft.world.level.Level level, BlockPos pos,
                                   Class<? extends Block> type) {
        if (level == null || pos == null) return false;
        return type.isInstance(ExistingBlockEntities.blockState(level, pos).getBlock());
    }

    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (mc.screen != null) return;

        SensorDisplayBlockEntity master = SensorDisplayHitUtil.resolveMasterLooking(mc);
        if (master == null) return;
        if (com.yourname.radaraddon.block.SensorDisplayBlock.isHudGlass(master.getBlockState())) return;
        BlockPos source = master.getSourcePos();
        BlockPos peri = master.getPeriscopePos();

        SensorDisplayMode mode = master.resolveEffectiveMode(mc.level);
        double delta = event.getScrollDelta();
        if (Math.abs(delta) < 1e-4) return;

        if (mode == SensorDisplayMode.PERISCOPE && peri != null) {
            if (!PeriscopeClientController.isActive) {
                if (PeriscopeClientController.isRemoteOperator(peri)) {
                    msg(mc.player, "§e潜望被占用 · 不可变焦");
                    event.setCanceled(true);
                    return;
                }
                PeriscopeClientController.nudgeWallZoom(peri, delta);
                event.setCanceled(true);
            }
            return;
        }

        if (mode == SensorDisplayMode.THREAT) {
            float[] uv = SensorDisplayHitUtil.lookingUv(mc);
            if (ThreatDesktop.scrollBoard(master.getBlockPos(), uv, delta)) {
                event.setCanceled(true);
            }
            return;
        }

        if (source == null) return;

        if (replayMode) {
            float scrub = PpiReplayBuffer.getScrubPos() + (float) (delta > 0 ? 0.08 : -0.08);
            scrub = Math.max(0f, Math.min(1f, scrub));
            PpiReplayBuffer.scrub(source, scrub);
            event.setCanceled(true);
            return;
        }

        boolean shift = mc.player.isShiftKeyDown();
        boolean handled = false;

        BlockPos searchSrc = resolveSearchSource(master, mc.level);
        BlockPos sonarSrc = resolveSonarSource(master, mc.level);

        if (mode == SensorDisplayMode.SONAR) {
            if (!shift && sonarSrc != null) {
                handled = scrollSonarActiveOrHydro(sonarSrc, delta);
            }
        } else if (mode == SensorDisplayMode.SEARCH || mode == SensorDisplayMode.SPLIT) {
            BlockPos bandSrc = searchSrc != null ? searchSrc : source;
            if (shift) {
                handled = cycleSearchRadius(bandSrc, delta);
            } else {
                handled = cycleSearchRadius(bandSrc, delta);
            }
        }

        if (handled) {
            event.setCanceled(true);
        }
    }

    @Nullable
    private static BlockPos resolveSearchSource(SensorDisplayBlockEntity master, net.minecraft.world.level.Level level) {
        BlockPos p = master.getSourcePos();
        BlockPos s = master.getSecondarySourcePos();
        if (p != null && ExistingBlockEntities.blockState(level, p).getBlock() instanceof com.yourname.radaraddon.block.SearchRadarBlock) return p;
        if (s != null && ExistingBlockEntities.blockState(level, s).getBlock() instanceof com.yourname.radaraddon.block.SearchRadarBlock) return s;
        return p;
    }

    @Nullable
    private static BlockPos resolveSonarSource(SensorDisplayBlockEntity master, net.minecraft.world.level.Level level) {
        BlockPos p = master.getSourcePos();
        BlockPos s = master.getSecondarySourcePos();
        if (p != null && ExistingBlockEntities.blockState(level, p).getBlock() instanceof com.yourname.radaraddon.block.SonarBlock) return p;
        if (s != null && ExistingBlockEntities.blockState(level, s).getBlock() instanceof com.yourname.radaraddon.block.SonarBlock) return s;
        return p;
    }

    @Nullable
    private static BlockPos resolveTrackingSource(SensorDisplayBlockEntity master, net.minecraft.world.level.Level level) {
        BlockPos p = master.getSourcePos();
        BlockPos s = master.getSecondarySourcePos();
        if (p != null && ExistingBlockEntities.blockState(level, p).getBlock() instanceof com.yourname.radaraddon.block.TrackingRadarBlock) return p;
        if (s != null && ExistingBlockEntities.blockState(level, s).getBlock() instanceof com.yourname.radaraddon.block.TrackingRadarBlock) return s;
        return null;
    }

    @Nullable
    private static BlockPos resolveAirborneSource(SensorDisplayBlockEntity master, net.minecraft.world.level.Level level) {
        BlockPos p = master.getSourcePos();
        BlockPos s = master.getSecondarySourcePos();
        if (p != null && ExistingBlockEntities.blockState(level, p).getBlock() instanceof com.yourname.radaraddon.block.AirborneRadarBlock) return p;
        if (s != null && ExistingBlockEntities.blockState(level, s).getBlock() instanceof com.yourname.radaraddon.block.AirborneRadarBlock) return s;
        return p;
    }

    private static boolean handleSearchClick(PlayerInteractEvent.RightClickBlock event,
                                             BlockPos source, float u, float v) {
        SensorFeedCache.SearchFeed feed = SensorFeedCache.getSearch(source);
        if (feed == null || !feed.powered) return false;

        Long shipId = findSearchBlip(feed, u, v);
        if (shipId != null) {
            RadarAddonNetwork.sendToServer(new LockShipPacket(source, shipId));
            selectedShipId = shipId;
            msg(event.getEntity(), "§a已发送到火控 #" + shipId);
            PpiHudFlash.flashCode("FC #" + (shipId % 10000), 0xFF3CFF9A);
            return true;
        }

        if (feed.mode == SearchRadarBlockEntity.RadarMode.TWS) {
            double dx = u - 0.5;
            double dy = v - 0.5;
            float angle = (float) Math.toDegrees(Math.atan2(dy, dx));
            SensorFeedCache.setSearchScanAngle(source, angle);
            RadarAddonNetwork.sendToServer(new SetScanAnglePacket(source, angle));
            msg(event.getEntity(), String.format("§bTWS 扇区 %.0f°", angle));
            PpiHudFlash.flashCode(String.format("TWS %.0f", angle), 0xFF66CCFF);
            return true;
        }
        return false;
    }

    private static boolean handleSonarClick(PlayerInteractEvent.RightClickBlock event,
                                            BlockPos source, float u, float v) {
        SensorFeedCache.SonarFeed feed = SensorFeedCache.getSonar(source);
        if (feed == null || !feed.powered) return false;

        Long shipId = findSonarContact(feed, u, v);
        if (shipId == null) return false;

        RadarAddonNetwork.sendToServer(SonarActionPacket.track(source, shipId));
        selectedShipId = shipId;
        msg(event.getEntity(), "§a声纳跟踪 #" + shipId);
        PpiHudFlash.flashCode("TRK #" + (shipId % 10000), 0xFFFFE066);
        return true;
    }

    private static boolean handleAirborneClick(PlayerInteractEvent.RightClickBlock event,
                                               SensorDisplayBlockEntity master, BlockPos source, float u, float v) {
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(source);
        if (feed == null || !feed.powered) return false;

        Minecraft mc = Minecraft.getInstance();
        int canvasSize = DisplayTexturePool.sizeForAssembly(Math.max(1, master.getWidth()), Math.max(1, master.getHeight()));
        double distSq = mc.gameRenderer.getMainCamera().getPosition()
                .distanceToSqr(SensorDisplayRenderer.blockWorldCenter(mc.level, master.getBlockPos()));
        canvasSize = PpiDetail.fromDistSq(distSq).clampTexSize(canvasSize);
        Long shipId = findAirborneTarget(feed, u, v, canvasSize);
        if (shipId == null) return false;

        RadarAddonNetwork.sendToServer(new LockAirborneTargetPacket(source, shipId));
        selectedShipId = shipId;
        msg(event.getEntity(), "§a已锁定空中目标 #" + shipId);
        PpiHudFlash.flashCode("LCK #" + (shipId % 10000), 0xFF00E5FF);
        return true;
    }

    @Nullable
    private static Long findSearchBlip(SensorFeedCache.SearchFeed feed, float u, float v) {
        var radarPos = feed.radarWorldPos;
        int radius = Math.max(1, feed.radius);
        Long best = null;
        double bestD = BLIP_HIT_UV;

        // 包内覆盖航迹（含弱回波）
        var anim = SearchPpiPainter.visibleIds(feed.pos);

        for (ShipScanResult ship : feed.results) {
            if (anim != null && !anim.isEmpty() && !anim.contains(ship.shipId)) continue;
            double relX = ship.center.x - radarPos.x;
            double relZ = ship.center.z - radarPos.z;
            if (Math.hypot(relX, relZ) > radius) continue;

            double su = 0.5 + relX / (2.0 * radius);
            double sv = 0.5 + relZ / (2.0 * radius);
            if (su < 0 || su > 1 || sv < 0 || sv > 1) continue;
            double d = Math.hypot(su - u, sv - v);
            if (d < bestD) {
                bestD = d;
                best = ship.shipId;
            }
        }
        return best;
    }

    @Nullable
    private static Long findSonarContact(SensorFeedCache.SonarFeed feed, float u, float v) {
        Long hullHit = SonarPpiHulls.hitUv(u, v, feed.contacts, feed.ownShipId);
        if (hullHit != null) return hullHit;
        double eff = 0.46;
        Long best = null;
        double bestD = 0.06;

        for (SonarContact ct : feed.contacts) {
            if (feed.ownShipId > 0 && ct.shipId() == feed.ownShipId) continue;
            float snr = ct.shipId() == feed.lockedShipId ? Math.max(ct.snr(), 0.75f) : ct.snr();
            if (snr < 0.06f) continue;

            double rdx = ct.x() - feed.originX;
            double rdz = ct.z() - feed.originZ;
            double dist = Math.sqrt(rdx * rdx + rdz * rdz);
            if (dist < 1e-3) continue;

            double ang = Math.atan2(rdz, rdx);
            double nd = Math.min(1.0, dist / Math.max(1.0, feed.range));
            double su = 0.5 + Math.cos(ang) * nd * eff;
            double sv = 0.5 + Math.sin(ang) * nd * eff;
            double hitR = 0.04 + (1.0 - snr) * 0.04;
            double d = Math.hypot(su - u, sv - v);
            if (d < hitR && d < bestD) {
                bestD = d;
                best = ct.shipId();
            }
        }
        return best;
    }

    @Nullable
    private static Long findAirborneTarget(SensorFeedCache.AirborneFeed feed, float u, float v, int canvasSize) {
        Long best = null;
        double bestD = BLIP_HIT_UV;
        Minecraft mc = Minecraft.getInstance();
        float ownHdg = AirbornePpiGeom.ownHeadingDeg(mc.level, feed.pos);
        double range = AirbornePpiGeom.rangeMeters(feed);
        long now = System.currentTimeMillis();

        for (AirborneRadarTarget t : feed.targets) {
            if (!AirborneContactView.selectable(t, feed) || AirborneContactView.opacity(t, feed, now) <= 0.01f) continue;
            var observed = t.pos();
            if (observed == null) continue;
            double relX = observed.x - feed.radarPos.x;
            double relZ = observed.z - feed.radarPos.z;
            if (!AirbornePpiGeom.inPpiView(feed, t.shipId(), relX, relZ, ownHdg)) continue;
            float[] uv = AirbornePpiGeom.ppiUv(relX, relZ, ownHdg, range, canvasSize, feed);
            if (uv[0] < 0f || uv[0] > 1f || uv[1] < 0f || uv[1] > 1f) continue;
            double d = Math.hypot(uv[0] - u, uv[1] - v);
            if (d < bestD) {
                bestD = d;
                best = t.shipId();
            }
        }
        return best;
    }

    private static boolean scrollSonarActiveOrHydro(BlockPos source, double delta) {
        SensorFeedCache.SonarFeed feed = SensorFeedCache.getSonar(source);
        if (feed == null || !feed.powered) return false;
        if (feed.mode == SonarBlockEntity.Mode.ACTIVE) {
            return scrollSonarTerrainSlice(source, feed, delta);
        }
        if (feed.mode == SonarBlockEntity.Mode.PASSIVE) {
            float yaw = normalize(feed.hydroYaw + (float) (delta > 0 ? -8 : 8));
            SensorFeedCache.setSonarHydroYaw(source, yaw);
            RadarAddonNetwork.sendToServer(SonarActionPacket.hydro(source, yaw));
            msg(Minecraft.getInstance().player, String.format("§b水听器 %.0f°", yaw));
            PpiHudFlash.flashCode(String.format("HY %.0f", yaw), 0xFFFF6688);
            return true;
        }
        return false;
    }

    private static boolean scrollSonarTerrainSlice(BlockPos source, SensorFeedCache.SonarFeed feed, double delta) {
        int sea = feed.seaLevel;
        float cur = Float.isNaN(feed.terrainSliceY) ? (float) feed.originY : feed.terrainSliceY;
        // 滚轮上：抬升切片；下：下降。不超过海平面
        int step = SonarBlockEntity.TERRAIN_SCROLL_STEP;
        float next = cur + (float) (delta > 0 ? step : -step);
        next = Math.max(sea - SonarBlockEntity.TERRAIN_MAX_DEPTH, Math.min(sea, next));
        if (Math.abs(next - cur) < 0.05f) {
            PpiHudFlash.flashCode(next >= sea - 0.1f ? "SEA MAX" : "DEP MAX", 0xFFFFAA44);
            return true;
        }
        SensorFeedCache.setSonarTerrainSliceY(source, next);
        RadarAddonNetwork.sendToServer(SonarActionPacket.terrainSlice(source, next));
        int depth = Math.round(sea - next);
        PpiHudFlash.flashCode(String.format("Y%.0f", next), 0xFF66FFCC);
        msg(Minecraft.getInstance().player,
                String.format("§b地形切片 Y %.0f  ·  海下 %dm", next, Math.max(0, depth)));
        return true;
    }

    private static boolean cycleSearchBand(BlockPos source, double delta) {
        return false;
    }

    private static boolean cycleSearchRadius(BlockPos source, double delta) {
        SensorFeedCache.SearchFeed feed = SensorFeedCache.getSearch(source);
        if (feed == null) return false;

        int current = feed.radius;
        int idx = 0;
        for (int i = 0; i < RADIUS_OPTIONS.length; i++) {
            if (RADIUS_OPTIONS[i] == current) {
                idx = i;
                break;
            }
        }
        int nextIdx = delta > 0
                ? (idx + 1) % RADIUS_OPTIONS.length
                : (idx + RADIUS_OPTIONS.length - 1) % RADIUS_OPTIONS.length;
        int next = RADIUS_OPTIONS[nextIdx];
        RadarAddonNetwork.sendToServer(new SearchRadiusPacket(source, next));
        msg(Minecraft.getInstance().player, "§b搜索半径 " + next + "m");
        PpiHudFlash.flashCode("RNG " + next + "M", 0xFF3CFF9A);
        return true;
    }

    private static float normalize(float a) {
        while (a > 180f) a -= 360f;
        while (a < -180f) a += 360f;
        return a;
    }

    private static boolean isPendingBind() {
        if (SensorDisplayBlock.pendingBindClient == null) return false;
        if (System.currentTimeMillis() > SensorDisplayBlock.pendingBindUntilMs) {
            SensorDisplayBlock.pendingBindClient = null;
            return false;
        }
        return true;
    }

    private static void msg(net.minecraft.world.entity.player.Player player, String text) {
        if (player == null) return;
        long now = System.currentTimeMillis();
        if (now - lastInteractMsgMs < 250) return;
        lastInteractMsgMs = now;
        player.displayClientMessage(Component.literal(text), true);
    }
}
