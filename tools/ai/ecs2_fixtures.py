"""Shared javac fixture kit for the ECS-2 tests.

Compiles REAL repository sources (or the same paths at an older revision for --old) next to explicit
game-boundary stubs. Stubs replace Minecraft/Forge/VS only; nothing here claims a game run.
"""
import os
import shutil
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "src/main/java"
PKG = "com/yourname/radaraddon/"
OLD_REV = "ddd81f49"


def javac():
    env = os.environ.get("RADAR_JAVAC")
    if env:
        return env
    home = os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    if home and (Path(home) / "bin" / ("javac" + suffix)).is_file():
        return str(Path(home) / "bin" / ("javac" + suffix))
    found = shutil.which("javac")
    if not found:
        raise SystemExit("no javac")
    return found


def java():
    return str(Path(javac()).with_name("java.exe" if os.name == "nt" else "java"))


def source(rel, rev=None):
    """Repository source text under com/yourname/radaraddon/, at HEAD worktree or a git revision."""
    if rev is None:
        return (JAVA / PKG / rel).read_text(encoding="utf-8-sig")
    r = subprocess.run(["git", "-C", str(ROOT), "show", f"{rev}:src/main/java/{PKG}{rel}"],
                       capture_output=True, text=True, encoding="utf-8", errors="replace")
    if r.returncode != 0:
        return None
    return r.stdout


class Tree:
    def __init__(self):
        self.files = {}

    def add(self, name, body):
        pkg, _, cls = name.rpartition(".")
        self.files[name.replace(".", "/") + ".java"] = ("package " + pkg + ";\n" if pkg else "") + body
        return self

    def real(self, rel, rev=None):
        text = source(rel, rev)
        if text is None:
            raise FileNotFoundError(rel)
        self.files[PKG + rel] = text
        return self

    def raw(self, path, text):
        self.files[path] = text
        return self


def compile_run(tree, main, timeout=60):
    """Returns (ok, output). Compile errors come back as ok=False with the javac text."""
    with tempfile.TemporaryDirectory(prefix="ecs2-") as d:
        p = Path(d)
        for k, v in tree.files.items():
            dest = p / "src" / k
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_text(v, encoding="utf-8")
        sources = [str(x) for x in (p / "src").rglob("*.java")]
        c = subprocess.run([javac(), "-encoding", "UTF-8", "-nowarn", "-d", str(p / "classes"), *sources],
                           capture_output=True, text=True, encoding="utf-8", errors="replace")
        if c.returncode:
            return False, "COMPILE\n" + c.stdout + c.stderr
        env = dict(os.environ)
        env.pop("JAVA_TOOL_OPTIONS", None)
        r = subprocess.run([java(), "-Djava.awt.headless=true", "-cp", str(p / "classes"), main],
                           capture_output=True, text=True, encoding="utf-8", errors="replace",
                           timeout=timeout, cwd=str(ROOT), env=env)
        return r.returncode == 0, r.stdout + r.stderr


# ---------------------------------------------------------------- common game-boundary stubs
VEC3 = '''public class Vec3 { public final double x,y,z; public static final Vec3 ZERO=new Vec3(0,0,0);
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public Vec3 add(Vec3 b){return new Vec3(x+b.x,y+b.y,z+b.z);} public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}
 public Vec3 subtract(Vec3 b){return new Vec3(x-b.x,y-b.y,z-b.z);} public Vec3 scale(double s){return new Vec3(x*s,y*s,z*s);}
 public double lengthSqr(){return x*x+y*y+z*z;} public double length(){return Math.sqrt(lengthSqr());}
 public Vec3 normalize(){double l=length();return l<1e-4?ZERO:scale(1/l);} public double dot(Vec3 b){return x*b.x+y*b.y+z*b.z;}
 public double distanceToSqr(Vec3 b){return subtract(b).lengthSqr();} public double distanceTo(Vec3 b){return Math.sqrt(distanceToSqr(b));}
 public double horizontalDistance(){return Math.sqrt(x*x+z*z);}
 public static Vec3 atCenterOf(net.minecraft.core.BlockPos p){return new Vec3(p.getX()+.5,p.getY()+.5,p.getZ()+.5);}
 public double x(){return x;} public double y(){return y;} public double z(){return z;}
 public String toString(){return "("+x+","+y+","+z+")";} }'''

BLOCKPOS = '''public record BlockPos(int getX,int getY,int getZ) {
 public static final BlockPos ZERO=new BlockPos(0,0,0); public BlockPos immutable(){return this;}
 public long asLong(){return (((long)getX&0x3FFFFFF)<<38)|(((long)getZ&0x3FFFFFF)<<12)|((long)getY&0xFFF);}
 public static BlockPos of(long v){return new BlockPos((int)(v>>38),(int)(v<<52>>52),(int)(v<<26>>38));}
 public boolean closerThan(BlockPos o,double d){return distSqr(o)<d*d;}
 public double distSqr(BlockPos o){double a=getX-o.getX,b=getY-o.getY,c=getZ-o.getZ;return a*a+b*b+c*c;}
 public BlockPos offset(int a,int b,int c){return new BlockPos(getX+a,getY+b,getZ+c);}
 public BlockPos below(){return offset(0,-1,0);} public BlockPos below(int n){return offset(0,-n,0);}
 public String toShortString(){return getX+", "+getY+", "+getZ;}
 public double distToCenterSqr(double x,double y,double z){double a=getX+.5-x,b=getY+.5-y,c=getZ+.5-z;return a*a+b*b+c*c;} }'''


def base_tree():
    t = Tree()
    t.add("net.minecraft.world.phys.Vec3", VEC3)
    t.add("net.minecraft.core.BlockPos", BLOCKPOS)
    return t
