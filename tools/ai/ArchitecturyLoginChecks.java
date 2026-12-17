import java.lang.reflect.*;
import java.net.URL;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.launchwrapper.Launch;
import net.minecraft.launchwrapper.LaunchClassLoader;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;

/** Offline. Classpath: candidate first, Architectury Forge, LaunchWrapper, Mojmap dev libraries.
 * Run with -ea --add-opens java.base/java.util=ALL-UNNAMED. Argument: one channel ID per line. */
public class ArchitecturyLoginChecks extends ClassLoader {
    private static final String TARGET="dev.architectury.networking.forge.NetworkManagerImpl";
    private static Class<?> isolate(byte[] bytes,boolean patched) {
        ClassNode c=new ClassNode();
        new ClassReader(bytes).accept(c,0);
        int registrations=0, snapshots=0;
        for(var m:c.methods)for(var i:m.instructions)if(i instanceof MethodInsnNode call){
            if(call.name.contains("radaraddon$registerChannel"))registrations++;
            if(call.name.contains("radaraddon$loginChannels"))snapshots++;
            if(call.name.equals("m_130085_"))call.name="writeResourceLocation";
        }
        if(patched)assert registrations==4&&snapshots==1:registrations+"/"+snapshots;
        // Retain the real encoder and its injected methods. Never bootstrap Forge channel listeners here.
        c.methods.removeIf(m->!m.name.equals("sendSyncPacket")&&!m.name.contains("radaraddon$"));
        c.fields.clear();
        ClassWriter w=new ClassWriter(0);
        c.accept(w);
        byte[] test=w.toByteArray();
        return new ArchitecturyLoginChecks().defineClass(TARGET,test,0,test.length);
    }
    static Method method(Class<?> c,String token){
        Method m=Arrays.stream(c.getDeclaredMethods()).filter(x->x.getName().contains(token)).findFirst().orElseThrow();
        m.setAccessible(true);
        return m;
    }
    static List<ResourceLocation> packet(Method encode,Map<?,?> table)throws Exception{
        FriendlyByteBuf buf=(FriendlyByteBuf)encode.invoke(null,table);
        try{
            int n=buf.readInt();
            List<ResourceLocation> ids=new ArrayList<>();
            for(int i=0;i<n;i++)ids.add(buf.readResourceLocation());
            assert buf.readableBytes()==0;
            return ids;
        }finally{buf.release();}
    }
    static void reproduce(Method old,Map<?,?> table)throws Exception{
        try{packet(old,table);throw new AssertionError("expected invalid login");}
        catch(InvocationTargetException e){if(!(e.getCause() instanceof NullPointerException))throw e;}
    }
    public static void main(String[] args)throws Exception{
        var urls=new ArrayList<URL>();
        for(String path:System.getProperty("java.class.path").split(java.io.File.pathSeparator))urls.add(Path.of(path).toUri().toURL());
        Launch.blackboard=new HashMap<>();
        Launch.classLoader=new LaunchClassLoader(urls.toArray(URL[]::new));
        Launch.classLoader.addClassLoaderExclusion("org.spongepowered.");
        Launch.classLoader.addClassLoaderExclusion("org.objectweb.asm.");
        MixinBootstrap.init();
        Mixins.addConfiguration("arch-login-check.json");
        Method phase=MixinEnvironment.class.getDeclaredMethod("gotoPhase",MixinEnvironment.Phase.class);
        phase.setAccessible(true);phase.invoke(null,MixinEnvironment.Phase.DEFAULT);
        MixinEnvironment.getCurrentEnvironment().setSide(MixinEnvironment.Side.SERVER);
        var transformer=(IMixinTransformer)MixinEnvironment.getCurrentEnvironment().getActiveTransformer();
        if(transformer==null){
            var ctor=Class.forName("org.spongepowered.asm.mixin.transformer.MixinTransformer").getDeclaredConstructor();
            ctor.setAccessible(true);transformer=(IMixinTransformer)ctor.newInstance();
        }
        byte[] bytes=ArchitecturyLoginChecks.class.getClassLoader().getResourceAsStream(TARGET.replace('.','/')+".class").readAllBytes();
        Class<?> transformed=isolate(transformer.transformClassBytes(TARGET,TARGET,bytes),true);
        Method before=method(isolate(bytes,false),"sendSyncPacket");
        Method after=method(transformed,"sendSyncPacket");
        Method register=method(transformed,"radaraddon$registerChannel");
        var table=new HashMap<ResourceLocation,Integer>();
        for(String line:Files.readAllLines(Path.of(args[0])))table.put(new ResourceLocation(line),1);
        var expected=packet(before,table);
        assert !expected.isEmpty()&&expected.equals(packet(after,table));
        var bad=new HashMap<>(table);
        bad.put(null,2);
        reproduce(before,bad);
        assert packet(after,bad).equals(bad.keySet().stream().filter(Objects::nonNull).toList());
        Field size=HashMap.class.getDeclaredField("size");
        size.setAccessible(true);size.setInt(table,table.size()+1);
        reproduce(before,table);
        assert expected.equals(packet(after,table));
        var work=new HashMap<ResourceLocation,Integer>();
        var pool=Executors.newFixedThreadPool(9);
        try{
            List<Future<?>> jobs=new ArrayList<>();
            for(int i=0;i<8;i++){
                int worker=i;
                jobs.add(pool.submit(()->{
                    for(int j=0;j<500;j++)register.invoke(null,work,new ResourceLocation("test",worker+"/"+j),worker);
                    return null;
                }));
            }
            jobs.add(pool.submit(()->{
                for(int j=0;j<20;j++){
                    var ids=packet(after,work);
                    assert new HashSet<>(ids).size()==ids.size();
                }
                return null;
            }));
            for(var f:jobs)f.get();
            assert work.size()==4000&&packet(after,work).equals(new ArrayList<>(work.keySet()));
        }finally{pool.shutdownNow();}
        System.out.println("PASS 4 writes + 1 snapshot, "+expected.size()+" real IDs, 2 reproduced NPEs, 4000 concurrent registrations");
    }
}
