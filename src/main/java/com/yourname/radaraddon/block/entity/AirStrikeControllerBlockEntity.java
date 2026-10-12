package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.airstrike.Squadron;
import com.yourname.radaraddon.airstrike.SquadronRegistry;
import com.yourname.radaraddon.network.SquadronSyncPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * RTS空袭控制器BlockEntity——简化版
 *
 * - 直接显示300格XZ范围内所有中队（无归属逻辑）
 * - 扫描500格内所有VS Ship作为雷达目标
 * - 每4tick同步
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/block/entity/AirStrikeControllerBlockEntity.java
 */
public class AirStrikeControllerBlockEntity extends BlockEntity {

    private static final int SYNC_INTERVAL = 4;
    private int syncTimer = 0;

    public AirStrikeControllerBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.AIR_STRIKE_CONTROLLER_BE.get(), pos, state);
    }

    public void tick() {
        if (level == null || level.isClientSide || !(level instanceof ServerLevel sl)) return;

        syncTimer++;
        if (syncTimer >= SYNC_INTERVAL) {
            syncTimer = 0;
            syncSquadronData(sl);
        }
    }

    private void syncSquadronData(ServerLevel level) {
        Vec3 myPos = Vec3.atCenterOf(this.getBlockPos());
        double syncRange = 300.0;

        // 1. 收集300格范围内所有中队
        List<Squadron> nearby = new ArrayList<>();
        for (Squadron sq : SquadronRegistry.getAll(level)) {
            if (sq.state == Squadron.State.LOST) continue;
            double dx = sq.runwayWorldPos.x - myPos.x;
            double dz = sq.runwayWorldPos.z - myPos.z;
            if (Math.sqrt(dx * dx + dz * dz) <= syncRange) nearby.add(sq);
        }

        // 2. 构建包（始终发送，即使中队为空也要发scanTargets）
        SquadronSyncPacket packet = new SquadronSyncPacket(this.getBlockPos(), nearby);

        // 3. 扫描VS Ship（500格）
        for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
            long id = VS2ReflectionHelper.getShipId(ship);
            Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
            if (id > 0 && pos.distanceTo(myPos) <= 500.0) {
                packet.scanTargets.add(new long[]{
                        id, (long)(pos.x*100), (long)(pos.y*100), (long)(pos.z*100)});
            }
        }

        // 4. 发送
        for (ServerPlayer player : level.players()) {
            if (player.getPersistentData().getBoolean("rts_mode")) {
                com.yourname.radaraddon.network.RadarAddonNetwork.sendToClient(player, packet);
            } else {
                double pdx = player.getX() - myPos.x, pdz = player.getZ() - myPos.z;
                if (Math.sqrt(pdx*pdx + pdz*pdz) <= syncRange) {
                    com.yourname.radaraddon.network.RadarAddonNetwork.sendToClient(player, packet);
                }
            }
        }
    }

    public int getSquadronCount(ServerLevel sl) {
        Vec3 myPos = Vec3.atCenterOf(this.getBlockPos());
        int count = 0;
        for (Squadron s : SquadronRegistry.getAll(sl)) {
            if (s.state != Squadron.State.LOST) {
                double dx = s.runwayWorldPos.x - myPos.x, dz = s.runwayWorldPos.z - myPos.z;
                if (Math.sqrt(dx*dx + dz*dz) <= 300.0) count++;
            }
        }
        return count;
    }

    public void writeMenuData(net.minecraft.world.inventory.ContainerData data) {
        if (data == null || !(level instanceof ServerLevel sl)) return;
        int count = getSquadronCount(sl);
        data.set(0, count);
        data.set(1, Math.max(0, 6 - count));
    }

    public boolean launchSquadron(UUID id) {
        // 旧羊毛 RTS 起飞已停用；请用航母指挥台
        return false;
    }

    @Override protected void saveAdditional(CompoundTag tag) { super.saveAdditional(tag); }
    @Override public void load(CompoundTag tag) { super.load(tag); }
}
