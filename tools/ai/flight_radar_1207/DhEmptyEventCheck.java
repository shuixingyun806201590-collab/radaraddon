import com.seibel.distanthorizons.coreapi.DependencyInjection.ApiEventInjector;
import com.seibel.distanthorizons.api.methods.events.interfaces.*;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.*;
import com.yourname.radaraddon.compat.DhEmptyEventPatch;
import java.nio.file.*;
import java.util.jar.JarFile;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

public final class DhEmptyEventCheck {
    public interface Repeat extends IDhApiEvent<Object> {}
    public interface Once extends IDhApiOneTimeEvent<Object> {}
    public interface Cancel extends IDhApiCancelableEvent<Object> {}
    public static final class Listener implements Repeat {
        int calls;
        public void fireEvent(DhApiEventParam<Object> p) { calls++; }
    }
    public static final class Late implements Once {
        Object last;
        public void fireEvent(DhApiEventParam<Object> p) { last=p.value; }
    }
    public static final class Canceller implements Cancel {
        public void fireEvent(DhApiCancelableEventParam<Object> p) { p.cancelEvent(); }
    }
    public static final class Remove implements Repeat {
        int calls;
        public void fireEvent(DhApiEventParam<Object> p) { calls++; }
        public boolean removeAfterFiring() { return true; }
    }
    public static final class NotReady implements Repeat {
        public boolean getDelayedSetupComplete() { return false; }
        public void fireEvent(DhApiEventParam<Object> p) { throw new AssertionError("unready listener ran"); }
    }
    private static int checks;
    private static void check(boolean v) { if(!v)throw new AssertionError("check "+checks); checks++; }
    public static void main(String[] args) throws Exception {
        if(args[0].equals("patch")) {
            String name="com/seibel/distanthorizons/coreapi/DependencyInjection/ApiEventInjector.class";
            ClassNode node=new ClassNode();
            try(var jar=new JarFile(args[1])) { new ClassReader(jar.getInputStream(jar.getJarEntry(name))).accept(node,args.length>3 ? 0 : ClassReader.EXPAND_FRAMES); }
            check(DhEmptyEventPatch.apply(node));
            check(!DhEmptyEventPatch.apply(node));
            ClassWriter writer=new ClassWriter(ClassWriter.COMPUTE_MAXS); node.accept(writer);
            Path out=Path.of(args[2],name);Files.createDirectories(out.getParent());Files.write(out,writer.toByteArray());
            System.out.println("PATCH PASS "+checks);return;
        }
        var ctor=ApiEventInjector.class.getDeclaredConstructor();ctor.setAccessible(true);
        var injector=ctor.newInstance();
        check(!injector.fireAllEvents(Repeat.class,"none"));
        injector.fireAllEvents(Once.class,"remember-first");
        injector.fireAllEvents(Once.class,"second");
        var late=new Late();injector.bind(Once.class,late);
        check("remember-first".equals(late.last));
        var listener=new Listener();injector.bind(Repeat.class,listener);
        check(!injector.fireAllEvents(Repeat.class,"first") && listener.calls==1);
        check(injector.unbind(Repeat.class,Listener.class));
        check(!injector.fireAllEvents(Repeat.class,"empty-again") && listener.calls==1);
        var remove=new Remove();injector.bind(Repeat.class,remove);
        injector.fireAllEvents(Repeat.class,"remove");injector.fireAllEvents(Repeat.class,"removed");
        check(remove.calls==1);
        injector.bind(Cancel.class,new Canceller());
        check(injector.fireAllEvents(Cancel.class,"cancel"));
        injector.clear();check(!injector.fireAllEvents(Cancel.class,"cleared"));
        injector.bind(Repeat.class,new NotReady());
        boolean rejected=false;
        try { injector.fireAllEvents(Repeat.class,"unready"); } catch(IllegalStateException expected) { rejected=true; }
        check(rejected);injector.clear();
        var bean=(com.sun.management.ThreadMXBean)java.lang.management.ManagementFactory.getThreadMXBean();
        bean.setThreadAllocatedMemoryEnabled(true);long id=Thread.currentThread().getId();
        for(int i=0;i<1000;i++)injector.fireAllEvents(Repeat.class,null);
        long before=bean.getThreadAllocatedBytes(id);
        for(int i=0;i<100000;i++)injector.fireAllEvents(Repeat.class,null);
        long allocated=bean.getThreadAllocatedBytes(id)-before;
        System.out.println("SEMANTICS PASS "+checks+" emptyDispatchAllocated="+allocated+" calls=100000");
    }
}
