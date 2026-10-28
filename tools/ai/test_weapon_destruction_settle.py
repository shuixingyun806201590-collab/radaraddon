"""BLAST-6 (user 10-28 "做3吧", batched block writes): a blast breaks its blocks without neighbour updates and, after its last
commit, the broken blocks at the crater's edge tell the neighbours still standing (DestructionBreaker.settle).

Production WeaponDestructionService / DestructionJob in the CBC/Forge/VS fixtures of test_weapon_destruction_commit.py; the
fixture DestructionBreaker records breaks and settles (the real one is Level.destroyBlock with flags 18 + markAndNotifyBlock's
updates, checked by the Forge-classpath compile, not here):
- every break goes through DestructionBreaker.breakBlock;
- nothing is settled before the job's last commit;
- settled == broken cells with a loaded, non-air neighbour this blast did not break (edge), and nothing else: crater insides,
  cracked-only cells and cells left standing are not settled;
- cells and neighbours in a chunk that is not loaded at pass time are left out (never loaded to look);
- a contact hit (damageCell immediate) settles its block at once;
- a checkpoint in the middle of the pass, reloaded, still settles every edge cell;
- mutants (no interior skip; settle before the last commit) are caught.
Not game acceptance.
"""
from test_weapon_destruction_commit import execute, ROOT, PKG
from test_weapon_destruction_backlog import FIXTURES

HARNESS = r'''package com.yourname.radaraddon.destruction;
import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;import net.minecraft.world.level.block.state.BlockState;
public class SettleTest {
 static int checks;static ServerLevel level;static WeaponDestructionService service;
 static void check(boolean yes,String why){if(!yes)throw new AssertionError(why);checks++;}
 static BlockState mat(double h,double t){var s=new BlockState(false);s.hardness=h;s.toughness=t;return s;}
 static final BlockState DIRT=mat(.5,1.5),STONE=mat(1.5,6);
 static void world(){
  WeaponDestructionService.stop(new net.minecraftforge.event.server.ServerStoppedEvent());
  level=new ServerLevel();service=WeaponDestructionService.get(level);level.tick=1000;
  com.yourname.radaraddon.radionet.MiluStrikeOps.allow=true;com.yourname.radaraddon.strike.StrikeZoneOps.protect=false;
  rbasamoyai.createbigcannons.CreateBigCannons.BLOCK_DAMAGE.reset();DestructionBreaker.settled.clear();DestructionBreaker.breaks=0;
  for(int x=-24;x<=24;x++)for(int z=-24;z<=24;z++){for(int y=40;y<=55;y++)level.blocks.put(new BlockPos(x,y,z).asLong(),STONE);for(int y=56;y<=59;y++)level.blocks.put(new BlockPos(x,y,z).asLong(),DIRT);}
 }
 static DestructionJob submit(long id,double power){
  var down=new Vec3(0,-1,0);var r=new DestructionRequest(new UUID(90,id),new UUID(91,id),null,id*31L,new Vec3(0.5,60.0,0.5),down,WarheadDestructionProfile.he(power),down,"none");
  service.submit(level,r);for(var j:service.jobs)if(j.request.id().equals(r.id()))return j;throw new AssertionError("refused");
 }
 static final int[][] SIDES={{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
 static boolean loaded(BlockPos p){return level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4)!=null;}
 /** Broken table cells (the block is no longer the one the table holds) and the edge ones among them. */
 static Set<Long> broken(DestructionJob j){Set<Long> s=new HashSet<>();for(var c:j.commits)if(loaded(c.ref.pos())&&level.getBlockState(c.ref.pos())!=c.state)s.add(c.ref.position());return s;}
 static Set<Long> edge(Set<Long> broken){Set<Long> e=new HashSet<>();
  for(long k:broken){BlockPos p=BlockPos.of(k);for(int[] o:SIDES){BlockPos q=p.offset(o[0],o[1],o[2]);if(!broken.contains(q.asLong())&&loaded(q)&&!level.getBlockState(q).isAir()){e.add(k);break;}}}
  return e;}
 /** The game reads a saved state back as the same interned BlockState; the fixture's NbtUtils makes a new one. */
 static void canonical(DestructionJob loaded,DestructionJob before){
  try{var f=DestructionCell.class.getDeclaredField("state");f.setAccessible(true);
   for(var c:loaded.commits)f.set(c,before.cells.get(c.ref).state);}catch(ReflectiveOperationException e){throw new RuntimeException(e);}
 }
 public static void main(String[] a){
  // A ground crater, stepped by hand: nothing settles until the last commit, then exactly the edge.
  world();var j=submit(1,14);boolean sawLast=false;
  for(int i=0;i<2_000_000;i++){
   boolean done=j.step(service,level);
   if(j.commits!=null&&j.commit<j.commits.size())check(DestructionBreaker.settled.isEmpty(),"no neighbour is told before the last commit");
   if(j.commits!=null&&j.commit==j.commits.size()&&!sawLast){sawLast=true;check(DestructionBreaker.settled.isEmpty(),"the last commit itself tells no one");}
   if(done)break;
  }
  check(sawLast,"job reached its last commit");
  var br=broken(j);var ed=edge(br);var st=new HashSet<>(DestructionBreaker.settled);
  check(DestructionBreaker.breaks==level.destroyed&&level.destroyed==br.size()&&br.size()>100,"every break goes through the breaker: "+DestructionBreaker.breaks+" "+level.destroyed+" "+br.size());
  check(st.equals(ed),"settled == broken cells at the crater's edge ("+st.size()+" vs "+ed.size()+")");
  check(DestructionBreaker.settled.size()==st.size(),"each edge cell told once");
  check(ed.size()<br.size(),"crater inside skipped: "+(br.size()-ed.size())+" of "+br.size());
  long cracked=j.commits.stream().filter(c->c.committed&&level.getBlockState(c.ref.pos())==c.state).count();
  check(cracked>0&&j.commits.stream().noneMatch(c->level.getBlockState(c.ref.pos())==c.state&&st.contains(c.ref.position())),"cracked-only cells are not settled ("+cracked+")");
  System.out.printf(Locale.ROOT,"crater: broken=%d edge=%d (told) inside=%d (skipped) cracked=%d%n",br.size(),ed.size(),br.size()-ed.size(),cracked);
  // The chunk west of the hit unloads after the last commit: its cells are not looked at, and as neighbours they do not count.
  world();var u=submit(2,14);
  for(int i=0;i<2_000_000&&!(u.commits!=null&&u.commit==u.commits.size());i++)u.step(service,level);
  long west=-1L<<32;level.unloaded.add(west);
  for(int i=0;i<2_000_000&&!u.step(service,level);i++);
  var ub=broken(u);var ue=edge(ub);
  check(new HashSet<>(DestructionBreaker.settled).equals(ue)&&!ue.isEmpty(),"edge ignores unloaded neighbours");
  check(DestructionBreaker.settled.stream().map(BlockPos::of).noneMatch(p->p.getX()>>4==-1&&p.getZ()>>4==0),"nothing in the unloaded chunk is settled");
  check(u.commits.stream().anyMatch(c->c.ref.pos().getX()==-1&&c.ref.pos().getZ()>=0&&c.ref.pos().getZ()<16),"the crater reaches the unloaded chunk");
  // Contact hit: one block, settled at once.
  world();var hit=new BlockPos(5,59,5);
  check(WeaponDestructionService.damageCell(level,hit,1000,true)&&DestructionBreaker.settled.equals(List.of(hit.asLong())),"contact break settles its block at once "+DestructionBreaker.settled);
  // Checkpoint in the middle of the pass: the reloaded job settles every edge cell.
  world();var m=submit(3,14);
  for(int i=0;i<2_000_000&&!(m.commits!=null&&m.commit==m.commits.size());i++)m.step(service,level);
  for(int i=0;i<2_000_000&&DestructionBreaker.settled.isEmpty();i++)check(!m.step(service,level),"pass still running");
  int first=DestructionBreaker.settled.size();var me=edge(broken(m));
  var back=DestructionJob.load(m.save(),level);service.jobs.remove(m);service.jobs.add(back);
  canonical(back,m);
  for(int i=0;i<2_000_000&&!back.step(service,level);i++);
  check(first<me.size()&&new HashSet<>(DestructionBreaker.settled).equals(me),"reloaded pass reaches every edge cell ("+first+" told before the checkpoint)");
  System.out.println("PASS "+checks+" BLAST-6 settle assertions");
 }
}'''


