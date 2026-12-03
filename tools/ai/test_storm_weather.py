"""Production deterministic storm field: boundedness, shared timing, late join, no per-frame allocations."""
from pathlib import Path
import subprocess,shutil,tempfile
ROOT=Path(__file__).resolve().parents[2]
JAVA=r"""
import com.yourname.radaraddon.weather.*;
public class StormProbe{
static int checks;static double checksum;
static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
static StormFlash[] make(){var out=new StormFlash[4];for(int i=0;i<4;i++)out[i]=new StormFlash();return out;}
static void run(int n,StormFlash[] out,WeatherSample sample){for(int i=0;i<n;i++)checksum+=StormFlashField.fill(1000+i,-494802,-247838,out,sample);}
public static void main(String[] args){var a=make();var b=make();var sa=new WeatherSample();var sb=new WeatherSample();int seen=0;double maxJump=0;
for(int t=1000;t<11000;t+=3){int n=StormFlashField.fill(t,-494802,-247838,a,sa),m=StormFlashField.fill(t,-494802,-247838,b,sb);ok(n==m&&n<=4,"independent clients same bounded count");
 for(int i=0;i<n;i++){var x=a[i];var y=b[i];seen++;ok(x.born==y.born&&x.cellX==y.cellX&&x.cellZ==y.cellZ&&x.seed==y.seed&&x.x==y.x&&x.y==y.y&&x.z==y.z,"late join same event geometry and birth");
  ok(t>=x.born&&t-x.born<18,"event age bound");ok(x.distanceSquared<=14000.*14000,"range bound");
  float p=x.intensity(t,.5),q=x.intensity(t,.5001);maxJump=Math.max(maxJump,Math.abs(p-q));ok(Float.isFinite(p)&&p>=0&&p<1.5,"bounded flash");
  ok(x.intensity(x.born+20,0)==0&&x.intensity(x.born-1,0)==0,"no revival outside flash lifetime");}}
ok(seen>0,"actual storm events occur");ok(maxJump<.001,"continuous sub-tick pulse");
for(long t:new long[]{Long.MAX_VALUE-1,Long.MIN_VALUE+1,-1,0,239,240})ok(StormFlashField.fill(t,29999900,-29999900,a,sa)<=4,"time/border bounded");
run(10000,a,sa);var bean=(com.sun.management.ThreadMXBean)java.lang.management.ManagementFactory.getThreadMXBean();long id=Thread.currentThread().getId(),before=bean.getThreadAllocatedBytes(id);run(10000,a,sa);long bytes=bean.getThreadAllocatedBytes(id)-before;ok(bytes<=1024,"steady storm field allocation "+bytes);
System.out.println("PASS "+checks+" storm checks; visible samples="+seen+"; max subframe delta="+maxJump+"; bytes/10000="+bytes+"; checksum="+checksum);
}}
"""
if __name__=='__main__':
 out=ROOT/'build/weather-tests';out.mkdir(parents=True,exist_ok=True)
 with tempfile.TemporaryDirectory(prefix='storm-field-') as td:
  td=Path(td);(td/'StormProbe.java').write_text(JAVA,encoding='utf8')
  sources=[p for p in (ROOT/'src/main/java/com/yourname/radaraddon/weather').glob('*.java') if p.name not in {'WeatherConfig.java','RegionalWeatherAccess.java'}]
  r=subprocess.run([shutil.which('javac'),'--release','17','-encoding','UTF-8','-d',str(td),*[str(p) for p in sources],str(td/'StormProbe.java')],capture_output=True,text=True);assert r.returncode==0,r.stderr
  r=subprocess.run([shutil.which('java'),'-cp',str(td),'StormProbe'],capture_output=True,text=True);(out/'storm-field-test.txt').write_text(r.stdout+r.stderr,encoding='utf8');print(r.stdout+r.stderr,end='');assert r.returncode==0
