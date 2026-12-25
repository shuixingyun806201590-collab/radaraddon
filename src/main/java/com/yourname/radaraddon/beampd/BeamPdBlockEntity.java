package com.yourname.radaraddon.beampd;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.ActiveMissileSnap;
import com.yourname.radaraddon.antimissile.SeaRamControl;
import com.yourname.radaraddon.antimissile.SeaRamMode;
import com.yourname.radaraddon.aps.ApsInterceptorGuidance;
import com.yourname.radaraddon.beam.BeamWeather;
import com.yourname.radaraddon.combat.IncomingMunitionFilter;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.IEnergyStorage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * LZ-1 small beam point-defence turret. One state machine per tick (BeamPdTuning.next): stowed → doors open (art deploy
 * 0.7 s) → ready / lasing → doors close (art stow 1 s). Lasing puts a dose on the munition each tick (BeamPdTuning.dose,
 * weather-scaled); at the CIWS hit count it is destroyed as the CIWS destroys it (BeamPdKill). Power: FE only.
 * <p>
 * Who chooses the target (modes and lease = RAM-1's SeaRamMode / SeaRamControl): AUTO = own search when no ECS station
 * holds the lease, ECS = only the station's target, REDSTONE = a pulse lases the nearest threat for a burst, OFF = never.
 * Every threat, whoever picks it, passes ApsInterceptorGuidance.isValidThreat + IncomingMunitionFilter (LaunchIdentity
 * facts + MunitionIffRule): own and allied munitions are never lased. Mobs (switch, off by default): only hostile mobs
 * ({@link Enemy}), only when no munition is held, never players / tamed / vehicles.
 */
public class BeamPdBlockEntity extends BlockEntity implements MenuProvider {
    public static final String NBT_MODE = "PdMode", NBT_MOBS = "PdMobs", NBT_ENERGY = "Energy";
    /** Dose already on a munition (runtime tag on the threat, as the CIWS's radar_ciws_hits). */
    public static final String NBT_DOSE = "radar_beam_dose";

    private float yaw, pitch;
    private int phase = BeamPdTuning.P_STOWED;
    private long phaseAt;
    private int idle;
    private SeaRamMode mode = SeaRamMode.AUTO;
    private boolean mobs;
    private final BeamPdEnergy energy = new BeamPdEnergy(this::setChanged);
    private LazyOptional<IEnergyStorage> energyCap = LazyOptional.of(() -> energy);
    // ECS lease (runtime).
    private long leaseUntil;
    @Nullable private BlockPos ecsConsole;
    @Nullable private UUID ecsTarget;
    // Current target (runtime).
    @Nullable private UUID target;
    private boolean targetMob;
    private int source = BeamPdStatus.S_NONE;
    private boolean los = true;
    private long losAt;
    private int blocked;
    private boolean powered, aiPower;
    private final BeamPdSalvo salvo = new BeamPdSalvo();
    private long burstUntil;
    // Read-outs (runtime).
    private int lastResult = BeamPdStatus.R_NONE, lastSource = BeamPdStatus.S_NONE, lastTargetDist = -1, kills, dosePct;
    private float lastTargetYaw;
    private int drawAcc, drawPerSec;
    private double weather = 1.0;
    private int syncIn;
    // Client view (from the update tag).
    @Nullable private Vec3 beamTo;
    private int clientKills;
    @Nullable private Vec3 lastImpact;
    private final float[] shown = {Float.NaN, 0f, 0f, 0f};
    private long shownAt;

    public BeamPdBlockEntity(BlockPos pos, BlockState state) {
        super(BeamPdRegistry.BE.get(), pos, state);
        yaw = restYaw(state);
    }

    public static float restYaw(BlockState state) {
        Direction d = state.hasProperty(BeamPdBlock.FACING) ? state.getValue(BeamPdBlock.FACING) : Direction.NORTH;
        return switch (d) { case SOUTH -> 0f; case WEST -> 90f; case EAST -> -90f; default -> 180f; };
    }

    public float yaw() { return yaw; }
    public float pitch() { return pitch; }
    public int phase() { return phase; }
    public long phaseAt() { return phaseAt; }
    public SeaRamMode mode() { return mode; }
    public boolean mobs() { return mobs; }
    public int energy() { return aiPower ? BeamPdTuning.FE_CAPACITY : energy.getEnergyStored(); }
    public BeamPdEnergy energyStorage() { return energy; }
    public int drawPerSec() { return drawPerSec; }
    public double weather() { return weather; }
    public int lastResult() { return lastResult; }
    public int lastSource() { return lastSource; }
    public int lastTargetDist() { return lastTargetDist; }
    public float lastTargetYaw() { return lastTargetYaw; }
    public int kills() { return kills; }
    public int dosePct() { return dosePct; }
    public boolean redstonePowered() { return powered; }
    public long leaseUntil() { return leaseUntil; }
    @Nullable public UUID target() { return target; }
    @Nullable public Vec3 beamTo() { return beamTo; }
    public int clientKills() { return clientKills; }
    public float[] clientShown() { return shown; }
    public long clientShownAt() { return shownAt; }
    public void clientShown(long at) { shownAt = at; }

    private long now() { return level == null ? 0L : level.getGameTime(); }

    // ------------------------------------------------------------------ mode / lease / ECS

    public void setMode(SeaRamMode m) {
        if (m == null || m == mode) return;
        mode = m;
        if (!SeaRamControl.ecsAccepts(m)) { leaseUntil = 0; ecsConsole = null; ecsTarget = null; }
        dropTarget();
        setChanged();
    }

    public void toggleMobs() { mobs = !mobs; if (!mobs && targetMob) dropTarget(); setChanged(); }

    public boolean ecsAccepts() { return SeaRamControl.ecsAccepts(mode); }

    public boolean ecsHeld() { return SeaRamControl.leased(now(), leaseUntil); }

    @Nullable public BlockPos ecsConsole() { return ecsHeld() ? ecsConsole : null; }

    public void notifyEcs(BlockPos console) {
        if (!ecsAccepts() || console == null) return;
        leaseUntil = now() + SeaRamControl.LEASE_TICKS;
        ecsConsole = console.immutable();
    }

    public void releaseEcs(BlockPos console) {
        if (ecsConsole == null || console == null || ecsConsole.equals(console)) {
            leaseUntil = 0;
            ecsConsole = null;
            ecsTarget = null;
            if (source == BeamPdStatus.S_ECS) dropTarget();
        }
    }

    /** ECS order: lase this munition (IFF / reach / line of sight checked here). True when taken. */
    public boolean ecsEngage(ServerLevel sl, Entity threat) {
        if (!ecsAccepts() || threat == null || !BeamPdTuning.canLase(energy())) return false;
        Vec3 c = centre(sl);
        if (c == null) return false;
        int why = vet(sl, c, threat);
        if (why != BeamPdStatus.R_NONE) { note(why, BeamPdStatus.S_ECS); return false; }
        ecsTarget = threat.getUUID();
        take(threat, false, BeamPdStatus.S_ECS);
        return true;
    }

    /** Busy on a live ECS target: a second ECS order waits. */
    public boolean ecsBusy() { return ecsTarget != null && source == BeamPdStatus.S_ECS && target != null; }

    // ------------------------------------------------------------------ tick

    public static void tick(Level level, BlockPos pos, BlockState state, BeamPdBlockEntity be) {
        if (!(level instanceof ServerLevel sl) || !VsPhysics.isLiveLevel(sl)) return;
        be.serverTick(sl, pos);
    }

    void serverTick(ServerLevel sl, BlockPos pos) {
        long now = sl.getGameTime();
        lastImpact = null;
        long owner = VsPhysics.shipId(VsPhysics.shipAt(sl, pos));
        boolean supplied = BeamPdAi.powered(owner);
        if (aiPower != supplied) { dropTarget(); aiPower = supplied; }
        if (aiPower && salvo.sync(sl, owner, now)) setChanged();
        boolean leased = SeaRamControl.leased(now, leaseUntil);
        if (!leased) { ecsConsole = null; ecsTarget = null; if (source == BeamPdStatus.S_ECS) dropTarget(); }
        if (now % 20 == Math.floorMod(pos.asLong(), 20)) weather = BeamWeather.factor(sl, pos, BeamPdTuning.RAIN, BeamPdTuning.THUNDER);
        Vec3 c = centre(sl);
        if (c == null) return;

        // Who may hold a target now.
        boolean auto = SeaRamControl.autonomous(mode, leased);
        boolean burst = mode != SeaRamMode.OFF && now < burstUntil;
        if (mode == SeaRamMode.OFF || (!auto && !burst && source != BeamPdStatus.S_ECS)) dropTarget();
        Entity t = resolve(sl);
        if (t != null) {
            int why = vetHeld(sl, c, t, now);
            if (why != BeamPdStatus.R_NONE) { note(why, source); dropTarget(); t = null; }
        } else if (target != null) {
            note(BeamPdStatus.R_LOST, source);
            dropTarget();
        }
        long phaseKey = Math.floorMod(pos.asLong(), BeamPdTuning.SEARCH_TICKS);
        if (aiPower && (auto || burst) && (t == null || targetMob || BeamPdAi.priorityNeed(t) == 0)) {
            Entity urgent = findPriority(sl, c, owner);
            if (urgent != null) { take(urgent, false, auto ? BeamPdStatus.S_AUTO : BeamPdStatus.S_REDSTONE); t = urgent; }
        }
        if (t == null && (auto || burst) && BeamPdTuning.canLase(energy()) && Math.floorMod(now - phaseKey, BeamPdTuning.SEARCH_TICKS) == 0) {
            Entity m = findThreat(sl, c);
            if (m != null) { take(m, false, burst && !auto ? BeamPdStatus.S_REDSTONE : BeamPdStatus.S_AUTO); t = m; }
            else if (auto && mobs && Math.floorMod(now - phaseKey, BeamPdTuning.MOB_SEARCH_TICKS) == 0) {
                LivingEntity mob = findMob(sl, c);
                if (mob != null) { take(mob, true, BeamPdStatus.S_AUTO); t = mob; }
            }
        }
        // A munition always pre-empts a mob.
        if (t != null && targetMob && Math.floorMod(now - phaseKey, BeamPdTuning.SEARCH_TICKS) == 0 && auto) {
            Entity m = findThreat(sl, c);
            if (m != null) { take(m, false, BeamPdStatus.S_AUTO); t = m; }
        }

        // Aim.
        boolean lase = false;
        Vec3 aim = null;
        if (t != null) {
            aim = aimPoint(t);
            Object ship = VsPhysics.shipAt(sl, pos);
            Vec3 los0 = aim.subtract(c);
            Vec3 local = ship == null ? los0 : VsPhysics.directionToLocal(ship, los0, false);
            if (local != null && local.lengthSqr() > 1e-6) {
                float wy = BeamPdGeometry.yawOf(local), wp = BeamPdGeometry.pitchOf(local);
                boolean quick = aiPower && !targetMob && BeamPdAi.priorityNeed(t) != 0;
                yaw = BeamPdTuning.slewYaw(yaw, wy, quick ? 60f : BeamPdTuning.YAW_RATE);
                pitch = BeamPdTuning.slewPitch(pitch, wp, quick ? 45f : BeamPdTuning.PITCH_RATE);
                lase = BeamPdTuning.aligned(yaw, pitch, wy, wp) && los && BeamPdTuning.canLase(energy());
            }
            idle = 0;
        } else {
            idle++;
            if (phase == BeamPdTuning.P_STOWED) {
                yaw = BeamPdTuning.slewYaw(yaw, restYaw(getBlockState()), BeamPdTuning.YAW_RATE / 2);
                pitch = BeamPdTuning.slewPitch(pitch, 0, BeamPdTuning.PITCH_RATE / 2);
            }
        }
        boolean want = (aiPower && auto) || (t != null && BeamPdTuning.canLase(energy()));
        int was = phase;
        int next = BeamPdTuning.next(phase, want, lase, (int) Math.min(Integer.MAX_VALUE, now - phaseAt), idle);
        if (next != phase) { phase = next; phaseAt = now; }
        if (!aiPower && !energy.draw(BeamPdTuning.draw(phase))) {
            if (phase == BeamPdTuning.P_LASING) { phase = BeamPdTuning.P_READY; phaseAt = now; }
            note(BeamPdStatus.R_NO_POWER, source);
        } else {
            if (!aiPower) drawAcc += BeamPdTuning.draw(phase);
        }
        if (now % 20 == 0) { drawPerSec = drawAcc; drawAcc = 0; }
        if (phase == BeamPdTuning.P_LASING && t != null) lase(sl, c, t, now);

        boolean changed = phase != was;
        if (changed || (phase == BeamPdTuning.P_LASING && --syncIn <= 0) || (t != null && now % 10 == 0)) {
            syncIn = 2;
            sync();
        } else if (phase == BeamPdTuning.P_STOWED && was == BeamPdTuning.P_STOWED && now % 40 == 0) {
            setChanged();
        }
    }

    private void lase(ServerLevel sl, Vec3 c, Entity t, long now) {
        double dist = aimPoint(t).distanceTo(c);
        lastTargetDist = (int) Math.round(dist);
        lastTargetYaw = yaw;
        lastSource = source;
        if (targetMob) {
            lastResult = BeamPdStatus.R_MOB;
            if (now % BeamPdTuning.MOB_HIT_EVERY == 0 && t instanceof LivingEntity le) {
                le.setSecondsOnFire(BeamPdTuning.MOB_FIRE_SECONDS);
                le.hurt(sl.damageSources().inFire(), (float) (BeamPdTuning.MOB_DAMAGE * weather));
            }
            return;
        }
        int need = aiPower ? BeamPdAi.priorityNeed(t) : BeamPdKill.need(t);
        if (need == 0) need = BeamPdTuning.NEED_MISSILE;
        float dose = t.getPersistentData().getFloat(NBT_DOSE) + (float) (aiPower ? BeamPdTuning.aiDose(dist, weather, need) : BeamPdTuning.dose(dist, weather));
        t.getPersistentData().putFloat(NBT_DOSE, dose);
        dosePct = (int) Math.min(100, Math.round(100.0 * dose / need));
        lastResult = BeamPdStatus.R_LASING;
        if (dose >= need) {
            lastImpact = aimPoint(t);
            BeamPdKill.kill(sl, worldPosition, t);
            kills++;
            lastResult = BeamPdStatus.R_KILLED;
            dropTarget();
            sync();
        }
    }

    // ------------------------------------------------------------------ targets

    @Nullable
    private Entity resolve(ServerLevel sl) {
        if (target == null) return null;
        Entity e = targetMob ? sl.getEntity(target) : ActiveMissileIndex.resolve(sl, target);
        return e != null && e.isAlive() && !e.isRemoved() ? e : null;
    }

    private void take(Entity t, boolean mob, int src) {
        // Every caller has just cast a clear line to it: stamp that cast (Long.MIN_VALUE here overflowed "now - losAt" and
        // stopped the re-check while lasing; test_beam_pd "dropped behind a wall").
        if (!t.getUUID().equals(target)) { los = true; losAt = now(); blocked = 0; dosePct = 0; }
        target = t.getUUID();
        targetMob = mob;
        source = src;
    }

    private void dropTarget() {
        target = null;
        targetMob = false;
        source = BeamPdStatus.S_NONE;
        blocked = 0;
    }

    private void note(int result, int src) {
        lastResult = result;
        lastSource = src;
    }

    /** Checks for a new munition target: valid threat, not own / allied (IFF), in reach, clear line of sight. */
    int vet(ServerLevel sl, Vec3 c, Entity t) {
        if (!valid(t)) return BeamPdStatus.R_NO_TARGET;
        if (protectedTarget(sl, c, t)) return BeamPdStatus.R_FRIENDLY;
        if (aimPoint(t).distanceTo(c) > BeamPdTuning.RANGE) return BeamPdStatus.R_OUT_OF_REACH;
        if (!clear(sl, c, aimPoint(t))) return BeamPdStatus.R_BLOCKED;
        if (aiPower && BeamPdAi.cannon(t)) {
            long owner = VsPhysics.shipId(VsPhysics.shipAt(sl, worldPosition));
            long now = sl.getGameTime();
            if (salvo.sync(sl, owner, now)) setChanged();
            if (salvo.ready(now)) findPriority(sl, c, owner);
            if (!salvo.active(now)) return BeamPdStatus.R_MODE;
        }
        return BeamPdStatus.R_NONE;
    }

    private boolean shellClosed(Entity e, long now) {
        return aiPower && BeamPdAi.cannon(e) && !salvo.active(now);
    }

    private boolean protectedTarget(ServerLevel sl, Vec3 c, Entity t) {
        long own = VsPhysics.shipId(VsPhysics.shipAt(sl, worldPosition));
        return IncomingMunitionFilter.ignoreForWarnAndAps(sl, own, c, t)
                || (aiPower && (BeamPdAi.protectedRound(sl, own, t) || (BeamPdAi.cannon(t) && !BeamPdAi.inbound(c, t))));
    }

    private int vetHeld(ServerLevel sl, Vec3 c, Entity t, long now) {
        if (aimPoint(t).distanceTo(c) > (targetMob ? BeamPdTuning.MOB_RANGE : BeamPdTuning.RANGE)) return BeamPdStatus.R_OUT_OF_REACH;
        if (!targetMob && !valid(t)) return BeamPdStatus.R_LOST;
        if (!targetMob && shellClosed(t, now)) return BeamPdStatus.R_MODE;
        if (!targetMob && protectedTarget(sl, c, t)) return BeamPdStatus.R_FRIENDLY;
        if (now - losAt >= BeamPdTuning.LOS_RECHECK) {
            los = clear(sl, c, aimPoint(t));
            losAt = now;
        }
        blocked = los ? 0 : blocked + 1;
        return blocked >= BeamPdTuning.LOS_LOST_TICKS ? BeamPdStatus.R_BLOCKED : BeamPdStatus.R_NONE;
    }

    @Nullable
    private Entity findPriority(ServerLevel sl, Vec3 c, long owner) {
        List<ActiveMissileSnap> snaps = new ArrayList<>(ActiveMissileIndex.query(sl, c, BeamPdTuning.RANGE));
        BeamPdAi.supplement(sl, c, snaps);
        if (snaps.isEmpty()) return null;
        snaps.sort(Comparator.comparingDouble(s -> s.pos().distanceToSqr(c)));
        long now = sl.getGameTime();
        boolean armed = salvo.active(now), waiting = salvo.ready(now);
        int seen = 0, tries = 0, count = 0;
        Entity fallback = null;
        Entity[] rounds = null;
        Object ship = VsPhysics.shipAt(sl, worldPosition);
        candidates:
        for (ActiveMissileSnap snap : snaps) {
            if (++seen > BeamPdTuning.MAX_CANDIDATES) break;
            Entity e = ActiveMissileIndex.resolve(sl, snap.id());
            int need = BeamPdAi.priorityNeed(e);
            boolean shell = need == BeamPdTuning.NEED_SHELL;
            if (need == 0 || (shell && !armed && !waiting) || (!shell && fallback != null)
                    || (shell && !BeamPdAi.inbound(c, e))
                    || IncomingMunitionFilter.ignoreForWarnAndAps(sl, owner, c, e)
                    || BeamPdAi.protectedRound(sl, owner, e)) continue;
            Vec3 to = aimPoint(e);
            if (to.distanceTo(c) > BeamPdTuning.RANGE) continue;
            Vec3 direction = to.subtract(c);
            if (ship != null) direction = VsPhysics.directionToLocal(ship, direction, false);
            if (direction == null) continue;
            float angle = BeamPdGeometry.pitchOf(direction);
            if (angle < BeamPdTuning.PITCH_MIN - BeamPdTuning.AIM_TOL ||
                    angle > BeamPdTuning.PITCH_MAX + BeamPdTuning.AIM_TOL) continue;
            if (shell && waiting) {
                // A round may be in both indices. Collect distinct rounds only for this scan.
                if (rounds == null) rounds = new Entity[BeamPdSalvo.MIN_ROUNDS + BeamPdTuning.LOS_TRIES];
                if (count == rounds.length) continue;
                for (int i = 0; i < count; i++)
                    if (rounds[i].getUUID().equals(snap.id())) continue candidates;
                rounds[count++] = e;
            } else if (tries++ < BeamPdTuning.LOS_TRIES && clear(sl, c, to)) {
                if (!waiting || count == 0) return e;
                fallback = e;
            }
        }
        if (count < BeamPdSalvo.MIN_ROUNDS) return fallback;
        // No additional rays for 1-3 rounds. Give the salvo its own bounded LOS budget.
        int visible = 0;
        Entity first = null;
        for (int i = 0; i < count && visible + count - i >= BeamPdSalvo.MIN_ROUNDS; i++) {
            if (!clear(sl, c, aimPoint(rounds[i]))) continue;
            if (first == null) first = rounds[i];
            if (++visible == BeamPdSalvo.MIN_ROUNDS) {
                salvo.open(sl, now);
                setChanged();
                return first;
            }
        }
        return fallback;
    }

    private boolean valid(Entity t) {
        if (aiPower) {
            if (BeamPdAi.priorityNeed(t) != 0) return true;
            if (BeamPdAi.cannon(t)) return false;
        }
        return ApsInterceptorGuidance.isValidThreat(t);
    }

    @Nullable
    private Entity findThreat(ServerLevel sl, Vec3 c) {
        List<ActiveMissileSnap> snaps = new ArrayList<>(ActiveMissileIndex.query(sl, c, BeamPdTuning.RANGE));
        snaps.sort(Comparator.comparingDouble(s -> s.pos().distanceToSqr(c)));
        int tries = 0, seen = 0;
        int last = BeamPdStatus.R_NO_TARGET;
        for (ActiveMissileSnap s : snaps) {
            if (++seen > BeamPdTuning.MAX_CANDIDATES) break;
            Entity e = ActiveMissileIndex.resolve(sl, s.id());
            if (!ApsInterceptorGuidance.isValidThreat(e) || shellClosed(e, sl.getGameTime())) continue;
            if (aiPower && BeamPdAi.cannon(e) && !valid(e)) continue;
            if (protectedTarget(sl, c, e)) { last = BeamPdStatus.R_FRIENDLY; continue; }
            if (aimPoint(e).distanceTo(c) > BeamPdTuning.RANGE) continue;
            if (tries++ >= BeamPdTuning.LOS_TRIES) break;
            if (clear(sl, c, aimPoint(e))) return e;
            last = BeamPdStatus.R_BLOCKED;
        }
        if (last != BeamPdStatus.R_NO_TARGET) note(last, BeamPdStatus.S_AUTO); // quiet sky keeps the last result
        return null;
    }

    @Nullable
    private LivingEntity findMob(ServerLevel sl, Vec3 c) {
        List<Mob> mobsNear = sl.getEntitiesOfClass(Mob.class, new AABB(c, c).inflate(BeamPdTuning.MOB_RANGE),
                m -> m instanceof Enemy && m.isAlive() && !m.isRemoved());
        mobsNear.sort(Comparator.comparingDouble(m -> m.position().distanceToSqr(c)));
        int tries = 0;
        for (Mob m : mobsNear) {
            if (aimPoint(m).distanceTo(c) > BeamPdTuning.MOB_RANGE) continue;
            if (tries++ >= BeamPdTuning.LOS_TRIES) break;
            if (clear(sl, c, aimPoint(m))) return m;
        }
        return null;
    }

    static Vec3 aimPoint(Entity e) {
        return e.position().add(0, e.getBbHeight() * 0.5, 0);
    }

    /** Line of sight from just outside the turret (the beam leaves the window) to the target, as the CIWS's losClear. */
    private boolean clear(ServerLevel sl, Vec3 c, Vec3 to) {
        Vec3 d = to.subtract(c);
        double len = d.length();
        if (len < 2.5) return true;
        Vec3 from = c.add(d.scale(1.6 / len));
        WorldShipRayHit hit = WorldShipRayClip.clipWorld(sl, from, to);
        return hit.miss() || hit.location().distanceToSqr(to) < 2.25;
    }

    /** Pitch pivot, world. */
    @Nullable
    Vec3 centre(ServerLevel sl) {
        Object ship = VsPhysics.shipAt(sl, worldPosition);
        Vec3 local = Vec3.atBottomCenterOf(worldPosition).add(0, BeamPdGeometry.PIVOT_Y, 0);
        return ship == null ? local : VsPhysics.pointToWorld(ship, local, false);
    }

    void redstone(boolean on) {
        if (on && !powered && level != null) {
            if (SeaRamControl.redstoneFires(mode, ecsHeld())) burstUntil = now() + BeamPdTuning.REDSTONE_BURST;
            else note(BeamPdStatus.R_MODE, BeamPdStatus.S_REDSTONE);
        }
        powered = on;
    }

    private void sync() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    // ------------------------------------------------------------------ menu / capability / NBT

    @Override
    public @NotNull Component getDisplayName() { return Component.translatable("block.radaraddon.beam_pd"); }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, @NotNull Inventory inv, @NotNull Player player) {
        return new BeamPdMenu(id, inv, worldPosition, new BeamPdMenuData(this));
    }

    /** FE from any face. */
    @Override
    public @NotNull <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ENERGY) return energyCap.cast();
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        energyCap.invalidate();
    }

    @Override
    public void reviveCaps() {
        super.reviveCaps();
        energyCap = LazyOptional.of(() -> energy);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putFloat("Yaw", yaw);
        tag.putFloat("Pitch", pitch);
        tag.putInt(NBT_ENERGY, energy.getEnergyStored());
        tag.putByte(NBT_MODE, (byte) mode.code);
        tag.putBoolean(NBT_MOBS, mobs);
        salvo.save(tag);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("Yaw")) yaw = tag.getFloat("Yaw");
        pitch = tag.getFloat("Pitch");
        energy.set(tag.getInt(NBT_ENERGY));
        mode = tag.contains(NBT_MODE) ? SeaRamMode.fromCode(tag.getByte(NBT_MODE)) : SeaRamMode.AUTO;
        mobs = tag.getBoolean(NBT_MOBS);
        salvo.load(tag);
        // Client view (update tag only).
        if (tag.contains("cPhase")) {
            int p = tag.getInt("cPhase");
            if (p != phase) { phase = p; phaseAt = level != null ? level.getGameTime() : 0L; }
            beamTo = tag.contains("cTx") ? new Vec3(tag.getDouble("cTx"), tag.getDouble("cTy"), tag.getDouble("cTz")) : null;
            weather = tag.getDouble("cWx");
            clientKills = tag.getInt("cKills");
        }
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = super.getUpdateTag();
        tag.putFloat("Yaw", yaw);
        tag.putFloat("Pitch", pitch);
        tag.putByte(NBT_MODE, (byte) mode.code);
        tag.putInt("cPhase", phase);
        tag.putDouble("cWx", weather);
        tag.putInt("cKills", kills);
        if (phase == BeamPdTuning.P_LASING && level instanceof ServerLevel sl) {
            Entity t = resolve(sl);
            if (t != null || lastImpact != null) {
                Vec3 a = t != null ? aimPoint(t) : lastImpact;
                tag.putDouble("cTx", a.x);
                tag.putDouble("cTy", a.y);
                tag.putDouble("cTz", a.z);
            }
        }
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && level.isClientSide) BeamPdClientHook.track(this);
    }

    @Override
    public AABB getRenderBoundingBox() { return new AABB(worldPosition).inflate(3); }
}