def run(mutants=None):
    r = execute(harness=HARNESS, class_name='SettleTest', extra_stubs=FIXTURES, timeout=900, mutants=mutants)
    return r.returncode, r.stdout + r.stderr[-2000:]


def main():
    code, out = run()
    print('\n'.join(l for l in out.splitlines() if 'JAVA_TOOL' not in l))
    assert code == 0, 'settle test failed'
    service = (ROOT/'src/main/java'/PKG/'WeaponDestructionService.java').read_text(encoding='utf-8')
    job = (ROOT/'src/main/java'/PKG/'DestructionJob.java').read_text(encoding='utf-8')
    for label, name, src, anchor, repl, expect in (
            ('tells every broken cell (no inside skip)', 'WeaponDestructionService', service,
             'level.getBlockState(q).isAir())continue;', 'level.getBlockState(q).isAir()&&false)continue;', 'settled == broken cells'),
            ('tells neighbours at every commit', 'DestructionJob', job,
             'cell.committed=true;commit++;return false;', 'cell.committed=true;commit++;service.settle(level,cell,service.brokenCells(level,this));return false;',
             'before the last commit')):
        assert src.count(anchor) == 1, 'mutation anchor ' + label
        code, out = run({name: src.replace(anchor, repl)})
        assert code != 0 and expect in out, (label, out[-800:])
        print('Mutant (%s) CAUGHT' % label)


if __name__ == '__main__':
    main()
