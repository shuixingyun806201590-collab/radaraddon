package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.PeriscopeBlock;
import com.yourname.radaraddon.network.ExitPeriscopePacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.UUID;

/**
 * 潜望镜 BE：占用、变焦、桅杆高度（0–20）。
 */
public class PeriscopeBlockEntity extends BlockEntity {

    public static final float MAX_MAST = 20.0f;

    private UUID currentUser = null;
    private float zoomLevel = 1.0f;
    private float mastHeight = 0f;
    /** 镜头头相对 FACING 的水平偏移（度），与进镜 yawOffset 一致 */
    private float lensYaw = 0f;
    /** 相对俯仰偏移（度），与进镜 pitchOffset 一致 */
    private float lensPitch = 0f;
    /** true = lensYaw/Pitch 为相对偏移；false = 旧存档绝对朝向 */
    private boolean lensLookRelative = false;
    private long lastExitTime = 0;
    private static final long EXIT_COOLDOWN_MS = 250;
    private static final double MAX_USE_DIST = 8.0;

    /** 客户端插值 */
    private float clientMastPrev = 0f;
    private float clientMast = 0f;

    public PeriscopeBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.PERISCOPE_ENTITY.get(), pos, state);
    }

    public UUID getUser() {
        return currentUser;
    }

    public boolean setUser(UUID user) {
        if (user != null && System.currentTimeMillis() - lastExitTime < EXIT_COOLDOWN_MS) {
            return false;
        }
        this.currentUser = user;
        if (user == null) {
            lastExitTime = System.currentTimeMillis();
        }
        setChanged();
        sync();
        return true;
    }

    public float getZoomLevel() {
        return zoomLevel;
    }

    public void setZoomLevel(float zoom) {
        this.zoomLevel = Math.max(0.14f, Math.min(1.0f, zoom));
        setChanged();
    }

    public float getMastHeight() {
        return mastHeight;
    }

    public float getLensYaw() {
        return lensYaw;
    }

    public float getLensPitch() {
        return lensPitch;
    }

    public boolean isLensLookRelative() {
        return lensLookRelative;
    }

    public void setLensYaw(float yaw) {
        float next = yaw;
        while (next > 180f) next -= 360f;
        while (next < -180f) next += 360f;
        if (Math.abs(next - lensYaw) < 0.05f && lensLookRelative) return;
        this.lensYaw = next;
        this.lensLookRelative = true;
        setChanged();
        sync(1f); // 朝向变化要让附近客户端看到
    }

    public void setLensPitch(float pitch) {
        float next = Mth.clamp(pitch, -89.5f, 89.5f);
        if (Math.abs(next - lensPitch) < 0.05f && lensLookRelative) return;
        this.lensPitch = next;
        this.lensLookRelative = true;
        setChanged();
        sync(1f);
    }

    /** 一次同步相对偏移 yaw+pitch */
    public void setLensLook(float yaw, float pitch) {
        float ny = yaw;
        while (ny > 180f) ny -= 360f;
        while (ny < -180f) ny += 360f;
        float np = Mth.clamp(pitch, -89.5f, 89.5f);
        boolean changed = !lensLookRelative
                || Math.abs(ny - lensYaw) >= 0.05f
                || Math.abs(np - lensPitch) >= 0.05f;
        if (!changed) return;
        this.lensYaw = ny;
        this.lensPitch = np;
        this.lensLookRelative = true;
        setChanged();
        sync(1f);
    }

    public void setMastHeight(float height) {
        float next = Mth.clamp(height, 0f, MAX_MAST);
        if (Math.abs(next - mastHeight) < 0.001f) return;
        float prev = mastHeight;
        this.mastHeight = next;
        if (level != null && level.isClientSide) {
            clientMastPrev = clientMast;
            clientMast = next;
        }
        setChanged();
        sync(Math.abs(next - prev));
    }

    /** 操作者客户端预测：mastHeight 为目标，clientMast 平滑插值 */
    public void setMastHeightLocal(float target) {
        mastHeight = Mth.clamp(target, 0f, MAX_MAST);
    }

    /** 客户端每 tick 调用，驱动桅杆渲染插值 */
    @OnlyIn(Dist.CLIENT)
    public void tickClientMastSmooth() {
        migrateVerticalFacingClient();
        if (Math.abs(clientMast - mastHeight) < 0.001f) return;
        clientMastPrev = clientMast;
        clientMast = Mth.lerp(0.22f, clientMast, mastHeight);
    }

    @OnlyIn(Dist.CLIENT)
    public void snapClientMast(float height) {
        float h = Mth.clamp(height, 0f, MAX_MAST);
        mastHeight = h;
        clientMastPrev = h;
        clientMast = h;
    }

    @OnlyIn(Dist.CLIENT)
    public float getRenderMastHeight(float partialTick) {
        return Mth.lerp(partialTick, clientMastPrev, clientMast);
    }

    public void onBlockRemoved() {
        if (currentUser != null && level != null && !level.isClientSide) {
            ServerPlayer player = (ServerPlayer) level.getPlayerByUUID(currentUser);
            if (player != null) {
                RadarAddonNetwork.sendToClient(player, new ExitPeriscopePacket());
            }
            currentUser = null;
        }
    }

    private void sync() {
        sync(1f);
    }

    private void sync(float delta) {
        if (level != null && !level.isClientSide && delta >= 0.15f) {
            BlockState st = getBlockState();
            level.sendBlockUpdated(worldPosition, st, st, 3);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (currentUser != null) tag.putUUID("CurrentUser", currentUser);
        tag.putFloat("Zoom", zoomLevel);
        tag.putFloat("Mast", mastHeight);
        tag.putFloat("LensYaw", lensYaw);
        tag.putFloat("LensPitch", lensPitch);
        tag.putBoolean("LensRel", lensLookRelative);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.hasUUID("CurrentUser")) currentUser = tag.getUUID("CurrentUser");
        else currentUser = null;
        if (tag.contains("Zoom")) zoomLevel = tag.getFloat("Zoom");
        if (tag.contains("Mast")) {
            mastHeight = Mth.clamp(tag.getFloat("Mast"), 0f, MAX_MAST);
            clientMast = mastHeight;
            clientMastPrev = mastHeight;
        }
        if (tag.contains("LensYaw")) lensYaw = tag.getFloat("LensYaw");
        if (tag.contains("LensPitch")) lensPitch = Mth.clamp(tag.getFloat("LensPitch"), -89.5f, 89.5f);
        lensLookRelative = tag.contains("LensRel") && tag.getBoolean("LensRel");
        // 竖直 FACING 迁移只走 serverTick / 客户端 tick。
        // 禁止在 common load() 调 @OnlyIn 方法：Forge 会从专用服剥掉该方法，
        // 出库组装潜望镜 BE 时 NoSuchMethodError，整次 RETRIEVE 崩掉。
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = super.getUpdateTag();
        saveAdditional(tag);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public AABB getRenderBoundingBox() {
        double ext = mastHeight + 1.5;
        // 桅杆沿本地 +Y
        return new AABB(worldPosition).expandTowards(0, ext, 0).inflate(0.75);
    }

    /** 旧方块 FACING 可能为竖直轴，迁移为水平 NORTH */
    private static void migrateVerticalFacing(Level level, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof PeriscopeBlock)) return;
        Direction facing = state.getValue(PeriscopeBlock.FACING);
        if (!facing.getAxis().isVertical()) return;
        BlockState fixed = state.setValue(PeriscopeBlock.FACING, Direction.NORTH);
        level.setBlock(pos, fixed, 2);
    }

    @OnlyIn(Dist.CLIENT)
    private void migrateVerticalFacingClient() {
        if (level == null || !level.isClientSide) return;
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof PeriscopeBlock)) return;
        Direction facing = state.getValue(PeriscopeBlock.FACING);
        if (!facing.getAxis().isVertical()) return;
        level.setBlock(worldPosition, state.setValue(PeriscopeBlock.FACING, Direction.NORTH), 2);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, PeriscopeBlockEntity be) {
        if (level.isClientSide) return;

        migrateVerticalFacing(level, pos, state);

        if (be.currentUser == null) return;

        ServerPlayer player = (ServerPlayer) level.getPlayerByUUID(be.currentUser);
        if (player == null || !player.isAlive()) {
            be.currentUser = null;
            be.setChanged();
            be.sync();
            return;
        }

        Vec3 console = worldConsolePos(level, pos);
        if (player.distanceToSqr(console) > MAX_USE_DIST * MAX_USE_DIST) {
            be.currentUser = null;
            be.setChanged();
            be.sync();
            RadarAddonNetwork.sendToClient(player, new ExitPeriscopePacket());
        }
    }

    private static Vec3 worldConsolePos(Level level, BlockPos pos) {
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        if (ship != null) {
            Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(
                    ship, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (w != null) return w;
        }
        return new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
    }
}
