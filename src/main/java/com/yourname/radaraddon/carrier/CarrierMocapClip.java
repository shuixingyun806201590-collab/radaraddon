package com.yourname.radaraddon.carrier;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.util.Mth;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 烘焙 mocap 轨：沿航迹/侧偏/相对高度 + 姿态。
 * <ul>
 *   <li>攻击：沿「起点→目标」；alt = worldY - targetY</li>
 *   <li>降落：相对机位；along/cross 以停机位为原点（进近 along&lt;0），alt = worldY - parkY</li>
 *   <li>鱼雷：多方向低空投放轨，按 approachYaw 最近邻选取</li>
 * </ul>
 */
public final class CarrierMocapClip {

    public static final class Frame {
        public final int t;
        public final float along;
        public final float cross;
        public final float alt;
        public final float dYaw;
        public final float pitch;
        public final float roll;
        public final boolean release;

        public Frame(int t, float along, float cross, float alt, float dYaw, float pitch, float roll, boolean release) {
            this.t = t;
            this.along = along;
            this.cross = cross;
            this.alt = alt;
            this.dYaw = dYaw;
            this.pitch = pitch;
            this.roll = roll;
            this.release = release;
        }
    }

    private static CarrierMocapClip cachedAttack;
    private static CarrierMocapClip cachedLand;
    private static CarrierMocapClip[] cachedTorpedoes;
    private static CarrierMocapClip[] cachedTorpedoTrans;
    private static CarrierMocapClip[] cachedTorpedoStrike;

    public final String id;
    /** 攻击：录制目标 along；降落：首帧 along（通常为负） */
    public final double targetAlong;
    public final double targetAlt;
    public final float approachYaw;
    public final int releaseTick;
    /** 降落：首次接近甲板的 along（alt 较低处）；攻击轨可忽略 */
    public final double touchAlong;
    public final Frame[] frames;

    private CarrierMocapClip(String id, double targetAlong, double targetAlt, float approachYaw,
                            int releaseTick, double touchAlong, Frame[] frames) {
        this.id = id;
        this.targetAlong = targetAlong;
        this.targetAlt = targetAlt;
        this.approachYaw = approachYaw;
        this.releaseTick = releaseTick;
        this.touchAlong = touchAlong;
        this.frames = frames;
    }

    /** Studio / 热更：从编辑结果构造 */
    public static CarrierMocapClip create(String id, double targetAlong, double targetAlt, float approachYaw,
                                         int releaseTick, double touchAlong, Frame[] frames) {
        return new CarrierMocapClip(id, targetAlong, targetAlt, approachYaw, releaseTick, touchAlong, frames);
    }

    public static void injectAttack(CarrierMocapClip clip) {
        if (clip != null && clip.length() > 1) {
            cachedAttack = clip;
            RadarAddonMod.LOGGER.info("[Carrier] inject attack mocap {} frames={}", clip.id, clip.length());
        }
    }

    public static void injectLand(CarrierMocapClip clip) {
        if (clip != null && clip.length() > 1) {
            cachedLand = clip;
            RadarAddonMod.LOGGER.info("[Carrier] inject land mocap {} frames={}", clip.id, clip.length());
        }
    }

    public int length() {
        return frames.length;
    }

    public Frame frame(int i) {
        if (i < 0) return frames[0];
        if (i >= frames.length) return frames[frames.length - 1];
        return frames[i];
    }

    /**
     * 子帧采样：对 along/cross/alt/pitch/roll 线性插值；dYaw 最短弧插值。
     * {@code t} 为帧索引浮点（0 .. length-1）。
     */
    public Sample sample(double t) {
        Sample s = new Sample();
        if (frames.length == 0) {
            return s;
        }
        if (frames.length == 1 || t <= 0) {
            copyFrame(frames[0], s);
            return s;
        }
        double maxT = frames.length - 1;
        if (t >= maxT) {
            copyFrame(frames[frames.length - 1], s);
            return s;
        }
        int i0 = (int) Math.floor(t);
        int i1 = i0 + 1;
        float u = (float) (t - i0);
        Frame a = frames[i0];
        Frame b = frames[i1];
        s.along = Mth.lerp(u, a.along, b.along);
        s.cross = Mth.lerp(u, a.cross, b.cross);
        s.alt = Mth.lerp(u, a.alt, b.alt);
        s.dYaw = a.dYaw + CarrierSteer.shortestDeltaYaw(a.dYaw, b.dYaw) * u;
        s.pitch = Mth.lerp(u, a.pitch, b.pitch);
        s.roll = Mth.lerp(u, a.roll, b.roll);
        s.release = a.release || (b.release && u >= 0.5f);
        return s;
    }

    /** {@code fromT}（含）→ {@code toT}（不含）是否越过投放标记 */
    public boolean crossedRelease(double fromT, double toT) {
        if (toT <= fromT) return false;
        if (releaseTick >= 0 && fromT <= releaseTick && toT > releaseTick) return true;
        int i0 = Math.max(0, (int) Math.floor(fromT));
        int i1 = Math.min(frames.length - 1, (int) Math.floor(toT));
        for (int i = i0; i <= i1; i++) {
            if (frames[i].release && fromT <= i && toT > i) return true;
        }
        return false;
    }

