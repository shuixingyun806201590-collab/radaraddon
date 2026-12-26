package com.yourname.radaraddon.client.director;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.server.packs.resources.ResourceManager;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/** Feed the actual writer small CPU images without opening a window. The game framebuffer is tested separately. */
public final class OutputTest {
    private static DirectorOutput start(Path file) throws Exception {
        DirectorOutput output = new DirectorOutput(file, ResourceManager.Empty.INSTANCE);
        Thread worker = new Thread(output);
        worker.setDaemon(true);
        worker.start();
        for (int i = 0; i < 3000 && !output.ready && !output.done; i++) Thread.sleep(5);
        if (!output.ready) throw new AssertionError("import failed", output.failure);
        return output;
    }

    private static void await(DirectorOutput output) throws Exception {
        for (int i = 0; i < 3000 && !output.done; i++) Thread.sleep(5);
        if (!output.done || output.failure != null) throw new AssertionError("output failed", output.failure);
    }

    public static void main(String[] args) throws Exception {
        Path file = Path.of(args[0]);
        var output = start(file);
        int n = 0;
        for (DirectorShot shot : output.plan.shots()) {
            for (int i = 0; i < output.count(shot); i++) {
                for (int j = 0; j < 2000 && !output.capacity() && !output.done; j++) Thread.sleep(1);
                if (!output.capacity()) throw new AssertionError("queue stalled", output.failure);
                NativeImage image = new NativeImage(24, 16, true);
                image.setPixelRGBA(0, 0, 0xff000000 | n++);
                if (!output.offer(image)) throw new AssertionError("frame rejected");
            }
        }
        await(output);
        Path manifest = file.getParent().resolve("exports/" + output.plan.takeId() + "/manifest.json");
        byte[] saved = Files.readAllBytes(manifest);
        if (n != 616 || saved.length == 0) throw new AssertionError("manifest " + n);
        var interrupted = start(file);
        interrupted.offer(new NativeImage(24, 16, true));
        interrupted.cancel();
        await(interrupted);
        if (!Arrays.equals(saved, Files.readAllBytes(manifest))) throw new AssertionError("abort overwrote previous run");
        System.out.println("PNG export " + n + " frames, cancelled repeat preserved completed run");
    }
}
