import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import jdk.jfr.consumer.RecordingFile;

/** Pairs of JFR path and the benchmark BATTLE_BEGIN epoch in milliseconds.
 * Only compare runs with a full 20s of controlled flight. Allocation sample
 * weights estimate traffic, not retained bytes or GC duration. */
class FlightAllocations {
    public static void main(String[] args) throws Exception {
        for (int i=0;i<args.length;i+=2) report(Path.of(args[i]),Long.parseLong(args[i+1]));
    }

    static void report(Path file, long origin) throws Exception {
        Map<String,Long> callers=new HashMap<>(), groups=new HashMap<>();
        long pauses=0, pauseCount=0, longest=0;
        long bytes=0, samples=0, first=Long.MAX_VALUE, last=Long.MIN_VALUE;
        try (var recording=new RecordingFile(file)) {
            while (recording.hasMoreEvents()) {
                var event=recording.readEvent();
                long ms=event.getStartTime().toEpochMilli()-origin;
                if(ms<0 || ms>=20000) continue;
                if(event.getEventType().getName().equals("jdk.GarbageCollection")) {
                    long us=event.getDuration("sumOfPauses").toNanos()/1000;
                    longest=Math.max(longest,event.getDuration("longestPause").toNanos()/1000);
                    pauses+=us;
                    pauseCount++;
                }
                if(!event.getEventType().getName().equals("jdk.ObjectAllocationSample")) continue;
                long weight=event.getLong("weight");
                bytes+=weight;
                samples++;
                first=Math.min(ms,first);
                last=Math.max(ms,last);
                String group=event.getThread()==null ? "?" : event.getThread().getJavaName();
                groups.merge(group.replaceAll("[0-9]+","#"),weight,Long::sum);
                if(event.getStackTrace()==null) continue;
                for (var frame:event.getStackTrace().getFrames()) {
                    var method=frame.getMethod();
                    String name=method.getType().getName();
                    if(name.startsWith("com.yourname.radaraddon.")) {
                        callers.merge(name.substring(name.lastIndexOf(".")+1)+"."+method.getName(),weight,Long::sum);
                        break;
                    }
                }
            }
        }
        if(first>250 || last<19750) throw new IllegalArgumentException("partial JFR: "+first+".."+last);
        System.out.printf(Locale.ROOT,"%s samples=%d range=%d..%d estimated=%.1f MiB/s%n",file.getFileName(),samples,first,last,bytes/20971520.0);
        System.out.printf(Locale.ROOT,"  collections=%d total=%.1f ms max=%.1f ms%n",pauseCount,pauses/1000.,longest/1000.);
        for (var map:List.of(groups,callers)) {
            map.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()).limit(10)
                    .forEach(e->System.out.printf(Locale.ROOT,"  %6.1f MiB/s %s%n",e.getValue()/20971520.0,e.getKey()));
        }
    }
}
