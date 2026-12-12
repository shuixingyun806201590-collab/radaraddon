package surfacecheck;

import net.minecraft.launchwrapper.Launch;
import net.minecraft.launchwrapper.LaunchClassLoader;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;

import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Exercises the real Mixin transformer against vanilla 1.20.1 class bytes, without starting Forge/a world. */
public final class ContinentMixinChecks {
    public static void main(String[] args) throws Exception {
        boolean srg = args.length > 0 && args[0].equals("srg");
        List<URL> urls = new ArrayList<>();
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) urls.add(Path.of(entry).toUri().toURL());
        Launch.blackboard = new HashMap<>();
        Launch.classLoader = new LaunchClassLoader(urls.toArray(URL[]::new));
        Launch.classLoader.addClassLoaderExclusion("org.spongepowered.");
        Launch.classLoader.addClassLoaderExclusion("org.objectweb.asm.");
        Launch.classLoader.addClassLoaderExclusion("surfacecheck.");
        MixinBootstrap.init();
        Mixins.addConfiguration("surface-mixins.json");
        Method phase = MixinEnvironment.class.getDeclaredMethod("gotoPhase", MixinEnvironment.Phase.class);
        phase.setAccessible(true); phase.invoke(null, MixinEnvironment.Phase.DEFAULT);
        MixinEnvironment.getCurrentEnvironment().setSide(MixinEnvironment.Side.SERVER);
        IMixinTransformer transformer = (IMixinTransformer) MixinEnvironment.getCurrentEnvironment().getActiveTransformer();
        if (transformer == null) {
            Constructor<?> constructor = Class.forName("org.spongepowered.asm.mixin.transformer.MixinTransformer").getDeclaredConstructor();
            constructor.setAccessible(true); transformer = (IMixinTransformer) constructor.newInstance();
        }
        Map<String, Map<String, String>> targets = Map.of(
                "net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator", Map.of("applyCarvers", "m_213679_", "generatorSettings", "m_224341_"),
                "net.minecraft.world.level.levelgen.structure.Structure", Map.of("generate", "m_226596_"),
                "net.minecraft.world.level.levelgen.feature.TreeFeature", Map.of("place", "m_142674_"),
                "net.minecraft.world.level.levelgen.feature.LakeFeature", Map.of("place", "m_142674_"),
                "net.minecraft.world.level.levelgen.feature.SpringFeature", Map.of("place", "m_142674_"));
        int transformed = 0, callbackCalls = 0;
        for (var target : targets.entrySet()) {
            String name = target.getKey(); byte[] bytes;
            try (InputStream input = ContinentMixinChecks.class.getClassLoader().getResourceAsStream(name.replace('.', '/') + ".class")) {
                if (input == null) throw new AssertionError("Missing native target " + name);
                bytes = input.readAllBytes();
            }
            if (srg) {
                // Targeted runtime-name check, not a claimed reobfJar: rename the native injection methods using
                // the independently checked MCPConfig joined.tsrg names and leave the real bytecode/descriptors intact.
                ClassNode original = new ClassNode(); new ClassReader(bytes).accept(original, 0);
                for (MethodNode method : original.methods) method.name = target.getValue().getOrDefault(method.name, method.name);
                ClassWriter writer = new ClassWriter(0); original.accept(writer); bytes = writer.toByteArray();
            }
            byte[] output = transformer.transformClassBytes(name, name, bytes);
            ClassNode result = new ClassNode(); new ClassReader(output).accept(result, 0);
            int calls = 0;
            for (MethodNode method : result.methods) {
                for (var instruction : method.instructions) if (instruction instanceof MethodInsnNode call
                        && call.owner.equals(name.replace('.', '/')) && call.name.contains("radaraddon$")) calls++;
            }
            int required = name.endsWith("NoiseBasedChunkGenerator") ? 3 : 1;
            if (calls < required) throw new AssertionError("Mixin callback missing from " + name + ": " + calls + " < " + required);
            Path path = Path.of("transformed-" + (srg ? "srg" : "named"), name.replace('.', '/') + ".class");
            Files.createDirectories(path.getParent()); Files.write(path, output);
            transformed++; callbackCalls += calls;
            System.out.println("TRANSFORMED " + name + " callbacks=" + calls);
        }
        System.out.println("PASS actual Mixin transformation mode=" + (srg ? "MCPConfig-targeted-SRG" : "Mojmap")
                + " nativeTargets=" + transformed + " callbackCalls=" + callbackCalls);
    }
}
