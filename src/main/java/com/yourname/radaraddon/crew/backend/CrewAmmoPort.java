package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.ai.ground.gun.GroundTurretMount;
import com.yourname.radaraddon.ai.ground.gun.GroundTurretPort;
import com.yourname.radaraddon.crew.CrewAmmoRules;
import com.yourname.radaraddon.crew.CrewAmmoStore;
import com.yourname.radaraddon.crew.CrewRules;
import com.yourname.radaraddon.crew.CrewSeats;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * CREW-P3 (card 3.1, TK-018 #17): the ground AI's turret port with the vehicle's real rounds. Everything goes to the
 * {@link GroundTurretMount} except {@link #insert(boolean, boolean)}: the kind comes from {@link CrewAmmoRules#pick} over what the
 * ship's storage holds; CBC's dry run first, then one item is really taken ({@link CrewAmmoStore#take}) and pushed through the
 * breech ({@link GroundTurretMount#insertItem}). It counts as loaded only when the bore moved accordingly
 * ({@link CrewAmmoRules#accepted}; card review 8.2 H5) - else the kept copy goes back into storage (nothing eaten, nothing
 * doubled). The spent cartridge CBC hands back goes into storage too, else drops at the trunnion (world point). Nothing is ever
 * made up. After a refusal the next try waits {@link #RETRY_TICKS}. Top-level.
 */
public final class CrewAmmoPort implements GroundTurretPort {
    static final long RETRY_TICKS = 5;

    private final ServerLevel level;
    private final GroundTurretMount mount;
    private long retryAt = Long.MIN_VALUE;
    /** Kind of the last shot pushed in (CrewAmmoRules.AP / HE), -1 = none yet. */
    int lastShotKind = -1;

    CrewAmmoPort(ServerLevel level, GroundTurretMount mount) {
        this.level = level;
        this.mount = mount;
    }

    GroundTurretMount mount() {
        return mount;
    }

    @Override
    public boolean insert(boolean cartridge) {
        return insert(cartridge, false);
    }

    @Override
    public boolean insert(boolean cartridge, boolean he) {
        long now = level.getGameTime();
        if (now < retryAt) return false;
        Object ship = mount.ship();
        if (ship == null) return false;
        Level yl = VsPhysics.shipLevel(level, ship);
        if (!(yl instanceof ServerLevel yard)) return false;
        int before = mount.bore();
        if (before != CrewAmmoRules.needs(cartridge)) return false;           // the bore is not where this item goes in
        int[] n = CrewAmmoStore.counts(yard, ship, now, true);
        int kind = CrewAmmoRules.pick(cartridge, he, n[0], n[1], n[2]);
        if (kind == CrewAmmoRules.NONE) {
            retryAt = now + RETRY_TICKS;
            return false;
        }
        // card review 8.2 H5: CBC's dry run first (nothing taken while it would refuse: loading cooldown, wrong order)
        ItemStack probe = CrewAmmoStore.peek(yard, ship, kind);
        if (probe.isEmpty() || mount.insertItem(probe, true) == probe) {
            retryAt = now + RETRY_TICKS;
            return false;
        }
        ItemStack item = CrewAmmoStore.take(yard, ship, kind);
        if (item.isEmpty()) {
            retryAt = now + RETRY_TICKS;
            return false;
        }
        ItemStack copy = item.copy();                                         // CBC may shrink the stack it is handed
        ItemStack back = mount.insertItem(item, false);
        int after = mount.bore();
        if (!CrewAmmoRules.accepted(before, after, cartridge)) {               // refused, or a load cancelled after CBC took it
            keep(yard, ship, copy);
            retryAt = now + RETRY_TICKS;
            CrewSeats.log("gun ship %d: %s not taken by the breech (bore %d -> %d): back in the vehicle", mount.shipId(), copy, before, after);
            return false;
        }
        if (back != null && back != item && !back.isEmpty()) keep(yard, ship, back);   // the spent cartridge (real) stays aboard
        if (kind != CrewAmmoRules.CARTRIDGE) lastShotKind = kind;
        CrewSeats.log("gun ship %d: loaded %s from the vehicle (left ap %d he %d carts %d)", mount.shipId(),
                kind == CrewAmmoRules.CARTRIDGE ? "a cartridge" : kind == CrewAmmoRules.HE ? "an HE shell" : "an AP shot",
                n[0] - (kind == CrewAmmoRules.AP ? 1 : 0), n[1] - (kind == CrewAmmoRules.HE ? 1 : 0), n[2] - (kind == CrewAmmoRules.CARTRIDGE ? 1 : 0));
        return true;
    }

    private void keep(ServerLevel yard, Object ship, ItemStack s) {
        ItemStack left = CrewAmmoStore.putBack(yard, ship, s);
        if (left.isEmpty()) return;
        double[] t = mount.trunnionWorld();
        if (t == null || !CrewRules.inWorld(t[0], t[2])) {
            CrewSeats.log("gun ship %d: no room aboard and no world point to drop %s - lost", mount.shipId(), left);
            return;
        }
        level.addFreshEntity(new ItemEntity(level, t[0], t[1], t[2], left));
    }

    // ---- everything else is the mount's
    @Override public boolean alive() { return mount.alive(); }
    @Override public long gameTime() { return mount.gameTime(); }
    @Override public double[] shipRotation() { return mount.shipRotation(); }
    @Override public double[] shipOmega() { return mount.shipOmega(); }
    @Override public double[] shipWorld() { return mount.shipWorld(); }
    @Override public double[] pointVelocity(double[] worldPoint) { return mount.pointVelocity(worldPoint); }
    @Override public double[] trunnionWorld() { return mount.trunnionWorld(); }
    @Override public double gunYawLocal() { return mount.gunYawLocal(); }
    @Override public double gunPitchLocal() { return mount.gunPitchLocal(); }
    @Override public void command(double yawLocal, double pitchLocal, double yawSlewDps, boolean urgent) { mount.command(yawLocal, pitchLocal, yawSlewDps, urgent); }
    @Override public int bore() { return mount.bore(); }
    @Override public boolean fire() { return mount.fire(); }
    @Override public double[] pitchRange() { return mount.pitchRange(); }
}
