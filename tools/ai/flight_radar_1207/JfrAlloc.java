import jdk.jfr.consumer.*;import java.nio.file.*;import java.util.*;
public class JfrAlloc {
 public static void main(String[] a)throws Exception{
  java.time.Instant cutoff=java.time.Instant.parse(a[1]);
  java.time.Instant end=a.length>2?java.time.Instant.parse(a[2]):java.time.Instant.MAX;
  Set<Long> seen=new HashSet<>(); Map<String,Long> weights=new HashMap<>();Map<String,Integer> counts=new HashMap<>();
  try(var r=new RecordingFile(Path.of(a[0]))){while(r.hasMoreEvents()){
   var e=r.readEvent();if(!e.getEventType().getName().equals("jdk.ObjectAllocationSample"))continue;
   if(e.getStartTime().isBefore(cutoff)||!e.getStartTime().isBefore(end))continue; var t=e.getThread();if(t==null || seen.add(t.getJavaThreadId()))continue;String thread=t==null?"?":t.getJavaName();StringBuilder s=new StringBuilder(thread+" "+e.getClass("objectClass").getName()+" ");
   var stack=e.getStackTrace();if(stack!=null){int n=0;for(var f:stack.getFrames()){if(n++>=7)break;s.append(f.getMethod().getType().getName()).append('.').append(f.getMethod().getName()).append(" > ");}}
   weights.merge(s.toString(),e.getLong("weight"),Long::sum);counts.merge(s.toString(),1,Integer::sum);
  }}
  weights.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()).limit(18).forEach(e->System.out.printf(java.util.Locale.ROOT,"%.1f MiB samples=%d %s%n",e.getValue()/1048576.,counts.get(e.getKey()),e.getKey()));
 }
}
