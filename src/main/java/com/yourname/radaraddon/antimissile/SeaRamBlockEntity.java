package com.yourname.radaraddon.antimissile;

import com.yourname.radaraddon.aps.ApsInterceptorGuidance;
import com.yourname.radaraddon.bread.entity.PortableantimissilemissiletansheEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.combat.IncomingMunitionFilter;
import com.yourname.radaraddon.vs2.VsPhysics;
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
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * SeaRAM turret state: aim (synced for the renderer), launch cooldown, the redstone edge, and (RAM-1) the fire mode, the
 * ECS lease, own intercepts, the ammunition feed and the menu read-outs. A launch turns the box onto the threat, then
 * spawns the bread portable anti-missile interceptor from the next cell's mouth along the box (AmLaunch, the
 * ApsFireControl numbers), locked on that threat. Cooldown 30 ticks = ApsFireControl's per-cell cooldown.
 * <p>
 * Every launch, whoever asks (ECS, own intercept, redstone), passes the same IFF filter as the ECS / APS threat lists
 * (IncomingMunitionFilter → LaunchIdentity.facts + MunitionIffRule): own and allied munitions are never shot at.
 */
public class SeaRamBlockEntity extends BlockEntity implements MenuProvider {
    public static final int COOLDOWN_TICKS = 30;
    /** RAM-1 optional NBT key; absent on blocks saved before RAM-1 (loads as AUTO). */
    public static final String NBT_MODE = "RamMode";
    /** Back to rest after this many idle ticks. */
    private static final int REST_AFTER = 100;
    private float yaw, pitch;
    private int cooldown, idle;
    private boolean powered;
    private SeaRamMode mode = SeaRamMode.AUTO;
    /** ECS lease (runtime only): the console that listed this turret on its last scan, and until when. */
    private long leaseUntil;
    @Nullable private BlockPos ecsConsole;
    /** Last attempt read-outs (runtime only). */
    private int lastResult = SeaRamControl.R_NONE, lastSource = SeaRamControl.S_NONE;
    private long lastShotTick = Long.MIN_VALUE;
    private int lastTargetDist = -1;
    private float lastTargetYaw;
    @Nullable private UUID lastThreat;
    private int lastInterceptor;
    private final SeaRamAmmoHandler feed = new SeaRamAmmoHandler(this);
    private LazyOptional<IItemHandler> feedCap = LazyOptional.of(() -> feed);
    private final SeaRamMenuData menuData = new SeaRamMenuData(this);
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

    /** The one round this turret takes: the bread portable anti-missile missile (what breaking the block returns). */
    public static boolean isAmmo(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.is(MianbaosModernwarfareModItems.PORTABLEANTIMISSILEMISSILE.get());
    }

    public static ItemStack ammoStack(int n) {
        return new ItemStack(MianbaosModernwarfareModItems.PORTABLEANTIMISSILEMISSILE.get(), n);
    }

    public float[] clientAim() { return shown; }
    public long clientAimAt() { return shownAt; }
    public void clientAim(float[] s, long at) { shown[0] = s[0]; shown[1] = s[1]; shownAt = at; }

    public float yaw() { return yaw; }
    public float pitch() { return pitch; }
    public int cooldown() { return cooldown; }
    public int ammo() { return getBlockState().getValue(SeaRamBlock.AMMO); }
    public SeaRamMode mode() { return mode; }
    public boolean redstonePowered() { return powered; }
    public int lastResult() { return lastResult; }
    public int lastSource() { return lastSource; }
    public int lastTargetDist() { return lastTargetDist; }
    public float lastTargetYaw() { return lastTargetYaw; }
    public long lastShotTick() { return lastShotTick; }
    public long leaseUntil() { return leaseUntil; }
    @Nullable public BlockPos ecsConsole() { return ecsHeld() ? ecsConsole : null; }

    private long now() { return level == null ? 0L : level.getGameTime(); }

    // ------------------------------------------------------------------ mode / ECS lease

    public void setMode(SeaRamMode m) {
        if (m == null || m == mode) return;
        mode = m;
        if (!SeaRamControl.ecsAccepts(m)) { leaseUntil = 0; ecsConsole = null; }
        setChanged();
    }

    /** ECS may list / fire this turret in its current mode. */
    public boolean ecsAccepts() { return SeaRamControl.ecsAccepts(mode); }

    public boolean ecsHeld() { return SeaRamControl.leased(now(), leaseUntil); }

