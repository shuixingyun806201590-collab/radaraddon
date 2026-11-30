"""Execute production HMG box transactions against minimal inventory/level doubles.

Also runs nine-model aim math, prior CBC guards and face/UV coverage. No game bench.
"""
from pathlib import Path
import subprocess
import tempfile
import json
import sys

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT/'src/main/java'
PKG = 'com/yourname/radaraddon/'
STUBS = {
'net/minecraft/core/BlockPos.java': 'public class BlockPos {}',
'net/minecraft/world/InteractionResult.java': 'public enum InteractionResult {SUCCESS,PASS,CONSUME}',
'net/minecraft/network/chat/Component.java': 'public class Component {public static Component translatable(String key,Object... args){return new Component();}}',
'net/minecraft/world/item/ItemStack.java': '''public class ItemStack {
 public Object item; public int count,damage;
 public ItemStack(Object item,int count,int damage){this.item=item;this.count=count;this.damage=damage;}
 public boolean is(Object item){return this.item==item;} public boolean isEmpty(){return count<=0;}
 public int getDamageValue(){return damage;} public int getCount(){return count;} public void shrink(int n){count=Math.max(0,count-n);}
}''',
'net/minecraft/world/Container.java': 'public interface Container {int getContainerSize(); net.minecraft.world.item.ItemStack getItem(int i); void setChanged();}',
'net/minecraft/world/level/Level.java': '''public class Level {
 public boolean isClientSide; public boolean live=true; public Object gun; public int updates;
 public Object getBlockEntity(net.minecraft.core.BlockPos pos){return gun;}
 public Object getBlockState(net.minecraft.core.BlockPos pos){return new Object();}
 public void sendBlockUpdated(net.minecraft.core.BlockPos p,Object a,Object b,int flags){updates++;}
}''',
'net/minecraft/server/level/ServerLevel.java': 'public class ServerLevel extends net.minecraft.world.level.Level {}',
'net/minecraft/world/entity/player/Player.java': '''public class Player {
 public static class Abilities {public boolean instabuild;} public final Abilities abilities=new Abilities();
 public Abilities getAbilities(){return abilities;}
 public void displayClientMessage(net.minecraft.network.chat.Component c,boolean overlay){}
}''',
PKG+'bread/init/MianbaosModernwarfareModItems.java': '''public class MianbaosModernwarfareModItems {
 public static final Holder AMMOBOX_1=new Holder();
 public static class Holder {private final Object item=new Object(); public Object get(){return item;}}
}''',
PKG+'vs2/VsPhysics.java': 'public class VsPhysics {public static boolean isLiveLevel(net.minecraft.world.level.Level l){return l.live;}}',
}
TEST = '''package com.yourname.radaraddon.bread.block;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import java.lang.reflect.Proxy;

public class HmgBoxOffline {
 static int belt,checks; static long reload; static boolean dirty;
 static ItemStack box(int count,int damage){return new ItemStack(MianbaosModernwarfareModItems.AMMOBOX_1.get(),count,damage);}
 static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
 static Container inventory(ItemStack... items){return new Container(){public int getContainerSize(){return items.length;}
  public ItemStack getItem(int i){return items[i];}public void setChanged(){dirty=true;}};}
 public static void main(String[] args){
  BreadHmgGun gun=(BreadHmgGun)Proxy.newProxyInstance(HmgBoxOffline.class.getClassLoader(),new Class[]{BreadHmgGun.class},(o,m,a)->{
   switch(m.getName()){case "belt":return belt;case "setBelt":belt=(Integer)a[0];return null;
   case "setReloadUntil":reload=(Long)a[0];return null;default:throw new AssertionError(m.getName());}
  });
  ItemStack first=box(1,0);belt=0;
  check(BreadHmgAmmo.load(gun,first,false));check(belt==150&&first.count==0&&reload==Long.MIN_VALUE);
  ItemStack second=box(1,0);for(int n=150;n>0;n--){belt=n;check(!BreadHmgAmmo.load(gun,second,false));check(second.count==1&&belt==n);}
  belt=0;check(BreadHmgAmmo.load(gun,second,false));check(belt==150&&second.count==0);
  for(int damage:new int[]{1,50,99,100}){belt=0;ItemStack s=box(1,damage);check(!BreadHmgAmmo.load(gun,s,false));check(belt==0&&s.count==1);}
  ItemStack wrong=new ItemStack(new Object(),64,0);check(!BreadHmgAmmo.load(gun,wrong,false));check(wrong.count==64);
  check(!BreadHmgAmmo.load(gun,box(0,0),false));
  ItemStack creative=box(1,0);check(BreadHmgAmmo.load(gun,creative,true));check(belt==150&&creative.count==1);
  belt=0;ItemStack a=box(1,0),b=box(1,0);Container inv=inventory(wrong,box(1,25),a,b);
  check(BreadHmgAmmo.boxes(inv)==2);check(BreadHmgAmmo.loadInventory(gun,inv,false));check(a.count==0&&b.count==1&&dirty&&belt==150);
  check(!BreadHmgAmmo.loadInventory(gun,inv,false));check(b.count==1);
  ServerLevel level=new ServerLevel();level.gun=gun;Player player=new Player();BlockPos pos=new BlockPos();
  belt=0;ItemStack click=box(1,0);check(BreadHmgAmmo.use(level,pos,player,click)==InteractionResult.CONSUME);
  check(belt==150&&click.count==0&&level.updates==1);
  ItemStack duplicate=box(1,0);BreadHmgAmmo.use(level,pos,player,duplicate);check(duplicate.count==1&&level.updates==1);
  belt=0;level.live=false;check(BreadHmgAmmo.use(level,pos,player,duplicate)==InteractionResult.PASS);check(duplicate.count==1&&belt==0);
  level.live=true;level.isClientSide=true;BreadHmgAmmo.use(level,pos,player,duplicate);check(duplicate.count==1&&belt==0);
  System.out.println("box transactions: "+checks+" checks passed");
 }
}
'''


