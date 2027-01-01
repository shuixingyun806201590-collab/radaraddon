package com.yourname.radaraddon.company.strike;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/** 轰炸计分快照（进行中显示“目前精度”，结算后定格）。 */
public final class StrikeResult {

    public final double delivered;
    public final double credited;
    public final double hitRatio;
    public final double cep;
    public final double cepScore;
    public final double accuracy;
    public final double yieldFactor;
    public final StrikeGrade grade;
    /** 正数发奖金，负数罚款（券），未结算为 0。 */
    public final int payout;
    public final int rep;

    public StrikeResult(double delivered, double credited, double hitRatio, double cep, double cepScore,
                        double accuracy, double yieldFactor, StrikeGrade grade, int payout, int rep) {
        this.delivered = delivered;
        this.credited = credited;
        this.hitRatio = hitRatio;
        this.cep = cep;
        this.cepScore = cepScore;
        this.accuracy = accuracy;
        this.yieldFactor = yieldFactor;
        this.grade = grade == null ? StrikeGrade.NONE : grade;
        this.payout = Math.max(0, payout);
        this.rep = rep;
    }

    public static final StrikeResult EMPTY = new StrikeResult(0, 0, 0, 0, 0, 0, 0, StrikeGrade.NONE, 0, 0);

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putDouble("del", delivered);
        t.putDouble("cred", credited);
        t.putDouble("hr", hitRatio);
        t.putDouble("cep", cep);
        t.putDouble("cs", cepScore);
        t.putDouble("acc", accuracy);
        t.putDouble("yf", yieldFactor);
        t.putString("grade", grade.name());
        t.putInt("pay", payout);
        t.putInt("rep", rep);
        return t;
    }

    public static StrikeResult load(CompoundTag t) {
        if (t == null) return EMPTY;
        StrikeGrade g;
        try {
            g = StrikeGrade.valueOf(t.getString("grade"));
        } catch (IllegalArgumentException e) {
            g = StrikeGrade.NONE;
        }
        return new StrikeResult(t.getDouble("del"), t.getDouble("cred"), t.getDouble("hr"), t.getDouble("cep"),
                t.getDouble("cs"), t.getDouble("acc"), t.getDouble("yf"), g, t.getInt("pay"), t.getInt("rep"));
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeDouble(delivered);
        buf.writeDouble(credited);
        buf.writeDouble(hitRatio);
        buf.writeDouble(cep);
        buf.writeDouble(cepScore);
        buf.writeDouble(accuracy);
        buf.writeDouble(yieldFactor);
        buf.writeEnum(grade);
        buf.writeInt(payout);
        buf.writeInt(rep);
    }

    public static StrikeResult read(FriendlyByteBuf buf) {
        return new StrikeResult(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readEnum(StrikeGrade.class),
                buf.readInt(), buf.readInt());
    }
}
