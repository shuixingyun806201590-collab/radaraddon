package com.yourname.radaraddon.arena;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** 大厅席位 / 参赛者运行时数据 */
public final class ArenaParticipant {

    public final UUID playerId;
    public String name = "?";
    public ArenaSide side = ArenaSide.NONE;
    public int slotIndex = -1;
    public boolean ready;
    public UUID shipStorageId;
    public String shipName = "";
    public long shipEntityId;
    public int initialBlocks;
    public int currentBlocks;
    public byte[] previewTop;
    public double shipX;
    public double shipZ;
    public boolean dead;
    public boolean disconnected;
    public int disconnectTicks;
    public boolean isDevBot;
    /** TAOV AI 示意图全名，如 taov_core-decisive；非空则开战走 AI 池生成 */
    public String aiSchematicKey;
    public CompoundTag inventorySnapshot;
    public GameType previousGameMode = GameType.SURVIVAL;
    public Vec3 returnPos;
    public String returnDim;
    public float returnYRot;
    public float returnXRot;
    /** 部署时采样的船坞方块坐标（asLong），用于 O(n) 血量统计 */
    public long[] trackedBlockKeys;

    public ArenaParticipant(UUID playerId) {
        this.playerId = playerId == null ? UUID.randomUUID() : playerId;
    }

    public boolean isFighter() {
        return side == ArenaSide.BLUE || side == ArenaSide.RED;
    }
}
