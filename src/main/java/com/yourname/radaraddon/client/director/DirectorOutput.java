package com.yourname.radaraddon.client.director;

import com.google.gson.stream.JsonWriter;
import com.mojang.blaze3d.platform.NativeImage;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.nio.file.*;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/** One reader/writer thread. Two queued frames plus the one being encoded at most. */
final class DirectorOutput implements Runnable {
    private final Path planPath;
    private final DirectorAudio mixer;
    private final ArrayBlockingQueue<NativeImage> images = new ArrayBlockingQueue<>(2);
    private Path folder, run;
    private int width, height;
    private volatile boolean cancelled;
    private boolean published;
    volatile boolean ready, done;
    volatile Exception failure;
    DirectorPlan plan;
    DirectorTake take;
    final DirectorHulls hulls = new DirectorHulls();
    int audioClips;
    volatile int missingModels;

    DirectorOutput(Path file, ResourceManager resources) {
        planPath = file;
        mixer = new DirectorAudio(resources);
    }

    int count(DirectorShot shot) { return ((shot.endTick() - shot.startTick()) * plan.fps() + 19) / 20; }
    private String name(int index) { return String.format(Locale.ROOT, "shot_%03d", index + 1); }

    boolean capacity() { return !cancelled && !done && images.remainingCapacity() > 0; }

    /** Ownership of an image always transfers to this method, including cancellation and disk errors. */
    boolean offer(NativeImage image) {
        if (!capacity() || !images.offer(image)) { image.close(); return false; }
        if ((cancelled || done) && images.remove(image)) { image.close(); return false; }
        return true;
    }

    synchronized boolean cancel() {
        if (published) return false;
        cancelled = true;
        return true;
    }

    @Override public void run() {
        try {
            plan = DirectorPlan.load(planPath);
            if (cancelled) return;
            Path root = planPath.getParent();
            take = DirectorTake.load(root.resolve("takes").resolve(plan.takeId() + ".json"), plan, hulls);
            if (cancelled) return;
            folder = root.resolve("exports").resolve(plan.takeId());
            Files.createDirectories(folder);
            requireSpace();
            run = Files.createTempDirectory(folder, "run_");
            for (int i = 0; i < plan.shots().size(); i++) Files.createDirectory(run.resolve(name(i)));
            ready = true;
            for (int i = 0; i < plan.shots().size(); i++) {
                Path shot = run.resolve(name(i));
                for (int frame = 0; frame < count(plan.shots().get(i)); frame++) {
                    NativeImage image;
                    do {
                        if (cancelled) return;
                        image = images.poll(150, TimeUnit.MILLISECONDS);
                    } while (image == null);
                    try (NativeImage captured = image) {
                        if ((frame & 15) == 0) requireSpace();
                        if (width == 0) { width = image.getWidth(); height = image.getHeight(); }
                        if (width != image.getWidth() || height != image.getHeight())
                            throw new IOException("分辨率发生变化，请固定窗口大小后重试");
                        captured.writeToFile(shot.resolve(String.format(Locale.ROOT, "%06d.png", frame)));
                    }
                }
            }
            if (!cancelled) publish();
        } catch (Exception ex) {
            failure = ex;
            RadarAddonMod.LOGGER.error("[Director] export failed for {}", planPath.getFileName(), ex);
        } finally {
            done = true;
            NativeImage image;
            while ((image = images.poll()) != null) image.close();
        }
    }

    private void requireSpace() throws IOException {
        if (Files.getFileStore(folder).getUsableSpace() < (512L << 20)) throw new IOException("导出磁盘可用空间不足 512 MiB");
    }

    private void publish() throws IOException {
        Path temporary = run.resolve("manifest.part");
        try (var json = new JsonWriter(Files.newBufferedWriter(temporary))) {
            json.setIndent("  ");
            json.beginObject().name("schemaVersion").value(2).name("takeId").value(plan.takeId())
                    .name("fps").value(plan.fps()).name("width").value(width).name("height").value(height)
                    .name("segments").beginArray();
            for (int i = 0; i < plan.shots().size(); i++) {
                if (cancelled) break;
                DirectorShot shot = plan.shots().get(i);
                String relative = run.getFileName() + "/" + name(i) + "/";
                json.beginObject().name("camId").value(shot.camId()).name("startTick").value(shot.startTick())
                        .name("endTick").value(shot.endTick()).name("frameCount").value(count(shot))
                        .name("frames").value(relative + "%06d.png");
                if (plan.audio() && mixer.render(take.sounds(), shot, run.resolve(name(i)).resolve("audio.wav"))) {
                    json.name("audio").value(relative + "audio.wav");
                    audioClips++;
                }
                json.endObject();
            }
            json.endArray().name("unavailableSounds").value(mixer.missing).name("missingModels").value(missingModels)
                    .name("complete").value(!cancelled).endObject();
        }
        synchronized (this) {
            if (cancelled) return;
            Files.move(temporary, folder.resolve("manifest.json"),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            published = true;
        }
    }

    String result() {
        String note = plan.audio() ? "，原声 " + audioClips + "/" + plan.shots().size() + " 段" : "";
        if (mixer.missing > 0) note += "，部分音效不可用";
        if (missingModels > 0) note += "，" + missingModels + " 个模型缺失或不完整";
        return "已导出 exports/" + plan.takeId() + "/manifest.json" + note;
    }
}
