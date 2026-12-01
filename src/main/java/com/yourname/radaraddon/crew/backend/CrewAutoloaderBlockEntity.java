package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.crew.CrewAmmoRules;
import com.yourname.radaraddon.crew.CrewAmmoStore;
import com.yourname.radaraddon.crew.CrewContent;
import com.yourname.radaraddon.crew.CrewSeats;
import com.yourname.radaraddon.turret.TurretGroundPort;
import com.yourname.radaraddon.turret.TurretGunPort;
import com.yourname.radaraddon.turret.TurretLease;
import com.yourname.radaraddon.turret.TurretRingBlockEntity;
import com.yourname.radaraddon.turret.TurretTrunnionBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * CREW-L1 (PL-027): the carousel autoloader of a turret's gun. v4 (user 11-18: "车体层不行 因为炮塔结构的问题 必须加在上面 … 得加到
 * 组成炮塔结构的方块的上面一层"): it stands ON the turret structure as a turret_live block (TK-022) and turns with the turret -
 * everything is drawn in the turret's frame as built ({@link CrewAutoloaderGeom}): the carousel round the turret's column (the
 * trunnion's stand in the hollow centre), the hoist, chain rammer, stub catcher and chute from the gun's real geometry, the
 * roof hatch only where the turret has a roof over its rear (else the stub goes out of the open top). A self-check logs
 * whatever those parts would cut through: the turret's own cells and the gun's (as built; the gun also swept over its whole
 * elevation range against the carousel) and the hull's cells at turret yaw 0 / 90 / 180 / 270 and wherever it is turned to
 * (logged per 30 deg while traversing). After a shot the stub is shown going into the catcher, up the chute and out; the real
 * spent cartridge CBC hands back on the next load is put down where that throw lands. 16 slot units (user 11-18): projectile
 * cells 0..15 over charge cells 16..31, one item per cell; a big round (CBC's own shells) starts on an even unit and takes the
 * next one too ({@link CrewAutoloaderRules#placeShot}), so 8 big or 16 standard; one item handler on every side (hoppers /
 * the turret's own counting and cook-off clearing, TURRET 11-18: a live block's side=null ITEM_HANDLER counts with
 * TurretAmmo.units). It serves only the gun of ITS turret (the ring that carries it as a live block,
 * {@link com.yourname.radaraddon.turret.TurretFrames#ringAt}): it loads that trunnion's gun through the turret's ground port,
 * its elevation by the crew lease (TurretGunPort.hold / the trunnion's command(CREW)), while the crew holds the turret. The
 * load cycle is {@link CrewAutoloaderRules}; a CBC hull mount is not served (L1 scope). Top-level.
 */
public final class CrewAutoloaderBlockEntity extends BlockEntity {
    /** The carousel on each active turret (server; filled by the carousel's own tick, read by TurretGunBackend). */
    private static final Map<TurretRingBlockEntity, CrewAutoloaderBlockEntity> BY_RING = new WeakHashMap<>();
    /** LOADER-OPEN-1 (invariant 6): gun entity -> the open autoloader serving it, first come (server). */
    private static final Map<Object, CrewAutoloaderBlockEntity> BY_GUN = new WeakHashMap<>();

    final ItemStackHandler inv = new ItemStackHandler(2 * CrewAutoloaderRules.SLOTS) {
        @Override
        public int getSlotLimit(int slot) {
            return 1;
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return legal(slot, stack);
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
            sync();
        }
    };
    private final LazyOptional<IItemHandler> cap = LazyOptional.of(() -> inv);

    /** The cycle (server-authoritative; the client copy drives the parts). */
    int phase = CrewAutoloaderRules.IDLE, ticks, selectTicks = 1, under, cell = -1;
    boolean he;
    private boolean crewChoice;
    public boolean selectedHe() { return he; }
    private final com.yourname.radaraddon.crew.CrewAmmoLock ammoLock = new com.yourname.radaraddon.crew.CrewAmmoLock(); // persisted across aborts, stowing and reload; only firing releases it
    public boolean ammoLocked() { return ammoLock.locked(); }
    private void shotFired() {
        if (!ammoLock.locked()) return;
        ammoLock.fired();
        setChanged(); sync();
    }
    /** Called by the existing CBC projectile-shot bridge, including hand/TAOV firing of a CBC mount. */
    public static void onProjectileShot(Object gun) {
        if (gun == null) return;
        var openLoader = forGun(gun);
        if (openLoader != null) openLoader.shotFired();
        for (var entry : BY_RING.entrySet()) {
            var be = entry.getValue();
            var ring = entry.getKey();
            if (ring == null || be == null || be.isRemoved() || !be.ammoLocked()) continue;
            var trunnion = TurretGunPort.gun(ring);
            if (trunnion != null && trunnion.gun() == gun) be.shotFired();
        }
    }

    public boolean chooseHe(boolean value) {
        if (ammoLock.locked()) return false;
        boolean changed = value != he;
        if (!changed && crewChoice) return true;
        crewChoice = true;
        he = value;
        if (changed && busy() && !aborted) {
            aborted = true;
            if (phase == CrewAutoloaderRules.SELECT) carDeg = CrewAutoloaderRules.carouselAt(carFrom, carDelta, ticks, selectTicks);
            if (phase == CrewAutoloaderRules.ALIGN) headDeg = headAt(ticks);
            enter(CrewAutoloaderRules.raised(phase) ? CrewAutoloaderRules.LOWER_CASSETTE : CrewAutoloaderRules.RETURN);
        }
        setChanged(); sync();
        return true;
    }
    public static CrewAutoloaderBlockEntity forGun(Object gun) { return servesGun(gun) ? BY_GUN.get(gun) : null; }

    /** In a ram phase: the phase tick the breech took the round (-1: not yet); ram attempts this phase (one log line per series). */
    int ramAt = -1, tries;
    double angle = CrewAutoloaderRules.LOAD_ANGLE;
    /** The gun's facing on the turret as built (client: which way the rammer pushes); NORTH until known. */
    Direction gunFacing = Direction.NORTH;
    /** The trunnion relative to this block, as built (client: the rammer pushes into the breech one block above it); null until known. */
    @Nullable int[] gunOff;
    private int lastRefillLog = -1;
    /**
     * User 11-18 (rounds drawn with CBC's own models): the slot whose round is on the lift tray now (projectile from the lift
     * to its ram, the charge in its ram), -1 none; synced so the client draws that real stack on the tray, not in the ring.
     */
    int tray = -1;
    /**
     * User 11-18 ("炮弹推入炮后怎么还在弹药架上"): the units the cycle's cassette took when it was picked (a big round's cassette
     * keeps both after its projectile left) - nothing goes into them while that cassette is away ({@link CrewAutoloaderRules#away}),
     * the ring does not draw them and the hoist draws the cassette at that size. Synced.
     */
    int cellUnits = 1, trayUnits = 1;
    /** T-90 (user 11-18): the cycle had an abort (it ends through LOWER_CASSETTE / RETURN with the rounds left in the cassette). */
    boolean aborted;
    /** The round the chain is pushing into the breech now (taken out of its cassette) and the phase tick it was taken; synced. */
    ItemStack fly = ItemStack.EMPTY;
    /** The spent cartridge the breech pushed out and the game time it did (client: drawn dropping into the catcher); synced. */
    ItemStack eject = ItemStack.EMPTY;
    long ejectAt = Long.MIN_VALUE / 2;
    /** Client only: the carousel's drawn angle and where the running SELECT started from (no jump when a turn starts). */
    public float clientDeg = Float.NaN, clientFrom, clientTo = Float.NaN;
    /** This cycle only brings the charge (the projectile was already in): the elevator lifts straight to the charge tier; synced. */
    boolean chargeOnly;
    /** v3, synced: the game time the phase began (the client times every motion from it, no drift); the carousel's resting
     *  angle and, in SELECT, where it turns from and by how much (deg, signed: the shortest way). */
    long phaseAt;
    double carDeg, carFrom, carDelta;
    /** v3, synced: the gun's shots seen (a new one = a shot: the stub is ejected, T-90), the game time of the last shot, and
     *  of the real spent cartridge being put down where its throw lands (the client stops drawing the lying stub then). */
    long shotsSeen = -1, firedAt = Long.MIN_VALUE / 2, droppedAt = Long.MIN_VALUE / 2;
    /** v3, synced: the catcher's side (+1 the gunner's right as built, -1 left) - the side the self-check found clear. */
    int catchSide = 1;
    /** v3: the layout the clipping self-check last ran for (and its result, logged once per layout / 30 deg of turret yaw). */
    private String checkedKey = "";
    /** v4, synced: the turret has a roof over the stub's way out (a hatch is drawn there); else the stub leaves by the open top. */
    boolean roof;
    /** v4: loaded from a save in the middle of a cycle - the first tick ends it cleanly (rounds stay where they are). */
    private boolean resumed;
    /** v4: the game time of the last self-check look (every 10 ticks; it only runs when the layout or the 30 deg yaw changed). */
    private long lastCheck = Long.MIN_VALUE / 2;
    /** User 11-19: the gun's QF breech as last read ({@link CrewAutoloaderRules#BREECH_NONE}: not one - the closed-breech insert). */
    private int breech = CrewAutoloaderRules.BREECH_NONE;
    /** User 11-19: a shot was seen - the QF breech opens (and ejects the spent case) as soon as it can. */
    private boolean openPending;
    /** User 11-19: the spent case the breech ejected, put down where the stub's throw lands once it has landed (saved). */
    private ItemStack caseHeld = ItemStack.EMPTY;
    private long caseDropAt = Long.MIN_VALUE / 2;
    /** The stub's throw from the breech to where it lands (ticks): catch, lift, flight and a margin. */
    static final int CASE_DROP_TICKS = CrewAutoloaderGeom.EJ_CATCH + CrewAutoloaderGeom.EJ_LIFT + CrewAutoloaderGeom.EJ_FLY + 4;

    // ---- LOADER-OPEN-1 (PL-029): the open mode - the gun standing over the carousel, loaded at a fixed angle ----------
    /** {@link CrewAutoloaderRules#MODE_RING} / MODE_OPEN (saved, synced). */
    int mode = CrewAutoloaderRules.MODE_RING;
    /** The gun bound in open mode (server); null: none. */
    @Nullable private CrewLoadGun open;
    /** Where it stands (saved: shown in logs; the binding itself is found again by the column scan). */
    @Nullable private BlockPos openAt;
    /** Synced: the gun's yaw pivot and how far behind it its breech block is ({x, y, z, back}); null until bound. */
    @Nullable double[] openPivot;
    /** Synced: the head group's angle (the breech's side, deg, Minecraft yaw of "behind the gun") at rest, and ALIGN's turn. */
    double headDeg, headFrom, headDelta;
    int alignTicks = 1;
    /** The gun's yaw the head was aligned to (realign past REALIGN_DEG). */
    double alignedYaw;
    /**
     * r2 (card 3.3): the loading window is open (TAOV held / the elevation ours, saved); the owner now (read every 2 ticks);
     * the elevation before the window (handed back once when nobody controls the gun); the gun reached the loading angle this
     * window; ticks it was pushed off it since (ladder level 3 past FIGHT_TICKS); this cycle lost such a fight; the gun only
     * loads when already laid level and still (level 3, until it is unbound); the ladder level the window used; the tick the
     * elevation lease goes back (after the hand-back write).
     */
    boolean win;
    private int ownerNow = -1;
    double origPitch = Double.NaN;
    private boolean arrived, fought, handBackDue;
    private int fightCount, ladderUsed;
    boolean waitOnly;
    private long releaseAt = Long.MIN_VALUE;
    /** Review 2: the elevation going back to origPitch step by step after the window (nobody controls the gun). */
    private boolean restoring;
    /** The gun's elevation still-counter and last reading; the bore last tick (a shot = ready -> empty). */
    private int still;
    private double lastPitch = Double.NaN;
    private int lastBore = CrewAutoloaderRules.BORE_UNKNOWN;
    private long lastBind = Long.MIN_VALUE / 2;
    /** The hint last given (each once until it changes): 0 none. */
    private int hint;
    static final int H_BOUND = 1, H_TAKEN = 2, H_FAR = 3, H_BREECH = 4, H_WAIT = 5, H_LOADING = 6;
    private String openCheckKey = "";

    public CrewAutoloaderBlockEntity(BlockPos pos, BlockState state) {
        super(CrewContent.AUTOLOADER_BE, pos, state);
        if (state.hasProperty(CrewAutoloaderBlock.FACING)) gunFacing = state.getValue(CrewAutoloaderBlock.FACING);   // placed facing the gun's way
    }

    // ---- the gunner back end's view --------------------------------------------------------------------------------

    /** The carousel the active turret {@code ring} carries; null: none (or it left the turret). Server thread. */
    @Nullable
    public static CrewAutoloaderBlockEntity of(@Nullable TurretRingBlockEntity ring) {
        CrewAutoloaderBlockEntity be = ring == null ? null : BY_RING.get(ring);
        if (be == null) return null;
        if (be.isRemoved() || be.level == null || be.ring() != ring) {
            BY_RING.remove(ring);
            return null;
        }
        return be;
    }

    /** The gunner chose AP / HE (the next cycle turns to that kind). */
    public static void wantHe(@Nullable TurretRingBlockEntity ring, boolean he) {
        CrewAutoloaderBlockEntity be = of(ring);
        if (be != null) be.chooseHe(he);
    }

    public boolean busy() {
        return CrewAutoloaderRules.busy(phase);
    }

    /** User 11-19: the carousel has the gun's QF breech open (or moving) now - the gunner reads "loading", not "cannot load". */
    public boolean breechOpen() {
        return breech != CrewAutoloaderRules.BREECH_NONE && breech != CrewAutoloaderRules.BREECH_CLOSED;
    }

    /** The gun's elevation is the autoloader's now (the gunner's pitch suppressed). */
    public boolean holdsPitch() {
        return CrewAutoloaderRules.holdsPitch(phase);
    }

    public double loadAngle() {
        return angle;
    }

    // ---- server tick -----------------------------------------------------------------------------------------------

    public void tick() {
        if (level == null) return;
        if (level.isClientSide()) return;                                    // v3: the client times every motion from phaseAt
        if (!(level instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        TurretRingBlockEntity ring = ring();
        if (resumed) {                                                      // v4: a save taken mid-cycle - end it, nothing moved
            resumed = false;
            boolean wasWin = win;                                           // LOADER-OPEN-1 r2: the window's elevation goes back once re-bound
            if (phase != CrewAutoloaderRules.IDLE) end("loaded from a save in the middle of a cycle - it starts again", true);
            win = false;
            handBackDue = wasWin && Double.isFinite(origPitch);
        }
        if (ring == null) {
            if (mode == CrewAutoloaderRules.MODE_RING && phase != CrewAutoloaderRules.IDLE) end("the turret is not active", true);
            tickOpen(sl);                                                   // LOADER-OPEN-1: the gun over the carousel
            return;
        }
        if (mode == CrewAutoloaderRules.MODE_OPEN) {                        // on a turret now: its ring path
            if (phase != CrewAutoloaderRules.IDLE) end("it stands on an active turret now", true);
            unbind("it stands on an active turret now");
            mode = CrewAutoloaderRules.MODE_RING;
            setChanged();
            sync();
        }
        BY_RING.put(ring, this);
        long now = level.getGameTime();
        TurretTrunnionBlockEntity gun = TurretGunPort.gun(ring);
        Object ship = VsPhysics.shipAt(level, worldPosition);
        TurretGroundPort port = gun == null ? null : TurretGunPort.groundPort(sl, ship, ring, gun) instanceof TurretGroundPort tp ? tp : null;
        if (gun != null && gun.facing() != gunFacing && gun.facing().getAxis().isHorizontal()) {
            gunFacing = gun.facing();
            sync();
        }
        CrewQfBreech.Breech qb = CrewQfBreech.of(gun);                      // user 11-19: the CBC QF breech is driven, not rammed through
        fitFor = qb;                                                        // LOADER-COMPAT-1: pick only rounds this breech takes
        breech = CrewQfBreech.state(qb);
        if (qb != null) CrewQfBreech.speed(qb);
        if (!caseHeld.isEmpty() && now >= caseDropAt) {                     // the stub has landed: the real case lies there now
            ItemStack c = caseHeld;
            caseHeld = ItemStack.EMPTY;
            keep(c, ring, port);
            setChanged();
        }
        if (gun != null) {
            long sh = gun.shots();                                          // T-90: a shot -> the stub goes out through the hatch
            if (shotsSeen >= 0 && sh > shotsSeen) {
                shotFired();
                if (qb != null) {
                    openPending = true;                                     // the breech opens and throws the case (below)
                } else {
                    firedAt = now;
                    sync();
                }
            }
            shotsSeen = sh;
            BlockPos g = gun.getBlockPos();
            int[] off = {g.getX() - worldPosition.getX(), g.getY() - worldPosition.getY(), g.getZ() - worldPosition.getZ()};
            if (gunOff == null || !java.util.Arrays.equals(gunOff, off)) {
                gunOff = off;
                setChanged();
                sync();
            }
        }
        if (gun != null && now - lastCheck >= 10) {                         // v4: the layout / every 30 deg of traverse
            lastCheck = now;
            selfCheck(sl, ring, gun);
        }
        boolean ok = port != null && ring.active() && !ring.stowing() && ring.lease().holder(now) == TurretLease.CREW;
        // user 11-19: with a QF breech the bore is read open or closed (the port reads an open breech as unknown)
        int bore = qb != null ? CrewQfBreech.bore(qb) : port == null ? CrewAutoloaderRules.BORE_UNKNOWN : port.bore();
        if (qb != null && ok && (openPending || phase != CrewAutoloaderRules.IDLE && phase != CrewAutoloaderRules.LOWER_CASSETTE
                && phase != CrewAutoloaderRules.RETURN) && breech == CrewAutoloaderRules.BREECH_CLOSED) {
            openBreech(qb, now, openPending ? "after the shot" : "for the cycle");
        }
        if (phase == CrewAutoloaderRules.IDLE) {
            boolean chargeOnly = bore == CrewAutoloaderRules.BORE_SHOT;
            // T-90 cassettes: a full cycle takes a cassette holding the chosen kind AND its charge; a charge-only one any cassette with a charge
            int c = !ok ? -1 : CrewAutoloaderRules.nextCell(chargeOnly ? liftableCharges() : wanted(he ? CrewAmmoRules.HE : CrewAmmoRules.AP), under);
            boolean starting = ok && CrewAutoloaderRules.mayStart(true, bore, c >= 0 && !chargeOnly, c >= 0)
                    && CrewAutoloaderRules.ringMayStart(gun != null && servesGun(gun.gun()));   // invariant 6: an open carousel has it
            if (!starting) {                                                // user 11-18: the stores refill only an idle carousel
                refill(ring, now, false);
                return;
            }
            double[] pr = gun.pitchRange();
            angle = CrewAutoloaderRules.loadAngle(pr[0], pr[1]);
            cell = c;
            cellUnits = Math.max(1, unitsAt(cell));
            double to = CrewAutoloaderGeom.cassetteDeg(cell, cellUnits);
            carFrom = carDeg;
            carDelta = CrewAutoloaderGeom.shortest(carDeg, to);
            selectTicks = CrewAutoloaderRules.selectTicks(carDeg, to);
            aborted = false;
            this.chargeOnly = chargeOnly;
            if (qb != null && breech == CrewAutoloaderRules.BREECH_CLOSED) openBreech(qb, now, "for the cycle");
            enter(CrewAutoloaderRules.firstPhase(bore));
            CrewSeats.log("autoloader %s: cycle starts (%s, bore %d, cell %d, loading angle %.1f)", worldPosition.toShortString(),
                    bore == CrewAutoloaderRules.BORE_SHOT ? "charge only" : he ? "HE" : "AP", bore, cell, angle);
            return;
        }
        if (ok) TurretGunPort.hold(ring, TurretLease.CREW, now);
        if (ok && gun != null && CrewAutoloaderRules.holdsPitch(phase)) gun.command(TurretLease.CREW, angle, TurretTrunnionBlockEntity.RATE_MAX);
        boolean at = gun != null && CrewAutoloaderRules.atAngle(gun.pitch(), angle, gun.elevating());
        int ramAge = ramAt < 0 ? -1 : ticks - ramAt;
        int[] r = CrewAutoloaderRules.step(phase, ticks, selectTicks, ok, at, bore, ramAge, breech, -1, size() == CrewAutoloaderRules.LARGE);
        if (r[1] == CrewAutoloaderRules.A_ABORT) {
            String why = !ok ? "the turret is not the crew's / stowing" : "phase " + phase + " gave up (bore " + bore + ", " + tries + " ram tries"
                    + (qb == null ? "" : ", breech " + breechName(breech) + " after " + ticks + " ticks") + ")";
            if (qb != null && CrewQfBreech.close(qb)) CrewSeats.log("autoloader %s: breech closed (abort)", worldPosition.toShortString());
            if (r[0] == CrewAutoloaderRules.IDLE) {
                end(why, true);
                return;
            }
            CrewSeats.log("autoloader %s: cycle aborted - %s; the cassette goes back down, its rounds stay in it", worldPosition.toShortString(), why);
            aborted = true;
            under = cell >= 0 ? cell : under;
            if (phase == CrewAutoloaderRules.SELECT) carDeg = carFrom + carDelta;
            enter(r[0]);
            return;
        }
        if (r[0] != phase) {
            if (phase == CrewAutoloaderRules.SELECT) {
                under = cell;
                carDeg = carFrom + carDelta;
            }
            enter(r[0]);
        } else {
            ticks++;
        }
        if (r[1] == CrewAutoloaderRules.A_CLOSE_BREECH && qb != null) {     // user 11-19: the chain is back - the breech closes
            boolean c = CrewQfBreech.close(qb);
            CrewSeats.log("autoloader %s: breech %s at the end of the cycle (bore %d)", worldPosition.toShortString(), c ? "closing" : "could not close (" + breechName(breech) + ")", bore);
        }
        if (r[1] == CrewAutoloaderRules.A_RAM_SHOT || r[1] == CrewAutoloaderRules.A_RAM_CHARGE) {
            boolean charge = r[1] == CrewAutoloaderRules.A_RAM_CHARGE;
            if (qb != null ? ramOpen(qb, port, ring, charge ? chargeCell() : cell, charge) : ram(port, ring, charge ? chargeCell() : cell, charge)) {
                ramAt = ticks;
                ammoLock.ramStarted(); setChanged();
                sync();                                                     // the client's chain strokes from here
            }
        }
        else if (r[1] == CrewAutoloaderRules.A_DONE) end(aborted ? "aborted, cassette lowered (bore " + bore + ")" : "loaded (bore " + bore + ")", aborted);
    }

    // ---- LOADER-OPEN-1: open mode ----------------------------------------------------------------------------------------

    /** Invariant 5 / 6: an open autoloader serves this gun entity now (the crew's timed loading is off for it). Server. */
    public static boolean servesGun(@Nullable Object gun) {
        if (gun == null) return false;
        CrewAutoloaderBlockEntity be = BY_GUN.get(gun);
        return be != null && be.liveFor(gun);
    }

    private boolean liveFor(Object gun) {
        return !isRemoved() && level != null && mode == CrewAutoloaderRules.MODE_OPEN && open != null && open.identity() == gun;
    }

    /** Open mode, read by the bench / HUD. */
    public boolean openMode() {
        return mode == CrewAutoloaderRules.MODE_OPEN;
    }

    @Nullable
    public CrewLoadGun openGun() {
        return open;
    }

    /** The head's angle (behind the gun, Minecraft yaw) {@code t} ticks into the phase (ALIGN turns it, eased). */
    public double headAt(double t) {
        return phase == CrewAutoloaderRules.ALIGN ? CrewAutoloaderRules.carouselAt(headFrom, headDelta, t, alignTicks) : headDeg;
    }

    /** The gun's forward direction {fx, fz} the head is turned for, {@code t} ticks into the phase. */
    public double[] openFacing(double t) {
        double fwd = Math.toRadians(headAt(t) + 180);
        return new double[]{-Math.sin(fwd), Math.cos(fwd)};
    }

    /** The breech block's centre for a gun facing {fx, fz} at elevation {@code deg} (from the synced pivot); null unbound. */
    @Nullable
    public double[] openAnchor(double fx, double fz, double deg) {
        double[] p = openPivot;
        return p == null ? null : CrewAutoloaderGeom.add(new double[]{p[0], p[1], p[2]}, CrewAutoloaderGeom.bore(fx, fz, deg), -p[3]);
    }

    private void unbind(String why) {
        if (open == null) return;
        if (BY_GUN.get(open.identity()) == this) BY_GUN.remove(open.identity());
        closeWindow(open, "unbound");
        CrewLoadPitchTick.cancel(open);
        open.resume();
        open.releasePitch();
        CrewSeats.log("autoloader %s: unbound from the gun at %s - %s", worldPosition.toShortString(), open.at().toShortString(), why);
        open = null;
        win = false;
        restoring = false;
        waitOnly = false;
        ownerNow = -1;
        hint = 0;
    }

    private static boolean sameShip(@Nullable Object a, @Nullable Object b) {
        if (a == null || b == null) return a == b;
        return VsPhysics.shipId(a) == VsPhysics.shipId(b);
    }

    /**
     * Card 3.2: the CBC mount (or our trunnion) in the column 1-4 over the control cell, assembled, a QF breech, on the same
     * ground / ship, its breech in reach and no other live autoloader on it. Loaded block entities only. Null: none (a hint
     * for the first reason that stopped it, once per reason).
     */
    @Nullable
    private CrewLoadGun bind(ServerLevel sl) {
        Object here = VsPhysics.shipAt(level, worldPosition);
        for (int dy = 1; dy <= 8; dy++) {
            if (!CrewAutoloaderRules.inColumn(dy)) continue;
            BlockPos p = worldPosition.above(dy);
            if (!sl.isLoaded(p)) continue;
            CrewLoadGun g = CrewLoadGunMount.at(sl, p);
            if (g == null && sl.getBlockEntity(p) instanceof TurretTrunnionBlockEntity t) {
                if (of(com.yourname.radaraddon.turret.TurretFrames.ringAt(sl, p)) != null) continue;   // its turret's carousel serves it
                g = CrewLoadGunTrunnion.of(t);
            }
            if (g == null || !sameShip(here, VsPhysics.shipAt(level, p))) continue;
            if (g.breech() == null) {
                hint(H_BREECH, g);
                return null;
            }
            CrewAutoloaderBlockEntity other = BY_GUN.get(g.identity());
            if (!CrewAutoloaderRules.mayBind(other != null && other != this && other.liveFor(g.identity()), other == this)) {
                hint(H_TAKEN, g);
                return null;
            }
            double ang = CrewAutoloaderRules.loadAngle(g.pitchLo(), g.pitchHi());
            if (!reach(g, ang)) {
                hint(H_FAR, g);
                return null;
            }
            BY_GUN.put(g.identity(), this);
            open = g;
            mode = CrewAutoloaderRules.MODE_OPEN;
            openAt = g.at();
            openPivot = g.pivotBack();
            angle = ang;
            lastBore = g.bore();
            ownerNow = g.owner();
            if (Math.abs(CrewAutoloaderRules.wrap180(headDeg - CrewAutoloaderRules.headTarget(g.yawDeg()))) > 90) headDeg = CrewAutoloaderRules.headTarget(g.yawDeg());
            setChanged();
            sync();
            CrewSeats.log("autoloader %s: bound to the gun at %s (%s, %d above, owner %d, pivot %s back %.2f)", worldPosition.toShortString(),
                    g.at().toShortString(), g instanceof CrewLoadGunMount ? "CBC mount" : "trunnion", g.at().getY() - worldPosition.getY(), ownerNow,
                    java.util.Arrays.toString(java.util.Arrays.copyOf(openPivot, 3)), openPivot[3]);
            hint(H_BOUND, g);
            return g;
        }
        return null;
    }

    /** The breech within reach of the hoist (card 3.2) with the gun at {@code ang} and its yaw now. */
    private boolean reach(CrewLoadGun g, double ang) {
        double[] f = g.breechFace(ang);
        double[] ax = CrewAutoloaderRules.axisFromController(size());
        double h = Math.hypot(f[0] - (worldPosition.getX() + ax[0]), f[2] - (worldPosition.getZ() + ax[1]));
        return CrewAutoloaderRules.inReach(h, f[1] - (worldPosition.getY() + 1));
    }

    /** A hint to the players near the carousel, once per reason (again only after it changed). */
    private void hint(int code, @Nullable CrewLoadGun g) {
        if (code == hint || level == null) return;
        hint = code;
        String key = switch (code) {
            case H_BOUND -> "crew.radaraddon.autoloader_open_bound";
            case H_TAKEN -> "crew.radaraddon.autoloader_open_taken";
            case H_FAR -> "crew.radaraddon.autoloader_open_far";
            case H_BREECH -> "crew.radaraddon.autoloader_open_breech";
            case H_WAIT -> "crew.radaraddon.autoloader_open_wait";
            case H_LOADING -> "crew.radaraddon.autoloader_open_loading";
            default -> null;
        };
        if (key == null) return;
        CrewSeats.log("autoloader %s: hint %s (gun %s)", worldPosition.toShortString(), key, g == null ? "-" : g.at().toShortString());
        Object ship = VsPhysics.shipAt(level, worldPosition);
        Vec3 c = Vec3.atCenterOf(worldPosition);
        Vec3 w = ship == null ? c : VsPhysics.pointToWorld(ship, c, false);
        for (net.minecraft.world.entity.player.Player pl : level.players()) {
            if (pl.distanceToSqr(w) <= 16 * 16) pl.displayClientMessage(net.minecraft.network.chat.Component.translatable(key), true);
        }
    }

    /** Open mode, one server tick: bind / unbind, the shot, the cycle (the same machine, {@link CrewAutoloaderRules#step}). */
    private void tickOpen(ServerLevel sl) {
        long now = level.getGameTime();
        CrewLoadGun g = open;
        if (g != null && !g.alive()) {                                      // invariant 3: gone / another gun - the cassette goes down
            CrewSeats.log("autoloader %s: the gun at %s is gone or changed%s", worldPosition.toShortString(), g.at().toShortString(),
                    phase != CrewAutoloaderRules.IDLE ? " - the cycle stops, the cassette goes back down with its rounds" : "");
            unbind("the gun is gone or changed");
            g = null;
        }
        if (g == null && phase == CrewAutoloaderRules.IDLE) {
            if (now - lastBind < CrewAutoloaderRules.BIND_EVERY) return;
            lastBind = now;
            g = bind(sl);
            if (g == null) return;
        }
        CrewQfBreech.Breech qb = g == null ? null : g.breech();
        fitFor = qb;
        breech = CrewQfBreech.state(qb);
        if (qb != null) CrewQfBreech.speed(qb);
        if (!caseHeld.isEmpty() && now >= caseDropAt) {
            ItemStack c = caseHeld;
            caseHeld = ItemStack.EMPTY;
            keepOpen(c);
            setChanged();
        }
        int bore = qb == null ? CrewAutoloaderRules.BORE_UNKNOWN : CrewQfBreech.bore(qb);
        if (g != null) {                                                    // a shot: the gun's count, else ready -> empty
            long sh = g.shots();
            boolean shot = sh >= 0 ? shotsSeen >= 0 && sh > shotsSeen : lastBore == CrewAutoloaderRules.BORE_READY && bore == CrewAutoloaderRules.BORE_EMPTY;
            if (sh >= 0) shotsSeen = sh;
            if (shot) {
                if (sh >= 0) shotFired(); // a manual extraction is not a confirmed shot
                openPending = true;
                CrewSeats.log("autoloader %s: the gun at %s fired (bore %d -> %d)", worldPosition.toShortString(), g.at().toShortString(), lastBore, bore);
            }
        }
        lastBore = bore;
        double pitch = g == null ? Double.NaN : g.pitchDeg();
        still = CrewAutoloaderRules.still(still, pitch, lastPitch);
        lastPitch = pitch;
        if (g != null && (ownerNow < 0 || now % CrewAutoloaderRules.OWNER_EVERY == 0)) ownerNow = g.owner();
        if (g != null && releaseAt != Long.MIN_VALUE && now >= releaseAt) {   // the lease back after the hand-back write
            releaseAt = Long.MIN_VALUE;
            g.releasePitch();
        }
        if (phase == CrewAutoloaderRules.IDLE) {
            if (g == null) return;
            if (now % CrewAutoloaderRules.BIND_EVERY == 0 && ringServes(g)) {   // invariant 6: give way to a turret's own carousel
                unbind("a turret's own carousel serves this gun now");
                return;
            }
            if (handBackDue) {                                              // a save taken in the window: the old elevation back once
                handBackDue = false;
                restoring = CrewAutoloaderRules.handBack(ownerNow) && Double.isFinite(origPitch);
            }
            if (restoring) {                                                // review 2: back to the old elevation, 1.5 deg a tick
                double p0 = g.pitchDeg();
                if (!CrewAutoloaderRules.handBack(ownerNow) || !Double.isFinite(origPitch) || Math.abs(p0 - origPitch) < 1e-3) {
                    restoring = false;
                    releaseAt = now + 1;
                    CrewSeats.log("autoloader %s: elevation handed back at %.2f (old %.2f, owner %d)", worldPosition.toShortString(), p0, origPitch, ownerNow);
                } else {
                    CrewLoadPitchTick.queue(g, CrewAutoloaderRules.layStep(p0, origPitch));
                    return;
                }
            }
            openCheck(sl);
            boolean chargeOnly = bore == CrewAutoloaderRules.BORE_SHOT;
            boolean[] w = chargeOnly ? liftableCharges() : crewChoice ? wanted(he ? CrewAmmoRules.HE : CrewAmmoRules.AP) : wantedAny();
            double[] degs = new double[CrewAutoloaderRules.SLOTS];
            for (int u = 0; u < degs.length; u++) degs[u] = CrewAutoloaderGeom.cassetteDeg(u, Math.max(1, unitsAt(u)));
            int c = CrewAutoloaderRules.nearestCell(w, degs, carDeg);
            double ang = CrewAutoloaderRules.loadAngle(g.pitchLo(), g.pitchHi());
            boolean want = CrewAutoloaderRules.mayStart(true, bore, c >= 0 && !chargeOnly, c >= 0);
            if (!want) return;
            if (!CrewAutoloaderRules.mayBegin(waitOnly, pitch, ang, still)) {
                hint(H_WAIT, g);                                            // level 3: "the fire control holds the elevation - lay the gun level"
                return;
            }
            if (!reach(g, ang)) {
                hint(H_FAR, g);
                return;
            }
            angle = ang;
            if (!chargeOnly && !crewChoice) he = CrewAmmoStore.kind(inv.getStackInSlot(c)) == CrewAmmoRules.HE;
            cell = c;
            cellUnits = Math.max(1, unitsAt(cell));
            double to = CrewAutoloaderGeom.cassetteDeg(cell, cellUnits);
            carFrom = carDeg;
            carDelta = CrewAutoloaderGeom.shortest(carDeg, to);
            selectTicks = CrewAutoloaderRules.selectTicks(carDeg, to);
            aborted = false;
            fought = false;
            this.chargeOnly = chargeOnly;
            alignedYaw = g.yawDeg();
            if (qb != null && breech == CrewAutoloaderRules.BREECH_CLOSED) openBreech(qb, now, openPending ? "after the shot" : "for the cycle");
            enter(CrewAutoloaderRules.firstPhase(bore));
            hint(0, g);
            CrewSeats.log("autoloader %s: open cycle starts (%s, bore %d, cell %d, loading angle %.1f, owner %d%s, pitch %.2f)", worldPosition.toShortString(),
                    chargeOnly ? "charge only" : "nearest cassette", bore, cell, angle, ownerNow, waitOnly ? ", level 3: laid level by hand" : "", pitch);
            return;
        }
        // ---- a cycle runs; r2: in the window the elevation is ours, whoever controls the gun
        String why = null;
        if (g == null || qb == null) why = "the gun is gone or changed";
        if (why == null && ringServes(g)) why = "a turret's own carousel serves this gun now (invariant 6: this one gives way)";
        if (why == null && win) {                                           // ladder level 3: pushed off the loading angle too long
            fightCount = CrewAutoloaderRules.fight(fightCount, arrived, pitch, angle);
            if (Double.isFinite(pitch) && Math.abs(pitch - angle) <= CrewAutoloaderRules.ANGLE_TOL) arrived = true;
            if (CrewAutoloaderRules.fightLost(fightCount)) {
                why = "the elevation was pushed off the loading angle " + fightCount + " ticks (ladder " + ladderUsed + " -> 3: load only when laid level)";
                fought = true;
                waitOnly = true;
                hint(H_WAIT, g);
            }
        }
        int re = g == null ? CrewAutoloaderRules.R_NONE : CrewAutoloaderRules.realign(alignedYaw, g.yawDeg(), CrewAutoloaderRules.raised(phase));
        if (why == null && re == CrewAutoloaderRules.R_LOWER) why = String.format(java.util.Locale.ROOT, "the gun turned away (yaw %.1f -> %.1f)", alignedYaw, g.yawDeg());
        boolean ok = why == null;
        if (ok && re == CrewAutoloaderRules.R_ALIGN && (phase == CrewAutoloaderRules.TO_ANGLE || phase == CrewAutoloaderRules.ALIGN)) {
            if (phase == CrewAutoloaderRules.ALIGN) headDeg = headAt(ticks);
            closeWindow(g, "realign");
            startAlign(g);
            return;
        }
        boolean at = CrewAutoloaderRules.atAngle(pitch, angle, still == 0);
        if (qb != null && ok && phase != CrewAutoloaderRules.LOWER_CASSETTE && phase != CrewAutoloaderRules.RETURN && breech == CrewAutoloaderRules.BREECH_CLOSED) {
            openBreech(qb, now, "for the cycle");
        }
        int ramAge = ramAt < 0 ? -1 : ticks - ramAt;
        int[] r = CrewAutoloaderRules.step(phase, ticks, selectTicks, ok, at, bore, ramAge, breech, alignTicks, size() == CrewAutoloaderRules.LARGE);
        if (r[1] == CrewAutoloaderRules.A_ABORT) {
            String w = why != null ? why : "phase " + phase + " gave up (bore " + bore + ", breech " + breechName(breech) + " after " + ticks + " ticks)";
            if (qb != null && CrewQfBreech.close(qb)) CrewSeats.log("autoloader %s: breech closed (abort)", worldPosition.toShortString());
            if (phase == CrewAutoloaderRules.ALIGN) headDeg = headAt(ticks);
            if (phase == CrewAutoloaderRules.TO_ANGLE && why == null && g != null) {   // the elevation never got there: level 3 too
                waitOnly = true;
                hint(H_WAIT, g);
            }
            if (r[0] == CrewAutoloaderRules.IDLE) {
                end(w, true);
                return;
            }
            CrewSeats.log("autoloader %s: cycle aborted - %s; the cassette goes back down, its rounds stay in it", worldPosition.toShortString(), w);
            aborted = true;
            under = cell >= 0 ? cell : under;
            enter(r[0]);
            window(g, now);
            return;
        }
        if (r[0] != phase) {
            if (phase == CrewAutoloaderRules.SELECT) {
                under = cell;
                carDeg = carFrom + carDelta;
            }
            if (phase == CrewAutoloaderRules.ALIGN) headDeg = CrewAutoloaderRules.wrap180(headFrom + headDelta);
            if (r[0] == CrewAutoloaderRules.ALIGN) {
                startAlign(g);
                return;
            }
            enter(r[0]);
        } else {
            ticks++;
        }
        if (r[1] == CrewAutoloaderRules.A_CLOSE_BREECH && qb != null) {
            boolean c = CrewQfBreech.close(qb);
            CrewSeats.log("autoloader %s: breech %s at the end of the cycle (bore %d)", worldPosition.toShortString(), c ? "closing" : "could not close (" + breechName(breech) + ")", bore);
        }
        if ((r[1] == CrewAutoloaderRules.A_RAM_SHOT || r[1] == CrewAutoloaderRules.A_RAM_CHARGE) && qb != null) {
            boolean charge = r[1] == CrewAutoloaderRules.A_RAM_CHARGE;
            if (ramOpen(qb, null, null, charge ? chargeCell() : cell, charge)) {
                ramAt = ticks;
                ammoLock.ramStarted(); setChanged();
                sync();
            }
        } else if (r[1] == CrewAutoloaderRules.A_DONE) {
            end(aborted ? "aborted, cassette lowered (bore " + bore + ")" : "loaded (bore " + bore + ")", aborted);
            return;
        }
        window(g, now);
    }

    /**
     * r2: open / keep / close the loading window after this tick's step ({@link CrewAutoloaderRules#inWindow}; a lost fight
     * closes it at once). In it the elevation goes toward the loading angle, written at the end of the tick; outside, nothing.
     */
    private void window(@Nullable CrewLoadGun g, long now) {
        boolean in = g != null && !fought && CrewAutoloaderRules.inWindow(phase, aborted);
        int e = CrewAutoloaderRules.windowEdge(win, in);
        if (e > 0) {
            win = true;
            origPitch = g.pitchDeg();
            arrived = false;
            fightCount = 0;
            releaseAt = Long.MIN_VALUE;
            int held = g.pause();
            ladderUsed = CrewAutoloaderRules.ladder(held);
            setChanged();
            CrewSeats.log("autoloader %s: loading window opens (owner %d, pitch %.2f -> %.1f, ladder %d: %s)", worldPosition.toShortString(), ownerNow,
                    origPitch, angle, ladderUsed, held > 0 ? held + " TAOV controller(s) held" : held < 0 ? "TAOV hold failed - written last" : "nothing to pause - written last");
        } else if (e < 0) {
            closeWindow(g, "window over");
        }
        if (!win || g == null) return;
        g.renew(now);                                                       // the TAOV hold is a lease (review 2 #1)
        if (ownerNow == CrewAutoloaderRules.OWNER_TAOV || ownerNow == CrewAutoloaderRules.OWNER_PLAYER) {
            if (ladderUsed == 2 && g.pause() > 0) ladderUsed = 1;          // a controller linked since the window opened
        }
        if (ownerNow == CrewAutoloaderRules.OWNER_PLAYER && (now - phaseAt) % 20 == 0) {   // "loading" on the player's hotbar
            hint = 0;
            hint(H_LOADING, g);
        }
        double to = CrewAutoloaderRules.windowWrite(ladderUsed, ownerNow, g.pitchDeg(), angle);
        if (to == angle) arrived = true;                                    // written onto the loading angle: the fight watch is on
        CrewLoadPitchTick.queue(g, to);
    }

    /** r2: the window ends (every exit path): TAOV resumed, the old elevation written back once only when nobody controls the gun. */
    private void closeWindow(@Nullable CrewLoadGun g, String why) {
        if (!win) return;
        win = false;
        setChanged();
        if (g == null) return;
        CrewLoadPitchTick.cancel(g);
        g.resume();
        boolean back = CrewAutoloaderRules.handBack(ownerNow) && Double.isFinite(origPitch) && g.alive();
        restoring = back;                                                   // stepped back while idle (review 2), else let go now
        releaseAt = back || level == null ? Long.MIN_VALUE : level.getGameTime() + 1;
        CrewSeats.log("autoloader %s: loading window closes (%s; owner %d, %s; elevation writes so far %d)", worldPosition.toShortString(), why, ownerNow,
                back ? String.format(java.util.Locale.ROOT, "elevation back to %.2f step by step", origPitch) : "left to the owner", g.writes());
    }

    /** r2 (invariant 5 + 3.3): this gun is in an open autoloader's loading window now (the crew's own laying pauses). */
    public static boolean windowOn(@Nullable Object gun) {
        if (gun == null) return false;
        CrewAutoloaderBlockEntity be = BY_GUN.get(gun);
        return be != null && be.liveFor(gun) && be.win;
    }

    /** Invariant 6 (review 2 #2): our trunnion gun is now also served by its turret's own (ring) carousel. */
    private boolean ringServes(@Nullable CrewLoadGun g) {
        if (!(g instanceof CrewLoadGunTrunnion t) || level == null) return false;
        return CrewAutoloaderRules.openYields(of(com.yourname.radaraddon.turret.TurretFrames.ringAt(level, t.at())) != null);
    }

    /** ALIGN: the head turns from where it is to straight behind the gun's yaw now. */
    private void startAlign(CrewLoadGun g) {
        alignedYaw = g.yawDeg();
        double target = CrewAutoloaderRules.headTarget(alignedYaw);
        headFrom = headDeg;
        headDelta = CrewAutoloaderRules.headDelta(headFrom, target);
        alignTicks = CrewAutoloaderRules.alignTicks(headFrom, target);
        enter(CrewAutoloaderRules.ALIGN);
        CrewSeats.log("autoloader %s: head turns %.1f -> %.1f deg (%d ticks; gun yaw %.1f)", worldPosition.toShortString(), headFrom, target, alignTicks, alignedYaw);
    }

    /** Cassettes holding a projectile (AP or HE) together with its charge: the open mode has no crew choosing the kind. */
    private boolean[] wantedAny() {
        boolean[] a = wanted(CrewAmmoRules.AP), h = wanted(CrewAmmoRules.HE);
        for (int i = 0; i < a.length; i++) a[i] |= h[i];
        return a;
    }

    /** The spent case the breech pushed out, put down where the stub's throw lands (ship -> world); else on the carousel. */
    private void keepOpen(ItemStack back) {
        if (level == null || back.isEmpty()) return;
        double[] a = anchor();
        double[] f = openFacing(0);
        double y = landY(null, 1f);
        double[] l = a == null ? new double[]{worldPosition.getX() + 0.5, y, worldPosition.getZ() + 0.5}
                : CrewAutoloaderGeom.landing(a, f[0], f[1], catchSide, y + CrewAutoloaderGeom.STUB_HALF, false);
        Vec3 yard = new Vec3(l[0], y, l[2]);
        Object ship = VsPhysics.shipAt(level, worldPosition);
        Vec3 w = ship == null ? yard : VsPhysics.pointToWorld(ship, yard, false);
        net.minecraft.world.entity.item.ItemEntity it = new net.minecraft.world.entity.item.ItemEntity(level, w.x, w.y + 0.1, w.z, back);
        it.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(it);
        droppedAt = level.getGameTime();
        sync();
    }

    /** Card 3.4: the clipping self-check in open mode - logs only (parts against solid blocks around), once per binding / 30 deg of yaw. */
    private void openCheck(ServerLevel sl) {
        double[] a = anchor();
        if (a == null || open == null) return;
        double[] f = openFacing(0);
        String key = open.at() + "|" + Math.round(angle) + "|" + size() + "|" + Math.floorMod((int) Math.round(headDeg / 30), 12);
        if (key.equals(openCheckKey)) return;
        openCheckKey = key;
        java.util.Map<String, java.util.List<double[]>> parts = CrewAutoloaderCheck.parts(axis(), floorY(), a, f[0], f[1], angle, size(), catchSide);
        parts.remove("roof hatch");
        int bad = 0;
        for (var e : parts.entrySet()) {
            java.util.Set<BlockPos> hit = new java.util.TreeSet<>();
            for (double[] q : e.getValue()) {
                BlockPos c = BlockPos.containing(q[0], q[1], q[2]);
                if (!sl.isLoaded(c)) continue;
                BlockState st = sl.getBlockState(c);
                if (st.isAir() || st.getBlock() instanceof CrewAutoloaderBlock || st.getCollisionShape(sl, c).isEmpty()) continue;
                hit.add(c);
            }
            if (!hit.isEmpty()) {
                bad++;
                CrewSeats.log("autoloader %s: CLIP %s cuts blocks %s (open mode)", worldPosition.toShortString(), e.getKey(),
                        hit.stream().limit(6).map(BlockPos::toShortString).toList());
            }
        }
        CrewSeats.log("autoloader %s: open clip check (head %.0f deg, angle %.1f) %s", worldPosition.toShortString(), headDeg, angle, bad == 0 ? "CLEAR" : bad + " finding(s)");
    }

    @Override
    public void setRemoved() {
        if (level != null && !level.isClientSide() && open != null) {     // invariant 3: broken / unloaded - nothing left held
            CrewQfBreech.Breech qb = open.alive() ? open.breech() : null;
            if (qb != null && phase != CrewAutoloaderRules.IDLE && CrewQfBreech.close(qb)) CrewSeats.log("autoloader %s: breech closed (removed)", worldPosition.toShortString());
            unbind("the carousel was removed / unloaded" + (phase != CrewAutoloaderRules.IDLE ? " mid-cycle (rounds stay in the cassettes)" : ""));
        }
        super.setRemoved();
    }

    private void enter(int p) {
        phase = p;
        phaseAt = level == null ? 0 : level.getGameTime();
        // T-90 (user 11-18): the selected cassette is on the elevator from LIFT_CASSETTE until it is back down
        tray = CrewAutoloaderRules.raised(p) || p == CrewAutoloaderRules.LOWER_CASSETTE ? cell : -1;
        trayUnits = tray >= 0 ? cellUnits : 1;
        if (p != CrewAutoloaderRules.RAM_PROJECTILE && p != CrewAutoloaderRules.RAM_CHARGE) fly = ItemStack.EMPTY;
        ticks = 0;
        ramAt = -1;
        tries = 0;
        setChanged();
        sync();
    }

    private void end(String why, boolean abort) {
        CrewSeats.log("autoloader %s: cycle %s - %s", worldPosition.toShortString(), abort ? "aborted" : "done", why);
        if (phase == CrewAutoloaderRules.SELECT) carDeg = carFrom + carDelta;
        if (phase == CrewAutoloaderRules.ALIGN) headDeg = headAt(ticks);
        if (mode == CrewAutoloaderRules.MODE_OPEN) closeWindow(open, "cycle " + (abort ? "aborted" : "done"));   // r2: every exit path
        phase = CrewAutoloaderRules.IDLE;
        phaseAt = level == null ? 0 : level.getGameTime();
        ticks = 0;
        ramAt = -1;
        tries = 0;
        cell = -1;
        tray = -1;
        trayUnits = 1;
        aborted = false;
        fly = ItemStack.EMPTY;
        setChanged();
        sync();
    }

    /**
     * One round through the breech out of {@code slot}: it leaves the carousel iff the breech took it - decided by the bore
     * moving on ({@link CrewAutoloaderRules#taken}), not by the stack handed back (demo run 11-18: after a shot CBC hands back
     * the spent cartridge it pushed out while accepting the new round; reading that as "refused" kept the HE shell in its cell
     * as well as in the bore). A spent cartridge handed back stays aboard ({@link #keep}).
     */
    private boolean ram(@Nullable TurretGroundPort port, TurretRingBlockEntity ring, int slot, boolean charge) {
        if (port == null || slot < 0) return false;
        ItemStack s = inv.getStackInSlot(slot);
        if (s.isEmpty()) return false;
        int before = port.bore();
        ItemStack item = s.copy();
        ItemStack back = port.insertItem(item, false);
        int after = port.bore();
        boolean taken = CrewAutoloaderRules.taken(before, after, charge);
        boolean other = back != null && back != item && !back.isEmpty();
        if (CrewAutoloaderRules.keepBack(taken, other, other && back.getItem() == s.getItem())) keep(back, ring, port);
        tries++;
        if (!taken) {
            if (tries == 1) CrewSeats.log("autoloader %s: the breech refused %s from cell %d (bore %d) - trying again every %d ticks, up to %d",
                    worldPosition.toShortString(), s.getItem(), slot, after, CrewAutoloaderRules.RAM_RETRY, CrewAutoloaderRules.RAM_WAIT);
            return false;
        }
        fly = s.copy();                                                     // the chain carries it the rest of the way (drawn)
        inv.setStackInSlot(slot, ItemStack.EMPTY);
        CrewSeats.log("autoloader %s: rammed %s from cell %d (bore %d -> %d)%s%s", worldPosition.toShortString(), s.getItem(), slot, before, after,
                tries > 1 ? " after " + tries + " tries" : "", other ? ", kept the " + back.getItem() + " it pushed out" : "");
        return true;
    }

    /**
     * User 11-19: one round into the open QF breech (CBC's hand-loading, {@link CrewQfBreech#load}) - no loading cooldown, so the
     * charge goes in right after the projectile. Taken = the bore moved on, as {@link #ram}.
     */
    private boolean ramOpen(CrewQfBreech.Breech qb, @Nullable TurretGroundPort port, TurretRingBlockEntity ring, int slot, boolean charge) {
        if (slot < 0) return false;
        ItemStack s = inv.getStackInSlot(slot);
        if (s.isEmpty()) return false;
        int before = CrewQfBreech.bore(qb);
        // review (LOADER-OPEN-1 C): a projectile only into an empty bore, a charge only onto a projectile - a charge pushed into
        // an empty chamber reads UNKNOWN (not "taken") and would stay both in the gun and in its cell
        if (!CrewAutoloaderRules.mayRam(before, charge)) return false;
        boolean in = CrewQfBreech.load(qb, s.copy());
        int after = CrewQfBreech.bore(qb);
        tries++;
        if (!in || !CrewAutoloaderRules.taken(before, after, charge)) {
            if (tries == 1) CrewSeats.log("autoloader %s: the open breech refused %s from cell %d (bore %d -> %d, breech %s)", worldPosition.toShortString(),
                    s.getItem(), slot, before, after, breechName(breech));
            return false;
        }
        fly = s.copy();
        inv.setStackInSlot(slot, ItemStack.EMPTY);
        CrewSeats.log("autoloader %s: rammed %s from cell %d into the open breech (bore %d -> %d) at phase tick %d (waited %d ticks for the breech)",
                worldPosition.toShortString(), s.getItem(), slot, before, after, ticks, ticks);
        return true;
    }

    /** User 11-19: open the QF breech (CBC's toggle) and take out a spent case - the stub's throw starts now, the real case lies down where it lands. */
    private void openBreech(CrewQfBreech.Breech qb, long now, String why) {
        if (!CrewQfBreech.open(qb)) return;
        openPending = false;
        ItemStack spent = CrewQfBreech.ejectSpent(qb);
        if (!spent.isEmpty()) {
            firedAt = now;                                                  // the client throws the stub from here
            caseHeld = spent;
            caseDropAt = now + CASE_DROP_TICKS;
        }
        breech = CrewQfBreech.state(qb);
        setChanged();
        sync();
        CrewSeats.log("autoloader %s: breech opening %s%s (CBC opening time %d ticks, x%d)", worldPosition.toShortString(), why,
                spent.isEmpty() ? "" : ", spent case " + spent.getItem() + " ejected", rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech
                        .QuickfiringBreechBlockEntity.getOpeningTime(), CrewAutoloaderRules.breechSpeed(rbasamoyai.createbigcannons.cannons.big_cannons.breeches
                        .quickfiring_breech.QuickfiringBreechBlockEntity.getOpeningTime()));
    }

    static String breechName(int b) {
        return switch (b) {
            case CrewAutoloaderRules.BREECH_CLOSED -> "closed";
            case CrewAutoloaderRules.BREECH_MOVING -> "moving";
            case CrewAutoloaderRules.BREECH_OPEN -> "open";
            default -> "none";
        };
    }

    /** The QF breech state as last read (bench / HUD). */
    public int breechState() {
        return breech;
    }

    /**
     * A stack the breech pushed out (CBC hands the spent cartridge back when the next round goes in). v3 (T-90): the stub was
     * shown thrown out through the roof hatch right after the shot ({@link CrewAutoloaderGeom#stub}); the real item is put
     * down where that throw lands, behind the turret on the hull (not into the stores). No world point: into the turret's
     * stores, else dropped at the trunnion.
     */
    private void keep(ItemStack back, TurretRingBlockEntity ring, @Nullable TurretGroundPort port) {
        Vec3 land = landingWorld(ring);
        if (land != null && level != null) {
            net.minecraft.world.entity.item.ItemEntity it = new net.minecraft.world.entity.item.ItemEntity(level, land.x, land.y + 0.1, land.z, back);
            it.setDeltaMovement(Vec3.ZERO);
            level.addFreshEntity(it);
            droppedAt = level.getGameTime();
            sync();
            return;
        }
        ItemStack left = back;
        for (IItemHandler h : TurretGunPort.stores(ring)) {
            if (h == inv) continue;
            for (int i = 0; i < h.getSlots() && !left.isEmpty(); i++) left = h.insertItem(i, left, false);
            if (left.isEmpty()) return;
        }
        double[] t = port == null ? null : port.trunnionWorld();
        if (t == null || level == null) {
            CrewSeats.log("autoloader %s: no room for %s and no world point to drop it - lost", worldPosition.toShortString(), left);
            return;
        }
        level.addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(level, t[0], t[1], t[2], left));
    }

    // ---- v3: the turret's frame ------------------------------------------------------------------------------------

    /**
     * v4: the active turret that carries this carousel as a live block ({@link com.yourname.radaraddon.turret.TurretFrames#ringAt},
     * both sides); null: none / not active (the carousel stays idle, drawn at rest).
     */
    @Nullable
    public TurretRingBlockEntity ring() {
        return level == null ? null : com.yourname.radaraddon.turret.TurretFrames.ringAt(level, worldPosition);
    }

    /** The gun's anchor centre (the cell above the trunnion) in this block's coordinates as built; null until known. */
    @Nullable
    public double[] anchor() {
        if (mode == CrewAutoloaderRules.MODE_OPEN) {
            double[] f = openFacing(0);
            return openPivot == null ? null : openAnchor(f[0], f[1], angle);
        }
        int[] g = gunOff;
        return g == null ? null : new double[]{worldPosition.getX() + g[0] + 0.5, worldPosition.getY() + g[1] + 1.5, worldPosition.getZ() + g[2] + 0.5};
    }

    /**
     * v4: the carousel's axis (x, z) as built - the turret column's centre when the trunnion stands in the hollow (the 3 x 3:
     * its centre cell), else the hollow's middle ({@link CrewAutoloaderRules#axisOn}).
     */
    public double[] axis() {
        int[] g = mode == CrewAutoloaderRules.MODE_OPEN ? null : gunOff;
        double[] a = g == null ? CrewAutoloaderRules.axisFromController(size())
                : CrewAutoloaderRules.axisOn(size(), g[0] + CrewAutoloaderRules.CTRL_DX, g[2] + CrewAutoloaderRules.CTRL_DZ, true);
        return new double[]{worldPosition.getX() + a[0], worldPosition.getZ() + a[1]};
    }

    /** The hollow's first cell C (every part offset is from it). */
    public BlockPos hollowStart() {
        return worldPosition.offset(-CrewAutoloaderRules.CTRL_DX, 0, -CrewAutoloaderRules.CTRL_DZ);
    }

    /** The ring cells this carousel occupies (built). */
    public java.util.Set<BlockPos> ownCells() {
        java.util.Set<BlockPos> out = new java.util.HashSet<>();
        BlockPos c = hollowStart();
        for (int p = 0; p < CrewAutoloaderRules.parts(size()); p++) {
            if (CrewAutoloaderRules.hollowPart(size(), p)) continue;
            int[] o = CrewAutoloaderRules.partOffset(size(), p);
            out.add(c.offset(o[0], 0, o[1]));
        }
        return out;
    }

    public boolean roof() {
        return roof;
    }

    /** The top of the fixed base plate (the turntable's spokes and rim stand on it). */
    public double baseTopY() {
        return worldPosition.getY() + 1 / 16.0;
    }

    /** Where the cassettes stand: the turntable's top (the base plate + its 1.5 px spokes). */
    public double floorY() {
        return worldPosition.getY() + 2.5 / 16.0;
    }

    /**
     * Where a thrown stub comes to rest: the top of the first solid block under the throw's landing point at the turret's
     * yaw now (frame sheets 11-18: with nothing built at the ring's top it hung in the air there). Searched from the hatch's
     * height down to the layer under this carousel; nothing found: that layer's floor. Without a ring / gun: the ring's top.
     */
    public double landY(@Nullable TurretRingBlockEntity ring, float pt) {
        double y = worldPosition.getY() + 2.0;
        double[] a = anchor();
        boolean openMode = mode == CrewAutoloaderRules.MODE_OPEN;
        if ((ring == null && !openMode) || a == null || level == null) return y;
        double[] of = openFacing(0);
        double fx = openMode ? of[0] : gunFacing.getStepX(), fz = openMode ? of[1] : gunFacing.getStepZ();
        // the throw's top: its launch + the rise (up^2 / 2g)
        int top = net.minecraft.util.Mth.floor(CrewAutoloaderGeom.launch(a, fx, fz, catchSide, roof)[1]
                + CrewAutoloaderGeom.THROW_UP * CrewAutoloaderGeom.THROW_UP / (2 * CrewAutoloaderGeom.G));
        for (int i = 0; i < 2; i++) {                                       // the throw's reach depends on the drop: settle it
            double[] l = CrewAutoloaderGeom.landing(a, fx, fz, catchSide, y + CrewAutoloaderGeom.STUB_HALF, roof);
            Vec3 p = ring == null ? new Vec3(l[0], l[1], l[2]) : turned(ring, l, pt);
            y = surfaceUnder(p.x, p.z, top);
        }
        return y;
    }

    private double surfaceUnder(double x, double z, int top) {
        int bottom = worldPosition.getY() - 8;                               // v4: the hull deck lies below the turret
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int by = top; by >= bottom; by--) {
            m.set(net.minecraft.util.Mth.floor(x), by, net.minecraft.util.Mth.floor(z));
            var shape = level.getBlockState(m).getCollisionShape(level, m);
            if (!shape.isEmpty()) return by + shape.max(Direction.Axis.Y);
        }
        return bottom;
    }

    /** A point of the turret's frame as built -> this block's coordinates now (turned by the turret about its axis). */
    public static Vec3 turned(TurretRingBlockEntity ring, double[] built, float pt) {
        Vec3 c = ring.pivotCentre();
        double[] v = com.yourname.radaraddon.crane.rig.CraneRigMath.rotate(TurretRingBlockEntity.rotation(ring.yaw(pt)), built[0] - c.x, built[1] - c.y, built[2] - c.z);
        return new Vec3(c.x + v[0], c.y + v[1], c.z + v[2]);
    }

    /** The stub's landing point in the world (ship -> world); null without a gun / ship. */
    @Nullable
    private Vec3 landingWorld(TurretRingBlockEntity ring) {
        double[] a = anchor();
        if (a == null || level == null) return null;
        double[] f = {gunFacing.getStepX(), gunFacing.getStepZ()};
        double y = landY(ring, 1f);
        double[] l = CrewAutoloaderGeom.landing(a, f[0], f[1], catchSide, y + CrewAutoloaderGeom.STUB_HALF, roof);
        Vec3 yard = turned(ring, new double[]{l[0], y, l[2]}, 1f);
        Object ship = VsPhysics.shipAt(level, worldPosition);
        return ship == null ? yard : VsPhysics.pointToWorld(ship, yard, false);
    }

    /** v4: the turret yaws the self-check always looks at (the hull under a turning turret), besides the yaw it is at. */
    static final double[] CHECK_YAWS = {0, 90, 180, 270};

    /**
     * The clipping self-check (user 11-18 "穿模很多"; v4 "every phase at turret yaw 0/90/180/270 AND while traversing"): the
     * hoist's rails, the cassette along its whole lift and at both rams, the chain at full reach, the rammer housing, the
     * catcher / chute / hatch and the carousel all round - sampled every 1/8 block - against (a) the turret's own cells (its
     * part's blocks and its live blocks, this carousel's own ring cells excepted) and (b) the gun's cells, both in the turret's
     * frame as built (they turn together: one look), (c) the gun swept over its whole elevation range against the carousel,
     * and (d) the hull's blocks under the turret turned to 0 / 90 / 180 / 270 deg and to where it is now. Logs every part that
     * cuts something (cells), once per layout and 30 deg of yaw ("clip check ... CLEAR" when nothing); picks the catcher's
     * clear side; notes whether the turret has a roof over the stub's way out (the hatch is drawn only then). Server.
     */
    void selfCheck(ServerLevel sl, TurretRingBlockEntity ring, @Nullable TurretTrunnionBlockEntity gun) {
        double[] a = anchor();
        if (a == null || gun == null) return;
        double fx = gunFacing.getStepX(), fz = gunFacing.getStepZ();
        double yawNow = ring.yaw(1f);
        String key = java.util.Arrays.toString(gunOff) + gunFacing + "|" + Math.round(angle) + "|" + size() + "|" + Math.floorMod((int) Math.round(yawNow / 30), 12);
        if (key.equals(checkedKey)) return;
        boolean first = !checkedKey.startsWith(java.util.Arrays.toString(gunOff) + gunFacing + "|" + Math.round(angle) + "|" + size() + "|");
        checkedKey = key;
        java.util.Set<BlockPos> turretCells = turretCells(ring), gunCells = gunCells(gun);
        turretCells.removeAll(ownCells());
        boolean hasRoof = roofOver(turretCells, a, fx, fz);
        if (hasRoof != roof) {
            roof = hasRoof;
            setChanged();
            sync();
        }
        java.util.Map<String, java.util.List<double[]>> parts = CrewAutoloaderCheck.parts(axis(), floorY(), a, fx, fz, angle, size(), catchSide);
        if (!roof) parts.remove("roof hatch");
        int best = catchSide;
        for (int sd : new int[]{catchSide, -catchSide}) {                  // the catcher on the side that is clear
            java.util.Map<String, java.util.List<double[]>> c = CrewAutoloaderCheck.stubParts(a, fx, fz, sd);
            if (!roof) c.remove("roof hatch");
            boolean clear = true;
            for (java.util.List<double[]> pts : c.values()) for (double[] q : pts) if (built(turretCells, gunCells, q) != null || hull(sl, ring, q, yawNow) != null) clear = false;
            if (clear) { best = sd; break; }
        }
        if (best != catchSide) {
            catchSide = best;
            setChanged();
            sync();
            parts = CrewAutoloaderCheck.parts(axis(), floorY(), a, fx, fz, angle, size(), catchSide);
            if (!roof) parts.remove("roof hatch");
        }
        int bad = 0;
        if (first) {                                                        // (a) (b) (c): yaw does not change them - once per layout
            for (var e : parts.entrySet()) {
                java.util.Map<String, java.util.Set<BlockPos>> by = new java.util.TreeMap<>();
                for (double[] q : e.getValue()) {
                    String h = built(turretCells, gunCells, q);
                    if (h != null) by.computeIfAbsent(h, k -> new java.util.TreeSet<>()).add(BlockPos.containing(q[0], q[1], q[2]));
                }
                bad += logCells(e.getKey(), by, "built frame");
            }
            double[] pr = gun.pitchRange();
            // the parts that stay put while the gunner lays the gun (user 11-19: the hoist / rammer / catcher too, not only the
            // carousel) against the gun swept over its whole elevation range
            for (String still : new String[]{"carousel (all round)", "hoist rails", "rammer housing", "stub catcher", "catcher stay"}) {
                java.util.List<double[]> pts = parts.get(still);
                java.util.Map<String, java.util.Set<BlockPos>> sweep = new java.util.TreeMap<>();
                if (pts != null && Double.isFinite(pr[0]) && Double.isFinite(pr[1])) {
                    for (double pitch = pr[0]; pitch <= pr[1] + 1e-6; pitch += 2.5) {
                        for (double[] q : pts) {
                            double[] g = CrewAutoloaderGeom.unpitch(q, a, fx, fz, pitch);
                            BlockPos c = BlockPos.containing(g[0], g[1], g[2]);
                            if (gunCells.contains(c)) sweep.computeIfAbsent(String.format(java.util.Locale.ROOT, "gun at %.1f deg", pitch), k -> new java.util.TreeSet<>()).add(c);
                        }
                    }
                }
                bad += logCells(still + " vs the gun's elevation range", sweep, "gun frame");
            }
            // user 11-19: nothing over the breech's top, nothing in the gunner's line of sight
            java.util.List<String> over = CrewAutoloaderCheck.overBreech(parts, a), sight = CrewAutoloaderCheck.sightBlockers(parts, a, fx, fz);
            bad += over.size() + sight.size();
            CrewSeats.log("autoloader %s: height check (nothing over the breech's top + %.1f) %s; sight-line check %s", worldPosition.toShortString(),
                    CrewAutoloaderCheck.OVER_BREECH, over.isEmpty() ? "CLEAR" : "over: " + over, sight.isEmpty() ? "CLEAR" : "blocked by " + sight);
            CrewSeats.log("autoloader %s: clip check (built frame + gun sweep %.0f..%.0f deg) %s (%d parts, catcher side %d, roof %s)", worldPosition.toShortString(),
                    pr[0], pr[1], bad == 0 ? "CLEAR" : bad + " finding(s)", parts.size(), catchSide, roof ? "yes: hatch" : "no: open top");
        }
        java.util.List<Double> yaws = new java.util.ArrayList<>();
        if (first) for (double y : CHECK_YAWS) yaws.add(y);
        yaws.add(yawNow);
        for (double yaw : yaws) {                                           // (d) the hull under the turned turret
            int hb = 0;
            for (var e : parts.entrySet()) {
                java.util.Map<String, java.util.Set<BlockPos>> by = new java.util.TreeMap<>();
                for (double[] q : e.getValue()) {
                    String h = hull(sl, ring, q, yaw);
                    if (h != null) by.computeIfAbsent(h, k -> new java.util.TreeSet<>()).add(BlockPos.containing(turnedAt(ring, q, yaw)));
                }
                hb += logCells(e.getKey(), by, String.format(java.util.Locale.ROOT, "hull at yaw %.0f", yaw));
            }
            CrewSeats.log("autoloader %s: clip check hull at yaw %.0f %s", worldPosition.toShortString(), yaw, hb == 0 ? "CLEAR" : hb + " finding(s)");
        }
    }

    private int logCells(String part, java.util.Map<String, java.util.Set<BlockPos>> by, String frame) {
        int bad = 0;
        for (var b : by.entrySet()) {
            bad++;
            java.util.List<BlockPos> cells = new java.util.ArrayList<>(b.getValue());
            CrewSeats.log("autoloader %s: CLIP %s cuts %s cells %s%s (%s)", worldPosition.toShortString(), part, b.getKey(),
                    cells.subList(0, Math.min(6, cells.size())).stream().map(BlockPos::toShortString).toList(), cells.size() > 6 ? " +" + (cells.size() - 6) : "", frame);
        }
        return bad;
    }

    /** What a point (turret frame as built) cuts there: "gun" / "turret"; null: clear. */
    @Nullable
    private static String built(java.util.Set<BlockPos> turretCells, java.util.Set<BlockPos> gunCells, double[] q) {
        BlockPos c = BlockPos.containing(q[0], q[1], q[2]);
        if (gunCells.contains(c)) return "gun";
        if (turretCells.contains(c)) return "turret";
        return null;
    }

    /** What a point (turret frame as built) cuts in the hull with the turret turned to {@code yaw}: "hull" / "hull(ring)"; null: clear. */
    @Nullable
    private String hull(ServerLevel sl, TurretRingBlockEntity ring, double[] q, double yaw) {
        BlockPos now = BlockPos.containing(turnedAt(ring, q, yaw));       // the hull does not turn
        if (now.equals(ring.getBlockPos())) return "hull(ring)";
        if (ring.isLive(now)) return null;                                  // a live block's own cell: the turret's, drawn turned
        BlockState st = sl.getBlockState(now);
        if (st.getBlock() instanceof CrewAutoloaderBlock) return null;
        if (!st.isAir() && !st.getCollisionShape(sl, now).isEmpty()) return "hull";
        return null;
    }

    /** A turret block over the stub's way out (above the catcher, up to two blocks over the hatch's height): a roof there. */
    private boolean roofOver(java.util.Set<BlockPos> turretCells, double[] a, double fx, double fz) {
        for (int sd : new int[]{-1, 1}) {
            double[] h = CrewAutoloaderGeom.hatch(a, fx, fz, sd);
            int x = net.minecraft.util.Mth.floor(h[0]), z = net.minecraft.util.Mth.floor(h[2]), y0 = net.minecraft.util.Mth.floor(h[1]);
            for (int y = y0; y <= y0 + 2; y++) if (turretCells.contains(new BlockPos(x, y, z))) return true;
        }
        return false;
    }

    /** A point of the turret's frame as built -> where the turret turned to {@code yawDeg} carries it (same coordinates). */
    public static Vec3 turnedAt(TurretRingBlockEntity ring, double[] built, double yawDeg) {
        Vec3 c = ring.pivotCentre();
        double[] v = com.yourname.radaraddon.crane.rig.CraneRigMath.rotate(TurretRingBlockEntity.rotation(yawDeg), built[0] - c.x, built[1] - c.y, built[2] - c.z);
        return new Vec3(c.x + v[0], c.y + v[1], c.z + v[2]);
    }

    /** The turret's cells as built: its part's blocks (keyed from the pivot cell) and its live blocks (this carousel's own included). */
    static java.util.Set<BlockPos> turretCells(TurretRingBlockEntity ring) {
        java.util.Set<BlockPos> out = new java.util.HashSet<>(ring.liveCells());
        BlockPos pivotCell = BlockPos.containing(ring.pivotCentre());
        var part = ring.part();
        var c = part == null ? null : part.getContraption();
        if (c != null) for (var e : c.getBlocks().entrySet()) if (!e.getValue().state().isAir()) out.add(pivotCell.offset(e.getKey()));
        return out;
    }

    /** The gun's cells as built (its contraption's blocks from its anchor cell). */
    static java.util.Set<BlockPos> gunCells(TurretTrunnionBlockEntity gun) {
        java.util.Set<BlockPos> out = new java.util.HashSet<>();
        var g = gun.gun();
        var c = g == null ? null : g.getContraption();
        if (c == null) {
            out.add(gun.gunCell());
            return out;
        }
        for (var e : c.getBlocks().entrySet()) if (!e.getValue().state().isAir()) out.add(gun.gunCell().offset(e.getKey()));
        return out;
    }

    // ---- slot units (user 11-18: real-size rounds, 16 units, big = 2) ----------------------------------------------

    private static final Map<net.minecraft.world.item.Item, Boolean> BIG = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * A big round: a block item whose block shape's cross-section is at least {@link CrewAutoloaderRules#BIG_MIN_PX} px (the same
     * answer on both sides: the block's default-state shape); anything else is standard. Cached per item.
     */
    public static boolean bigItem(ItemStack s) {
        if (s.isEmpty() || !(s.getItem() instanceof net.minecraft.world.item.BlockItem bi)) return false;
        return BIG.computeIfAbsent(s.getItem(), it -> {
            net.minecraft.world.phys.shapes.VoxelShape sh;
            try {
                sh = bi.getBlock().defaultBlockState().getShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            } catch (RuntimeException e) {                                  // a shape that needs a real level: standard, said once
                CrewSeats.log("autoloader: no shape for %s (%s) - counted as a standard round", it, e);
                return false;
            }
            if (sh.isEmpty()) return false;
            net.minecraft.world.phys.AABB b = sh.bounds();
            return CrewAutoloaderRules.big(CrewAutoloaderRules.crossPx(b.getXsize(), b.getYsize(), b.getZsize()));
        });
    }

    /** Projectile sizes per start unit (0 / 1 / 2) and the charge cells filled. */
    int[] sizes() {
        int[] z = new int[CrewAutoloaderRules.SLOTS];
        for (int u = 0; u < z.length; u++) {
            ItemStack p = inv.getStackInSlot(u);
            z[u] = p.isEmpty() ? 0 : CrewAutoloaderRules.units(bigItem(p));
        }
        return z;
    }

    /** Charges a charge-only cycle may lift: not one lying under the second unit of a big round (that cassette is the round's). */
    private boolean[] liftableCharges() {
        boolean[] c = charges();
        int[] z = sizes();
        for (int u = 1; u < c.length; u++) if (z[u - 1] >= CrewAutoloaderRules.BIG_UNITS) c[u] = false;
        return c;
    }

    boolean[] charges() {
        boolean[] c = new boolean[CrewAutoloaderRules.SLOTS];
        for (int u = 0; u < c.length; u++) c[u] = !inv.getStackInSlot(CrewAutoloaderRules.SLOTS + u).isEmpty();
        return c;
    }

    /** May this one item go into {@code slot} now (hoppers ask cell by cell; placement rules of {@link CrewAutoloaderRules}). */
    boolean legal(int slot, ItemStack stack) {
        int k = CrewAmmoStore.kind(stack);
        int n = CrewAutoloaderRules.SLOTS;
        if (slot < 0 || slot >= 2 * n || !inv.getStackInSlot(slot).isEmpty()) return false;
        boolean[] away = CrewAutoloaderRules.away(tray, trayUnits);           // hoppers: not into the cassette on the hoist
        int unit = slot < n ? slot : slot - n;
        if (away[unit] || slot < n && bigItem(stack) && unit + 1 < n && away[unit + 1]) return false;
        int[] z = sizes();
        boolean[] c = charges();
        boolean[] o = CrewAutoloaderRules.occupied(z, c);
        if (slot < n) {
            if (k != CrewAmmoRules.AP && k != CrewAmmoRules.HE) return false;
            if (!CrewAutoloaderRules.accepts(size(), bigItem(stack))) return false;   // LOADER-OPEN-1 3.5: one kind per carousel
            boolean free = !o[slot] || (z[slot] == 0 && c[slot] && !(slot > 0 && z[slot - 1] >= CrewAutoloaderRules.BIG_UNITS));
            if (!bigItem(stack)) return free;
            return free && slot % 2 == 0 && slot + 1 < n && z[slot + 1] == 0;   // a lone charge under the second unit stays
        }
        int u = slot - n;
        return k == CrewAmmoRules.CARTRIDGE && (z[u] > 0 || !o[u]);
    }

    /** Units in use (0..16), for the status line. */
    public int usedUnits() {
        return CrewAutoloaderRules.usedUnits(sizes(), charges());
    }

    /** The units the round starting at unit {@code u} takes: 0 none, 1, 2 (client: where to draw it). */
    public int unitsAt(int u) {
        ItemStack p = inv.getStackInSlot(u);
        return p.isEmpty() ? 0 : CrewAutoloaderRules.units(bigItem(p));
    }

    /** Cassettes (by start unit) holding {@code kind} together with its charge (T-90: the cycle rams both from one cassette). */
    private boolean[] wanted(int kind) {
        boolean[] w = new boolean[CrewAutoloaderRules.SLOTS];
        for (int i = 0; i < w.length; i++) {
            ItemStack p = inv.getStackInSlot(i);
            w[i] = CrewAmmoStore.kind(p) == kind && filled(CrewAutoloaderRules.SLOTS + i)
                    && (fitFor == null || CrewQfBreech.fits(fitFor, net.minecraft.world.level.block.Block.byItem(p.getItem())));
        }
        return w;
    }

    /** LOADER-COMPAT-1: the breech being served this tick (CBC or dual-cannon QF); rounds of the other gun kind wait in the carousel. */
    @Nullable
    private CrewQfBreech.Breech fitFor;

    /** The charge the chain rams: the lifted cassette's own (upper tier); -1 none (the ram waits, then the cycle aborts). */
    private int chargeCell() {
        return cell >= 0 && cell < CrewAutoloaderRules.SLOTS && filled(CrewAutoloaderRules.SLOTS + cell) ? CrewAutoloaderRules.SLOTS + cell : -1;
    }

    /** Slow refill from the turret's other stores (never from itself, by handler identity). */
    private void refill(TurretRingBlockEntity ring, long now, boolean starting) {
        int free = 0;
        for (int i = 0; i < inv.getSlots(); i++) if (inv.getStackInSlot(i).isEmpty()) free++;
        if (!CrewAutoloaderRules.mayRefill(phase, starting, now, free)) return;
        for (IItemHandler h : TurretGunPort.stores(ring)) {
            if (h == inv) continue;
            for (int i = 0; i < h.getSlots(); i++) {
                ItemStack s = h.getStackInSlot(i);
                if (s.isEmpty() || CrewAmmoStore.kind(s) == CrewAmmoRules.NONE) continue;
                ItemStack one = s.copyWithCount(1);
                int to = freeCellFor(one);
                if (to < 0) continue;
                ItemStack got = h.extractItem(i, 1, false);
                if (got.isEmpty()) continue;
                inv.setStackInSlot(to, got);
                if (free != lastRefillLog) {
                    lastRefillLog = free;
                    CrewSeats.log("autoloader %s: refilled %s into cell %d (%d free before)", worldPosition.toShortString(), got.getItem(), to, free);
                }
                return;
            }
        }
    }

    /** The cell this item goes to by the unit rules ({@link CrewAutoloaderRules#placeShot} / placeCharge); -1 none / not a round. */
    int freeCellFor(ItemStack one) {
        return freeCellFor(one, true);
    }

    /** {@code split}: card 3.5's one kind per carousel (false only for re-laying an old save's contents: nothing lost). */
    int freeCellFor(ItemStack one, boolean split) {
        int k = CrewAmmoStore.kind(one);
        if (split && (k == CrewAmmoRules.AP || k == CrewAmmoRules.HE) && !CrewAutoloaderRules.accepts(size(), bigItem(one))) return -1;
        boolean[] away = CrewAutoloaderRules.away(tray, trayUnits);           // never into the cassette on the hoist
        if (k == CrewAmmoRules.AP || k == CrewAmmoRules.HE) return CrewAutoloaderRules.placeShot(sizes(), charges(), bigItem(one), away);
        if (k == CrewAmmoRules.CARTRIDGE) {
            int u = CrewAutoloaderRules.placeCharge(sizes(), charges(), away);
            return u < 0 ? -1 : CrewAutoloaderRules.SLOTS + u;
        }
        return -1;
    }

    /** LOADER-OPEN-1 3.5: the hint key when {@code held} is a round of the other kind (this carousel does not take it); null otherwise. */
    @Nullable
    public String wrongKind(ItemStack held) {
        int k = CrewAmmoStore.kind(held);
        if (k != CrewAmmoRules.AP && k != CrewAmmoRules.HE || CrewAutoloaderRules.accepts(size(), bigItem(held))) return null;
        return size() >= CrewAutoloaderRules.LARGE ? "crew.radaraddon.autoloader_only_big" : "crew.radaraddon.autoloader_only_std";
    }

    /** By hand (right click): one round into a free cell; true if taken. */
    public boolean insertByHand(ItemStack held) {
        if (held.isEmpty()) return false;
        int to = freeCellFor(held.copyWithCount(1));
        if (to < 0) return false;
        inv.setStackInSlot(to, held.copyWithCount(1));
        return true;
    }

    // ---- client view -----------------------------------------------------------------------------------------------

    public int phase() {
        return phase;
    }

    public int phaseTicks() {
        return ticks;
    }

    public int selectTicks() {
        return selectTicks;
    }

    public int cellUnder() {
        return under;
    }

    public int targetCell() {
        return cell;
    }

    public Direction gunFacing() {
        return gunFacing;
    }

    /** The trunnion relative to this block as built; null until the server has seen the gun. */
    @Nullable
    public int[] gunOffset() {
        return gunOff;
    }

    /** 3 (crew_autoloader) or 4 (crew_autoloader_large). */
    public int size() {
        return CrewAutoloaderBlock.sizeOf(getBlockState());
    }

    /** The ring (drawn up to 4.5 across), the hoist up to the gun and the hatch above it, the thrown stub, the turret turning it: all in view. */
    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        int up = gunOff == null ? 6 : Math.max(4, gunOff[1] + 4);
        return new net.minecraft.world.phys.AABB(worldPosition).inflate(8, 0, 8).expandTowards(0, up, 0).expandTowards(0, -8, 0);
    }

    // ---- v3 client view ----------------------------------------------------------------------------------------------

    public long phaseAt() {
        return phaseAt;
    }

    /** The carousel's angle (deg) at {@code t} ticks into the current phase (SELECT turns it the shortest way, eased). */
    public double carousel(double t) {
        return phase == CrewAutoloaderRules.SELECT ? CrewAutoloaderRules.carouselAt(carFrom, carDelta, t, selectTicks) : carDeg;
    }

    public long firedAt() {
        return firedAt;
    }

    public long droppedAt() {
        return droppedAt;
    }

    public int catchSide() {
        return catchSide;
    }

    public boolean filled(int slot) {
        return !inv.getStackInSlot(slot).isEmpty();
    }

    /** The stack in a slot (client: the renderer draws it with its own model; user 11-18). Do not modify. */
    public ItemStack stack(int slot) {
        return inv.getStackInSlot(slot);
    }

    /** The cassette (start unit) on the elevator now, -1 none ({@link #tray}). */
    public int trayCell() {
        return tray;
    }

    /** The units of the cassette on the elevator (1 or 2; kept after its projectile left) - the hoist draws it at this size. */
    public int trayUnits() {
        return trayUnits;
    }

    /** The round the chain is pushing into the breech (empty: none). Do not modify. */
    public ItemStack flying() {
        return fly;
    }

    /** The phase tick the breech took the round (-1: still refusing), for the chain's stroke. */
    public int ramTakenAt() {
        return ramAt;
    }

    public boolean chargeOnly() {
        return chargeOnly;
    }

    public ItemStack ejected() {
        return eject;
    }

    public long ejectedAt() {
        return ejectAt;
    }

    private void sync() {
        if (level != null && !level.isClientSide()) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    // ---- save / sync / capability (new keys only: Al*) --------------------------------------------------------------

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("AlInv", inv.serializeNBT());
        tag.putInt("AlPhase", phase);
        tag.putBoolean("AlAmmoLocked", ammoLock.locked());
        tag.putInt("AlTicks", ticks);
        tag.putInt("AlSel", selectTicks);
        tag.putInt("AlUnder", under);
        tag.putInt("AlCell", cell);
        tag.putBoolean("AlHe", he);
        tag.putBoolean("AlCrewChoice", crewChoice);
        tag.putDouble("AlAngle", angle);
        tag.putInt("AlFacing", gunFacing.get3DDataValue());
        if (gunOff != null) tag.putIntArray("AlGunOff", gunOff);
        tag.putInt("AlTray", tray);
        tag.putInt("AlTrayUnits", trayUnits);
        tag.putInt("AlCellUnits", cellUnits);
        tag.putBoolean("AlAbort", aborted);
        tag.putBoolean("AlCOnly", chargeOnly);
        tag.putInt("AlRamAt", ramAt);
        if (!fly.isEmpty()) tag.put("AlFly", fly.save(new CompoundTag()));
        if (!eject.isEmpty()) {
            tag.put("AlEject", eject.save(new CompoundTag()));
            tag.putLong("AlEjectAt", ejectAt);
        }
        tag.putLong("AlPhaseAt", phaseAt);
        tag.putDouble("AlCarDeg", carDeg);
        tag.putDouble("AlCarFrom", carFrom);
        tag.putDouble("AlCarDelta", carDelta);
        tag.putLong("AlFiredAt", firedAt);
        tag.putLong("AlDroppedAt", droppedAt);
        tag.putInt("AlCatchSide", catchSide);
        tag.putBoolean("AlRoof", roof);
        if (!caseHeld.isEmpty()) {                                          // user 11-19: an ejected case not yet put down (additive key)
            tag.put("AlCase", caseHeld.save(new CompoundTag()));
            tag.putLong("AlCaseAt", caseDropAt);
        }
        tag.putBoolean("AlOpenPending", openPending);
        // LOADER-OPEN-1 (additive keys)
        tag.putInt("AlMode", mode);
        if (openAt != null) tag.putLong("AlOpenAt", openAt.asLong());
        if (openPivot != null) tag.put("AlOpenPivot", doubles(openPivot));
        tag.putDouble("AlHeadDeg", headDeg);
        tag.putDouble("AlHeadFrom", headFrom);
        tag.putDouble("AlHeadDelta", headDelta);
        tag.putInt("AlAlignTicks", alignTicks);
        tag.putDouble("AlAlignedYaw", alignedYaw);
        tag.putBoolean("AlWin", win);
        tag.putBoolean("AlWaitOnly", waitOnly);
        tag.putDouble("AlOrigPitch", origPitch);
    }

    private static net.minecraft.nbt.ListTag doubles(double[] d) {
        net.minecraft.nbt.ListTag l = new net.minecraft.nbt.ListTag();
        for (double v : d) l.add(net.minecraft.nbt.DoubleTag.valueOf(v));
        return l;
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("AlInv")) {
            inv.deserializeNBT(tag.getCompound("AlInv"));
            if (inv.getSlots() != 2 * CrewAutoloaderRules.SLOTS) relayout();   // a save from the 22-cell version (never shipped)
        }
        phase = tag.getInt("AlPhase");
        ammoLock.restore(tag.contains("AlAmmoLocked") ? tag.getBoolean("AlAmmoLocked") : tag.contains("AlRamAt") && tag.getInt("AlRamAt") >= 0 && (phase == CrewAutoloaderRules.RAM_PROJECTILE || phase == CrewAutoloaderRules.RAM_CHARGE));
        ticks = tag.getInt("AlTicks");
        selectTicks = Math.max(1, tag.getInt("AlSel"));
        under = Math.floorMod(tag.getInt("AlUnder"), CrewAutoloaderRules.SLOTS);
        cell = tag.contains("AlCell") ? tag.getInt("AlCell") : -1;
        he = tag.getBoolean("AlHe");
        crewChoice = tag.getBoolean("AlCrewChoice");
        angle = tag.contains("AlAngle") ? tag.getDouble("AlAngle") : CrewAutoloaderRules.LOAD_ANGLE;
        Direction d = Direction.from3DDataValue(tag.getInt("AlFacing"));
        gunFacing = d.getAxis().isHorizontal() ? d : Direction.NORTH;
        int[] off = tag.getIntArray("AlGunOff");
        gunOff = off.length == 3 ? off : null;
        tray = tag.contains("AlTray") ? tag.getInt("AlTray") : -1;
        cellUnits = tag.contains("AlCellUnits") ? Math.max(1, tag.getInt("AlCellUnits")) : (cell >= 0 ? Math.max(1, unitsAt(cell)) : 1);
        trayUnits = tag.contains("AlTrayUnits") ? Math.max(1, tag.getInt("AlTrayUnits")) : (tray >= 0 ? cellUnits : 1);
        aborted = tag.getBoolean("AlAbort");
        chargeOnly = tag.getBoolean("AlCOnly");
        ramAt = tag.contains("AlRamAt") ? tag.getInt("AlRamAt") : -1;
        fly = tag.contains("AlFly") ? ItemStack.of(tag.getCompound("AlFly")) : ItemStack.EMPTY;
        eject = tag.contains("AlEject") ? ItemStack.of(tag.getCompound("AlEject")) : ItemStack.EMPTY;
        ejectAt = tag.contains("AlEjectAt") ? tag.getLong("AlEjectAt") : Long.MIN_VALUE / 2;
        phaseAt = tag.getLong("AlPhaseAt");
        carDeg = tag.getDouble("AlCarDeg");
        carFrom = tag.getDouble("AlCarFrom");
        carDelta = tag.getDouble("AlCarDelta");
        firedAt = tag.contains("AlFiredAt") ? tag.getLong("AlFiredAt") : Long.MIN_VALUE / 2;
        droppedAt = tag.contains("AlDroppedAt") ? tag.getLong("AlDroppedAt") : Long.MIN_VALUE / 2;
        caseHeld = tag.contains("AlCase") ? ItemStack.of(tag.getCompound("AlCase")) : ItemStack.EMPTY;
        caseDropAt = tag.contains("AlCaseAt") ? tag.getLong("AlCaseAt") : Long.MIN_VALUE / 2;
        openPending = tag.getBoolean("AlOpenPending");
        catchSide = tag.getInt("AlCatchSide") < 0 ? -1 : 1;
        roof = tag.getBoolean("AlRoof");
        mode = tag.getInt("AlMode") == CrewAutoloaderRules.MODE_OPEN ? CrewAutoloaderRules.MODE_OPEN : CrewAutoloaderRules.MODE_RING;
        openAt = tag.contains("AlOpenAt") ? BlockPos.of(tag.getLong("AlOpenAt")) : null;
        net.minecraft.nbt.ListTag pv = tag.getList("AlOpenPivot", net.minecraft.nbt.Tag.TAG_DOUBLE);
        openPivot = pv.size() == 4 ? new double[]{pv.getDouble(0), pv.getDouble(1), pv.getDouble(2), pv.getDouble(3)} : null;
        headDeg = tag.getDouble("AlHeadDeg");
        headFrom = tag.getDouble("AlHeadFrom");
        headDelta = tag.getDouble("AlHeadDelta");
        alignTicks = Math.max(1, tag.getInt("AlAlignTicks"));
        alignedYaw = tag.getDouble("AlAlignedYaw");
        win = tag.getBoolean("AlWin");
        waitOnly = tag.getBoolean("AlWaitOnly");
        origPitch = tag.contains("AlOrigPitch") ? tag.getDouble("AlOrigPitch") : Double.NaN;
        if (phase != CrewAutoloaderRules.IDLE && (level == null || !level.isClientSide())) resumed = true;   // the server's own load
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public @NotNull <T> LazyOptional<T> getCapability(@NotNull Capability<T> c, @Nullable Direction side) {
        return c == ForgeCapabilities.ITEM_HANDLER ? cap.cast() : super.getCapability(c, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        cap.invalidate();
    }

    /** Old 22-cell contents into the 16-unit layout; what no longer fits is logged (only test saves had 22 cells). */
    private void relayout() {
        java.util.List<ItemStack> all = new java.util.ArrayList<>();
        for (int i = 0; i < inv.getSlots(); i++) if (!inv.getStackInSlot(i).isEmpty()) all.add(inv.getStackInSlot(i).copy());
        inv.setSize(2 * CrewAutoloaderRules.SLOTS);
        all.sort(java.util.Comparator.comparingInt(x -> CrewAmmoStore.kind(x) == CrewAmmoRules.CARTRIDGE ? 1 : 0));
        for (ItemStack x : all) {
            int to = freeCellFor(x, false);
            if (to >= 0) inv.setStackInSlot(to, x);
            else CrewSeats.log("autoloader %s: %s no longer fits the 16-unit ring (old save)", worldPosition.toShortString(), x);
        }
    }

    /** The block broken: every round dropped where the block is. */
    public void dropAll() {
        if (level == null) return;
        for (int i = 0; i < inv.getSlots(); i++) {
            ItemStack s = inv.getStackInSlot(i);
            if (!s.isEmpty()) net.minecraft.world.Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, s.copy());
            inv.setStackInSlot(i, ItemStack.EMPTY);
        }
    }
}
