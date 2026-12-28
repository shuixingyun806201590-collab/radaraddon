import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.opengl.GL;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33C.*;

/** Hidden GL smoke test using the real GLSL and JSON bindings. Fixtures replace world data, not shader code. */
public final class FarMeshShaderReview {
    private static final int SIZE = 33; // odd: the lamp centre is exactly the centre pixel
    private static int program, coverage, instance, uv2, positions, checks;

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        checks++;
    }

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);
        GLFWErrorCallback errors = GLFWErrorCallback.createPrint(System.err).set();
        check(glfwInit(), "GLFW");
        try {
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
            glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
            long window = glfwCreateWindow(SIZE, SIZE, "FarMesh review", 0, 0);
            check(window != 0, "GL context");
            glfwMakeContextCurrent(window);
            GL.createCapabilities();
            System.out.println(glGetString(GL_RENDERER) + " | " + glGetString(GL_VERSION));
            link(Path.of(args[0]), Files.readAllLines(Path.of(args[1])));
            fixture();
            weather();
            proxies();
            check(glGetError() == GL_NO_ERROR, "final GL error");
            System.out.println("PASS hidden framebuffer, " + checks + " checks. Synthetic inputs, no world or FPS test.");
            glfwDestroyWindow(window);
        } finally {
            glfwTerminate();
            glfwSetErrorCallback(null);
            errors.free();
        }
    }

    private static void link(Path shaderDir, List<String> bindings) throws Exception {
        program = glCreateProgram();
        for (String ext : List.of("vsh", "fsh")) {
            int shader = glCreateShader(ext.equals("vsh") ? GL_VERTEX_SHADER : GL_FRAGMENT_SHADER);
            glShaderSource(shader, Files.readString(shaderDir.resolve("far_mesh." + ext)));
            glCompileShader(shader);
            check(glGetShaderi(shader, GL_COMPILE_STATUS) != 0, ext + " " + glGetShaderInfoLog(shader));
            glAttachShader(program, shader);
            glDeleteShader(shader);
        }
        int attr = 0;
        for (String line : bindings) if (line.startsWith("attribute "))
            glBindAttribLocation(program, attr++, line.split(" ")[1]);
        glLinkProgram(program);
        check(glGetProgrami(program, GL_LINK_STATUS) != 0, "link " + glGetProgramInfoLog(program));
        glUseProgram(program);
        int unit = 0;
        for (String line : bindings) {
            String[] a = line.split(" ");
            if (a[0].equals("attribute")) continue;
            int id = glGetUniformLocation(program, a[1]);
            if (a[0].equals("sampler")) {
                glUniform1i(id, unit);
                glActiveTexture(GL_TEXTURE0 + unit++);
                int tex = glGenTextures();
                glBindTexture(GL_TEXTURE_2D, tex);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
                if (a[1].equals("FarDhCoverage") || a[1].equals("FarObjectShadow")) {
                    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA32I, 1, 3, 0, GL_RGBA_INTEGER, GL_INT, new int[12]);
                    if (a[1].equals("FarDhCoverage")) coverage = tex;
                } else {
                    float[] rgba = switch (a[1]) {
                        case "Sampler0" -> new float[]{.39f,.61f,.24f,.93f};
                        case "Sampler1" -> new float[]{.11f,.25f,.53f,1};
                        default -> new float[]{1,1,1,1};
                    };
                    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA32F, 1, 1, 0, GL_RGBA, GL_FLOAT, rgba);
                }
            } else if (a[0].equals("int")) {
                int[] v = Arrays.stream(a, 2, a.length).mapToInt(Integer::parseInt).toArray();
                switch (v.length) {
                    case 1 -> glUniform1iv(id, v);
                    case 2 -> glUniform2iv(id, v);
                    case 4 -> glUniform4iv(id, v);
                    default -> throw new IllegalArgumentException(line);
                }
            } else {
                float[] v = new float[a.length - 2];
                for (int i = 0; i < v.length; i++) v[i] = Float.parseFloat(a[i+2]);
                switch (v.length) {
                    case 1 -> glUniform1fv(id, v);
                    case 2 -> glUniform2fv(id, v);
                    case 3 -> glUniform3fv(id, v);
                    case 4 -> glUniform4fv(id, v);
                    case 16 -> glUniformMatrix4fv(id, false, v);
                    default -> throw new IllegalArgumentException(line);
                }
            }
        }
        check(coverage != 0 && glGetError() == GL_NO_ERROR, "JSON declarations");
        System.out.println("Linked far_mesh.vsh + far_mesh.fsh, " + attr + " attributes / " + unit + " samplers");
    }

    private static int loc(String name) {
        int id = glGetUniformLocation(program, name);
        if (id < 0) throw new AssertionError("missing active uniform " + name);
        return id;
    }

    private static void fixture() {
        glBindFramebuffer(GL_FRAMEBUFFER, glGenFramebuffers());
        int rb = glGenRenderbuffers();
        glBindRenderbuffer(GL_RENDERBUFFER, rb);
        glRenderbufferStorage(GL_RENDERBUFFER, GL_RGBA32F, SIZE, SIZE);
        glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, rb);
        int depth = glGenRenderbuffers();
        glBindRenderbuffer(GL_RENDERBUFFER, depth);
        glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT24, SIZE, SIZE);
        glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, depth);
        check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE, "RGBA32F + depth");
        glViewport(0, 0, SIZE, SIZE);
        glClearColor(-1, -1, -1, -1); // unambiguously different from an additive halo (alpha zero)
        glBindVertexArray(glGenVertexArrays());
        glBindBuffer(GL_ARRAY_BUFFER, positions = glGenBuffers());
        glBufferData(GL_ARRAY_BUFFER, new float[]{-8,64,-8, 8,64,-8, -8,64,8, 8,64,8}, GL_STATIC_DRAW);
        int pos = glGetAttribLocation(program, "Position");
        glEnableVertexAttribArray(pos);
        glVertexAttribPointer(pos, 3, GL_FLOAT, false, 0, 0L);
        glVertexAttrib2f(glGetAttribLocation(program, "UV0"), .5f, .5f);
        glVertexAttrib3f(glGetAttribLocation(program, "Normal"), 0, 1, 0);
        uv2 = glGetAttribLocation(program, "UV2");
        glVertexAttribI4i(uv2, 0, -1, 0, 1);
        instance = glGenBuffers();
        glBindBuffer(GL_ARRAY_BUFFER, instance);
        glVertexAttribIPointer(uv2, 4, GL_INT, 16, 0L);
        glVertexAttribDivisor(uv2, 1);
        // Off-axis orthographic top view of one 16x16 ownership cell, (0,62), about 1 km away.
        glUniformMatrix4fv(loc("ModelViewMat"), false,
            new float[]{1,0,0,0, 0,0,1,0, 0,-1,0,0, 8,-1000,-100,1});
        glUniformMatrix4fv(loc("ProjMat"), false,
            new float[]{.125f,0,0,0, 0,.125f,0,0, 0,0,-.001f,0, -1,125,0,1});
        glUniform3f(loc("FarOrigin"), 8,-100,1000);
        glUniform2f(loc("FarHaze"), 9500,.7f);
        glUniform2f(loc("FarHazeH"), 37,1350);
        glUniform1f(loc("FarArt"), 1);
        glUniform1f(loc("FarPass"), 1);
        glUniform1f(loc("FarDhOwnershipRadius"), 2000);
        glUniform1i(loc("FarDhCoverageLevels"), 1);
        owners(0,0,0,0);
        check(glGetError() == GL_NO_ERROR, "fixture");
    }

    private static void owners(int dh, int live, int observed, int coarse) {
        // Use the spare unit for editing, preserving the active sampler bindings.
        glActiveTexture(GL_TEXTURE0 + 10);
        glBindTexture(GL_TEXTURE_2D, coverage);
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 1, 3, GL_RGBA_INTEGER, GL_INT,
            new int[]{0,62,0,2, 1,1,0,0, dh,live,observed,coarse});
    }

    private static float[] draw(int mode) {
        glClear(GL_COLOR_BUFFER_BIT);
        glUniform1f(loc("FarObject"), mode);
        if (mode >= 3 || glGetVertexAttribi(uv2, GL_VERTEX_ATTRIB_ARRAY_ENABLED) != 0) glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, mode == 5 ? 20 : 4, 1);
        else glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
        float[] pixel = new float[4];
        glReadPixels(SIZE/2, SIZE/2, 1, 1, GL_RGBA, GL_FLOAT, pixel);
        int error = glGetError();
        check(error == GL_NO_ERROR, "GL " + error + " mode " + mode);
        for (float component : pixel)
            if (!Float.isFinite(component)) throw new AssertionError("nonfinite " + Arrays.toString(pixel));
        return pixel;
    }

    private static float luma(float[] p) { return .2126f*p[0] + .7152f*p[1] + .0722f*p[2]; }

    private static float rangeByHeight(float x, float y) {
        glVertexAttrib3f(glGetAttribLocation(program, "Normal"),x,y,0);
        glBindBuffer(GL_ARRAY_BUFFER, positions);
        float lo = 2, hi = 0;
        for (int i=0; i<=48; i++) {
            float h = 64 + i * .25f;
            glBufferSubData(GL_ARRAY_BUFFER, 0, new float[]{-8,h,-8, 8,h,-8, -8,h,8, 8,h,8});
            // Translate the fixture back so ONLY the material height changes.
            glUniformMatrix4fv(loc("ModelViewMat"), false,
                new float[]{1,0,0,0, 0,0,1,0, 0,-1,0,0, 8,-1000,-100-(h-64),1});
            float light = luma(draw(0));
            lo = Math.min(lo, light);
            hi = Math.max(hi, light);
        }
        glBufferSubData(GL_ARRAY_BUFFER, 0, new float[]{-8,64,-8, 8,64,-8, -8,64,8, 8,64,8});
        glUniformMatrix4fv(loc("ModelViewMat"), false,
            new float[]{1,0,0,0, 0,0,1,0, 0,-1,0,0, 8,-1000,-100,1});
        return hi-lo;
    }

    private static void atmosphere() {
        int n = glGetAttribLocation(program, "Normal");
        glUniform4f(loc("FarPolish"),1,63,0,.6f);
        scene("sun",.6f,1,.99f,0);
        glUniform3f(loc("SunDir"),.8f,0,.6f);
        float before = luma(draw(0));
        glUniform2f(loc("FarAtmosphere"),1,1);
        float plains = rangeByHeight(.15f,.988686f);
        float cliff = rangeByHeight(.94f,.341174f);
        float[] lit = draw(0);
        glVertexAttrib3f(n,-.94f,.341174f,0);
        float[] back = draw(0);
        check(plains < .00002f, "a gentle slope cannot acquire height stripes");
        check(cliff > .012f && cliff < .15f, "rock strata contrast");
        check(luma(lit) > luma(back) && lit[0]/lit[2] > back[0]/back[2] && luma(back)>.15f, "warm face, cool shade");
        glVertexAttrib3f(n,0,1,0);
        float lo=1,hi=0;
        for(int i=0;i<=36;i++) {
            glUniform4f(loc("FarCloud"),i*480,i*288,1,0);
            float value=luma(draw(0));
            lo=Math.min(lo,value);
            hi=Math.max(hi,value);
        }
        check(hi-lo > .01f && lo > hi*.88f,"bounded drifting shade");
        glUniform4f(loc("FarCloud"),0,0,1,0);
        float wrap = luma(draw(0));
        glUniform4f(loc("FarCloud"),192000,192000,1,0);
        check(Math.abs(luma(draw(0))-wrap)<.0001f,"cloud wrap");
        glUniform2f(loc("FarAtmosphere"),0,0);
        glUniform4f(loc("FarCloud"),0,0,1,0);
        check(Math.abs(before-luma(draw(0)))<.00002,"atmosphere switch rollback");
        System.out.printf("plainsDelta=%.6f cliffDelta=%.5f lit=%.4f shade=%.4f cloud=%.4f..%.4f%n",
                plains,cliff,luma(lit),luma(back),lo,hi);
    }

    private static float scene(String name, float sun, float dry, float sky, float glow) {
        glUniform3f(loc("FarAirSun"), (float)Math.sqrt(1 - sun*sun),sun,0);
        glUniform3f(loc("FarSkyParams"), 0,0,dry);
        glUniform3f(loc("FarWaterLight"), sky,sky,sky);
        glUniform3f(loc("FarHazeColor"), sky*.7f,sky*.8f,sky*.9f);
        glUniform4f(loc("FarCloud"), 0,0,dry,0);
        glUniform4f(loc("FarSurface"), 0,0,0,sun);
        glUniform1f(loc("FarGlow"), glow);
        float[] old = draw(0);
        glUniform4f(loc("FarSurface"), 1,0,0,sun);
        glUniform1f(loc("FarGlow"), glow*.12f);
        float[] next = draw(0);
        check(old[3] == 1 && next[3] == 1 && luma(next) > 0 && luma(next) < 1, name);
        System.out.printf("%s luma legacy=%.4f upgraded=%.4f%n", name, luma(old), luma(next));
        if (glow > .5f) check(luma(next) < .85f*luma(old), "twilight restored noon light");
        if (dry == 0) check(Math.abs(next[1] - old[1]) > .0001f, "rain path unchanged");
        return luma(next);
    }

    private static void weather() {
        int color = glGetAttribLocation(program, "Color");
        glVertexAttrib4f(color, .90f,0,1,.5f);
        atmosphere();
        glUniform4f(loc("FarPolish"),0,0,0,0);
        float day = scene("day",1,1,.99f,0);
        float rain = scene("rain",1,0,.70f,0);
        float dusk = scene("dusk",0,1,.40f,1);
        float wetNight = scene("rainy night",-1,0,.085f,0);
        float night = scene("night",-1,1,.12f,0);
        glUniform4f(loc("FarPolish"),1,63,1,1);
        float overcast = scene("polish rain",1,0,.70f,0);
        glUniform4f(loc("FarPolish"),1,63,0,0);
        float sunset = scene("polish dusk",0,1,.40f,1);
        check(overcast > sunset && sunset > night, "polish brightness order");
        glUniform4f(loc("FarPolish"),1,63,0,1);
        glUniform4f(loc("FarCloudSun"),.1f,0,140,1);
        glUniform4f(loc("FarCloud"),0,0,1,0);
        float baseline = luma(draw(0));
        glUniform4f(loc("FarCloud"),0,0,1,.065f);
        float shadow = luma(draw(0));
        check(shadow <= baseline + .0001f && shadow >= .934f * baseline,"cloud bound");
        glUniform4f(loc("FarCloud"),0,0,1,0);
        glUniform4f(loc("FarSurface"),1,65536,-65536,0);
        check(Math.abs(luma(draw(0))-baseline)<.001f,"world wrap");
        glUniform4f(loc("FarPolish"),0,0,0,0);
        scene("legacy rollback",-1,1,.12f,0);
        check(wetNight > 0 && wetNight < night, "rainy night illumination");
        check(day > rain && rain > dusk && dusk > night, "day/rain/dusk/night order");
        glVertexAttrib4f(color, .93f,0,1,0);
        check(draw(0)[3] == -1, "ground pass includes water");
        glUniform1f(loc("FarPass"), 2);
        float[] water = draw(0);
        check(water[3] == 1 && water[2] > water[0], "night water");
        glUniform1f(loc("FarMode"), 1);
        glUniform4f(loc("FarSurface"), 0,0,0,0);
        check(draw(0)[3] == .75f, "pack water coverage");
        owners(1,0,0,0);
        glUniform1f(loc("FarPass"), 0);
        check(draw(0)[3] == -1, "sky fallback must still yield to DH");
        glUniform1f(loc("FarMode"), 2);
        check(draw(0)[3] == .75f, "primed pack can close a DH water gap");
        glVertexAttrib4f(color, .7f,.32f,.23f,1);
        check(draw(0)[3] == 1, "primed pack can close a DH land gap");
        owners(1,1,0,0);
        check(draw(0)[3] == -1, "priming preserves compiled vanilla ownership");
        owners(0,0,1,0);
        check(draw(0)[3] == -1, "priming preserves observed columns");
        owners(0,0,0,0);
        glUniform1f(loc("FarMode"), 0);
        glUniform1f(loc("FarPass"), 1);
        glVertexAttrib4f(color, .7f,.32f,.23f,1);
        glVertexAttribI4i(uv2, 240,-1,0,1);
        owners(0,0,1,0);
        check(draw(1)[3] == 1 && draw(0)[3] == -1, "observed replaces terrain");
        owners(0,0,0,0);
    }

    private static int pack(int lo, int hi) { return lo & 65535 | hi << 16; }
    private static void face(int a, int b, int kind) {
        glBindBuffer(GL_ARRAY_BUFFER, instance);
        glBufferData(GL_ARRAY_BUFFER, new int[]{a,b,pack(64*4,74*4),kind<<24 | 0xffa543}, GL_STREAM_DRAW);
    }

    private static void packed() {
        // Horizontal top in the coarse 4 m layout (axis=3, the second packed-attribute branch).
        glUniform3f(loc("FarOrigin"), 0,-100,992);
        glUniformMatrix4fv(loc("ModelViewMat"), false,
            new float[]{1,0,0,0, 0,0,1,0, 0,-1,0,0, 0,-992,-100,1});
        glBindBuffer(GL_ARRAY_BUFFER, instance);
        glBufferData(GL_ARRAY_BUFFER, new int[]{4<<7 | 4<<21 | 3<<28, pack(70,70), 0xf0aa4411, 768|240}, GL_STREAM_DRAW);
        owners(0,0,0,1);
        glUniform1f(loc("FarObjectLod"), 1);
        check(draw(1)[3] == 1, "packed coarse surface");
        check(draw(2)[3] == -1, "unobserved preview bit leaked");
        glUniform1i(loc("FarPreviewMask"), 1<<2); // world cell (0,62)
        check(draw(2)[3] == 1, "preview owner");
        owners(0,0,1,1);
        check(draw(1)[3] == -1, "packed coarse vs fine owner");
        owners(0,0,0,2);
        check(draw(1)[3] == -1, "packed coarse vs roof owner");
        owners(0,0,0,0);
        check(draw(1)[3] == -1, "missing coarse owner");
        glUniform1f(loc("FarObjectLod"), 0);
        glUniform3f(loc("FarOrigin"), 8,-100,1000);
        glUniformMatrix4fv(loc("ModelViewMat"), false,
            new float[]{1,0,0,0, 0,0,1,0, 0,-1,0,0, 8,-1000,-100,1});
    }

    private static void additive(float[] lamp) {
        glEnable(GL_DEPTH_TEST);
        glEnable(GL_BLEND);
        glBlendFuncSeparate(GL_ONE, GL_ONE, GL_ZERO, GL_ONE);
        glClearColor(.1f,.1f,.1f,.75f);
        glClearDepth(.8);
        glClear(GL_DEPTH_BUFFER_BIT);
        glDepthMask(false);
        float[] p = draw(4);
        check(Math.abs(p[0] - .1f - lamp[0]) < .0001f && p[3] == .75f, "lamp add preserved alpha");
        float[] depth = new float[1];
        glReadPixels(SIZE/2, SIZE/2, 1, 1, GL_DEPTH_COMPONENT, GL_FLOAT, depth);
        check(Math.abs(depth[0] - .8f) < .0001f, "lamp overwrote depth");
        glDepthMask(true);
        glClearDepth(.1);
        glClear(GL_DEPTH_BUFFER_BIT);
        glDepthMask(false);
        check(Math.abs(draw(4)[0] - .1f) < .0001f, "lamp through foreground");
        glDepthMask(true);
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_BLEND);
        glClearColor(-1,-1,-1,-1);
    }

    private static void proxies() {
        glDisableVertexAttribArray(glGetAttribLocation(program, "Position"));
        glEnableVertexAttribArray(uv2);
        packed();
        glUniform3f(loc("FarWaterLight"), .65f,.65f,.65f);
        face(pack(-7,0),pack(7,0),6);
        glUniform3f(loc("FarOrigin"),8,-100,400);
        check(draw(3)[3] < 0, "classic road near exclusion");
        glUniform4f(loc("FarPolish"),1,63,0,1);
        check(draw(3)[3] == 1,"unowned road before old 760m cutoff");
        glUniform4f(loc("FarPolish"),0,0,0,0);
        glUniform3f(loc("FarOrigin"),8,-100,1000);
        for (int mode : new int[]{3,4,5}) {
            if (mode == 5) {
                glUniform4f(loc("FarSurface"),1,0,0,1);
                glUniform4f(loc("FarPolish"),1,63,1,1);
                for (int style=0; style<4; style++) {
                    face(pack(-7,-7),pack(7,7),style);
                    check(draw(mode)[3] == 1, "closed canopy " + style);
                }
            } else if (mode == 3) {
                face(pack(-7,0),pack(7,0),6);
                check(draw(mode)[3] == 1, "road");
                face(pack(-7,-7),pack(7,7),0);
            } else {
                face(0,0,0);
                glUniform4f(loc("FarPlan"), 0,2f/SIZE,2f/SIZE,0);
                check(draw(mode)[3] == -1, "lamp in daylight");
            }
            glUniform4f(loc("FarPlan"), 1,2f/SIZE,2f/SIZE,0);
            float[] p = draw(mode);
            check(p[3] == (mode == 4 ? 0 : 1) && p[0] > p[1] && p[1] > p[2], "plan " + mode);
            System.out.printf("mode=%d rgba=%s%n", mode, Arrays.toString(p));
            if (mode == 4) additive(p);
            glUniform4f(loc("FarPlan"), 1,2f/SIZE,2f/SIZE,1);
            if (mode == 4) check(luma(draw(mode)) < luma(p), "rain lamp");
            for (int i = 0; i < 4; i++) {
                owners(i==0?1:0, i==1?1:0, i==2?1:0, i==3?1:0);
                check(draw(mode)[3] == -1, "proxy " + mode + " ignored owner " + i);
            }
            owners(0,0,0,0);
            glUniform3f(loc("FarNearOrigin"), 0,992,1);
            glUniform4i(loc("FarNear0"), 1,0,0,0);
            check(draw(mode)[3] == -1, "near bitmap");
            glUniform3f(loc("FarNearOrigin"), 0,0,0);
            glUniform3f(loc("FarOrigin"), 8,-100,100);
            check(draw(mode)[3] == -1, "inside near range");
            glUniform3f(loc("FarOrigin"), 8,-100,8000);
            check(draw(mode)[3] == -1, "outside simple range");
            if (mode == 4) {
                face(0,0,1);
                check(draw(mode)[3] == 0, "long range light");
                glUniform3f(loc("FarOrigin"), 8,-100,15000);
                check(draw(mode)[3] == -1, "long range lamp beyond end");
            }
            glUniform3f(loc("FarOrigin"), 8,-100,1000);
        }
    }
}
