"""Exercise the production layout cache with synthetic positions, no Minecraft world."""
from pathlib import Path
import subprocess, tempfile

root = Path(__file__).resolve().parents[2]
base = Path('src/main/java/com/yourname/radaraddon/contraption/weapon')
for old in (True, False):
    def read(name):
        path = base / (name + '.java')
        if old:
            return subprocess.check_output(['git','show','428974c35875:'+path.as_posix()],cwd=root).decode()
        return (root/path).read_text(encoding='utf8')
    code = read('ContraptionWeapons')
    state = read('WeaponLayout')
    def method(key):
        i = code.index(key)
        return code[i:code.index('\n    }',i)+6]
    java = """
import java.util.*;
import java.util.concurrent.*;
import java.lang.ref.*;
record BlockPos(int x) { BlockPos immutable(){return this;} }
class WeaponCell {}
class SingleUsePanel {}
record State(int x){ Object getBlock(){return null;} State state(){return this;} }
record Contraption(Map<BlockPos,State> getBlocks){}
record AbstractContraptionEntity(Contraption getContraption) { int level(){return 0;} }
""" + state[state.index('final class'):] + """
class Test {
 static final Map<AbstractContraptionEntity,WeaponLayout> LAYOUTS=Collections.synchronizedMap(new IdentityHashMap<>());
 static final Map<Integer,List<WeakReference<AbstractContraptionEntity>>> LEVELS=new HashMap<>();
 static CountDownLatch pause=new CountDownLatch(1), resume=new CountDownLatch(1);
 static int mode;
 static boolean supported(State s) {
   if(s.x()==7 && mode==1) {
     pause.countDown();
     try {if(!resume.await(5,TimeUnit.SECONDS))throw new AssertionError();}catch(Exception e){throw new AssertionError(e);}
   }
   if(s.x()==7 && mode==2)throw new IllegalStateException();
   return true;
 }
""" + method('private static WeaponLayout layout(').replace('com.yourname.radaraddon.bread.block.SingleUsePanel','SingleUsePanel') + method('public static void invalidate(') + """
 public static void main(String[] args)throws Exception {
   var m=new LinkedHashMap<BlockPos,State>();
   var e=new AbstractContraptionEntity(new Contraption(m));
   for(int i=0;i<16;i++)m.put(new BlockPos(i),new State(i));
   var cache=layout(e);
   var original=cache.devices;
   m.put(new BlockPos(16),new State(16));
   mode=1;
   var t=new FutureTask<>(()->layout(e));
   new Thread(t).start();
   if(!pause.await(5,TimeUnit.SECONDS))throw new AssertionError();
   int during=cache.devices.size();
   resume.countDown();
   if(t.get().devices.size()!=17)throw new AssertionError();
   invalidate(e);
   mode=2;
   try{layout(e);throw new AssertionError();}catch(IllegalStateException expected){}
   mode=0;
   int retry=layout(e).devices.size();
   System.out.println("during="+during+" retained="+original.size()+" retry="+retry);
   if(args[0].equals("old")){
     if(during!=7||retry!=7)throw new AssertionError();
     return;
   }
   if(during!=16||original.size()!=16||retry!=17||LEVELS.get(0).size()!=1)throw new AssertionError();
   try{original.clear();throw new AssertionError();}catch(UnsupportedOperationException expected){}
   var expected=List.copyOf(m.keySet());
   var pool=Executors.newFixedThreadPool(4);
   try {
    var tasks=new ArrayList<Future<?>>();
    for(int j=0;j<4;j++) tasks.add(pool.submit(()->{
      for(int i=0;i<10000;i++){
        if(i%4==0)invalidate(e);
        if(!List.copyOf(layout(e).devices).equals(expected))throw new AssertionError();
      }
    }));
    for(var task:tasks)task.get(15,TimeUnit.SECONDS);
   } finally {pool.shutdownNow();}
   m.clear();
   if(!layout(e).devices.isEmpty())throw new AssertionError();
 }
}
"""
    with tempfile.TemporaryDirectory() as tmp:
        path = Path(tmp)/'Test.java'
        path.write_text(java,encoding='utf8')
        subprocess.run(['javac',str(path)],check=True)
        subprocess.run(['java','-cp',tmp,'Test','old' if old else 'new'],check=True,timeout=35)
