package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.aps.CiwsVsTargeting;
import com.yourname.radaraddon.thermal.ThermalEmitter;
import com.yourname.radaraddon.thermal.ThermalEmitters;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * Turret state of a campaign vehicle (see {@link CampaignVehicles}). Server: Gepard and T-72 pick and shoot here
 * (they only fight near players, so a loaded chunk is enough); the Tor only points its module at what the campaign
 * tick engages. Client: yaw/pitch smoothing for the renderer. Angles: yaw = atan2(dx, dz) degrees in world space,
 * pitch = degrees above the horizon.
 */
public class CampaignVehicleBlockEntity extends BlockEntity implements ThermalEmitter {
    /** Client-only LOD history. Never saved or sent to the server. */
    public transient int renderLod = -1;
    /** Gepard bursts of GEPARD_BURST ticks, then GEPARD_COOL; the rate is CampaignGepardGun.perTick (gepard_rpm). */
    static final int GEPARD_BURST = 30, GEPARD_COOL = 25;
    static final float GEPARD_SLEW = 7f, T72_SLEW = 1.6f, TOR_SLEW = 4f, SMERCH_SLEW = 1.2f, AIM_TOLERANCE = 3f;
    static final float T72_YAW_STEP = 24f / 20f;
    static final int T72_RELOAD = 160;
    static final float T72_POWER = 2.5f;
    /** Muzzle heights above the root block (model space, blocks). */
    static final double GEPARD_MUZZLE_Y = 2.8, T72_MUZZLE_Y = 1.9, T72_BARREL = 4.6;
    /** Burning wreck: hot for this long, then cools to a warm hulk. */
    static final long WRECK_HOT_TICKS = 3600;

    public float yaw = Float.NaN, pitch;
    public int mask = (1 << CampaignVehicles.TOR_CELLS) - 1;
    public long firedAt = Long.MIN_VALUE / 4, wreckAt = Long.MIN_VALUE / 4;
    /** Client-side smoothed angles for the renderer. */
    public float renderYaw = Float.NaN, renderPitch, prevRenderYaw, prevRenderPitch;

    private CampaignUnit unit;
    private int check, reload, burst, cool, syncCool, barrel;
    private double shotAcc;
    private long keepShip;
    private UUID keepPerson;
    private float sentYaw = Float.NaN, sentPitch;
    private int sentMask = -1;
    private long sentFired;

    public CampaignVehicleBlockEntity(BlockPos pos, BlockState state) {
        super(com.yourname.radaraddon.RadarAddonMod.CAMPAIGN_VEHICLE_BE.get(), pos, state);
    }

    public CampaignKind kind() {
        return getBlockState().getBlock() instanceof CampaignVehicleBlock b ? b.kind : null;
    }

    public boolean wreck() {
        return getBlockState().hasProperty(CampaignVehicleBlock.WRECK) && getBlockState().getValue(CampaignVehicleBlock.WRECK);
    }

    /** Parked turret heading = hull heading. */
    public float hullYaw() {
        return Mth.wrapDegrees(-getBlockState().getValue(CampaignVehicleBlock.FACING).toYRot());
    }

    public static void tick(Level level, BlockPos pos, BlockState state, CampaignVehicleBlockEntity be) {
        if (level.isClientSide) be.clientTick();
        else if (level instanceof ServerLevel sl) be.serverTick(sl);
    }

    private void clientTick() {
        float target = Float.isNaN(yaw) ? hullYaw() : yaw;
        if (Float.isNaN(renderYaw)) renderYaw = target;
        prevRenderYaw = renderYaw;
        prevRenderPitch = renderPitch;
        float yawStep = kind() == CampaignKind.T72 ? T72_YAW_STEP : 8f;
        renderYaw += Mth.clamp(Mth.wrapDegrees(target - renderYaw), -yawStep, yawStep);
        renderPitch += Mth.clamp(pitch - renderPitch, -5f, 5f);
    }

