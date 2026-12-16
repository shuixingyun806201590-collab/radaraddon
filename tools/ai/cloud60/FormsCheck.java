import com.yourname.radaraddon.dhground.client.cloud.CloudShear;
import com.yourname.radaraddon.dhground.client.cloud.FootprintProbe;
import com.yourname.radaraddon.weather.WeatherNoise;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33.*;

/**
 * Run from the repository root with the production weather classes, LWJGL and
 * tools/ai/weather_rain2/footprint/FootprintProbe.java on the classpath.
 * The sole argument is an output directory outside the checkout for the CSVs.
 * No client, game configuration, world or audio system is involved.
 */
public final class FormsCheck {
    private static final Path ROOT = Path.of("src/main/resources/assets/radaraddon");
    private static final Path CLOUD = ROOT.resolve("shaders/cloud");
    private static int program;

    private static final String PROBE = """
        uniform float Base;
        uniform int Mode;
        uniform vec4 Weather;
        out vec4 answer;
        void main() {
            if (Mode == 0) {
                float y = Base + floor(gl_FragCoord.x)*(2800.0/96.0);
                vec3 p = vec3(0,y,0);
                vec2 extra;
                vec4 w = weatherAt(p,extra);
                answer = vec4(stormForm(p,w.z,extra.x,true),w.z,extra.x,1);
                return;
            }
            vec2 xy = floor(gl_FragCoord.xy);
            vec3 q = vec3((xy.x - 48.0) * 161.0, mod(xy.y, 80.0) * 43.0,
                         (floor(xy.y/80.0) - 10.0) * 727.0);
            vec3 p = q;
            p.xz += layerOffset(p.y);
            float d;
            if (Mode == 1) d = nonStormForms(q,Weather,true);
            if (Mode == 2) d = lowDeck(p,Weather,180.0+140.0*Weather.w,
                         1.0 - smoothstep(.28,.63,Weather.w),true);
            if (Mode == 3) d = midDeck(p,Weather,true);
            if (Mode == 4) d = iceDeck(p,Weather,true);
            if (Mode == 5) d = stormForm(q,Weather.z,Weather.w,true);
            answer = vec4(d,skyForms(q,Weather,Weather.w,true),
                         distantSkyForms(q,Weather,Weather.w),1);
        }
        """;

    private static String source() throws Exception {
        var expanded = new StringBuilder("#version 330 core\n");
        for (String line : Files.readAllLines(CLOUD.resolve("volume.glsl"))) {
            if (line.startsWith("#include")) {
                String name = line.split("\"")[1];
                expanded.append(Files.readString(CLOUD.resolve(name))).append('\n');
                if (name.equals("cloud_forms.glsl")) return expanded.append(PROBE).toString();
            } else expanded.append(line).append('\n');
        }
        throw new AssertionError("Production cloud form include missing");
    }

    private static void attach(int type, String text) {
        int stage = glCreateShader(type);
        glShaderSource(stage, text);
        glCompileShader(stage);
        if (glGetShaderi(stage,GL_COMPILE_STATUS) == 0) throw new AssertionError(glGetShaderInfoLog(stage));
        glAttachShader(program,stage);
        glDeleteShader(stage);
    }

