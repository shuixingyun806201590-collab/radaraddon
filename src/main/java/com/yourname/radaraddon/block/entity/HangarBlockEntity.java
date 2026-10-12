package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.airstrike.Squadron;
import com.yourname.radaraddon.airstrike.SquadronRegistry;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * 机库BlockEntity——资源管理、空间检测、手动创建中队
 *
 * 设计：
 * - 不使用真实容器存储物品，直接用int计数
 * - 玩家通过GUI"补充资源"按钮从背包扣除羊毛填充到这里
 * - 点击"组建中队"按钮手动创建中队（需要满足条件）
 * - 一个机库最多创建一个中队
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/block/entity/HangarBlockEntity.java
 */
public class HangarBlockEntity extends BlockEntity {

    public static final int PLANES_WOOL_COUNT = 10;   // 白色羊毛
    public static final int FUEL_WOOL_COUNT = 60;     // 黑色羊毛
    public static final int AMMO_WOOL_COUNT = 60;     // 黄色羊毛

    // 机库空间检测范围 (Y+1为中心：15×8×4)
    private static final int HANGAR_LENGTH = 15;
    private static final int HANGAR_WIDTH = 8;
    private static final int HANGAR_HEIGHT = 4;

    // 资源计数
    public int planeCount = 0;
    public int fuelCount = 0;
    public int ammoCount = 0;

    // 空间状态
    public boolean spaceValid = false;
    private int checkTimer = 0;

    // 关联中队（null=未创建）
    public UUID boundSquadronId = null;

