package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.crew.CrewAmmoRules;
import com.yourname.radaraddon.crew.CrewAmmoStore;
import com.yourname.radaraddon.crew.CrewContent;
import com.yourname.radaraddon.crew.CrewSeats;
import com.yourname.radaraddon.turret.TurretFrames;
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
 * CREW-L1 (PL-027): the carousel autoloader under a turret's gun. 16 slot units (user 11-18): projectile cells 0..15 over
 * charge cells 16..31, one item per cell; a big round (CBC's own shells) starts on an even unit and takes the next one too
 * ({@link CrewAutoloaderRules#placeShot}), so 8 big or 16 standard; one item handler on every side (hoppers / the turret's own counting and cook-off clearing,
 * TURRET 11-18: a live block's side=null ITEM_HANDLER counts with TurretAmmo.units). Works only as a live block of an active
 * turret (turret_live): it loads that turret's trunnion gun through the turret's ground port, its elevation by the crew lease
 * (TurretGunPort.hold / the trunnion's command(CREW)), while the crew holds the turret. The load cycle is
 * {@link CrewAutoloaderRules}; a CBC hull mount is not served (L1 scope). Top-level.
 */
public final class CrewAutoloaderBlockEntity extends BlockEntity {
    /** The carousel each active turret carries (server; filled by the carousel's own tick, read by TurretGunBackend). */
    private static final Map<TurretRingBlockEntity, CrewAutoloaderBlockEntity> BY_RING = new WeakHashMap<>();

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
    public int clientPhaseSeen = -1;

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
        if (be.isRemoved() || be.level == null || TurretFrames.ringAt(be.level, be.worldPosition) != ring) {
            BY_RING.remove(ring);
            return null;
        }
        return be;
    }

    /** The gunner chose AP / HE (the next cycle turns to that kind). */
    public static void wantHe(@Nullable TurretRingBlockEntity ring, boolean he) {
        CrewAutoloaderBlockEntity be = of(ring);
        if (be != null && be.he != he) {
            be.he = he;
            be.setChanged();
        }
    }

    public boolean busy() {
        return CrewAutoloaderRules.busy(phase);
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
        if (level.isClientSide()) {
            if (phase != CrewAutoloaderRules.IDLE) ticks++;                 // the parts' progress between syncs
            return;
        }
        if (!(level instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        TurretRingBlockEntity ring = TurretFrames.ringAt(level, worldPosition);
        if (ring == null) {
            if (phase != CrewAutoloaderRules.IDLE) end("the turret is not active", true);
            return;
        }
        BY_RING.put(ring, this);
        long now = level.getGameTime();
        refill(ring, now);
        TurretTrunnionBlockEntity gun = TurretGunPort.gun(ring);
        Object ship = VsPhysics.shipAt(level, worldPosition);
        TurretGroundPort port = gun == null ? null : TurretGunPort.groundPort(sl, ship, ring, gun) instanceof TurretGroundPort tp ? tp : null;
        if (gun != null && gun.facing() != gunFacing && gun.facing().getAxis().isHorizontal()) {
            gunFacing = gun.facing();
            sync();
        }
        if (gun != null) {
            BlockPos g = gun.getBlockPos();
            int[] off = {g.getX() - worldPosition.getX(), g.getY() - worldPosition.getY(), g.getZ() - worldPosition.getZ()};
            if (gunOff == null || !java.util.Arrays.equals(gunOff, off)) {
                gunOff = off;
                setChanged();
                sync();
            }
        }
        boolean ok = port != null && ring.active() && !ring.stowing() && ring.lease().holder(now) == TurretLease.CREW;
        int bore = port == null ? CrewAutoloaderRules.BORE_UNKNOWN : port.bore();
        if (phase == CrewAutoloaderRules.IDLE) {
            if (!ok) return;
            boolean chargeOnly = bore == CrewAutoloaderRules.BORE_SHOT;
            // T-90 cassettes: a full cycle takes a cassette holding the chosen kind AND its charge; a charge-only one any cassette with a charge
            int c = CrewAutoloaderRules.nextCell(chargeOnly ? charges() : wanted(he ? CrewAmmoRules.HE : CrewAmmoRules.AP), under);
            if (!CrewAutoloaderRules.mayStart(true, bore, c >= 0 && !chargeOnly, c >= 0)) return;
            double[] pr = gun.pitchRange();
            angle = CrewAutoloaderRules.loadAngle(pr[0], pr[1]);
            cell = c;
            selectTicks = CrewAutoloaderRules.selectTicks(under, cell);
            aborted = false;
            this.chargeOnly = chargeOnly;
            enter(CrewAutoloaderRules.firstPhase(bore));
            CrewSeats.log("autoloader %s: cycle starts (%s, bore %d, cell %d, loading angle %.1f)", worldPosition.toShortString(),
                    bore == CrewAutoloaderRules.BORE_SHOT ? "charge only" : he ? "HE" : "AP", bore, cell, angle);
            return;
        }
        if (ok) TurretGunPort.hold(ring, TurretLease.CREW, now);
        if (ok && gun != null && CrewAutoloaderRules.holdsPitch(phase)) gun.command(TurretLease.CREW, angle, TurretTrunnionBlockEntity.RATE_MAX);
        boolean at = gun != null && CrewAutoloaderRules.atAngle(gun.pitch(), angle, gun.elevating());
        int ramAge = ramAt < 0 ? -1 : ticks - ramAt;
        int[] r = CrewAutoloaderRules.step(phase, ticks, selectTicks, ok, at, bore, ramAge);
        if (r[1] == CrewAutoloaderRules.A_ABORT) {
            String why = !ok ? "the turret is not the crew's / stowing" : "phase " + phase + " gave up (bore " + bore + ", " + tries + " ram tries)";
            if (r[0] == CrewAutoloaderRules.IDLE) {
                end(why, true);
                return;
            }
            CrewSeats.log("autoloader %s: cycle aborted - %s; the cassette goes back down, its rounds stay in it", worldPosition.toShortString(), why);
            aborted = true;
            under = cell >= 0 ? cell : under;
            enter(r[0]);
            return;
        }
        if (r[0] != phase) {
            if (phase == CrewAutoloaderRules.SELECT) under = cell;
            enter(r[0]);
        } else {
            ticks++;
        }
        if (r[1] == CrewAutoloaderRules.A_RAM_SHOT || r[1] == CrewAutoloaderRules.A_RAM_CHARGE) {
            boolean charge = r[1] == CrewAutoloaderRules.A_RAM_CHARGE;
            if (ram(port, ring, charge ? chargeCell() : cell, charge)) {
                ramAt = ticks;
                sync();                                                     // the client's chain strokes from here
            }
        }
        else if (r[1] == CrewAutoloaderRules.A_DONE) end(aborted ? "aborted, cassette lowered (bore " + bore + ")" : "loaded (bore " + bore + ")", aborted);
    }

    private void enter(int p) {
        phase = p;
        // T-90 (user 11-18): the selected cassette is on the elevator from LIFT_CASSETTE until it is back down
        tray = CrewAutoloaderRules.raised(p) || p == CrewAutoloaderRules.LOWER_CASSETTE ? cell : -1;
        if (p != CrewAutoloaderRules.RAM_PROJECTILE && p != CrewAutoloaderRules.RAM_CHARGE) fly = ItemStack.EMPTY;
        ticks = 0;
        ramAt = -1;
        tries = 0;
        setChanged();
        sync();
    }

    private void end(String why, boolean abort) {
        CrewSeats.log("autoloader %s: cycle %s - %s", worldPosition.toShortString(), abort ? "aborted" : "done", why);
        phase = CrewAutoloaderRules.IDLE;
        ticks = 0;
        ramAt = -1;
        tries = 0;
        cell = -1;
        tray = -1;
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

    /** A stack the breech pushed out (a spent cartridge): into the turret's stores (not this carousel), else dropped at the trunnion. */
    private void keep(ItemStack back, TurretRingBlockEntity ring, TurretGroundPort port) {
        if (level != null) {                                                // T-90 (user 11-18): drawn dropping into the catcher
            eject = back.copy();
            ejectAt = level.getGameTime();
            sync();
        }
        ItemStack left = back;
        for (IItemHandler h : TurretGunPort.stores(ring)) {
            if (h == inv) continue;
            for (int i = 0; i < h.getSlots() && !left.isEmpty(); i++) left = h.insertItem(i, left, false);
            if (left.isEmpty()) return;
        }
        double[] t = port.trunnionWorld();
        if (t == null || level == null) {
            CrewSeats.log("autoloader %s: no room for %s and no world point to drop it - lost", worldPosition.toShortString(), left);
            return;
        }
        level.addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(level, t[0], t[1], t[2], left));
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
        int[] z = sizes();
        boolean[] c = charges();
        boolean[] o = CrewAutoloaderRules.occupied(z, c);
        if (slot < n) {
            if (k != CrewAmmoRules.AP && k != CrewAmmoRules.HE) return false;
            boolean free = !o[slot] || (z[slot] == 0 && c[slot]);
            if (!bigItem(stack)) return free;
            return free && slot % 2 == 0 && slot + 1 < n && !o[slot + 1];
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
        for (int i = 0; i < w.length; i++) w[i] = CrewAmmoStore.kind(inv.getStackInSlot(i)) == kind && filled(CrewAutoloaderRules.SLOTS + i);
        return w;
    }

    /** The charge the chain rams: the lifted cassette's own (upper tier); -1 none (the ram waits, then the cycle aborts). */
    private int chargeCell() {
        return cell >= 0 && cell < CrewAutoloaderRules.SLOTS && filled(CrewAutoloaderRules.SLOTS + cell) ? CrewAutoloaderRules.SLOTS + cell : -1;
    }

    /** Slow refill from the turret's other stores (never from itself, by handler identity). */
    private void refill(TurretRingBlockEntity ring, long now) {
        int free = 0;
        for (int i = 0; i < inv.getSlots(); i++) if (inv.getStackInSlot(i).isEmpty()) free++;
        if (!CrewAutoloaderRules.refillNow(now, free)) return;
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
        int k = CrewAmmoStore.kind(one);
        if (k == CrewAmmoRules.AP || k == CrewAmmoRules.HE) return CrewAutoloaderRules.placeShot(sizes(), charges(), bigItem(one));
        if (k == CrewAmmoRules.CARTRIDGE) {
            int u = CrewAutoloaderRules.placeCharge(sizes(), charges());
            return u < 0 ? -1 : CrewAutoloaderRules.SLOTS + u;
        }
        return -1;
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

    /** The ring (drawn up to 4.5 across) and the rammer reaching into the breech: draw while any of that is in view. */
    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        return new net.minecraft.world.phys.AABB(worldPosition).inflate(4);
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
        tag.putInt("AlTicks", ticks);
        tag.putInt("AlSel", selectTicks);
        tag.putInt("AlUnder", under);
        tag.putInt("AlCell", cell);
        tag.putBoolean("AlHe", he);
        tag.putDouble("AlAngle", angle);
        tag.putInt("AlFacing", gunFacing.get3DDataValue());
        if (gunOff != null) tag.putIntArray("AlGunOff", gunOff);
        tag.putInt("AlTray", tray);
        tag.putBoolean("AlAbort", aborted);
        tag.putBoolean("AlCOnly", chargeOnly);
        tag.putInt("AlRamAt", ramAt);
        if (!fly.isEmpty()) tag.put("AlFly", fly.save(new CompoundTag()));
        if (!eject.isEmpty()) {
            tag.put("AlEject", eject.save(new CompoundTag()));
            tag.putLong("AlEjectAt", ejectAt);
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("AlInv")) {
            inv.deserializeNBT(tag.getCompound("AlInv"));
            if (inv.getSlots() != 2 * CrewAutoloaderRules.SLOTS) relayout();   // a save from the 22-cell version (never shipped)
        }
        phase = tag.getInt("AlPhase");
        ticks = tag.getInt("AlTicks");
        selectTicks = Math.max(1, tag.getInt("AlSel"));
        under = Math.floorMod(tag.getInt("AlUnder"), CrewAutoloaderRules.SLOTS);
        cell = tag.contains("AlCell") ? tag.getInt("AlCell") : -1;
        he = tag.getBoolean("AlHe");
        angle = tag.contains("AlAngle") ? tag.getDouble("AlAngle") : CrewAutoloaderRules.LOAD_ANGLE;
        Direction d = Direction.from3DDataValue(tag.getInt("AlFacing"));
        gunFacing = d.getAxis().isHorizontal() ? d : Direction.NORTH;
        int[] off = tag.getIntArray("AlGunOff");
        gunOff = off.length == 3 ? off : null;
        tray = tag.contains("AlTray") ? tag.getInt("AlTray") : -1;
        aborted = tag.getBoolean("AlAbort");
        chargeOnly = tag.getBoolean("AlCOnly");
        ramAt = tag.contains("AlRamAt") ? tag.getInt("AlRamAt") : -1;
        fly = tag.contains("AlFly") ? ItemStack.of(tag.getCompound("AlFly")) : ItemStack.EMPTY;
        eject = tag.contains("AlEject") ? ItemStack.of(tag.getCompound("AlEject")) : ItemStack.EMPTY;
        ejectAt = tag.contains("AlEjectAt") ? tag.getLong("AlEjectAt") : Long.MIN_VALUE / 2;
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
            int to = freeCellFor(x);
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