    private static void copyFrame(Frame f, Sample s) {
        s.along = f.along;
        s.cross = f.cross;
        s.alt = f.alt;
        s.dYaw = f.dYaw;
        s.pitch = f.pitch;
        s.roll = f.roll;
        s.release = f.release;
    }

    /** 子帧采样结果（可复用字段） */
    public static final class Sample {
        public float along;
        public float cross;
        public float alt;
        public float dYaw;
        public float pitch;
        public float roll;
        public boolean release;
    }

    /** 投放帧 along（录制空间）；无投放则取目标 along 的 55% */
    public double releaseAlong() {
        if (releaseTick >= 0 && releaseTick < frames.length) {
            return frames[releaseTick].along;
        }
        return targetAlong * 0.55;
    }

    public static CarrierMocapClip get() {
        if (cachedAttack != null) return cachedAttack;
        // 优先工作室落盘：重启后仍用你热更/保存的俯冲轨
        CarrierMocapClip studio = loadStudioDisk("attack_studio.json");
        cachedAttack = studio != null ? studio : loadResource("attack_default.json");
        return cachedAttack;
    }

    public static CarrierMocapClip getLand() {
        if (cachedLand != null) return cachedLand;
        CarrierMocapClip studio = loadStudioDisk("land_studio.json");
        cachedLand = studio != null ? studio : loadResource("land_default.json");
        return cachedLand;
    }

    /** 鱼雷：按攻击方位角（度）选最近方向轨（优先新 strike 轨，旧 torpedo_* 兜底） */
    public static CarrierMocapClip getTorpedo(float approachYawDeg) {
        ensureTorpedoStrike();
        if (cachedTorpedoStrike.length > 0) {
            return nearest(cachedTorpedoStrike, approachYawDeg);
        }
        ensureTorpedoes();
        if (cachedTorpedoes.length == 0) return get();
        return nearest(cachedTorpedoes, approachYawDeg);
    }

    /** 鱼雷：盘旋→攻击直线 的过渡轨（等高转弯对正） */
    public static CarrierMocapClip getTorpedoTransition(float approachYawDeg) {
        ensureTorpedoTrans();
        if (cachedTorpedoTrans.length == 0) return empty();
        return nearest(cachedTorpedoTrans, approachYawDeg);
    }

    public static CarrierMocapClip[] allTorpedoes() {
        ensureTorpedoStrike();
        if (cachedTorpedoStrike.length > 0) return cachedTorpedoStrike;
        ensureTorpedoes();
        return cachedTorpedoes;
    }

    public static CarrierMocapClip[] allTorpedoTransitions() {
        ensureTorpedoTrans();
        return cachedTorpedoTrans;
    }

    private static CarrierMocapClip nearest(CarrierMocapClip[] clips, float approachYawDeg) {
        CarrierMocapClip best = clips[0];
        float bestDiff = Float.MAX_VALUE;
        for (CarrierMocapClip c : clips) {
            float d = Math.abs(Mth.wrapDegrees(c.approachYaw - approachYawDeg));
            if (d < bestDiff) {
                bestDiff = d;
                best = c;
            }
        }
        return best;
    }

    private static void ensureTorpedoes() {
        if (cachedTorpedoes != null) return;
        cachedTorpedoes = loadClipSet(new String[]{
                "torpedo_0.json", "torpedo_1.json", "torpedo_2.json", "torpedo_3.json"
        }, "torpedo(legacy)");
    }

    private static void ensureTorpedoStrike() {
        if (cachedTorpedoStrike != null) return;
        cachedTorpedoStrike = loadClipSet(new String[]{
                "torpedo_strike_0.json", "torpedo_strike_1.json", "torpedo_strike_2.json"
        }, "torpedo_strike");
    }

    private static void ensureTorpedoTrans() {
        if (cachedTorpedoTrans != null) return;
        cachedTorpedoTrans = loadClipSet(new String[]{
                "torpedo_trans_0.json", "torpedo_trans_1.json", "torpedo_trans_2.json"
        }, "torpedo_trans");
    }

    private static CarrierMocapClip[] loadClipSet(String[] names, String label) {
        List<CarrierMocapClip> list = new ArrayList<>();
        for (String n : names) {
            CarrierMocapClip c = loadResource(n);
            if (c != null && c.length() > 5 && !"empty".equals(c.id)) {
                list.add(c);
            }
        }
        RadarAddonMod.LOGGER.info("[Carrier] {} mocap clips: {}", label, list.size());
        return list.toArray(new CarrierMocapClip[0]);
    }

    /** 测试/热更：清缓存下次重载 */
    public static void clearCache() {
        cachedAttack = null;
        cachedLand = null;
        cachedTorpedoes = null;
        cachedTorpedoTrans = null;
        cachedTorpedoStrike = null;
    }