    public HangarBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.HANGAR_BE.get(), pos, state);
    }

    // ── 每tick ──

    public void serverTick() {
        if (level == null || level.isClientSide) return;

        checkTimer++;
        if (checkTimer >= 40) {
            checkTimer = 0;
            checkSpace();
        }
    }

    // ── 空间检测 ──

    public boolean checkSpace() {
        if (level == null || level.isClientSide) {
            spaceValid = false;
            return false;
        }

        BlockPos center = this.getBlockPos().above();
        int halfL = HANGAR_LENGTH / 2;
        int halfW = HANGAR_WIDTH / 2;
        int startY = center.getY();

        for (int x = -halfL; x <= halfL; x++) {
            for (int z = -halfW; z <= halfW; z++) {
                for (int y = 0; y < HANGAR_HEIGHT; y++) {
                    BlockPos checkPos = new BlockPos(center.getX() + x, startY + y, center.getZ() + z);
                    if (!level.isEmptyBlock(checkPos)) {
                        spaceValid = false;
                        return false;
                    }
                }
            }
        }

        spaceValid = true;
        return true;
    }

    // ── 粒子检测 ──

    public void checkSpaceAndShowParticles(ServerPlayer player) {
        if (level == null || level.isClientSide) return;

        boolean valid = checkSpace();
        BlockPos center = this.getBlockPos().above();
        int halfL = HANGAR_LENGTH / 2;
        int halfW = HANGAR_WIDTH / 2;
        int startY = center.getY();

        org.joml.Vector3f greenColor = new org.joml.Vector3f(0.0f, 1.0f, 0.2f);
        org.joml.Vector3f redColor = new org.joml.Vector3f(1.0f, 0.1f, 0.1f);

        for (int x = -halfL; x <= halfL; x++) {
            for (int z = -halfW; z <= halfW; z++) {
                for (int y = 0; y < HANGAR_HEIGHT; y++) {
                    BlockPos checkPos = new BlockPos(center.getX() + x, startY + y, center.getZ() + z);
                    boolean isEmpty = level.isEmptyBlock(checkPos);

                    if ((x % 5 == 0 && z % 2 == 0 && y == 0) || !isEmpty) {
                        Vec3 particlePos = Vec3.atCenterOf(checkPos);
                        org.joml.Vector3f color = isEmpty ? greenColor : redColor;
                        ((ServerLevel) level).sendParticles(
                                new net.minecraft.core.particles.DustParticleOptions(color, 1.0f),
                                particlePos.x, particlePos.y, particlePos.z,
                                1, 0.2, 0.2, 0.2, 0
                        );
                    }
                }
            }
        }

        if (valid) {
            player.displayClientMessage(Component.literal(
                    "§a机库空间检测通过：15x8x4区域有效"), false);
        } else {
            player.displayClientMessage(Component.literal(
                    "§c机库空间检测失败：存在阻挡方块"), false);
        }
    }

    // ── 资源检查 ──

    public boolean isReadyForLaunch() {
        if (!spaceValid) return false;
        if (planeCount < PLANES_WOOL_COUNT) return false;
        if (fuelCount < FUEL_WOOL_COUNT) return false;
        if (ammoCount < AMMO_WOOL_COUNT) return false;
        return true;
    }

    /** 写入打开中的菜单 ContainerData（服务端 stillValid / 资源操作后调用，自动同步到客户端）。 */
    public void writeMenuData(net.minecraft.world.inventory.ContainerData data) {
        if (data == null) return;
        data.set(0, spaceValid ? 1 : 0);
        data.set(1, planeCount);
        data.set(2, fuelCount);
        data.set(3, ammoCount);
        data.set(4, isReadyForLaunch() ? 1 : 0);
        data.set(5, boundSquadronId != null ? 1 : 0);
    }

    public void consumeResources() {
        planeCount = 0;
        fuelCount = 0;
        ammoCount = 0;
        setChanged();
    }

    // ── 手动创建中队（按钮触发） ──

    /**
     * 手动创建中队
     * @return true=成功
     */
    public boolean createSquadronManually(ServerLevel level, ServerPlayer player) {
        player.displayClientMessage(
                Component.literal("§e[机库] 羊毛中队已停用 → 请用航母指挥台 / 飞机库坞"), false);
        return false;
    }

    // ── 辅助方法 ──

    private BlockPos findNearbyRunway(ServerLevel level, BlockPos center, int range) {
        BlockPos nearest = null;
        double nearestDist = Double.MAX_VALUE;

        for (int x = -range; x <= range; x++) {
            for (int z = -range; z <= range; z++) {
                for (int y = -5; y <= 5; y++) {
                    BlockPos check = center.offset(x, y, z);
                    if (level.getBlockState(check).is(RadarAddonMod.RUNWAY.get())) {
                        double dist = center.distSqr(check);
                        if (dist < nearestDist) {
                            nearestDist = dist;
                            nearest = check;
                        }
                    }
                }
            }
        }
        return nearest;
    }

    private float getRunwayFacing(ServerLevel level, BlockPos runwayPos) {
        var state = level.getBlockState(runwayPos);
        if (state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING)) {
            var facing = state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING);
            return switch (facing) {
                case SOUTH -> 0f;
                case WEST -> 90f;
                case NORTH -> 180f;
                case EAST -> -90f;
                default -> 0f;
            };
        }
        return 0f;
    }

    private long findNearestCarrierShip(ServerLevel level, BlockPos pos) {
        try {
            // 机库在船上时 pos 是船坞坐标，必须转到世界系再和船心比距离
            Vec3 myPos = ShipBlockAccess.blockWorldCenter(level, pos);
            Object selfShip = VS2ReflectionHelper.getShipManagingPos(level, pos);
            if (selfShip != null) {
                long selfId = VS2ReflectionHelper.getShipId(selfShip);
                if (selfId > 0L) return selfId;
            }
            double nearestDist = Double.MAX_VALUE;
            long nearestId = 0;

            for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
                long id = VS2ReflectionHelper.getShipId(ship);
                Vec3 shipPos = VS2ReflectionHelper.getShipPos(ship);
                if (shipPos == null) continue;
                double dist = shipPos.distanceTo(myPos);
                if (dist < nearestDist && dist < 200) {
                    nearestDist = dist;
                    nearestId = id;
                }
            }
            return nearestId;
        } catch (Exception e) {
            return 0;
        }
    }

    private int getAvailableSquadronIndex(ServerLevel level) {
        boolean[] used = new boolean[6];
        for (Squadron s : SquadronRegistry.getAll(level)) {
            if (s.state != Squadron.State.LOST && s.squadronIndex >= 0 && s.squadronIndex < 6) {
                used[s.squadronIndex] = true;
            }
        }
        for (int i = 0; i < 6; i++) {
            if (!used[i]) return i;
        }
        return -1;
    }

    // ── NBT ──

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("plane_count", planeCount);
        tag.putInt("fuel_count", fuelCount);
        tag.putInt("ammo_count", ammoCount);
        tag.putBoolean("space_valid", spaceValid);
        if (boundSquadronId != null) tag.putUUID("squadron_id", boundSquadronId);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        planeCount = tag.getInt("plane_count");
        fuelCount = tag.getInt("fuel_count");
        ammoCount = tag.getInt("ammo_count");
        spaceValid = tag.getBoolean("space_valid");
        if (tag.hasUUID("squadron_id")) boundSquadronId = tag.getUUID("squadron_id");
    }
}
