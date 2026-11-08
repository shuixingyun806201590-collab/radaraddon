"""Run the production FCR/designator main-frame coordinator against a deterministic camera/FBO recorder."""
import argparse
import os
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java'
CLIENT = 'com.yourname.radaraddon.client'
DISPLAY = CLIENT + '.display'
MC = 'net.minecraft'
FORGE = 'net.minecraftforge'
BLAZE = 'com.mojang.blaze3d'

STUBS = {
    'org.lwjgl.opengl.GL11': 'public class GL11 {public static final int GL_NEAREST=9728;}',
    BLAZE+'.pipeline.RenderTarget': 'public class RenderTarget {public int width=160,height=90,viewWidth=160,viewHeight=90,color;}',
    BLAZE+'.pipeline.TextureTarget': 'public class TextureTarget extends RenderTarget {public TextureTarget(int w,int h,boolean depth,boolean mac){width=viewWidth=w;height=viewHeight=h;}public void destroyBuffers(){color=-1;}}',
    BLAZE+'.systems.RenderSystem': 'public class RenderSystem {public static boolean isOnRenderThread(){return true;}public static void recordRenderCall(Runnable r){r.run();}}',
    MC+'.client.gui.screens.Screen': 'public class Screen {}',
    MC+'.client.multiplayer.ClientLevel': 'public class ClientLevel {}',
    MC+'.world.entity.Entity': 'public class Entity {}',
    MC+'.world.phys.HitResult': 'public class HitResult {}',
    MC+'.world.phys.Vec3': 'public record Vec3(double x,double y,double z) {public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}}',
    MC+'.client.CameraType': 'public enum CameraType {FIRST_PERSON, THIRD_PERSON_FRONT;public boolean isFirstPerson(){return this==FIRST_PERSON;}public boolean isMirrored(){return this==THIRD_PERSON_FRONT;}}',
    MC+'.client.Minecraft': '''
        import net.minecraft.client.multiplayer.ClientLevel; import net.minecraft.client.gui.screens.Screen;
        import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.*;import com.mojang.blaze3d.pipeline.RenderTarget;
        public class Minecraft {public static final Minecraft M=new Minecraft();public static final boolean ON_OSX=false;
        public static Minecraft getInstance(){return M;}public ClientLevel level=new ClientLevel();public Entity player=new Entity(),crosshairPickEntity=new Entity(),cameraEntity=player;public boolean globalPostChain=true;
        public Screen screen=new Screen();public HitResult hitResult=new HitResult();public final RenderTarget main=new RenderTarget();
        public RenderTarget getMainRenderTarget(){return main;} public Entity getCameraEntity(){return cameraEntity;}public void setCameraEntity(Entity e){globalPostChain=false;cameraEntity=e;}
        public final Options options=new Options();public final Renderer gameRenderer=new Renderer();
        public static class Options {public boolean hideGui;public CameraType type=CameraType.THIRD_PERSON_FRONT;
        public CameraType getCameraType(){return type;}public void setCameraType(CameraType v){type=v;}}
        public static class Renderer {public final Cam cam=new Cam();public Cam getMainCamera(){return cam;}}
        public static class Cam {public Vec3 eye;public Entity owner;public void setup(ClientLevel l,Entity e,boolean d,boolean m,float p){owner=e;}}}
    ''',
    CLIENT+'.CameraOwnership': 'public class CameraOwnership {public static boolean other;public static boolean feedCapturing(){return other;}public static boolean observerBlocked(){return other;}}',
    CLIENT+'.PeekCamClient': 'public class PeekCamClient {public static boolean isCapturing(){return false;}}',
    CLIENT+'.CameraPositions': 'public class CameraPositions {public static void set(net.minecraft.client.Minecraft.Cam c,net.minecraft.world.phys.Vec3 v) throws ReflectiveOperationException{c.eye=v;}}',
    CLIENT+'.WorldRenderState': 'public class WorldRenderState implements AutoCloseable {public WorldRenderState(boolean reset){if(reset)throw new AssertionError("world matrices changed");}public void close(){}}',
    CLIENT+'.eo.EoSubviewBudget': 'public class EoSubviewBudget {public static boolean allowed=true;public static int claims,finished;public static boolean claim(String id,int priority){if(allowed)claims++;return allowed;} public static void finish(){finished++;}}',
    CLIENT+'.observer.ObserverController': 'public class ObserverController {public static boolean active(){return false;}}',
    'com.yourname.radaraddon.RadarAddonMod': 'public class RadarAddonMod {public static final String MOD_ID="radaraddon";public static final Logger LOGGER=new Logger();public static class Logger {public void warn(String s,String p,Throwable f){}}}',
    'com.yourname.radaraddon.entity.PeriscopeCameraEntity': 'public class PeriscopeCameraEntity extends net.minecraft.world.entity.Entity {public net.minecraft.world.phys.Vec3 eye;public PeriscopeCameraEntity(net.minecraft.client.multiplayer.ClientLevel w){}public void snapTo(net.minecraft.world.phys.Vec3 v,float yaw,float pitch){eye=v;}}',
    'com.yourname.radaraddon.vs2.VS2ReflectionHelper': 'public class VS2ReflectionHelper {public static boolean isLiveMinecraftLevel(net.minecraft.client.multiplayer.ClientLevel l){return l!=null;}}',
    FORGE+'.api.distmarker.Dist': 'public enum Dist {CLIENT}',
    FORGE+'.fml.common.Mod': 'public @interface Mod {public @interface EventBusSubscriber {String modid();net.minecraftforge.api.distmarker.Dist value();}}',
    FORGE+'.eventbus.api.EventPriority': 'public enum EventPriority {NORMAL,LOW,LOWEST}',
    FORGE+'.eventbus.api.SubscribeEvent': 'public @interface SubscribeEvent {EventPriority priority() default EventPriority.NORMAL;}',
    FORGE+'.event.TickEvent': 'public class TickEvent {public enum Phase {START,END} public static class RenderTickEvent {public Phase phase;public float renderTickTime=.6f;public RenderTickEvent(Phase p){phase=p;}}}',
    FORGE+'.client.event.ViewportEvent': '''
        public class ViewportEvent {public static class ComputeCameraAngles {public float yaw,pitch,roll;
        public net.minecraft.client.Minecraft.Cam getCamera(){return net.minecraft.client.Minecraft.M.gameRenderer.cam;}
        public void setYaw(float x){yaw=x;}public void setPitch(float x){pitch=x;}public void setRoll(float x){roll=x;}}
        public static class ComputeFov {public double fov;public void setFOV(double x){fov=x;}}}
    ''',
    FORGE+'.client.event.ClientPlayerNetworkEvent': 'public class ClientPlayerNetworkEvent {public static class LoggingOut {}}',
    DISPLAY+'.OptClientSettings': 'public class OptClientSettings {enum Quality {OFF,MED}static Quality quality(){return Quality.MED;}}',
    DISPLAY+'.FixedFeedBuffer': '''
        import com.mojang.blaze3d.pipeline.RenderTarget;
        class FixedFeedBuffer {static void blit(RenderTarget a,RenderTarget b,int x,int y,int w,int h,int f){if (a==b||w<1||h<1)throw new AssertionError("invalid copy");b.color=a.color;}}
    ''',
}

