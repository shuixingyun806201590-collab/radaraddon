package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.AirborneRadarBlock;
import com.yourname.radaraddon.block.CoordinateDesignatorBlock;
import com.yourname.radaraddon.block.PeriscopeBlock;
import com.yourname.radaraddon.block.SearchRadarBlock;
import com.yourname.radaraddon.block.SonarBlock;
import com.yourname.radaraddon.block.TrackingRadarBlock;
import com.yourname.radaraddon.display.SensorDisplayMode;
import com.yourname.radaraddon.display.ShipSensorScan;
import com.yourname.radaraddon.display.ShipSensorScanResult;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import com.yourname.radaraddon.radar.SensorTickGate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * 传感器墙屏 BE。多块时仅 master 持有绑定与尺寸；slave 指向 master。
 * 服务器几乎空转，画面全在客户端画。
 */
public class SensorDisplayBlockEntity extends BlockEntity {

    private boolean master = true;
    private int width = 1;
    private int height = 1;
    private int offsetU = 0;
    private int offsetV = 0;
    @Nullable
    private BlockPos masterPos = null;
    @Nullable
    private BlockPos sourcePos = null;
    /** Optional second sensor for SPLIT (typically search + sonar). */
    @Nullable
    private BlockPos secondarySourcePos = null;
    /** 本船潜望镜（OPT 直播） */
    @Nullable
    private BlockPos periscopePos = null;
    private SensorDisplayMode mode = SensorDisplayMode.AUTO;

