package com.yourname.radaraddon;

import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.CiwsBlockEntity;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.radionet.TacticalRadioBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;

/** 玩家改码后，看同船已加载设备的码是否还不一致。只读已加载区块里已有的方块实体。 */
public final class IffShipDevices {

    private IffShipDevices() {}

    public static void notifyIfDiffer(ServerLevel level, long ship, int code, @Nullable ServerPlayer player) {
        if (player == null || level == null || ship == 0L) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        if (!othersDiffer(level, ship, code)) return;
        player.sendSystemMessage(Component.literal(
                "§e本船 IFF 已改为 " + String.format(Locale.ROOT, "%04d", code) + "（同船其他设备随之生效）"));
    }

    private static boolean othersDiffer(ServerLevel level, long ship, int code) {
        for (Object value : tickingHolders(level).values()) {
            if (!(value instanceof ChunkHolder holder)) continue;
            LevelChunk chunk = holder.getTickingChunk();
            if (chunk == null) continue;
            for (BlockEntity be : new ArrayList<>(chunk.getBlockEntities().values())) {
                if (be == null || be.isRemoved()) continue;
                int blockCode = readCode(be);
                if (blockCode == Integer.MIN_VALUE || blockCode == code) continue;
                Object vs = VS2ReflectionHelper.getShipManagingPos(level, be.getBlockPos());
                if (vs == null) continue;
                if (VS2ReflectionHelper.getShipId(vs) == ship) return true;
            }
        }
        return false;
    }

    /** ChunkMap.getChunks() is protected. Same visibleChunkMap read as other loaded-chunk scans. */
    private static Map<?, ?> tickingHolders(ServerLevel level) {
        Object chunkMap = level.getChunkSource().chunkMap;
        try {
            Field field = chunkMap.getClass().getDeclaredField("visibleChunkMap");
            field.setAccessible(true);
            Object raw = field.get(chunkMap);
            if (raw instanceof Map<?, ?> map) return map;
            throw new IllegalStateException("visibleChunkMap is not a map");
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("iff loaded-chunk scan", ex);
        }
    }

    private static int readCode(BlockEntity be) {
        if (be instanceof SearchRadarBlockEntity search) return search.getIffCode();
        if (be instanceof TrackingRadarBlockEntity track) return track.getIffCode();
        if (be instanceof CiwsBlockEntity ciws) return ciws.iffCode();
        if (be instanceof AirborneRadarBlockEntity air) return air.getIffCode();
        if (be instanceof TacticalRadioBlockEntity radio) return radio.getIffCode();
        return Integer.MIN_VALUE;
    }
}