for feed in ('FcrBarrelFeedCapture','DesignatorFeedCapture'):
    STUBS[DISPLAY+'.'+feed]=f'''
        class {feed} {{static final double CAM_ALT=200;static FixedFeedPose wanted;static int published=-1;static boolean fail;
        static boolean wants(FixedFeedPose p){{return p==wanted;}}static FixedFeedPose due(long t){{return wanted;}}
        static void receive(com.mojang.blaze3d.pipeline.RenderTarget m){{if(fail)throw new IllegalStateException("simulated GPU failure");published=m.color;}}
        static void reset(){{published=-1;wanted=null;fail=false;}}}}
    '''

HARNESS = '''
import net.minecraft.client.*;import net.minecraft.client.multiplayer.ClientLevel;import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.phys.*;import net.minecraft.world.entity.Entity;import net.minecraftforge.event.TickEvent;
import net.minecraftforge.client.event.ViewportEvent;import com.yourname.radaraddon.client.CameraOwnership;import com.yourname.radaraddon.client.eo.EoSubviewBudget;

public class FixedFeedHarness {
    static final Minecraft mc=Minecraft.M;
    static void assertOk(boolean x,String s){if(!x)throw new AssertionError(s);}
    static void tick(TickEvent.Phase p){FixedFeedCapture.onFrame(new TickEvent.RenderTickEvent(p));}
    static void start(){tick(TickEvent.Phase.START);}
    static void end(){tick(TickEvent.Phase.END);}
    static void prime(){start();assertOk(mc.cameraEntity==mc.player,"primer altered camera");mc.main.color=11;FixedFeedCapture.finishWorldFrame();end();}
    static FixedFeedPose pose(boolean f){return new FixedFeedPose(f,1,new Vec3(4,204,5),f?23:-180,f?-12:90,f?52:75);}
    static void request(boolean f){FixedFeedPose p=pose(f);if(f)FcrBarrelFeedCapture.wanted=p;else DesignatorFeedCapture.wanted=p;}
    static void camera(boolean f){
        assertOk(FixedFeedCapture.isCapturing(f)&&mc.cameraEntity!=mc.player&&mc.options.hideGui,"missing real-world lens");
        assertOk(mc.options.type==CameraType.FIRST_PERSON,"lens still third person");
        ViewportEvent.ComputeCameraAngles a=new ViewportEvent.ComputeCameraAngles();FixedFeedCapture.onCamera(a);
        ViewportEvent.ComputeFov v=new ViewportEvent.ComputeFov();FixedFeedCapture.onFov(v);
        FixedFeedPose p=pose(f);assertOk(a.yaw==p.yaw()&&a.pitch==p.pitch()&&a.roll==0&&v.fov==p.fov(),"wrong lens angles/FOV");
        assertOk(mc.gameRenderer.cam.eye.equals(p.eye()),"wrong physical lens position");
    }
    static void restored(){
        assertOk(mc.cameraEntity==mc.player&&!mc.options.hideGui&&mc.options.type==CameraType.THIRD_PERSON_FRONT,"player not restored");
        assertOk(!FixedFeedCapture.isCapturing(true)&&!FixedFeedCapture.isCapturing(false),"stale capture");
        assertOk(EoSubviewBudget.claims==EoSubviewBudget.finished,"budget stuck");
        assertOk(mc.globalPostChain,"temporary camera reset the active vanilla post chain");
    }
    public static void main(String[] a){
        Vec3 ground=new Vec3(12,73,-9);
        assertOk(FixedFeedPose.satellite(1,ground,true,5).eye().equals(new Vec3(12,129,-9)),"5 chunks: lens must be 56 blocks above target");
        assertOk(FixedFeedPose.satellite(1,ground,true,24).eye().y()==273,"high range retains 200-block view");
        assertOk(FixedFeedPose.satellite(1,ground,false,5).eye().y()==273,"vanilla height changed");
        assertOk(FixedFeedPose.designatorAltitude(true,0)==16,"short-distance floor");
        start();end(); boolean barrel=!a[0].equals("designator");
        request(barrel);prime();start();camera(barrel);
        Screen ui=mc.screen;HitResult hit=mc.hitResult;Entity picked=mc.crosshairPickEntity;
        mc.hitResult=new HitResult();mc.crosshairPickEntity=new Entity();mc.main.color=42;
        if(a[0].equals("copy-error"))FcrBarrelFeedCapture.fail=true;
        if(a[0].equals("close"))mc.screen=new Screen();
        if(a[0].equals("stale"))FcrBarrelFeedCapture.wanted=null;
        if(!a[0].equals("skipped")){
            FixedFeedCapture.finishWorldFrame();assertOk(mc.main.color==11,"sensor leaked into player background");
            assertOk(mc.screen==ui||a[0].equals("close"),"changed screen");
        }
        end();restored();
        assertOk(mc.hitResult==hit&&mc.crosshairPickEntity==picked,"corrupted picking");
        int displayed=barrel?FcrBarrelFeedCapture.published:DesignatorFeedCapture.published;
        assertOk(displayed==(a[0].equals("normal")||a[0].equals("designator")?42:-1),"stale or absent texture");
        CameraOwnership.other=true;request(barrel);prime();start();restored();end();
        mc.level=new ClientLevel();start();end();restored();
        if(a[0].equals("normal")){
            CameraOwnership.other=false;request(true);prime();EoSubviewBudget.allowed=false;
            start();restored();end();
        }
        System.out.println("PASS "+a[0]);
    }
}
'''

