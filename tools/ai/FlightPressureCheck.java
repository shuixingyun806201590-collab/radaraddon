import com.yourname.radaraddon.world.FlightFramePressure;
import java.nio.file.*;
import java.util.*;

public class FlightPressureCheck {
    public static void main(String[] args) throws Exception {
        UUID id = UUID.randomUUID();
        long now = 1;
        for (int i=0; i<100; i++) FlightFramePressure.frame(id, now += 33_333_333L);
        assert FlightFramePressure.local() == 0;
        for (int i=0; i<3; i++) FlightFramePressure.frame(id, now += 41_000_000L);
        assert FlightFramePressure.local() == 1;
        assert !FlightFramePressure.skipDebris() && !FlightFramePressure.skipDebris() && FlightFramePressure.skipDebris();
        FlightFramePressure.frame(id, now += 41_000_000L);
        assert !FlightFramePressure.skipDebris();
        FlightFramePressure.frame(id, now += 180_000_000L);
        assert FlightFramePressure.local() == 2 && FlightFramePressure.skipDebris();
        assert FlightFramePressure.forFlight(id, now, 90, 0) == 2;
        assert FlightFramePressure.forFlight(UUID.randomUUID(), now, 90, 0) == 0;
        assert FlightFramePressure.forFlight(id, now, 90, -2) == 0;
        assert FlightFramePressure.forFlight(id, now, 20, 1) == 0;
        assert FlightFramePressure.forFlight(id, now, Double.NaN, 1) == 0;
        assert FlightFramePressure.forFlight(id, now+2_100_000_000L, 90, 0) == 0;
        assert FlightFramePressure.batch(6, 2)==3 && FlightFramePressure.batch(1, 1)==1;
        assert FlightFramePressure.radius(5,true,2)==3 && FlightFramePressure.radius(7,false,2)==4;
        for(int i=0;i<93;i++) FlightFramePressure.frame(id,now+=16_000_000L);
        assert FlightFramePressure.local()==2;
        for(int i=0;i<30;i++) FlightFramePressure.frame(id,now+=16_000_000L);
        assert FlightFramePressure.local()==1;
        for(int i=0;i<100;i++) FlightFramePressure.frame(id,now+=16_000_000L);
        assert FlightFramePressure.local()==0;
        FlightFramePressure.reset();
        System.out.println("PASS policy");
        if (args.length==0) return;
        try(var reader=Files.newBufferedReader(Path.of(args[0]))) {
            var keys=Arrays.asList(reader.readLine().split(","));
            int[] totals=new int[3], window=new int[3];
            long icons=0;
            for(String line;(line=reader.readLine())!=null;) {
                var row=line.split(",");
                double ms=Double.parseDouble(row[keys.indexOf("t_ms")]);
                FlightFramePressure.frame(id, (long)(ms*1e6));
                int tier=FlightFramePressure.local();
                totals[tier]++;
                if(ms>=180000 && ms<215000) {
                    window[tier]++;
                    if(tier==2) icons+=(long)Double.parseDouble(row[keys.indexOf("icon_count")]);
                }
            }
            System.out.println("All frames "+Arrays.toString(totals)+" 180-215s "+Arrays.toString(window)+" tier2 icon calls in window "+icons);
        }
    }
}
