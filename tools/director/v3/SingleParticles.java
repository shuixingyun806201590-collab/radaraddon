package field92probe;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.client.director.DirectorClient;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.particles.ParticleOptions;

/** Only the isolated, paused set. One vanilla particle step per published source tick. */
public final class SingleParticles {
    private static final Set<Particle> smoke=Collections.newSetFromMap(new IdentityHashMap<>());
    private static int last=-1,first,steps,held,accepted,distant,peak,duplicates;
    private static float fraction;
    private static boolean advancing;

    private SingleParticles() {}
    public static boolean active() {
        return V3.hold && (V3.replay || V3.pickup) && DirectorClient.mainExportView();
    }
    public static boolean hold() {
        if(advancing || !active())return false;
        held++;
        return true;
    }
    public static float fraction(float client) { return active() && last>=0 ? fraction : client; }
    static int first(){return first;}
    static void begin(double time,int previous) {
        if(!active())return;
        int now=(int)time;
        fraction=(float)(time-now);
        if(previous>=0 && now>=previous && now-previous<=3)return;
        // Seek or new take. Drop old particles and pending additions before, never after, delivery.
        var mc=Minecraft.getInstance();
        mc.particleEngine.setLevel(mc.level);
        smoke.clear();
        last=-1;
        first=now;
    }
    public static void advance(int now) {
        if(!active() || now==last)return;
        advancing=true;
        try {
            Minecraft.getInstance().particleEngine.tick();
            last=now;
            steps++;
            smoke.removeIf(p->!p.isAlive());
            peak=Math.max(peak,smoke.size());
            if(!smoke.isEmpty() && now%20==0)V3.report("native smoke tick="+now+" alive="+smoke.size()+" beyond32="+distant);
        } finally { advancing=false; }
    }
    public static void observe(ParticleOptions options,Particle particle,double x,double y,double z) {
        if(particle==null || !active())return;
        var type=options.getType();
        if(type!=MianbaosModernwarfareModParticleTypes.SHELLRACKEXPLODEPRACTICLEGRAY.get()
                && type!=MianbaosModernwarfareModParticleTypes.SHELLRACKEXPLODEPRACTICLEBLACKSMALL.get())return;
        if(smoke.size()<256)smoke.add(particle);
        accepted++;
        if(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(x,y,z)>1024)distant++;
    }
    public static void duplicate(){duplicates++;}
    static void report() {
        V3.report("particle sourceTicks="+steps+" suppressedWallTicks="+held+" nativeSmoke="+accepted
                +" beyond32="+distant+" peakAlive="+peak+" duplicateCuesSkipped="+duplicates);
        smoke.clear();
        steps=held=accepted=distant=peak=duplicates=0;
        last=-1;
    }
}
