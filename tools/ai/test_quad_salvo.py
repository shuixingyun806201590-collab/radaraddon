"""Exercise real QuadSalvo, QuadAssembly and moving snapshots. The game and spawn boundary are doubles."""
from pathlib import Path
import subprocess
import tempfile
from test_crew_quad_mount import STUBS, BASE, ROOT, PRODUCTION, java_tools

stubs = dict(STUBS)
def replace(name, old, new):
    assert stubs[name].count(old) == 1, name
    stubs[name] = stubs[name].replace(old, new)

replace("net.minecraft.core.BlockPos", "int z) {", """int z) implements Comparable<BlockPos> {
    public int compareTo(BlockPos p) {
        return y!=p.y?Integer.compare(y,p.y):z!=p.z?Integer.compare(z,p.z):Integer.compare(x,p.x);
    }""")
replace("net.minecraft.server.level.ServerLevel", "public boolean live=true;", """
    public long now;
    public boolean live=true,ticking=true;
    public Object tracked;
    public ServerLevel getServer(){return this;}
    public boolean isSameThread(){return true;}
    public boolean isPositionEntityTicking(BlockPos p){return ticking;}
    public long getGameTime(){return now;}
    public Object getEntity(int id){return tracked;}""")
replace("com.simibubi.create.content.contraptions.AbstractContraptionEntity","public boolean removed;", """
    public boolean removed;
    public boolean isAlive(){return !removed;}
    public BlockPos blockPosition(){return new BlockPos(10,20,30);}
    public int offset;""")