    private void serverTick(ServerLevel l) {
        if (Float.isNaN(yaw)) yaw = hullYaw();
        if (wreck()) return;
        if (--check <= 0) {
            check = 10;
            CampaignUnit u = CampaignProtection.active(l) ? CampaignBases.at(l, worldPosition) : null;
            unit = u != null && u.alive() && CampaignVehicles.vehicle(u.kind) ? u : null;
        }
        if (syncCool > 0) syncCool--;
        if (unit == null || (unit.kind == CampaignKind.GEPARD || unit.kind == CampaignKind.TOR)
                && !CampaignIff.armed(CampaignSavedData.get(l).nodes.get(unit.node))) {
            keepShip = 0;
            keepPerson = null;
            shotAcc = 0;
            slew(hullYaw(), 0, TOR_SLEW);
        } else {
            // if-chain, not an enum switch: a switch on CampaignKind compiles to a synthetic $1 class (tick path, CNF rule).
            CampaignKind k = kind();
            if (k == CampaignKind.TOR) torTick(l);
            else if (k == CampaignKind.GEPARD) gepardTick(l);
            else if (k == CampaignKind.SMERCH) smerchTick(l);
            else if (k == CampaignKind.T72) t72Tick(l);
        }
        if (syncCool == 0 && (Math.abs(Mth.wrapDegrees(yaw - sentYaw)) > .8f || Math.abs(pitch - sentPitch) > .8f
                || mask != sentMask || firedAt != sentFired || Float.isNaN(sentYaw))) {
            sentYaw = yaw; sentPitch = pitch; sentMask = mask; sentFired = firedAt;
            syncCool = 3;
            l.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
        }
    }

    private Vec3 center() {
        return Vec3.atBottomCenterOf(worldPosition);
    }

    private void slew(float wantYaw, float wantPitch, float rate) {
        float yawStep = kind() == CampaignKind.T72 ? T72_YAW_STEP : rate;
        yaw = Mth.wrapDegrees(yaw + Mth.clamp(Mth.wrapDegrees(wantYaw - yaw), -yawStep, yawStep));
        pitch += Mth.clamp(wantPitch - pitch, -rate * .7f, rate * .7f);
    }

    /** Returns true when the turret is on the point. */
    private boolean point(Vec3 from, Vec3 at, float rate) {
        Vec3 d = at.subtract(from);
        float wantYaw = (float) Math.toDegrees(Math.atan2(d.x, d.z));
        float wantPitch = (float) Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
        slew(wantYaw, Mth.clamp(wantPitch, -8f, 85f), rate);
        return Math.abs(Mth.wrapDegrees(wantYaw - yaw)) < AIM_TOLERANCE && Math.abs(Mth.clamp(wantPitch, -8f, 85f) - pitch) < AIM_TOLERANCE;
    }

    private void torTick(ServerLevel l) {
        mask = unit.ammo >= CampaignVehicles.TOR_CELLS ? (1 << CampaignVehicles.TOR_CELLS) - 1 : (1 << Math.max(0, unit.ammo)) - 1;
        CampaignSavedData d = CampaignSavedData.get(l);
        if (unit.hostile != null && d.clock - unit.lastSeen < 100 && unit.lastKnown != null) point(center().add(0, 3, 0), unit.lastKnown, TOR_SLEW);
        else slew(hullYaw(), 0, TOR_SLEW);
    }

    /** Smerch: the launcher turns to the point its salvo is laid on (CampaignMlrs keeps lastKnown/lastSeen), then back over the cab. */
    private void smerchTick(ServerLevel l) {
        CampaignSavedData d = CampaignSavedData.get(l);
        if (d.clock - unit.lastSeen < CampaignMlrs.AIM_HOLD && unit.lastKnown != null && unit.lastKnown.lengthSqr() > 0) {
            Vec3 to = unit.lastKnown.subtract(center());
            slew((float) Math.toDegrees(Math.atan2(to.x, to.z)), 0, SMERCH_SLEW);
        } else slew(hullYaw(), 0, SMERCH_SLEW);
    }

