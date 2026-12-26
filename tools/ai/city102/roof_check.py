"""Offline roof scheduler and live journal checks. JDK 17 and fastutil 8.5.9."""
import os
from pathlib import Path
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
from test_campaign_city_build import STUB

PKG = 'com.yourname.radaraddon.campaign'
SRC = HERE.parents[2] / 'src/main/java' / PKG.replace('.', '/')
FLAGS = ['-Xms12m', '-Xmx96m', '-XX:+UseSerialGC', '-XX:ActiveProcessorCount=2']


def boundaries():
    stubs = {k: v for k, v in STUB.items() if k.startswith('net.minecraft.') or
             k.endswith(('.RadarAddonMod', '.CampaignVillages', '.CampaignStateNames'))}

    def inject(name, before, after):
        key = 'net.minecraft.' + name
        assert before in stubs[key], key
        stubs[key] = stubs[key].replace(before, after, 1)

    inject('core.BlockPos', 'public static int getX(long k)',
           'public static BlockPos of(long k){return new BlockPos(getX(k),getY(k),getZ(k));}'
           'public static int getX(long k)')
    inject('server.level.ServerLevel', 'public boolean loaded=true;',
           'public boolean loaded=true; public int probes; public long allowed=Long.MIN_VALUE;')
    inject('server.level.ServerLevel', 'return level.loaded?',
           'level.probes++;return level.loaded || level.allowed==net.minecraft.world.level.ChunkPos.asLong(x,z)?')
    inject('world.level.block.Block', 'stateById(int i){return',
           'stateById(int i){visits++;return')
    inject('world.level.block.Block', 'public class Block{', 'public class Block{public static int visits;')
    stubs['net.minecraft.core.Direction'] = '''public enum Direction {
        NORTH,SOUTH;
        public enum Axis{X,Y,Z}
        public String getName(){return name().toLowerCase(java.util.Locale.ROOT);}
        public static Direction byName(String s){return valueOf(s.toUpperCase(java.util.Locale.ROOT));}
    }'''
    block = 'net.minecraft.world.level.block.'
    stubs[block+'state.properties.Half'] = 'public enum Half { TOP,BOTTOM }'
    stubs[block+'StairBlock'] = '''import net.minecraft.core.Direction;
        import net.minecraft.world.level.block.state.properties.Half;
        public class StairBlock extends Block {
            public StairBlock(){super("oak_stairs");}
            public static final Property<Half> HALF=new Property<>(Half.BOTTOM);
            public static final Property<Direction> FACING=new Property<>(Direction.NORTH);
        }'''
    inject('world.level.block.state.BlockState', 'record BlockState(Block block){',
           '''record BlockState(Block block, net.minecraft.core.Direction facing) {
           public BlockState(Block b){this(b, net.minecraft.core.Direction.NORTH);}
           public BlockState setValue(Property<net.minecraft.core.Direction> p,net.minecraft.core.Direction d){
               return new BlockState(block,d);
           }''')
    inject('world.level.block.state.BlockState', 'return p.value();',
           'return p==StairBlock.FACING ? (T)facing : p.value();')
    inject('world.level.block.state.BlockState', 'public <T>T getValue',
           '@SuppressWarnings("unchecked") public <T>T getValue')
    return stubs


def main():
    cp = os.getenv('VILLAGE_TEST_CLASSPATH')
    if not cp:
        base = Path(os.getenv('GRADLE_USER_HOME', Path.home() / '.gradle'))
        jars = base / 'caches/modules-2/files-2.1/it.unimi.dsi/fastutil/8.5.9'
        cp = next(jars.glob('*/fastutil-8.5.9.jar'), None)
        if not cp:
            raise SystemExit('Point VILLAGE_TEST_CLASSPATH at a fastutil jar')
    with tempfile.TemporaryDirectory(prefix='city102-roof-') as folder:
        out = Path(folder)
        files = [HERE / 'RoofCheck.java', SRC / 'CampaignRoadJournal.java',
                 SRC / 'CampaignCityRoofFix.java', SRC / 'city/CityRoofStairs.java', SRC / 'city/CityRoofBlocks.java']
        for name, body in boundaries().items():
            f = out / (name.replace('.', '/') + '.java')
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text('package ' + name.rsplit('.', 1)[0] + ';' + body, encoding='utf-8')
            files.append(f)
        subprocess.run(['javac', *['-J' + flag for flag in FLAGS], '--release', '17', '-proc:none',
                        '-encoding', 'UTF-8', '-cp', cp, '-sourcepath', out, '-d', out, *files], check=True)
        subprocess.run(['java', *FLAGS, '-ea', '-cp', str(out) + os.pathsep + str(cp),
                        PKG + '.RoofCheck', out], check=True)


if __name__ == '__main__':
    main()
