package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.ai.ground.gun.GroundTurretMount;
import com.yourname.radaraddon.ai.ground.gun.GroundTurretPort;
import com.yourname.radaraddon.crew.CrewAmmoRules;
import com.yourname.radaraddon.crew.CrewLoadOps;
import com.yourname.radaraddon.crew.CrewLoadStep;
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
 * {@link GroundTurretMount} except {@link #insert(boolean, boolean)}, which runs the pure {@link CrewLoadStep} (code review r1
 * M2: the GV bench drives that same code) over this port as its {@link CrewLoadOps}: the storage is the ship's containers
 * ({@link CrewAmmoStore}), the breech is {@link GroundTurretMount#insertItem}, a kept item goes back into storage, else drops at
 * the trunnion (world point). Nothing is ever made up. Top-level.
 */
public final class CrewAmmoPort implements GroundTurretPort, CrewLoadOps<ItemStack> {
    private final ServerLevel level;
    private final GroundTurretMount mount;
    private final CrewLoadStep<ItemStack> step = new CrewLoadStep<>();
    /** The ship / its shipyard level for the load going on (set by insert). */
    private Object ship;
    private ServerLevel yard;

    CrewAmmoPort(ServerLevel level, GroundTurretMount mount) {
        this.level = level;
        this.mount = mount;
    }

    GroundTurretMount mount() {
        return mount;
    }

    /** Kind of the last shot pushed in (CrewAmmoRules.AP / HE), -1 = none yet. */
    int lastShotKind() {
        return step.lastShotKind;
    }

    /** Code review r2 H2: the round just fired had a shot the crew pushed in (CrewLoadStep.takeOwnShot). */
    boolean takeOwnShot() {
        return step.takeOwnShot();
    }

    @Override
    public boolean insert(boolean cartridge) {
        return insert(cartridge, false);
    }

    @Override
    public boolean insert(boolean cartridge, boolean he) {
        Object s = mount.ship();
        if (s == null) return false;
        Level yl = VsPhysics.shipLevel(level, s);
        if (!(yl instanceof ServerLevel y)) return false;
        ship = s;
        yard = y;
        int before = mount.bore();
        int r = step.load(this, cartridge, he, level.getGameTime());
        int kind = step.lastKind;
        if (r == CrewLoadStep.LOADED) {
            int[] n = CrewAmmoStore.counts(yard, ship, level.getGameTime(), true);
            CrewSeats.log("gun ship %d: loaded %s from the vehicle (left ap %d he %d carts %d)", mount.shipId(),
                    kind == CrewAmmoRules.CARTRIDGE ? "a cartridge" : kind == CrewAmmoRules.HE ? "an HE shell" : "an AP shot", n[0], n[1], n[2]);
        } else if (r == CrewLoadStep.NOT_TAKEN) {
            CrewSeats.log("gun ship %d: kind %d not taken by the breech (bore %d -> %d): back in the vehicle", mount.shipId(), kind, before, mount.bore());
        }
        return r == CrewLoadStep.LOADED;
    }

    // ---- CrewLoadOps over the ship's containers and the real breech
    @Override
    public int[] counts() {
        return CrewAmmoStore.counts(yard, ship, level.getGameTime(), true);
    }

    @Override
    public ItemStack peek(int kind) {
        return CrewAmmoStore.peek(yard, ship, kind);
    }

    @Override
    public ItemStack take(int kind) {
        return CrewAmmoStore.take(yard, ship, kind);
    }

    @Override
    public ItemStack insert(ItemStack item, boolean simulate) {
        return mount.insertItem(item, simulate);
    }

    @Override
    public boolean empty(ItemStack item) {
        return item == null || item.isEmpty();
    }

    @Override
    public boolean sameKind(ItemStack a, ItemStack b) {
        return a != null && b != null && a.getItem() == b.getItem();
    }

    @Override
    public ItemStack copy(ItemStack item) {
        return item.copy();
    }

    @Override
    public void keep(ItemStack s) {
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
