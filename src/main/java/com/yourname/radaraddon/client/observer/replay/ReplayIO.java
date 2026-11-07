package com.yourname.radaraddon.client.observer.replay;

import java.io.*;
import com.yourname.radaraddon.observer.ReplayCombatEvent;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Versioned bounded codec. No Minecraft classes: files remain readable after leaving the original world. */
public final class ReplayIO {
    private static final int MAGIC = 0x52415250; // RARP
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "radaraddon-replay-io"); t.setDaemon(true); return t;
    });
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("uuuuMMdd-HHmmss").withZone(ZoneOffset.UTC);
    private ReplayIO() {}

    public static Path directory(Path gameDir) { return gameDir.resolve("radaraddon").resolve("replays"); }

    /** Bounded directory scan. Does not recurse, follow symlinks, or inspect world saves. */
    public static List<Path> list(Path gameDir) throws IOException {
        Path dir = directory(gameDir);
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) return List.of();
        List<Path> paths = new ArrayList<>();
        int entries = 0;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path p : stream) {
                if (++entries > 1024) throw new IOException("录像目录项目超过 1024，请先整理目录");
                if (p.getFileName().toString().endsWith(".rarpl") && Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)) paths.add(p);
            }
        }
        paths.sort(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed());
        return List.copyOf(paths.subList(0, Math.min(paths.size(), ReplayLimits.MAX_DIRECTORY_FILES)));
    }

    public static CompletableFuture<List<Path>> listAsync(Path gameDir) {
        return CompletableFuture.supplyAsync(() -> { try { return list(gameDir); } catch (IOException e) { throw new java.util.concurrent.CompletionException(e); } }, IO);
    }
    public static CompletableFuture<ReplayClip> readAsync(Path file) {
        return readAsync(file, java.util.function.Function.identity());
    }
    /** Extract a bounded result on the same IO worker that reads the clip. */
    public static <T> CompletableFuture<T> readAsync(Path file, java.util.function.Function<ReplayClip,T> extract) {
        return CompletableFuture.supplyAsync(() -> {
            try { return extract.apply(read(file)); }
            catch (IOException e) { throw new java.util.concurrent.CompletionException(e); }
        }, IO);
    }
    public static CompletableFuture<Path> saveAsync(Path gameDir, ReplayClip clip) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                if (list(gameDir).size() >= ReplayLimits.MAX_DIRECTORY_FILES) throw new IOException("本地录像已达 128 份，请先移走旧录像");
                Path file = directory(gameDir).resolve(FILE_TIME.format(Instant.ofEpochMilli(clip.startedAtEpochMs()))
                        + "-" + UUID.randomUUID().toString().substring(0, 8) + ".rarpl");
                write(file, clip); return file;
            } catch (IOException e) { throw new java.util.concurrent.CompletionException(e); }
        }, IO);
    }

    /** Import a detached segment without guessing the GPS profile of its source. */
    public static CompletableFuture<Path> importAsync(Path gameDir, String name, byte[] bytes) {
        return importAsync(gameDir, name, bytes, "", "");
    }

    public static CompletableFuture<Path> importAsync(Path gameDir, String name, byte[] bytes, String dimension, String mapKey) {
        return importAsync(gameDir, name, bytes, dimension, mapKey, "");
    }

    /** The server archive is scoped to its save. Only its connected client knows the local GPS profile. */
    public static CompletableFuture<Path> importAsync(Path gameDir, String name, byte[] bytes, String dimension, String mapKey, String rawName) {
        return importAsync(gameDir,name,bytes,dimension,mapKey,rawName,null);
    }

    public static CompletableFuture<Path> importAsync(Path gameDir, String name, byte[] bytes, String dimension, String mapKey, String rawName,
                                                     java.util.function.Consumer<ReplayClip> onSaved) {
        return CompletableFuture.supplyAsync(() -> {
            try { return importFile(gameDir, name, bytes, dimension, mapKey, rawName,onSaved); }
            catch (IOException e) { throw new java.util.concurrent.CompletionException(e); }
        }, IO);
    }

    private static Path importFile(Path gameDir, String name, byte[] bytes, String dimension, String mapKey, String rawName,
                                   java.util.function.Consumer<ReplayClip> onSaved) throws IOException {
        if (name == null || !name.matches("srv-[A-Za-z0-9_.-]{1,220}\\.rarpl") || name.contains("..")) throw new IOException("下载文件名无效");
        if (bytes == null || bytes.length > ReplayLimits.MAX_FILE_BYTES) throw new IOException("下载文件过大");
        Path dir = directory(gameDir);
        Files.createDirectories(dir);
        Path target = dir.resolve(name);
        Path copied = null;
        if (rawName.matches("[a-z0-9_.-]+-[0-9]{3}\\.rarpl") && !rawName.contains("..")) copied = dir.resolve(rawName);
        Path temp = dir.resolve(name + "." + UUID.randomUUID() + ".partial");
        try {
            Files.write(temp, bytes, StandardOpenOption.CREATE_NEW);
            ReplayClip clip = read(temp);
            if (!dimension.isEmpty() && !dimension.equals(clip.dimension())) throw new IOException("下载录像维度与服务器目录不符");
            boolean originalMatches = matches(temp, target);
            boolean copiedMatches = matches(temp, copied);
            if (!dimension.isEmpty() && !mapKey.isEmpty() && !mapKey.equals(clip.mapKey()) && clip.version() >= 2) {
                // A LAN guest caches the host's integrated save under its remote world key.
                if (!clip.mapKey().isEmpty() && !(clip.mapKey().startsWith("singleplayer_") && mapKey.startsWith("replayworld_")))
                    throw new IOException("录像世界与下载连接不一致");
                ReplayClip bound = new ReplayClip(clip.version(), clip.dimension(), clip.startedAtEpochMs(),
                        clip.stopReason(), clip.bodies(), clip.frames(), mapKey,clip.events());
                Files.delete(temp);
                writeAtomic(temp, bound);
                clip=bound;
            }
            // The user may already have copied the raw segment into their library. Authenticate
            // both unbound and repaired forms by their full contents before adopting its name.
            if (copiedMatches || matches(temp, copied)) {
                target = copied;
                originalMatches = copiedMatches;
            }
            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) throw new IOException("同名路径不是录像文件");
                if (Files.mismatch(temp, target) != -1) {
                    // A second download can repair a byte-identical old unbound copy.
                    if (!originalMatches) throw new IOException("本地有不同的同名录像，请先移走已有文件");
                    Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                }
            } else {
                if (list(gameDir).size() >= ReplayLimits.MAX_DIRECTORY_FILES) throw new IOException("本地录像已达 128 份，请先移走旧录像");
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
            }
            if(onSaved!=null)onSaved.accept(clip);
            return target;
        } finally { Files.deleteIfExists(temp); }
    }

    private static boolean matches(Path staged, Path existing) throws IOException {
        return existing != null && Files.isRegularFile(existing, LinkOption.NOFOLLOW_LINKS) && Files.mismatch(staged, existing) == -1;
    }

    public static ReplayClip read(Path file) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > ReplayLimits.MAX_FILE_BYTES)
            throw new IOException("录像不存在或文件过大");
        try (InputStream raw = Files.newInputStream(file);
             DataInputStream in = new DataInputStream(new ReplayLimitedInput(new GZIPInputStream(raw)))) {
            ReplayReadBudget budget = new ReplayReadBudget();
            if (in.readInt() != MAGIC) throw new IOException("不是 radaraddon 录像");
            int version = in.readInt();
            if (version < 1 || version > ReplayLimits.VERSION) throw new IOException("不支持的录像版本 " + version);
            String dimension = string(in, 256, budget);
            long started = in.readLong();
            String reason = string(in, 1024, budget);
            if (!(version>=5?ReplayClip.COMBAT_SCOPE:ReplayClip.SCOPE_NOTE).equals(string(in, 1024, budget))) throw new IOException("录像采样范围标记无效");
            String mapKey = version >= 2 ? string(in, 256, budget) : "";
            // v3: a shared kind palette and UUID table; frames refer to rows, so decoded frames share these objects.
            List<String> kinds = new ArrayList<>();
            List<UUID> munitionIds = new ArrayList<>();
            List<String> munitionKinds = new ArrayList<>();
            if (version >= 3) {
                int kindCount = count(in, ReplayLimits.MAX_KINDS, "弹种");
                Set<String> uniqueKinds = new HashSet<>();
                for (int k = 0; k < kindCount; k++) {
                    String kind = string(in, 256, budget);
                    if (!uniqueKinds.add(kind)) throw new IOException("弹种调色板重复");
                    kinds.add(kind);
                }
                int munitionCount = count(in, ReplayLimits.MAX_MUNITIONS, "弹药表");
                Set<UUID> uniqueIds = new HashSet<>();
                for (int m = 0; m < munitionCount; m++) {
                    budget.add(ReplayLimits.MUNITION_BYTES);
                    UUID id = new UUID(in.readLong(), in.readLong());
                    if (!uniqueIds.add(id)) throw new IOException("弹药表编号重复");
                    munitionIds.add(id); munitionKinds.add(kinds.get(index(in, kinds.size(), "弹种")));
                }
            }
            int bodyCount = count(in, ReplayLimits.MAX_BODIES, "载具");
            List<ReplayBody> bodies = new ArrayList<>(bodyCount);
            Set<Long> ids = new HashSet<>();
            int totalBlocks = 0;
            for (int i = 0; i < bodyCount; i++) {
                budget.add(version>=5?392:384);
                long id = in.readLong();
                if (id <= 0 || !ids.add(id)) throw new IOException("载具编号重复或无效");
                long airframeId=version>=5?in.readLong():id;
                if(airframeId<=0)throw new IOException("机体组编号无效");
                String name = string(in, 256, budget);
                double sx = in.readDouble(), sy = in.readDouble(), sz = in.readDouble();
                int facing = in.readInt();
                ReplayVec3 origin = vector(in);
                boolean complete = in.readBoolean();
                String note = string(in, 1024, budget);
                int blocks = count(in, ReplayLimits.MAX_BLOCKS_PER_BODY, "外观块");
                if ((totalBlocks += blocks) > ReplayLimits.MAX_BLOCKS) throw new IOException("外观总量超过上限");
                List<ReplayBlock> model = new ArrayList<>(blocks);
                for (int b = 0; b < blocks; b++) {
                    budget.add(80);
                    int x = in.readInt(), y = in.readInt(), z = in.readInt();
                    String state = string(in, 1024, budget);
                    Map<String, String> materials = new LinkedHashMap<>();
                    if (version >= 4) {
                        int materialCount = count(in, ReplayLimits.MAX_MATERIALS_PER_BLOCK, "伪装材质");
                        budget.add(materialCount * 96L + (materialCount == 0 ? 0 : 80));
                        for (int m = 0; m < materialCount; m++) {
                            String key = string(in, ReplayLimits.MAX_MATERIAL_KEY_BYTES, budget);
                            String value = string(in, ReplayLimits.MAX_MATERIAL_STATE_BYTES, budget);
                            if (materials.putIfAbsent(key, value) != null) throw new IOException("伪装部件重复");
                        }
                    }
                    model.add(new ReplayBlock(x, y, z, state, materials));
                }
                bodies.add(new ReplayBody(id, name, sx, sy, sz, facing, origin, model, complete, note,airframeId));
            }
            int frameCount = count(in, ReplayLimits.MAX_FRAMES, "帧");
            List<ReplayFrame> frames = new ArrayList<>(frameCount);
            long previous = -1;
            for (int f = 0; f < frameCount; f++) {
                budget.add(160);
                long time = in.readLong();
                if (time <= previous || time > ReplayLimits.MAX_DURATION_MS) throw new IOException("录像时间不递增或超时");
                previous = time;
                int poseCount = count(in, ReplayLimits.MAX_BODIES, "姿态");
                budget.add(poseCount * 256L);
                List<ReplayPose> poses = new ArrayList<>(poseCount);
                for (int p = 0; p < poseCount; p++) poses.add(new ReplayPose(in.readLong(), vector(in), vector(in), vector(in), vector(in)));
                int shotCount = count(in, ReplayLimits.MAX_PROJECTILES, "弹药");
                budget.add(shotCount * (version >= 3 ? ReplayLimits.SHOT_BYTES : 176L));
                List<ReplayProjectile> shots = new ArrayList<>(shotCount);
                for (int p = 0; p < shotCount; p++) {
                    if (version >= 3) {
                        int row = index(in, munitionIds.size(), "弹药");
                        shots.add(new ReplayProjectile(munitionIds.get(row), munitionKinds.get(row), vector(in), vector(in)));
                        continue;
                    }
                    UUID id = new UUID(in.readLong(), in.readLong());
                    shots.add(new ReplayProjectile(id, string(in, 256, budget), vector(in)));
                }
                List<ReplayVanish> vanished = new ArrayList<>();
                if (version >= 3) {
                    int vanishCount = count(in, ReplayLimits.MAX_PROJECTILES, "消失事件");
                    budget.add(vanishCount * ReplayLimits.VANISH_BYTES);
                    for (int v = 0; v < vanishCount; v++) {
                        int row = index(in, munitionIds.size(), "消失事件");
                        vanished.add(new ReplayVanish(munitionIds.get(row), munitionKinds.get(row), vector(in)));
                    }
                }
                frames.add(new ReplayFrame(time, poses, shots, vanished));
            }
            List<ReplayCombatEvent> events=new ArrayList<>();
            if(version>=5){
                int n=count(in,ReplayCombatEvent.MAX_EVENTS,"战斗事件");
                budget.add((long)n*ReplayCombatEvent.COST);
                for(int i=0;i<n;i++)events.add(ReplayCombatEvent.read(in));
            }
            if (in.read() != -1) throw new IOException("录像末尾有多余数据"); // Also forces gzip CRC/trailer validation.
            ReplayClip clip = new ReplayClip(version, dimension, started, reason, bodies, frames, mapKey,events);
            validate(clip);
            return clip;
        } catch (IllegalArgumentException | NullPointerException e) { throw new IOException("录像数据损坏", e); }
    }

    /** The final path only appears after the complete gzip stream has closed successfully. */
    public static void write(Path file, ReplayClip clip) throws IOException {
        Path target = file.toAbsolutePath().normalize();
        if (!target.getFileName().toString().endsWith(".rarpl")) throw new IOException("录像扩展名必须为 .rarpl");
        writeAtomic(target, clip);
    }

    private static void writeAtomic(Path target, ReplayClip clip) throws IOException {
        validate(clip);
        Files.createDirectories(target.getParent());
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) throw new IOException("不覆盖已有录像");
        Path temp = target.resolveSibling(target.getFileName() + "." + UUID.randomUUID() + ".partial");
        try {
            try (OutputStream raw = Files.newOutputStream(temp, StandardOpenOption.CREATE_NEW);
                 DataOutputStream out = new DataOutputStream(new GZIPOutputStream(raw))) {
                out.writeInt(MAGIC); out.writeInt(clip.version()); string(out, clip.dimension());
                out.writeLong(clip.startedAtEpochMs()); string(out, clip.stopReason()); string(out, clip.scopeNote());
                if (clip.version() >= 2) string(out, clip.mapKey());
                List<String> kinds = new ArrayList<>();
                Map<String, Integer> kindRows = new HashMap<>();
                Map<UUID, Integer> rows = new LinkedHashMap<>();
                if (clip.version() >= 3) {
                    Map<UUID, String> table = munitionTable(clip);
                    for (String kind : table.values()) if (kindRows.putIfAbsent(kind, kinds.size()) == null) kinds.add(kind);
                    out.writeInt(kinds.size());
                    for (String kind : kinds) string(out, kind);
                    out.writeInt(table.size());
                    for (Map.Entry<UUID, String> row : table.entrySet()) {
                        rows.put(row.getKey(), rows.size());
                        out.writeLong(row.getKey().getMostSignificantBits()); out.writeLong(row.getKey().getLeastSignificantBits());
                        out.writeInt(kindRows.get(row.getValue()));
                    }
                }
                out.writeInt(clip.bodies().size());
                for (ReplayBody body : clip.bodies()) {
                    out.writeLong(body.id());
                    if(clip.version()>=5)out.writeLong(body.airframeId());
                    string(out, body.name());
                    out.writeDouble(body.sizeX()); out.writeDouble(body.sizeY()); out.writeDouble(body.sizeZ()); out.writeInt(body.facing());
                    vector(out, body.originOffset()); out.writeBoolean(body.appearanceComplete()); string(out, body.appearanceNote());
                    out.writeInt(body.blocks().size());
                    for (ReplayBlock b : body.blocks()) {
                        out.writeInt(b.x()); out.writeInt(b.y()); out.writeInt(b.z()); string(out, b.state());
                        if (clip.version() >= 4) {
                            out.writeInt(b.materials().size());
                            for (var material : new java.util.TreeMap<>(b.materials()).entrySet()) {
                                string(out, material.getKey()); string(out, material.getValue());
                            }
                        }
                    }
                }
                out.writeInt(clip.frames().size());
                for (ReplayFrame frame : clip.frames()) {
                    out.writeLong(frame.timeMillis()); out.writeInt(frame.poses().size());
                    for (ReplayPose p : frame.poses()) { out.writeLong(p.id()); vector(out, p.position()); vector(out, p.axisX()); vector(out, p.axisY()); vector(out, p.axisZ()); }
                    out.writeInt(frame.projectiles().size());
                    for (ReplayProjectile p : frame.projectiles()) {
                        if (clip.version() >= 3) { out.writeInt(rows.get(p.id())); vector(out, p.position()); vector(out, p.velocity()); continue; }
                        out.writeLong(p.id().getMostSignificantBits()); out.writeLong(p.id().getLeastSignificantBits()); string(out, p.kind()); vector(out, p.position());
                    }
                    if (clip.version() >= 3) {
                        out.writeInt(frame.vanished().size());
                        for (ReplayVanish v : frame.vanished()) { out.writeInt(rows.get(v.id())); vector(out, v.position()); }
                    }
                }
                if(clip.version()>=5){
                    out.writeInt(clip.events().size());
                    for(ReplayCombatEvent event:clip.events())event.write(out);
                }
            }
            if (Files.size(temp) > ReplayLimits.MAX_FILE_BYTES) throw new IOException("录像文件超过上限");
            // An unsupported atomic move is a visible failure, never a partially published recording.
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
        } finally { Files.deleteIfExists(temp); }
    }

    public static void validate(ReplayClip clip) throws IOException {
        try {
            if (clip.version() < 1 || clip.version() > ReplayLimits.VERSION || clip.startedAtEpochMs() < 0) throw new IOException("录像版本/时间无效");
            ReplayReadBudget budget = new ReplayReadBudget();
            if(clip.events().size()>ReplayCombatEvent.MAX_EVENTS || clip.version()<5&&!clip.events().isEmpty())throw new IOException("战斗事件表无效");
            budget.add((long)clip.events().size()*ReplayCombatEvent.COST);
            long previousEvent=-1;
            for(ReplayCombatEvent event:clip.events()){
                if(event.timeMillis()<previousEvent || event.timeMillis()>ReplayLimits.MAX_DURATION_MS)throw new IOException("战斗事件时间无效");
                previousEvent=event.timeMillis();
            }
            text(clip.mapKey(), 256, budget);
            if (!clip.mapKey().isEmpty() && (!clip.mapKey().matches("[\\p{L}\\p{N}_-]+") || clip.version() < 2))
                throw new IOException("地图分组标记无效");
            text(clip.dimension(), 256, budget);
            if (!clip.dimension().matches("[a-z0-9_.-]+:[a-z0-9/._-]+")) throw new IOException("录像维度无效");
            text(clip.stopReason(), 1024, budget);
            if (clip.bodies().size() > ReplayLimits.MAX_BODIES || clip.frames().size() > ReplayLimits.MAX_FRAMES) throw new IOException("录像目录超过上限");
            Set<Long> ids = new HashSet<>();
            int blocks = 0;
            for (ReplayBody body : clip.bodies()) {
                budget.add(clip.version()>=5?392:384);
                if (body.id() <= 0 || !ids.add(body.id())) throw new IOException("载具编号重复或无效");
                if(body.airframeId()<=0||(clip.version()<5&&body.airframeId()!=body.id()))
                    throw new IOException("机体组编号无效");
                text(body.name(), 256, budget); text(body.appearanceNote(), 1024, budget);
                size(body.sizeX()); size(body.sizeY()); size(body.sizeZ()); vec(body.originOffset(), 4096);
                if (body.facing() < 0 || body.facing() > 5) throw new IOException("载具朝向无效");
                if (body.blocks().size() > ReplayLimits.MAX_BLOCKS_PER_BODY || (blocks += body.blocks().size()) > ReplayLimits.MAX_BLOCKS) throw new IOException("外观总量超过上限");
                Set<String> positions = new HashSet<>();
                for (ReplayBlock b : body.blocks()) {
                    budget.add(80); text(b.state(), 1024, budget);
                    if (b.materials().size() > ReplayLimits.MAX_MATERIALS_PER_BLOCK || (clip.version() < 4 && !b.materials().isEmpty()))
                        throw new IOException("外观材质数量/版本无效");
                    budget.add(b.materials().size() * 96L + (b.materials().isEmpty() ? 0 : 80));
                    for (var material : b.materials().entrySet()) {
                        text(material.getKey(), ReplayLimits.MAX_MATERIAL_KEY_BYTES, budget);
                        text(material.getValue(), ReplayLimits.MAX_MATERIAL_STATE_BYTES, budget);
                        if (material.getKey().isEmpty() || !material.getKey().matches("[a-zA-Z0-9_.:/-]+") || material.getValue().isBlank())
                            throw new IOException("外观材质部件无效");
                    }
                    if (b.x() < 0 || b.y() < 0 || b.z() < 0 || b.x() > 4096 || b.y() > 4096 || b.z() > 4096
                            || !positions.add(b.x() + "/" + b.y() + "/" + b.z())) throw new IOException("外观块坐标重复或无效");
                }
            }
            long previous = -1;
            for (ReplayFrame frame : clip.frames()) {
                budget.add(160);
                if (frame.timeMillis() <= previous || frame.timeMillis() > ReplayLimits.MAX_DURATION_MS) throw new IOException("录像时间不递增或超时");
                previous = frame.timeMillis();
                if (frame.poses().size() > ReplayLimits.MAX_BODIES || frame.projectiles().size() > ReplayLimits.MAX_PROJECTILES) throw new IOException("单帧数量超过上限");
                Set<Long> present = new HashSet<>();
                for (ReplayPose p : frame.poses()) {
                    budget.add(256);
                    if (!ids.contains(p.id()) || !present.add(p.id())) throw new IOException("姿态载具缺失或重复");
                    vec(p.position(), ReplayLimits.MAX_WORLD_COORD); vec(p.axisX(), 100); vec(p.axisY(), 100); vec(p.axisZ(), 100);
                    double determinant = p.axisX().x() * (p.axisY().y() * p.axisZ().z() - p.axisY().z() * p.axisZ().y())
                            - p.axisX().y() * (p.axisY().x() * p.axisZ().z() - p.axisY().z() * p.axisZ().x())
                            + p.axisX().z() * (p.axisY().x() * p.axisZ().y() - p.axisY().y() * p.axisZ().x());
                    if (!Double.isFinite(determinant) || determinant < 1e-9) throw new IOException("载具坐标轴退化");
                }
                Set<UUID> shots = new HashSet<>();
                for (ReplayProjectile p : frame.projectiles()) {
                    budget.add(176); text(p.kind(), 256, budget); vec(p.position(), ReplayLimits.MAX_WORLD_COORD);
                    if (p.id() == null || !shots.add(p.id())) throw new IOException("弹药编号重复或无效");
                    if (clip.version() >= 3) vec(p.velocity(), ReplayLimits.MAX_SPEED);
                    else if (p.velocity() != null) throw new IOException("旧版本录像不能保存弹药速度");
                }
                if (clip.version() < 3 && !frame.vanished().isEmpty()) throw new IOException("旧版本录像不能保存消失事件");
                if (frame.vanished().size() > ReplayLimits.MAX_PROJECTILES) throw new IOException("单帧数量超过上限");
                Set<UUID> gone = new HashSet<>();
                for (ReplayVanish v : frame.vanished()) {
                    budget.add(ReplayLimits.VANISH_BYTES); text(v.kind(), 256, budget); vec(v.position(), ReplayLimits.MAX_WORLD_COORD);
                    if (v.id() == null || shots.contains(v.id()) || !gone.add(v.id())) throw new IOException("消失事件编号重复或无效");
                }
            }
            if (clip.version() >= 3) munitionTable(clip);
        } catch (IllegalArgumentException | NullPointerException e) { throw new IOException("录像数据损坏", e); }
    }

    /** One kind per projectile UUID, first appearance order; bounded like the decoder. */
    private static Map<UUID, String> munitionTable(ReplayClip clip) throws IOException {
        Map<UUID, String> table = new LinkedHashMap<>();
        Set<String> kinds = new HashSet<>();
        for (ReplayFrame frame : clip.frames()) {
            for (ReplayProjectile p : frame.projectiles()) row(table, kinds, p.id(), p.kind());
            for (ReplayVanish v : frame.vanished()) row(table, kinds, v.id(), v.kind());
        }
        return table;
    }
    private static void row(Map<UUID, String> table, Set<String> kinds, UUID id, String kind) throws IOException {
        String known = table.putIfAbsent(id, kind);
        if (known != null && !known.equals(kind)) throw new IOException("同一弹药的种类不一致");
        kinds.add(kind);
        if (table.size() > ReplayLimits.MAX_MUNITIONS || kinds.size() > ReplayLimits.MAX_KINDS) throw new IOException("弹药表超过上限");
    }
    private static int index(DataInputStream in, int size, String what) throws IOException {
        int n = in.readInt(); if (n < 0 || n >= size) throw new IOException(what + "索引越界"); return n;
    }
    private static void size(double n) throws IOException { if (!Double.isFinite(n) || n <= 0 || n > 4096) throw new IOException("载具尺寸无效"); }
    private static void vec(ReplayVec3 p, double limit) throws IOException {
        if (p == null || !p.finite() || Math.abs(p.x()) > limit || Math.abs(p.y()) > limit || Math.abs(p.z()) > limit) throw new IOException("录像坐标无效");
    }
    private static int count(DataInputStream in, int max, String what) throws IOException {
        int n = in.readInt(); if (n < 0 || n > max) throw new IOException(what + "数量越界"); return n;
    }
    private static ReplayVec3 vector(DataInputStream in) throws IOException { return new ReplayVec3(in.readDouble(), in.readDouble(), in.readDouble()); }
    private static void vector(DataOutputStream out, ReplayVec3 p) throws IOException { out.writeDouble(p.x()); out.writeDouble(p.y()); out.writeDouble(p.z()); }
    private static void text(String s, int max, ReplayReadBudget budget) throws IOException {
        if (s == null || s.length() > max || s.getBytes(StandardCharsets.UTF_8).length > max) throw new IOException("录像文本过长");
        budget.add(48L + s.length() * 2L);
    }
    private static String string(DataInputStream in, int max, ReplayReadBudget budget) throws IOException {
        int length = count(in, max, "文本"); budget.add(48L + length * 2L);
        byte[] bytes = in.readNBytes(length); if (bytes.length != length) throw new EOFException("录像文本被截断");
        try { return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString(); }
        catch (CharacterCodingException e) { throw new IOException("录像文本编码无效", e); }
    }
    private static void string(DataOutputStream out, String s) throws IOException { byte[] bytes = s.getBytes(StandardCharsets.UTF_8); out.writeInt(bytes.length); out.write(bytes); }
}
