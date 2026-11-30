package com.yourname.radaraddon.mixin.create;

import com.jozufozu.flywheel.core.source.ShaderSources;
import com.jozufozu.flywheel.util.box.GridAlignedBB;
import com.mojang.blaze3d.systems.RenderSystem;
import com.simibubi.create.content.contraptions.render.ContraptionProgram;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.ZipFile;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import static org.lwjgl.opengl.GL33C.*;

/** Tests the release coordinate routine and the actual Create vertex shader on a hidden OpenGL context. */
public final class ShipLightCoordinateChecks {
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void movingSurface() throws Exception {
        Method matrix = MixinFlwShipLightCoordinates.class.getDeclaredMethod("radaraddon$shipLightMatrix",
                Matrix4f.class, Matrix4f.class, double.class, double.class, double.class,
                com.jozufozu.flywheel.util.box.ImmutableBox.class);
        matrix.setAccessible(true);
        int vertices = 0;
        double worst = 0;
        for (int anchor : new int[]{0, 28_000_001, -28_000_001}) {
            GridAlignedBB box = new GridAlignedBB(anchor - 6, 96, -anchor - 8, anchor + 5, 105, -anchor + 9);
            box.nextPowerOf2Centered();
            require(box.sizeX() == 16 && box.sizeY() == 16 && box.sizeZ() == 32, "padded texture size");
            for (int frame = 0; frame <= 24; frame++) {
                double t = frame / 24.0;
                double x = anchor + .125 + .5 * t;
                double y = 100.25 - .125 * t;
                double z = -anchor - .25 + .375 * t;
                Matrix4f flap = new Matrix4f().translation(.25f, .625f, -.75f)
                        .rotateZYX((float) (t * .9), (float) (t * -.6), (float) (t * .2))
                        .translate(-.25f, -.625f, .75f);
                Matrix4d parent = new Matrix4d().translation(14_000_000 + 1050*t, 310 - 25*t, -12_000_000 + 210*t)
                        .rotateXYZ(t*.65, t*2.8, -t*.7).scale(.5+t, 1.25, 2.2);
                Matrix4d inverse = new Matrix4d(parent).invert();
                Matrix4f uv = new Matrix4f();
                matrix.invoke(null, uv, flap, x, y, z, box);
                for (float vx : new float[]{-2.25f, 0f, 2.75f})
                    for (float vy : new float[]{-.375f, .625f})
                        for (float vz : new float[]{-1.875f, 0f, 3.125f}) {
                            Vector3d p = new Matrix4d(flap).transformPosition(new Vector3d(vx, vy, vz));
                            p.add(x-anchor, y-100, z+anchor);
                            parent.transformPosition(p);
                            inverse.transformPosition(p);
                            p.add(anchor - box.getMinX(), 100 - box.getMinY(), -anchor - box.getMinZ());
                            Vector3f sampled = uv.transformPosition(new Vector3f(vx, vy, vz));
                            worst = Math.max(worst, Math.abs(p.x - sampled.x * box.sizeX()));
                            worst = Math.max(worst, Math.abs(p.y - sampled.y * box.sizeY()));
                            worst = Math.max(worst, Math.abs(p.z - sampled.z * box.sizeZ()));
                            vertices++;
                        }
            }
        }
        require(worst < 1e-5, "texel error " + worst);
        System.out.printf(Locale.ROOT, "%d moving vertices, worst %.9f texels%n", vertices, worst);
    }

    private static String shader(String createJar) throws Exception {
        String source;
        try (ZipFile file = new ZipFile(createJar)) {
            var entry = file.getEntry("assets/create/flywheel/shaders/context/contraption.glsl");
            source = new String(file.getInputStream(entry).readAllBytes(), StandardCharsets.UTF_8);
        }
        var patch = new MixinFlywheelContraptionLightShader() {};
        Method apply = patch.getClass().getSuperclass().getDeclaredMethod("radaraddon$orientLightVolume",
                ShaderSources.class, ResourceLocation.class, String.class);
        apply.setAccessible(true);
        var id = new ResourceLocation("create", "context/contraption.glsl");
        String compiled = (String) apply.invoke(patch, null, id, source);
        require(!compiled.equals(source), "installed Create shader unmatched");
        require(compiled.equals(apply.invoke(patch, null, id, compiled)), "duplicate shader edit");
        require(source.equals(apply.invoke(patch, null, new ResourceLocation("other", "context/contraption.glsl"), source)),
                "unrelated shader edit");
        String customized = source.replace("BoxCoord =", "BoxCoord  =");
        require(customized.equals(apply.invoke(patch, null, id, customized)), "unrecognized resource pack edit");
        // Compile the installed vertex-stage entry point with only its external context declarations supplied.
        return "#version 150\n#define VERTEX_SHADER\nstruct Vertex {vec3 pos; vec3 normal;};\nout float FragDistance;\n"
                + compiled.replaceAll("(?m)^#use[^\\r\\n]*", "")
                + "\nvoid main() { Vertex v; v.pos = vec3(1,2,3); v.normal = vec3(0,1,0); gl_Position = FLWVertex(v); }\n";
    }

