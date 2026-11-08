package com.yourname.radaraddon.bombsight;

import com.yourname.radaraddon.BombDropSafe;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bombsight.net.NordenAimPacket;
import com.yourname.radaraddon.bombsight.net.NordenCommandPacket;
import com.yourname.radaraddon.bombsight.net.NordenNetwork;
import com.yourname.radaraddon.bombsight.net.NordenOpenPacket;
import com.yourname.radaraddon.bombsight.net.NordenSolutionPacket;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.firecontrol.norden.NordenBallistics;
import com.yourname.radaraddon.firecontrol.norden.NordenCcip;
import com.yourname.radaraddon.firecontrol.norden.NordenImpact;
import com.yourname.radaraddon.munition.BombDrag;
import com.yourname.radaraddon.munitions.kg.KgDrop;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * NB-1 bombsight server side (R11, user 11-02: the sight shows where a bomb released now lands; the player only zooms and
 * releases). Every server tick while an operator is in the sight (block-entity tick: after the entity loop, so a bomb
 * released here gets the level-END launch no-clip gravity at age 0, {@link NordenBallistics#PHASE_BLOCK_ENTITY}):
 * <ol>
 * <li>Pick the first loaded rack the sight takes on this aircraft (LaserPodRackScan.scan: loaded chunks only, cached 2.5 s).</li>
 * <li>Read what the drop will read this same tick: the rack's spawn and hang direction (NordenRackGeometry = the drop procedure's
 * own resolve), the ship down axis and the VS point velocity at the spawn (BombDropSafe.releasePlatformVelocity, the function
 * finishDrop uses; one VS game-tick snapshot, world frame).</li>
 * <li>Impact on the real ground: NordenBallistics.onGround (the fall's move segments tested against the ground every half
 * block, as the arrow's clip lands) over the world heightmap MOTION_BLOCKING, loaded chunks only: an unloaded column is never
 * loaded; there the sea level stands in and the HUD says "估高". The next tick's impact (spawn and velocity stepped by their measured
 * change) gives the tick quantisation shown on the HUD.</li>
 * <li>Left button (manual release; a stick of N at the set interval) -> LaserPodRackScan.fire on that rack, in this tick.</li>
 * </ol>
 * Nothing here is saved (no NBT, no SavedData); all state is transient. Top-level class.
 */
public class NordenSightBlockEntity extends BlockEntity {
    public static final double OPERATOR_RANGE = 8.0;
    static final int MAX_STICK = 8, MIN_INTERVAL = 2, MAX_INTERVAL = 20, RACK_SLOTS = 64;
    /** After leaving, the same player cannot re-enter for this many ticks (a held right button repeats use). */
    static final int REENTRY_TICKS = 15;
    static final double SEA_LEVEL = 63;
    /** Bomb label when no rack is taken: the cross wires then show a plain (NORMAL drag) bomb from the sight itself. */
    static final String NO_RACK_LABEL = "无挂架·按普通弹估";
    static final String LOOSE_LABEL = "小型炸弹(方块)·普通";
    /** Loose little bomb blocks are rescanned this often (ticks), like LaserPodRackScan's 2.5 s cache. */
    static final int LOOSE_RESCAN = 50;

    @Nullable private UUID operator, lastOperator;
    private long leftAt = Long.MIN_VALUE;
    private boolean manualPending;
    private int stickCount = 1, stickInterval = 4, stickLeft;
    /** CLU-1: index into ClusterHobFuze.LEVELS (0 = the timer); transient like the stick settings. */
    private int hobIndex;
    private long nextStickTick;
    @Nullable private BlockPos lastRack;
    @Nullable private Vec3 prevSpawn, prevPlat;
    private long prevTick = Long.MIN_VALUE;
    private int sendCooldown;
    private List<BlockPos> looseCache = new java.util.ArrayList<>();
    private long looseAt = -LOOSE_RESCAN; // forces a scan on the first tick (gameTime >= 0)
    // diagnostics (transient)
    private int diagEntity = -1, diagAge;
    @Nullable private NordenImpact diagPredicted;
    @Nullable private Vec3 diagLast;

    public NordenSightBlockEntity(BlockPos pos, BlockState state) {
        super(NordenSightRegistry.SIGHT_BE.get(), pos, state);
    }

    // ------------------------------------------------------------------------------------------------------------- operator
    public void enter(ServerPlayer sp) {
        if (!(level instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        if (sp.getUUID().equals(lastOperator) && sl.getGameTime() - leftAt < REENTRY_TICKS) return;
        if (operator != null && !operator.equals(sp.getUUID()) && sl.getServer().getPlayerList().getPlayer(operator) != null) {
            sp.displayClientMessage(net.minecraft.network.chat.Component.literal("瞄准器已有人使用"), true);
            return;
        }
        NordenSightService.leaveOthers(sp, this);
        operator = sp.getUUID();
        looseAt = -LOOSE_RESCAN; // rescan the loose bombs now
        prevSpawn = null;
        prevPlat = null;
        lastRack = null;
        NordenSightService.track(sp.getUUID(), sl, worldPosition);
        NordenNetwork.sendTo(sp, new NordenOpenPacket(worldPosition, true, headingYaw(sl)));
    }

    /** Operator gone (exit, logout, block broken, far away). */
    public void release() {
        if (operator != null && level instanceof ServerLevel sl) {
            ServerPlayer sp = sl.getServer().getPlayerList().getPlayer(operator);
            if (sp != null) NordenNetwork.sendTo(sp, new NordenOpenPacket(worldPosition, false, 0));
            NordenSightService.untrack(operator);
            lastOperator = operator;
            leftAt = sl.getGameTime();
        }
        operator = null;
        manualPending = false;
        stickLeft = 0;
        prevSpawn = null;
        prevPlat = null;
        lastRack = null;
    }

    boolean isOperator(ServerPlayer sp) { return operator != null && operator.equals(sp.getUUID()); }

    /** Protocol 2: the client no longer sends an aim (the sight looks at the impact point itself). Ignored. */
    public void onAim(ServerPlayer sp, NordenAimPacket p) {}

    public void onCommand(ServerPlayer sp, int cmd, int value) {
        if (!isOperator(sp)) return;
        switch (cmd) {
            case NordenCommandPacket.EXIT -> release();
            case NordenCommandPacket.MANUAL_RELEASE -> { if (stickLeft <= 0) manualPending = true; } // dropped in serverTick
            case NordenCommandPacket.STICK_COUNT -> stickCount = Mth.clamp(value, 1, MAX_STICK);
            case NordenCommandPacket.STICK_INTERVAL -> stickInterval = Mth.clamp(value, MIN_INTERVAL, MAX_INTERVAL);
            case NordenCommandPacket.HOB_NEXT -> hobIndex = (hobIndex + 1) % com.yourname.radaraddon.munition.ClusterHobFuze.LEVELS.length;
            default -> { } // ARM / SAFE / MODE (protocol 1) no longer mean anything
        }
    }

    // ------------------------------------------------------------------------------------------------------------- tick
    public void serverTick() {
        if (operator == null || !(level instanceof ServerLevel sl)) return;
        ServerPlayer op = sl.getServer().getPlayerList().getPlayer(operator);
        if (op == null || op.level() != sl || !NetworkGuards.requireNearBlock(op, worldPosition, OPERATOR_RANGE + 4)) { release(); return; }
        long now = sl.getGameTime();
        tickDiag(sl);

        LaserPodRackScan.Slot slot = pickRack(sl);
        List<BlockPos> looseNow = looseBombs(sl, now);
        // racks first, then loose little bomb blocks (NordenLooseBombs: LaserPodRackScan does not list them)
        BlockPos rack = slot != null ? slot.pos() : looseNow.isEmpty() ? null : looseNow.get(0);
        boolean loose = slot == null && rack != null;
        byte kind = slot != null ? slot.kind() : NordenLooseBombs.KIND;
        int bombs = countBombs(sl) + looseNow.size();
        int status;
        NordenImpact impact = null;
        double step = 0;
        boolean estimated = false, guidedWarn = false, burst = false, cycling = false;
        double spread = 0;
        String label = "";
        if (rack == null) {
            status = NordenSightState.NO_RACK;
            prevSpawn = null; prevPlat = null; lastRack = null;
            stickLeft = 0;
            manualPending = false;
            // No rack the sight takes: still show where a plain bomb dropped from the sight itself lands, so the cross wires
            // mean the same thing (user: "我怎么知道飞机当前的惯性投弹落点在哪"). The HUD says it is an estimate.
            label = NO_RACK_LABEL;
            if (sendCooldown <= 1) {
                Vec3 down = BombDropSafe.shipDown(sl, worldPosition);
                Vec3 sp = sightWorld(sl).add(down.scale(0.55));
                Vec3 plat = BombDropSafe.releasePlatformVelocity(sl, worldPosition, sp);
                boolean[] est = new boolean[1];
                impact = NordenBallistics.onGround(arr(sp), arr(plat), arr(down), new double[3], BombDrag.NORMAL.k0,
                        (x, z) -> groundY(sl, x, z), SEA_LEVEL, NordenBallistics.PHASE_BLOCK_ENTITY, est);
                estimated = est[0];
            }
        } else {
            Block rackBlock = sl.getBlockState(rack).getBlock();
            BombDrag drag = loose ? BombDrag.NORMAL : NordenRackGeometry.ccipDrag(rackBlock, kind);
            int burstAge = loose ? 0 : NordenRackGeometry.ccipBurstAge(rackBlock, kind);
            guidedWarn = !loose && NordenRackGeometry.guided(rackBlock, kind);
            cycling = !loose && KgDrop.cycling(sl, rack);
            label = loose ? LOOSE_LABEL : NordenRackGeometry.label(sl, rack, kind, slot.count()) + "·" + (drag != null ? drag.label : "");
            RackLaunchSpawn spawn = NordenRackGeometry.spawn(sl, rack);
            Vec3 sp = spawn.pos();
            Vec3 hang = spawn.dir().lengthSqr() > 1e-10 ? spawn.dir().normalize() : new Vec3(0, 0, 1);
            Vec3 down = BombDropSafe.shipDown(sl, rack);
            Vec3 plat = BombDropSafe.releasePlatformVelocity(sl, rack, sp);
            boolean continuous = rack.equals(lastRack) && prevSpawn != null && prevTick == now - 1;
            Vec3 dsp = continuous ? sp.subtract(prevSpawn) : plat;
            Vec3 dpl = continuous && prevPlat != null ? plat.subtract(prevPlat) : Vec3.ZERO;
            // The ground march reads up to a few thousand heightmap columns: only on the ticks the solution is sent or a bomb leaves.
            boolean needed = sendCooldown <= 1 || manualPending || stickLeft > 0;
            boolean[] est = new boolean[1];
            // CLU-1: a cluster canister opens at the sight's height of burst (0 = the timer); other bombs ignore it
            int hob = burstAge > 0 ? hob() : 0;
            impact = !needed ? null : NordenBallistics.onGround(arr(sp), arr(plat), arr(down), arr(hang), drag.k0, (x, z) -> groundY(sl, x, z),
                    SEA_LEVEL, NordenBallistics.PHASE_BLOCK_ENTITY, est, burstAge, hob);
            estimated = est[0];
            // a cluster canister that opens in the air: its bomblets fall to the ground (ClusterSubOps since 11-05); the cross
            // wires are on their pattern centre, and the HUD gets the pattern's half width (wider with the height of burst)
            burst = impact != null && impact.burst;
            if (impact != null && burst) {
                NordenImpact can = impact;
                impact = NordenCcip.effect(can, (x, z) -> groundY(sl, x, z), SEA_LEVEL, est);
                estimated = est[0];
                if (impact != null) {
                    spread = com.yourname.radaraddon.munitions.ClusterSubOps.halfSpreadForRack(sl, rack)
                            + com.yourname.radaraddon.munition.ClusterHobFuze.ejectReach(hob, impact.ticks - can.ticks);
                }
                NordenImpact next = NordenCcip.effect(NordenBallistics.onGround(arr(sp.add(dsp)), arr(plat.add(dpl)), arr(down), arr(hang), drag.k0,
                        (x, z) -> groundY(sl, x, z), SEA_LEVEL, NordenBallistics.PHASE_BLOCK_ENTITY, new boolean[1], burstAge, hob),
                        (x, z) -> groundY(sl, x, z), SEA_LEVEL, new boolean[1]);
                if (next != null && impact != null) step = Math.hypot(next.x - impact.x, next.z - impact.z);
            } else if (impact != null) {
                NordenImpact next = solve(sp.add(dsp), plat.add(dpl), down, hang, drag.k0, impact.y);
                if (next != null) step = Math.hypot(next.x - impact.x, next.z - impact.z);
            }
            lastRack = rack; prevSpawn = sp; prevPlat = plat; prevTick = now;

            // A KG bay takes 20 ticks to bring its next round down (KgDrop.cycling): wait for it, do not end the stick.
            if (stickLeft > 0) {
                status = NordenSightState.STICK;
                if (now >= nextStickTick && !cycling) dropOne(sl, rack, loose, impact, now);
            } else if (manualPending && !cycling) {
                manualPending = false;
                stickLeft = stickCount;
                dropOne(sl, rack, loose, impact, now);
                status = NordenSightState.RELEASE;
            } else {
                status = impact != null || !needed ? NordenSightState.READY : NordenSightState.NO_SOLUTION;
            }
        }
        if (--sendCooldown <= 0 || status == NordenSightState.RELEASE) {
            sendCooldown = 2;
            sendSolution(sl, op, status, impact, step, bombs, label, guidedWarn, estimated, burst, cycling, spread);
        }
    }

    /**
     * Top of the ground at a column (world heightmap, so ships are not ground). Never loads the column (PERF-4): an unloaded one
     * answers the height last read there, else NaN (unknown ground: sea-level fallback, estimated).
     */
    static double groundY(ServerLevel sl, double x, double z) {
        return NordenGroundMemo.groundY(sl, Mth.floor(x), Mth.floor(z));
    }

    private static double[] arr(Vec3 v) { return new double[]{v.x, v.y, v.z}; }

    /** The sight's cluster height of burst, blocks above ground (0 = timer). */
    private int hob() { return com.yourname.radaraddon.munition.ClusterHobFuze.level(hobIndex); }

    @Nullable
    private static NordenImpact solve(Vec3 sp, Vec3 plat, Vec3 down, Vec3 hang, double k0, double targetY) {
        return NordenBallistics.release(new double[]{sp.x, sp.y, sp.z}, new double[]{plat.x, plat.y, plat.z},
                new double[]{down.x, down.y, down.z}, new double[]{hang.x, hang.y, hang.z}, k0, targetY, NordenBallistics.PHASE_BLOCK_ENTITY);
    }

    private void dropOne(ServerLevel sl, BlockPos rack, boolean loose, @Nullable NordenImpact predicted, long now) {
        Vec3 at = NordenRackGeometry.spawn(sl, rack).pos();
        boolean fired;
        // CLU-1: a cluster canister leaving this rack now carries the sight's height of burst (NordenHobStamp, on spawn)
        NordenHobStamp.begin(hob());
        try {
            fired = loose ? NordenLooseBombs.drop(sl, rack) : LaserPodRackScan.fire(sl, rack);
        } catch (RuntimeException e) {
            RadarAddonMod.LOGGER.error("[NordenSight] release at {} failed", rack, e);
            fired = false;
        } finally {
            NordenHobStamp.end();
        }
        if (!fired) { stickLeft = 0; return; }
        if (loose) looseCache.remove(rack); else LaserPodRackScan.invalidateCacheNear(rack);
        stickLeft--;
        nextStickTick = now + stickInterval;
        lastRack = null; // the next bomb is another rack (or the same mixed rack with one fewer): restart the measured step
        noteRelease(sl, at, predicted);
    }

    // ------------------------------------------------------------------------------------------------------------- racks
    /** Loose little bomb blocks on this aircraft, nearest first; rescanned every LOOSE_RESCAN ticks, dropped ones removed. */
    private List<BlockPos> looseBombs(ServerLevel sl, long now) {
        if (now - looseAt >= LOOSE_RESCAN || now < looseAt) {
            looseCache = NordenLooseBombs.scan(sl, worldPosition);
            looseAt = now;
        }
        List<BlockPos> c = looseCache;
        while (!c.isEmpty()) {
            BlockState at = com.yourname.radaraddon.world.LoadedBlocks.state(sl, c.get(0));
            if (at != null && NordenLooseBombs.is(at)) break;
            c.remove(0);
        }
        return c;
    }

    /** First loaded rack the sight takes; a KG bay still cycling its rail gives way to another rack, else it is kept (waited for). */
    @Nullable
    private LaserPodRackScan.Slot pickRack(ServerLevel sl) {
        List<LaserPodRackScan.Slot> slots = LaserPodRackScan.scan(sl, worldPosition, RACK_SLOTS);
        LaserPodRackScan.Slot waiting = null;
        for (LaserPodRackScan.Slot s : slots) {
            if (!s.loaded() || !com.yourname.radaraddon.world.LoadedBlocks.loaded(sl, s.pos())) continue;
            if (NordenRackGeometry.ccipDrag(sl.getBlockState(s.pos()).getBlock(), s.kind()) == null) continue;
            if (!KgDrop.cycling(sl, s.pos())) return s;
            if (waiting == null) waiting = s;
        }
        return waiting;
    }

    private int countBombs(ServerLevel sl) {
        int n = 0;
        for (LaserPodRackScan.Slot s : LaserPodRackScan.scan(sl, worldPosition, RACK_SLOTS)) {
            if (s.loaded() && NordenRackGeometry.ccipDrag(sl.getBlockState(s.pos()).getBlock(), s.kind()) != null) n += Math.max(1, s.count());
        }
        return n;
    }

    // ------------------------------------------------------------------------------------------------------------- client
    private void sendSolution(ServerLevel sl, ServerPlayer op, int status, @Nullable NordenImpact impact, double step, int bombs,
            String label, boolean guided, boolean estimated, boolean burst, boolean cycling, double spread) {
        Object ship = VsPhysics.shipAt(sl, worldPosition);
        Vec3 eye = sightWorld(sl);
        Vec3 v = ship != null ? VsPhysics.pointVelocity(ship, eye).scale(1 / 20.0) : Vec3.ZERO;
        int flags = (guided ? NordenSolutionPacket.GUIDED_WARN : 0) | (impact != null ? NordenSolutionPacket.HAS_SOLUTION : 0)
                | (estimated ? NordenSolutionPacket.ESTIMATED_GROUND : 0) | (burst ? NordenSolutionPacket.BURST : 0)
                | (cycling ? NordenSolutionPacket.BAY_CYCLING : 0);
        NordenNetwork.sendTo(op, new NordenSolutionPacket(worldPosition, status, bombs, stickCount, stickInterval, flags,
                0f, impact != null ? (float) impact.ticks : 0f, 0f, 0f, (float) step,
                (float) v.x, (float) v.y, (float) v.z, headingYaw(sl),
                impact != null ? impact.x : 0, impact != null ? impact.y : 0, impact != null ? impact.z : 0, label, hob(), (float) spread));
    }

    /** Sight point (world): block centre through the ship's simulation transform. */
    Vec3 sightWorld(ServerLevel sl) {
        Vec3 local = Vec3.atCenterOf(worldPosition);
        Object ship = VsPhysics.shipAt(sl, worldPosition);
        Vec3 w = ship != null ? VsPhysics.pointToWorld(ship, local, false) : null;
        return w != null ? w : local;
    }

    /** Aircraft heading (MC yaw degrees) = the sight block's facing carried to world. */
    float headingYaw(ServerLevel sl) {
        BlockState st = getBlockState();
        net.minecraft.core.Direction f = st.hasProperty(NordenSightBlock.FACING) ? st.getValue(NordenSightBlock.FACING) : net.minecraft.core.Direction.NORTH;
        Vec3 d = new Vec3(f.getStepX(), 0, f.getStepZ());
        Object ship = VsPhysics.shipAt(sl, worldPosition);
        Vec3 w = ship != null ? VsPhysics.directionToWorld(ship, d, false) : d;
        if (w == null) w = d;
        return (float) Math.toDegrees(Math.atan2(-w.x, w.z));
    }

    // ------------------------------------------------------------------------------------------------------------- diag
    private void noteRelease(ServerLevel sl, Vec3 at, @Nullable NordenImpact predicted) {
        if (!NordenSightService.diag()) return;
        List<AbstractArrow> fresh = sl.getEntitiesOfClass(AbstractArrow.class, new AABB(at, at).inflate(4),
                e -> e.tickCount == 0 && BombDropSafe.isDropTagged(e));
        diagEntity = fresh.isEmpty() ? -1 : fresh.get(0).getId();
        diagPredicted = predicted;
        diagLast = null;
        diagAge = 0;
        RadarAddonMod.LOGGER.info("[NordenSight] release sight={} spawn=({},{},{}) predicted=({},{},{}) fall={}t entity={}",
                worldPosition, f(at.x), f(at.y), f(at.z), predicted == null ? "-" : f(predicted.x), predicted == null ? "-" : f(predicted.y),
                predicted == null ? "-" : f(predicted.z), predicted == null ? "-" : f(predicted.ticks), diagEntity);
    }

    private void tickDiag(ServerLevel sl) {
        if (diagEntity < 0) return;
        Entity e = sl.getEntity(diagEntity);
        diagAge++;
        if (e != null && e.isAlive() && diagAge < NordenBallistics.MAX_TICKS) {
            diagLast = e.position();
            if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(e)) {
                RadarAddonMod.LOGGER.info("[NordenSight] bomb {} adopted by the munition runtime prototype: solution not valid", diagEntity);
                diagEntity = -1;
            }
            return;
        }
        if (diagLast != null && diagPredicted != null) {
            RadarAddonMod.LOGGER.info("[NordenSight] impact entity={} last=({},{},{}) predicted=({},{}) miss={} age={}t",
                    diagEntity, f(diagLast.x), f(diagLast.y), f(diagLast.z), f(diagPredicted.x), f(diagPredicted.z),
                    f(Math.hypot(diagLast.x - diagPredicted.x, diagLast.z - diagPredicted.z)), diagAge);
        }
        diagEntity = -1;
    }

    private static String f(double v) { return String.format(java.util.Locale.ROOT, "%.2f", v); }

    @Override
    public void setRemoved() {
        if (level != null && !level.isClientSide) release();
        super.setRemoved();
    }
}
