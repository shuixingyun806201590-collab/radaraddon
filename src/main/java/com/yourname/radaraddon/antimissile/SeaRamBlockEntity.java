package com.yourname.radaraddon.antimissile;

import com.yourname.radaraddon.aps.ApsInterceptorGuidance;
import com.yourname.radaraddon.bread.entity.PortableantimissilemissiletansheEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * SeaRAM turret state: aim (synced for the renderer), launch cooldown and the redstone edge. A launch turns the box onto the
 * threat, then spawns the bread portable anti-missile interceptor from the next cell's mouth along the box (AmLaunch, the
 * ApsFireControl numbers), locked on that threat. Cooldown 30 ticks = ApsFireControl's per-cell cooldown.
 */
public class SeaRamBlockEntity extends BlockEntity {
    public static final int COOLDOWN_TICKS = 30;
    /** Back to rest after this many idle ticks. */
    private static final int REST_AFTER = 100;
    private float yaw, pitch;
    private int cooldown, idle;
    private boolean powered;
    /** Client renderer slew state (SeaRamTurn, CIWS rates 8 / 6 degrees per tick). */
    private final float[] shown = {Float.NaN, 0f};
    private long shownAt;

    public SeaRamBlockEntity(BlockPos pos, BlockState state) {
        super(AmRegistry.SEARAM_BE.get(), pos, state);
        yaw = restYaw(state);
    }

    public static float restYaw(BlockState state) {
        Direction d = state.hasProperty(SeaRamBlock.FACING) ? state.getValue(SeaRamBlock.FACING) : Direction.NORTH;
        return switch (d) { case SOUTH -> 0f; case WEST -> 90f; case EAST -> -90f; default -> 180f; };
    }

    public float[] clientAim() { return shown; }
    public long clientAimAt() { return shownAt; }
    public void clientAim(float[] s, long at) { shown[0] = s[0]; shown[1] = s[1]; shownAt = at; }

    public float yaw() { return yaw; }
    public float pitch() { return pitch; }
    public int cooldown() { return cooldown; }
    public int ammo() { return getBlockState().getValue(SeaRamBlock.AMMO); }

    public static void tick(Level level, BlockPos pos, BlockState state, SeaRamBlockEntity be) {
        if (be.cooldown > 0) be.cooldown--;
        if (++be.idle == REST_AFTER && (be.yaw != restYaw(state) || be.pitch != 0)) {
            be.yaw = restYaw(state);
            be.pitch = 0;
            be.sync();
        }
    }

    void redstone(boolean on) {
        if (on && !powered && level instanceof ServerLevel sl) fireAt(sl, null);
        powered = on;
    }

    /** The cell the next round leaves from: loaded rounds are the last AMMO cells, fired from cell 0 up. */
    public int nextCell() { return SeaRamGeometry.CELLS - ammo(); }

    /**
     * One interceptor at threat (null = nearest valid incoming threat in reach). Returns the interceptor or null (no round,
     * cooling down, no threat, not a live level).
     */
    @Nullable
    public Entity fireAt(ServerLevel sl, @Nullable Entity threat) {
        if (!VsPhysics.isLiveLevel(sl) || cooldown > 0 || ammo() <= 0) return null;
        BlockPos pos = getBlockPos();
        Object ship = VsPhysics.shipAt(sl, pos);
        Vec3 centreLocal = Vec3.atBottomCenterOf(pos).add(0, SeaRamGeometry.PIVOT_Y, 0);
        Vec3 centre = ship == null ? centreLocal : VsPhysics.pointToWorld(ship, centreLocal, false);
        if (centre == null) return null;
        PortableantimissilemissiletansheEntity arrow = new PortableantimissilemissiletansheEntity(
                MianbaosModernwarfareModEntities.PORTABLEANTIMISSILEMISSILETANSHE.get(), sl);
        if (threat == null) threat = AmLaunch.nearestThreat(sl, pos, centre, arrow);
        if (!ApsInterceptorGuidance.isValidThreat(threat) || threat.position().distanceTo(centre) > ApsInterceptorGuidance.seekRange(arrow, threat)) return null;
        Vec3 los = threat.position().subtract(centre);
        Vec3 losLocal = ship == null ? los : VsPhysics.directionToLocal(ship, los, false);
        if (losLocal == null || losLocal.lengthSqr() < 1e-6) return null;
        yaw = SeaRamGeometry.yawOf(losLocal);
        pitch = Math.max(SeaRamGeometry.PITCH_MIN, Math.min(SeaRamGeometry.PITCH_MAX, SeaRamGeometry.pitchOf(losLocal)));
        int cell = nextCell();
        Vec3 mouthLocal = Vec3.atBottomCenterOf(pos).add(SeaRamGeometry.mouth(cell, yaw, pitch));
        Vec3 dirLocal = SeaRamGeometry.direction(yaw, pitch);
        Vec3 from = ship == null ? mouthLocal : VsPhysics.pointToWorld(ship, mouthLocal, false);
        Vec3 dir = ship == null ? dirLocal : VsPhysics.directionToWorld(ship, dirLocal, false);
        if (from == null || dir == null) return null;
        ApsInterceptorGuidance.tagLock(arrow, threat);
        if (!AmLaunch.spawn(sl, arrow, pos, from, dir)) return null;
        cooldown = COOLDOWN_TICKS;
        idle = 0;
        sl.setBlock(pos, getBlockState().setValue(SeaRamBlock.AMMO, ammo() - 1), 3);
        sync();
        return arrow;
    }

    private void sync() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putFloat("Yaw", yaw);
        tag.putFloat("Pitch", pitch);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("Yaw")) yaw = tag.getFloat("Yaw");
        pitch = tag.getFloat("Pitch");
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = super.getUpdateTag();
        tag.putFloat("Yaw", yaw);
        tag.putFloat("Pitch", pitch);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    @Override
    public AABB getRenderBoundingBox() { return new AABB(worldPosition).inflate(3); }
}
