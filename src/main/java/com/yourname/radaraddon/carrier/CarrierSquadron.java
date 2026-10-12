package com.yourname.radaraddon.carrier;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * 舰载机中队槽：起飞前可编辑人数/挂载/引信；起飞后绑定飞机，按队下令。
 */
public final class CarrierSquadron {

    public static final int MAX = 4;

    /** 0甲板待命 1升空盘旋 2出击 3召回/进场 4周转冷却 */
    public static final int ST_READY = 0;
    public static final int ST_AIR = 1;
    public static final int ST_ATTACK = 2;
    public static final int ST_RECALL = 3;
    public static final int ST_COOL = 4;

    public int id = 1;
    public int size = 2;
    public String bombKind = CarrierConfig.BOMB_HE;
    public int fuzeMode = CarrierConfig.FUZE_IMPACT;

    /** 运行时（由 session 填充后同步客户端） */
    public int status = ST_READY;
    public int liveCount;
    public int readyCount;
    public int coolCount;
    /** 机上弹药合计 / 上限（每机 2 弹） */
    public int ammoLoaded;
    public int ammoMax;

    public CarrierSquadron() {}

    public CarrierSquadron(int id, int size, String bombKind, int fuzeMode) {
        this.id = id;
        this.size = Math.max(1, Math.min(8, size));
        this.bombKind = CarrierConfig.normalizeBombKind(bombKind);
        this.fuzeMode = fuzeMode == CarrierConfig.FUZE_TIMED ? CarrierConfig.FUZE_TIMED : CarrierConfig.FUZE_IMPACT;
    }

    public boolean isAphe() {
        return CarrierConfig.BOMB_APHE.equals(CarrierConfig.normalizeBombKind(bombKind));
    }

    public boolean isTorpedo() {
        return CarrierConfig.isTorpedo(bombKind);
    }

    public boolean isGun() {
        return CarrierConfig.isGun(bombKind);
    }

    public boolean isTimedFuze() {
        return fuzeMode == CarrierConfig.FUZE_TIMED;
    }

    public void writeSync(FriendlyByteBuf buf) {
        buf.writeVarInt(id);
        buf.writeVarInt(size);
        // 0=HE 1=AP 2=鱼雷 3=机炮
        int kindCode = isGun() ? 3 : (isTorpedo() ? 2 : (isAphe() ? 1 : 0));
        buf.writeVarInt(kindCode);
        buf.writeBoolean(isTimedFuze());
        buf.writeVarInt(status);
        buf.writeVarInt(liveCount);
        buf.writeVarInt(readyCount);
        buf.writeVarInt(coolCount);
        buf.writeVarInt(ammoLoaded);
        buf.writeVarInt(ammoMax);
    }

    public static CarrierSquadron readSync(FriendlyByteBuf buf) {
        CarrierSquadron s = new CarrierSquadron();
        s.id = buf.readVarInt();
        s.size = buf.readVarInt();
        int kindCode = buf.readVarInt();
        s.bombKind = kindCode == 3 ? CarrierConfig.BOMB_GUN
                : (kindCode == 2 ? CarrierConfig.BOMB_TORPEDO
                : (kindCode == 1 ? CarrierConfig.BOMB_APHE : CarrierConfig.BOMB_HE));
        s.fuzeMode = buf.readBoolean() ? CarrierConfig.FUZE_TIMED : CarrierConfig.FUZE_IMPACT;
        s.status = buf.readVarInt();
        s.liveCount = buf.readVarInt();
        s.readyCount = buf.readVarInt();
        s.coolCount = buf.readVarInt();
        s.ammoLoaded = buf.readVarInt();
        s.ammoMax = buf.readVarInt();
        return s;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putInt("id", id);
        t.putInt("size", size);
        t.putString("bombKind", bombKind);
        t.putInt("fuzeMode", fuzeMode);
        return t;
    }

    public static CarrierSquadron load(CompoundTag t) {
        return new CarrierSquadron(
                t.getInt("id"),
                t.contains("size") ? t.getInt("size") : 2,
                t.contains("bombKind") ? t.getString("bombKind") : CarrierConfig.BOMB_HE,
                t.contains("fuzeMode") ? t.getInt("fuzeMode") : CarrierConfig.FUZE_IMPACT);
    }
}
