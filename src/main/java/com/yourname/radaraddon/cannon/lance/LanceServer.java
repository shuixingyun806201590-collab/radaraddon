package com.yourname.radaraddon.cannon.lance;

import com.yourname.radaraddon.beam.BeamWeather;
import com.yourname.radaraddon.destruction.WeaponDestruction;
import com.yourname.radaraddon.destruction.WeaponDestructionService;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.vs2.WorldShipRayKind;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.network.PacketDistributor;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlock;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * LANCE-1 服务端：由 {@link LanceCbcBridge}（CBC mixin 反射入口）每 tick 驱动。
 * <ul>
 * <li>扳机：炮座开火面红石保持 = 按住；fireShot（AI/TAOV tryFiringShot）= 按住 10 tick。</li>
 * <li>电：从炮座相邻供电方块取 FE（{@link LanceEnergyAttach}，炮座本身不挂 FE 能力）；无电不能充能/开火。</li>
 * <li>光束：炮口沿炮轴射线（VS 船上经 VsPhysics 取世界点/向），先截到已加载区块为止，再 WorldShipRayClip（本舰透明）。</li>
 * <li>破坏：落点格（及白/淡蓝时邻格）走 {@link WeaponDestructionService#damageCell} 排队（TK-009 那套），不另起调度；
 *     不碰任何 CBC/TAOV 弹体。</li>
 * <li>广播：独立通道发起点/终点/阶段，按“离光束线段水平 512 格内”选玩家，不依赖目标区块或实体追踪距离。</li>
 * </ul>
 */
public final class LanceServer {
    private static final Map<Object, LanceRuntime> RUN = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<UUID, LanceOverloadWatch> OVERLOAD = new HashMap<>();
    /** 11-06: cooling owed per cannon mount (dimension@pos), so taking the mount apart and back does not skip it. Server thread. */
    private static final Map<String, LanceCoolMemo> COOL = new HashMap<>();

    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    private LanceServer() {}

    // ---------------------------------------------------------------- bridge entries

    static void tick(MountedBigCannonContraption c, Level level, PitchOrientedContraptionEntity poce) {
        if (!(level instanceof ServerLevel sl) || poce == null || !poce.isAlive()) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        LanceRuntime r = runtime(c);
        if (r == null) return;
        long now = sl.getGameTime();
        // 开火面红石保持 = 按住：直接读炮座 FIRE_POWERED（读档后无红石更新也对）。
        String coolKey = null;
        if (poce.getController() instanceof CannonMountBlockEntity mount) {
            r.held = mount.getBlockState().getOptionalValue(CannonMountBlock.FIRE_POWERED).orElse(r.held);
            coolKey = sl.dimension().location() + "@" + mount.getBlockPos().asLong();
            if (!r.coolRestored) { // 11-06: a reassembled lance keeps the cooling its mount owed
                r.coolRestored = true;
                LanceCoolMemo memo = COOL.get(coolKey);
                if (memo != null) r.core.resumeCooling(memo.left(now), memo.total, memo.heat);
            }
        }
        boolean trigger = r.trigger(now);
        if (!r.layout.valid) {
            if (trigger && now - r.lastInvalidNote > 40) {
                r.lastInvalidNote = now;
                sl.playSound(null, poce.blockPosition(), SoundEvents.DISPENSER_FAIL, SoundSource.BLOCKS, 1.0f, 0.6f);
            }
            return;
        }
        LanceCore.Energy energy = energyOf(poce);
        LanceStep step = r.core.tick(trigger, r.layout.radiators, energy);
        if (step.noPower && now - r.lastInvalidNote > 20) {
            r.lastInvalidNote = now;
            Object ship = VsPhysics.shipAt(sl, poce.blockPosition());
            Vec3 at = ship == null ? poce.position() : VsPhysics.pointToWorld(ship, poce.position(), false);
            if (at != null) sl.playSound(null, at.x, at.y, at.z, SoundEvents.DISPENSER_FAIL, SoundSource.BLOCKS, 0.9f, 0.75f);
        }
        if (coolKey != null) {
            int owed = r.core.pendingCool();
            if (owed > 0) COOL.put(coolKey, new LanceCoolMemo(now + owed, r.core.pendingCoolTotal(), r.core.heat()));
            else COOL.remove(coolKey);
            if (COOL.size() > 4096) COOL.entrySet().removeIf(e -> e.getValue().left(now) <= 0);
        }
        Pose pose = (step.phase == LancePhase.IDLE && !step.phaseChanged) ? null : pose(sl, c, poce, r);
        if (pose == null && step.phase != LancePhase.IDLE) {
            applyHeat(poce, c, r, 0.0); // LANCE-2：热态改客户端连续叠层；这里只把 v1 留下的 heat=1/2 归零一次
            if (step.exploded) { // 船无变换也要炸：用炮体实体位置（船上则换到世界）
                OVERLOAD.remove(poce.getUUID());
                Object ship = VsPhysics.shipAt(sl, poce.blockPosition());
                Vec3 at = ship == null ? poce.position() : VsPhysics.pointToWorld(ship, poce.position(), false);
                explode(sl, at, r.layout.radiators);
                RUN.remove(c);
                poce.discard();
            }
            return; // 船无变换等：本 tick 不画不打，状态机照走
        }
        Vec3 end = pose == null ? null : pose.muzzle;
        boolean hit = false;
        if (step.beamOn && pose != null) {
            r.weather = BeamWeather.factor(sl, BlockPos.containing(pose.muzzle));
            WorldShipRayHit h = ray(sl, pose);
            end = h.location();
            hit = !h.miss();
            long phaseTick = now + poce.getId();
            if (hit && phaseTick % LanceTuning.BLOCK_PERIOD == 0) {
                damageBlocks(sl, h, pose.dir, step.stage, r.weather, r.burn, now,pose.shipId);
            }
            if (phaseTick % LanceTuning.ENTITY_PERIOD == 0) {
                damageEntities(sl, poce, pose.muzzle, end, step.stage, r.weather, 0L);
            }
        }
        r.hitLast = hit;
        leases(sl, poce, r, pose, step, now);
        applyHeat(poce, c, r, 0.0); // LANCE-2：热态改客户端连续叠层；这里只把 v1 留下的 heat=1/2 归零一次
        if (step.overloadStarted && pose != null) {
            OVERLOAD.put(poce.getUUID(), new LanceOverloadWatch(poce, sl.dimension(), pose.receiver, r.layout.radiators));
        }
        if (step.phase == LancePhase.OVERLOAD && pose != null) {
            LanceOverloadWatch w = OVERLOAD.get(poce.getUUID());
            if (w != null) w.lastWorldPos = pose.receiver;
        }
        if (pose != null) broadcast(sl, poce, r, step, pose, end, hit, now);
        if (step.exploded) {
            OVERLOAD.remove(poce.getUUID());
            Vec3 at = pose != null ? pose.receiver : poce.position();
            explode(sl, at, r.layout.radiators);
            RUN.remove(c);
            poce.discard();
        }
    }

    static void redstone(MountedBigCannonContraption c, PitchOrientedContraptionEntity poce, int firePower) {
        LanceRuntime r = runtime(c);
        if (r != null) r.held = firePower > 0;
    }

    static void pulse(MountedBigCannonContraption c, PitchOrientedContraptionEntity poce) {
        LanceRuntime r = runtime(c);
        if (r != null && poce != null) r.pulseUntil = poce.level().getGameTime() + LanceTuning.PULSE_HOLD_TICKS;
    }

    // ---------------------------------------------------------------- layout

    static LanceRuntime runtime(MountedBigCannonContraption c) {
        if (c == null) return null;
        LanceRuntime r = RUN.get(c);
        if (r == null) {
            r = scan(c);
            RUN.put(c, r);
        }
        return r.isLance ? r : null;
    }

    static LanceRuntime scan(MountedBigCannonContraption c) {
        Direction o = c.initialOrientation();
        BlockPos start = c.getStartPos();
        if (o == null || start == null) return LanceRuntime.notLance();
        Map<BlockPos, StructureTemplate.StructureBlockInfo> blocks = c.getBlocks();
        BlockPos breech = start.relative(o.getOpposite());
        StructureTemplate.StructureBlockInfo bi = blocks.get(breech);
        if (bi == null || !(bi.state().getBlock() instanceof LanceModuleBlock lb) || lb.kind() != LanceModuleKind.RECEIVER) {
            return LanceRuntime.notLance();
        }
        List<LanceModuleKind> chain = new ArrayList<>();
        List<BlockPos> positions = new ArrayList<>();
        BlockPos p = breech;
        for (int guard = 0; guard < 512; guard++) {
            StructureTemplate.StructureBlockInfo info = blocks.get(p);
            if (info == null) break;
            chain.add(info.state().getBlock() instanceof LanceModuleBlock m ? m.kind() : null);
            positions.add(p);
            p = p.relative(o);
        }
        return new LanceRuntime(true, LanceLayout.of(chain), chain, positions, o);
    }

    // ---------------------------------------------------------------- energy

    static LanceCore.Energy energyOf(PitchOrientedContraptionEntity poce) {
        ControlPitchContraption controller = poce.getController();
        return controller instanceof BlockEntity be ? LanceEnergyAttach.energyOf(be) : amount -> false;
    }

    // ---------------------------------------------------------------- geometry

    /** 世界坐标下的炮口出光点、炮轴单位向量、机匣中心。 */
    static final class Pose {
        Vec3 muzzle;
        Vec3 dir;
        Vec3 receiver;
        long shipId;
        /** 船上时：炮口与“炮口 + 1 格炮轴”的船锚点（TK-015），客户端按船渲染变换每帧解析。 */
        com.yourname.radaraddon.vs2.ShipAnchorPoint muzzleAnchor;
        com.yourname.radaraddon.vs2.ShipAnchorPoint boreAnchor;
    }

    static Pose pose(ServerLevel sl, MountedBigCannonContraption c, PitchOrientedContraptionEntity poce, LanceRuntime r) {
        BlockPos breech = r.positions.get(0);
        Vec3 axis = Vec3.atLowerCornerOf(r.orientation.getNormal());
        Vec3 recvLocal = Vec3.atCenterOf(breech);
        Vec3 muzzleLocal = recvLocal.add(axis.scale(r.layout.muzzleExitDistance()));
        Vec3 a = poce.toGlobalVector(muzzleLocal, 0.0f);
        Vec3 b = poce.toGlobalVector(muzzleLocal.add(axis), 0.0f);
        Vec3 rc = poce.toGlobalVector(recvLocal, 0.0f);
        Pose p = new Pose();
        Object ship = VsPhysics.shipAt(sl, poce.blockPosition());
        if (ship != null) {
            Vec3 yardA = a, yardB = b;
            a = VsPhysics.pointToWorld(ship, a, false);
            b = VsPhysics.pointToWorld(ship, b, false);
            rc = VsPhysics.pointToWorld(ship, rc, false);
            if (a == null || b == null || rc == null) return null;
            p.shipId = VsPhysics.shipId(ship);
            p.muzzleAnchor = new com.yourname.radaraddon.vs2.ShipAnchorPoint(p.shipId, yardA.x, yardA.y, yardA.z, a.x, a.y, a.z);
            p.boreAnchor = new com.yourname.radaraddon.vs2.ShipAnchorPoint(p.shipId, yardB.x, yardB.y, yardB.z, b.x, b.y, b.z);
        }
        Vec3 d = b.subtract(a);
        double l = d.length();
        if (!(l > 1.0e-6) || !Double.isFinite(l)) return null;
        p.muzzle = a;
        p.dir = d.scale(1.0 / l);
        p.receiver = rc;
        return p;
    }

    /**
     * TK-015 规则 2：地形只读已加载区块（第一个未加载区块处停住，不当通透）；VS 船沿整条光束测（到已加载地形命中或满射程）。
     * 绝不同步取未加载区块。
     */
    static WorldShipRayHit ray(ServerLevel sl, Pose pose) {
        Vec3 a = pose.muzzle;
        Vec3 d = pose.dir;
        double maxLen = LanceTuning.MAX_RANGE;
        // 竖直方向不出世界高度
        double top = sl.getMaxBuildHeight() + 64, bottom = sl.getMinBuildHeight() - 16;
        if (d.y > 1.0e-6) maxLen = Math.min(maxLen, Math.max(0, (top - a.y) / d.y));
        if (d.y < -1.0e-6) maxLen = Math.min(maxLen, Math.max(0, (bottom - a.y) / d.y));
        double loaded = Math.min(maxLen, LanceRayMath.loadedLength(a.x, a.z, d.x, d.z, maxLen,
                (cx, cz) -> sl.getChunkSource().getChunkNow(cx, cz) != null));
        WorldShipRayHit terrain = loaded < 0.05 ? null : WorldShipRayClip.clipWorld(sl, a, a.add(d.scale(loaded)));
        double terrainHit = terrain == null || terrain.miss() ? Double.NaN : terrain.location().distanceTo(a);
        double shipLimit = LanceReach.shipSearchLimit(maxLen, terrainHit);
        WorldShipRayHit ship = shipLimit < 0.05 ? null : WorldShipRayClip.clipShips(sl, a, a.add(d.scale(shipLimit)), pose.shipId);
        double shipHit = ship == null ? Double.NaN : ship.location().distanceTo(a);
        LanceReachKind kind = LanceReach.decide(maxLen, loaded, terrainHit, shipHit);
        if (kind == LanceReachKind.SHIP) return ship;
        if (kind == LanceReachKind.TERRAIN) return terrain;
        Vec3 end = a.add(d.scale(LanceReach.endDistance(kind, maxLen, loaded, terrainHit, shipHit)));
        return new WorldShipRayHit(end, WorldShipRayKind.MISS, 0L, BlockPos.containing(end));
    }

    /**
     * TK-015 规则 2(b)：充能/出束时每 {@link LanceReach#LEASE_REFRESH_TICKS} tick 沿光束租“未加载或已是本炮租的”区块列（≤24，
     * AmmoChunkLeases 异步票，不同步加载），停火 {@link LanceReach#LEASE_HOLD_TICKS} tick 后全放。每次开火记一次租约数。
     */
    static void leases(ServerLevel sl, PitchOrientedContraptionEntity poce, LanceRuntime r, Pose pose, LanceStep step, long now) {
        java.util.UUID owner = poce.getUUID();
        boolean active = step.phase == LancePhase.CHARGING || step.phase.beam();
        if (active) r.leaseUntil = now + LanceReach.LEASE_HOLD_TICKS;
        if (step.fired) r.leaseLogged = false;
        if (!active && now >= r.leaseUntil) {
            if (!r.leased.isEmpty()) {
                com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.release(sl, owner,
                        com.yourname.radaraddon.munition.terrain.LeasePurpose.COLLISION);
                r.leased.clear();
            }
            return;
        }
        if (pose == null || (now + poce.getId()) % LanceReach.LEASE_REFRESH_TICKS != 0) return;
        Vec3 a = pose.muzzle, d = pose.dir;
        java.util.Set<Long> mine = r.leased;
        java.util.List<int[]> cols = LanceReach.leaseColumns(a.x, a.z, d.x, d.z, LanceTuning.MAX_RANGE,
                (cx, cz) -> mine.contains(net.minecraft.world.level.ChunkPos.asLong(cx, cz))
                        || sl.getChunkSource().getChunkNow(cx, cz) == null, LanceReach.LEASE_CAP);
        java.util.Set<Long> want = new java.util.HashSet<>();
        for (int[] c : cols) {
            net.minecraft.world.level.ChunkPos cp = new net.minecraft.world.level.ChunkPos(c[0], c[1]);
            if (com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.request(sl, owner, cp,
                    com.yourname.radaraddon.munition.terrain.LeasePurpose.COLLISION, 1)) want.add(cp.toLong());
        }
        com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.retain(sl, owner,
                com.yourname.radaraddon.munition.terrain.LeasePurpose.COLLISION, want);
        r.leased.clear();
        r.leased.addAll(want);
        if (step.phase.beam() && !r.leaseLogged) {
            r.leaseLogged = true;
            LOGGER.info("[light-lance] {} firing: {} chunk column lease(s) along the beam (cap {})",
                    poce.getUUID().toString().substring(0, 8), want.size(), LanceReach.LEASE_CAP);
        }
    }

    // ---------------------------------------------------------------- damage

    static void damageBlocks(ServerLevel sl, WorldShipRayHit h, Vec3 worldDir, LanceStage stage, double weather, LanceBurn burn, long now,long shipId) {
        if(com.yourname.radaraddon.eventplatform.EventPlatform.protectedHull(sl,h.shipId(),shipId,null))return;
        BlockPos cell = h.blockPos();
        if (cell == null) return;
        double dose = LanceTuning.blockDosePerHit(stage.index, weather);
        Vec3 dir = worldDir;
        long grid = 0L;
        if (h.kind() == WorldShipRayKind.SHIP) {
            Object ship = VsPhysics.shipAt(sl, cell);
            Vec3 local = ship == null ? null : VsPhysics.directionToLocal(ship, worldDir, false);
            if (local != null) dir = local;
            grid = ship == null ? h.shipId() : VsPhysics.shipId(ship);
        }
        // 11-06: on a moving target the burn follows the beam to the next cell instead of starting over (LanceBurn).
        double main = burn == null ? dose : burn.dose(grid, cell.getX(), cell.getY(), cell.getZ(), dir.x, dir.y, dir.z, now, dose);
        if (main >= 1) WeaponDestructionService.damageCell(sl, cell, main, false,shipId,null);
        double splash = LanceTuning.SPLASH_FACTOR[stage.index];
        if (splash <= 0) return;
        double sd = dose * splash;
        if (sd < 1) return;
        for (BlockPos n : splashCells(cell, dir, stage == LanceStage.BLUE)) {
            WeaponDestructionService.damageCell(sl, n, sd, false,shipId,null);
        }
    }

    /** 垂直于光束主轴的十字四邻（白），淡蓝再加四角成 3×3 一圈。 */
    static List<BlockPos> splashCells(BlockPos c, Vec3 dir, boolean ring) {
        Direction.Axis main = Math.abs(dir.x) >= Math.abs(dir.y) && Math.abs(dir.x) >= Math.abs(dir.z) ? Direction.Axis.X
                : Math.abs(dir.y) >= Math.abs(dir.z) ? Direction.Axis.Y : Direction.Axis.Z;
        List<Direction> side = new ArrayList<>(4);
        for (Direction d : Direction.values()) if (d.getAxis() != main) side.add(d);
        List<BlockPos> out = new ArrayList<>(8);
        for (Direction d : side) out.add(c.relative(d));
        if (ring) {
            for (Direction d1 : side) {
                for (Direction d2 : side) {
                    if (d1.getAxis().ordinal() < d2.getAxis().ordinal()) out.add(c.relative(d1).relative(d2));
                }
            }
        }
        return out;
    }

    static void damageEntities(ServerLevel sl, Entity poce, Vec3 a, Vec3 b, LanceStage stage, double weather, long autoShip) {
        float dmg = (float) LanceTuning.entityDamagePerHit(stage.index, weather);
        if (!(dmg > 0)) return;
        int fire = LanceTuning.IGNITE_SECONDS[stage.index];
        Vec3 d = b.subtract(a);
        double len = d.length();
        if (len < 1.0e-3) return;
        Set<Entity> seen = new HashSet<>();
        // 按 16 格分段取实体，避免一条斜光束一个巨盒扫遍几万个区段。
        int segs = (int) Math.ceil(len / 16.0);
        double pad = LanceTuning.HIT_HALF_WIDTH + 1.0;
        for (int i = 0; i < segs; i++) {
            Vec3 s0 = a.add(d.scale(i / (double) segs));
            Vec3 s1 = a.add(d.scale((i + 1) / (double) segs));
            AABB box = new AABB(s0, s1).inflate(pad);
            for (Entity e : sl.getEntities(poce, box, e -> e.isAlive() && !e.isSpectator()
                    && !(e instanceof com.simibubi.create.content.contraptions.AbstractContraptionEntity)
                    && e.getRootVehicle() != poce)) {
                if (!seen.add(e)) continue;
                AABB bb = e.getBoundingBox().inflate(LanceTuning.HIT_HALF_WIDTH);
                if (!bb.contains(a) && bb.clip(a, b).isEmpty()) continue;
                if (autoShip!=0L && (e instanceof net.minecraft.world.entity.player.Player
                        || e instanceof com.yourname.radaraddon.campaign.soldier.FriendlySoldier
                        || VsPhysics.shipId(VsPhysics.entityShip(e))==autoShip)) continue;
                e.hurt(sl.damageSources().generic(), dmg);
                if (fire > 0) e.setSecondsOnFire(fire);
            }
        }
    }

    static void explode(ServerLevel sl, Vec3 at, int radiators) {
        if (at == null) return;
        WeaponDestruction.withEntityDamage(sl, null, at.x, at.y, at.z, LanceTuning.explosionPower(radiators));
    }

    // ---------------------------------------------------------------- heat textures
    // LANCE-2：散热片红热由客户端 LanceModuleRenderer 按 heat 连续叠画；服务端不再换方块态（省 Create 网格重建），
    // 只在首个 tick 把 LANCE-1 时期留在炮体里的 heat>0 态归零（heatLevel(0)=0）。

    static void applyHeat(PitchOrientedContraptionEntity poce, MountedBigCannonContraption c, LanceRuntime r, double heat) {
        int lvl = LanceRuntime.heatLevel(heat);
        if (lvl == r.appliedHeat) return;
        r.appliedHeat = lvl;
        Map<BlockPos, StructureTemplate.StructureBlockInfo> blocks = c.getBlocks();
        for (int i = 0; i < r.chain.size(); i++) {
            if (r.chain.get(i) != LanceModuleKind.RADIATOR) continue;
            BlockPos lp = r.positions.get(i);
            StructureTemplate.StructureBlockInfo info = blocks.get(lp);
            if (info == null) continue;
            BlockState st = info.state();
            if (!st.hasProperty(LanceRadiatorBlock.HEAT) || st.getValue(LanceRadiatorBlock.HEAT) == lvl) continue;
            poce.setBlock(lp, new StructureTemplate.StructureBlockInfo(lp, st.setValue(LanceRadiatorBlock.HEAT, lvl), info.nbt()));
        }
    }

    // ---------------------------------------------------------------- broadcast

    static void broadcast(ServerLevel sl, Entity poce, LanceRuntime r, LanceStep step, Pose pose,
                          Vec3 end, boolean hit, long now) {
        LancePhase ph = step.phase;
        int interval = ph == LancePhase.CHARGING || ph.beam() ? 2 : ph == LancePhase.COOLING ? 10 : 0;
        boolean due = step.phaseChanged || step.stageChanged || (interval > 0 && now - r.lastSend >= interval);
        if (!due) return;
        r.lastSend = now;
        Vec3 to = end != null && ph.beam() ? end : pose.muzzle;
        int flags = (hit && ph.beam() ? LanceBeamPacket.FLAG_HIT : 0) | (pose.shipId != 0 ? LanceBeamPacket.FLAG_SHIP : 0);
        double charge = ph == LancePhase.CHARGING ? r.core.chargeTicks() / (double) LanceTuning.CHARGE_TICKS : 0.0;
        if (pose.shipId != 0 && pose.muzzleAnchor == null) flags &= ~LanceBeamPacket.FLAG_SHIP; // 无锚点就走世界坐标
        LanceBeamPacket pkt = new LanceBeamPacket(poce.getId(), ph, step.stage, step.heat, flags, r.layout.radiators,
                r.layout.guides, charge, pose.muzzle.x, pose.muzzle.y, pose.muzzle.z, to.x, to.y, to.z);
        if ((flags & LanceBeamPacket.FLAG_SHIP) != 0) {
            // v3（TK-015）：船上光束跟手——炮口/炮轴两个船锚点 + 空射射程，客户端每帧用这艘船的渲染变换解析。
            double freeLen = ph.beam() && !hit ? to.distanceTo(pose.muzzle) : 0.0;
            pkt.ship(pose.muzzleAnchor, pose.boreAnchor, freeLen);
        }
        for (ServerPlayer p : sl.players()) {
            if (LanceRayMath.inBroadcast(p.getX(), p.getZ(), pose.muzzle.x, pose.muzzle.z, to.x, to.z)) {
                LanceNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), pkt);
            }
        }
    }

    // ---------------------------------------------------------------- overload watch

    @SubscribeEvent
    public static void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || OVERLOAD.isEmpty()) return;
        Iterator<Map.Entry<UUID, LanceOverloadWatch>> it = OVERLOAD.entrySet().iterator();
        while (it.hasNext()) {
            LanceOverloadWatch w = it.next().getValue();
            Entity e = w.entity.get();
            if (e != null && !e.isRemoved()) continue;
            it.remove();
            Entity.RemovalReason why = e == null ? null : e.getRemovalReason();
            // 拆炮/被打掉（实体销毁）仍自爆；区块卸载、换维度不算。
            if (why != null && why.shouldDestroy() && event.getServer() != null) {
                ServerLevel sl = event.getServer().getLevel(w.dimension);
                if (sl != null && VS2ReflectionHelper.isLiveMinecraftLevel(sl)) explode(sl, w.lastWorldPos, w.radiators);
            }
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        RUN.clear();
        OVERLOAD.clear();
        COOL.clear();
    }
}