    private static int loc(String name) { return glGetUniformLocation(program,name); }
    private static void init() throws Exception {
        program = glCreateProgram();
        attach(GL_VERTEX_SHADER, Files.readString(CLOUD.resolve("cumulus.vert")));
        attach(GL_FRAGMENT_SHADER, source());
        glLinkProgram(program);
        if (glGetProgrami(program,GL_LINK_STATUS) == 0) throw new AssertionError(glGetProgramInfoLog(program));
        glUseProgram(program);
        glBindVertexArray(glGenVertexArrays());
        glBindFramebuffer(GL_FRAMEBUFFER,glGenFramebuffers());
        glBindTexture(GL_TEXTURE_2D,glGenTextures());
        glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA32F,97,1600,0,GL_RGBA,GL_FLOAT,0L);
        glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,
                glGetInteger(GL_TEXTURE_BINDING_2D),0);
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE) throw new AssertionError("FBO");
        for (int index = 4; index <= 5; ++index) {
            glActiveTexture(GL_TEXTURE0+index);
            glBindTexture(GL_TEXTURE_3D,glGenTextures());
            glTexParameteri(GL_TEXTURE_3D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
            glTexParameteri(GL_TEXTURE_3D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
            if (index == 4) {
                FloatBuffer bytes = BufferUtils.createFloatBuffer(WeatherNoise.BYTE_COUNT);
                WeatherNoise.upload(bytes);
                glTexImage3D(GL_TEXTURE_3D,0,GL_RGBA16F,32,32,32,0,GL_RGBA,GL_FLOAT,bytes.flip());
                glUniform1i(loc("Noise"),index);
            } else {
                byte[] bytes = Files.readAllBytes(ROOT.resolve("clouds/shape128.rgba8"));
                glTexImage3D(GL_TEXTURE_3D,0,GL_RGBA8,128,128,128,0,GL_RGBA,GL_UNSIGNED_BYTE,
                        BufferUtils.createByteBuffer(bytes.length).put(bytes).flip());
                glUniform1i(loc("Shape"),index);
            }
        }
    }

    private static void draw(int w,int h,float[] out) {
        glViewport(0,0,w,h);
        glDrawArrays(GL_TRIANGLES,0,3);
        glReadPixels(0,0,w,h,GL_RGBA,GL_FLOAT,out);
        if (glGetError()!=0) throw new AssertionError("OpenGL error");
        for (float value : out) if (!Float.isFinite(value) || value<0 || value>1)
            throw new AssertionError("Invalid value "+value);
    }

    private static void verifyColumns(Path output) throws Exception {
        FootprintProbe.main(new String[]{ROOT.resolve("clouds/shape128.rgba8").toString(),output.toString()});
        String[] keys = {"WeatherPhase","StormWeatherPhase","StormPatchLargePhase",
                "StormPatchSmallPhase","StormBodyPhase","StormDetailPhase"};
        int count=0, visible=0, silent=0, falsePositives=0;
        float[] pixel = new float[97*4];
        double error = 0;
        try (var columns=Files.newBufferedReader(output.resolve("columns.csv"));
             var samples=Files.newBufferedReader(output.resolve("java-density.csv"))) {
            columns.readLine();
            samples.readLine();
            String row;
            while ((row=columns.readLine())!=null) {
                String[] c=row.split(",");
                long t=Long.parseLong(c[1]);
                glUniform4f(loc("LayerDrift"),CloudShear.lowX(t,0),CloudShear.lowZ(t,0),
                        CloudShear.highX(t,0),CloudShear.highZ(t,0));
                for (int i=0;i<keys.length;i++)
                    glUniform2f(loc(keys[i]),Float.parseFloat(c[7+2*i]),Float.parseFloat(c[8+2*i]));
                glUniform1f(loc("WeatherEvolution"),Float.parseFloat(c[19]));
                glUniform1f(loc("Base"),Float.parseFloat(c[4]));
                draw(97,1,pixel);
                boolean found=false;
                for (int i=0;i<97;i++) {
                    String[] a=samples.readLine().split(",");
                    if (!a[0].equals(c[0]) || Integer.parseInt(a[1])!=i) throw new AssertionError("CSV order");
                    double d=pixel[i*4];
                    found |= d>.01;
                    error=Math.max(error,Math.max(Double.parseDouble(a[3])-d,d-Double.parseDouble(a[4])));
                }
                if (found) visible++;
                if (found && c[6].equals("0")) silent++;
                if (!found && c[6].equals("1")) falsePositives++;
                count++;
            }
        }
        System.out.printf(Locale.ROOT,"columns=%d visible=%d conservativeSilent=%d falsePositive=%d worstError=%.8f%n",
                count,visible,silent,falsePositives,error);
        if (count!=144 || visible==0 || visible==count || falsePositives!=0 || error>=.0002)
            throw new AssertionError("Storm footprint and rendering disagree");
    }

    // Continuous cloud regimes, not an enum. These are controlled slices of
    // the weather space to test the shape functions independently of world seed.
    private static void form(String name,int mode,float coverage,float humidity,float storm,float variation) {
        glUniform1i(loc("Mode"),mode);
        glUniform4f(loc("Weather"),coverage,humidity,storm,variation);
        float[] result=new float[96*1600*4];
        draw(96,1600,result);
        int occupied=0,top=0,far=0,shared=0;
        double mass=0;
        for (int i=0;i<result.length;i+=4) {
            int y=((i/4/96)%80)*43;
            if ((y<=120 || y>=3340) && (result[i+1]>0 || result[i+2]>0)) throw new AssertionError(name+" altitude");
            if (result[i]>.002) {
                top=Math.max(top,y);
                occupied++;
                mass+=result[i];
            }
            if (result[i+2]>.002) far++;
            int x=((i/4)%96-48)*161,z=((i/4/96)/80-10)*727;
            if (x*x+y*y+z*z>=8200*8200) {
                if (Math.abs(result[i+1]-result[i+2])>.00001)
                    throw new AssertionError(name+" density jump crossing detail hand-off");
                shared++;
            }
        }
        System.out.printf(Locale.ROOT,"%-22s occupied=%5d maxY=%4d mass=%.2f%n",name,occupied,top,mass);
        if (occupied==0 || far==0 || shared==0) throw new AssertionError(name+" did not form");
    }

    public static void main(String[] args) throws Exception {
        if (!glfwInit()) throw new AssertionError("GLFW");
        glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,3);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,3);
        glfwWindowHint(GLFW_OPENGL_PROFILE,GLFW_OPENGL_CORE_PROFILE);
        long win=glfwCreateWindow(8,8,"Forms",0,0);
        if (win==0) throw new AssertionError("GL context");
        try {
            glfwMakeContextCurrent(win);
            GL.createCapabilities();
            System.out.println(glGetString(GL_RENDERER));
            init();
            verifyColumns(Path.of(args[0]));
            form("fractus",1,.37f,.25f,0,.21f);
            form("humilis",1,.49f,.26f,0,.29f);
            form("mediocris",1,.54f,.32f,0,.56f);
            form("congestus",1,.68f,.26f,0,.95f);
            form("rolls",2,.20f,.80f,0,.22f);
            form("stratocumulus",2,.40f,.70f,0,.26f);
            form("stratus",2,.56f,.88f,0,.26f);
            form("nimbostratus",2,.89f,.91f,0,.23f);
            form("altostratus",3,.82f,.87f,0,.56f);
            form("altocumulus",3,.46f,.84f,0,.61f);
            form("castellanus",3,.47f,.77f,0,.95f);
            form("cirrus",4,.24f,.67f,0,.25f);
            form("cirrocumulus",4,.43f,.74f,0,.95f);
            form("cirrostratus",4,.86f,.82f,0,.21f);
            form("calvus",5,.73f,.72f,.54f,.42f);
            form("incus",5,.73f,.72f,.99f,.42f);
        } finally {
            glfwDestroyWindow(win);
            glfwTerminate();
        }
    }
}
