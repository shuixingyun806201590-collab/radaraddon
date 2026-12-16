// Java 17. Compile with LightProbe.java, WeatherNoise.java, LWJGL + OpenGL + GLFW.
// Run from the project root, with matching native libraries. No game or terrain loading.
import com.yourname.radaraddon.weather.WeatherNoise;
import java.io.IOException;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33C.*;

public final class TerrainProbe {
    private static final int WIDTH = 1280;
    private static int program;
    private static final String TEST = """
        uniform float Base, Humidity;
        out vec4 answer;
        void main() {
            vec3 p = vec3(gl_FragCoord.x, Base, 0.0);
            vec4 w = vec4(.48,Humidity,0.0,.51);
            answer = vec4(terrainWeather(p+vec3(0,12,0),w,true),
                          terrainWeather(p+vec3(0,50,0),w,true),
                          terrainWeather(p+vec3(0,170,0),w,true),
                          terrainWeather(p+vec3(0,50,0),w,false));
        }
        """;

    private static int at(String name) { return glGetUniformLocation(program, name); }

    private static float[] draw(float height, float water, float lift, float dawn, float humidity, float enabled) {
        float[] sites = new float[128*4];
        for (int i = 0; i < sites.length; i+=4) {
            sites[i] = height; sites[i+1] = water; sites[i+2] = lift; sites[i+3] = 1;
        }
        glUniform4fv(at("TerrainGrid[0]"), sites);
        glUniform2f(at("TerrainCycle"), enabled, dawn);
        glUniform1f(at("Base"), height);
        glUniform1f(at("Humidity"), humidity);
        glDrawArrays(GL_TRIANGLES,0,3);
        float[] row = new float[WIDTH*4], mean = new float[4];
        glReadPixels(0,0,WIDTH,1,GL_RGBA,GL_FLOAT,row);
        LightProbe.check(glGetError()==GL_NO_ERROR,"GL error");
        for (int i = 0; i < row.length; ++i) {
            float v = row[i];
            LightProbe.check(Float.isFinite(v) && v >= 0 && v <= 1,"density");
            if (i >= 1152*4 || enabled == 0 || humidity <= .22f) LightProbe.check(v == 0, "boundary");
            if (i < 740*4) mean[i%4] += v / 740;
        }
        return mean;
    }

    private static void run() throws IOException {
        program = LightProbe.program("#version 330 core\n"+LightProbe.source("depth.glsl")
                +LightProbe.source("volume.glsl")+TEST,false);
        glUseProgram(program);
        glBindVertexArray(glGenVertexArrays());
        glBindFramebuffer(GL_FRAMEBUFFER,glGenFramebuffers());
        int target = glGenTextures();
        glBindTexture(GL_TEXTURE_2D,target);
        glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA32F,WIDTH,1,0,GL_RGBA,GL_FLOAT,0L);
        glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,target,0);
        LightProbe.check(glCheckFramebufferStatus(GL_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE,"target");
        glViewport(0,0,WIDTH,1);
        glActiveTexture(GL_TEXTURE4);
        glBindTexture(GL_TEXTURE_3D,glGenTextures());
        glTexParameteri(GL_TEXTURE_3D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
        glTexParameteri(GL_TEXTURE_3D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
        var noise = BufferUtils.createFloatBuffer(WeatherNoise.BYTE_COUNT);
        WeatherNoise.upload(noise);
        glTexImage3D(GL_TEXTURE_3D,0,GL_RGBA16F,32,32,32,0,GL_RGBA,GL_FLOAT,noise.flip());
        glUniform1i(at("Noise"),4);
        glUniform1f(at("SeaLevel"),63);
        glUniform3f(at("Sun"),0,1,0);
        glUniform4f(at("TerrainShift"),3.5f,3.5f,3.5f,3.5f);
        draw(63,1,0,1,.82f,0);
        draw(63,1,0,1,.12f,1);
        var sea = draw(63,1,0,1,.82f,1);
        var dry = draw(63,0,0,1,.82f,1);
        var morning = draw(79,0,-.8f,1,.82f,1);
        var noon = draw(79,0,-.8f,0,.82f,1);
        var up = draw(240,0,.88f,0,.82f,1);
        var down = draw(240,0,-.88f,0,.82f,1);
        var coast = draw(80,.5f,0,0,.82f,1);
        LightProbe.check(sea[0]>.03f && dry[0]==0,"marine fog");
        LightProbe.check(morning[0]>noon[0]+.015f,"inversion");
        LightProbe.check(up[1]>down[1] && up[3]>down[3],"ridge lift");
        LightProbe.check(coast[2]>.005f && sea[2]==0,"coast plume");
        System.out.printf(java.util.Locale.ROOT, "%s PASS terrain, sea %.4f valley morning/noon %.4f/%.4f ridge/lee %.4f/%.4f coast %.4f%n",
                glGetString(GL_RENDERER),sea[0],morning[0],noon[0],up[1],down[1],coast[2]);
    }

    public static void main(String... args) throws IOException {
        LightProbe.check(glfwInit(),"GLFW");
        glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,3);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,3);
        glfwWindowHint(GLFW_OPENGL_PROFILE,GLFW_OPENGL_CORE_PROFILE);
        long window = glfwCreateWindow(8,8,"Terrain",0,0);
        LightProbe.check(window!=0,"OpenGL 3.3");
        try {
            glfwMakeContextCurrent(window);
            GL.createCapabilities();
            run();
        } finally {
            glfwDestroyWindow(window);
            glfwTerminate();
        }
    }
}
