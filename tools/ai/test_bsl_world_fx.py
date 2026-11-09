"""Shader pack/vanilla routing contracts. Exercise the actual particle classes without a GL context."""
import json
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
BASE = ROOT / "src/main/java/com/yourname/radaraddon/client"
PKG = "com.yourname.radaraddon.client."
STUBS = {
    PKG+"ShaderPipelineCompat": "public class ShaderPipelineCompat { public static boolean active,shadow; public static boolean packInUse(){return active;} public static boolean shadowPass(){return shadow;} }",
    PKG+"FarParticleCull": "public class FarParticleCull { public static void mark(Object p,double x,double y,double z){} }",
    PKG+"ParticleWaterDepth": "public class ParticleWaterDepth {public static int restores;public static void restoreForParticles(){restores++;}}",
    "com.mojang.blaze3d.systems.RenderSystem": """public class RenderSystem {
      public static int touches; public static void disableBlend(){touches++;} public static void setShader(java.util.function.Supplier<Object> x){touches++;}
      public static void setShaderTexture(int n,Object t){touches++;} public static void depthMask(boolean b){touches++;}
      public static void enableDepthTest(){touches++;} public static void depthFunc(int n){touches++;}}""",
    "com.mojang.blaze3d.vertex.BufferBuilder": "public class BufferBuilder {public void begin(Object a,Object b){}}",
    "com.mojang.blaze3d.vertex.Tesselator": "public class Tesselator {public void end(){}}",
    "com.mojang.blaze3d.vertex.DefaultVertexFormat": "public class DefaultVertexFormat {public static final Object PARTICLE=new Object();}",
    "com.mojang.blaze3d.vertex.VertexFormat": "public class VertexFormat {public enum Mode{QUADS}}",
    "org.lwjgl.opengl.GL11": "public class GL11 {public static int GL_LEQUAL;}",
    "net.minecraftforge.api.distmarker.Dist": "public enum Dist {CLIENT}",
    "net.minecraftforge.api.distmarker.OnlyIn": "public @interface OnlyIn {Dist value();}",
    "net.minecraft.world.phys.Vec3": """public class Vec3 {public final double x,y,z;public Vec3(double a,double b,double c){x=a;y=b;z=c;}
        public double distanceTo(Vec3 p){return Math.sqrt(Math.pow(x-p.x,2)+Math.pow(y-p.y,2)+Math.pow(z-p.z,2));}}""",
    "net.minecraft.client.Minecraft": """public class Minecraft {public static final Minecraft INSTANCE=new Minecraft();
        public static Minecraft getInstance(){return INSTANCE;} public net.minecraft.client.renderer.GameRenderer gameRenderer;}""",
    "net.minecraft.client.renderer.GameRenderer": """public class GameRenderer {public static Object getParticleShader(){return null;}
        public GameRenderer getMainCamera(){return this;} public net.minecraft.world.phys.Vec3 getPosition(){return new net.minecraft.world.phys.Vec3(0,0,0);}}""",
    "net.minecraft.client.renderer.texture.TextureManager": "public class TextureManager {}",
    "net.minecraft.client.renderer.texture.TextureAtlas": "public class TextureAtlas {public static Object LOCATION_PARTICLES;}",
    "net.minecraft.client.multiplayer.ClientLevel": "public class ClientLevel {}",
    "net.minecraft.client.particle.Particle": """public abstract class Particle {protected double x,y,z,xd,yd,zd;protected int age,lifetime;
        protected float gravity,alpha=1;protected boolean removed,hasPhysics;
        public void tick(){age++;} public void setSize(float a,float b){} public void setAlpha(float x){alpha=x;}}""",
    "net.minecraft.client.particle.TextureSheetParticle": """public abstract class TextureSheetParticle extends Particle {
        public TextureSheetParticle(net.minecraft.client.multiplayer.ClientLevel l,double x,double y,double z){this.x=x;this.y=y;this.z=z;}
        public void setSprite(Object a){}public void setSpriteFromAge(SpriteSet s){}public abstract boolean shouldCull();
        public abstract int getLightColor(float f);public abstract ParticleRenderType getRenderType();public abstract float getQuadSize(float f);}""",
    "net.minecraft.client.particle.ParticleRenderType": """public interface ParticleRenderType {
        void begin(com.mojang.blaze3d.vertex.BufferBuilder b,net.minecraft.client.renderer.texture.TextureManager t);
        void end(com.mojang.blaze3d.vertex.Tesselator t);
        int[] calls={0,0}; ParticleRenderType PARTICLE_SHEET_OPAQUE=new ParticleRenderType(){
         public void begin(com.mojang.blaze3d.vertex.BufferBuilder b,net.minecraft.client.renderer.texture.TextureManager t){calls[0]++;}
         public void end(com.mojang.blaze3d.vertex.Tesselator t){calls[1]++;}};
        ParticleRenderType PARTICLE_SHEET_TRANSLUCENT=new ParticleRenderType(){
         public void begin(com.mojang.blaze3d.vertex.BufferBuilder b,net.minecraft.client.renderer.texture.TextureManager t){}
         public void end(com.mojang.blaze3d.vertex.Tesselator t){}};}""",
    "net.minecraft.client.particle.SpriteSet": "public interface SpriteSet {Object get(int n,int max);}",
    "net.minecraft.core.particles.SimpleParticleType": "public class SimpleParticleType {}",
    "net.minecraft.client.particle.ParticleProvider": """public interface ParticleProvider<T> {Particle createParticle(T p,net.minecraft.client.multiplayer.ClientLevel l,
        double x,double y,double z,double vx,double vy,double vz);}""",
}

