package com.yourname.radaraddon.carrier;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * 游戏内 mocap 工作室状态：可编辑帧、时间轴、撤销、播放、世界锚点。
 * 仅客户端使用。
 */
public final class CarrierMocapStudio {

    public enum ClipKind { ATTACK, LAND }

    public static final class EditFrame {
        public float along;
        public float cross;
        public float alt;
        public float dYaw;
        public float pitch;
        public float roll;
        public boolean release;
        /** 用户关键帧标记（可视化；删除非关键时可压缩） */
        public boolean key;

        public EditFrame copy() {
            EditFrame f = new EditFrame();
            f.along = along;
            f.cross = cross;
            f.alt = alt;
            f.dYaw = dYaw;
            f.pitch = pitch;
            f.roll = roll;
            f.release = release;
            f.key = key;
            return f;
        }
    }

    private static final CarrierMocapStudio INST = new CarrierMocapStudio();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int UNDO_MAX = 48;

    public static CarrierMocapStudio get() {
        return INST;
    }

    private boolean active;
    private ClipKind kind = ClipKind.ATTACK;
    private final List<EditFrame> frames = new ArrayList<>();
    private final Deque<List<EditFrame>> undo = new ArrayDeque<>();
    private final Deque<List<EditFrame>> redo = new ArrayDeque<>();
    private int playhead;
    private boolean playing;
    private float playCarry;
    private double originX, originY, originZ;
    private float baseYaw;
    private String clipId = "studio";
    private double targetAlong = 200;
    private double targetAlt = 75;
    private double touchAlong = -40;
    private int releaseTick = -1;
    private boolean dirty;
    private boolean loopPlay;
    private boolean onionSkin = true;
    private int onionKeys = 2; // 前后各几枚关键帧
    /** 时间轴缩放：1=全览，越大越放大 */
    private float timelineZoom = 1f;
    private int timelineViewStart;
    private boolean freeCam;
    /** 片段自带 approachYaw，仅在新建锚点时参考 */
    private float clipApproachYaw;

    private CarrierMocapStudio() {}

    public boolean isActive() {
        return active;
    }

    public boolean isLoopPlay() {
        return loopPlay;
    }

    public void toggleLoopPlay() {
        loopPlay = !loopPlay;
    }

    public boolean isOnionSkin() {
        return onionSkin;
    }

    public void toggleOnionSkin() {
        onionSkin = !onionSkin;
    }

    public int onionKeys() {
        return onionKeys;
    }

    public float timelineZoom() {
        return timelineZoom;
    }

    public int timelineViewStart() {
        return timelineViewStart;
    }

    public boolean isFreeCam() {
        return freeCam;
    }

    public void setFreeCam(boolean on) {
        freeCam = on;
    }

    public void toggleFreeCam() {
        freeCam = !freeCam;
    }

    /** 可见窗口帧数 */
    public int timelineWindow() {
        int n = Math.max(1, frames.size());
        int w = Math.round(n / Math.max(1f, timelineZoom));
        return Mth.clamp(w, 8, n);
    }

    public void zoomTimeline(float factor, int focusFrame) {
        timelineZoom = Mth.clamp(timelineZoom * factor, 1f, 40f);
        ensureTimelineView(focusFrame);
    }

    public void panTimeline(int deltaFrames) {
        int n = Math.max(1, frames.size());
        int w = timelineWindow();
        timelineViewStart = Mth.clamp(timelineViewStart + deltaFrames, 0, Math.max(0, n - w));
    }

    public void ensureTimelineView(int focus) {
        int n = Math.max(1, frames.size());
        int w = timelineWindow();
        int f = Mth.clamp(focus, 0, n - 1);
        if (f < timelineViewStart) {
            timelineViewStart = f;
        } else if (f >= timelineViewStart + w) {
            timelineViewStart = f - w + 1;
        }
        timelineViewStart = Mth.clamp(timelineViewStart, 0, Math.max(0, n - w));
    }

    /** 时间轴像素 → 帧（考虑缩放窗口） */
    public int frameFromTimelineU(float u) {
        int w = timelineWindow();
        int idx = timelineViewStart + Math.round(u * Math.max(0, w - 1));
        return Mth.clamp(idx, 0, Math.max(0, frames.size() - 1));
    }

