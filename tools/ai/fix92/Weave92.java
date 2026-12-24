import java.lang.reflect.Proxy;
import java.util.*;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.*;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.transformer.IMixinTransformerFactory;
import org.spongepowered.asm.service.MixinService;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.api.ships.QueryableShipData;

public class Weave92 extends ProbeService {
    static final String job = "net.spaceeye.vmod.schematic.SchematicActionsQueue$SchemPlacementItem";
    static final String map = "xaero.map.MapProcessor";

    static void groups() throws Exception {
        var cl = Weave92.class.getClassLoader();
        var ship = Proxy.newProxyInstance(cl, new Class[]{Ship.class}, (o,m,a) -> null);
        var ships = Proxy.newProxyInstance(cl, new Class[]{QueryableShipData.class},
                (o,m,a) -> ((Long)a[0] == 11L || (Long)a[0] == 12L) ? ship : null);
        var filter = Class.forName("com.yourname.radaraddon.mixin.vmod.MixinPlacementEntities")
                .getDeclaredMethod("radaraddon$validGroups", Map.class, Map.class, Map.class, QueryableShipData.class);
        filter.setAccessible(true);
        var data = new LinkedHashMap<Long,List<Integer>>();
        for (long i : new long[]{2,5,3,1,4,6}) data.put(i, i == 6 ? List.of() : List.of(1));
        var ids = Map.of(1L,11L, 2L,12L, 4L,14L, 5L,11L);
        var infos = Map.of(1L,1, 2L,1, 3L,1, 4L,1);
        var clean = (Map<?,?>) filter.invoke(null, Collections.unmodifiableMap(data), ids, infos, ships);
        assert data.size()==6 && new ArrayList<>(clean.keySet()).equals(List.of(2L,1L));
        assert filter.invoke(null,clean,ids,infos,ships)==clean;
        assert ((Map<?,?>)filter.invoke(null,data,Map.of(),infos,ships)).isEmpty();
        System.out.println("PASS mixed valid/orphan/empty, no mutation, stable order, healthy fast path");
    }
    public static void main(String[] args) throws Exception {
        groups();
        MixinBootstrap.init();
        var transformer = ((Weave92)MixinService.getService()).getInternal(IMixinTransformerFactory.class).createTransformer();
        com.llamalad7.mixinextras.MixinExtrasBootstrap.init();
        Mixins.addConfiguration("fix92.mixins.json");
        for (String name : List.of(job,map)) {
            String owner = name.replace('.', '/');
            try (var in = Weave92.class.getClassLoader().getResourceAsStream(owner + ".class")) {
                byte[] raw = in.readAllBytes();
                ClassNode node = new ClassNode();
                new ClassReader(transformer.transformClassBytes(name,name,raw)).accept(node,0);
                List<String> calls = new ArrayList<>();
                for (var m : node.methods) for (var op : m.instructions) {
                    if (op instanceof TypeInsnNode t) assert !t.desc.contains("MixinPlacementEntities");
                    if (!(op instanceof MethodInsnNode c)) continue;
                    if (m.name.equals("place$lambda$38") || m.name.equals("onRenderProcess")) calls.add(c.name);
                    assert !c.owner.contains("MixinPlacementEntities");
                }
                if (name.equals(job)) {
                    int i = calls.indexOf("getEntityData");
                    assert i >= 0 && calls.get(i+1).contains("$restore") && calls.get(i+2).equals("entrySet") : calls;
                } else {
                    assert calls.stream().filter(c -> c.contains("$tileAllowance")).count()==1;
                    assert calls.stream().anyMatch(c -> c.contains("$tileCost"));
                    assert calls.contains("preUpload") && calls.contains("postUpload");
                }
                System.out.println("PASS woven " + name);
            }
        }
    }
}
