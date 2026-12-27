package field92probe;

import com.yourname.radaraddon.campaign.soldier.SoldierMob;
import com.yourname.radaraddon.campaign.soldier.SoldierPose;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.Mob;
import java.io.IOException;
import java.lang.invoke.VarHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;

/** Only the 24 actors in this shoot, 1101 samples apiece. Retained until this isolated process exits. */
final class FrontPose {
    private static final FrontPose[] cast=new FrontPose[24];
    private static final ArrayList<String> headings=new ArrayList<>(cast.length*(Board.LENGTH/5+1));
    private static VarHandle proxies;
    private static EntityDataAccessor<Byte> types;
    private static boolean reported;
    private static int last;
    final String key;
    final byte kind;
    final byte[] pose=new byte[Board.LENGTH+1];
    final int[] fired=new int[Board.LENGTH+1];
    final float[] distance=new float[Board.LENGTH+1];
    double x,z,previous=-1;
    int shots;
    SoldierMob proxy;

    // Paired with Stage.soldier on the same server tick under the Stage.class lock.
    static void heading(int rec,String group,Mob m){
        headings.add(rec+" "+group+" "+m.getUUID()+" "+m.getYRot()+" "+m.getXRot());
    }
    static void flush(Path root)throws IOException{
        synchronized(Stage.class){
            Files.write(root.resolve("headings.txt"),headings);
        }
    }

    private FrontPose(SoldierMob soldier) {
        Mob m=soldier;
        key="living_"+m.getUUID();
        kind=(byte)soldier.kind();
        x=m.getX();
        z=m.getZ();
    }

    static void record(int i,int rec,SoldierMob soldier,boolean shot) {
        if(rec<0 || rec>Board.LENGTH || Board.mode>2)return;
        FrontPose track=cast[i];
        if(track==null)cast[i]=track=new FrontPose(soldier);
        if(shot)track.shots++;
        track.fired[rec]=track.shots;
        track.pose[rec]=(byte)soldier.pose();
        Mob m=soldier;
        double step=Math.hypot(m.getX()-track.x,m.getZ()-track.z);
        track.distance[rec]=(rec==0?0:track.distance[rec-1])+(float)step;
        track.x=m.getX();
        track.z=m.getZ();
        last=Math.max(last,rec);
    }

    @SuppressWarnings("unchecked")
    static void apply(Object playback,double exportRec) {
        if(!Board.enabled || playback==null || exportRec<0 || last==0)return;
        try{
            if(proxies==null){
                proxies=Board.bind(playback.getClass(),"doubles");
                types=(EntityDataAccessor<Byte>)Board.bind(SoldierMob.class,"DATA_KIND").get();
            }
            // The map contains only playback doubles. Do not touch the live soldiers.
            Map<?,?> models=(Map<?,?>)proxies.get(playback);
            int n=0;
            for(var source:cast){
                if(source==null || !(models.get(source.key) instanceof SoldierMob copy))continue;
                source.sample(copy,Math.min(last,exportRec));
                n++;
            }
            if(n>0 && !reported){Board.note("source-clock soldier pose proxies "+n);reported=true;}
        }catch(Throwable t){Board.stop(t);}
    }

    private double stride(double t){
        int i=(int)t;
        return distance[i]+(t-i)*(distance[Math.min(last,i+1)]-distance[i]);
    }
    private void sample(SoldierMob actor,double rec){
        if(actor==proxy && rec==previous)return;
        Mob m=actor;
        boolean reset=actor!=proxy || previous>rec || rec-previous>3;
        if(reset)m.getEntityData().set(types,kind);
        int i=(int)rec;
        // Vanilla updates the walk accumulator once per tick; split that distance across the sampled video frames.
        double was=reset?Math.max(0,rec-2./3):previous;
        double walked=Math.max(0,stride(rec)-stride(was));
        float advance=(float)Math.min(Math.max(.01,rec-was),4*walked);
        int actual=pose[i];
        if(advance>.09 && (actual==SoldierPose.HOLD || actual==SoldierPose.AIM))
            actual=SoldierPose.WALK;
        m.walkAnimation.update(advance,1f);
        actor.setSoldierPose(actual);
        if(fired[i]>fired[(int)was])actor.fired();
        proxy=actor;
        previous=rec;
    }
}
