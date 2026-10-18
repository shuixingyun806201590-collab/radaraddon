"""Execute the real dimension-scoped saved cooldown codec, including restart and rewind."""
from pathlib import Path
import subprocess,tempfile
from test_munition_runtime import STUBS as BASE
from test_ds_learning_b2_link import JAVA, SRC
S={k:v for k,v in BASE.items() if k.startswith('net/minecraft/nbt/')}
S['net/minecraft/world/level/saveddata/SavedData.java']='package net.minecraft.world.level.saveddata;public abstract class SavedData {public boolean dirty;public void setDirty(){dirty=true;}public abstract net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag n);}'
S['net/minecraft/server/level/ServerLevel.java']="""package net.minecraft.server.level;
public class ServerLevel {private final Storage data=new Storage();public Storage getDataStorage(){return data;}
 public static class Storage {private Object value;public <T>T computeIfAbsent(java.util.function.Function<net.minecraft.nbt.CompoundTag,T> l,java.util.function.Supplier<T> s,String key){if(value==null)value=s.get();return (T)value;}}
}"""
H="""
import com.yourname.radaraddon.deadlystrike.DsWeaponCooldowns;
import net.minecraft.nbt.*;import net.minecraft.server.level.ServerLevel;
public class TimerProbe {
 static int n;static void ck(boolean b,String m){n++;if(!b)throw new AssertionError(m);}
 public static void main(String[]a){
  var world=new ServerLevel();var other=new ServerLevel();var c=DsWeaponCooldowns.get(world);
  ck(c==DsWeaponCooldowns.get(world)&&c!=DsWeaponCooldowns.get(other),"saved dimension owns timer");
  ck(!c.cooling(7,100),"new actor not cooling");c.fired(7,100,140);
  ck(c.cooling(7,139)&&!DsWeaponCooldowns.get(other).cooling(7,139),"same ship id separate world");
  var restored=DsWeaponCooldowns.load(c.save(new CompoundTag()));
  ck(restored.cooling(7,139)&&!restored.cooling(7,140),"restart preserves remaining cooldown and exact expiry");
  c.fired(7,100,140);restored=DsWeaponCooldowns.load(c.save(new CompoundTag()));
  ck(restored.cooling(7,10)&&restored.cooling(7,49)&&!restored.cooling(7,50),"rewind rebases bounded duration");
  c.fired(7,200,240);c.forget(7);ck(!c.cooling(7,201),"deleted actor cannot lend timer");
  for(long id=1;id<=1024;id++)c.fired(id,300,340);
  ck(c.cooling(2000,301),"capacity refuses unpersistable new actor");
  restored=DsWeaponCooldowns.load(c.save(new CompoundTag()));ck(restored.cooling(1024,339),"bounded save retains last actor");
  ck(!c.cooling(2000,340),"expired entries release capacity");
  CompoundTag bad=new CompoundTag();ListTag list=new ListTag();CompoundTag entry=new CompoundTag();entry.putLong("ship",9);entry.putLong("born",5);entry.putLong("until",999999999);list.add(entry);bad.put("timers",list);
  ck(!DsWeaponCooldowns.load(bad).cooling(9,6),"malformed unbounded persisted timer rejected");
  System.out.println("PASS "+n+" saved cooldown assertions");
 }
}"""
with tempfile.TemporaryDirectory(prefix='acm-r2-timer-') as d:
 files=[];root=Path(d)
 for name,source in S.items():
  p=root/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(source,encoding='utf-8');files.append(str(p))
 p=root/'TimerProbe.java';p.write_text(H,encoding='utf-8');files+=[str(p),str(SRC/'deadlystrike/DsWeaponCooldowns.java')]
 subprocess.run([str(JAVA/'javac.exe'),'-encoding','UTF-8','-d',d,*files],check=True)
 subprocess.run([str(JAVA/'java.exe'),'-ea','-cp',d,'TimerProbe'],check=True)
