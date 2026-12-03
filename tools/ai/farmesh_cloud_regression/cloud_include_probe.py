#!/usr/bin/env python3
"""Compile the real CloudProgram with API fixtures and execute its include loader.

The fixtures only stand in for resource access / GL declarations. The code under
test is the complete production Java class; this is not a full Forge build.
"""
from pathlib import Path
import json
import shutil
import subprocess
import tempfile


ROOT = Path(__file__).resolve().parents[3]
PACKAGE = "com/yourname/radaraddon/dhground/client/cloud"

SOURCES = {
    "net/minecraft/resources/ResourceLocation.java": """
package net.minecraft.resources;
public final class ResourceLocation {
    public final String path;
    public ResourceLocation(String namespace, String path) { this.path=path; }
}
""",
    "net/minecraft/client/Minecraft.java": """
package net.minecraft.client;
import java.nio.file.*;
import java.io.*;
import net.minecraft.resources.ResourceLocation;
public final class Minecraft {
    public static Minecraft getInstance() { return new Minecraft(); }
    public Resources getResourceManager() { return new Resources(); }
    public static final class Resources {
        public InputStream open(ResourceLocation file) throws IOException {
            return Files.newInputStream(Path.of(System.getProperty("shaderRoot"), file.path));
        }
    }
}
""",
    "org/lwjgl/BufferUtils.java": """
package org.lwjgl;
public final class BufferUtils {
    public static java.nio.FloatBuffer createFloatBuffer(int size) {
        return java.nio.FloatBuffer.allocate(size);
    }
}
""",
    "org/joml/Matrix4f.java": """
package org.joml;
public final class Matrix4f {
    public java.nio.FloatBuffer get(java.nio.FloatBuffer buffer) { return buffer; }
}
""",
    "org/lwjgl/opengl/GL43C.java": "package org.lwjgl.opengl; public class GL43C {public static final int GL_COMPUTE_SHADER=37305;}",
    "org/lwjgl/opengl/GL33C.java": """
package org.lwjgl.opengl;
public final class GL33C {
    public static final int GL_VERTEX_SHADER=1,GL_FRAGMENT_SHADER=2,GL_LINK_STATUS=3,GL_FALSE=0,GL_COMPILE_STATUS=4;
    public static int glCreateProgram(){return 1;}
    public static void glAttachShader(int p,int s){}
    public static void glLinkProgram(int p){}
    public static int glGetProgrami(int p,int q){return 1;}
    public static String glGetProgramInfoLog(int p){return "";}
    public static void glDeleteProgram(int p){}
    public static void glDeleteShader(int p){}
    public static int glCreateShader(int type){return 1;}
    public static void glShaderSource(int s,String t){}
    public static void glCompileShader(int s){}
    public static int glGetShaderi(int s,int q){return 1;}
    public static String glGetShaderInfoLog(int s){return "";}
    public static int glGetUniformLocation(int p,String n){return 1;}
    public static void glUseProgram(int p){}
    public static void glUniform1i(int p,int v){}
    public static void glUniform1f(int p,float v){}
    public static void glUniform2f(int p,float x,float y){}
    public static void glUniform2i(int p,int x,int y){}
    public static void glUniform3f(int p,float x,float y,float z){}
    public static void glUniform4f(int p,float x,float y,float z,float w){}
    public static void glUniformMatrix4fv(int p,boolean t,java.nio.FloatBuffer b){}
}
""",
    PACKAGE + "/CloudIncludeProbe.java": """
package com.yourname.radaraddon.dhground.client.cloud;
import java.lang.reflect.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public final class CloudIncludeProbe {
    static int checks;
    static Method method;
    static String expand(String path) throws Exception {
        return (String) method.invoke(null,path,new HashSet<String>());
    }
    static void check(boolean ok,String label) {
        checks++; if(!ok) throw new AssertionError(label);
    }
    static void rejects(String path) throws Exception {
        try { expand(path); throw new AssertionError("accepted invalid include: "+path); }
        catch(InvocationTargetException e) {
            check(e.getCause() instanceof IOException,"IOException for "+path);
        }
    }
    public static void main(String[] args) throws Exception {
        method=CloudProgram.class.getDeclaredMethod("source",String.class,Set.class);
        method.setAccessible(true);
        for(String file:new String[]{"cumulus.frag","resolve.frag","composite.frag"}) {
            String source=expand(file);
            check(source.startsWith("#version 330 core"),"version remains first: "+file);
            check(!source.contains("#include"),"all includes expanded: "+file);
            check(source.contains("float cloudSceneDistance("),"shared depth included: "+file);
            if(!file.equals("resolve.frag")) check(source.contains("vec4 traceCloud("),"shared volume included: "+file);
        }
        rejects("../outside.glsl");
        rejects("/absolute.glsl");
        rejects("cycle_a.glsl");
        rejects("not_present.glsl");
        System.out.println("{\\\"checks\\\":"+checks+",\\\"passed\\\":"+checks+",\\\"failed\\\":0}");
    }
}
""",
}


def main():
    with tempfile.TemporaryDirectory(prefix="farmesh-cloud-includes-") as work:
        work = Path(work)
        source_root = work / "src"
        for name, content in SOURCES.items():
            path = source_root / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content)
        shutil.copy2(ROOT / "src/main/java" / PACKAGE / "CloudProgram.java", source_root / PACKAGE)
        resource_root = work / "resources"
        cloud_root = resource_root / "shaders/cloud"
        shutil.copytree(ROOT / "src/main/resources/assets/radaraddon/shaders/cloud", cloud_root)
        (resource_root / "shaders/include").mkdir(parents=True)
        shutil.copy2(ROOT / "src/main/resources/assets/radaraddon/shaders/include/cloud_prefix.glsl",resource_root / "shaders/include/cloud_prefix.glsl")
        (cloud_root / "cycle_a.glsl").write_text('#include "cycle_b.glsl"\n')
        (cloud_root / "cycle_b.glsl").write_text('#include "cycle_a.glsl"\n')
        classes = work / "classes"
        files = sorted(str(p) for p in source_root.rglob("*.java"))
        # This runtime retains jdk.compiler but omits ct.sym, so --release 17 is
        # unavailable. Check Java 17 language/class-file targets against fixtures.
        subprocess.run(["java", "-XX:-UsePerfData", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                        "-Xlint:-options", "-d", str(classes), *files], check=True)
        result = subprocess.run(["java", "-XX:-UsePerfData", "-DshaderRoot=" + str(resource_root), "-cp", str(classes),
                                 PACKAGE.replace("/", ".") + ".CloudIncludeProbe"], text=True, capture_output=True, check=True)
        report = json.loads(result.stdout)
        report["scope"] = "actual_CloudProgram_Java17_language_target_on_JDK21_and_include_execution_with_API_fixtures"
        print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
