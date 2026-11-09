package com.yourname.radaraddon.company.strike;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 挂在 {@code CompanyContract.strike} 上的轰炸合同状态（NBT 键 {@code strike}，旧档无此键）。
 * 时间全部是主世界游戏 tick（停服不计时）。纯数据 + 纯逻辑，服务端线程改。
 */
public final class StrikeContractData {

    public static final int PHOTO_PENDING = 0, PHOTO_READY = 1, PHOTO_FAILED = 2;

    public final StrikeTarget target;
    public final long startTick;
    public final long deadlineTick;
    public UUID acceptedBy;

    public double delivered;
    public double credited;
    public int hitCount;
    public final List<StrikeHit> hits = new ArrayList<>();
    /** 首次达量的 tick；未达量 -1。 */
    public long reachedTick = -1;

    public boolean settled;
    public StrikeResult result = StrikeResult.EMPTY;
    /** 未交清的罚款（券）。 */
    public int debt;

    public int photoState = PHOTO_PENDING;
    public byte[] photo = new byte[0];
    public boolean photoGiven;

    public StrikeContractData(StrikeTarget target, long startTick, long deadlineTick) {
        if (target == null) throw new IllegalArgumentException("strike target");
        this.target = target;
        this.startTick = startTick;
        this.deadlineTick = deadlineTick;
    }

    public static StrikeContractData start(StrikeTarget target, long now, UUID acceptedBy) {
        StrikeContractData d = new StrikeContractData(target, now, now + StrikeConfig.DURATION_TICKS);
        d.acceptedBy = acceptedBy;
        return d;
    }

    /** 还在收弹：未结算且未到期。 */
    public boolean open(long now) {
        return !settled && now <= deadlineTick;
    }

    /** 照片日期印字：接单那天的游戏日。 */
    public String dateText() {
        return "DAY " + (startTick / 24000L + 1);
    }

    public long remaining(long now) {
        return Math.max(0, deadlineTick - now);
    }

    /**
     * 记一次爆炸。调用方已过滤：维度、炸弹类、成员归属。
     * @return 计入则 true
     */
    public boolean record(double x, double z, double power, long tick) {
        if (!open(tick)) return false;
        if (!Double.isFinite(x) || !Double.isFinite(z) || !Double.isFinite(power) || power <= 0) return false;
        if (!StrikeScoring.inRecordRange(target, x, z)) return false;
        double p = Math.min(power, 1000.0);
        delivered += p;
        credited += p * StrikeScoring.credit(target, x, z);
        hitCount++;
        if (hits.size() < StrikeConfig.MAX_HITS) hits.add(new StrikeHit(x, z, p, tick));
        if (reachedTick < 0 && StrikeScoring.yieldReached(delivered)) reachedTick = tick;
        return true;
    }

    /** 该结算了：到期，或达量后宽限已过。 */
    public boolean due(long now) {
        if (settled) return false;
        if (now >= deadlineTick) return true;
        return reachedTick >= 0 && now >= reachedTick + StrikeConfig.SETTLE_GRACE_TICKS;
    }

    /** 进行中的“目前精度”（不判超时）。 */
    public StrikeResult live() {
        return settled ? result : StrikeScoring.evaluate(target, delivered, credited, hits, false);
    }

    /**
     * 定格结算。{@code abandon} = 玩家放弃：按到期处理（已投照算，没投按超时罚）。
     */
    public StrikeResult settle(long now, boolean abandon) {
        if (settled) return result;
        boolean timedOut = abandon || reachedTick < 0 || now >= deadlineTick;
        result = StrikeScoring.evaluate(target, delivered, credited, hits, timedOut);
        settled = true;
        debt = result.payout < 0 ? -result.payout : 0;
        return result;
    }

