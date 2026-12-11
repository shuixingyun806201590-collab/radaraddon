"""Independent tiny counter/event fixtures and one completed-run counter comparison."""
from pathlib import Path
import csv,copy,datetime,hashlib,json,subprocess,tempfile
from thread_window import summarize
HERE=Path(__file__).resolve().parent;ROOT=HERE.parents[3]
RUN=Path('D:/CodexBuilds/flight-stalls-1211/runs/20261211-131648-candidate-df857')
checks=0
def check(v,why):
    global checks
    checks+=1
    assert v,why
def csvfile(path,rows):
    with path.open('w',newline='') as f:
        w=csv.DictWriter(f,fieldnames=list(rows[0]));w.writeheader();w.writerows(rows)
def data(p,system=None,threads=None):
    (p/'process-exit.json').write_text('{}')
    csvfile(p/'trace-stages.csv',[dict(stage=1,flightStart=300,flightEnd=1000,startNs=0,endNs=4000000000)])
    csvfile(p/'trace-system.csv',system or [dict(ns=1000000000,processCpuNs=8000000000),dict(ns=3000000000,processCpuNs=12000000000)])
    csvfile(p/'trace-threads.csv',threads or [dict(ns=1000000000,thread=1,name='same',cpuNs=1000000000,allocatedBytes=100),dict(ns=3000000000,thread=1,name='same',cpuNs=2000000000,allocatedBytes=300),dict(ns=1000000000,thread=2,name='exited',cpuNs=200,allocatedBytes=100),dict(ns=3000000000,thread=3,name='new',cpuNs=500,allocatedBytes=100),dict(ns=1000000000,thread=4,name='unknown',cpuNs=-1,allocatedBytes=-1),dict(ns=3000000000,thread=4,name='unknown',cpuNs=700,allocatedBytes=200)])