HARNESS = """
import com.yourname.radaraddon.client.*;
import com.yourname.radaraddon.client.particle.WariumShockRingParticle;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.world.phys.Vec3;
public class WorldFxTest {
    static void eq(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    public static void main(String[] args){
        var ring=(WariumShockRingParticle)new WariumShockRingParticle.Provider((n,max)->null)
                .createParticle(null,null,0,0,0,1,0,0);
        var burst=new ConventionalShockwaveBurst(new Vec3(0,0,0),10,30,0,Double.NaN,37);
        eq(ring.getQuadSize(1)==8.5f,"legacy ring size");
        ShaderPipelineCompat.active=true;
        ring.followFront(burst,4);
        eq(ring.getRenderType()==ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT,"Oculus phase");
        eq(Math.abs(ring.getQuadSize(.5f)-burst.front(4.5))<.0001,"same front radius");
        ring.tick();
        eq(Math.abs(ring.getQuadSize(0)-burst.front(5))<.0001,"same lifetime after tick");
        ShaderPipelineCompat.shadow=true;
        eq(ring.getQuadSize(.5f)==0,"no pressure ring written to the shadow map");
        ShaderPipelineCompat.shadow=false;
        ShaderPipelineCompat.active=false;
        eq(ring.getQuadSize(.5f)==0,"old pack ring hidden on return to refraction");
        var sheet=ParticleWaterSheet.BULKY_OPAQUE;
        var buf=new BufferBuilder();var tess=new Tesselator();
        ShaderPipelineCompat.active=true;sheet.begin(buf,null);sheet.end(tess);
        eq(ParticleRenderType.calls[0]==1&&ParticleRenderType.calls[1]==1,"old queued sheet delegated once");
        eq(RenderSystem.touches==0&&ParticleWaterDepth.restores==0,"no raw depth/state writes during pack pass");
        ShaderPipelineCompat.active=false;sheet.begin(buf,null);sheet.end(tess);
        eq(ParticleWaterDepth.restores==1&&RenderSystem.touches>0,"original vanilla depth path");
    }
}
"""


class WorldEffectsTests(unittest.TestCase):
    def test_actual_ring_and_sheet_on_pack_toggle(self):
        with tempfile.TemporaryDirectory(prefix="bsl-world-fx-") as name:
            directory = Path(name)
            files = []
            for full_name, body in STUBS.items():
                package, cls = full_name.rsplit(".", 1)
                path = directory / (cls+".java")
                path.write_text(f"package {package};\n{body}")
                files.append(str(path))
            harness = directory / "WorldFxTest.java"
            harness.write_text(HARNESS)
            real = [BASE/"particle/WariumShockRingParticle.java", BASE/"ParticleWaterSheet.java", BASE/"ConventionalShockwaveBurst.java"]
            javac = shutil.which("javac")
            self.assertTrue(javac, "JDK 17 is required")
            subprocess.run([javac, "-encoding", "UTF-8", "-d", str(directory), *files, *map(str,real), str(harness)], check=True)
            subprocess.run([shutil.which("java"), "-cp", str(directory), "WorldFxTest"], check=True)

    def test_world_entry_points(self):
        shock = (BASE/"ConventionalShockwave.java").read_text("utf-8")
        self.assertIn("boolean pack=ShaderPipelineCompat.packInUse()",shock)
        self.assertRegex(shock,r"(?s)boolean refract=!pack&&.*?&&ConventionalShockwaveScene\.capture\(\)")
        self.assertIn("ModParticles.WARIUM_SHOCK_RING.get()",shock)
        self.assertIn("PARTICLE_FRONTS.contains(burst)",shock)
        water = (BASE/"ParticleWaterDepth.java").read_text("utf-8")
        stage = water.split("public static void onStage(",1)[1].split("@",1)[0]
        self.assertLess(stage.index("if (ShaderPipelineCompat.packInUse())"),stage.index("capture();"))
        self.assertNotIn('isLoaded("oculus")',water)
        late = (BASE/"ParticleWaterLate.java").read_text("utf-8")
        self.assertLess(late.index("if (ShaderPipelineCompat.packInUse()) return"),late.index("applySolidDepthForLate()"))
        self.assertLess(late.index("if (!ParticleWaterDepth.applySolidDepthForLate()) return"),late.index("p.render(buf"))
        atlas=ROOT/"src/main/resources/assets/radaraddon"
        sprites=json.loads((atlas/"particles/warium_shock_ring.json").read_text("utf-8"))["textures"]
        self.assertTrue(sprites)
        for key in sprites:
            path=atlas/"textures/particle"/(key.split(":")[1]+".png")
            self.assertEqual(path.read_bytes()[25],6,"ring texture must include RGBA")

if __name__=="__main__":
    unittest.main()
