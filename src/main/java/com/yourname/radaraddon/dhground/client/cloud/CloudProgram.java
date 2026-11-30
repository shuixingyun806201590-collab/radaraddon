package com.yourname.radaraddon.dhground.client.cloud;

import java.io.IOException;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import static org.lwjgl.opengl.GL33C.*;

final class CloudProgram implements AutoCloseable {
    final int id;
    private final Map<String, Integer> locations = new HashMap<>();
    private final FloatBuffer matrixBuffer = BufferUtils.createFloatBuffer(16);

    CloudProgram(String fragment) throws IOException {
        int vertex = compile("cumulus.vert", GL_VERTEX_SHADER);
        int pixel = 0, program = 0;
        try {
            pixel = compile(fragment, GL_FRAGMENT_SHADER);
            program = glCreateProgram();
            glAttachShader(program, vertex); glAttachShader(program, pixel); glLinkProgram(program);
            if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE)
                throw new IOException("Cloud link: " + glGetProgramInfoLog(program));
            id = program;
        } catch (IOException | RuntimeException e) {
            if (program != 0) glDeleteProgram(program);
            throw e;
        } finally {
            glDeleteShader(vertex);
            if (pixel != 0) glDeleteShader(pixel);
        }
    }
    private static int compile(String file, int type) throws IOException {
        String text;
        var resource = new ResourceLocation("radaraddon", "shaders/cloud/" + file);
        try (var stream = Minecraft.getInstance().getResourceManager().open(resource)) {
            text = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        int shader = glCreateShader(type);
        glShaderSource(shader, text); glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) {
            String error = glGetShaderInfoLog(shader);
            glDeleteShader(shader);
            throw new IOException(file + ": " + error);
        }
        return shader;
    }
    private int location(String name) {
        Integer existing = locations.get(name);
        if (existing != null) return existing;
        int found = glGetUniformLocation(id, name);
        locations.put(name, found);
        return found;
    }
    void use() { glUseProgram(id); }
    void integer(String name, int value) { glUniform1i(location(name), value); }
    void scalar(String name, float value) { glUniform1f(location(name), value); }
    void pair(String name, float x, float y) { glUniform2f(location(name), x, y); }
    void vector(String name, float x, float y, float z) { glUniform3f(location(name), x, y, z); }
    void matrix(String name, Matrix4f matrix) {
        glUniformMatrix4fv(location(name), false, matrix.get(matrixBuffer));
    }
    @Override public void close() { glDeleteProgram(id); }
}
