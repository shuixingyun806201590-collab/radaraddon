package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.aam.IWrenchTunableMount;
import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.cannon.seat.CannonAudioPacket;
import com.yourname.radaraddon.vs2.ShipAnchorPoint;
import com.yourname.radaraddon.cannon.seat.SeatCannonControl;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class AircraftCannonBlockEntity extends BlockEntity {
    public final AircraftCannonProfile profile;
    private final CannonMagazine belt;
    private CannonAmmo feedReserveType;
    private int feedReserveRounds;
    private final CannonCycle cycle;
    private final AABB bounds;
    private final BlockPos checkMin, checkMax;
    private int convergence = CannonConvergence.DEFAULT, sequence;
    private long lastRecoil = -100, lastMotor = -100;
    private float rotation;
    private long lastPulse = -100;
    private ShipAnchorPoint audioSource;
    private BlockPos mountAnchor;
    private BeltMotion feed;
    private CannonBarrelHeat barrel;
    private long beltVersion;
    private int queuedVolley;
    private boolean beltDirty;

    static AircraftCannonBlockEntity create(BlockPos pos, BlockState state) {
        return state.getBlock() instanceof BellyTurretCannonBlock
                ? new BellyTurretCannonBlockEntity(pos, state) : new AircraftCannonBlockEntity(pos, state);
    }

    public AircraftCannonBlockEntity(BlockPos pos, BlockState state) {
        super(AircraftCannonRegistry.GUN_BE.get(), pos, state);
        mountAnchor = pos;
        profile = ((AircraftCannonBlock)state.getBlock()).profile;
        belt = new CannonMagazine(profile);
        cycle = new CannonCycle(profile);
        bounds = new AABB(pos).inflate(AircraftCannonBlock.SHIFT_LIMIT / 16d + (profile.range >= 36 ? 5 : 4));
        checkMin = pos.offset(-2, 0, -2);
        checkMax = pos.offset(2, 0, 2);
    }

    public int rounds() { return belt.rounds(); }
    public int feedReserveRounds() { return feedReserveRounds; }
    public CannonAmmo feedReserveType() { return feedReserveType; }
    private int totalRounds() { return rounds() + feedReserveRounds; }
    public CannonAmmo nextAmmo() { return belt.next(); }
    /** Sample once before beltRound. Draw cartridge i at i - advance pitches from the breech. */
    public float beltAdvance(float partial) {
        return level == null || feed == null ? 0 : feed.advance(level.getGameTime(), partial);
    }
    public CannonAmmo beltRound(int offset) {
        return level == null || feed == null ? belt.at(offset) : feed.round(level.getGameTime(), offset);
    }
    public float beltQuiver(float partial) {
        return level == null || feed == null ? 0 : feed.quiver(level.getGameTime(), partial);
    }
    private BeltMotion feed() {
        if (feed == null) feed = new BeltMotion(belt, profile.volley);
        return feed;
    }
    private CannonBarrelHeat barrel() {
        if (barrel == null) barrel = new CannonBarrelHeat(profile);
        return barrel;
    }
    @Override public void setLevel(Level level) {
        super.setLevel(level);
        if (barrel != null) barrel.bind(level.getGameTime());
    }
    public int heat() {
        return barrel != null && level != null && level.isClientSide ? barrel.heat(level.getGameTime()) : cycle.heat();
    }
    public int cooling() {
        return barrel != null && level != null && level.isClientSide ? barrel.cooling(level.getGameTime()) : cycle.cooling();
    }
    public float normalizedHeat(float partialTick) {
        if (barrel != null && level != null) return barrel.normalized(level.getGameTime(),partialTick);
        return profile.thermal() ? cycle.heat()/(float)profile.threshold : 0;
    }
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
        if (feedReserveRounds > 0) {
            tag.putInt("feedReserveRounds", feedReserveRounds);
            tag.putByte("feedReserveType", feedReserveType.code);
        } else {
            tag.remove("feedReserveRounds");
            tag.remove("feedReserveType");
        }
        tag.putInt("convergenceMeters", convergence);
        tag.putInt("cannonHeat", heat());
        tag.putInt("cannonCooling", cooling());
    }

    @Override public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("ammo")) {
            int size = tag.getInt("ammo");
            byte[] order = tag.getByteArray("belt");
            if (tag.contains("beltVersion") && !(level instanceof ServerLevel)) {
                if (feed().snapshot(level == null ? Long.MIN_VALUE : level.getGameTime(),
                        tag.getLong("beltVersion"), tag.getInt("queuedVolley"), size, order)) readReserve(tag);
            } else {
                feed = null;
                belt.restore(size, order);
                readReserve(tag);
            }
        }
        if (tag.contains("convergenceMeters")) convergence = CannonConvergence.meters(tag.getInt("convergenceMeters"));
        cycle.restore(tag.getInt("cannonHeat"), tag.getInt("cannonCooling"));
        if (!(level instanceof ServerLevel)) {
            long now = level == null ? Long.MIN_VALUE : level.getGameTime();
            if (tag.contains("beltVersion")) {
                if (barrel != null || cycle.heat() > 0 || tag.contains("barrelGlow"))
                    barrel().snapshot(now, tag.getLong("beltVersion"),
                            profile.thermal() ? cycle.heat() : tag.getFloat("barrelGlow"), cycle.cooling(), tag.getByte("barrelHold"));
            } else if (barrel != null || cycle.heat() > 0 || cycle.cooling() > 0) {
                barrel().syncUnversioned(now, profile.thermal() ? cycle.heat() : 0, cycle.cooling());
            }
        } else barrel = null;
    }

    private void readReserve(CompoundTag tag) {
        int code = tag.getInt("feedReserveType");
        CannonAmmo type = CannonAmmo.decode(code);
        feedReserveRounds = type.code == code && profile.accepts(type)
                ? AircraftCannonRules.remaining(tag.getInt("feedReserveRounds")) : 0;
        feedReserveType = feedReserveRounds == 0 ? null : type;
    }

    @Override public CompoundTag getUpdateTag() {
        // This ordering information is transient. The saved world keeps the original schema.
        CompoundTag tag = saveWithoutMetadata();
        if (level instanceof ServerLevel server) {
            tag.putLong("beltVersion", Math.max(beltVersion, server.getGameTime() * 256));
            if (queuedVolley > 0) tag.putInt("queuedVolley", queuedVolley);
            if (barrel != null && !profile.thermal()) {
                long now = server.getGameTime();
                float glow = barrel.amount(now);
                if (glow>0) {
                    tag.putFloat("barrelGlow", glow);
                    tag.putByte("barrelHold", (byte)barrel.hold(now));
                }
            }
        }
        return tag;
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public AABB getRenderBoundingBox() { return bounds; }

    private void syncBelt(ServerLevel server) {
        beltVersion = Math.max(beltVersion, server.getGameTime() * 256) + 1;
        beltDirty = false;
        BlockState state = getBlockState();
        server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    void unload(Player player) {
        if (!(level instanceof ServerLevel server) || totalRounds() == 0) return;
        if (com.yourname.radaraddon.eventveh.EventFleet.managed(server,worldPosition)) {
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("活动载具的弹药不能卸入背包"),true);
            return;
        }
        int[] split = drainAmmo();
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
        syncBelt(server);
    }

    int[] drainAmmo() {
        int[] split = new int[CannonAmmo.values().length];
        while (rounds() > 0) split[belt.consume().ordinal()]++;
        if (feedReserveRounds > 0) {
            split[feedReserveType.ordinal()] += feedReserveRounds;
            feedReserveRounds = 0;
            feedReserveType = null;
        }
        return split;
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
        syncBelt(server);
        action(server, CannonAudioPacket.LOAD);
    }

    // An arm can only commit a whole item. Its unused rounds form one FIFO tail.
    boolean loadFromMount(ItemStack offer, boolean simulate) {
        if (offer.getCount() != 1 || feedReserveRounds != 0
                || !(offer.getItem() instanceof CannonSupplyItem supply) || !profile.accepts(supply.type)) return false;
        int offered = CannonSupplyItem.rounds(offer);
        int free = profile.capacity - rounds();
        if (offered <= 0 || free < Math.min(offered, Math.max(1, profile.capacity / 2))) return false;
        if (!simulate) {
            feedReserveRounds = offered - belt.refill(supply.type, offered);
            feedReserveType = feedReserveRounds == 0 ? null : supply.type;
        }
        return true;
    }

    boolean feedFromReserve() {
        if (feedReserveRounds == 0 || rounds() >= profile.capacity) return false;
        feedReserveRounds -= belt.refill(feedReserveType, feedReserveRounds);
        if (feedReserveRounds == 0) feedReserveType = null;
        return true;
    }

    int loadMounted(ItemStack offer, boolean simulate) {
        if (offer.isEmpty() || !(offer.getItem() instanceof CannonSupplyItem supply)
                || !profile.accepts(supply.type)) return 0;
        int offered = CannonSupplyItem.rounds(offer);
        return simulate ? Math.min(offered, profile.capacity - rounds()) : belt.refill(supply.type, offered);
    }

    void mountedLoadSound(ServerLevel server, BlockPos anchor, Entity entity, MountedCannonTransform transform) {
        mountAnchor = anchor;
        mountedAction(server, entity, transform, CannonAudioPacket.LOAD);
    }

    private static Vec3 mountBase(Entity mount) {
        Vec3 base = mount.position();
        return mount instanceof rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity poce
                ? base.add(com.yourname.radaraddon.contraption.weapon.TaovCompanionPose.orbitalShift(poce, 1f))
                : base;
    }

    private void mountedAction(ServerLevel server, Entity mount, MountedCannonTransform transform, int cue) {
        Vec3 local = mountBase(mount).add(0,.5,0).add(transform.rotate(RackVisualShift.offset(this),1));
        boolean yard = VsPhysics.isShipyardBlock(server, mount.blockPosition());
        Object ship = yard ? VsPhysics.shipAt(server, mountAnchor) : null;
        if (yard && ship == null) return;
        Vec3 world = ship == null ? local : VsPhysics.pointToWorld(ship, local, false);
        if (finite(local) && finite(world)) emit(server, cue, anchor(ship, local, world));
    }

    private void action(ServerLevel level, int cue) {
        Object ship = carrier();
        Vec3 local = Vec3.atCenterOf(worldPosition).add(RackVisualShift.offset(this));
        Vec3 world = ship == null ? local : VsPhysics.pointToWorld(ship, local, false);
        if (finite(world)) emit(level, cue, anchor(ship, local, world));
    }

    private static ShipAnchorPoint anchor(Object ship, Vec3 local, Vec3 world) {
        return new ShipAnchorPoint(VsPhysics.shipId(ship), local.x, local.y, local.z, world.x, world.y, world.z);
    }

    private void emit(ServerLevel server, int cue, ShipAnchorPoint source) {
        new CannonAudioPacket(server.dimension().location(), mountAnchor.asLong(), profile, cue, source).broadcast(server);
        if (profile.rapid() && (cue == CannonAudioPacket.FIRE || cue == CannonAudioPacket.SPIN))
            audioSource = source;
    }

    private void quiet(ServerLevel server) {
        if (audioSource == null) return;
        emit(server, CannonAudioPacket.STOP, audioSource);
        audioSource = null;
        lastPulse = -100;
    }

    @Override public boolean triggerEvent(int id, int data) {
        if ((id != 1 && id != 2) || level == null) return super.triggerEvent(id, data);
        if (!level.isClientSide) {
            if (id == 1) queuedVolley = 0;
            return true;
        }
        rotation = drumAngle(0) % 360f;
        lastMotor = level.getGameTime();
        if (id == 1) {
            lastRecoil = lastMotor;
            int before = rounds();
            feed().fire(lastMotor, data);
            // A pending volley already accounted for in a chunk snapshot must not heat twice.
            if (before > rounds()) {
                barrel().fire(lastMotor, before-rounds());
                feedFromReserve();
            }
        } else if (barrel != null) barrel.fire(lastMotor,0);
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
            double u = Math.max(0, elapsed);
            if (u < .35) return recoil.travel() * Math.sin(u * Math.PI / .7);
            double t = Math.min(1, (u - .35) / (recoil.ticks() - .35));
            return recoil.travel() * (1 - t) * (1 - t) * (1 + 2*t);
        }
        double t = elapsed * .5;
        return t < 0 || t >= 1 ? 0 : (1 - t) * (1 - t) * (profile.large() ? 1.4 : profile == AircraftCannonProfile.HMG_127 ? .48 : 1);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, AircraftCannonBlockEntity gun) {
        if (!(level instanceof ServerLevel server) || !VsPhysics.isLiveLevel(level)) return;
        if (gun.feedFromReserve()) {
            gun.setChanged();
            gun.syncBelt(server);
        }
        boolean mounted = VsPhysics.isShipyardBlock(server, pos);
        Direction nose = mounted ? SeatCannonControl.trigger(server, pos) : null;
        // A live seat owns aim. Fixed guns can also read power in their own block grid.
        boolean powered = gun.rounds() > 0 && gun.cooling() == 0
                && (nose != null || (!(gun instanceof BellyTurretCannonBlockEntity)
                && level.hasChunksAt(gun.checkMin, gun.checkMax) && level.hasNeighborSignal(pos)));
        if (gun instanceof BellyTurretCannonBlockEntity turret) {
            turret.updateAim(server, mounted);
            powered &= turret.canFire();
        }
        int heat = gun.heat();
        int planned = gun.cycle.advance(powered, gun.rounds());
        if (heat != gun.heat()) gun.setChanged();
        if (planned > 0) {
            int before = gun.totalRounds();
            gun.fire(server, state, planned, nose, null, 0, null);
            if (gun.totalRounds() == before) {
                gun.quiet(server);
                if (gun.beltDirty) gun.syncBelt(server);
            }
        }
        else if (powered && gun.cycle.spin() > 0) {
            if (gun.barrel != null) gun.barrel.fire(server.getGameTime(),0);
            server.blockEvent(pos, state.getBlock(), 2, 0);
            if (gun.cycle.spin() == 1) gun.action(server, CannonAudioPacket.SPIN);
        } else gun.quiet(server);
        if (gun instanceof BellyTurretCannonBlockEntity turret)
            turret.syncShot(server,gun.cycle.burst(),planned>0 && gun.queuedVolley>0);
        // One checkpoint after release, empty or thermal stop. No inventory packet per shot.
        if (gun.beltDirty && gun.queuedVolley == 0 && (!powered || gun.rounds() == 0 || gun.cooling() > 0)) {
            if (gun.barrel != null) gun.barrel.release(server.getGameTime());
            gun.syncBelt(server);
        }
    }

    // The mount owns the clock, input and block snapshots. Never signal the detached block's old cell.
    int tickMounted(ServerLevel server, Entity entity, BlockPos anchor, boolean held, float extraSpread,
                    MountedCannonTransform transform) {
        mountAnchor = anchor;
        if (this instanceof BellyTurretCannonBlockEntity turret) turret.updateAim(server, false);
        feedFromReserve();
        boolean powered = held && rounds() > 0 && cooling() == 0;
        int planned = cycle.advance(powered, rounds());
        if (planned > 0) {
            int before = totalRounds();
            fire(server, getBlockState(), planned, null, entity, extraSpread, transform);
            int fired = before - totalRounds();
            if (fired > 0) return fired;
        } else if (powered && cycle.spin() > 0) {
            if (barrel != null) barrel.fire(server.getGameTime(), 0);
            if (cycle.spin() == 1) mountedAction(server, entity, transform, CannonAudioPacket.SPIN);
            return -1;
        }
        if (!powered && barrel != null) barrel.release(server.getGameTime());
        quiet(server);
        return 0;
    }

    void stopMounted(ServerLevel server) {
        quiet(server);
    }

    public Vec3 localMuzzle() {
        BlockState state = getBlockState();
        return Vec3.atCenterOf(worldPosition).add(RackVisualShift.offset(this))
                .add(((AircraftCannonBlock)state.getBlock()).muzzleOffset(state));
    }

    private void fire(ServerLevel server, BlockState state, int planned, Direction nose,
                      Entity mount, float extraSpread, MountedCannonTransform transform) {
        Direction facing = state.getValue(AircraftCannonBlock.FACING);
        Vec3 axis = Vec3.atLowerCornerOf(facing.getNormal());
        Vec3 right = Vec3.atLowerCornerOf(IWrenchTunableMount.right(facing).getNormal());
        boolean moving = this instanceof BellyTurretCannonBlockEntity;
        if (this instanceof BellyTurretCannonBlockEntity turret) {
            axis = turret.localBore(1);
            right = turret.localRight(1);
        }
        Vec3 local = localMuzzle();
        Object carrier = mount == null ? carrier() : VsPhysics.shipAt(server, mountAnchor);
        boolean yard = VsPhysics.isShipyardBlock(server, mount == null ? worldPosition : mount.blockPosition());
        if (carrier == null && yard) return;
        Object ship = mount == null || yard ? carrier : null;
        if (mount != null) {
            var pose = CannonPose.mounted(mountBase(mount), local.subtract(Vec3.atLowerCornerOf(worldPosition)),
                    axis, right, transform);
            local = pose.tip();
            axis = pose.forward();
            right = pose.right();
            if (!finite(local) || !finite(axis) || !finite(right)
                    || axis.lengthSqr() < 1e-10 || right.lengthSqr() < 1e-10) return;
        }
        Vec3 up = right.cross(axis);
        Vec3 forward = nose == null ? axis : Vec3.atLowerCornerOf(nose.getNormal());
        Vec3 lateral = nose == null ? right : Vec3.atLowerCornerOf(IWrenchTunableMount.right(nose).getNormal());
        // Only seat fire converges on the nose. Unattended fire follows the barrel even off-centre.
        Vec3 origin = nose == null ? null : center(ship), point = null, source = local;
        var manager = AutocannonBallisticsManager.forLevel(server);
        var traces = new java.util.ArrayList<CannonTracePacket.Trace>(planned);
        long shipId = VsPhysics.shipId(carrier);
        var pilot = mount != null
                ? (mount.getControllingPassenger() instanceof Player player ? player.getUUID() : null)
                : (nose == null ? null : SeatCannonControl.firingPilot(server,shipId));
        double spreadExtra = Float.isFinite(extraSpread) ? Math.max(0, extraSpread) : 0;
        int bores = CannonBores.count(profile), firstBore = sequence % bores;
        int fired = 0;
        for (int i = 0; i < planned; i++) {
            Vec3 muzzle = bores == 1 ? local : local.add(CannonBores.offset(profile, sequence % bores, right, up));
            if (point == null) source = muzzle;
            CannonAmmo type = nextAmmo();
            Vec3 velocity;
            if (this instanceof BellyTurretCannonBlockEntity turret) {
                var launch = mount == null ? turret.launch(ship, 1)
                        : TurretLaunch.from(ship, muzzle, spreadExtra == 0 ? axis : spread(axis, server, spreadExtra),
                                false, type, TurretLaunch.dispersion(server.random, cycle.burst()));
                if (launch==null) break;
                muzzle=launch.muzzle();
                velocity=launch.velocity();
                if (ship==null && carrier!=null) velocity=velocity.add(VsPhysics.pointVelocity(carrier,muzzle).scale(.05));
            } else {
                Vec3 aim = CannonConvergence.direction(origin, muzzle, forward, lateral, convergence);
                if (ship != null) {
                    muzzle = VsPhysics.pointToWorld(ship, muzzle, false);
                    aim = VsPhysics.directionToWorld(ship, aim, false);
                    if (!finite(muzzle) || !finite(aim) || aim.lengthSqr() < 1e-10) break;
                    aim = aim.normalize();
                }
                velocity = spread(aim, server, profile.spread(cycle.burst()+i) + spreadExtra).scale(profile.speed(type))
                        .add(VsPhysics.pointVelocity(carrier, muzzle).scale(.05));
            }
            if (!finite(velocity)) break;
            // A rotary volley shares a launch time. Separate bright heads instead of stacking all three.
            boolean trace = CannonVisuals.of(profile).tracer(sequence) && i==0;
            var shot = manager.launch(muzzle, velocity, shipId, pilot, profile, type, trace);
            if (shot == null) break;
            if (mount != null) shot.ignoreMount(mount.getUUID());
            traces.add(new CannonTracePacket.Trace(shot.getId(), muzzle, velocity, type, trace));
            if (point == null) point = muzzle;
            belt.consume();
            sequence = (sequence + 1) % 84;
            fired++;
        }
        if (fired == 0) return;
        feedFromReserve();
        new CannonTracePacket(server.dimension().location(),profile,traces,server.getGameTime()).broadcast(server);
        cycle.fired(fired);
        if (!profile.thermal()) barrel().fire(server.getGameTime(),fired);
        if (mount == null) {
            setChanged();
            beltVersion = Math.max(beltVersion, server.getGameTime() * 256) + 1;
            queuedVolley = fired;
            beltDirty = true;
            server.blockEvent(worldPosition, state.getBlock(), 1, fired);
        }
        if (profile.sliding() && ship != null) {
            Vec3 noseWorld = VsPhysics.directionToWorld(ship, moving ? axis : forward, false);
            double mass = VsPhysics.mass(ship);
            if (finite(noseWorld) && Double.isFinite(mass) && mass > 0)
                VsPhysics.applyDeltaV(ship, noseWorld.normalize().scale(-Math.min(.028, profile.recoil().impulse() / mass)));
        }
        if (!profile.rapid() || server.getGameTime() - lastPulse >= CannonSoundRules.PULSE_TICKS) {
            emit(server, CannonAudioPacket.FIRE, anchor(ship, source, point));
            lastPulse = server.getGameTime();
        }
        Vec3 worldAxis = ship == null ? axis : VsPhysics.directionToWorld(ship, axis, false);
        Vec3 worldRight = ship == null ? right : VsPhysics.directionToWorld(ship, right, false);
        Vec3 drift = carrier == null ? Vec3.ZERO : VsPhysics.pointVelocity(carrier, point).scale(.05);
        if (finite(worldAxis) && finite(worldRight) && finite(drift))
            new CannonFxPacket(profile, false, anchor(ship, source, point), worldAxis, worldRight, drift, shipId, fired, firstBore)
                    .broadcast(server);
        if (rounds() == 0) {
            if (mount == null) action(server, CannonAudioPacket.EMPTY);
            else mountedAction(server, mount, transform, CannonAudioPacket.EMPTY);
        }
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
