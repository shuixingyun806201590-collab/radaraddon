'''Shared weather field regression; not gameplay/visual performance acceptance.'''
from pathlib import Path
import subprocess,tempfile,shutil,json
ROOT=Path(__file__).resolve().parents[2]
JAVA=r'''
import com.yourname.radaraddon.weather.*;
import java.nio.*;
import java.nio.file.*;
import java.lang.management.ManagementFactory;
public class WeatherProbe {
static int count;
static void ok(boolean v,String text){count++;if(!v)throw new AssertionError(text);}
static double loop(int n,WeatherSample out){double result=0;for(int i=0;i<n;i++){RegionalWeatherField.sample(1796258L+i,0.25,i*37.2-30000000,i*-11.9,out);result+=out.rain;}return result;}
public static void main(String[] args)throws Exception{
var b=ByteBuffer.allocate(WeatherNoise.BYTE_COUNT);WeatherNoise.upload(b);byte[] data=b.array();
int rng=0x61c88647;for(int i=0;i<data.length;i++){rng^=rng<<13;rng^=rng>>>17;rng^=rng<<5;ok(data[i]==(byte)(rng>>>24),"original cloud volume byte "+i);}
for(int i=0;i<32;i++)for(int c=0;c<4;c++){
double v=WeatherNoise.channel((i+.5)/32.,.5/32.,.5/32.,c);
ok(Math.abs(v-(((data[i*4+c]&255)*1024+127)/255)/1024.)<1e-12,"texel centre");
ok(Math.abs(v-WeatherNoise.channel((i+.5)/32.+7,-3+.5/32.,5+.5/32.,c))<1e-10,"repeat wrapping");}
WeatherSample a=new WeatherSample(),other=new WeatherSample();int dry=0,wet=0,storm=0;double maxJump=0;
var rows=new StringBuilder("x,z,evolution,r,g,b,storm,rain\n");
for(int i=0;i<10000;i++){
long t=9876543210L+i;double x=(i*9973.13)%60000000-30000000,z=(i*3991.73)%60000000-30000000;
RegionalWeatherField.sample(t,.3,x,z,a);RegionalWeatherField.sample(t,.3,x,z,other);
ok(a.coverage==other.coverage&&a.rain==other.rain,"independent clients same weather");
ok(Double.isFinite(a.rain)&&a.rain>=0&&a.rain<=1&&a.storm>=0&&a.storm<=1,"bounded sample");
if(a.rain<.01)dry++;if(a.rain>.3)wet++;if(a.storm>.7)storm++;
RegionalWeatherField.sample(t,.301,x,z,other);maxJump=Math.max(maxJump,Math.abs(other.rain-a.rain));
if(i<128)rows.append(WeatherMotion.phaseX(t,.3,x,96000)).append(',').append(WeatherMotion.phaseZ(t,.3,z,96000)).append(',').append((float)(.17f+WeatherMotion.evolution(t,.3))).append(',').append(a.coverage).append(',').append(a.humidity).append(',').append(a.variation).append(',').append(a.storm).append(',').append(a.rain).append('\n');
}
ok(dry>0&&wet>0&&storm>0,"clear/rain/storm regions exist");ok(maxJump<.0001,"smooth sub-tick evolution");
RegionalWeatherField.sample(71999,.99999,3000,-2000,a);RegionalWeatherField.sample(72000,0,3000,-2000,other);
ok(Math.abs(a.coverage-other.coverage)<.00001,"evolution cycle does not jump");
RegionalWeatherField.sample(Long.MAX_VALUE,.5,-30000000,30000000,a);ok(Double.isFinite(a.rain),"ancient-world finite");
loop(200000,a);var bean=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();long thread=Thread.currentThread().getId();
long before=bean.getThreadAllocatedBytes(thread);double checksum=loop(100000,a);long bytes=bean.getThreadAllocatedBytes(thread)-before;
ok(bytes<=1024,"steady sampling allocation budget "+bytes);
Files.write(Path.of(args[0],"weather-noise.rgba8"),data);
var floats=ByteBuffer.allocate(WeatherNoise.BYTE_COUNT*4).order(ByteOrder.LITTLE_ENDIAN);WeatherNoise.upload(floats.asFloatBuffer());Files.write(Path.of(args[0],"weather-noise.f32"),floats.array());Files.writeString(Path.of(args[0],"weather-oracle.csv"),rows.toString());
System.out.println("PASS "+count+" weather assertions; dry="+dry+" wet="+wet+" storm="+storm+" maxJump="+maxJump+" allocated/100000="+bytes+" checksum="+checksum);
}}
'''
if __name__=='__main__':
    output=ROOT/'build/weather-tests';output.mkdir(parents=True,exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='weather-field-') as tmp:
        tmp=Path(tmp);probe=tmp/'WeatherProbe.java';probe.write_text(JAVA,encoding='utf8')
        sources=[p for p in (ROOT/'src/main/java/com/yourname/radaraddon/weather').glob('*.java') if p.name not in {'WeatherConfig.java','RegionalWeatherAccess.java'}]
        result=subprocess.run([shutil.which('javac'),'-encoding','UTF-8','-d',str(tmp),*[str(p) for p in sources],str(probe)],text=True,capture_output=True)
        assert result.returncode==0,result.stderr
        result=subprocess.run([shutil.which('java'),'-cp',str(tmp),'WeatherProbe',str(output)],text=True,capture_output=True)
        (output/'field-test.log').write_text(result.stdout+result.stderr,encoding='utf8');print(result.stdout+result.stderr,end='');assert result.returncode==0
