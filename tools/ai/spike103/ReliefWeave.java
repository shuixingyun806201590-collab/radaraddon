import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.transformer.IMixinTransformerFactory;
import org.spongepowered.asm.service.MixinService;

public final class ReliefWeave extends ProbeService {
    public static void main(String[] args) throws Exception {
        MixinBootstrap.init();
        var service = (ReliefWeave) MixinService.getService();
        var transformer = service.getInternal(IMixinTransformerFactory.class).createTransformer();
        com.llamalad7.mixinextras.MixinExtrasBootstrap.init();
        Mixins.addConfiguration("view.mixins.json");
        String name = "net.minecraft.client.server.IntegratedServer";
        var node = new ClassNode();
        String path = name.replace('.', '/') + ".class";
        if (args.length==0) {
            try (var in = service.getResourceAsStream(path)) { new ClassReader(in).accept(node,0); }
        } else {
            try (var zip = new java.util.zip.ZipFile(args[0]); var in = zip.getInputStream(zip.getEntry(path))) {
                new ClassReader(in).accept(node,0);
            }
        }
        String tick=args.length==0?"tickServer":"m_5705_";
        var writer=new ClassWriter(0);
        node.accept(writer);
        var out = new ClassNode();
        new ClassReader(transformer.transformClassBytes(name,name,writer.toByteArray())).accept(out,0);
        int max=0,hook=0,view=0,sim=0;
        for(var m:out.methods) if(m.name.equals(tick)) for(var op:m.instructions) {
            if (!(op instanceof MethodInsnNode call)) continue;
            if (call.owner.equals("java/lang/Math") && call.name.equals("max")) max++;
            if (call.name.contains("$relieveView")) { assert max==1 && view==0; hook++; }
            if (call.name.equals(args.length==0?"setViewDistance":"m_11217_")) { assert hook==1 && max==1; view++; }
            if (call.name.equals(args.length==0?"setSimulationDistance":"m_184211_")) { assert max==2 && hook==1; sim++; }
        }
        assert hook==1 && view==1 && sim==1;
        System.out.println("PASS "+tick+" one view hook, simulation untouched");
    }
}