    public float timelineUFromFrame(int frame) {
        int w = Math.max(1, timelineWindow());
        return Mth.clamp((frame - timelineViewStart) / (float) Math.max(1, w - 1), 0f, 1f);
    }

    public void toggleKeyAt(int frame) {
        if (frame < 0 || frame >= frames.size()) return;
        pushUndo();
        EditFrame f = frames.get(frame);
        f.key = !f.key;
        dirty = true;
    }

    /** 双击空白：打关键帧；双击已有关键帧：取消关键帧 */
    public String doubleClickTimeline(int frame) {
        setPlayhead(frame);
        ensureTimelineView(frame);
        EditFrame f = current();
        if (f == null) return "";
        if (f.key) {
            pushUndo();
            f.key = false;
            return "§e取消关键帧 @" + frame;
        }
        markKey();
        return "§a打关键帧 @" + frame;
    }

    /** 洋葱皮：相对当前帧的前后关键帧索引 */
    public void collectOnionIndices(java.util.List<Integer> outPrev, java.util.List<Integer> outNext) {
        outPrev.clear();
        outNext.clear();
        if (!onionSkin || frames.isEmpty()) return;
        int found = 0;
        for (int i = playhead - 1; i >= 0 && found < onionKeys; i--) {
            if (frames.get(i).key || frames.get(i).release) {
                outPrev.add(i);
                found++;
            }
        }
        found = 0;
        for (int i = playhead + 1; i < frames.size() && found < onionKeys; i++) {
            if (frames.get(i).key || frames.get(i).release) {
                outNext.add(i);
                found++;
            }
        }
    }

    public ClipKind kind() {
        return kind;
    }

    public int length() {
        return frames.size();
    }

    public int playhead() {
        return playhead;
    }

    public boolean isPlaying() {
        return playing;
    }

    public boolean isDirty() {
        return dirty;
    }

    public EditFrame current() {
        if (frames.isEmpty()) return null;
        return frames.get(Mth.clamp(playhead, 0, frames.size() - 1));
    }

    public List<EditFrame> framesView() {
        return frames;
    }

    public float baseYaw() {
        return baseYaw;
    }

    public Vec3 origin() {
        return new Vec3(originX, originY, originZ);
    }

    public void open(ClipKind k) {
        active = true;
        kind = k;
        playing = false;
        playCarry = 0;
        undo.clear();
        redo.clear();
        dirty = false;
        loadFromBuiltin(k);
        // 锚点持久化：有存档则用存档，绝不每次跟玩家跑
        if (!loadAnchor(k)) {
            bootstrapAnchorFromPlayer();
            saveAnchor();
        }
        playhead = 0;
        teleportPlayerToCurrent(true);
    }

    public void close() {
        active = false;
        playing = false;
        freeCam = false;
        saveAnchor();
    }

    public void loadFromBuiltin(ClipKind k) {
        kind = k;
        CarrierMocapClip src = k == ClipKind.LAND ? CarrierMocapClip.getLand() : CarrierMocapClip.get();
        frames.clear();
        for (CarrierMocapClip.Frame f : src.frames) {
            EditFrame e = new EditFrame();
            e.along = f.along;
            e.cross = f.cross;
            e.alt = f.alt;
            e.dYaw = f.dYaw;
            e.pitch = f.pitch;
            e.roll = f.roll;
            e.release = f.release;
            e.key = f.release || (f.t % 10 == 0);
            frames.add(e);
        }
        clipId = src.id + "_studio";
        targetAlong = src.targetAlong;
        targetAlt = src.targetAlt;
        touchAlong = src.touchAlong;
        releaseTick = src.releaseTick;
        clipApproachYaw = src.approachYaw;
        // 不改 origin / baseYaw —— 由锚点文件管
        playhead = 0;
        dirty = false;
        // 换轨时加载该轨自己的锚点
        if (active) {
            if (!loadAnchor(k)) {
                // 新轨尚无锚点：沿用当前锚点坐标，朝向用片段 approach
                if (Math.abs(clipApproachYaw) > 0.01f) {
                    baseYaw = clipApproachYaw;
                }
                saveAnchor();
            }
        }
    }

