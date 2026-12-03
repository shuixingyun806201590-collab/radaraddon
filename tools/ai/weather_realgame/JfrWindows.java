import java.nio.file.*;import java.time.*;import jdk.jfr.consumer.*;
/** Coarse ten-second sample windows, not exact frame causality or CPU percentages. */
public class JfrWindows {
 public static void main(String[] a)throws Exception{
  Instant start=null;try(var r=new RecordingFile(Path.of(a[0]))){while(r.hasMoreEvents()){var e=r.readEvent();if(e.getEventType().getName().equals("jdk.ExecutionSample")&&(start==null||e.getStartTime().isBefore(start)))start=e.getStartTime();}}
  if(start==null)throw new IllegalStateException("No samples");long[][] c=new long[12][6];
  try(var r=new RecordingFile(Path.of(a[0]))){while(r.hasMoreEvents()){var e=r.readEvent();long ms=Duration.between(start,e.getStartTime()).toMillis();if(ms<0||ms>=120000)continue;int i=(int)(ms/10000);String k=e.getEventType().getName();
   if(k.equals("jdk.ExecutionSample")||k.equals("jdk.NativeMethodSample")){var t=e.getThread("sampledThread");String n=t==null?"":t.getJavaName();c[i][0]++;if(n.startsWith("DH-World Gen"))c[i][1]++;if(n.equals("radaraddon-gps-seed"))c[i][2]++;if(n.equals("Render thread"))c[i][3]++;}
   if(k.equals("jdk.GCPhasePause"))c[i][4]+=e.getDuration().toNanos();if(k.equals("jdk.ZAllocationStall"))c[i][5]++;}}
  System.out.println("startSeconds,endSeconds,samples,DHGenerationSamples,GPSSeedSamples,renderSamples,gcPauseNs,allocationStalls");for(int i=0;i<c.length;i++)if(c[i][0]>0)System.out.println(i*10+","+(i+1)*10+","+c[i][0]+","+c[i][1]+","+c[i][2]+","+c[i][3]+","+c[i][4]+","+c[i][5]);
 }
}
