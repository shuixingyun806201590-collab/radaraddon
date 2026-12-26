import java.util.Arrays;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.transformer.IMixinTransformerFactory;
import org.spongepowered.asm.service.MixinService;

public final class DhUploadWeave extends ProbeService {
    public static void main(String[] args) throws Exception {
        MixinBootstrap.init();
        var service = (DhUploadWeave) MixinService.getService();
        var transformer = service.getInternal(IMixinTransformerFactory.class).createTransformer();
        com.llamalad7.mixinextras.MixinExtrasBootstrap.init();
        Mixins.addConfiguration("dh-upload-check.mixins.json");
        String name = "com.seibel.distanthorizons.core.render.LodRenderSection";
        byte[] raw;
        try (var in = service.getResourceAsStream(name.replace('.', '/') + ".class")) {
            raw = in.readAllBytes();
        }
        byte[] transformed = transformer.transformClassBytes(name, name, raw);
        assert !Arrays.equals(raw, transformed);
        var node = new ClassNode();
        new ClassReader(transformed).accept(node, 0);
        int increment = 0, pool = 0, admission = 0, rollback = 0, complete = 0;
        for (var method : node.methods) for (var op : method.instructions) {
            if (!(op instanceof MethodInsnNode call)) continue;
            assert !call.owner.startsWith("com/yourname/radaraddon");
            if (method.name.equals("uploadRenderDataToGpuAsync")) {
                if (call.name.equals("getAndIncrement")) increment++;
                if (call.name.equals("getPoolSize")) { assert increment == 1; pool++; }
                if (call.name.contains("$uploadLimit")) {
                    assert pool == 1;
                    // DH branches to the admitted path for oldCount <= limit.
                    // A -1 limit must fall through to the original rollback.
                    var compare = op.getNext();
                    while (compare.getOpcode() < 0) compare = compare.getNext();
                    assert compare.getOpcode() == Opcodes.IF_ICMPLE;
                    admission++;
                }
                if (call.name.equals("decrementAndGet")) { assert admission == 1; rollback++; }
            } else if (method.name.startsWith("lambda$uploadRenderDataToGpuAsync")
                    && call.name.equals("decrementAndGet")) complete++;
        }
        assert increment == 1 && pool == 1 && admission == 1 && rollback == 1 && complete == 1;
        System.out.println("PASS DH 2.4.5b original count, woven threshold, rollback and completion");
    }
}