    private void bootstrapAnchorFromPlayer() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            originX = mc.player.getX();
            originY = mc.player.getY() + 1.0;
            originZ = mc.player.getZ();
            baseYaw = Math.abs(clipApproachYaw) > 0.01f
                    ? clipApproachYaw
                    : (mc.player.getYRot() - CarrierConfig.yawOffset());
        } else {
            originX = originY = originZ = 0;
            baseYaw = clipApproachYaw;
        }
    }

    private Path anchorFile() {
        return FMLPaths.GAMEDIR.get().resolve("carrier_mocap").resolve("studio").resolve("anchors.json");
    }

    public boolean loadAnchor(ClipKind k) {
        try {
            Path file = anchorFile();
            if (!Files.isRegularFile(file)) return false;
            JsonObject root = com.google.gson.JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            String key = k == ClipKind.LAND ? "land" : "attack";
            if (!root.has(key)) return false;
            JsonObject o = root.getAsJsonObject(key);
            originX = o.get("x").getAsDouble();
            originY = o.get("y").getAsDouble();
            originZ = o.get("z").getAsDouble();
            baseYaw = o.get("yaw").getAsFloat();
            return true;
        } catch (Exception e) {
            RadarAddonMod.LOGGER.warn("[Studio] load anchor failed: {}", e.toString());
            return false;
        }
    }

    public void saveAnchor() {
        try {
            Path file = anchorFile();
            Files.createDirectories(file.getParent());
            JsonObject root = new JsonObject();
            if (Files.isRegularFile(file)) {
                try {
                    root = com.google.gson.JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
                } catch (Exception ignored) {
                    root = new JsonObject();
                }
            }
            JsonObject o = new JsonObject();
            o.addProperty("x", originX);
            o.addProperty("y", originY);
            o.addProperty("z", originZ);
            o.addProperty("yaw", baseYaw);
            root.add(kind == ClipKind.LAND ? "land" : "attack", o);
            Files.writeString(file, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (Exception e) {
            RadarAddonMod.LOGGER.warn("[Studio] save anchor failed: {}", e.toString());
        }
    }

    /** 飞到当前帧附近（BBS/Replay：teleport to keyframe） */
    public String teleportPlayerToCurrent(boolean lookAt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || frames.isEmpty()) return "§c无玩家/无帧";
        Vec3 p = worldPosAt(playhead);
        mc.player.setPos(p.x, p.y + 3.5, p.z);
        if (lookAt) {
            EditFrame f = current();
            float yaw = f != null ? renderYaw(f) : baseYaw;
            mc.player.setYRot(yaw);
            mc.player.setXRot(15f);
            mc.player.yRotO = yaw;
            mc.player.xRotO = 15f;
        }
        return String.format("§a已飞到帧 %d (%.0f, %.0f, %.0f)", playhead, p.x, p.y, p.z);
    }

    public void jumpKey(int dir) {
        if (frames.isEmpty()) return;
        int i = playhead + dir;
        while (i >= 0 && i < frames.size()) {
            if (frames.get(i).key || frames.get(i).release) {
                playhead = i;
                return;
            }
            i += dir;
        }
        // 找不到关键帧则夹到端点
        playhead = dir < 0 ? 0 : frames.size() - 1;
    }

    public void setPlayhead(int i) {
        if (frames.isEmpty()) {
            playhead = 0;
            return;
        }
        playhead = Mth.clamp(i, 0, frames.size() - 1);
        ensureTimelineView(playhead);
    }

    public void togglePlay() {
        playing = !playing;
        playCarry = 0;
    }

    public void stopPlay() {
        playing = false;
        playCarry = 0;
        playhead = 0;
    }

    /** 客户端 tick：播放推进 */
    public void clientTick() {
        if (!active || !playing || frames.isEmpty()) return;
        playCarry += 1.0f;
        while (playCarry >= 1.0f) {
            playCarry -= 1.0f;
            playhead++;
            if (playhead >= frames.size()) {
                if (loopPlay) {
                    playhead = 0;
                } else {
                    playhead = frames.size() - 1;
                    playing = false;
                }
            }
        }
    }

    private void pushUndo() {
        undo.addLast(snapshot());
        while (undo.size() > UNDO_MAX) undo.removeFirst();
        redo.clear();
        dirty = true;
    }

    private List<EditFrame> snapshot() {
        List<EditFrame> copy = new ArrayList<>(frames.size());
        for (EditFrame f : frames) copy.add(f.copy());
        return copy;
    }

    private void restore(List<EditFrame> snap) {
        frames.clear();
        for (EditFrame f : snap) frames.add(f.copy());
        playhead = Mth.clamp(playhead, 0, Math.max(0, frames.size() - 1));
        dirty = true;
    }

    public boolean undo() {
        if (undo.isEmpty()) return false;
        redo.addLast(snapshot());
        restore(undo.removeLast());
        return true;
    }

    public boolean redo() {
        if (redo.isEmpty()) return false;
        undo.addLast(snapshot());
        restore(redo.removeLast());
        return true;
    }

    public void nudge(float dAlong, float dCross, float dAlt, float dYaw, float dPitch, float dRoll) {
        EditFrame f = current();
        if (f == null) return;
        pushUndo();
        f.along += dAlong;
        f.cross += dCross;
        f.alt += dAlt;
        f.dYaw = Mth.wrapDegrees(f.dYaw + dYaw);
        f.pitch = Mth.clamp(f.pitch + dPitch, -89f, 89f);
        f.roll = Mth.clamp(f.roll + dRoll, -180f, 180f);
        f.key = true;
    }

    private boolean dragUndoArmed;

    public void beginWorldDrag() {
        dragUndoArmed = true;
    }

    /** 屏幕拖拽：水平→along/cross（相对相机），垂直→高度 */
    public void dragWorld(float mouseDx, float mouseDy, float camYawDeg) {
        EditFrame f = current();
        if (f == null) return;
        if (dragUndoArmed) {
            pushUndo();
            dragUndoArmed = false;
        }
        float sens = 0.12f;
        double[] alongDir = new double[2];
        double[] crossDir = new double[2];
        CarrierSteer.dirFromYaw(baseYaw, alongDir);
        CarrierSteer.dirFromYaw(baseYaw + 90f, crossDir);
        double[] camRight = new double[2];
        CarrierSteer.dirFromYaw(camYawDeg + 90f, camRight);
        double alongFromRight = camRight[0] * alongDir[0] + camRight[1] * alongDir[1];
        double crossFromRight = camRight[0] * crossDir[0] + camRight[1] * crossDir[1];
        f.along += (float) (mouseDx * sens * alongFromRight);
        f.cross += (float) (mouseDx * sens * crossFromRight);
        f.alt -= mouseDy * sens;
        f.key = true;
        dirty = true;
    }

    public void markKey() {
        EditFrame f = current();
        if (f == null) return;
        pushUndo();
        f.key = true;
    }

    public void toggleRelease() {
        EditFrame f = current();
        if (f == null) return;
        pushUndo();
        // 清其它 release
        for (EditFrame e : frames) e.release = false;
        f.release = true;
        f.key = true;
        releaseTick = playhead;
    }

    public void insertFrame() {
        EditFrame f = current();
        if (f == null) return;
        pushUndo();
        EditFrame n = f.copy();
        n.key = true;
        n.release = false;
        frames.add(playhead + 1, n);
        playhead++;
    }

    public void deleteFrame() {
        if (frames.size() <= 2) return;
        pushUndo();
        frames.remove(playhead);
        playhead = Mth.clamp(playhead, 0, frames.size() - 1);
    }

    /** 在相邻关键帧之间线性插值非关键帧 */
    public void smoothBetweenKeys() {
        if (frames.size() < 3) return;
        pushUndo();
        List<Integer> keys = new ArrayList<>();
        for (int i = 0; i < frames.size(); i++) {
            if (frames.get(i).key || i == 0 || i == frames.size() - 1) keys.add(i);
        }
        for (int k = 0; k < keys.size() - 1; k++) {
            int a = keys.get(k);
            int b = keys.get(k + 1);
            if (b - a < 2) continue;
            EditFrame fa = frames.get(a);
            EditFrame fb = frames.get(b);
            for (int i = a + 1; i < b; i++) {
                float u = (i - a) / (float) (b - a);
                EditFrame f = frames.get(i);
                f.along = Mth.lerp(u, fa.along, fb.along);
                f.cross = Mth.lerp(u, fa.cross, fb.cross);
                f.alt = Mth.lerp(u, fa.alt, fb.alt);
                f.dYaw = fa.dYaw + CarrierSteer.shortestDeltaYaw(fa.dYaw, fb.dYaw) * u;
                f.pitch = Mth.lerp(u, fa.pitch, fb.pitch);
                f.roll = Mth.lerp(u, fa.roll, fb.roll);
            }
        }
    }

    public Vec3 worldPos(EditFrame f) {
        double[] a = new double[2];
        double[] c = new double[2];
        CarrierSteer.dirFromYaw(baseYaw, a);
        CarrierSteer.dirFromYaw(baseYaw + 90f, c);
        return new Vec3(
                originX + a[0] * f.along + c[0] * f.cross,
                originY + f.alt,
                originZ + a[1] * f.along + c[1] * f.cross
        );
    }

    public Vec3 worldPosAt(int i) {
        if (frames.isEmpty()) return origin();
        return worldPos(frames.get(Mth.clamp(i, 0, frames.size() - 1)));
    }

    public float renderYaw(EditFrame f) {
        return Mth.wrapDegrees(baseYaw + f.dYaw + CarrierConfig.yawOffset());
    }

    public CarrierMocapClip toClip() {
        CarrierMocapClip.Frame[] arr = new CarrierMocapClip.Frame[frames.size()];
        int rel = -1;
        for (int i = 0; i < frames.size(); i++) {
            EditFrame e = frames.get(i);
            arr[i] = new CarrierMocapClip.Frame(i, e.along, e.cross, e.alt, e.dYaw, e.pitch, e.roll, e.release);
            if (e.release) rel = i;
        }
        if (rel < 0) rel = releaseTick;
        return CarrierMocapClip.create(clipId, targetAlong, targetAlt, baseYaw, rel, touchAlong, arr);
    }

    /** 热更进运行缓存 */
    public String applyHot() {
        CarrierMocapClip clip = toClip();
        if (kind == ClipKind.LAND) {
            CarrierMocapClip.injectLand(clip);
        } else {
            CarrierMocapClip.injectAttack(clip);
        }
        dirty = false;
        return "§a[Studio] 已热更 " + kind + " · " + clip.length() + " 帧 · id=" + clip.id;
    }

    public String saveToDisk() {
        try {
            Path dir = FMLPaths.GAMEDIR.get().resolve("carrier_mocap").resolve("studio");
            Files.createDirectories(dir);
            String name = kind == ClipKind.LAND ? "land_studio.json" : "attack_studio.json";
            Path file = dir.resolve(name);
            JsonObject root = new JsonObject();
            root.addProperty("id", clipId);
            root.addProperty("targetAlong", targetAlong);
            root.addProperty("targetAlt", targetAlt);
            root.addProperty("approachYaw", baseYaw);
            root.addProperty("releaseTick", releaseTick);
            root.addProperty("touchAlong", touchAlong);
            JsonArray arr = new JsonArray();
            for (int i = 0; i < frames.size(); i++) {
                EditFrame e = frames.get(i);
                JsonObject o = new JsonObject();
                o.addProperty("along", e.along);
                o.addProperty("cross", e.cross);
                o.addProperty("alt", e.alt);
                o.addProperty("dYaw", e.dYaw);
                o.addProperty("pitch", e.pitch);
                o.addProperty("roll", e.roll);
                if (e.release) o.addProperty("release", true);
                if (e.key) o.addProperty("key", true);
                arr.add(o);
            }
            root.add("frames", arr);
            Files.writeString(file, GSON.toJson(root), StandardCharsets.UTF_8);
            dirty = false;
            // 保存即热更：磁盘覆盖 + 当前会话立刻生效
            applyHot();
            return "§a[Studio] 已保存并热更 " + file.getFileName();
        } catch (Exception e) {
            RadarAddonMod.LOGGER.error("[Studio] save failed", e);
            return "§c[Studio] 保存失败: " + e.getMessage();
        }
    }

    public void reanchorToPlayer() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        originX = mc.player.getX();
        originY = mc.player.getY() + 1.0;
        originZ = mc.player.getZ();
        baseYaw = mc.player.getYRot() - CarrierConfig.yawOffset();
        saveAnchor();
    }
}
