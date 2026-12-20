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
public final class TurretCheck {
    public static void main(String[] args) throws Exception {
        boolean srg = args.length > 0 && args[0].equals("srg");
        List<URL> urls = new ArrayList<>();
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) urls.add(Path.of(entry).toUri().toURL());
        Launch.blackboard = new HashMap<>();
        Launch.classLoader = new LaunchClassLoader(urls.toArray(URL[]::new));
        Launch.classLoader.addClassLoaderExclusion("org.spongepowered.");
        Launch.classLoader.addClassLoaderExclusion("org.objectweb.asm.");
        Launch.classLoader.addClassLoaderExclusion("surfacecheck.");
        MixinBootstrap.init();com.llamalad7.mixinextras.MixinExtrasBootstrap.init();
        Mixins.addConfiguration("turret-test.json");
        if(args.length>1)Mixins.addConfiguration("turret-vs-test.json");
        Method phase = MixinEnvironment.class.getDeclaredMethod("gotoPhase", MixinEnvironment.Phase.class);
        phase.setAccessible(true); phase.invoke(null, MixinEnvironment.Phase.DEFAULT);
        MixinEnvironment.getCurrentEnvironment().setSide(MixinEnvironment.Side.SERVER);
        IMixinTransformer transformer = (IMixinTransformer) MixinEnvironment.getCurrentEnvironment().getActiveTransformer();
        if (transformer == null) {
            Constructor<?> constructor = Class.forName("org.spongepowered.asm.mixin.transformer.MixinTransformer").getDeclaredConstructor();
            constructor.setAccessible(true); transformer = (IMixinTransformer) constructor.newInstance();
        }

        String name="net.minecraft.server.level.ChunkMap$TrackedEntity";
        byte[] bytes=TurretCheck.class.getClassLoader().getResourceAsStream(name.replace('.','/')+".class").readAllBytes();
        ClassNode c=new ClassNode();new ClassReader(transformer.transformClassBytes(name,name,bytes)).accept(c,0);
        int range=0,seat=0,ctor=0,vs=0;
        for(MethodNode m:c.methods)if(m.name.equals("<init>"))for(var ins:m.instructions)
            if(ins instanceof MethodInsnNode a && a.name.contains("radaraddon$capture"))ctor++;
        for(MethodNode m:c.methods)if(m.name.equals(srg?"m_140497_":"updatePlayer")){
            for(var ins:m.instructions)if(ins instanceof MethodInsnNode a){
                if(a.name.contains("includeShips") || a.name.contains("skipWierdCheck"))vs++;
                if(a.name.contains("radaraddon$turretRange"))range++;
                if(a.name.contains("radaraddon$occupiedSeatDistance"))seat++;
            }
        }
        if(args.length>1 && vs!=2)throw new AssertionError("VS "+vs);
        if(ctor!=1 || range!=1 || seat!=1)throw new AssertionError(range+" "+seat);
        System.out.println("PASS TrackedEntity "+args[0]+" range="+range+" seat="+seat);
    }
}
