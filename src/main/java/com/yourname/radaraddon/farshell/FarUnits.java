package com.yourname.radaraddon.farshell;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;

/** Server-thread adapter for logistics. Call once per pose interval, using stable source IDs.
 * Angular convention for update: Minecraft degrees. dynamic takes blueprint to world directly.
 * Velocity is blocks/tick. Position is the geometric centre of the blueprint. */
public final class FarUnits {
    public static final int SILENT=1, STOPPED=2, DESTROYED=4;
    static FarDamageSink damage;
    static Provider provider;
    private FarUnits(){}
    public static void onDamage(FarDamageSink sink){damage=sink;}
    public static void define(ServerLevel level,String name,Map<BlockPos,BlockState> cells){
        if(provider!=null)provider.define(level,name,cells);
    }
    public static long update(ServerLevel level,long id,String blueprint,Vec3 center,float yaw,Vec3 velocity,boolean sea){
        return submit(level,id,blueprint,center,new Quaternionf().rotationY((float)Math.toRadians(-yaw)),velocity,1,-1,sea?"ship":"ground");
    }
    public static long dynamic(ServerLevel level,long id,String blueprint,Vec3 center,Quaternionfc rotation,Vec3 velocity,float hp,int entityId){
        return submit(level,id,blueprint,center,rotation,velocity,hp,entityId,"transport");
    }
    private static long submit(ServerLevel l,long id,String name,Vec3 center,Quaternionfc q,Vec3 v,float hp,int entity,String type){
        if(provider==null || id<=0 || name==null || name.isBlank() || !Double.isFinite(center.lengthSqr()+v.lengthSqr())
                || !Float.isFinite(q.lengthSquared()) || q.lengthSquared()<1e-6f || !Float.isFinite(hp))return 0;
        if(hp<=0){remove(l,id);return 0;}
        return provider.update(l,id,name,center,q,v,Math.min(hp,1),entity,type);
    }
    public static int disabled(ServerLevel level,long id){return provider==null?0:provider.disabled(level,id);}
    public static void remove(ServerLevel level,long id){if(provider!=null)provider.remove(level,id);}
    interface Provider {
        void define(ServerLevel level,String name,Map<BlockPos,BlockState> cells);
        long update(ServerLevel l,long id,String name,Vec3 center,Quaternionfc q,Vec3 v,float hp,int entity,String type);
        int disabled(ServerLevel l,long id);
        void remove(ServerLevel l,long id);
    }
}
