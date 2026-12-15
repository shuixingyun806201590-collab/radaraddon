import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import com.yourname.radaraddon.dhground.DhGroundObjectFlightScan;
import com.yourname.radaraddon.dhground.DhGroundObjectScan;
import java.util.HashSet;
import java.util.Set;

/** Deterministic read queue only. Every selected page is available one service
 * opportunity later. This does not measure Minecraft FPS or GPU coverage. */
public final class FlightChecks {
    static long page(double x, double z) {
        return DhGroundObjectChunk.key((int)Math.floor(x/64), (int)Math.floor(z/64));
    }

    static void direction(double angle) {
        double x=-21298.25, z=-1075.375, vx=Math.cos(angle), vz=Math.sin(angle);
        var scan=new DhGroundObjectFlightScan();
        scan.position(x-vx*8,z-vz*8,false);
        scan.position(x,z,true);
        var fallback=new DhGroundObjectScan();
        Set<Long> expected=new HashSet<>(), actual=new HashSet<>();
        for(int i=-354;i<-312;i++) for(int j=-38;j<4;j++) {
            double dx=i*64+32-x,dz=j*64+32-z;
            double along=vx*dx+vz*dz, side=vx*dz-vz*dx;
            if(along>=128 && along<1024 && side>=-96 && side<96)
                expected.add(DhGroundObjectChunk.key(i,j));
        }
        for(int i=0;i<expected.size();i++) assert actual.add(scan.nextPage(2048,fallback));
        assert actual.equals(expected);
        assert scan.priority(384*vx,384*vz)<scan.priority(-224*vx,-224*vz);
        assert scan.priority(384*vx,384*vz)>scan.priority(32*vx,32*vz);
        scan.position(x-vx*8,z-vz*8,true);
        assert scan.priority(384*vx,384*vz)>scan.priority(-224*vx,-224*vz);
        long key=scan.nextPage(2048,fallback);
        assert (DhGroundObjectChunk.x(key)*64+32-x)*vx+(DhGroundObjectChunk.z(key)*64+32-z)*vz<0;
        for(int i=0;i<22;i++)scan.position(x-vx*8,z-vz*8,true);
        assert !scan.moving();
        assert scan.priority(300,400)==250000;
    }

    static void cruise(double speed, double angle, int interval) {
        double vx=Math.cos(angle),vz=Math.sin(angle),x=-21298.25,z=-1075.375;
        var scan=new DhGroundObjectFlightScan();
        var near=new DhGroundObjectScan();
        var far=new DhGroundObjectScan();
        Set<Long> known=new HashSet<>();
        int turn=0,seen=0,probes=0,center=0,centerTotal=0;
        int ax=0,az=0;
        long pending=Long.MIN_VALUE;
        for(int tick=0;tick<400;tick++){
            x+=speed*vx/20; z+=speed*vz/20;
            scan.position(x,z,tick>0);
            int cx=(int)Math.floor(x/16), cz=(int)Math.floor(z/16);
            if(Math.abs(cx-ax)>=8||Math.abs(cz-az)>=8){
                ax=cx;az=cz;near.reset(cx>>2,cz>>2,8);far.reset(cx>>2,cz>>2,33);
            }
            if(tick%interval==0) {
                if(pending!=Long.MIN_VALUE)known.add(pending);
                pending=Long.MIN_VALUE;
                turn++;
                for(int attempt=0;attempt<4;attempt++){
                    long p=scan.candidate(2048,near,far,turn,attempt);
                    if(known.contains(p))continue;
                    pending=p;break;
                }
            }
            if(tick<80)continue;
            for(int f=128;f<=512;f+=64) for(int s=-64;s<=64;s+=64) {
                boolean hit=known.contains(page(x+vx*f-vz*s,z+vz*f+vx*s));
                if(hit)seen++;
                probes++;
                if(s==0){if(hit)center++;centerTotal++;}
            }
        }
        assert center * 100 >= centerTotal * 95 : "centreline falls behind";
        assert seen * 100 >= probes * (speed == 250 && interval == 2 ? 70 : 95) : "flanks fall behind";
        System.out.printf("queue speed=%.0f angle=%.2f every=%dt centre=%d/%d corridor=%d/%d%n",
                speed,angle,interval,center,centerTotal,seen,probes);
    }

    public static void main(String[] args){
        for(int a=0;a<360;a+=5) direction(Math.toRadians(a));
        for(int interval:new int[]{1,2})for(double speed:new double[]{120,250})
            for(double angle:new double[]{0,Math.PI/4})cruise(speed,angle,interval);
    }
}
