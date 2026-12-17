import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.*;
import java.util.*;
import kotlin.Pair;
import kotlin.Unit;
import kotlin.jvm.functions.*;
import kotlin.jvm.internal.Ref;
import net.minecraft.server.MinecraftServer;
import org.joml.primitives.AABBi;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.*;
import org.objectweb.asm.tree.*;
import org.valkyrienskies.core.api.ships.ServerShip;

/** Run the actual woven event body and pose filter in isolation with mock ship state.
 * Pass check_hooks.py's woven directory, put VS's nested API and joml-primitives first. */
public class PlacementChecks extends ClassLoader {
    public static class Flag implements LocalBooleanRef {
        boolean value;
        public void init(boolean b) { value=b; }
        public void set(boolean b) { value=b; }
        public boolean get() { return value; }
    }
    public static class Tick {
        public MinecraftServer component1() { return null; }
    }
    public static class Item {
        List<?> ships;
        int calls, unsubscribed;
        public List<?> getCreatedShips() { return ships; }
        public Map<?,?> getCenterPositions() { return Map.of(); }
        public Function0<Unit> getEntityCreationFn() { return () -> Unit.INSTANCE; }
        public Function3<Object,Object,Object,Unit> getPostPlacementFn() {
            return (a,b,c) -> { assert a==ships; calls++; return Unit.INSTANCE; };
        }
    }
    private Class<?> extract(Path dir, String name) throws Exception {
        String owner="net/spaceeye/vmod/schematic/"+name;
        ClassNode node=new ClassNode();
        new ClassReader(Files.readAllBytes(dir.resolve(owner+".class"))).accept(node,0);
        node.fields.clear();
        node.interfaces.clear();
        node.superName="java/lang/Object";
        node.methods.removeIf(m -> !m.name.contains("radaraddon$") && !m.name.equals("lambda$1$lambda$0"));
        node.methods.forEach(m -> m.access = Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC);
        node.innerClasses.clear();
        node.nestMembers=null;
        ClassWriter out=new ClassWriter(0);
        node.accept(new ClassRemapper(out,new SimpleRemapper(Map.of(
            owner, "Test"+name,
            "net/spaceeye/vmod/schematic/SchematicActionsQueue$SchemPlacementItem","PlacementChecks$Item",
            "net/spaceeye/vmod/events/SessionEvents$ServerOnTick","PlacementChecks$Tick",
            "com/llamalad7/mixinextras/sugar/impl/ref/generated/LocalBooleanRefImpl","PlacementChecks$Flag"))));
        byte[] bytes=out.toByteArray();
        return defineClass(null,bytes,0,bytes.length);
    }
    static ServerShip ship(int id, boolean[] live) {
        return (ServerShip) Proxy.newProxyInstance(PlacementChecks.class.getClassLoader(),
                new Class[]{ServerShip.class}, (p,m,a)->switch(m.getName()) {
                    case "getId" -> (long)id;
                    case "getShipAABB" -> live[id] ? new AABBi() : null;
                    case "getTransformProvider" -> null;
                    default -> throw new AssertionError(m);
                });
    }
    public static void main(String[] args) throws Exception {
        var loader=new PlacementChecks();
        var q=loader.extract(Path.of(args[0]),"SchematicActionsQueue");
        var b=loader.extract(Path.of(args[0]),"VModShipSchematicV2Kt");
        Method tick=q.getDeclaredMethod("lambda$1$lambda$0",Ref.IntRef.class,Item.class,Tick.class,Function0.class);
        Method pairs=Arrays.stream(b.getDeclaredMethods()).filter(m->m.getName().endsWith("$readyPairs")).findFirst().orElseThrow();
        for (int readyAt:new int[]{1,3,4,19,42,43,99}) {
            boolean[] live={true,false,true};
            var a=ship(0,live); var middle=ship(1,live); var c=ship(2,live);
            Item item=new Item();
            item.ships=List.of(new Pair<>(0L,a),new Pair<>(1L,middle),new Pair<>(2L,c));
            var poses=List.of(new Pair<>(a,"A"),new Pair<>(middle,"B"),new Pair<>(c,"C"));
            Ref.IntRef counter=new Ref.IntRef();
            Function0<Unit> done=()->{item.unsubscribed++;return Unit.INSTANCE;};
            int finish=Math.max(3,Math.min(43,readyAt));
            for(int i=1;i<=finish;i++){
                live[1]=i>=readyAt;
                assert tick.invoke(null,counter,item,new Tick(),done)==Unit.INSTANCE;
                assert counter.element==i;
                assert item.calls==(i==finish?1:0) && item.unsubscribed==item.calls;
            }
            List<?> out=(List<?>)pairs.invoke(null,poses);
            if(live[1]) assert out==poses;
            else {
                assert out.size()==2 && out.get(0)==poses.get(0) && out.get(1)==poses.get(2);
                Arrays.fill(live,false);
                assert ((List<?>)pairs.invoke(null,poses)).isEmpty();
            }
            assert poses.size()==3 && item.ships.size()==3;
        }
        System.out.println("PASS woven callback: immediate, delayed, timeout, unsubscription, pose identity and empty group");
    }
}