    /** An ECS scan listed this turret: it is that station's for the next {@link SeaRamControl#LEASE_TICKS}. */
    public void notifyEcs(BlockPos console) {
        if (!ecsAccepts() || console == null) return;
        leaseUntil = now() + SeaRamControl.LEASE_TICKS;
        ecsConsole = console.immutable();
    }

    /** The station released its weapons (ECS off, no radar): back to the turret's own mode on the next tick. */
    public void releaseEcs(BlockPos console) {
        if (ecsConsole == null || console == null || ecsConsole.equals(console)) {
            leaseUntil = 0;
            ecsConsole = null;
        }
    }

    // ------------------------------------------------------------------ tick

    public static void tick(Level level, BlockPos pos, BlockState state, SeaRamBlockEntity be) {
        if (be.cooldown > 0) be.cooldown--;
        if (++be.idle == REST_AFTER && (be.yaw != restYaw(state) || be.pitch != 0)) {
            be.yaw = restYaw(state);
            be.pitch = 0;
            be.sync();
        }
        if (!(level instanceof ServerLevel sl)) return;
        long now = sl.getGameTime();
        boolean leased = SeaRamControl.leased(now, be.leaseUntil);
        if (!leased) be.ecsConsole = null;
        if (SeaRamControl.autonomous(be.mode, leased)
                && SeaRamControl.autoSearchNow(now, Math.floorMod(pos.asLong(), SeaRamControl.AUTO_SCAN_TICKS), be.ammo(), be.cooldown)) {
            be.autoIntercept(sl);
        }
    }

    /** Own intercept (AUTO, no ECS lease): nearest valid incoming threat in reach, IFF-filtered, shoot-look-shoot. */
    private void autoIntercept(ServerLevel sl) {
        Vec3 centre = centre(sl);
        if (centre == null) return;
        Entity threat = AmLaunch.nearestThreat(sl, getBlockPos(), centre, null);
        if (threat == null) return; // quiet sky: keep the last result on the panel
        boolean same = threat.getUUID().equals(lastThreat);
        Entity prev = lastInterceptor > 0 ? sl.getEntity(lastInterceptor) : null;
        if (SeaRamControl.holdForLastShot(same, prev != null && prev.isAlive())) return;
        fireAt(sl, threat, SeaRamControl.S_AUTO);
    }

    void redstone(boolean on) {
        if (on && !powered && level instanceof ServerLevel sl) {
            if (SeaRamControl.redstoneFires(mode, ecsHeld())) fireAt(sl, null, SeaRamControl.S_REDSTONE);
            else note(SeaRamControl.R_MODE, SeaRamControl.S_REDSTONE);
        }
        powered = on;
    }

    /** The cell the next round leaves from: loaded rounds are the last AMMO cells, fired from cell 0 up. */
    public int nextCell() { return SeaRamGeometry.CELLS - ammo(); }

    /** Feed / right-click: add rounds (the caller already capped them at the free cells). */
    public void addRounds(int n) {
        if (n <= 0 || level == null || level.isClientSide) return;
        int to = Math.min(SeaRamGeometry.CELLS, ammo() + n);
        level.setBlock(getBlockPos(), getBlockState().setValue(SeaRamBlock.AMMO, to), 3);
        setChanged();
    }

    @Nullable
    private Vec3 centre(ServerLevel sl) {
        BlockPos pos = getBlockPos();
        Object ship = VsPhysics.shipAt(sl, pos);
        Vec3 centreLocal = Vec3.atBottomCenterOf(pos).add(0, SeaRamGeometry.PIVOT_Y, 0);
        return ship == null ? centreLocal : VsPhysics.pointToWorld(ship, centreLocal, false);
    }

    @Nullable
    private Entity note(int result, int source) {
        lastResult = result;
        lastSource = source;
        return null;
    }

    /** Pre-RAM-1 entry: an explicit threat is an ECS order, null is a redstone pulse. */
    @Nullable
    public Entity fireAt(ServerLevel sl, @Nullable Entity threat) {
        return fireAt(sl, threat, threat == null ? SeaRamControl.S_REDSTONE : SeaRamControl.S_ECS);
    }

