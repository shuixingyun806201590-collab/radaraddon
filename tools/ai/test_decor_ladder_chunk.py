"""Exercise both ladder redirects against client/server doubles and optionally verify the installed ED call site."""
import argparse
import json
from pathlib import Path
import subprocess
import tempfile
from test_munition_terrain import java_tools

ROOT = Path(__file__).resolve().parents[2]
PKG = 'com.yourname.radaraddon.mixin.engineersdecor'
SOURCE = ROOT / 'src/main/java' / PKG.replace('.', '/') / 'MixinDecorLadderCheck.java'
STUBS = {
    'org.spongepowered.asm.mixin.Mixin': 'public @interface Mixin {String[] targets(); boolean remap();}',
    'org.spongepowered.asm.mixin.Pseudo': 'public @interface Pseudo {}',
    'org.spongepowered.asm.mixin.Unique': 'public @interface Unique {}',
    'org.spongepowered.asm.mixin.injection.At': 'public @interface At {String value();String target();}',
    'org.spongepowered.asm.mixin.injection.Redirect': 'public @interface Redirect {String method();At at();boolean remap();int require();}',
    'net.minecraft.core.BlockPos': 'public record BlockPos(int getX,int getZ) {}',
    'net.minecraft.world.level.Level': 'public class Level {}',
    'net.minecraft.server.level.ServerLevel': '''public class ServerLevel extends net.minecraft.world.level.Level {
        public boolean onThread=true,loaded; public int probes;
        public ServerLevel getServer(){return this;} public boolean isSameThread(){return onThread;}
        public ServerLevel getChunkSource(){return this;} public Object getChunkNow(int x,int z){
            if (x!=-2 || z!=2) throw new AssertionError("wrong feet column");probes++;return loaded?this:null;
        }}''',
    'net.minecraft.world.entity.player.Player': '''public class Player {
        public net.minecraft.world.level.Level level;public boolean climbable;public int checks;
        public net.minecraft.world.level.Level level(){return level;}
        public net.minecraft.core.BlockPos blockPosition(){return new net.minecraft.core.BlockPos(-17,32);}
        public boolean onClimbable(){checks++;return climbable;}
    }''',
    PKG+'.LadderProbe': '''import net.minecraft.world.entity.player.Player;
    import net.minecraft.server.level.ServerLevel;
    public class LadderProbe extends MixinDecorLadderCheck {
        static void check(boolean condition){if(!condition)throw new AssertionError();}
        public static void main(String[] args) throws Exception{
            for(String suffix:new String[]{"Srg","Dev"}){
                var redirect=MixinDecorLadderCheck.class.getDeclaredMethod("radaraddon$decorClimbable"+suffix,Player.class);
                redirect.setAccessible(true);var hook=new LadderProbe();var p=new Player();var w=new ServerLevel();
                p.level=w;p.climbable=true;
                check(!(boolean)redirect.invoke(hook,p) && w.probes==1 && p.checks==0);
                w.loaded=true;check((boolean)redirect.invoke(hook,p) && p.checks==1);
                p.climbable=false;check(!(boolean)redirect.invoke(hook,p) && p.checks==2);
                p.climbable=true;w.loaded=false;w.onThread=false;
                check((boolean)redirect.invoke(hook,p) && w.probes==3 && p.checks==3);
                p.level=new net.minecraft.world.level.Level();
                check((boolean)redirect.invoke(hook,p) && p.checks==4);
            }
            System.out.println("PASS 10 checks across both mapping names");
        }
    }''',
}

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--mod', type=Path, help="installed Engineer's Decor JAR")
    args=parser.parse_args()
    assert 'engineersdecor.MixinDecorLadderCheck' in json.loads((ROOT/'src/main/resources/mixins.radaraddon.json').read_text())['mixins']
    javac,java=java_tools()
    if args.mod:
        javap=Path(javac).with_name('javap'+Path(javac).suffix)
        output=subprocess.check_output([javap,'-p','-c','-classpath',str(args.mod),'wile.engineersdecor.ModEngineersDecor'],text=True)
        method=output.split('void onPlayerEvent(net.minecraftforge.event.entity.living.LivingEvent$LivingTickEvent);',1)[1].split('return\n',2)
        body='return\n'.join(method[:2])
        assert body.count('Method net/minecraft/world/entity/player/Player.m_6147_:()Z')==1
        assert 'Method wile/engineersdecor/blocks/EdLadderBlock.onPlayerUpdateEvent:' in body
        print('PASS installed observer and ladder dispatch')
    with tempfile.TemporaryDirectory() as tmp:
        work=Path(tmp)
        sources=[SOURCE]
        for cls,body in STUBS.items():
            package,_,_=cls.rpartition('.')
            f=work/(cls.replace('.','/')+'.java')
            f.parent.mkdir(parents=True,exist_ok=True);f.write_text('package '+package+';\n'+body,encoding='utf8')
            sources.append(f)
        subprocess.run([javac,'-encoding','UTF-8','-proc:none','-d',str(work),*map(str,sources)],check=True)
        subprocess.run([java,'-cp',str(work),PKG+'.LadderProbe'],check=True)

if __name__=='__main__':
    main()
