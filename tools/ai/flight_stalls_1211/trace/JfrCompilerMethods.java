import jdk.jfr.consumer.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;

/** Offline method-level leads; compilation duration is wall time, never CPU time. */
public final class JfrCompilerMethods {
    static String method(RecordedEvent e) {
        RecordedMethod m=e.getValue("method");
        return m==null?"unknown":m.getType().getName()+"."+m.getName()+m.getDescriptor();
    }
    public static void main(String[] args) throws Exception {
        Path path=Path.of(args[0]);
        if(!Files.isRegularFile(path.resolveSibling("process-exit.json")))throw new IllegalStateException("Client still running");
        Instant start=Instant.parse(args[1]),end=Instant.parse(args[2]);
        if(!end.isAfter(start))throw new IllegalArgumentException("Invalid interval");
        var methods=new TreeMap<String,long[]>();
        var reasons=new TreeMap<String,Long>();
        var deoptMethods=new TreeMap<String,Long>();
        var failures=new TreeMap<String,Long>();
        long compilations=0,deopts=0;
        try(var f=new RecordingFile(path)) { while(f.hasMoreEvents()) {
            var e=f.readEvent();String type=e.getEventType().getName();
            if(type.equals("jdk.Compilation")) {
                Instant a=e.getStartTime().isAfter(start)?e.getStartTime():start;
                Instant b=e.getEndTime().isBefore(end)?e.getEndTime():end;
                if(!b.isAfter(a))continue;
                compilations++;
                var row=methods.computeIfAbsent(method(e)+" level="+e.getInt("compileLevel"),k->new long[3]);
                long ns=Duration.between(a,b).toNanos();row[0]++;row[1]+=ns;row[2]=Math.max(row[2],ns);
            } else if(!e.getStartTime().isBefore(start)&&e.getStartTime().isBefore(end)) {
                if(type.equals("jdk.Deoptimization")) {
                    deopts++;reasons.merge(e.getString("reason")+" / "+e.getString("action"),1L,Long::sum);
                    deoptMethods.merge(method(e),1L,Long::sum);
                } else if(type.equals("jdk.CompilationFailure"))failures.merge(e.getString("failureMessage"),1L,Long::sum);
            }
        }}
        System.out.println("WINDOW "+start+".."+end);
        System.out.println("Compilation events overlapping window="+compilations+"; clipped WALL duration, NOT CPU. Event thresholds may omit short compilations; methods include descriptors and levels.");
        methods.entrySet().stream().sorted(Comparator.comparingLong((Map.Entry<String,long[]> e)->-e.getValue()[1])).limit(40)
            .forEach(e->{var r=e.getValue();System.out.printf(Locale.ROOT,"count=%d clippedWallS=%.6f maxClippedWallS=%.6f %s%n",r[0],r[1]/1e9,r[2]/1e9,e.getKey());});
        System.out.println("Deoptimization events="+deopts+"; counts do not imply recompilation CPU cost. Reasons="+reasons);
        deoptMethods.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()).limit(30)
            .forEach(e->System.out.println("DEOPT "+e.getValue()+" "+e.getKey()));
        System.out.println("Compilation failures="+failures);
    }
}
