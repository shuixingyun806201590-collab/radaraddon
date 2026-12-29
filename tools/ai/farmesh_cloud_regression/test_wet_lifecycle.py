"""Run the actual tick guards and release code against a counting GL stub."""
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[3]
BASE = Path("src/main/java/com/yourname/radaraddon/dhground/client")


def source(name, rev):
    path = BASE / (name + ".java")
    if rev:
        return subprocess.check_output(["git", "show", rev + ":" + path.as_posix()],
                                       cwd=ROOT, encoding="utf8")
    return (ROOT / path).read_text("utf8")


def check(rev=None):
    mesh = source("DhGroundMesh", rev).split("static void fallBack() {")[1]
    tick = mesh.split("if (now && !fellBack)")[0].split("config brought up")[1].split("\n", 2)[2]
    assert "DhGroundMeshAfterPack.release();" in tick
    assert "PackAtmosphere.release();" in source("DhGroundMeshAfterPack", rev)
    assert "WetGroundMap.release();" in source("cloud/PackAtmosphere", rev)
    release = source("cloud/WetGroundMap", rev).split("static void release() {")[1].split("\n    }")[0]
    code = """
class Tick {
    static boolean usingAfterPack, usingComposite, shaders;
    static Object world;
    static int texture, deletes;
    static class ClientLevel {}
    static class Minecraft {
        static Minecraft getInstance(){return mc;}
        ClientLevel level = new ClientLevel();
    }
    static Minecraft mc = new Minecraft();
    static class DhGroundConfig {
        static boolean mesh(){return true;}
        static boolean meshWithShaders(){return true;}
    }
    static boolean shaderPack(){return shaders;}
    static boolean groundWorld(ClientLevel level){return true;}
    static class DhGroundComposite {
        static boolean requested(){return true;}
        static void release(){}
    }
    static void glDeleteTextures(int n){if(n<=0) throw new AssertionError(); deletes++;}
    static class DhGroundMeshAfterPack {
        static void release(){""" + release + """
        }
    }
    static void tick(){""" + tick + """
    }
    public static void main(String[] args) {
        for(int i=0;i<3600;i++){if(texture==0) texture=7;tick();}
        System.out.println("steady="+deletes);
        shaders=true;
        for(int i=0;i<600;i++){texture=7;tick();}
        shaders=false;
        tick();tick();
        DhGroundMeshAfterPack.release();
        System.out.println("afterExit="+deletes);
    }
}
"""
    with tempfile.TemporaryDirectory() as directory:
        path = Path(directory) / "Tick.java"
        path.write_text(code, encoding="utf8")
        result = subprocess.check_output(["java", str(path)], text=True).splitlines()
    print(rev or "current", result)
    return result


if __name__ == "__main__":
    if len(sys.argv)>1:
        assert check(sys.argv[1]) == ["steady=3600", "afterExit=3601"]
    assert check() == ["steady=0", "afterExit=1"]