    private static CarrierMocapClip loadResource(String fileName) {
        String path = "/assets/radaraddon/carrier_mocap/" + fileName;
        try {
            var stream = CarrierMocapClip.class.getResourceAsStream(path);
            if (stream == null) {
                RadarAddonMod.LOGGER.warn("[Carrier] mocap missing: {}", path);
                return empty();
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                return parse(root);
            }
        } catch (Exception e) {
            RadarAddonMod.LOGGER.error("[Carrier] failed to load mocap " + fileName, e);
            return empty();
        }
    }

    /** gamedir/carrier_mocap/studio/*.json；不存在或损坏则返回 null */
    private static CarrierMocapClip loadStudioDisk(String fileName) {
        try {
            Path file = FMLPaths.GAMEDIR.get().resolve("carrier_mocap").resolve("studio").resolve(fileName);
            if (!Files.isRegularFile(file)) return null;
            String raw = Files.readString(file, StandardCharsets.UTF_8);
            if (raw.isBlank()) return null;
            JsonObject root = JsonParser.parseString(raw).getAsJsonObject();
            if (!root.has("frames") || !root.get("frames").isJsonArray()
                    || root.getAsJsonArray("frames").size() < 2) {
                return null;
            }
            CarrierMocapClip clip = parse(root);
            RadarAddonMod.LOGGER.info("[Carrier] studio disk override {} · {} frames · {}",
                    fileName, clip.length(), file);
            return clip;
        } catch (Exception e) {
            RadarAddonMod.LOGGER.warn("[Carrier] studio disk load failed {}: {}", fileName, e.toString());
            return null;
        }
    }

    private static CarrierMocapClip parse(JsonObject root) {
        String id = root.has("id") ? root.get("id").getAsString() : "unknown";
        double targetAlong = root.get("targetAlong").getAsDouble();
        double targetAlt = root.has("targetAlt") ? root.get("targetAlt").getAsDouble() : 75.0;
        float approachYaw = root.has("approachYaw") ? root.get("approachYaw").getAsFloat() : 0f;
        int releaseTick = root.has("releaseTick") ? root.get("releaseTick").getAsInt() : -1;
        double touchAlong = root.has("touchAlong") ? root.get("touchAlong").getAsDouble() : 0.0;
        JsonArray arr = root.getAsJsonArray("frames");
        List<Frame> list = new ArrayList<>(arr.size());
        Frame prev = null;
        int kept = 0;
        for (JsonElement el : arr) {
            JsonObject o = el.getAsJsonObject();
            Frame f = new Frame(
                    kept,
                    o.get("along").getAsFloat(),
                    o.get("cross").getAsFloat(),
                    o.get("alt").getAsFloat(),
                    o.get("dYaw").getAsFloat(),
                    o.get("pitch").getAsFloat(),
                    o.get("roll").getAsFloat(),
                    o.has("release") && o.get("release").getAsBoolean()
            );
            // 去重连续全同帧（land_default 等 bake 产物常见）
            if (prev != null
                    && prev.along == f.along && prev.cross == f.cross && prev.alt == f.alt
                    && prev.dYaw == f.dYaw && prev.pitch == f.pitch && prev.roll == f.roll
                    && prev.release == f.release) {
                continue;
            }
            list.add(f);
            prev = f;
            kept++;
        }
        // releaseTick 按 along/标记重映射
        int mappedRelease = -1;
        if (releaseTick >= 0) {
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).release) {
                    mappedRelease = i;
                    break;
                }
            }
            if (mappedRelease < 0 && releaseTick < arr.size()) {
                // 原 releaseTick 被去重挤掉：找 along 最近的保留帧
                JsonObject orig = arr.get(Math.min(releaseTick, arr.size() - 1)).getAsJsonObject();
                float wantAlong = orig.get("along").getAsFloat();
                double best = Double.MAX_VALUE;
                for (int i = 0; i < list.size(); i++) {
                    double d = Math.abs(list.get(i).along - wantAlong);
                    if (d < best) {
                        best = d;
                        mappedRelease = i;
                    }
                }
            }
        }
        if (mappedRelease >= 0 && mappedRelease < list.size() && !list.get(mappedRelease).release) {
            Frame src = list.get(mappedRelease);
            list.set(mappedRelease, new Frame(src.t, src.along, src.cross, src.alt,
                    src.dYaw, src.pitch, src.roll, true));
        }
        RadarAddonMod.LOGGER.info("[Carrier] mocap loaded {} · {} frames (raw {}) · targetAlong={} · approachYaw={}",
                id, list.size(), arr.size(), targetAlong, approachYaw);
        return new CarrierMocapClip(id, targetAlong, targetAlt, approachYaw, mappedRelease, touchAlong,
                list.toArray(new Frame[0]));
    }

    private static CarrierMocapClip empty() {
        return new CarrierMocapClip("empty", 1, 0, 0, -1, 0, new Frame[]{
                new Frame(0, 0, 0, 40, 0, 0, 0, false)
        });
    }
}