def run_gl(args):
    from test_bsl_vapour_material import classpath
    cp=classpath(args)
    if not args.classpath:
        cache=Path(os.environ.get('GRADLE_USER_HOME',Path.home()/'.gradle'))/'caches/modules-2/files-2.1'
        extra=[]
        for group,artifact in [('org.lwjgl','lwjgl-glfw'),('org.lwjgl','lwjgl-opengl'),('org.lwjgl','lwjgl-stb'),
                               ('io.netty','netty-common'),('com.mojang','authlib')]:
            for jar in (cache/group/artifact).rglob('*.jar'):
                if not jar.name.endswith(('-sources.jar','-javadoc.jar')) and ('-natives-' not in jar.name or
                        jar.name.endswith(('-natives-windows.jar','-natives-linux.jar','-natives-macos.jar','-natives-macos-arm64.jar'))):
                    extra.append(str(jar))
        cp+=os.pathsep+os.pathsep.join(extra)
    with tempfile.TemporaryDirectory() as name:
        args_file=Path(name)/'javac.args'
        def quote(value):return '"'+str(value).replace('\\','/')+'"'
        args_file.write_text('\n'.join(['-cp',quote(cp),'-d',quote(name),
            quote(SRC/DISPLAY.replace('.','/')/'FixedFeedBuffer.java'),quote(ROOT/'tools/ai/fixtures/bsl/FixedFeedGlHarness.java')]),
            encoding='utf-8')
        subprocess.run(['javac','@'+str(args_file)],check=True,cwd=name)
        java_args=Path(name)/'java.args'
        java_args.write_text('\n'.join(['-cp',quote(str(name)+os.pathsep+cp),DISPLAY+'.FixedFeedGlHarness']),encoding='utf-8')
        subprocess.run(['java','@'+str(java_args)],check=True,cwd=name)

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('--gpu',action='store_true',help='also run a hidden Minecraft/LWJGL framebuffer test on the local OpenGL driver')
    parser.add_argument('--minecraft',type=Path,help='named Forge/Minecraft 1.20.1 jar')
    parser.add_argument('--classpath',help='optional full mapped MC, LWJGL runtime and native classpath')
    args=parser.parse_args()

    with tempfile.TemporaryDirectory() as name:
        tmp=Path(name)
        for cls,code in {**STUBS,DISPLAY+'.FixedFeedHarness':HARNESS}.items():
            p=tmp/(cls.replace('.','/')+'.java')
            p.parent.mkdir(parents=True,exist_ok=True)
            p.write_text('package '+cls.rsplit('.',1)[0]+';\n'+code,encoding='utf-8')
        sources=[str(p) for p in tmp.rglob('*.java')]
        sources += [str(SRC/DISPLAY.replace('.','/')/(p+'.java')) for p in ('FixedFeedCapture','FixedFeedPose')]
        subprocess.run(['javac','-encoding','UTF-8','-d',str(tmp),*sources],check=True)
        for mode in ('normal','designator','close','stale','copy-error','skipped'):
            subprocess.run(['java','-cp',str(tmp),DISPLAY+'.FixedFeedHarness',mode],check=True)

    client=SRC/CLIENT.replace('.','/')
    world=(client/'WorldOptics.java').read_text(encoding='utf-8')
    assert world.count('FixedFeedCapture.finishWorldFrame();')==1
    for name in ['FcrBarrelFeedCapture','DesignatorFeedCapture','FixedFeedCapture']:
        s=(client/'display'/(name+'.java')).read_text(encoding='utf-8')
        assert '.renderLevel(' not in s and '.resize(' not in s and 'mc.screen =' not in s.replace('mc.screen ==','')
    map_src=(client/'DesignatorSatMapPainter.java').read_text(encoding='utf-8')
    assert 'DesignatorFeedCapture.request(focus)' in map_src and 'DesignatorFeedCapture.draw(' in map_src
    wall=(client/'display/DesignatorMissileWallPainters.java').read_text(encoding='utf-8')
    assert 'DesignatorFeedCapture.requestWall(focus)' in wall
    print('PASS post-composite hook, SAT UI/wall entry points, no second world render or main resize')
    if args.gpu:run_gl(args)

if __name__=='__main__':
    main()
