import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.lwjgl.opengl.GL;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL43C.*;

/**
 * Offline LWJGL 3.3.1 compute test, Java 17. No Minecraft, SR or swapchain.
 * WarpProbe [tools/ai/frame111/warp.comp] [optional synthetic PNG directory]
 * Synchronous readback is for assertions only, not a presentation benchmark.
 */
public final class WarpProbe {
    private static final int WARP = 0, HOLD = 1, TURN = 2, COVERAGE = 3;
    private static final float LIMIT = .125f;
    private static final int[] buffers = new int[8];
    private static int tests;

    private record Result(int[] pixels, int reason, int rejected, int visible) {}

    private static final class Frame {
        final int w, h, n;
        final int[] world, original, hud;
        final float[] depth, motion;

        Frame(int width, int height) {
            w = width; h = height; n = w * h;
            world = new int[n]; original = new int[n]; hud = new int[n];
            depth = new float[n]; motion = new float[2 * n];
            Arrays.fill(depth, .7f);
            // Unique words with changing alpha; an averaged texel must fail.
            for (int i = 0; i < n; i++) original[i] = world[i] = 0x9012abcd + 0x9e3779b9 * i;
        }

        float[] pan(int right, int down) {
            // Column-major clip transform, pixel origin at the upper left.
            return new float[]{1,0,0,0, 0,1,0,0, 0,0,1,0, 2f*right/w,-2f*down/h,0,1};
        }

        int[] shifted(int dx, int dy) {
            int[] expected = original.clone();
            for (int i = 0; i < n; i++) {
                int u = i % w - dx, v = i / w - dy;
                if (hud[i] == 0 && u >= 0 && v >= 0 && u < w && v < h)
                    expected[i] = world[v * w + u];
            }
            return expected;
        }
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void checkGl(String label) {
        int error = glGetError();
        check(error == GL_NO_ERROR, label + " GL error 0x" + Integer.toHexString(error));
    }