JAVA=r'''
import java.time.*;import java.nio.file.*;import java.util.*;import java.io.*;
record FixtureType(String name){String getName(){return name;}}
record FixtureThread(String name){String getJavaName(){return name;}String getOSName(){return name;}}
class FixtureEvent {
 String type,name,message="failure";Instant time;long count,total,duration;float user,system;
 FixtureEvent(String t,int second){type=t;time=Instant.parse("2026-01-01T00:00:00Z").plusSeconds(second);}
 FixtureType getEventType(){return new FixtureType(type);}Instant getStartTime(){return time;}FixtureThread getThread(){return new FixtureThread(name==null?"fixture":name);}
 float getFloat(String field){return field.equals("user")?user:system;}long getLong(String f){return count;}Duration getDuration(String f){return Duration.ofSeconds(total);}Duration getDuration(){return Duration.ofSeconds(duration);}String getString(String f){return message;}
}
class FixtureFile implements AutoCloseable{static List<FixtureEvent> events;int index;FixtureFile(Path p){}boolean hasMoreEvents(){return index<events.size();}FixtureEvent readEvent(){return events.get(index++);}public void close(){}}
public class VmLoadFixture {
 static FixtureEvent stats(int sec,long count,long total){var e=new FixtureEvent("jdk.CompilerStatistics",sec);e.count=count;e.total=total;return e;}
 static FixtureEvent compilation(int sec,int duration){var e=new FixtureEvent("jdk.Compilation",sec);e.name="compiler";e.duration=duration;return e;}
 public static void main(String[] a)throws Exception{
  var l1=new FixtureEvent("jdk.ThreadCPULoad",10);l1.name="sampled";l1.user=.1f;l1.system=.02f;
  var l2=new FixtureEvent("jdk.ThreadCPULoad",20);l2.name="sampled";l2.user=.2f;l2.system=.04f;
  FixtureFile.events=List.of(stats(30,130,33),stats(10,100,10),stats(20,120,21),l1,l2,compilation(-1,100),compilation(1,2),compilation(39,10),compilation(40,200));
  var bytes=new ByteArrayOutputStream();PrintStream old=System.out;try{System.setOut(new PrintStream(bytes));JfrVmLoadFixture.main(new String[]{a[0],"2026-01-01T00:00:00Z","2026-01-01T00:00:40Z"});}finally{System.setOut(old);}
  String text=bytes.toString();if(!text.contains("compileCountDelta=30")||!text.contains("totalTimeSpentDeltaS=23.0"))throw new AssertionError("event-order-dependent counters: "+text);
  if(!text.contains("samples=2 user=0.150000 system=0.030000"))throw new AssertionError("raw event mean changed: "+text);
  if(!text.contains("compiler=12000000000"))throw new AssertionError("compilation start-window boundary wrong: "+text);
  System.out.println("PASS explicit event fixtures: unordered counter endpoints, raw mean, half-open start selection, full compilation wall");
 }
}
'''
def main():
    original=(HERE/'JfrVmLoad.java').read_text();before=hashlib.sha256(original.encode()).hexdigest()
    with tempfile.TemporaryDirectory(prefix='vm-helper-review-') as td:
        p=Path(td);data(p);r=summarize(p,300,1000)
        check(r['elapsedS']==2 and r['processCpuS']==4 and r['trackedJavaCpuS']==1 and r['unattributedCpuS']==3,'same-endpoint cumulative CPU arithmetic')
        check(r['threads'][0]['cpuCores']==.5 and r['threads'][0]['allocatedMB']==.0002,'units: cores and decimal MB')
        check(r['newThreads']==['3'] and r['exitedThreads']==['2'] and r['unavailableThreads']==['4'],'thread lifecycle/unavailable exclusions')
        data(p,system=[dict(ns=1000000000,processCpuNs=-1),dict(ns=3000000000,processCpuNs=12000000000)]);r=summarize(p,300,1000);check(r['processCpuS'] is None and r['unattributedCpuS'] is None,'unavailable process counter not zero')
        for system,threads,label in [([dict(ns=1000000000,processCpuNs=10),dict(ns=1000000000,processCpuNs=20)],None,'duplicate endpoint'),(None,[dict(ns=1000000000,thread=1,name='missing-last',cpuNs=1,allocatedBytes=1)],'missing endpoint')]:
            data(p,system,threads)
            try:summarize(p,300,1000)
            except (AssertionError,ValueError):check(True,label+' rejected')
            else:raise AssertionError(label+' silently accepted')
        data(p)
        source=original.replace('public final class JfrVmLoad','final class JfrVmLoadFixture').replace('RecordedEvent','FixtureEvent').replace('RecordingFile','FixtureFile')
        file=p/'VmLoadFixture.java';file.write_text(source+'\n'+JAVA,encoding='utf-8')
        # Keep imports at the beginning when combining the actual helper with explicit input fixtures.
        text=file.read_text();text=text.replace('\nimport java.time.*;import java.nio.file.*;import java.util.*;import java.io.*;','\n');text='import java.io.*;\n'+text;file.write_text(text,encoding='utf-8')
        java=json.loads((RUN/'settings.json').read_text())['javaExe']
        subprocess.run([java,'-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-encoding','UTF-8','-d',td,str(file)],check=True)
        subprocess.run([java,'-ea','-cp',td,'VmLoadFixture',str(p/'fixture.jfr')],check=True)
        # One real completed recording confirms decoding/field types as well as fixture logic.
        with (RUN/'trace-stages.csv').open() as f:roots=[r for r in csv.DictReader(f) if r['stage']=='1' and int(r['flightStart'])>=300 and int(r['flightEnd'])<=1000]
        anchors=dict(line.split('=',1) for line in (RUN/'trace-summary.txt').read_text().splitlines() if '=' in line)
        utc=datetime.datetime.fromisoformat(anchors['anchorStartUtc'].replace('Z','+00:00'));origin=int(anchors['anchorStartNs'])
        bounds=[min(int(r['startNs']) for r in roots),max(int(r['endNs']) for r in roots)]
        interval=[(utc+datetime.timedelta(microseconds=(ns-origin)/1000)).isoformat().replace('+00:00','Z') for ns in bounds]
        subprocess.run([java,'-m','jdk.compiler/com.sun.tools.javac.Main','-d',td,str(HERE/'JfrVmLoad.java')],check=True)
        actual_vm=subprocess.run([java,'-cp',td,'JfrVmLoad',str(RUN/'flight.jfr'),*interval],check=True,capture_output=True,text=True)
        (ROOT/'build/vm-load-independent.log').write_text('UTC_WINDOW '+str(interval)+'\n'+actual_vm.stdout,encoding='utf-8')
        print(next(line for line in actual_vm.stdout.splitlines() if line.startswith('CompilerStatistics')))
    check(hashlib.sha256((HERE/'JfrVmLoad.java').read_text().encode()).hexdigest()==before,'helper unchanged while tested')
    actual=summarize(RUN,300,1000)
    print('ACTUAL_ON',json.dumps({k:actual[k] for k in ['snapshotNs','elapsedS','processCpuS','trackedJavaCpuS','unattributedCpuS','newThreads','exitedThreads','unavailableThreads']}))
    check(abs(actual['processCpuS']-actual['trackedJavaCpuS']-actual['unattributedCpuS'])<1e-8,'real residual arithmetic')
    print('PASS',checks,'counter assertions plus actual helper event-fixture logic; residual is not GC/JIT attribution')
if __name__=='__main__':main()
