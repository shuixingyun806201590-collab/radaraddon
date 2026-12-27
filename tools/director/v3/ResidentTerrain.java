package field92probe;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraftforge.fml.ModList;

/** One in-memory API override in the disposable recording process. No external config is written. */
final class ResidentTerrain {
    private ResidentTerrain() {}
    static void prepare() throws Throwable {
        if(!ModList.get().isLoaded("distanthorizons"))return;
        var api=MethodHandles.publicLookup();
        String pkg="com.seibel.distanthorizons.api.";
        String config=pkg+"interfaces.config.";
        var delayed=Class.forName(pkg+"DhApi$Delayed");
        var type=Class.forName(config+"IDhApiConfig");
        var graphics=Class.forName(config+"client.IDhApiGraphicsConfig");
        var value=Class.forName(config+"IDhApiConfigValue");
        Object root=api.findStaticGetter(delayed,"configs",type).invoke();
        if(root==null)throw new IllegalStateException("DH not ready");
        Object settings=api.findVirtual(type,"graphics",MethodType.methodType(graphics)).invoke(root);
        Object enabled=api.findVirtual(graphics,"renderingEnabled",MethodType.methodType(value)).invoke(settings);
        var get=api.findVirtual(value,"getValue",MethodType.methodType(Object.class));
        if(!Boolean.FALSE.equals(get.invoke(enabled)))
            api.findVirtual(value,"setValue",MethodType.methodType(boolean.class,Object.class)).invoke(enabled,Boolean.FALSE);
        if(!Boolean.FALSE.equals(get.invoke(enabled)))throw new IllegalStateException("DH override rejected");
        V3.report("isolated filming DH API rendering=false, native terrain only");
    }
}