    /**
     * One interceptor at threat (null = nearest valid incoming threat in reach). Returns the interceptor or null (no round,
     * cooling down, no threat, own / allied munition, out of reach, not a live level); the reason stays on the panel.
     */
    @Nullable
    public Entity fireAt(ServerLevel sl, @Nullable Entity threat, int source) {
        if (!VsPhysics.isLiveLevel(sl)) return null;
        if (ammo() <= 0) return note(SeaRamControl.R_NO_AMMO, source);
        if (cooldown > 0) return note(SeaRamControl.R_COOLDOWN, source);
        BlockPos pos = getBlockPos();
        Object ship = VsPhysics.shipAt(sl, pos);
        Vec3 centre = centre(sl);
        if (centre == null) return note(SeaRamControl.R_FAILED, source);
        if (threat == null) {
            threat = AmLaunch.nearestThreat(sl, pos, centre, null);
            if (threat == null) return note(SeaRamControl.R_NO_TARGET, source);
        } else if (IncomingMunitionFilter.ignoreForWarnAndAps(sl, VsPhysics.shipId(ship), centre, threat)) {
            // An ECS order is IFF-checked again here, as ApsEngagementCoordinator.launchVls does for the bread VLS.
            return note(SeaRamControl.R_FRIENDLY, source);
        }
        if (!ApsInterceptorGuidance.isValidThreat(threat)) return note(SeaRamControl.R_NO_TARGET, source);
        if (threat.position().distanceTo(centre) > ApsInterceptorGuidance.seekRange(null, threat)) return note(SeaRamControl.R_OUT_OF_REACH, source);
        Vec3 los = threat.position().subtract(centre);
        Vec3 losLocal = ship == null ? los : VsPhysics.directionToLocal(ship, los, false);
        if (losLocal == null || losLocal.lengthSqr() < 1e-6) return note(SeaRamControl.R_FAILED, source);
        yaw = SeaRamGeometry.yawOf(losLocal);
        pitch = Math.max(SeaRamGeometry.PITCH_MIN, Math.min(SeaRamGeometry.PITCH_MAX, SeaRamGeometry.pitchOf(losLocal)));
        int cell = nextCell();
        Vec3 mouthLocal = Vec3.atBottomCenterOf(pos).add(SeaRamGeometry.mouth(cell, yaw, pitch));
        Vec3 dirLocal = SeaRamGeometry.direction(yaw, pitch);
        Vec3 from = ship == null ? mouthLocal : VsPhysics.pointToWorld(ship, mouthLocal, false);
        Vec3 dir = ship == null ? dirLocal : VsPhysics.directionToWorld(ship, dirLocal, false);
        if (from == null || dir == null) return note(SeaRamControl.R_FAILED, source);
        PortableantimissilemissiletansheEntity arrow = new PortableantimissilemissiletansheEntity(
                MianbaosModernwarfareModEntities.PORTABLEANTIMISSILEMISSILETANSHE.get(), sl);
        ApsInterceptorGuidance.tagLock(arrow, threat);
        if (!AmLaunch.spawn(sl, arrow, pos, from, dir)) return note(SeaRamControl.R_FAILED, source);
        cooldown = COOLDOWN_TICKS;
        idle = 0;
        lastThreat = threat.getUUID();
        lastInterceptor = arrow.getId();
        lastTargetDist = (int) Math.round(los.length());
        lastTargetYaw = yaw;
        lastShotTick = sl.getGameTime();
        note(SeaRamControl.R_LAUNCHED, source);
        sl.setBlock(pos, getBlockState().setValue(SeaRamBlock.AMMO, ammo() - 1), 3);
        sync();
        return arrow;
    }

    private void sync() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    // ------------------------------------------------------------------ menu / capability / NBT

    public SeaRamMenuData menuData() { return menuData; }

    @Override
    public @NotNull Component getDisplayName() { return Component.translatable("block.radaraddon.searam"); }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, @NotNull Inventory inv, @NotNull Player player) {
        return new SeaRamMenu(id, inv, worldPosition, menuData);
    }

    /** Feed from the sides and the bottom; the top is the turret. */
    @Override
    public @NotNull <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ITEM_HANDLER && side != Direction.UP) return feedCap.cast();
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        feedCap.invalidate();
    }

    @Override
    public void reviveCaps() {
        super.reviveCaps();
        feedCap = LazyOptional.of(() -> feed);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putFloat("Yaw", yaw);
        tag.putFloat("Pitch", pitch);
        tag.putByte(NBT_MODE, (byte) mode.code);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("Yaw")) yaw = tag.getFloat("Yaw");
        pitch = tag.getFloat("Pitch");
        mode = tag.contains(NBT_MODE) ? SeaRamMode.fromCode(tag.getByte(NBT_MODE)) : SeaRamMode.AUTO;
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