    /** CampaignMlrs: a round just left (muzzle flash for the renderer and the thermal picture). */
    void fired(ServerLevel l) {
        firedAt = l.getGameTime();
    }

    private void gepardTick(ServerLevel l) {
        CampaignSavedData d = CampaignSavedData.get(l);
        double range = d.config.get("gepard_range");
        Vec3 muzzle = center().add(0, GEPARD_MUZZLE_Y, 0);
        CiwsVsTargeting.Aim ship = CampaignCiws.pickShip(l, muzzle, keepShip, range);
        ServerPlayer person = CampaignCiws.pickPerson(l, muzzle, keepPerson, range * .6);
        if (person != null && (ship == null || person.position().distanceTo(muzzle) < ship.dist())) ship = null;
        else person = null;
        keepShip = ship != null ? ship.shipId() : 0L;
        keepPerson = person != null ? person.getUUID() : null;
        if (cool > 0) cool--;
        if (ship == null && person == null) { burst = 0; slew(hullYaw(), 0, GEPARD_SLEW); return; }
        // Lead for the CBC round's flight time; a person on foot is aimed at the chest.
        Vec3 at = ship != null ? ship.pos().add(ship.velTick().scale(muzzle.distanceTo(ship.pos()) / CampaignGepardGun.SPEED))
                : person.position().add(0, 1, 0);
        boolean on = point(muzzle, at, GEPARD_SLEW);
        if (!on || cool > 0 || CampaignGepardGun.friendlyInLine(l, muzzle, at, keepShip)) { shotAcc = 0; return; }
        shotAcc += CampaignGepardGun.perTick(d);
        Vec3 dir = at.subtract(muzzle).normalize();
        Vec3 side = new Vec3(-dir.z, 0, dir.x);
        side = side.lengthSqr() < 1.0e-6 ? new Vec3(1, 0, 0) : side.normalize();
        boolean air = ship != null && ship.aircraft();
        while (shotAcc >= 1.0) {
            shotAcc -= 1.0;
            // the barrels alternate (gun_left / gun_right, 1.4 blocks either side, 3.2 ahead of the turret pivot)
            int gun = barrel++ & 1;
            Vec3 m = muzzle.add(dir.scale(3.2)).add(side.scale(gun == 0 ? -1.4 : 1.4));
            if (!CampaignGepardGun.fire(l, m, at, air, range, unit.contact)) break;
            CampaignGepardGun.effects(l, m, dir);
            firedAt = l.getGameTime();
        }
        burst++;
        if (burst >= GEPARD_BURST) { burst = 0; cool = GEPARD_COOL; }
    }

