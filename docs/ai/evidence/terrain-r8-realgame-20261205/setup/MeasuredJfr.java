import java.nio.file.*;import java.util.*;import jdk.jfr.consumer.*;
public class MeasuredJfr {
 static long epoch,nano;static long[] lo=new long[10],hi=new long[10];
 static int phase(long ms){for(int i=1;i<=8;i++)if(ms>=lo[i]&&ms<=hi[i])return i;return -1;}
 static Map<String,Long> tops=new HashMap<>(),paths=new HashMap<>(),totals=new HashMap<>();
 static void add(Map<String,Long> m,String k){m.merge(k,1L,Long::sum);}
 static void write(Path file,Map<String,Long> m)throws Exception{StringBuilder b=new StringBuilder("kind\tthread\tpath\tsamples\n");m.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()).forEach(e->b.append(e.getKey()).append('\t').append(e.getValue()).append('\n'));Files.writeString(file,b);}
 public static void main(String[] args)throws Exception{
 Path run=Path.of(args[0]);var m=java.util.regex.Pattern.compile("utcMillis=(\\d+) nano=(\\d+)").matcher(Files.readString(run.resolve("whole-summary.txt")));if(!m.find())throw new Exception("clock");epoch=Long.parseLong(m.group(1));nano=Long.parseLong(m.group(2));Arrays.fill(lo,Long.MAX_VALUE);
 try(var lines=Files.lines(run.resolve("whole-frame.csv"))){lines.skip(1).forEach(l->{String[] a=l.split(",");int p=Integer.parseInt(a[1]);if(p>=1&&p<=8&&a[2].equals("runBegin")){long ms=epoch+(Long.parseLong(a[3])-nano)/1000000;lo[p]=Math.min(lo[p],ms);hi[p]=Math.max(hi[p],ms);}});}
 try(var rf=new RecordingFile(run.resolve("whole-frame.jfr"))){while(rf.hasMoreEvents()){var e=rf.readEvent();String kind=e.getEventType().getName();if(!kind.equals("jdk.ExecutionSample")&&!kind.equals("jdk.NativeMethodSample"))continue;if(phase(e.getStartTime().toEpochMilli())<0)continue;var t=e.getThread("sampledThread");String thread=t==null||t.getJavaName()==null?"?":t.getJavaName(),prefix=kind+"\t"+thread+"\t";StringBuilder s=new StringBuilder();Set<String> unique=new HashSet<>();if(e.getStackTrace()!=null)for(var f:e.getStackTrace().getFrames()){String name=f.getMethod().getType().getName()+"."+f.getMethod().getName();if(s.length()>0)s.append(';');s.append(name);unique.add(name);}add(totals,prefix+"all");add(tops,prefix+s.toString());for(String x:unique)if(x.contains("WorldMapSampler")||x.contains("WorldMapEngine")||x.contains("DhGround")||x.contains("flywheel")||x.contains("VEntityChangerWorldMenu"))add(paths,prefix+x);}}
 write(run.resolve("measured-cpu-stacks.tsv"),tops);write(run.resolve("measured-path-samples.tsv"),paths);write(run.resolve("measured-thread-samples.tsv"),totals);
 System.out.println("Measured CPU sample observations exported; not whole-frame percentages.");
 }
}
