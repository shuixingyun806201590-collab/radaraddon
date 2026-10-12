package com.yourname.radaraddon.arena;

import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 战后结算数据 */
public final class ArenaMatchResult {

    public ArenaSide winner = ArenaSide.NONE;
    public String reason = "";
    public int durationSec;
    public int loseHpPercent = ArenaConfig.LOSE_HP_DEFAULT;
    public boolean draw;
    public boolean abort;
    public final List<Line> blue = new ArrayList<>();
    public final List<Line> red = new ArrayList<>();

    public record Line(String name, String shipName, int hpPercent, boolean dead) {
        public void write(FriendlyByteBuf buf) {
            buf.writeUtf(name == null ? "" : name, 32);
            buf.writeUtf(shipName == null ? "" : shipName, 48);
            buf.writeVarInt(hpPercent);
            buf.writeBoolean(dead);
        }

        public static Line read(FriendlyByteBuf buf) {
            return new Line(buf.readUtf(32), buf.readUtf(48), buf.readVarInt(), buf.readBoolean());
        }
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeEnum(winner);
        buf.writeUtf(reason == null ? "" : reason, 160);
        buf.writeVarInt(durationSec);
        buf.writeVarInt(loseHpPercent);
        buf.writeBoolean(draw);
        buf.writeBoolean(abort);
        buf.writeVarInt(blue.size());
        for (Line l : blue) l.write(buf);
        buf.writeVarInt(red.size());
        for (Line l : red) l.write(buf);
    }

    public static ArenaMatchResult read(FriendlyByteBuf buf) {
        ArenaMatchResult r = new ArenaMatchResult();
        r.winner = buf.readEnum(ArenaSide.class);
        r.reason = buf.readUtf(160);
        r.durationSec = buf.readVarInt();
        r.loseHpPercent = buf.readVarInt();
        r.draw = buf.readBoolean();
        r.abort = buf.readBoolean();
        int bn = buf.readVarInt();
        for (int i = 0; i < bn; i++) r.blue.add(Line.read(buf));
        int rn = buf.readVarInt();
        for (int i = 0; i < rn; i++) r.red.add(Line.read(buf));
        return r;
    }
}
