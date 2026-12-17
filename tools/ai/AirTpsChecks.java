import java.lang.reflect.Method;
import java.util.Random;
import java.util.function.LongPredicate;
import net.minecraft.world.level.ChunkPos;

/** Run against mapped classes and the Forge compile classpath with assertions on. */
public class AirTpsChecks {
    static Method trace;
    static double bound(double x,double z,double u,double v,LongPredicate ready) throws Exception{
        return (double)trace.invoke(null,x,z,u,v,ready);
    }
    public static void main(String[] args)throws Exception{
        trace=Class.forName("com.yourname.radaraddon.mixin.vmod.MixinLoadedToolRay")
                .getDeclaredMethod("radaraddon$loaded",double.class,double.class,double.class,double.class,LongPredicate.class);
        trace.setAccessible(true);
        LongPredicate center=k->k==ChunkPos.asLong(0,0);
        assert bound(5,5,5,5,center)==1;
        assert bound(-5,5,5,5,center)==0;
        assert bound(1,1,15,15,center)==1;
        assert bound(1,1,16,16,center)<1;
        assert bound(4,4,32,32,k->k!=ChunkPos.asLong(0,1))<.43;
        assert bound(-5,-10,-30,-10,k->k==ChunkPos.asLong(-1,-1))<.44;
        assert bound(5,5,Double.NaN,0,center)==0;
        Random r=new Random(77431);
        for(int i=0;i<10000;i++){
            double x=r.nextDouble()*2000-1000,z=r.nextDouble()*2000-1000;
            double dx=r.nextDouble()*8000-4000,dz=r.nextDouble()*8000-4000;
            int cx=(int)Math.floor(x/16),cz=(int)Math.floor(z/16),radius=r.nextInt(18);
            LongPredicate box=k->Math.abs(ChunkPos.getX(k)-cx)<=radius&&Math.abs(ChunkPos.getZ(k)-cz)<=radius;
            double t=bound(x,z,x+dx,z+dz,box);
            double ex=((cx+(dx>0?radius+1:-radius))*16-x)/dx;
            double ez=((cz+(dz>0?radius+1:-radius))*16-z)/dz;
            double expected=Math.min(1,Math.min(ex,ez));
            assert t>=0&&t<=1&&Math.abs(expected-t)<4e-7 : i+" "+expected+" "+t;
            if(t>0)assert box.test(ChunkPos.asLong((int)Math.floor((x+dx*t*1.0000001)/16),
                    (int)Math.floor((z+dz*t*1.0000001)/16)));
        }
        System.out.println("PASS 10007 loaded ray paths");
    }
}
