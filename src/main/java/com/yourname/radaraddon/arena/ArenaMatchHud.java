package com.yourname.radaraddon.arena;

import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 赛中 HUD / 观战台同步数据 */
public final class ArenaMatchHud {

    public ArenaState state = ArenaState.OPEN;
    public boolean devMatch;
    public boolean spectatorView;
    public ArenaSide selfSide = ArenaSide.NONE;
    public int matchLeftSec;
    public int countdownSec;
    public int intelRefreshInSec;
    public boolean intelReady;
    public String statusLine = "";

    public String selfShipName = "";
    public int selfBlocks;
    public int selfInitial = 1;
    public byte[] selfPreview = emptyPreview();
    public int selfDisconnectSec;

    public boolean hasEnemyIntel;
    public int enemyIntelX;
    public int enemyIntelZ;
    public int enemyBearingDeg;
    public int enemyDistApprox;
    public String enemySummary = "";
    /** 判负线百分比 10~50 */
    public int loseHpPercent = ArenaConfig.LOSE_HP_DEFAULT;

    public final List<FighterCard> blue = new ArrayList<>();
    public final List<FighterCard> red = new ArrayList<>();

    public record FighterCard(UUID id, String name, String shipName, boolean dead,
                              int blocks, int initial, int x, int z, boolean exact,
                              byte[] previewTop) {
        public void write(FriendlyByteBuf buf) {
            buf.writeUUID(id == null ? new UUID(0, 0) : id);
            buf.writeUtf(name == null ? "" : name, 32);
            buf.writeUtf(shipName == null ? "" : shipName, 48);
            buf.writeBoolean(dead);
            buf.writeVarInt(blocks);
            buf.writeVarInt(Math.max(1, initial));
            buf.writeVarInt(x);
            buf.writeVarInt(z);
            buf.writeBoolean(exact);
            writePreview(buf, previewTop);
        }

        public static FighterCard read(FriendlyByteBuf buf) {
            return new FighterCard(buf.readUUID(), buf.readUtf(32), buf.readUtf(48),
                    buf.readBoolean(), buf.readVarInt(), buf.readVarInt(),
                    buf.readVarInt(), buf.readVarInt(), buf.readBoolean(),
                    readPreview(buf));
        }

        public float hpRatio() {
            if (initial <= 0) return 0f;
            return Math.min(1f, Math.max(0f, blocks / (float) initial));
        }
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeEnum(state);
        buf.writeBoolean(devMatch);
        buf.writeBoolean(spectatorView);
        buf.writeEnum(selfSide);
        buf.writeVarInt(matchLeftSec);
        buf.writeVarInt(countdownSec);
        buf.writeVarInt(intelRefreshInSec);
        buf.writeBoolean(intelReady);
        buf.writeUtf(statusLine == null ? "" : statusLine, 120);
        buf.writeUtf(selfShipName == null ? "" : selfShipName, 48);
        buf.writeVarInt(selfBlocks);
        buf.writeVarInt(Math.max(1, selfInitial));
        writePreview(buf, selfPreview);
        buf.writeVarInt(selfDisconnectSec);
        buf.writeBoolean(hasEnemyIntel);
        buf.writeVarInt(enemyIntelX);
        buf.writeVarInt(enemyIntelZ);
        buf.writeVarInt(enemyBearingDeg);
        buf.writeVarInt(enemyDistApprox);
        buf.writeUtf(enemySummary == null ? "" : enemySummary, 80);
        buf.writeVarInt(Math.max(ArenaConfig.LOSE_HP_MIN, Math.min(ArenaConfig.LOSE_HP_MAX, loseHpPercent)));
        buf.writeVarInt(blue.size());
        for (FighterCard c : blue) c.write(buf);
        buf.writeVarInt(red.size());
        for (FighterCard c : red) c.write(buf);
    }

    public static ArenaMatchHud read(FriendlyByteBuf buf) {
        ArenaMatchHud h = new ArenaMatchHud();
        h.state = buf.readEnum(ArenaState.class);
        h.devMatch = buf.readBoolean();
        h.spectatorView = buf.readBoolean();
        h.selfSide = buf.readEnum(ArenaSide.class);
        h.matchLeftSec = buf.readVarInt();
        h.countdownSec = buf.readVarInt();
        h.intelRefreshInSec = buf.readVarInt();
        h.intelReady = buf.readBoolean();
        h.statusLine = buf.readUtf(120);
        h.selfShipName = buf.readUtf(48);
        h.selfBlocks = buf.readVarInt();
        h.selfInitial = Math.max(1, buf.readVarInt());
        h.selfPreview = readPreview(buf);
        h.selfDisconnectSec = buf.readVarInt();
        h.hasEnemyIntel = buf.readBoolean();
        h.enemyIntelX = buf.readVarInt();
        h.enemyIntelZ = buf.readVarInt();
        h.enemyBearingDeg = buf.readVarInt();
        h.enemyDistApprox = buf.readVarInt();
        h.enemySummary = buf.readUtf(80);
        h.loseHpPercent = buf.readVarInt();
        int bn = buf.readVarInt();
        for (int i = 0; i < bn; i++) h.blue.add(FighterCard.read(buf));
        int rn = buf.readVarInt();
        for (int i = 0; i < rn; i++) h.red.add(FighterCard.read(buf));
        return h;
    }

    public float selfHpRatio() {
        if (selfInitial <= 0) return 0f;
        return Math.min(1f, Math.max(0f, selfBlocks / (float) selfInitial));
    }

    private static byte[] emptyPreview() {
        return new byte[AircraftBlueprint.PREVIEW_BYTES];
    }

    private static void writePreview(FriendlyByteBuf buf, byte[] bits) {
        byte[] b = bits != null && bits.length == AircraftBlueprint.PREVIEW_BYTES ? bits : emptyPreview();
        buf.writeByteArray(b);
    }

    private static byte[] readPreview(FriendlyByteBuf buf) {
        byte[] b = buf.readByteArray(AircraftBlueprint.PREVIEW_BYTES + 8);
        if (b.length != AircraftBlueprint.PREVIEW_BYTES) return emptyPreview();
        return b;
    }
}
