package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.aam.IWrenchTunableMount;
import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.network.SafeClientDispatch;
import com.yourname.radaraddon.cannon.seat.SeatCannonControl;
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
    public final AircraftCannonProfile profile;
    private final CannonMagazine belt;
    private final CannonCycle cycle;
    private final AABB bounds;
    private final BlockPos checkMin, checkMax;
    private int convergence = CannonConvergence.DEFAULT, sequence;
    private long lastRecoil = -100, lastMotor = -100;
    private float rotation;

    public AircraftCannonBlockEntity(BlockPos pos, BlockState state) {
        super(AircraftCannonRegistry.GUN_BE.get(), pos, state);
        profile = ((AircraftCannonBlock)state.getBlock()).profile;
        belt = new CannonMagazine(profile);
        cycle = new CannonCycle(profile);
        bounds = new AABB(pos).inflate(profile.range >= 36 ? 7 : 5);
        checkMin = pos.offset(-2, 0, -2);
        checkMax = pos.offset(2, 0, 2);
    }

    public int rounds() { return belt.rounds(); }
    public CannonAmmo nextAmmo() { return belt.next(); }
    public int heat() { return cycle.heat(); }
    public int cooling() { return cycle.cooling(); }
    public int convergenceMeters() { return convergence; }
    public void setConvergenceMeters(int meters) {
        convergence = CannonConvergence.meters(meters);
        setChanged();
    }

    private Object carrier() {
        return VsPhysics.isLiveLevel(level) && VsPhysics.isShipyardBlock(level, worldPosition)
                ? VsPhysics.shipAt(level, worldPosition) : null;
    }

    private static Vec3 center(Object ship) {
        if (ship == null) return null;
        Vec3 p = VsPhysics.centerOfMassInShip(ship);
        if (finite(p)) return p;
        AABB box = VsPhysics.localBounds(ship);
        return box == null ? null : box.getCenter();
    }

    public boolean mounted() { return center(carrier()) != null; }
    private double offset(boolean vertical) {
        Vec3 origin = center(carrier());
        if (origin == null) return 0;
        Direction dir = getBlockState().getValue(AircraftCannonBlock.FACING);
        Vec3 right = Vec3.atLowerCornerOf(IWrenchTunableMount.right(dir).getNormal());
        return localMuzzle().subtract(origin).dot(vertical ? right.cross(Vec3.atLowerCornerOf(dir.getNormal())) : right);
    }
    public double forwardOffset() {
        Vec3 origin = center(carrier());
        if (origin == null) return 0;
        Vec3 axis = Vec3.atLowerCornerOf(getBlockState().getValue(AircraftCannonBlock.FACING).getNormal());
        return localMuzzle().subtract(origin).dot(axis);
    }
    public double lateral() { return offset(false); }
    public double vertical() { return offset(true); }

    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("ammo", rounds());
        tag.putByteArray("belt", belt.snapshot());
        tag.putInt("convergenceMeters", convergence);
        tag.putInt("cannonHeat", heat());
        tag.putInt("cannonCooling", cooling());
    }

    @Override public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("ammo")) belt.restore(tag.getInt("ammo"), tag.getByteArray("belt"));
        if (tag.contains("convergenceMeters")) convergence = CannonConvergence.meters(tag.getInt("convergenceMeters"));
        cycle.restore(tag.getInt("cannonHeat"), tag.getInt("cannonCooling"));
    }

    @Override public CompoundTag getUpdateTag() { return saveWithoutMetadata(); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public AABB getRenderBoundingBox() { return bounds; }

    void unload(Player player) {
        if (!(level instanceof ServerLevel) || rounds() == 0) return;
        int[] split = new int[CannonAmmo.values().length];
        while (rounds() > 0) split[belt.consume().ordinal()]++;
        for (CannonAmmo ammo : CannonAmmo.values()) {
            int n = split[ammo.ordinal()];
            while (n > 0) {
                int count = Math.min(n, AircraftCannonRules.CAPACITY);
                ItemStack returned = CannonSupplyItem.partial(ammo, count);
                if (!player.getInventory().add(returned)) player.drop(returned, false);
                n -= count;
            }
        }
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
        bolt(server, VsPhysics.viewerPosition(player));
    }

    private void bolt(ServerLevel level, Vec3 point) {
        var sound = switch (profile) {
            case SINGLE_75 -> AircraftCannonRegistry.BOLT75;
            case SINGLE_57 -> AircraftCannonRegistry.BOLT57;
            case SINGLE_40 -> AircraftCannonRegistry.BOLT40;
            default -> profile.large() ? AircraftCannonRegistry.BOLT30 : AircraftCannonRegistry.BOLT;
        };
        level.playSound(null, point.x, point.y, point.z, sound.get(), SoundSource.BLOCKS, .8f, 1);
    }

    public boolean loopActive() { return level != null && level.getGameTime() - lastRecoil < 3; }

    @Override public boolean triggerEvent(int id, int data) {
        if ((id != 1 && id != 2) || level == null) return super.triggerEvent(id, data);
        if (!level.isClientSide) return true;
        rotation = drumAngle(0) % 360f;
        lastMotor = level.getGameTime();
        if (id == 1) {
            boolean start = profile.rapid() && !loopActive();
            lastRecoil = lastMotor;
            if (start) SafeClientDispatch.run("com.yourname.radaraddon.cannon.client.CannonFiringLoop",
                    "play", AircraftCannonBlockEntity.class, this);
        }
        return true;
    }

    public float drumAngle(float partial) {
        if (level == null || lastMotor < 0) return 0;
        return rotation + CannonCycle.coastDegrees(profile, level.getGameTime() - lastMotor + partial);
    }

    public double recoil(float partial) {
        if (level == null) return 0;
        double elapsed = level.getGameTime() - lastRecoil + partial;
        if (profile.sliding()) {
            var recoil = profile.recoil();
            double remaining = Math.max(0, 1 - Math.max(0, elapsed) / recoil.ticks());
            return recoil.travel() * remaining * remaining;
        }
        double t = elapsed * .5;
        return t < 0 || t >= 1 ? 0 : (1 - t) * (1 - t) * (profile.large() ? 1.4 : 1);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, AircraftCannonBlockEntity gun) {
        if (!(level instanceof ServerLevel server) || !VsPhysics.isLiveLevel(level)) return;
        boolean mounted = VsPhysics.isShipyardBlock(server, pos);
        Direction nose = mounted ? SeatCannonControl.trigger(server, pos) : null;
        // Only static test stands use redstone. No carried signal can bypass a pilot release.
        boolean powered = gun.rounds() > 0 && gun.cooling() == 0 &&
                (mounted ? nose != null : level.hasChunksAt(gun.checkMin, gun.checkMax) && level.hasNeighborSignal(pos));
        int heat = gun.heat();
        int planned = gun.cycle.advance(powered, gun.rounds());
        if (heat != gun.heat()) gun.setChanged();
        if (planned > 0) gun.fire(server, state, planned, nose);
        else if (powered && gun.cycle.spin() > 0) server.blockEvent(pos, state.getBlock(), 2, 0);
    }

    public Vec3 localMuzzle() {
        BlockState state = getBlockState();
        return Vec3.atCenterOf(worldPosition).add(RackVisualShift.offset(this))
                .add(((AircraftCannonBlock)state.getBlock()).muzzleOffset(state));
    }

    private Vec3 bore(Vec3 muzzle, Vec3 right, Vec3 up) {
        if (profile == AircraftCannonProfile.TWIN) return muzzle.add(right.scale((sequence % 2 == 0 ? -1.7 : 1.7)/16));
        if (profile == AircraftCannonProfile.ROTARY_20) {
            double angle = (sequence % 6) * Math.PI / 3;
            return muzzle.add(right.scale(1.36/16 * Math.cos(angle))).add(up.scale(1.36/16 * Math.sin(angle)));
        }
        if (profile != AircraftCannonProfile.HEAVY) return muzzle;
        double angle = (sequence % 7) * (2 * Math.PI / 7);
        return muzzle.add(right.scale(2.5/16 * Math.cos(angle))).add(up.scale(2.5/16 * Math.sin(angle)));
    }

    private void fire(ServerLevel server, BlockState state, int planned, Direction nose) {
        Direction facing = state.getValue(AircraftCannonBlock.FACING);
        Vec3 axis = Vec3.atLowerCornerOf(facing.getNormal());
        Vec3 right = Vec3.atLowerCornerOf(IWrenchTunableMount.right(facing).getNormal());
        Vec3 up = right.cross(axis);
        Vec3 forward = nose == null ? axis : Vec3.atLowerCornerOf(nose.getNormal());
        Vec3 lateral = nose == null ? right : Vec3.atLowerCornerOf(IWrenchTunableMount.right(nose).getNormal());
        Vec3 local = localMuzzle();
        Object ship = carrier();
        if (ship == null && VsPhysics.isShipyardBlock(server, worldPosition)) return;
        Vec3 origin = center(ship), point = null;
        int fired = 0;
        for (int i = 0; i < planned; i++) {
            Vec3 muzzle = bore(local, right, up);
            Vec3 aim = CannonConvergence.direction(origin, muzzle, forward, lateral, convergence);
            if (ship != null) {
                muzzle = VsPhysics.pointToWorld(ship, muzzle, false);
                aim = VsPhysics.directionToWorld(ship, aim, false);
                if (!finite(muzzle) || !finite(aim) || aim.lengthSqr() < 1e-10) break;
                aim = aim.normalize();
            }
            if (!server.hasChunkAt(BlockPos.containing(muzzle))) break;
            CannonAmmo type = nextAmmo();
            Vec3 velocity = spread(aim, server, profile.spread(cycle.burst()+i)).scale(profile.speed(type))
                    .add(VsPhysics.pointVelocity(ship, muzzle).scale(.05));
            if (!finite(velocity)) break;
            var entityType = switch (profile) {
                case SINGLE_75 -> AircraftCannonRegistry.SHELL75;
                case SINGLE_57 -> AircraftCannonRegistry.SHELL57;
                case SINGLE_40 -> AircraftCannonRegistry.SHELL40;
                default -> profile.large() ? AircraftCannonRegistry.SHELL30 : AircraftCannonRegistry.SHELL;
            };
            AircraftCannonShell shell = new AircraftCannonShell(entityType.get(), server);
            boolean trace = profile == AircraftCannonProfile.SINGLE_30 ? (sequence & 1) == 0
                    : !profile.rapid() || (sequence & 3) == 0;
            shell.launch(muzzle, velocity, VsPhysics.shipId(ship), profile, type, trace);
            if (!server.addFreshEntity(shell)) break;
            if (point == null) point = muzzle;
            belt.consume();
            sequence = (sequence + 1) % 84;
            fired++;
        }
        if (fired == 0) return;
        cycle.fired(fired);
        setChanged();
        server.blockEvent(worldPosition, state.getBlock(), 1, 0);
        if (!profile.rapid()) {
            if (profile.sliding() && ship != null) {
                Vec3 noseWorld = VsPhysics.directionToWorld(ship, forward, false);
                double mass = VsPhysics.mass(ship);
                if (finite(noseWorld) && Double.isFinite(mass) && mass > 0)
                    VsPhysics.applyDeltaV(ship, noseWorld.normalize().scale(-Math.min(.028, profile.recoil().impulse() / mass)));
            }
            var sound = switch (profile) {
                case SINGLE_75 -> AircraftCannonRegistry.FIRE75;
                case SINGLE_57 -> AircraftCannonRegistry.FIRE57;
                case SINGLE_40 -> AircraftCannonRegistry.FIRE40;
                default -> profile.large() ? AircraftCannonRegistry.FIRE30 : AircraftCannonRegistry.FIRE;
            };
            float pitch = profile.large() ? .88f + server.random.nextFloat()*.1f : .94f + server.random.nextFloat()*.12f;
            server.playSound(null, point.x, point.y, point.z, sound.get(), SoundSource.BLOCKS, 1, pitch);
        }
        int blast = profile.recoil().blast();
        server.sendParticles(SPARK.get(), point.x, point.y, point.z, profile.large() ? 6 + 3 * blast : 3,
                .045, .045, .045, .07 + .025 * blast);
        if (!profile.rapid() || (server.getGameTime() & 1) == 0)
            server.sendParticles(NEWSMOKE_2.get(), point.x, point.y, point.z,
                    profile.sliding() ? 4 + blast : profile.large() ? 2 : 1, .035, .035, .035, .018 + .006 * blast);
        if (!profile.rapid()) {
            Vec3 port = local.subtract(axis.scale((profile.halfLength*2 + 6.5)/16))
                    .subtract(right.scale(.9/16)).subtract(up.scale((profile.large() ? 4.25 : 3.25)/16));
            if (ship != null) port = VsPhysics.pointToWorld(ship, port, false);
            if (finite(port)) server.sendParticles(SPARK.get(), port.x, port.y, port.z, 1, .02, .02, .02, .035);
        }
        if (rounds() == 0) bolt(server, point);
    }

    private static boolean finite(Vec3 p) {
        return p != null && Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z);
    }

    private static Vec3 spread(Vec3 axis, ServerLevel level, double degrees) {
        Vec3 side = axis.cross(Math.abs(axis.y) > .98 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        double angle = level.random.nextDouble() * Math.PI * 2;
        double radius = Math.tan(Math.toRadians(degrees)) * Math.sqrt(level.random.nextDouble());
        return axis.add(side.scale(radius * Math.cos(angle))).add(side.cross(axis).scale(radius * Math.sin(angle))).normalize();
    }
}