def run(args):
    result=subprocess.run(args,cwd=ROOT,text=True,encoding='utf-8',errors='replace',capture_output=True)
    if result.returncode:
        raise RuntimeError(result.stdout+result.stderr)
    print(result.stdout.strip())


def main():
    with tempfile.TemporaryDirectory(prefix='radar-hmg-') as directory:
        out=Path(directory)
        files=[]
        for rel,body in STUBS.items():
            file=out/rel;file.parent.mkdir(parents=True,exist_ok=True)
            file.write_text('package '+rel.rsplit('/',1)[0].replace('/','.')+';\n'+body,encoding='utf-8');files.append(str(file))
        test=out/'HmgBoxOffline.java';test.write_text(TEST,encoding='utf-8');files.append(str(test))
        files += [str(SRC/(PKG+p)) for p in ['bread/block/BreadHmgAmmo.java','bread/block/BreadHmgRules.java',
            'bread/block/BreadHmgGun.java','client/bread/BreadHmgAnim.java','bread/entity/BreadHmgBulletRules.java']]
        files += [str(ROOT/'tools/ai/bread'/p) for p in ['HmgOffline.java','HmgBulletOffline.java']]
        run(['javac','-encoding','UTF-8','-d',str(out),*files])
        for cls,args in [('block.HmgBoxOffline',[]),('block.HmgOffline',[]),('entity.HmgBulletOffline',[str(SRC)])]:
            run(['java','-cp',str(out),'com.yourname.radaraddon.bread.'+cls,*args])
        for mutant in range(1,10):
            r=subprocess.run(['java','-cp',str(out),'com.yourname.radaraddon.bread.block.HmgOffline','--mutate',str(mutant)],capture_output=True)
            assert r.returncode!=0, f'mutant {mutant} survived'
        print('aim/reload regression: all 9 mutants rejected')
    run([sys.executable,'tools/ai/bread_hmg_stand_models.py','--check'])
    # Existing ids, states, registered submodels and exact asset coverage.
    sys.path.insert(0,str(ROOT/'tools/ai'))
    from bread_hmg_stand_models import STANDS, ASSETS
    for name in STANDS:
        states=json.loads((ASSETS/f'blockstates/{name}.json').read_text(encoding='utf-8'))['variants']
        assert set(states)=={'facing='+d for d in ('north','east','south','west')}
        for state in states.values(): assert state['model']=='radaraddon:block/'+name
    print('six legacy ids: existing item/blockstate models preserved')


if __name__=='__main__':main()