    private static void groundShipGround(String source) throws Exception {
        require(GLFW.glfwInit(), "GLFW");
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        long window = GLFW.glfwCreateWindow(1, 1, "Ship light regression", 0, 0);
        try {
            require(window != 0, "hidden context");
            GLFW.glfwMakeContextCurrent(window);
            GL.createCapabilities();
            RenderSystem.initRenderThread();
            int stage = glCreateShader(GL_VERTEX_SHADER);
            glShaderSource(stage, source);
            glCompileShader(stage);
            require(glGetShaderi(stage, GL_COMPILE_STATUS) == GL_TRUE, glGetShaderInfoLog(stage));
            int program = glCreateProgram();
            glAttachShader(program, stage);
            glTransformFeedbackVaryings(program, new CharSequence[]{"BoxCoord"}, GL_INTERLEAVED_ATTRIBS);
            glLinkProgram(program);
            require(glGetProgrami(program, GL_LINK_STATUS) == GL_TRUE, glGetProgramInfoLog(program));
            ContraptionProgram draw = new ContraptionProgram(new ResourceLocation("test", "contraption"), program);
            glUseProgram(program);
            var patch = new MixinFlwShipLightCoordinates() {};
            Class<?> mixin = patch.getClass().getSuperclass();
            Method bindShipLight = mixin.getDeclaredMethod("radaraddon$bindShipLight", ContraptionProgram.class, CallbackInfo.class);
            Field matrix = mixin.getDeclaredField("radaraddon$lightMatrix");
            Field onShip = mixin.getDeclaredField("radaraddon$shipLight");
            bindShipLight.setAccessible(true);
            matrix.setAccessible(true);
            onShip.setAccessible(true);
            ((Matrix4f) matrix.get(patch)).scaling(.125f);
            int data = glGenBuffers();
            glBindBuffer(GL_TRANSFORM_FEEDBACK_BUFFER, data);
            glBufferData(GL_TRANSFORM_FEEDBACK_BUFFER, 12, GL_STREAM_READ);
            glBindBufferBase(GL_TRANSFORM_FEEDBACK_BUFFER, 0, data);
            glBindVertexArray(glGenVertexArrays());
            glEnable(GL_RASTERIZER_DISCARD);
            for (boolean ship : new boolean[]{false, true, false}) {
                // The project's hook runs directly after each native Create bind. Both use the same linked program.
                draw.bind(new Matrix4f(), new AABB(-1, -2, -3, 7, 6, 5));
                onShip.setBoolean(patch, ship);
                bindShipLight.invoke(patch, draw, null);
                glBeginTransformFeedback(GL_POINTS);
                glDrawArrays(GL_POINTS, 0, 1);
                glEndTransformFeedback();
                float[] uv = new float[3];
                glGetBufferSubData(GL_TRANSFORM_FEEDBACK_BUFFER, 0, uv);
                for (int i = 0; i < 3; i++) require(uv[i] == (i+1)*(ship ? .125f : .25f), "wrong GPU texcoord");
            }
            require(glGetError() == GL_NO_ERROR, "GL error");
            System.out.println("Ground / ship / ground shader output matched on " + glGetString(GL_RENDERER));
        } finally {
            if (window != 0) GLFW.glfwDestroyWindow(window);
            GLFW.glfwTerminate();
        }
    }

    public static void main(String[] args) throws Exception {
        movingSurface();
        groundShipGround(shader(args[0]));
    }
}