    private static void bind(int i, Object words) {
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, buffers[i]);
        if (words instanceof float[] a) glBufferData(GL_SHADER_STORAGE_BUFFER, a, GL_DYNAMIC_DRAW);
        else glBufferData(GL_SHADER_STORAGE_BUFFER, (int[]) words, GL_DYNAMIC_DRAW);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, i, buffers[i]);
    }

    private static Result run(Frame f, float[] clip, float dt, float limit, int force) {
        bind(0, f.world); bind(1, f.original); bind(2, f.hud);
        bind(3, f.depth); bind(4, f.motion);
        // Dirty scratch and decisions must be initialized by pass zero.
        int[] out = new int[f.n], stats = {-1,-1,-1,-1};
        Arrays.fill(out, 0x13579bdf);
        bind(5, new int[3 * f.n]); bind(6, out); bind(7, stats);
        glUniform2i(1, f.w, f.h);
        glUniform1f(2, dt);
        glUniform1f(3, .05f / 1024);
        glUniform1f(4, limit);
        glUniform1i(5, force);
        glUniformMatrix4fv(6, false, clip);
        for (int pass = 0; pass < 6; pass++) {
            glUniform1i(0, pass);
            glDispatchCompute((f.w + 7)/8, (f.h + 7)/8, 1);
            glMemoryBarrier(GL_SHADER_STORAGE_BARRIER_BIT | (pass == 5 ? GL_BUFFER_UPDATE_BARRIER_BIT : 0));
        }
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, buffers[6]);
        glGetBufferSubData(GL_SHADER_STORAGE_BUFFER, 0L, out);
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, buffers[7]);
        glGetBufferSubData(GL_SHADER_STORAGE_BUFFER, 0L, stats);
        checkGl("dispatch " + tests);
        check(stats[3] == 0, "decision SSBO not reset");
        return new Result(out, stats[0], stats[1], stats[2]);
    }

    private static void expect(String label, Result r, int reason, int rejected, int visible, int[] expected) {
        check(r.reason == reason && r.rejected == rejected && r.visible == visible,
                label + " reason/rejected/visible " + r.reason + "/" + r.rejected + "/" + r.visible
                + " expected " + reason + "/" + rejected + "/" + visible);
        int i = Arrays.mismatch(r.pixels, expected);
        if (i >= 0) throw new AssertionError(label + " pixel " + i + " expected 0x"
                + Integer.toHexString(expected[i]) + " got 0x" + Integer.toHexString(r.pixels[i]));
        tests++;
    }

    private static void analytic() {
        Frame f = new Frame(24, 16);
        int n = f.n, w = f.w, h = f.h;
        expect("identity", run(f, f.pan(0, 0), 20, LIMIT, 0), WARP, 0, n, f.original);
        expect("down", run(f, f.pan(0, 1), 20, LIMIT, 0), WARP, w, n, f.shifted(0, 1));
        expect("exact threshold", run(f, f.pan(3, 0), 20, LIMIT, 0), WARP, 3*h, n, f.shifted(3, 0));
        expect("above threshold", run(f, f.pan(3, 0), 20, .124f, 0), COVERAGE, 3*h, n, f.original);
        expect("fast turn", run(f, f.pan(4, 0), 20, LIMIT, 0), TURN, 0, 0, f.original);
        expect("bad projection", run(f, new float[16], 20, LIMIT, 0), TURN, 0, 0, f.original);
        expect("force hold", run(f, f.pan(1, 0), 20, LIMIT, 1), HOLD, 0, 0, f.original);
        expect("stale", run(f, f.pan(1, 0), 81, LIMIT, 0), HOLD, 0, 0, f.original);

        for (int i = 0; i < n; i++) f.motion[2*i] = .05f;
        expect("object + camera", run(f, f.pan(1, 0), 20, LIMIT, 0), WARP, 2*h, n, f.shifted(2, 0));
        expect("object 40ms", run(f, f.pan(0, 0), 40, LIMIT, 0), WARP, 2*h, n, f.shifted(2, 0));
        for (int i = 0; i < n; i++) { f.motion[2*i] = 0; f.motion[2*i+1] = -.05f; }
        expect("up", run(f, f.pan(0, 0), 20, LIMIT, 0), WARP, w, n, f.shifted(0, -1));
        Arrays.fill(f.motion, 0f);

        // Pixel 3 moves onto 4. An exact depth tie must be deterministic.
        f.motion[2*3] = .05f;
        for (float z : new float[]{.69f, .71f, .70f}) {
            f.depth[4] = z;
            int[] expected = f.original.clone();
            if (z >= f.depth[3]) expected[4] = f.world[3];
            expect("occlusion " + z, run(f, f.pan(0, 0), 20, LIMIT, 0), WARP, 1, n, expected);
        }
        f.motion[2*3] = 0;
        for (float invalid : new float[]{Float.NaN, Float.NEGATIVE_INFINITY, 3f}) {
            f.motion[2*5] = invalid;
            int[] expected = f.shifted(1, 0);
            expected[5] = f.original[5]; expected[6] = f.original[6];
            expect("bad velocity " + invalid, run(f, f.pan(1, 0), 20, LIMIT, 0), WARP, h+2, n, expected);
        }
        f.motion[2*5] = 0;

        float[] perspective = f.pan(1, 0);
        perspective[11] = .25f; // w' = 1 + .25 * z_ndc
        for (float z : new float[]{.5f, .62f}) {
            Arrays.fill(f.depth, z);
            int[] expected = f.original.clone();
            boolean[] occupied = new boolean[n];
            int misses = n;
            for (int src = 0; src < n; src++) {
                double q = 1 + .25 * (2*z-1);
                int x = (int)Math.floor(w*.5 + (src%w+.5-w*.5+1)/q);
                int y = (int)Math.floor(h*.5 + (src/w+.5-h*.5)/q);
                int j = y * w + x;
                if (x >= 0 && y >= 0 && x < w && y < h && !occupied[j]) {
                    expected[j] = f.world[src]; occupied[j] = true; misses--;
                }
            }
            check(expected[2] == f.world[z == .5f ? 1 : 0], "perspective fixture");
            expect("perspective " + z, run(f, perspective, 20, LIMIT, 0), WARP, misses, n, expected);
        }
        int[] edge = f.shifted(1, 0);
        for (int i = 0; i < n; i++) {
            f.depth[i] = i%w < w/2 ? .9f : .99f;
            if (i%w == w/2) edge[i] = f.original[i];
        }
        expect("depth step", run(f, f.pan(1, 0), 20, LIMIT, 0), WARP, 2*h, n, edge);
        for (int i = 0; i < n; i++) f.depth[i] = (i&1) == 0 ? .3f : .9f;
        expect("alternating depth", run(f, f.pan(1, 0), 20, LIMIT, 0), COVERAGE, n, n, f.original);
        Arrays.fill(f.hud, 1);
        expect("no visible world", run(f, f.pan(1, 0), 20, LIMIT, 0), COVERAGE, 0, 0, f.original);
    }

    private static void synthetic(Path output) throws IOException {
        // Partial workgroups on both axes. HUD letters overlap newly exposed pixels.
        Frame f = new Frame(257, 145);
        String[] letters = {"10101010110", "10101010101", "11101010101", "10101010101", "10101110110"};
        int dx = 5, dy = 3, visible = 0, misses = 0;
        for (int i = 0; i < f.n; i++) {
            int x = i % f.w, y = i / f.w;
            int roof = f.h/2 - (x/33 % 3)*9;
            int color = y < roof ? 0xff7bc1e9 : y < roof + 22 ? 0xff263844
                    : (x/13 + y/13)%2 == 0 ? 0xff48916e : 0xff315745;
            f.original[i] = f.world[i] = color;
            boolean glyph = x >= 2 && x < 35 && y >= 7 && y < 22
                    && letters[(y-7)/3].charAt((x-2)/3) == '1';
            int ax = Math.abs(x - f.w/2), ay = Math.abs(y - f.h/2);
            if (glyph || (ax == 0 && ay <= 8) || (ay == 0 && ax <= 8)) {
                f.hud[i] = glyph ? 1 : 255;
                f.original[i] = glyph ? 0x81fffadb : 0xffff4545;
            } else {
                visible++;
                if (x < dx || y < dy) misses++;
            }
        }
        Result moved = run(f, f.pan(dx, dy), 20, LIMIT, 0);
        expect("text, reticle and sharp edges", moved, WARP, misses, visible, f.shifted(dx, dy));
        expect("masked coverage hold", run(f, f.pan(dx, dy), 20, .001f, 0),
                COVERAGE, misses, visible, f.original);
        if (output != null) {
            Files.createDirectories(output);
            BufferedImage image = new BufferedImage(f.w, f.h, BufferedImage.TYPE_INT_ARGB);
            image.setRGB(0, 0, f.w, f.h, f.original, 0, f.w);
            check(ImageIO.write(image, "png", output.resolve("synthetic-real.png").toFile()), "PNG writer");
            image.setRGB(0, 0, f.w, f.h, moved.pixels, 0, f.w);
            check(ImageIO.write(image, "png", output.resolve("synthetic-warp.png").toFile()), "PNG writer");
        }
    }

    private static int compile(Path source) throws IOException {
        String code = Files.readString(source);
        int shader = glCreateShader(GL_COMPUTE_SHADER);
        try {
            glShaderSource(shader, code);
            glCompileShader(shader);
            if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE)
                throw new AssertionError(source + " compile failed " + glGetShaderInfoLog(shader));
            int program = glCreateProgram();
            glAttachShader(program, shader);
            glLinkProgram(program);
            if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE) {
                String log = glGetProgramInfoLog(program);
                glDeleteProgram(program);
                throw new AssertionError(source + " link failed " + log);
            }
            return program;
        } finally {
            glDeleteShader(shader);
        }
    }

    public static void main(String[] args) throws IOException {
        Path source = Path.of(args.length > 0 ? args[0] : "tools/ai/frame111/warp.comp");
        check(glfwInit(), "GLFW initialization failed");
        long window = 0;
        try {
            glfwDefaultWindowHints();
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
            glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
            window = glfwCreateWindow(64, 64, "WarpProbe", 0L, 0L);
            check(window != 0L, "Cannot create a hidden OpenGL 4.3 window");
            glfwMakeContextCurrent(window);
            check(GL.createCapabilities().OpenGL43, "Requires OpenGL 4.3");
            System.out.println(glGetString(GL_VERSION) + " / " + glGetString(GL_RENDERER));
            check(glGetInteger(GL_MAX_COMPUTE_SHADER_STORAGE_BLOCKS) >= buffers.length, "Requires 8 compute SSBOs");
            int program = compile(source);
            try {
                glUseProgram(program);
                glGenBuffers(buffers);
                analytic();
                synthetic(args.length > 1 ? Path.of(args[1]) : null);
            } finally {
                glUseProgram(0);
                glDeleteBuffers(buffers);
                glDeleteProgram(program);
            }
            checkGl("cleanup");
            System.out.println("PASS WarpProbe " + tests + " synthetic GPU cases, exact pixel and counter match");
        } finally {
            if (window != 0L) {
                glfwMakeContextCurrent(0L);
                GL.setCapabilities(null);
                glfwDestroyWindow(window);
            }
            glfwTerminate();
        }
    }
}
