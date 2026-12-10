import jdk.jfr.consumer.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
public class JfrAllocation {
 public static void main(String[] args)throws Exception {
  Map<String,Long> first=new HashMap<>(),last=new HashMap<>();Instant start=null,end=null;long samples=0;
  try(var file=new RecordingFile(Path.of(args[0]))){while(file.hasMoreEvents()){
   var e=file.readEvent();if(!e.getEventType().getName().equals("jdk.ThreadAllocationStatistics"))continue;
   var thread=e.getThread("thread");if(thread==null)continue;
   String name=thread.getJavaThreadId()+" "+thread.getJavaName();long allocated=e.getLong("allocated");
   first.merge(name,allocated,Math::min);last.merge(name,allocated,Math::max);samples++;
   if(start==null||e.getStartTime().isBefore(start))start=e.getStartTime();if(end==null||e.getStartTime().isAfter(end))end=e.getStartTime();
  }}
  System.out.println("statistics="+samples+" elapsed="+(start==null?0:Duration.between(start,end).toMillis()/1000.0));
  last.replaceAll((k,v)->v-first.get(k));System.out.println("TOTAL_GiB="+last.values().stream().mapToLong(Long::longValue).sum()/1073741824.0);
  last.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()).limit(20).forEach(e->System.out.println(e.getValue()/1073741824.0+" GiB "+e.getKey()));
 }
}