    public SensorDisplayBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.SENSOR_DISPLAY_ENTITY.get(), pos, state);
    }

    public boolean isMaster() {
        return master;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public int getOffsetU() {
        return offsetU;
    }

    public int getOffsetV() {
        return offsetV;
    }

    @Nullable
    public BlockPos getMasterPos() {
        return master ? worldPosition : masterPos;
    }

    @Nullable
    public BlockPos getSourcePos() {
        SensorDisplayBlockEntity m = resolveMaster();
        return m == null ? sourcePos : m.sourcePos;
    }

    @Nullable
    public BlockPos getSecondarySourcePos() {
        SensorDisplayBlockEntity m = resolveMaster();
        return m == null ? secondarySourcePos : m.secondarySourcePos;
    }

    @Nullable
    public BlockPos getPeriscopePos() {
        SensorDisplayBlockEntity m = resolveMaster();
        return m == null ? periscopePos : m.periscopePos;
    }

    public SensorDisplayMode getMode() {
        SensorDisplayBlockEntity m = resolveMaster();
        return m == null ? mode : m.mode;
    }

    public void setMode(SensorDisplayMode mode) {
        SensorDisplayBlockEntity m = resolveMaster();
        if (m == null) m = this;
        m.mode = mode != null ? mode : SensorDisplayMode.AUTO;
        m.setChanged();
        if (m.level != null) {
            m.level.sendBlockUpdated(m.worldPosition, m.getBlockState(), m.getBlockState(), 3);
        }
    }

    public void setSecondarySource(@Nullable BlockPos secondary) {
        SensorDisplayBlockEntity m = resolveMaster();
        if (m == null) m = this;
        m.secondarySourcePos = secondary == null ? null : secondary.immutable();
        m.setChanged();
        if (m.level != null) {
            m.level.sendBlockUpdated(m.worldPosition, m.getBlockState(), m.getBlockState(), 3);
        }
    }

    public void setPeriscopePos(@Nullable BlockPos peri) {
        SensorDisplayBlockEntity m = resolveMaster();
        if (m == null) m = this;
        m.periscopePos = peri == null ? null : peri.immutable();
        m.setChanged();
        if (m.level != null) {
            m.level.sendBlockUpdated(m.worldPosition, m.getBlockState(), m.getBlockState(), 3);
        }
    }

    public SensorDisplayMode resolveEffectiveMode(Level level) {
        if (com.yourname.radaraddon.block.SensorDisplayBlock.isHudGlass(getBlockState())) {
            return SensorDisplayMode.AIRBORNE;
        }
        SensorDisplayMode requested = getMode();
        SensorDisplayMode nativeMode = inferNativeMode(level);
        if (requested == SensorDisplayMode.AUTO) return nativeMode;
        if (requested == SensorDisplayMode.SPLIT) return SensorDisplayMode.SPLIT;
        if (requested == SensorDisplayMode.PERISCOPE && getPeriscopePos() != null) {
            return SensorDisplayMode.PERISCOPE;
        }
        if (requested == SensorDisplayMode.LASER_POD && getPeriscopePos() != null) {
            return SensorDisplayMode.LASER_POD;
        }
        if (requested == SensorDisplayMode.LASER_POD && hasRole(level, SensorDisplayMode.LASER_POD)) {
            return SensorDisplayMode.LASER_POD;
        }
        if (requested == SensorDisplayMode.DESIGNATOR_SAT && hasRole(level, SensorDisplayMode.DESIGNATOR_SAT)) {
            return SensorDisplayMode.DESIGNATOR_SAT;
        }
        if (requested == SensorDisplayMode.MISSILE_CHASE) {
            return SensorDisplayMode.MISSILE_CHASE;
        }
        if (requested == SensorDisplayMode.THREAT && hasThreatSources(level)) {
            return SensorDisplayMode.THREAT;
        }
        if (compatible(requested, nativeMode)) return requested;
        // 双源：允许切到副源类型（搜索↔声纳）
        if (hasRole(level, requested)) return requested;
        return nativeMode;
    }

    private boolean hasRole(Level level, SensorDisplayMode role) {
        if (level == null) return false;
        if (role == SensorDisplayMode.PERISCOPE) {
            if (getPeriscopePos() != null) return true;
            return ShipSensorScan.scan(level, worldPosition).periscope != null;
        }
        if (role == SensorDisplayMode.LASER_POD) {
            BlockPos p = getPeriscopePos();
            Block pod = blockIfLoaded(level, p);
            if (pod instanceof com.yourname.radaraddon.block.LaserTargetingPodBlock) {
                return true;
            }
            return matchesRole(level, getSourcePos(), SensorDisplayMode.LASER_POD);
        }
        if (role == SensorDisplayMode.DESIGNATOR_SAT) {
            return ShipSensorScan.scan(level, worldPosition).designator != null
                    || matchesRole(level, getSourcePos(), SensorDisplayMode.DESIGNATOR_SAT);
        }
        if (role == SensorDisplayMode.MISSILE_CHASE) return true;
        if (role == SensorDisplayMode.THREAT) return hasThreatSources(level);
        if (matchesRole(level, getSourcePos(), role) || matchesRole(level, getSecondarySourcePos(), role)) {
            return true;
        }
        // 本船扫描：战术电脑跳转不要求事先绑进主/副源
        ShipSensorScanResult ship = ShipSensorScan.scan(level, worldPosition);
        return switch (role) {
            case SEARCH -> ship.search != null;
            case SONAR -> ship.sonar != null;
            case TRACKING -> ship.tracking != null;
            case AIRBORNE -> ship.airborne != null;
            default -> false;
        };
    }

    private boolean hasThreatSources(Level level) {
        if (getPeriscopePos() != null
                || matchesRole(level, getSourcePos(), SensorDisplayMode.SEARCH)
                || matchesRole(level, getSecondarySourcePos(), SensorDisplayMode.SEARCH)
                || matchesRole(level, getSourcePos(), SensorDisplayMode.SONAR)
                || matchesRole(level, getSecondarySourcePos(), SensorDisplayMode.SONAR)
                || matchesRole(level, getSourcePos(), SensorDisplayMode.TRACKING)
                || matchesRole(level, getSecondarySourcePos(), SensorDisplayMode.TRACKING)
                || matchesRole(level, getSourcePos(), SensorDisplayMode.AIRBORNE)
                || matchesRole(level, getSecondarySourcePos(), SensorDisplayMode.AIRBORNE)) {
            return true;
        }
        ShipSensorScanResult ship = ShipSensorScan.scan(level, worldPosition);
        return !ship.isEmpty();
    }

    private static boolean matchesRole(Level level, @Nullable BlockPos pos, SensorDisplayMode role) {
        if (pos == null) return false;
        Block b = blockIfLoaded(level, pos);
        if (b == null) return false;
        return switch (role) {
            case SEARCH -> b instanceof SearchRadarBlock;
            case SONAR -> b instanceof SonarBlock;
            case TRACKING -> b instanceof TrackingRadarBlock;
            case AIRBORNE -> b instanceof AirborneRadarBlock;
            case PERISCOPE -> b instanceof PeriscopeBlock;
            case LASER_POD -> b instanceof com.yourname.radaraddon.block.LaserTargetingPodBlock;
            case DESIGNATOR_SAT -> b instanceof CoordinateDesignatorBlock;
            default -> false;
        };
    }

    private SensorDisplayMode inferNativeMode(Level level) {
        BlockPos src = getSourcePos();
        if (src == null || level == null) {
            return getPeriscopePos() != null ? SensorDisplayMode.PERISCOPE : SensorDisplayMode.SEARCH;
        }
        Block b = blockIfLoaded(level, src);
        if (b == null) {
            return getPeriscopePos() != null ? SensorDisplayMode.PERISCOPE : SensorDisplayMode.SEARCH;
        }
        if (b instanceof SonarBlock) return SensorDisplayMode.SONAR;
        if (b instanceof TrackingRadarBlock) return SensorDisplayMode.TRACKING;
        if (b instanceof AirborneRadarBlock) return SensorDisplayMode.AIRBORNE;
        if (b instanceof PeriscopeBlock) return SensorDisplayMode.PERISCOPE;
        if (b instanceof com.yourname.radaraddon.block.LaserTargetingPodBlock) return SensorDisplayMode.LASER_POD;
        if (b instanceof CoordinateDesignatorBlock) return SensorDisplayMode.DESIGNATOR_SAT;
        if (b instanceof SearchRadarBlock) return SensorDisplayMode.SEARCH;
        return SensorDisplayMode.SEARCH;
    }

    private static boolean compatible(SensorDisplayMode requested, SensorDisplayMode nativeMode) {
        if (requested == SensorDisplayMode.SPLIT) return true;
        return requested == nativeMode;
    }

    @Nullable
    public SensorDisplayBlockEntity resolveMaster() {
        if (master) return this;
        if (masterPos == null || level == null) return null;
        BlockEntity be = ExistingBlockEntities.get(level, masterPos);
        return be instanceof SensorDisplayBlockEntity d ? d : null;
    }

    public void setAsMaster(int w, int h, @Nullable BlockPos source, SensorDisplayMode mode) {
        this.master = true;
        this.width = Math.max(1, w);
        this.height = Math.max(1, h);
        this.offsetU = 0;
        this.offsetV = 0;
        this.masterPos = null;
        if (source != null) this.sourcePos = source.immutable();
        this.mode = mode != null ? mode : SensorDisplayMode.AUTO;
    }

    public void setAsSlave(BlockPos master, int u, int v) {
        this.master = false;
        this.masterPos = master.immutable();
        this.offsetU = u;
        this.offsetV = v;
        this.width = 1;
        this.height = 1;
        // keep source/mode empty on slave; read from master
    }

    public void clearMultiblock() {
        this.master = true;
        this.width = 1;
        this.height = 1;
        this.offsetU = 0;
        this.offsetV = 0;
        this.masterPos = null;
    }

    public void bindSource(@Nullable BlockPos source, SensorDisplayMode mode) {
        SensorDisplayBlockEntity m = resolveMaster();
        if (m == null) m = this;
        m.sourcePos = source == null ? null : source.immutable();
        if (source == null) {
            m.secondarySourcePos = null;
            m.periscopePos = null;
        }
        if (mode != null) m.mode = mode;
        m.setChanged();
        if (m.level != null) {
            m.level.sendBlockUpdated(m.worldPosition, m.getBlockState(), m.getBlockState(), 3);
        }
    }

    public void cycleMode() {
        SensorDisplayBlockEntity m = resolveMaster();
        if (m == null) m = this;
        m.mode = m.mode.next();
        m.setChanged();
        if (m.level != null) {
            m.level.sendBlockUpdated(m.worldPosition, m.getBlockState(), m.getBlockState(), 3);
        }
    }

    /** 服务器轻量：每 40 tick 校验绑定源是否仍存在（未加载区块不 getBlockState）。 */
    public static void serverTick(Level level, BlockPos pos, BlockState state, SensorDisplayBlockEntity be) {
        if (!be.master) return;
        if (level.getGameTime() % 40 != 0) return;
        if (be.sourcePos == null && be.periscopePos == null) return;
        if (!SensorTickGate.shouldRun(level, pos)) return;
        if (be.sourcePos != null) {
            Block b = blockIfLoaded(level, be.sourcePos);
            if (b != null && !(b instanceof SearchRadarBlock || b instanceof SonarBlock
                    || b instanceof TrackingRadarBlock || b instanceof AirborneRadarBlock
                    || b instanceof PeriscopeBlock)) {
                be.sourcePos = null;
                be.secondarySourcePos = null;
                be.setChanged();
                level.sendBlockUpdated(pos, state, state, 3);
            }
        }
        if (be.secondarySourcePos != null) {
            Block sb = blockIfLoaded(level, be.secondarySourcePos);
            if (sb != null && !(sb instanceof SearchRadarBlock || sb instanceof SonarBlock
                    || sb instanceof TrackingRadarBlock || sb instanceof AirborneRadarBlock)) {
                be.secondarySourcePos = null;
                if (be.mode == SensorDisplayMode.SPLIT) be.mode = SensorDisplayMode.AUTO;
                be.setChanged();
                level.sendBlockUpdated(pos, state, state, 3);
            }
        }
        if (be.periscopePos != null) {
            Block pb = blockIfLoaded(level, be.periscopePos);
            if (pb != null && !(pb instanceof PeriscopeBlock)) {
                be.periscopePos = null;
                if (be.mode == SensorDisplayMode.PERISCOPE) be.mode = SensorDisplayMode.AUTO;
                be.setChanged();
                level.sendBlockUpdated(pos, state, state, 3);
            }
        }
    }

    /** 未加载返回 null，调用方不得当作方块已消失。 */
    @Nullable
    private static Block blockIfLoaded(Level level, @Nullable BlockPos at) {
        BlockState st = SensorTickGate.stateIfLoaded(level, at);
        return st == null ? null : st.getBlock();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putBoolean("Master", master);
        tag.putInt("Width", width);
        tag.putInt("Height", height);
        tag.putInt("OffU", offsetU);
        tag.putInt("OffV", offsetV);
        if (masterPos != null) {
            tag.putInt("MX", masterPos.getX());
            tag.putInt("MY", masterPos.getY());
            tag.putInt("MZ", masterPos.getZ());
        }
        if (sourcePos != null) {
            tag.putInt("SX", sourcePos.getX());
            tag.putInt("SY", sourcePos.getY());
            tag.putInt("SZ", sourcePos.getZ());
        }
        if (secondarySourcePos != null) {
            tag.putInt("S2X", secondarySourcePos.getX());
            tag.putInt("S2Y", secondarySourcePos.getY());
            tag.putInt("S2Z", secondarySourcePos.getZ());
        }
        if (periscopePos != null) {
            tag.putInt("PX", periscopePos.getX());
            tag.putInt("PY", periscopePos.getY());
            tag.putInt("PZ", periscopePos.getZ());
        }
        tag.putString("Mode", mode.getSerializedName());
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        master = !tag.contains("Master") || tag.getBoolean("Master");
        width = Math.max(1, tag.getInt("Width"));
        height = Math.max(1, tag.getInt("Height"));
        offsetU = tag.getInt("OffU");
        offsetV = tag.getInt("OffV");
        if (tag.contains("MX")) {
            masterPos = new BlockPos(tag.getInt("MX"), tag.getInt("MY"), tag.getInt("MZ"));
        } else {
            masterPos = null;
        }
        if (tag.contains("SX")) {
            sourcePos = new BlockPos(tag.getInt("SX"), tag.getInt("SY"), tag.getInt("SZ"));
        } else {
            sourcePos = null;
        }
        if (tag.contains("S2X")) {
            secondarySourcePos = new BlockPos(tag.getInt("S2X"), tag.getInt("S2Y"), tag.getInt("S2Z"));
        } else {
            secondarySourcePos = null;
        }
        if (tag.contains("PX")) {
            periscopePos = new BlockPos(tag.getInt("PX"), tag.getInt("PY"), tag.getInt("PZ"));
        } else {
            periscopePos = null;
        }
        mode = SensorDisplayMode.fromString(tag.getString("Mode"));
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag);
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag) {
        load(tag);
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public AABB getRenderBoundingBox() {
        if (!master || (width <= 1 && height <= 1)) {
            return new AABB(worldPosition);
        }
        BlockState st = getBlockState();
        if (!(st.getBlock() instanceof com.yourname.radaraddon.block.SensorDisplayBlock)) {
            return new AABB(worldPosition);
        }
        Direction facing = st.getValue(com.yourname.radaraddon.block.SensorDisplayBlock.FACING);
        Direction orientation = st.hasProperty(com.yourname.radaraddon.block.SensorDisplayBlock.ORIENTATION)
                ? st.getValue(com.yourname.radaraddon.block.SensorDisplayBlock.ORIENTATION)
                : Direction.NORTH;
        var ax = com.yourname.radaraddon.display.SensorDisplayLayout.axes(facing, orientation);
        BlockPos far = worldPosition.relative(ax.right(), width - 1).relative(ax.up(), height - 1);
        return new AABB(worldPosition).minmax(new AABB(far)).inflate(0.1);
    }
}