    /**
     * 电台领取（纯计算，调用方据此发券/扣券并改合同）。
     * @param balance  玩家背包券余额
     * @param capRoom  今日封顶剩余额度
     */
    public StrikeClaim claim(int balance, int capRoom) {
        if (!settled) return new StrikeClaim(0, 0, debt, false);
        if (result.payout > 0) {
            int give = StrikeConfig.OBEY_DAILY_CAP ? Math.max(0, Math.min(result.payout, capRoom)) : result.payout;
            return new StrikeClaim(give, 0, 0, true);
        }
        int take = Math.max(0, Math.min(debt, balance));
        int left = debt - take;
        return new StrikeClaim(0, take, left, left <= 0);
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.put("t", target.save());
        t.putLong("st", startTick);
        t.putLong("dl", deadlineTick);
        if (acceptedBy != null) t.putUUID("by", acceptedBy);
        t.putDouble("del", delivered);
        t.putDouble("cred", credited);
        t.putInt("hn", hitCount);
        int n = hits.size();
        int[] hx = new int[n], hz = new int[n], hp = new int[n];
        long[] ht = new long[n];
        for (int i = 0; i < n; i++) {
            StrikeHit h = hits.get(i);
            hx[i] = (int) Math.round(h.x * 8);
            hz[i] = (int) Math.round(h.z * 8);
            hp[i] = (int) Math.round(h.power * 100);
            ht[i] = h.tick;
        }
        t.putIntArray("hx", hx);
        t.putIntArray("hz", hz);
        t.putIntArray("hp", hp);
        t.putLongArray("ht", ht);
        t.putLong("rt", reachedTick);
        t.putBoolean("set", settled);
        t.put("res", result.save());
        t.putInt("debt", debt);
        t.putInt("ps", photoState);
        if (photo != null && photo.length > 0) t.putByteArray("photo", photo);
        t.putBoolean("pg", photoGiven);
        return t;
    }

    public static StrikeContractData load(CompoundTag t) {
        if (t == null) return null;
        StrikeTarget target = StrikeTarget.load(t.getCompound("t"));
        if (target == null) return null;
        StrikeContractData d = new StrikeContractData(target, t.getLong("st"), t.getLong("dl"));
        if (t.hasUUID("by")) d.acceptedBy = t.getUUID("by");
        d.delivered = t.getDouble("del");
        d.credited = t.getDouble("cred");
        d.hitCount = t.getInt("hn");
        int[] hx = t.getIntArray("hx"), hz = t.getIntArray("hz"), hp = t.getIntArray("hp");
        long[] ht = t.getLongArray("ht");
        int n = Math.min(Math.min(hx.length, hz.length), Math.min(hp.length, StrikeConfig.MAX_HITS));
        for (int i = 0; i < n; i++) {
            d.hits.add(new StrikeHit(hx[i] / 8.0, hz[i] / 8.0, hp[i] / 100.0, i < ht.length ? ht[i] : 0L));
        }
        d.reachedTick = t.contains("rt") ? t.getLong("rt") : -1;
        d.settled = t.getBoolean("set");
        d.result = StrikeResult.load(t.getCompound("res"));
        d.debt = Math.max(0, t.getInt("debt"));
        d.photoState = t.getInt("ps");
        d.photo = t.getByteArray("photo");
        if (d.photo.length > StrikeConfig.PHOTO_MAX_BYTES) {
            d.photo = new byte[0];
            d.photoState = PHOTO_PENDING;
        }
        d.photoGiven = t.getBoolean("pg");
        return d;
    }

    /** @param withPhoto 带照片字节（轻量同步不带，客户端用缓存） */
    public void write(FriendlyByteBuf buf, boolean withPhoto) {
        target.write(buf);
        buf.writeLong(startTick);
        buf.writeLong(deadlineTick);
        buf.writeDouble(delivered);
        buf.writeDouble(credited);
        buf.writeVarInt(hitCount);
        buf.writeVarInt(hits.size());
        for (StrikeHit h : hits) {
            buf.writeFloat((float) h.x);
            buf.writeFloat((float) h.z);
            buf.writeFloat((float) h.power);
        }
        buf.writeLong(reachedTick);
        buf.writeBoolean(settled);
        result.write(buf);
        buf.writeVarInt(debt);
        buf.writeVarInt(photoState);
        boolean send = withPhoto && photo != null && photo.length > 0;
        buf.writeBoolean(send);
        if (send) buf.writeByteArray(photo);
    }

    public static StrikeContractData read(FriendlyByteBuf buf) {
        StrikeTarget target = StrikeTarget.read(buf);
        StrikeContractData d = new StrikeContractData(target, buf.readLong(), buf.readLong());
        d.delivered = buf.readDouble();
        d.credited = buf.readDouble();
        d.hitCount = buf.readVarInt();
        int n = buf.readVarInt();
        if (n < 0 || n > StrikeConfig.MAX_HITS) throw new IllegalArgumentException("strike hits " + n);
        for (int i = 0; i < n; i++) {
            float x = buf.readFloat(), z = buf.readFloat(), p = buf.readFloat();
            d.hits.add(new StrikeHit(x, z, p, 0L));
        }
        d.reachedTick = buf.readLong();
        d.settled = buf.readBoolean();
        d.result = StrikeResult.read(buf);
        d.debt = buf.readVarInt();
        d.photoState = buf.readVarInt();
        if (buf.readBoolean()) d.photo = buf.readByteArray(StrikeConfig.PHOTO_MAX_BYTES);
        return d;
    }
}
