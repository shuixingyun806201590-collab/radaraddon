"""Exercise the optical pass lifecycle with a strict framebuffer/colour-blit recorder."""
import json
import shutil
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PACKAGE = "com.yourname.radaraddon.client"
STUBS = {
    "net.minecraft.resources.ResourceLocation": "public record ResourceLocation(String ns,String path) {}",
    "com.yourname.radaraddon.RadarAddonMod":
        'public class RadarAddonMod { public static String MOD_ID="radaraddon"; public static final Log LOGGER=new Log();'
        'public static class Log {public void warn(String s,Object p,Object e) {}} }',
    "net.minecraft.client.Minecraft":
        "public class Minecraft { public static final Minecraft MC=new Minecraft(); public Object level=new Object();"
        "public com.mojang.blaze3d.pipeline.RenderTarget main=new com.mojang.blaze3d.pipeline.RenderTarget(3);"
        "public static Minecraft getInstance(){return MC;} public com.mojang.blaze3d.pipeline.RenderTarget getMainRenderTarget()"
        "{return main;} public Object getTextureManager(){return null;} public Object getResourceManager(){return null;}}",
    "com.mojang.blaze3d.pipeline.RenderTarget":
        "public class RenderTarget {public int width=960,height=540,viewWidth=960,viewHeight=540,frameBufferId; "
        "public RenderTarget(int id){frameBufferId=id;}}",
    "com.mojang.blaze3d.systems.RenderSystem":
        "public class RenderSystem {public static void disableScissor(){}"
        "public static void colorMask(boolean a,boolean b,boolean c,boolean d){} }",
    "org.lwjgl.opengl.GL11":
        "public class GL11 {public static final int GL_COLOR_BUFFER_BIT=0x4000,GL_NEAREST=0x2600,GL_SCISSOR_TEST=0x0c11;public static boolean glIsEnabled(int key){return false;} public static void glDisable(int key){} }",
    "org.lwjgl.opengl.GL30":
        "public class GL30 {public static final int GL_READ_FRAMEBUFFER=0x8CA8, GL_DRAW_FRAMEBUFFER=0x8CA9;"
        "public static int read=41, draw=42, blits; public static void glBlitFramebuffer(int x,int y,int w,int h,"
        "int x1,int y1,int w1,int h1,int mask,int filter){"
        "var m=net.minecraft.client.Minecraft.MC.main; if (read!=71 || draw!=m.frameBufferId || mask!=0x4000 "
        "|| w!=m.width || w1!=w || h!=m.height || h1!=h) throw new AssertionError(); blits++;}}",
    "com.mojang.blaze3d.platform.GlStateManager":
        "import org.lwjgl.opengl.GL30; public class GlStateManager { public static void _glBindFramebuffer(int t,int f)"
        "{if(t==GL30.GL_READ_FRAMEBUFFER)GL30.read=f;else if(t==GL30.GL_DRAW_FRAMEBUFFER)GL30.draw=f;else throw new AssertionError();}}",
    PACKAGE + ".WorldRenderState":
        "import org.lwjgl.opengl.GL30; public class WorldRenderState implements AutoCloseable {int r=GL30.read,d=GL30.draw;"
        "public void close(){GL30.read=r;GL30.draw=d;}}",
    "net.minecraft.client.renderer.PostChain":
        "import com.mojang.blaze3d.pipeline.RenderTarget; import net.minecraft.resources.ResourceLocation;"
        "public class PostChain {public static int built,sized,drawn,closed;public static boolean fail;"
        "RenderTarget swap=new RenderTarget(71);public PostChain(Object a,Object b,RenderTarget m,ResourceLocation id){built++;}"
        "public void resize(int w,int h){sized++;swap.viewWidth=w;swap.viewHeight=h;}public void process(float f){if(fail)throw new IllegalStateException();drawn++;}"
        "public RenderTarget getTempTarget(String s){if(!s.equals(\"swap\"))throw new AssertionError();return swap;}"
        "public void close(){closed++;}}",
}

