package haihou.frame.continuity;

import io.homo.superresolution.core.graphics.impl.texture.TextureFormat;
import io.homo.superresolution.core.graphics.impl.texture.TextureType;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;

/**
 * Offline release check. Put the built attachment first, then pinned SR, its
 * Vulkan binding and Forge's Nashorn/ASM on the classpath. Requires no GPU.
 */
public final class ContinuityHookChecks {
    private static final String PKG = "haihou/frame/continuity/";
    private static final ClassLoader LOADER = ContinuityHookChecks.class.getClassLoader();

    private static void check(boolean success, String name) {
        if (!success) throw new AssertionError(name);
    }

    public static void main(String[] args) throws Exception {
        for (var format : new TextureFormat[]{TextureFormat.R32F, TextureFormat.RG16F}) {
            CaptureInput input = CaptureInput.of("unused", format, 2560, 1511);
            check(input.getWidth()==2560 && input.getHeight()==1511, "metadata extent");
            check(input.getTextureFormat()==format && input.getTextureType()==TextureType.Texture2D, "metadata format");
            try {
                input.handle();
                throw new AssertionError("metadata has handle");
            } catch (IllegalStateException expected) {}
        }
        var engine = new NashornScriptEngineFactory().getScriptEngine();
        try (var js=LOADER.getResourceAsStream("haihou_native_inputs.js")) {
            engine.eval(new String(js.readAllBytes(), StandardCharsets.UTF_8));
        }
        engine.eval("var hooks=initializeCoreMod()");
        String[] hooks = {"direct_write","early_cleanup","real_capture","real_reserve","real_dispatch","history_tracking","real_retired","pulse_present"};
        String[] expect = {"flip,flipMotion","release","queueWait,snapshot","admit","admit,dispatch","historyCount","retired","present"};
        for (int i=0;i<hooks.length;i++) {
            engine.put("key", hooks[i]);
            String owner=engine.eval("hooks[key].target.class").toString().replace('.','/');
            String name=engine.eval("hooks[key].target.methodName").toString();
            String desc=engine.eval("hooks[key].target.methodDesc").toString();
            var type = new ClassNode();
            try (var bytes=LOADER.getResourceAsStream(owner+".class")) {
                new ClassReader(bytes).accept(type,0);
            }
            MethodNode method=type.methods.stream().filter(m->name.equals(m.name) && desc.equals(m.desc)).findFirst().orElseThrow();
            engine.put("method",method);
            engine.eval("hooks[key].transformer(method)");
            var calls = new java.util.TreeSet<String>();
            for (var insn:method.instructions) {
                if (!(insn instanceof MethodInsnNode call) || !call.owner.startsWith(PKG)) continue;
                var api=Class.forName(call.owner.replace('/','.'),false,LOADER);
                check(java.util.Arrays.stream(api.getMethods()).anyMatch(m->Modifier.isStatic(m.getModifiers())
                        && call.name.equals(m.getName()) && call.desc.equals(org.objectweb.asm.Type.getMethodDescriptor(m))),
                        call.owner+"."+call.name);
                calls.add(call.name);
            }
            check(String.join(",",calls).equals(expect[i]),hooks[i]+" "+calls);
            new Analyzer<>(new BasicVerifier()).analyze(type.name, method);
            var writer = new ClassWriter(0);
            type.accept(writer);
            new ClassReader(writer.toByteArray());
            System.out.println("PASS "+hooks[i]+" "+calls);
        }
    }
}
