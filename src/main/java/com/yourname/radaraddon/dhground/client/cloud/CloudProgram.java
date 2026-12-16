package com.yourname.radaraddon.dhground.client.cloud;

import java.io.IOException;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import static org.lwjgl.opengl.GL33C.*;

final class CloudProgram implements AutoCloseable {
    private static final Pattern INCLUDE = Pattern.compile("\\s*#include\\s+\"([A-Za-z0-9_./-]+)\"\\s*");
    final int id;
    private final Map<String, Integer> locations = new HashMap<>();
    private final FloatBuffer matrixBuffer = BufferUtils.createFloatBuffer(16);

    CloudProgram(String compute, boolean computeStage) throws IOException {
        if (!computeStage) throw new IllegalArgumentException("Expected compute stage");
        int shader = compile(compute, org.lwjgl.opengl.GL43C.GL_COMPUTE_SHADER);
        int program = glCreateProgram();
        try {
            glAttachShader(program, shader); glLinkProgram(program);
            if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE)
                throw new IOException("Cloud compute link: " + glGetProgramInfoLog(program));
            id = program;
        } catch (IOException | RuntimeException failure) {
            glDeleteProgram(program); throw failure;
        } finally { glDeleteShader(shader); }
    }
    CloudProgram(String fragment) throws IOException { this("cumulus.vert",fragment); }
    CloudProgram(String vertexFile,String fragment) throws IOException {
        int vertex = compile(vertexFile, GL_VERTEX_SHADER);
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
        String text = source(file, new HashSet<>());
        int shader = glCreateShader(type);
        glShaderSource(shader, text); glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) {
            String error = glGetShaderInfoLog(shader);
            glDeleteShader(shader);
            throw new IOException(file + ": " + error);
        }
        return shader;
    }
    /** Local resource includes keep the normal and edge-rescue integrators identical. */
    private static String source(String file, Set<String> stack) throws IOException {
        if (file.startsWith("/") || file.contains("..") || stack.size() >= 8 || !stack.add(file))
            throw new IOException("Invalid or recursive cloud shader include: " + file);
        try {
            String text;
            var resource = new ResourceLocation("radaraddon", file.equals("shared/cloud_prefix.glsl") ? "shaders/include/cloud_prefix.glsl" : "shaders/cloud/" + file);
            try (var stream = Minecraft.getInstance().getResourceManager().open(resource)) {
                text = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            }
            StringBuilder expanded = new StringBuilder();
            for (String line : text.split("\\R")) {
                var include = INCLUDE.matcher(line);
                if (include.matches()) expanded.append(source(include.group(1), stack));
                else expanded.append(line).append('\n');
            }
            return expanded.toString();
        } finally { stack.remove(file); }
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
    void intPair(String name, int x, int y) { glUniform2i(location(name), x, y); }
    void pair(String name, float x, float y) { glUniform2f(location(name), x, y); }
    void vector(String name, float x, float y, float z) { glUniform3f(location(name), x, y, z); }
    void quartet(String name,float x,float y,float z,float w) { glUniform4f(location(name),x,y,z,w); }
    void quartets(String name,float[] values) { glUniform4fv(location(name),values); }
    void matrix(String name, Matrix4f matrix) {
        glUniformMatrix4fv(location(name), false, matrix.get(matrixBuffer));
    }
    @Override public void close() { glDeleteProgram(id); }
}

