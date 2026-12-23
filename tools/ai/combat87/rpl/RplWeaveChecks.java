import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.transformer.IMixinTransformerFactory;
import org.spongepowered.asm.service.MixinService;

/** Weave real 2.1.1 first. Only replace the clock afterwards to exercise both sides of the 2 ms boundary. */
public final class RplWeaveChecks extends ProbeService {
    public static void main(String[] args) throws Exception {
        MixinBootstrap.init();
        var svc = (RplWeaveChecks)MixinService.getService();
        var transformer = svc.getInternal(IMixinTransformerFactory.class).createTransformer();
        Mixins.addConfiguration("rpl-check.mixins.json");
        String name = "rbasamoyai.ritchiesprojectilelib.chunkloading.ChunkManager";
        String path = name.replace('.', '/') + ".class";
        byte[] raw;
        try (var stream = svc.getResourceAsStream(path)) {
            raw = stream.readAllBytes();
        }
        byte[] woven = transformer.transformClassBytes(name, name, raw);
        assert !Arrays.equals(raw, woven);
        var node = new ClassNode();
        new ClassReader(woven).accept(node, 0);
        int start = 0, yield = 0, record = 0, dequeue = 0, clocks = 0;
        for (var method : node.methods) for (var op : method.instructions) {
            if (!(op instanceof MethodInsnNode call)) continue;
            assert !call.owner.startsWith("com/yourname/radaraddon");
            if (method.name.equals("tick")) {
                if (call.name.contains("radar87$start")) start++;
                if (call.name.contains("radar87$yieldBeforeColdRead")) yield++;
                if (call.name.contains("radar87$record")) record++;
                if (call.name.equals("dequeueLong")) {
                    assert yield == 1 : "no guard before dequeue";
                    dequeue++;
                }
            }
            if (call.owner.equals("java/lang/System") && call.name.equals("nanoTime")) {
                call.owner = "net/minecraft/server/level/ServerLevel";
                clocks++;
            }
        }
        assert start == 1 && yield == 1 && record >= 1 && dequeue == 1 && clocks >= 3;
        var out = new ClassWriter(0);
        node.accept(out);
        Files.createDirectories(Path.of(path).getParent());
        Files.write(Path.of(path), out.toByteArray());
        System.out.println("PASS RPL 2.1.1 SRG weave, entry / redirect before dequeue / return");
    }
}
