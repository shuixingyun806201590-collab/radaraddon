package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.aam.IWrenchTunableMount;
import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes.*;

public final class AircraftCannonBlockEntity extends BlockEntity {
    private final CannonMagazine belt = new CannonMagazine();
    private long ready;
    private int burst;
    private long lastRecoil = -100;
    private float rotation;
    private final AABB bounds;

    public AircraftCannonBlockEntity(BlockPos pos, BlockState state) {
        super(AircraftCannonRegistry.GUN_BE.get(), pos, state);
        bounds = new AABB(pos).inflate(4);
    }

    public int rounds() { return belt.rounds(); }
    public CannonAmmo nextAmmo() { return belt.next(); }
    public boolean nextAP() { return nextAmmo() == CannonAmmo.API; }

    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("ammo", rounds());
        tag.putByteArray("belt", belt.snapshot());
    }

    @Override public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("ammo")) {
            int left = AircraftCannonRules.remaining(tag.getInt("ammo"));
            belt.restore(left, tag.getByteArray("belt"));
        }
    }

    @Override public CompoundTag getUpdateTag() { return saveWithoutMetadata(); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public AABB getRenderBoundingBox() { return bounds; }

    void unload(Player player) {
        if (!(level instanceof ServerLevel) || rounds() == 0) return;
        int[] split = new int[3];
        while (rounds() > 0) split[belt.consume().ordinal()]++;
        for (CannonAmmo ammo : CannonAmmo.values()) {
            int n = split[ammo.ordinal()];
            if (n == 0) continue;
            ItemStack returned = CannonSupplyItem.partial(ammo, n);
            if (!player.getInventory().add(returned)) player.drop(returned, false);
        }
        burst = 0;
        setChanged();
    }

    void refill(Player player, ItemStack stack) {
        if (!(level instanceof ServerLevel server) || !(stack.getItem() instanceof CannonSupplyItem supply)) return;
        int offered = CannonSupplyItem.rounds(stack);
        int taken = belt.refill(supply.type, offered);
        if (taken == 0) return;
        if (!player.getAbilities().instabuild) {
            if (offered == taken) stack.shrink(1);
            else stack.getOrCreateTag().putInt("ammo", offered - taken);
        }
        setChanged();
        Vec3 center = Vec3.atCenterOf(worldPosition).add(RackVisualShift.offset(this));
        Object ship = VsPhysics.shipAt(server, worldPosition);
        if (ship != null) center = VsPhysics.pointToWorld(ship, center, false);
        if (center != null) bolt(server, center);
    }

    private static void bolt(ServerLevel level, Vec3 point) {
        level.playSound(null, point.x, point.y, point.z, AircraftCannonRegistry.BOLT.get(), SoundSource.BLOCKS, .8f, 1);
    }

    @Override public boolean triggerEvent(int id, int data) {
        if (id != 1 || level == null) return super.triggerEvent(id, data);
        rotation = drumAngle(0) % 360f;
        lastRecoil = level.getGameTime();
        return true;
    }

    public float drumAngle(float partial) {
        if (level == null) return 0;
        float t = Math.max(0, Math.min(5, level.getGameTime() - lastRecoil + partial));
        return rotation + 60 * (t - .1f * t * t);
    }

    public double recoil(float partial) {
        if (level == null) return 0;
        double t = (level.getGameTime() - lastRecoil + partial) * .5;
        return t < 0 || t >= 1 ? 0 : (1 - t) * (1 - t);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, AircraftCannonBlockEntity gun) {
        if (!(level instanceof ServerLevel server) || !VsPhysics.isLiveLevel(level) || gun.rounds() == 0) return;
        long now = server.getGameTime();
        if (!AircraftCannonRules.canFire(gun.rounds(), now, gun.ready)) return;
        if (!level.hasNeighborSignal(pos)) {
            gun.burst = 0;
            return;
        }
        gun.fire(server, state, now);
    }

    public Vec3 localMuzzle() {
        BlockState state = getBlockState();
        return Vec3.atCenterOf(worldPosition).add(RackVisualShift.offset(this))
                .add(((AircraftCannonBlock)state.getBlock()).muzzleOffset(state));
    }

    private void fire(ServerLevel server, BlockState state, long now) {
        Direction facing = state.getValue(AircraftCannonBlock.FACING);
        Vec3 axis = Vec3.atLowerCornerOf(facing.getNormal());
        Vec3 muzzle = localMuzzle();
        Vec3 right = Vec3.atLowerCornerOf(IWrenchTunableMount.right(facing).getNormal());
        AircraftCannonProfile profile = ((AircraftCannonBlock)state.getBlock()).profile;
        double k = profile.scale / 16;
        Vec3 port = muzzle.subtract(axis.scale(42.5*k)).subtract(right.scale(.9*k)).subtract(right.cross(axis).scale(3.25*k));
        Object ship = VsPhysics.shipAt(server, worldPosition);
        if (ship == null && VsPhysics.isShipyardBlock(server, worldPosition)) return;
        if (ship != null) {
            muzzle = VsPhysics.pointToWorld(ship, muzzle, false);
            axis = VsPhysics.directionToWorld(ship, axis, false);
            port = VsPhysics.pointToWorld(ship, port, false);
            if (!finite(muzzle) || !finite(axis) || axis.lengthSqr() < 1e-10) return;
            axis = axis.normalize();
        }
        if (!server.hasChunkAt(BlockPos.containing(muzzle))) return;
        Vec3 velocity = spread(axis, server, burst).scale(AircraftCannonRules.SPEED)
                .add(VsPhysics.pointVelocity(ship, muzzle).scale(.05));
        if (!finite(velocity)) return;
        AircraftCannonShell shell = new AircraftCannonShell(AircraftCannonRegistry.SHELL.get(), server);
        shell.launch(muzzle, velocity, VsPhysics.shipId(ship), profile, nextAmmo());
        if (!server.addFreshEntity(shell)) return;
        belt.consume();
        setChanged();
        ready = now + profile.interval;
        burst = rounds() == 0 ? 0 : Math.min(20, burst + 1);
        server.blockEvent(worldPosition, state.getBlock(), 1, 0);
        server.playSound(null, muzzle.x, muzzle.y, muzzle.z, AircraftCannonRegistry.FIRE.get(), SoundSource.BLOCKS,
                1, .94f + server.random.nextFloat() * .12f);
        server.sendParticles(SPARK.get(), muzzle.x, muzzle.y, muzzle.z, 3, .045, .045, .045, .07);
        server.sendParticles(NEWSMOKE_2.get(), muzzle.x, muzzle.y, muzzle.z, 1, .035, .035, .035, .018);
        if (finite(port)) server.sendParticles(SPARK.get(), port.x, port.y, port.z, 1, .02, .02, .02, .035);
        if (rounds() == 0) bolt(server, muzzle);
    }

    private static boolean finite(Vec3 p) {
        return p != null && Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z);
    }

    private static Vec3 spread(Vec3 axis, ServerLevel level, int burst) {
        Vec3 side = axis.cross(Math.abs(axis.y) > .98 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        double angle = level.random.nextDouble() * Math.PI * 2;
        double radius = Math.tan(Math.toRadians(AircraftCannonRules.spread(burst))) * Math.sqrt(level.random.nextDouble());
        return axis.add(side.scale(radius * Math.cos(angle))).add(side.cross(axis).scale(radius * Math.sin(angle))).normalize();
    }
}
