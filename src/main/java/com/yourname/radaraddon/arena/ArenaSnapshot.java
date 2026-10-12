package com.yourname.radaraddon.arena;

import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 客户端大厅同步快照 */
public final class ArenaSnapshot {

    public ArenaState state = ArenaState.OPEN;
    public String hostName = "";
    public int countdownLeft;
    public int matchLeft;
    public String statusLine = "";
    public final List<SlotView> blue = new ArrayList<>();
    public final List<SlotView> red = new ArrayList<>();
    public final List<SlotView> spec = new ArrayList<>();
    public final List<ShipOption> myShips = new ArrayList<>();
    /** TAOV AI 示意图全名列表 */
    public final List<String> aiSchematics = new ArrayList<>();
    public UUID selfId = new UUID(0, 0);
    public ArenaSide selfSide = ArenaSide.NONE;
    public boolean selfReady;
    public UUID selectedShipId = new UUID(0, 0);
    public boolean canStart;
    public boolean inMatch;
    /** 剩余完整度低于该百分比判负 */
    public int loseHpPercent = ArenaConfig.LOSE_HP_DEFAULT;
    /** 服务端开发者模式是否开启 */
    public boolean devToolsEnabled;
    /** 当前玩家是否可用 DEV 单人测 */
    public boolean canUseDev;
    /** 房主或 DEV：可添加 AI 机器人 */
    public boolean canAddAiBot;
    /** PVE：玩家仅 BLUE/SPEC，RED 仅 AI */
    public boolean pveMode;
    /** 是否可切换 PVE（大厅开放且已入座/房主） */
    public boolean canTogglePve;

    public record SlotView(UUID id, String name, boolean ready, String shipName, boolean empty, boolean dead, boolean bot) {
        public void write(FriendlyByteBuf buf) {
            buf.writeBoolean(!empty);
            if (empty) return;
            buf.writeUUID(id == null ? new UUID(0, 0) : id);
            buf.writeUtf(name == null ? "" : name, 32);
            buf.writeBoolean(ready);
            buf.writeUtf(shipName == null ? "" : shipName, 48);
            buf.writeBoolean(dead);
            buf.writeBoolean(bot);
        }

        public static SlotView read(FriendlyByteBuf buf) {
            if (!buf.readBoolean()) return new SlotView(null, "", false, "", true, false, false);
            return new SlotView(buf.readUUID(), buf.readUtf(32), buf.readBoolean(),
                    buf.readUtf(48), false, buf.readBoolean(), buf.readBoolean());
        }
    }

    public record ShipOption(UUID id, String name, int blocks) {
        public void write(FriendlyByteBuf buf) {
            buf.writeUUID(id);
            buf.writeUtf(name == null ? "" : name, 48);
            buf.writeVarInt(blocks);
        }

        public static ShipOption read(FriendlyByteBuf buf) {
            return new ShipOption(buf.readUUID(), buf.readUtf(48), buf.readVarInt());
        }
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeEnum(state);
        buf.writeUtf(hostName, 32);
        buf.writeVarInt(countdownLeft);
        buf.writeVarInt(matchLeft);
        buf.writeUtf(statusLine == null ? "" : statusLine, 120);
        buf.writeUUID(selfId);
        buf.writeEnum(selfSide);
        buf.writeBoolean(selfReady);
        buf.writeUUID(selectedShipId == null ? new UUID(0, 0) : selectedShipId);
        buf.writeBoolean(canStart);
        buf.writeBoolean(inMatch);
        buf.writeVarInt(loseHpPercent);
        buf.writeBoolean(devToolsEnabled);
        buf.writeBoolean(canUseDev);
        buf.writeBoolean(canAddAiBot);
        buf.writeBoolean(pveMode);
        buf.writeBoolean(canTogglePve);
        writeList(buf, blue, ArenaConfig.TEAM_SIZE);
        writeList(buf, red, ArenaConfig.TEAM_SIZE);
        writeList(buf, spec, ArenaConfig.SPEC_SIZE);
        buf.writeVarInt(myShips.size());
        for (ShipOption s : myShips) s.write(buf);
        buf.writeVarInt(aiSchematics.size());
        for (String k : aiSchematics) buf.writeUtf(k == null ? "" : k, 64);
    }

    private static void writeList(FriendlyByteBuf buf, List<SlotView> list, int size) {
        for (int i = 0; i < size; i++) {
            if (i < list.size()) list.get(i).write(buf);
            else new SlotView(null, "", false, "", true, false, false).write(buf);
        }
    }

    public static ArenaSnapshot read(FriendlyByteBuf buf) {
        ArenaSnapshot s = new ArenaSnapshot();
        s.state = buf.readEnum(ArenaState.class);
        s.hostName = buf.readUtf(32);
        s.countdownLeft = buf.readVarInt();
        s.matchLeft = buf.readVarInt();
        s.statusLine = buf.readUtf(120);
        s.selfId = buf.readUUID();
        s.selfSide = buf.readEnum(ArenaSide.class);
        s.selfReady = buf.readBoolean();
        s.selectedShipId = buf.readUUID();
        s.canStart = buf.readBoolean();
        s.inMatch = buf.readBoolean();
        s.loseHpPercent = buf.readVarInt();
        s.devToolsEnabled = buf.readBoolean();
        s.canUseDev = buf.readBoolean();
        s.canAddAiBot = buf.readBoolean();
        s.pveMode = buf.readBoolean();
        s.canTogglePve = buf.readBoolean();
        for (int i = 0; i < ArenaConfig.TEAM_SIZE; i++) s.blue.add(SlotView.read(buf));
        for (int i = 0; i < ArenaConfig.TEAM_SIZE; i++) s.red.add(SlotView.read(buf));
        for (int i = 0; i < ArenaConfig.SPEC_SIZE; i++) s.spec.add(SlotView.read(buf));
        int n = buf.readVarInt();
        for (int i = 0; i < n; i++) s.myShips.add(ShipOption.read(buf));
        int an = buf.readVarInt();
        for (int i = 0; i < an; i++) s.aiSchematics.add(buf.readUtf(64));
        return s;
    }
}
