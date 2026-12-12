package com.yourname.radaraddon.destruction;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Frozen affine frame for a single event. Translation is kept relative to its center. */
public final class DestructionDomain {
    final long shipId;final String dimension;final Vec3 origin,x,y,z;final AABB bounds;
    transient ServerLevel bound;
    boolean suppressSpills;
    DestructionDomain(long id,String dim,Vec3 o,Vec3 x,Vec3 y,Vec3 z,AABB bounds){this.shipId=id;dimension=dim;origin=o;this.x=x;this.y=y;this.z=z;this.bounds=bounds;}
    public static DestructionDomain terrain(ServerLevel level,Vec3 center){var d=new DestructionDomain(0,level.dimension().location().toString(),center,new Vec3(1,0,0),new Vec3(0,1,0),new Vec3(0,0,1),null);d.bound=level;return d;}
    public static DestructionDomain ship(ServerLevel level,Object ship,Vec3 center){
        Vec3 o=VsPhysics.pointToLocal(ship,center,false),a=VsPhysics.pointToLocal(ship,center.add(1,0,0),false),b=VsPhysics.pointToLocal(ship,center.add(0,1,0),false),c=VsPhysics.pointToLocal(ship,center.add(0,0,1),false);
        if(o==null||a==null||b==null||c==null||VsPhysics.localBounds(ship)==null)return null;
        if(!finite(o)||!finite(a)||!finite(b)||!finite(c)||Math.abs(a.subtract(o).dot(b.subtract(o).cross(c.subtract(o))))<1e-12)return null;
        Object found=VsPhysics.shipLevel(level,ship);
        ServerLevel shipLevel=found instanceof ServerLevel s?s:level;
        var d=new DestructionDomain(VsPhysics.shipId(ship),shipLevel.dimension().location().toString(),o,a.subtract(o),b.subtract(o),c.subtract(o),VsPhysics.localBounds(ship));
        d.bound=shipLevel;return d;
    }
    private static boolean finite(Vec3 p){return Double.isFinite(p.x)&&Double.isFinite(p.y)&&Double.isFinite(p.z);}
    Vec3 vector(Vec3 d){return x.scale(d.x).add(y.scale(d.y)).add(z.scale(d.z));}
    Vec3 worldOffset(Vec3 local){Vec3 p=local.subtract(origin);double det=x.dot(y.cross(z));return new Vec3(p.dot(y.cross(z))/det,p.dot(z.cross(x))/det,p.dot(x.cross(y))/det);}
    CompoundTag save(){CompoundTag n=new CompoundTag();n.putLong("ship",shipId);if(suppressSpills)n.putBoolean("suppressSpills",true);n.putString("dim",dimension);put(n,"o",origin);put(n,"x",x);put(n,"y",y);put(n,"z",z);if(bounds!=null){put(n,"lo",new Vec3(bounds.minX,bounds.minY,bounds.minZ));put(n,"hi",new Vec3(bounds.maxX,bounds.maxY,bounds.maxZ));}return n;}
    static DestructionDomain load(CompoundTag n){var domain=new DestructionDomain(n.getLong("ship"),n.getString("dim"),get(n,"o"),get(n,"x"),get(n,"y"),get(n,"z"),n.contains("loX")?new AABB(get(n,"lo"),get(n,"hi")):null);domain.suppressSpills=n.getBoolean("suppressSpills");return domain;}
    static void put(CompoundTag n,String k,Vec3 v){n.putDouble(k+"X",v.x);n.putDouble(k+"Y",v.y);n.putDouble(k+"Z",v.z);}
    static Vec3 get(CompoundTag n,String k){return new Vec3(n.getDouble(k+"X"),n.getDouble(k+"Y"),n.getDouble(k+"Z"));}
}
