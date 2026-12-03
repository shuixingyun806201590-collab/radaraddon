package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ew.AiGroundEwIndex;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * AI 地面干扰站：原设计无 FE。发射 20s 后冷却 300s；统一 RF 按真实噪声，旧接收机仍支持脚本致盲。
 */
public class AiGroundEwBlockEntity extends BlockEntity {
    private int jamLeft;
    private int coolLeft;
    private long jamVictimShip;

    public AiGroundEwBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.AI_GROUND_EW_BE.get(), pos, state);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, AiGroundEwBlockEntity be) {
        if (!(level instanceof ServerLevel sl)) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        be.serverTick(sl);
    }

    private void serverTick(ServerLevel sl) {
        if (jamLeft > 0) jamLeft--;
        if (coolLeft > 0) coolLeft--;
        if (jamLeft <= 0) jamVictimShip = 0L;
        publishSource(sl);
        if (jamLeft > 0 && jamVictimShip != 0L) {
            AiGroundEwIndex.markJam(sl, jamVictimShip, null, jamLeft);
        }
    }

    private void publishSource(ServerLevel sl) {
        long ship = 0L;
        if (VS2ReflectionHelper.isVS2Present()) {
            Object s = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
            if (s != null) ship = VS2ReflectionHelper.getShipId(s);
        }
        Vec3 world = VsShipCache.getBlockWorldPos(sl, worldPosition);
        AiGroundEwIndex.upsert(sl, worldPosition, world, ship, jamLeft > 0);
    }

    /** This existing AI station has no FE store; jamLeft is its actual active emission lifecycle. */
    public boolean triggerNoise(ServerLevel sl) {
        if (sl == null || (jamLeft <= 0 && coolLeft > 0)) return false;
        if (jamLeft <= 0) beginTransmission(0L);
        publishSource(sl);
        return true;
    }

    public boolean triggerJam(ServerLevel sl, long victimShipId, @Nullable Player actor) {
        if (sl == null) return false;
        if (jamLeft > 0) {
            AiGroundEwIndex.markJam(sl, victimShipId, actor, jamLeft);
            publishSource(sl);
            if (actor != null) {
                actor.displayClientMessage(Component.literal("§c雷达被干扰"), true);
            }
            return true;
        }
        if (coolLeft > 0) return false;
        beginTransmission(victimShipId);
        AiGroundEwIndex.markJam(sl, victimShipId, actor, jamLeft);
        publishSource(sl);
        if (actor != null) {
            actor.displayClientMessage(Component.literal("§c雷达被干扰"), true);
        }
        return true;
    }

    private void beginTransmission(long victimShipId) {
        jamLeft = AiGroundEwIndex.JAM_TICKS;
        coolLeft = AiGroundEwIndex.JAM_TICKS + AiGroundEwIndex.COOL_TICKS;
        jamVictimShip = victimShipId;
        setChanged();
    }

    @Override
    public void setRemoved() {
        if (level instanceof ServerLevel sl) {
            AiGroundEwIndex.remove(sl, worldPosition);
        }
        super.setRemoved();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("jamLeft", jamLeft);
        tag.putInt("coolLeft", coolLeft);
        tag.putLong("jamVic", jamVictimShip);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        jamLeft = Math.max(0, tag.getInt("jamLeft"));
        coolLeft = Math.max(0, tag.getInt("coolLeft"));
        jamVictimShip = tag.getLong("jamVic");
        jamLeft = Mth.clamp(jamLeft, 0, AiGroundEwIndex.JAM_TICKS);
    }
}
