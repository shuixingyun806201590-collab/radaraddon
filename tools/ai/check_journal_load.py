"""Read-only comparison of journal decoding; registry names mapped to deterministic stand-ins."""
from pathlib import Path
import sys, tempfile, subprocess,os
root=Path(__file__).resolve().parents[2]
path='src/main/java/com/yourname/radaraddon/campaign/CampaignRoadJournal.java'
def body(s):
 return s[s.index('        try (DataInputStream in'):s.index('        } catch (IOException ex)',s.index('        try (DataInputStream in'))]
old=body(subprocess.check_output(['git','show','4f09c029c188:'+path],cwd=root).decode())
journal=(root/path).read_text(encoding='utf8')
new=body(journal)
store=journal[journal.index('    final int zone;'):journal.index('    /**\n     * RD-3 rebuild')]
src="""import it.unimi.dsi.fastutil.longs.*;
import java.util.*;
import java.io.*;
import java.util.zip.*;
import java.nio.file.*;
class Test {
 static final int MAGIC=0x52445231, VERSION=2, CAP=2000000,zone=1;
 boolean dirty;
 Long2IntOpenHashMap prior=new Long2IntOpenHashMap(),placed=new Long2IntOpenHashMap();
 static class RadarAddonMod {static Log LOGGER=new Log();}
 static class Log {void info(String s,Object... args){}}
 static class CampaignStateNames {
  static int[] read(DataInputStream in)throws IOException{
   int[] ids=new int[in.readInt()];
   for(int i=0;i<ids.length;i++)ids[i]=in.readUTF().hashCode();
   return ids;
  }
  static int at(int[] names,int i)throws IOException{if(i<0)return -1;if(i>=names.length)throw new IOException();return names[i];}
 }
 static final class CampaignRoadJournal {
"""+store+"""
  void read(Path f)throws IOException{
   java.util.function.IntConsumer checkpoint=null;
   long start=System.nanoTime();
"""+new+"""
  }}
 }
 CampaignRoadJournal next;
 void read(Path f,boolean fast)throws IOException{
  long start=System.nanoTime();
  if (fast) {
   next=new CampaignRoadJournal(zone);
   next.read(f);
  }else{
"""+old+"""
  }}
 }
 static void verify(Test a,Test b){
  var j=b.next;
  if(a.dirty!=j.dirty||a.prior.size()!=j.prior.size()||a.placed.size()!=j.placed.size())throw new AssertionError();
  for(var e:a.placed.long2IntEntrySet()){
   long key=e.getLongKey();
   if(!j.placed.containsKey(key)||e.getIntValue()!=j.placed.get(key)||a.prior.get(key)!=j.prior.get(key))
    throw new AssertionError("row "+key);
  }
 }
 public static void main(String[] files)throws Exception{
  Path sample=Files.createTempFile("boundary",".bin");
  try{
   for(int v=1;v<=2;v++)for(int n:new int[]{0,1,4095,4096,4097,8193}){
    try(var out=new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(sample)))){
     out.writeInt(MAGIC);out.writeInt(v);if(v==2){out.writeInt(2);out.writeUTF("a");out.writeUTF("b");}
     out.writeInt(n);for(int i=0;i<n;i++){out.writeLong(i%4097-1);out.writeInt(i%2);out.writeInt(i%3-1);}
    }
    Test a=new Test(),b=new Test();a.read(sample,false);b.read(sample,true);verify(a,b);
   }
  }finally{Files.delete(sample);}
  long[] sums=new long[2];
  for(String name:files){
   Path f=Path.of(name);
   long[][] times=new long[2][5];int size=0;
   for(int r=0;r<5;r++){
    Test[] t={new Test(),new Test()};
    for(int k=0;k<2;k++){
     int m=(r+k)%2;long start=System.nanoTime();
     t[m].read(f,m==1);times[m][r]=System.nanoTime()-start;
    }
    verify(t[0],t[1]);size=t[0].placed.size();
   }
   for(int i=0;i<2;i++){Arrays.sort(times[i]);sums[i]+=times[i][2];}
   System.out.println(f.getFileName()+" "+size+" baselineMs="+times[0][2]/1e6+" newMs="+times[1][2]/1e6);
  }
  System.out.println("PASS boundary and contents, sum medians ms "+sums[0]/1e6+" "+sums[1]/1e6);
 }
}"""
with tempfile.TemporaryDirectory() as t:
 f=Path(t)/'Test.java'
 f.write_text(src,encoding='utf8')
 subprocess.run(['javac','-encoding','UTF-8','-cp',sys.argv[1],'-d',t,str(f)],check=True)
 subprocess.run([os.getenv('JOURNAL_JAVA','java'),'-Xmx1024m','-cp',t+os.pathsep+sys.argv[1],'Test',*sys.argv[2:]],check=True)
