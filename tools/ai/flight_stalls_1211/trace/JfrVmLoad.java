import jdk.jfr.consumer.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;

/** Offline VM counters. Compilation durations are wall time, not CPU time. */
public final class JfrVmLoad {
    public static void main(String[] args)throws Exception {
        Path path=Path.of(args[0]);if(!Files.isRegularFile(path.resolveSibling("process-exit.json")))throw new IllegalStateException("Client still running");
        Instant start=Instant.parse(args[1]),end=Instant.parse(args[2]);
        var load=new TreeMap<String,double[]>();var comp=new TreeMap<String,Long>();var failures=new TreeMap<String,Long>();
        RecordedEvent first=null,last=null;
        try(var f=new RecordingFile(path)){while(f.hasMoreEvents()){
            var e=f.readEvent();String type=e.getEventType().getName();
            if(e.getStartTime().isBefore(start)||!e.getStartTime().isBefore(end))continue;
            if(type.equals("jdk.ThreadCPULoad")){
                var t=e.getThread();if(t==null)continue;String name=t.getJavaName()==null?t.getOSName():t.getJavaName();
                var row=load.computeIfAbsent(name,k->new double[3]);row[0]++;row[1]+=e.getFloat("user");row[2]+=e.getFloat("system");
            } else if(type.equals("jdk.CompilerStatistics")){
                if(first==null||e.getStartTime().isBefore(first.getStartTime()))first=e;
                if(last==null||e.getStartTime().isAfter(last.getStartTime()))last=e;
            }
            else if(type.equals("jdk.Compilation")){
                var t=e.getThread();String name=t==null?"unknown":t.getJavaName();
                comp.merge(name==null?"unknown":name,e.getDuration().toNanos(),Long::sum);
            } else if(type.equals("jdk.CompilationFailure"))failures.merge(e.getString("failureMessage"),1L,Long::sum);
        }}
        System.out.println("ThreadCPULoad mean raw machine fractions (not an interval integral):");
        load.entrySet().stream().sorted(Comparator.comparingDouble((Map.Entry<String,double[]> e)->-(e.getValue()[1]+e.getValue()[2])/e.getValue()[0])).limit(24)
            .forEach(e->{var v=e.getValue();System.out.printf(Locale.ROOT,"%s samples=%.0f user=%.6f system=%.6f%n",e.getKey(),v[0],v[1]/v[0],v[2]/v[0]);});
        if(first!=null&&last!=first)System.out.println("CompilerStatistics "+first.getStartTime()+".."+last.getStartTime()+" compileCountDelta="+(last.getLong("compileCount")-first.getLong("compileCount"))+" totalTimeSpentDeltaS="+(last.getDuration("totalTimeSpent").minus(first.getDuration("totalTimeSpent")).toNanos()/1e9));
        System.out.println("Compilation event wall durations (events starting inside [start,end), full duration may extend past end; NOT CPU): "+comp);
        System.out.println("Failures: "+failures);
    }
}
