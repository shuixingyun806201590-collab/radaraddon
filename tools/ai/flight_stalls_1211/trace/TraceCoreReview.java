package flightperf.trace;
import java.nio.file.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Independent deterministic accounting and real writer/finish lifecycle checks. */
public final class TraceCoreReview {
 static int checks;
 static void check(boolean v,String why){checks++;if(!v)throw new AssertionError(why);}
 static long val(FlightTraceState s,int id,int col){return s.totals[id*FlightTraceState.WIDTH+col];}
 static Object get(String name)throws Exception{Field f=FlightTrace.class.getDeclaredField(name);f.setAccessible(true);return f.get(null);}
 static void set(String name,Object value)throws Exception{Field f=FlightTrace.class.getDeclaredField(name);f.setAccessible(true);f.set(null,value);}
 @SuppressWarnings("unchecked") static Map<Long,FlightTraceState> states()throws Exception{return (Map<Long,FlightTraceState>)get("STATES");}
 @SuppressWarnings("unchecked") static ArrayBlockingQueue<FlightTraceBatch> queue()throws Exception{return (ArrayBlockingQueue<FlightTraceBatch>)get("QUEUE");}
 static void begin(Path out){System.setProperty("transition.out",out.toString());FlightTrace.phase(160);}
 static void accounting(){
  var s=new FlightTraceState();s.enter(0,100,100,1000,true,160);s.enter(2,110,110,1100,false,161);s.exit(2,130,125,1300);check(s.exit(0,150,140,1450),"root closes");
  check(val(s,0,1)==50&&val(s,0,2)==30&&val(s,2,1)==20&&val(s,2,2)==20,"wall partition");
  check(val(s,0,3)==40&&val(s,0,4)==25&&val(s,2,4)==15,"CPU partition");
  check(val(s,0,5)==450&&val(s,0,6)==250&&val(s,2,6)==200,"allocation partition");
  check(!s.partial&&s.start==100&&s.firstFlight==160,"complete window provenance");
  s.probeNs=17;s.publishNs=23;s.errors=2;s.dropped=3;long[] copy=s.copyAndReset();check(copy[1]==50&&s.totals[1]==0&&s.start==0&&s.sequence==1&&s.probeNs==0,"handoff reset");
  check(s.publishNs==23&&s.errors==2&&s.dropped==3,"cumulative health counters survive reset");copy[1]=999;check(s.totals[1]==0,"handoff does not share mutable storage");
  s=new FlightTraceState();s.enter(0,10,10,10,true,1);s.enter(2,20,20,20,false,1);s.enter(2,30,30,30,false,1);s.exit(2,40,40,40);s.exit(2,50,50,50);s.enter(3,60,60,60,false,1);s.exit(3,70,70,70);s.exit(0,80,80,80);
  check(val(s,2,0)==2&&val(s,2,1)==40&&val(s,2,2)==30,"recursion inclusive overlaps, exclusive disjoint");
  check(val(s,0,2)+val(s,2,2)+val(s,3,2)==70,"recursive and sibling exclusive partition root");
  s=new FlightTraceState();s.enter(0,10,-1,-1,true,1);s.enter(2,15,-1,-1,false,1);s.exit(2,20,-1,-1);s.exit(0,30,-1,-1);
  check(val(s,0,3)==-1&&val(s,0,4)==-1&&val(s,0,5)==-1&&val(s,2,4)==-1,"unsupported metrics stay unavailable");check(val(s,0,1)==20&&val(s,0,2)==15,"unavailable CPU does not erase wall");
  s=new FlightTraceState();s.enter(0,10,10,100,true,1);s.enter(2,20,15,150,false,1);s.enter(3,30,20,200,false,1);s.exit(0,50,30,300);
  check(s.partial&&s.depth==0&&val(s,2,8)==1&&val(s,3,8)==1&&val(s,2,0)==0,"exception descendants aborted, not normal calls");
  check(val(s,2,9)==30&&val(s,3,9)==20&&val(s,2,10)==15&&val(s,3,11)==100,"aborted durations visible and explicitly inclusive");check(val(s,0,2)==10,"aborted subtree excluded from normal parent exclusive");
  s=new FlightTraceState();s.enter(0,100,100,100,true,1);s.enter(2,110,110,110,false,1);s.abandon(130,130,130);check(s.partial&&s.depth==0&&val(s,0,8)==1&&val(s,0,9)==30,"finish abandonment visible");
  s=new FlightTraceState();check(!s.exit(2,10,10,10)&&s.errors==1&&s.partial,"unmatched RETURN visible");s.enter(2,20,20,20,false,1);s.exit(2,19,21,21);check(s.errors==2&&val(s,2,1)==0&&s.partial,"backward wall clock flagged");
  s=new FlightTraceState();for(int i=0;i<FlightTraceState.DEPTH+2;i++)s.enter(2,100+i,100+i,100+i,false,1);check(s.depth==128&&s.suppressed==2&&s.partial,"bounded stack overflow");for(int i=0;i<130;i++)s.exit(2,500+i,500+i,500+i);check(s.depth==0&&s.suppressed==0&&val(s,2,0)==128,"suppressed normal returns restore depth");
  var a=new FlightTraceState();var b=new FlightTraceState();a.enter(0,10,10,10,true,1);b.enter(1,15,15,15,true,1);a.exit(0,30,20,20);b.exit(1,35,25,25);check(val(a,0,1)==20&&val(b,1,1)==20&&val(a,1,0)==0,"independent overlapping thread timelines");
 }
 static List<String[]> rows(Path p)throws Exception{List<String[]> out=new ArrayList<>();for(String s:Files.readAllLines(p.resolve("trace-stages.csv")).subList(1,Files.readAllLines(p.resolve("trace-stages.csv")).size()))if(!s.isBlank())out.add(s.split(","));return out;}
 static void finished(Path p)throws Exception{check(!((Thread)get("writer")).isAlive(),"writer ended");check(queue().isEmpty(),"queue drained");String text=Files.readString(p.resolve("trace-finish.txt"));check(text.contains("writerAlive=false")&&text.contains("queueRemaining=0"),"finish health visible");}
 public static void main(String[] args)throws Exception{
  String mode=args[0];Path out=Path.of(args[1]);Files.createDirectories(out);
  switch(mode){
   case "state" -> accounting();
   case "disabled" -> {begin(out);for(int i=0;i<10000;i++){FlightTrace.enter(0);FlightTrace.exit(0);}FlightTrace.finish();check(states().isEmpty()&&queue().isEmpty()&&get("writer")==null,"disabled hot path has no state/batch/writer");check(((AtomicLong)get("FAILURES")).get()==0,"disabled has no failures");}
   case "short" -> {begin(out);FlightTrace.enter(2);FlightTrace.exit(2);check(states().get(Thread.currentThread().getId()).start>0,"short background window initially unflushed");FlightTrace.finish();finished(out);var rows=rows(out);check(rows.size()==1&&rows.get(0)[10].equals("2")&&rows.get(0)[11].equals("1"),"finish flushes short background total");check(Files.readString(out.resolve("trace-summary.txt")).contains("unflushedWindowStart=0"),"summary honestly flushed");FlightTrace.finish();check(rows(out).size()==1,"finish idempotent no duplicate rows");}
   case "aborted" -> {begin(out);FlightTrace.enter(0);FlightTrace.enter(2);FlightTrace.finish();finished(out);var rows=rows(out);check(rows.size()==2,"finish emits both open stages");for(var row:rows)check(row[7].equals("true")&&row[11].equals("0")&&row[19].equals("1"),"unfinished stage partial aborted not normal");check(states().get(Thread.currentThread().getId()).depth==0,"finish closed state under lock");}
   case "queuefull" -> {set("enabled",true);var q=queue();for(int i=0;i<512;i++)q.add(new FlightTraceBatch(1,i,1,1,1,2,0,false,0,0,new long[0]));FlightTrace.enter(0);FlightTrace.exit(0);var s=states().get(Thread.currentThread().getId());check(q.size()==512&&s.dropped==1&&s.sequence==1&&s.start==0,"full queue explicitly drops window and resets");check(s.publishNs>0,"full queue cost recorded");q.clear();FlightTrace.enter(0);FlightTrace.exit(0);var batch=q.remove();check(batch.dropped()==1&&batch.sequence()==1,"next batch preserves loss and sequence gap");check(batch.values().length==FlightTraceState.LIMIT*FlightTraceState.WIDTH,"accepted batch captures complete array");}
   case "prelude" -> {set("enabled",true);FlightTrace.enter(2);FlightTrace.exit(2);check(queue().isEmpty(),"completed short nonroot awaits handoff");FlightTrace.enter(0);var pre=queue().remove();check(pre.values()[2*FlightTraceState.WIDTH]==1&&pre.values()[0]==0&&!pre.partial(),"new root flushes earlier nonroot in its own complete batch");FlightTrace.exit(0);var root=queue().remove();check(root.sequence()==pre.sequence()+1&&root.values()[0]==1&&root.values()[2*FlightTraceState.WIDTH]==0,"root contains no earlier nonroot");check(root.values()[1]==root.values()[2]&&!root.partial(),"root conservation preserved");FlightTrace.enter(42);FlightTrace.exit(42);var wait=queue().remove();check(wait.values()[42*FlightTraceState.WIDTH]==1&&!wait.partial(),"extra server wait root emits independent complete batch");}
   case "system" -> {begin(out);FlightTrace.enter(0);FlightTrace.exit(0);FlightTrace.finish();finished(out);var lines=Files.readAllLines(out.resolve("trace-system.csv"));check(lines.size()>=2,"real supported OS metrics captured");check(lines.get(0).equals("ns,processCpuNs,processCpuLoad,systemCpuLoad,heapUsedBytes,heapCommittedBytes,physicalFreeBytes"),"system metric schema");for(String line:lines.subList(1,lines.size())){String[] values=line.split(",");check(values.length==7,"system row complete");long used=Long.parseLong(values[4]),committed=Long.parseLong(values[5]);check(used>=0&&committed>=used,"real heap metrics consistent");for(int i:new int[]{2,3}){double load=Double.parseDouble(values[i]);check(load==-1||(load>=0&&load<=1),"CPU load availability/range");}}String summary=Files.readString(out.resolve("trace-summary.txt"));check(summary.contains("systemSamples="+(lines.size()-1)+"\n"),"summary sample count equals actual CSV rows");check(summary.contains("systemUnsupported=0\n"),"supported OS explicitly reported");}
   case "writer" -> {begin(out);FlightTrace.enter(0);FlightTrace.exit(0);Thread.sleep(300);FlightTrace.enter(0);FlightTrace.exit(0);FlightTrace.finish();finished(out);
    var values=new HashMap<String,String>();for(String line:Files.readAllLines(out.resolve("trace-summary.txt"))){int at=line.indexOf('=');if(at>0)values.put(line.substring(0,at),line.substring(at+1));}
    long wall=0,cpu=0;for(String part:new String[]{"Poll","Format","System","Threads"}){long w=Long.parseLong(values.get("writer"+part+"WallNs")),c=Long.parseLong(values.get("writer"+part+"CpuNs"));check(w>=0&&c>=0,"real supported writer phase counters "+part);wall+=w;cpu+=c;}
    check(wall<=Long.parseLong(values.get("anchorEndNs"))-Long.parseLong(values.get("anchorStartNs")),"disjoint writer wall phases fit capture window");check(cpu<=Long.parseLong(values.get("writerCpuNs")),"disjoint writer CPU phases fit total writer CPU");check(Long.parseLong(values.get("rows"))==2&&rows(out).size()==2,"writer row count accurate");
    check(values.get("cpuLoadSampling").equals("disabled-expensive-native-query"),"disabled load policy explicit");var system=Files.readAllLines(out.resolve("trace-system.csv"));check(Long.parseLong(values.get("systemSamples"))==system.size()-1,"sample count exact");for(String line:system.subList(1,system.size())){String[] row=line.split(",");check(row[2].equals("-1")&&row[3].equals("-1"),"load fields unavailable, never fabricated zero");check(Long.parseLong(row[1])>=0,"cumulative process CPU still available");}
    var cost=FlightTrace.class.getDeclaredMethod("writerCost",long[].class,long[].class,int.class,long.class,long.class);cost.setAccessible(true);long[] w=new long[4],c=new long[4];cost.invoke(null,w,c,0,System.nanoTime(),-1L);check(c[0]==-1,"missing CPU measurement propagates unavailable");cost.invoke(null,w,c,0,System.nanoTime(),0L);check(c[0]==-1,"unavailable accumulated CPU is sticky");cost.invoke(null,w,c,1,System.nanoTime(),Long.MAX_VALUE);check(c[1]==-1,"backward CPU counter unavailable");check(w[0]>=0&&w[1]>=0,"CPU unavailable does not erase wall");
    System.out.println("WRITER phaseWallNs="+wall+" phaseCpuNs="+cpu+" totalCpuNs="+values.get("writerCpuNs")+" samples="+values.get("systemSamples"));
   }
   case "failure" -> {Files.writeString(out.resolve("trace-stages.csv"),"");Files.delete(out.resolve("trace-stages.csv"));Files.createDirectory(out.resolve("trace-stages.csv"));begin(out);((Thread)get("writer")).join(3000);check(!((Thread)get("writer")).isAlive()&&!((Boolean)get("enabled")),"writer open failure disables collection");long failures=((AtomicLong)get("FAILURES")).get();check(failures>0,"writer failure counted");for(int i=0;i<10000;i++){FlightTrace.enter(0);FlightTrace.exit(0);}check(queue().isEmpty()&&states().isEmpty(),"failed writer does not keep allocating batches");FlightTrace.finish();check(Files.readString(out.resolve("trace-finish.txt")).contains("writerAlive=false"),"failed writer finish visible");}
   case "overflow" -> {begin(out);FlightTrace.enter(0);for(int i=0;i<140;i++)FlightTrace.enter(2);FlightTrace.exit(0);FlightTrace.finish();finished(out);var s=states().get(Thread.currentThread().getId());check(s.depth==0&&s.suppressed==0,"outer root RETURN abandons overflow");for(var row:rows(out))check(row[7].equals("true")&&row[11].equals("0"),"overflow never appears complete");}
   case "concurrent" -> {begin(out);var entered=new CountDownLatch(1);var release=new CountDownLatch(1);var err=new AtomicReference<Throwable>();Thread worker=new Thread(()->{try{FlightTrace.enter(26);FlightTrace.enter(2);entered.countDown();release.await();FlightTrace.exit(2);FlightTrace.exit(26);}catch(Throwable e){err.set(e);}},"trace-independent-worker");worker.start();check(entered.await(3,TimeUnit.SECONDS),"worker entered");FlightTrace.finish();release.countDown();worker.join(3000);finished(out);check(err.get()==null&&!worker.isAlive(),"finish/late exits safe");var s=states().get(worker.getId());check(s.depth==0&&s.start==0,"finish publishes target-thread open state");long count=rows(out).size();FlightTrace.enter(0);FlightTrace.exit(0);check(rows(out).size()==count&&queue().isEmpty(),"post-finish events disabled");}
   default -> throw new IllegalArgumentException(mode);
  }
  System.out.println("PASS "+mode+" checks="+checks);
 }
}
