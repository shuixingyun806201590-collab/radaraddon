import java.nio.file.*;import java.util.*;import java.time.*;import jdk.jfr.consumer.*;
public class DhAbJfr {
 static long epoch,nano; static long[] lo=new long[10],hi=new long[10];
 static Map<String,Long> counts=new TreeMap<>();static Map<String,Double> waitMs=new TreeMap<>();
 static int phase(long ms){for(int i=1;i<=8;i++)if(ms>=lo[i]&&ms<=hi[i])return i;return -1;}
 static void count(String k){counts.merge(k,1L,Long::sum);}
 public static void main(String[] args)throws Exception{
  Path run=Path.of(args[0]);String s=Files.readString(run.resolve("whole-summary.txt"));var m=java.util.regex.Pattern.compile("utcMillis=(\\d+) nano=(\\d+)").matcher(s);if(!m.find())throw new Exception("clock");epoch=Long.parseLong(m.group(1));nano=Long.parseLong(m.group(2));Arrays.fill(lo,Long.MAX_VALUE);
  try(var lines=Files.lines(run.resolve("whole-frame.csv"))){lines.skip(1).forEach(l->{String[] a=l.split(",");int p=Integer.parseInt(a[1]);if(p>=1&&p<=8&&a[2].equals("runBegin")){long ms=epoch+(Long.parseLong(a[3])-nano)/1000000;lo[p]=Math.min(lo[p],ms);hi[p]=Math.max(hi[p],ms);}});}
  var out=run.resolve("dh-jfr.tsv");var waits=new StringBuilder("phase\tkind\tthread\tstartUtc\tdurationMs\tstack\n");
  try(var rf=new RecordingFile(run.resolve("whole-frame.jfr"))){while(rf.hasMoreEvents()){
   var e=rf.readEvent();String kind=e.getEventType().getName();long ms=e.getStartTime().toEpochMilli();int p=phase(ms);if(p<0)continue;
   boolean sample=kind.equals("jdk.ExecutionSample")||kind.equals("jdk.NativeMethodSample");
   RecordedThread t=sample?e.getThread("sampledThread"):(e.hasField("eventThread")?e.getThread():null);String thread=t==null||t.getJavaName()==null?"?":t.getJavaName();
   StringBuilder stack=new StringBuilder();if(e.getStackTrace()!=null)for(var f:e.getStackTrace().getFrames()){if(stack.length()>0)stack.append(";");stack.append(f.getMethod().getType().getName()).append('.').append(f.getMethod().getName());}
   String st=stack.toString(), lower=(thread+" "+st).toLowerCase(Locale.ROOT);boolean dh=lower.contains("distanthorizons")||thread.startsWith("DH-");
   if(sample){count(p+"\tallSamples\t"+thread);if(dh){count(p+"\tDHsamples\t"+thread);String cat=lower.contains("worldgen")||lower.contains("worldgen")||lower.contains("batchinggeneration")?"worldGeneration":lower.contains("full_data")||lower.contains("fulldata")||lower.contains("lod_builder")||lower.contains("renderdata")?"loadOrBuild":"other";count(p+"\tDHcategory\t"+cat);}}
   else if(e.getDuration().toNanos()>0&&(thread.equals("Render thread")||kind.equals("jdk.ZAllocationStall")||kind.equals("jdk.DataLoss"))){double dur=e.getDuration().toNanos()/1e6;String cat=p+"\t"+kind+"\t"+(dh?"DH":"other");waitMs.merge(cat,dur,Double::sum);if(dur>=10)waits.append(p).append('\t').append(kind).append('\t').append(thread).append('\t').append(e.getStartTime()).append('\t').append(dur).append('\t').append(st).append('\n');}
  }}
  StringBuilder b=new StringBuilder("phase\tmetric\tthreadOrCategory\tvalue\n");counts.forEach((k,v)->b.append(k).append('\t').append(v).append('\n'));waitMs.forEach((k,v)->b.append(k).append('\t').append(v).append('\n'));Files.writeString(out,b);Files.writeString(run.resolve("dh-waits.tsv"),waits);System.out.println(out);
 }
}
