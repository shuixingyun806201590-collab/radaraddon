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
import com.yourname.radaraddon.firecontrol.norden.NordenImpact;
import com.yourname.radaraddon.firecontrol.norden.NordenReleaseClock;
import com.yourname.radaraddon.munition.BombDrag;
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
 * NB-1 Norden bombsight server side. Every server tick while an operator is in the sight (block-entity tick: after the entity loop,
 * so a bomb released here gets the level-END launch no-clip gravity at age 0, {@link NordenBallistics#PHASE_BLOCK_ENTITY}):
 * <ol>
 * <li>Pick the first loaded rack the sight takes on this aircraft (LaserPodRackScan.scan: loaded chunks only, cached 2.5 s).</li>
 * <li>Read what the drop will read this same tick: the rack's spawn and hang direction (NordenRackGeometry = the drop procedure's
 * own resolve), the ship down axis and the VS point velocity at the spawn (BombDropSafe.releasePlatformVelocity, the very function
 * finishDrop uses; one VS game-tick snapshot, world frame). Hardcore mode replaces the velocity with the operator's synchronous
 * ground velocity and climb.</li>
 * <li>Impact if released now and if released next tick (spawn stepped by its measured displacement since last tick, velocity by its
 * measured change: VS sub-steps physics between game ticks, so v*dt is not the displacement); NordenReleaseClock decides.</li>
 * <li>RELEASE while armed and synced (or a manual release) -> LaserPodRackScan.fire on that rack: the same drop path as redstone.</li>
 * </ol>
 * Nothing here is saved (no NBT, no SavedData); all state is transient and cleared when the operator leaves. Top-level class.
 */
public class NordenSightBlockEntity extends BlockEntity {
    public static final double OPERATOR_RANGE = 8.0;
    /** Aim older than this (ticks) stops automatic release. */
    static final int AIM_FRESH_TICKS = 10;
    static final int MAX_STICK = 8, MIN_INTERVAL = 2, MAX_INTERVAL = 20, RACK_SLOTS = 64;

    @Nullable private UUID operator;
    private boolean armed, hardcore, manualPending;
    private int stickCount = 1, stickInterval = 4, stickLeft;
    private long nextStickTick, lastAimTick = Long.MIN_VALUE;
    private boolean synced, syncSolved;
    private double tx, ty, tz;
    private float gvx, gvz, climb;
    @Nullable private BlockPos lastRack;
    @Nullable private Vec3 prevSpawn, prevPlat;
    private long prevTick = Long.MIN_VALUE;
    private final double[] clock = new double[5];
    private int sendCooldown;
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
        if (operator != null && !operator.equals(sp.getUUID()) && sl.getServer().getPlayerList().getPlayer(operator) != null) {
            sp.displayClientMessage(net.minecraft.network.chat.Component.literal("瞄准器已有人使用"), true);
            return;
        }
        NordenSightService.leaveOthers(sp, this);
        operator = sp.getUUID();
        resetSync();
        armed = false;
        NordenSightService.track(sp.getUUID(), sl, worldPosition);
        NordenNetwork.sendTo(sp, new NordenOpenPacket(worldPosition, true, headingYaw(sl)));
    }

    /** Operator gone (exit, logout, block broken, far away). */
    public void release() {
        if (operator != null && level instanceof ServerLevel sl) {
            ServerPlayer sp = sl.getServer().getPlayerList().getPlayer(operator);
            if (sp != null) NordenNetwork.sendTo(sp, new NordenOpenPacket(worldPosition, false, 0));
            NordenSightService.untrack(operator);
        }
        operator = null;
        armed = false;
        manualPending = false;
        stickLeft = 0;
        resetSync();
    }

    private void resetSync() {
        synced = false; syncSolved = false; lastAimTick = Long.MIN_VALUE; prevSpawn = null; prevPlat = null; lastRack = null;
    }

    boolean isOperator(ServerPlayer sp) { return operator != null && operator.equals(sp.getUUID()); }

    public void onAim(ServerPlayer sp, NordenAimPacket p) {
        if (!isOperator(sp) || level == null) return;
        synced = (p.flags & NordenAimPacket.SYNCED) != 0;
        hardcore = (p.flags & NordenAimPacket.HARDCORE) != 0;
        syncSolved = (p.flags & NordenAimPacket.SYNC_SOLVED) != 0;
        tx = p.tx; ty = p.ty; tz = p.tz;
        gvx = p.gvx; gvz = p.gvz; climb = p.climb;
        lastAimTick = level.getGameTime();
        if (!synced) armed = false;
    }

    public void onCommand(ServerPlayer sp, int cmd, int value) {
        if (!isOperator(sp)) return;
        switch (cmd) {
            case NordenCommandPacket.EXIT -> release();
            case NordenCommandPacket.ARM -> armed = synced;
            case NordenCommandPacket.SAFE -> { armed = false; stickLeft = 0; }
            case NordenCommandPacket.MANUAL_RELEASE -> manualPending = true; // dropped in serverTick (same tick phase as automatic)
            case NordenCommandPacket.STICK_COUNT -> stickCount = Mth.clamp(value, 1, MAX_STICK);
            case NordenCommandPacket.STICK_INTERVAL -> stickInterval = Mth.clamp(value, MIN_INTERVAL, MAX_INTERVAL);
            case NordenCommandPacket.MODE -> hardcore = value != 0;
            default -> { }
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
        int bombs = countBombs(sl);
        int status;
        NordenImpact impact = null;
        boolean aimFresh = synced && now - lastAimTick <= AIM_FRESH_TICKS;
        String label = "";
        boolean guidedWarn = false;
        if (slot == null) {
            status = NordenSightState.NO_RACK;
            prevSpawn = null; prevPlat = null; lastRack = null;
            stickLeft = 0;
        } else {
            Block rackBlock = sl.getBlockState(slot.pos()).getBlock();
            BombDrag drag = NordenRackGeometry.drag(rackBlock, slot.kind());
            guidedWarn = NordenRackGeometry.guided(rackBlock, slot.kind());
            label = LaserPodRackScan.zhName(slot.kind(), slot.count()) + "·" + (drag != null ? drag.label : "");
            RackLaunchSpawn spawn = NordenRackGeometry.spawn(sl, slot.pos());
            Vec3 sp = spawn.pos();
            Vec3 hang = spawn.dir().lengthSqr() > 1e-10 ? spawn.dir().normalize() : new Vec3(0, 0, 1);
            Vec3 down = BombDropSafe.shipDown(sl, slot.pos());
            Vec3 plat = hardcore && syncSolved ? new Vec3(gvx, climb, gvz) : BombDropSafe.releasePlatformVelocity(sl, slot.pos(), sp);
            boolean continuous = slot.pos().equals(lastRack) && prevSpawn != null && prevTick == now - 1;
            Vec3 dsp = continuous ? sp.subtract(prevSpawn) : plat;
            Vec3 dpl = continuous && prevPlat != null ? plat.subtract(prevPlat) : Vec3.ZERO;
            double targetY = synced ? ty : sp.y - 64;
            impact = solve(sp, plat, down, hang, drag.k0, targetY);
            NordenImpact next = solve(sp.add(dsp), plat.add(dpl), down, hang, drag.k0, targetY);
            double lead = (stickCount - 1) / 2.0 * stickInterval;
            if (synced) NordenReleaseClock.decide(tx, tz, impact, next, lead, clock);
            else { clock[0] = NordenReleaseClock.NO_SOLUTION; clock[1] = clock[2] = clock[3] = 0; clock[4] = 0; }
            lastRack = slot.pos(); prevSpawn = sp; prevPlat = plat; prevTick = now;

            if (stickLeft > 0) {
                status = NordenSightState.STICK;
                if (now >= nextStickTick) dropOne(sl, slot.pos(), impact, now);
            } else if (manualPending) {
                manualPending = false;
                stickLeft = stickCount;
                dropOne(sl, slot.pos(), impact, now);
                status = NordenSightState.RELEASE;
            } else if (!synced) {
                status = NordenSightState.NO_AIM;
            } else if (!aimFresh) {
                status = NordenSightState.STALE_AIM;
            } else if (impact == null || clock[0] == NordenReleaseClock.NO_SOLUTION) {
                status = NordenSightState.NO_SOLUTION;
            } else if (clock[0] == NordenReleaseClock.LATE) {
                status = NordenSightState.LATE;
            } else if (!armed) {
                status = NordenSightState.SAFE;
            } else if (clock[0] == NordenReleaseClock.RELEASE) {
                stickLeft = stickCount;
                dropOne(sl, slot.pos(), impact, now);
                status = NordenSightState.RELEASE;
            } else {
                status = NordenSightState.ARMED;
            }
        }
        if (manualPending && slot == null) manualPending = false;
        if (--sendCooldown <= 0 || status == NordenSightState.RELEASE) {
            sendCooldown = 2;
            sendSolution(sl, op, status, impact, bombs, label, guidedWarn);
        }
    }

    @Nullable
    private static NordenImpact solve(Vec3 sp, Vec3 plat, Vec3 down, Vec3 hang, double k0, double targetY) {
        return NordenBallistics.release(new double[]{sp.x, sp.y, sp.z}, new double[]{plat.x, plat.y, plat.z},
                new double[]{down.x, down.y, down.z}, new double[]{hang.x, hang.y, hang.z}, k0, targetY, NordenBallistics.PHASE_BLOCK_ENTITY);
    }

    private void dropOne(ServerLevel sl, BlockPos rack, @Nullable NordenImpact predicted, long now) {
        Vec3 at = NordenRackGeometry.spawn(sl, rack).pos();
        boolean fired;
        try {
            fired = LaserPodRackScan.fire(sl, rack);
        } catch (RuntimeException e) {
            RadarAddonMod.LOGGER.error("[NordenSight] release at {} failed", rack, e);
            fired = false;
        }
        if (!fired) { stickLeft = 0; return; }
        LaserPodRackScan.invalidateCacheNear(rack);
        stickLeft--;
        nextStickTick = now + stickInterval;
        if (stickLeft <= 0) armed = false; // one pass per ARM
        lastRack = null; // the next bomb is another rack (or the same mixed rack with one fewer): restart the measured step
        noteRelease(sl, at, predicted);
    }

    // ------------------------------------------------------------------------------------------------------------- racks
    @Nullable
    private LaserPodRackScan.Slot pickRack(ServerLevel sl) {
        List<LaserPodRackScan.Slot> slots = LaserPodRackScan.scan(sl, worldPosition, RACK_SLOTS);
        for (LaserPodRackScan.Slot s : slots) {
            if (!s.loaded() || !sl.isLoaded(s.pos())) continue;
            if (NordenRackGeometry.drag(sl.getBlockState(s.pos()).getBlock(), s.kind()) != null) return s;
        }
        return null;
    }

    private int countBombs(ServerLevel sl) {
        int n = 0;
        for (LaserPodRackScan.Slot s : LaserPodRackScan.scan(sl, worldPosition, RACK_SLOTS)) {
            if (s.loaded() && NordenRackGeometry.drag(sl.getBlockState(s.pos()).getBlock(), s.kind()) != null) n += Math.max(1, s.count());
        }
        return n;
    }

    // ------------------------------------------------------------------------------------------------------------- client
    private void sendSolution(ServerLevel sl, ServerPlayer op, int status, @Nullable NordenImpact impact, int bombs, String label, boolean guided) {
        Object ship = VsPhysics.shipAt(sl, worldPosition);
        Vec3 eye = sightWorld(sl);
        Vec3 v = ship != null ? VsPhysics.pointVelocity(ship, eye).scale(1 / 20.0) : Vec3.ZERO;
        int flags = (armed ? NordenSolutionPacket.ARMED : 0) | (hardcore ? NordenSolutionPacket.HARDCORE : 0)
                | (guided ? NordenSolutionPacket.GUIDED_WARN : 0) | (impact != null ? NordenSolutionPacket.HAS_SOLUTION : 0);
        NordenNetwork.sendTo(op, new NordenSolutionPacket(worldPosition, status, bombs, stickCount, stickInterval, flags,
                (float) clock[1], impact != null ? (float) impact.ticks : 0f, (float) clock[2], (float) clock[3], (float) clock[4],
                (float) v.x, (float) v.y, (float) v.z, headingYaw(sl),
                impact != null ? impact.x : 0, impact != null ? impact.y : 0, impact != null ? impact.z : 0, label));
    }

    /** Lens point (world): block centre, 0.3 under it, through the ship's simulation transform. */
    Vec3 sightWorld(ServerLevel sl) {
        Vec3 local = new Vec3(worldPosition.getX() + 0.5, worldPosition.getY() + 0.2, worldPosition.getZ() + 0.5);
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
        RadarAddonMod.LOGGER.info("[NordenSight] release sight={} spawn=({},{},{}) predicted=({},{},{}) fall={}t target=({},{},{}) mode={} entity={}",
                worldPosition, f(at.x), f(at.y), f(at.z), predicted == null ? "-" : f(predicted.x), predicted == null ? "-" : f(predicted.y),
                predicted == null ? "-" : f(predicted.z), predicted == null ? "-" : f(predicted.ticks), f(tx), f(ty), f(tz),
                hardcore ? "hardcore" : "aided", diagEntity);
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
