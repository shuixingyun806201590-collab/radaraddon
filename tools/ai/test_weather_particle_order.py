from pathlib import Path
import subprocess,tempfile,shutil
ROOT=Path(__file__).resolve().parents[2]
s=(ROOT/'src/main/java/com/yourname/radaraddon/client/WeatherParticlePass.java').read_text(encoding='utf8')
def method(name):
 start=s.index('    private static void '+name+'(');i=s.index('{',start);depth=1;j=i+1
 while depth:depth+=(s[j]=='{')-(s[j]=='}');j+=1
 return s[start:j]
java='''import java.util.*;
public class SortProbe {
static Particle[] queue;static double[] distances;
static class Particle {final int id;Particle(int id){this.id=id;}}
'''+method('sift')+'\n'+method('swap')+'''
public static void main(String[]args){int checks=0;Random r=new Random(4811);
for(int n:new int[]{0,1,2,5,63,256,4096})for(int run=0;run<8;run++){
 queue=new Particle[n];distances=new double[n];double[] original=new double[n];
 for(int i=0;i<n;i++){queue[i]=new Particle(i);distances[i]=original[i]=run%2==0?r.nextInt(40):r.nextDouble()*1e12;}
 for(int i=n/2-1;i>=0;i--)sift(i,n);
 for(int end=n-1;end>0;end--){swap(0,end);sift(0,end);}
 BitSet seen=new BitSet();for(int i=0;i<n;i++){
 if(distances[i]!=original[queue[i].id]||seen.get(queue[i].id)||(i>0&&distances[i-1]<distances[i]))throw new AssertionError("particle sort");seen.set(queue[i].id);checks++;}
}
System.out.println("PASS "+checks+" particle/distance pairs, far-to-near, duplicates preserved, no loss");}}
'''
with tempfile.TemporaryDirectory(prefix='weather-sort-') as tmp:
 tmp=Path(tmp);(tmp/'SortProbe.java').write_text(java,encoding='utf8')
 subprocess.run([shutil.which('javac'),'-d',str(tmp),str(tmp/'SortProbe.java')],check=True)
 result=subprocess.run([shutil.which('java'),'-cp',str(tmp),'SortProbe'],text=True,capture_output=True)
 (ROOT/'build/weather-tests/particle-order.txt').write_text(result.stdout+result.stderr,encoding='utf8');print(result.stdout+result.stderr,end='');assert result.returncode==0
