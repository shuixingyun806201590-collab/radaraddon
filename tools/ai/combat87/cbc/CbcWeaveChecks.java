import java.util.Arrays;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.mixin.transformer.IMixinTransformerFactory;
import org.spongepowered.asm.service.MixinService;

/** Offline Mixin host from tools/ai/vs_idle/ProbeService.java. Use -ea and the pack CBC jar first. */
public final class CbcWeaveChecks extends ProbeService {
    private static int calls(ClassNode type, String fragment) {
        int n = 0;
        for (var method : type.methods) for (var op : method.instructions) {
            if (op instanceof MethodInsnNode call && call.name.contains(fragment)) n++;
        }
        return n;
    }

    private static void verify(IMixinTransformer transformer, String leaf, boolean smoke) throws Exception {
        String name = "rbasamoyai.createbigcannons.munitions.autocannon." + leaf;
        byte[] raw;
        try (var stream = CbcWeaveChecks.class.getClassLoader().getResourceAsStream(name.replace('.', '/') + ".class")) {
            raw = stream.readAllBytes();
        }
        byte[] woven = transformer.transformClassBytes(name, name, raw);
        assert !Arrays.equals(raw, woven);
        ClassNode node = new ClassNode();
        new ClassReader(woven).accept(node, 0);
        if (smoke) {
            assert calls(node, "$trailBegin") == 1;
            assert calls(node, "$trailFinish") > 0;
            assert calls(node, "$trailParticle") == 2;
            assert calls(node, "$smokeLife") == 2;
            assert calls(node, "m_6485_") == 2;
        } else {
            assert calls(node, "$beginDraw") == 1;
            assert calls(node, "$endDraw") > 0;
            assert calls(node, "isTracer") == 2;
            assert calls(node, "m_6299_") == 2;
        }
        for (var method : node.methods) for (var op : method.instructions) {
            if (op instanceof MethodInsnNode call) assert !call.owner.startsWith("com/yourname/radaraddon");
        }
        System.out.println("PASS " + leaf + " woven");
    }

    public static void main(String[] args) throws Exception {
        MixinBootstrap.init();
        var service = (CbcWeaveChecks)MixinService.getService();
        var transformer = service.getInternal(IMixinTransformerFactory.class).createTransformer();
        com.llamalad7.mixinextras.MixinExtrasBootstrap.init();
        Mixins.addConfiguration("cbc-check.mixins.json");
        verify(transformer, "AbstractAutocannonProjectile", true);
        verify(transformer, "AutocannonProjectileRenderer", false);
    }
}
