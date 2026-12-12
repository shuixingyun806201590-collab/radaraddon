import com.yourname.radaraddon.client.ConventionalDebris;
import com.yourname.radaraddon.client.ConventionalShockwaveBurst;
import com.yourname.radaraddon.client.perf.ClientVisualBudget;
import com.yourname.radaraddon.world.FlightFramePressure;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import java.util.UUID;

public class StreakCheck {
    static void require(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        var field = ConventionalDebris.class.getDeclaredField("PARTICLES");
        field.setAccessible(true);
        List<?> live = (List<?>)field.get(null);
        UUID player = new UUID(1, 2);
        for (int tier=0; tier<=2; tier++) {
            FlightFramePressure.reset();
            long t=1_000_000_000L;
            FlightFramePressure.frame(player,t);
            for(int i=0;i<5;i++) FlightFramePressure.frame(player,t+=new long[]{16,40,60}[tier]*1_000_000L);
            require(FlightFramePressure.local()==tier);
            int cap=new int[]{512,192,48}[tier];
            for(boolean minimal:new boolean[]{false,true}) {
                ConventionalDebris.clear();
                ConventionalDebris.spawn(new ConventionalShockwaveBurst(Vec3.ZERO,0,36,2,0,1),minimal);
                require(live.isEmpty());
                for(int i=0;i<120;i++) {
                    ConventionalDebris.spawn(new ConventionalShockwaveBurst(Vec3.ZERO,0,36,0,0,i),minimal);
                    if(i==0) require(live.size()==(minimal?new int[]{28,14,4}:new int[]{57,29,8})[tier]);
                    require(live.size()<=cap*3/4);
                }
                require(live.size()==cap*3/4);
            }
            require(ClientVisualBudget.streaks(tier,cap-1,7,true)==1);
            require(ClientVisualBudget.streaks(tier,cap,7,true)==0);
            require(ClientVisualBudget.streaks(tier,512,57,false)==0);
        }
        ConventionalDebris.clear();
        require(live.isEmpty());
        System.out.println("PASS actual debris spawn, minimal, water, pressure tiers, saturation and cleanup");
    }
}