PROBE = """
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import org.lwjgl.opengl.GL30;

public class OpticsProbe {
    static void eq(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        var p=new WorldOpticPass("fpv"); var mc=Minecraft.MC;
        p.render(false,0);eq(PostChain.built==0 && GL30.blits==0);
        p.render(true,0);p.render(true,0);
        eq(PostChain.built==1 && PostChain.sized==1 && GL30.blits==2);
        eq(GL30.read==41 && GL30.draw==42);
        mc.main.width=mc.main.viewWidth=1280;p.render(true,0);eq(PostChain.built==1 && PostChain.sized==2);
        mc.main=new com.mojang.blaze3d.pipeline.RenderTarget(7);p.render(true,0);
        eq(PostChain.built==2 && PostChain.closed==1 && GL30.blits==4);
        PostChain.fail=true;p.render(true,0);p.render(true,0);
        eq(PostChain.built==2 && PostChain.closed==2 && GL30.blits==4 && GL30.read==41 && GL30.draw==42);
        PostChain.fail=false;p.reset();p.render(true,0);eq(PostChain.built==3 && GL30.blits==5);
        p.render(false,0);eq(PostChain.closed==3);
        mc.level=null;p.render(true,0);eq(PostChain.built==3);
    }
}
"""

def main():
    for name in ("fpv","nv","norden_field"):
        post=json.loads((ROOT/f"src/main/resources/assets/radaraddon/shaders/post/{name}.json").read_text(encoding="utf8"))
        assert post["targets"]==["swap"]
        assert post["passes"]==[{"name":"radaraddon:"+name,"intarget":"minecraft:main","outtarget":"swap"}]
    for name in ("flir","flir_bhot"):
        post=json.loads((ROOT/f"src/main/resources/assets/radaraddon/shaders/post/{name}.json").read_text(encoding="utf8"))
        assert len(post["passes"])==1 and post["passes"][0]["outtarget"]=="swap"
    mixin=(ROOT/"src/main/java/com/yourname/radaraddon/mixin/client/MixinGameRendererThermal.java").read_text(encoding="utf8")
    assert 'render(FJZ)V' in mixin and 'RenderSystem;clear(IZ)V", ordinal=0' in mixin
    assert 'WorldOptics.finishFeeds();' in mixin
    for name in ("FixedFeedCapture","FeedCaptureEyeFix","RcwsFeedCapture","WingmanEoFeedCapture","PeriscopeFeedCapture","MissileChaseFeedCapture"):
        source=(ROOT/"src/main/java/com/yourname/radaraddon/client/display"/(name+".java")).read_text(encoding="utf8")
        assert ".setCameraEntity(" not in source, name+" would discard the camera post effect"
    with tempfile.TemporaryDirectory() as tmp:
        folder=Path(tmp)
        for qname,body in STUBS.items():
            pkg,cls=qname.rsplit(".",1)
            path=folder/Path(*pkg.split("."))/(cls+".java")
            path.parent.mkdir(parents=True,exist_ok=True)
            path.write_text("package "+pkg+";\n"+body,encoding="utf8")
        package=Path(*PACKAGE.split("."))
        shutil.copyfile(ROOT/"src/main/java"/package/"WorldOpticPass.java",folder/package/"WorldOpticPass.java")
        (folder/package/"OpticsProbe.java").write_text("package "+PACKAGE+";\n"+PROBE,encoding="utf8")
        subprocess.run(["javac","-encoding","UTF-8","-d",str(folder),*map(str,folder.rglob("*.java"))],check=True)
        subprocess.run(["java","-cp",str(folder),PACKAGE+".OpticsProbe"],check=True)
    print("PASS: three color-only optical programs, resize, reuse, target change, failure/reload and caller framebuffer restoration")

if __name__=="__main__":
    main()
