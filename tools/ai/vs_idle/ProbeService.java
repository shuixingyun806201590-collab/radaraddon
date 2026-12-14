import java.io.*;
import java.net.URL;
import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.launch.platform.container.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.transformer.*;
import org.spongepowered.asm.service.*;

/** Offline Mixin 0.8.5 host. Output is a scratch classpath, never the installed VS jar. */
public class ProbeService extends MixinServiceAbstract implements IClassProvider, IClassBytecodeProvider, IGlobalPropertyService {
    public String getName() { return "vs-idle-test"; }
    public boolean isValid() { return true; }
    public IClassProvider getClassProvider() { return this; }
    public IClassBytecodeProvider getBytecodeProvider() { return this; }
    public ITransformerProvider getTransformerProvider() { return null; }
    public IClassTracker getClassTracker() { return null; }
    public IMixinAuditTrail getAuditTrail() { return null; }
    public Collection<String> getPlatformAgents() { return List.of(); }
    public IContainerHandle getPrimaryContainer() { return new ContainerHandleVirtual("probe"); }
    public InputStream getResourceAsStream(String name) { return getClass().getClassLoader().getResourceAsStream(name); }
    public URL[] getClassPath() { return new URL[0]; }
    public Class<?> findClass(String n) throws ClassNotFoundException { return findClass(n,false); }
    public Class<?> findClass(String n,boolean b) throws ClassNotFoundException { return Class.forName(n,b,getClass().getClassLoader()); }
    public Class<?> findAgentClass(String n,boolean b) throws ClassNotFoundException { return findClass(n,b); }
    public ClassNode getClassNode(String n) throws IOException,ClassNotFoundException { return getClassNode(n,false); }
    public ClassNode getClassNode(String n,boolean b) throws IOException,ClassNotFoundException {
        ClassNode node = new ClassNode();
        try (var in = getResourceAsStream(n.replace('.','/')+".class")) {
            if (in == null) throw new ClassNotFoundException(n);
            new ClassReader(in).accept(node,0);
        }
        return node;
    }
    record Key(String key) implements IPropertyKey {}
    private final Map<IPropertyKey,Object> props = new HashMap<>();
    public IPropertyKey resolveKey(String s) { return new Key(s); }
    public <T> T getProperty(IPropertyKey k) { return getProperty(k,null); }
    public void setProperty(IPropertyKey k,Object v) { props.put(k,v); }
    @SuppressWarnings("unchecked")
    public <T> T getProperty(IPropertyKey k,T def) { return (T)props.getOrDefault(k,def); }
    public String getPropertyString(IPropertyKey k,String def) { return String.valueOf(props.getOrDefault(k,def)); }
    public MixinEnvironment.Phase getInitialPhase() { return MixinEnvironment.Phase.DEFAULT; }

    public static void main(String[] args) throws Exception {
        MixinBootstrap.init();
        var svc = (ProbeService)MixinService.getService();
        var transformer = svc.getInternal(IMixinTransformerFactory.class).createTransformer();
        com.llamalad7.mixinextras.MixinExtrasBootstrap.init();
        if (args.length>1 && args[1].equals("before")) Mixins.addConfiguration("vsafe.probe.json");
        Mixins.addConfiguration("probe.mixins.json");
        if (args.length>1 && args[1].equals("after")) Mixins.addConfiguration("vsafe.probe.json");
        for (String suffix : List.of("physics_api_krunch.KrunchNativePhysicsWorldIsland",
                "physics_api_krunch.KrunchNativePhysicsWorldReference","core.impl.game.ships.PhysShipImpl",
                "mod.common.util.GameTickForceApplier","core.impl.shadow.Aq","core.impl.shadow.Aq$d$a$1$a")) {
            String name = "org.valkyrienskies."+suffix;
            String path = name.replace('.','/')+".class";
            byte[] raw = svc.getResourceAsStream(path).readAllBytes();
            byte[] out = transformer.transformClassBytes(name,name,raw);
            if (Arrays.equals(raw,out)) throw new AssertionError("No mixin applied to "+name);
            Path dest = Path.of(args[0],path);
            Files.createDirectories(dest.getParent());
            Files.write(dest,out);
            System.out.println("Woven "+name);
        }
    }
}