    private void t72Tick(ServerLevel l) {
        CampaignSavedData d = CampaignSavedData.get(l);
        double range = d.config.get("t72_range");
        Vec3 eye = center().add(0, T72_MUZZLE_Y, 0);
        if (reload > 0) reload--;
        // A tank does not shoot at aircraft (user 10-23): ground/surface hulls only, and no player in the air.
        CiwsVsTargeting.Aim ship = CampaignCiws.pickGround(l, eye, keepShip, range);
        ServerPlayer person = ship == null ? CampaignCiws.pickPerson(l, eye, keepPerson, Math.min(range, 300), true) : null;
        keepShip = ship != null ? ship.shipId() : 0L;
        keepPerson = person != null ? person.getUUID() : null;
        if (ship == null && person == null) { slew(hullYaw(), 0, T72_SLEW); return; }
        Vec3 at = ship != null ? ship.pos() : person.position().add(0, 1, 0);
        boolean on = point(eye, at, T72_SLEW);
        if (!on || reload > 0) return;
        reload = T72_RELOAD + l.random.nextInt(60);
        double dist = eye.distanceTo(at);
        double spread = 1.0 + dist * .015;
        Vec3 aim = at.add(l.random.nextGaussian() * spread, l.random.nextGaussian() * spread * .5, l.random.nextGaussian() * spread);
        Vec3 dir = aim.subtract(eye).normalize();
        Vec3 muzzle = eye.add(dir.scale(T72_BARREL));
        firedAt = l.getGameTime();
        l.sendParticles(ParticleTypes.EXPLOSION, muzzle.x, muzzle.y, muzzle.z, 1, 0, 0, 0, 0);
        l.sendParticles(ParticleTypes.LARGE_SMOKE, muzzle.x, muzzle.y, muzzle.z, 6, .3, .2, .3, .02);
        l.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 3f, .6f);
        // A real CBCMS standard AP shot (user 10-23), aimed with its own drop and the target's lead.
        Vec3 targetVel = ship != null ? ship.velTick().scale(20) : person.getDeltaMovement().scale(20);
        if (CampaignTankGun.fire(l, muzzle, aim, targetVel)) return;
        // Without CBCMS: the old instant hit. A VS hull takes block damage; near a person the shell only wounds.
        Vec3 impact = firstSolid(l, muzzle, aim.add(dir.scale(3)));
        l.explode(null, impact.x, impact.y, impact.z, T72_POWER, ship != null ? Level.ExplosionInteraction.TNT : Level.ExplosionInteraction.NONE);
    }

    /** Shell path: the first solid block on the segment (half-block steps), else the aim point. */
    private static Vec3 firstSolid(ServerLevel l, Vec3 from, Vec3 to) {
        Vec3 d = to.subtract(from);
        int steps = (int) Math.ceil(d.length() * 2);
        for (int i = 1; i <= steps; i++) {
            Vec3 p = from.add(d.scale(i / (double) steps));
            BlockPos b = BlockPos.containing(p);
            if (!l.isLoaded(b)) return p;
            if (!l.getBlockState(b).getCollisionShape(l, b).isEmpty()) return p;
        }
        return to;
    }

    /** CampaignBases.destroy: the vehicle becomes its burning wreck. */
    void markWreck(ServerLevel l) {
        wreckAt = l.getGameTime();
        CampaignGroundView.remember(l, this);
        setChanged();
        l.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }

    @Override
    public int thermalHeat() {
        if (level == null) return 0;
        long now = level.getGameTime();
        if (wreck()) return now - wreckAt < WRECK_HOT_TICKS ? 238 : 120;
        if (now - firedAt < 60) return 232;
        CampaignKind k = kind();
        return k == CampaignKind.TOR ? 188 : k == CampaignKind.GEPARD ? 196 : k == CampaignKind.SMERCH ? 200 : 204;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        ThermalEmitters.loaded(this);
        if (level instanceof ServerLevel l) CampaignGroundView.remember(l, this);
    }

    @Override
    public void setRemoved() {
        ThermalEmitters.removed(this);
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        ThermalEmitters.removed(this);
        super.onChunkUnloaded();
    }

    @Override
    public AABB getRenderBoundingBox() {
        return kind() == CampaignKind.SMERCH ? new AABB(worldPosition).inflate(8, 0, 8).expandTowards(0, 9, 0) : new AABB(worldPosition).inflate(6, 0, 6).expandTowards(0, 6, 0);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (!Float.isNaN(yaw)) tag.putFloat("yaw", yaw);
        tag.putFloat("pitch", pitch);
        tag.putInt("mask", mask);
        tag.putLong("fired", firedAt);
        tag.putLong("wreckAt", wreckAt);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("yaw")) yaw = tag.getFloat("yaw");
        pitch = tag.getFloat("pitch");
        if (tag.contains("mask")) mask = tag.getInt("mask");
        if (tag.contains("fired")) firedAt = tag.getLong("fired");
        if (tag.contains("wreckAt")) wreckAt = tag.getLong("wreckAt");
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