replace("com.simibubi.create.content.contraptions.AbstractContraptionEntity","20-p.z","20+offset-p.z")
stubs.update({
    BASE+"quad.MountedQuadContraption": "class MountedQuadContraption {static final int MAX_FRAMES=256;}",
    BASE+"crew.CrewGun": "public class CrewGun {public static boolean crewOwnsMount(Object l,Object p){return false;}}",
    "net.minecraftforge.fml.common.Mod": "public class Mod {public @interface EventBusSubscriber {String modid();}}",
    "net.minecraftforge.eventbus.api.SubscribeEvent": "public @interface SubscribeEvent {}",
    "net.minecraftforge.event.TickEvent": """public class TickEvent {public enum Phase {START,END}
        public static class LevelTickEvent {public Object level; public Phase phase=Phase.END;}}""",
    "net.minecraftforge.event.entity.EntityLeaveLevelEvent":
        "public record EntityLeaveLevelEvent(Object getLevel,Object getEntity) {}",
    "net.minecraftforge.event.level.LevelEvent": "public class LevelEvent {public record Unload(Object getLevel){}}",
    "net.minecraftforge.event.server.ServerStoppedEvent": "public class ServerStoppedEvent {}",
})
stubs[BASE+"quad.QuadSalvoTest"] = """
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraftforge.event.TickEvent;
import com.simibubi.create.content.contraptions.*;
import com.yourname.radaraddon.ordnance.OrdinanceLaunch;
import static com.yourname.radaraddon.quad.QuadPart.*;
public final class QuadSalvoTest {
    static int checks;
    static void ok(boolean v,String label){checks++;if(!v)throw new AssertionError(label);}
    static final Direction FACE=Direction.SOUTH;
    static void tick(ServerLevel level,long now) {
        level.now=now;
        var event=new TickEvent.LevelTickEvent();event.level=level;QuadSalvo.tick(event);
    }
    static QuadMount load(AbstractContraptionEntity e,BlockPos at,int slot,int gps) {
        var mount = new QuadMount(e.level,e,at);
        QuadPart[] parts={ENGINE,FUEL,CHARGE,GPS,HE};
        for(int i=0;i<parts.length;i++) {
            var p=at.relative(FACE,i);
            if(!e.c.blocks.containsKey(p)){
                var state=new BlockState().setValue(QuadFrameBlock.FACING,FACE).setValue(QuadFrameBlock.TIP,false);
                var frame=new QuadFrameEntity(p,state);
                frame.level=e.level;
                e.c.blocks.put(p,new StructureBlockInfo(p,state,frame.getUpdateTag()));
                e.c.presentBlockEntities.put(p,frame);
                e.c.actors.put(p,new Contraption.Actor());
            }
            mount.at(p).part(slot,parts[i]);
            if(i==3 && gps>0)mount.at(p).target(slot,new Vec3(gps,1,2));
        }
        return mount;
    }
    static void expect(int n,int target) {
        ok(OrdinanceLaunch.shots==n,"shot count "+n+" actual="+OrdinanceLaunch.shots);
        ok(OrdinanceLaunch.target.x==target,"order/GPS "+target);
    }
    public static void main(String[] args){
        var l=new ServerLevel();var e=new AbstractContraptionEntity(l);l.tracked=e;
        var a=BlockPos.ZERO;var b=new BlockPos(1,0,0);var c=new BlockPos(1,1,0);
        var d=new BlockPos(0,0,5);
        var top=load(e,c,0,50);var front=load(e,d,0,40);var right=load(e,b,0,30);
        var left=load(e,a,2,20);load(e,a,0,10);load(e,a,3,-1);load(e,a,1,15);
        left.at(a.relative(FACE,1)).part(1,null);
        l.now=100;QuadSalvo.trigger(l,e);expect(1,10);
        QuadSalvo.trigger(l,e);tick(l,100);tick(l,113);expect(1,10);
        e.offset=71;
        left.at(a.relative(FACE,3)).target(2,new Vec3(22,0,0));
        tick(l,114);expect(2,22);ok(OrdinanceLaunch.center.x>80,"current pose");
        right.at(b.relative(FACE,3)).target(0,null);
        tick(l,128);expect(3,40);
        tick(l,142);expect(4,50);
        tick(l,200);expect(4,50);
        ok(l.writes==0,"no level alias writes");
        ok(left.frame().part(3)==ENGINE&&left.frame().part(1)==ENGINE&&right.frame().part(0)==ENGINE,"invalid kept");
        for(int mode=0;mode<7;mode++){
            var s=new ServerLevel();var v=new AbstractContraptionEntity(s);s.tracked=v;
            var tail=load(v,a,0,1);load(v,a,1,2);
            int before=OrdinanceLaunch.shots;
            QuadSalvo.trigger(s,v);ok(OrdinanceLaunch.shots==before+1,"new salvo");
            switch(mode){
                case 0 -> v.removed=true;
                case 1 -> s.tracked=new AbstractContraptionEntity(s);
                case 2 -> s.unloaded=v.blockPosition();
                case 3 -> s.ticking=false;
                case 4 -> s.live=false;
                case 5 -> QuadSalvo.leave(new net.minecraftforge.event.entity.EntityLeaveLevelEvent(s,v));
                case 6 -> QuadSalvo.unload(new net.minecraftforge.event.level.LevelEvent.Unload(s));
            }
            tick(s,1);v.removed=false;s.tracked=v;s.unloaded=null;s.live=s.ticking=true;tick(s,15);
            ok(OrdinanceLaunch.shots==before+1,"cancel before tick 14 "+mode);
            ok(tail.frame().part(1)==ENGINE&&QuadAssembly.scan(tail,1).target().x==2,"keep GPS "+mode);
        }
        var mixed=load(e,a,0,90);
        var m=a.relative(FACE,2);
        var info=e.c.blocks.get(m);
        e.c.blocks.put(m,new StructureBlockInfo(m,info.state().setValue(QuadFrameBlock.FACING,Direction.EAST),info.nbt()));
        ok(!QuadAssembly.scan(mixed,0).complete(),"mismatched facing");
        System.out.println("PASS "+checks+" quad salvo checks");
    }
}
"""

def main():
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix="quad-salvo-") as tmp:
        work=Path(tmp)
        src=ROOT/"src/main/java/com/yourname/radaraddon"
        files=[src/"quad"/(n+".java") for n in (*PRODUCTION,"QuadSalvo")]
        files.append(src/"contraption/ContraptionSnapshots.java")
        for key,body in stubs.items():
            pkg,name=key.rsplit(".",1)
            p=work/(name+".java")
            p.write_text(f"package {pkg};\n{body}",encoding="utf8")
            files.append(p)
        subprocess.run([javac,"-encoding","UTF-8","-d",work,*files],check=True)
        subprocess.run([java,"-cp",work,BASE+"quad.QuadSalvoTest"],check=True)

if __name__=="__main__":
    main()
