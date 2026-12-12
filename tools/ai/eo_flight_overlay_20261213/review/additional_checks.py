"""Independent targeted regressions for review findings.

Compile complete production EO/flight classes with the existing external-environment
fixture. Additional assertions exercise input across close/reopen and footer geometry.
The GUI fixture records the production calls; it does not rewrite production code.
"""
from pathlib import Path
import importlib.util
import os
import subprocess
import tempfile
import hashlib
import json
import argparse

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("behavior_fixture", HERE.parent / "behavior_check.py")
base = importlib.util.module_from_spec(spec)
spec.loader.exec_module(base)

stub_path = base.P + "client/eo/EoTgpHud.java"
base.S[stub_path] = base.S[stub_path].replace(
    "public static void text(Object...o){}public static void centered(Object...o){}",
    """public static final java.util.List<Object[]> draws=new java.util.ArrayList<>();
    public static void text(Object...o){
        var font=(net.minecraft.client.gui.Font)o[1];String text=(String)o[2];
        draws.add(new Object[]{text,((Number)o[3]).intValue(),((Number)o[4]).intValue(),font.width(text),font.lineHeight});
    }
    public static void centered(Object...o){
        var font=(net.minecraft.client.gui.Font)o[1];String text=(String)o[2];
        draws.add(new Object[]{text,((Number)o[3]).intValue()-font.width(text)/2,((Number)o[4]).intValue(),font.width(text),font.lineHeight});
    }""")

DRIVER = r'''public class IndependentOverlayChecks {
    public static void main(String[] args)throws Exception {
        // A press is latched in the input event. Closing before the next rack tick
        // must prevent that press from being replayed into a new EO session.
        Env.init();Env.tapT();Env.ack(-1,"SEARCHING",new Vec3(100,500,800));
        Env.press(EoKeys.TRACK);Env.release(EoKeys.TRACK);
        RackSeekerTile.stopFlightFollow();
        Env.tapT();Env.ack(-1,"SEARCHING",new Vec3(100,500,800));Env.rackTick();
        Env.ok(Env.count(EoAction.TRACK)==0,"closed-session F latch must not auto-lock the newly reopened central view");

        Env.init();Env.tapT();Env.ack(-1,"SEARCHING",new Vec3(100,500,800));
        Env.press(EoKeys.UNTRACK);Env.release(EoKeys.UNTRACK);
        RackSeekerTile.stopFlightFollow();
        Env.tapT();Env.ack(-1,"TRACKING",new Vec3(100,500,800));Env.rackTick();
        Env.ok(Env.count(EoAction.UNTRACK)==0,"closed-session G latch must not unlock the newly reopened central view");

        // Record both footer calls from production and compare their occupied rectangles.
        Env.init();Env.tapT();
        EoTgpHud.draws.clear();GuiGraphics g=new GuiGraphics();
        RackSeekerTile.onRenderGui(new RenderGuiEvent.Post(g));
        int bottom=g.scissors.get(0)[3];
        var footer=new java.util.ArrayList<Object[]>();
        for(Object[] draw:EoTgpHud.draws) if((int)draw[2]>=bottom)footer.add(draw);
        boolean overlap=false;
        for(int i=0;i<footer.size();i++)for(int j=i+1;j<footer.size();j++){
            var a=footer.get(i);var b=footer.get(j);
            int ax=(int)a[1],ay=(int)a[2],aw=(int)a[3],ah=(int)a[4];
            int bx=(int)b[1],by=(int)b[2],bw=(int)b[3],bh=(int)b[4];
            if(ax<bx+bw&&bx<ax+aw&&ay<by+bh&&by<ay+ah){
                overlap=true;
                System.out.println("OVERLAPPING FOOTERS: "+java.util.Arrays.toString(a)+" / "+java.util.Arrays.toString(b));
            }
        }
        Env.ok(!overlap,"central video footers must not overlap");

        // A real server refusal can have no reply at all. Allow the documented
        // five-second connection window to expire using the monotonic clock.
        Env.init();Env.tapT();
        Thread.sleep(5200);
        Env.rackTick();
        Env.ok(!RackSeekerTile.flightFollowing()&&!RackSeekerTile.controlling()&&EoClientSession.sessionId()==null,
                "silent server refusal must close the pending central session after five seconds");
        long begins=Env.count(EoAction.BEGIN);
        for(int i=0;i<20;i++)Env.rackTick();
        Env.ok(Env.count(EoAction.BEGIN)==begins,"timeout must not automatically reopen the rejected session");
        Env.finish();
    }
}'''


def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("--tile-source", type=Path)
    parser.add_argument("--output-prefix", default="additional")
    args=parser.parse_args()
    javac = os.environ["RADAR_JAVAC"]
    java = str(Path(javac).with_name("java"))
    paths = base.ACTUAL + [base.P + "client/eo/RackFlightFollowState.java"]
    actual={p:(args.tile_source if args.tile_source and p==base.P+"client/eo/RackSeekerTile.java" else base.JAVA/p) for p in paths}
    hashes = {str(Path("src/main/java") / p): hashlib.sha256(actual[p].read_bytes()).hexdigest() for p in paths}
    with tempfile.TemporaryDirectory(prefix="eo-independent-review-") as directory:
        work = Path(directory)
        sources = []
        for path, body in base.S.items():
            target = work / path
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(body, encoding="utf-8")
            sources.append(str(target))
        sources.extend(str(actual[path]) for path in paths)
        (work / "Env.java").write_text(base.SUPPORT, encoding="utf-8")
        sources.append(str(work / "Env.java"))
        (work / "IndependentOverlayChecks.java").write_text(base.SUPPORT.split("class Env {")[0] + DRIVER, encoding="utf-8")
        sources.append(str(work / "IndependentOverlayChecks.java"))
        compiled = subprocess.run([javac, "--release", "17", "-encoding", "UTF-8", "-d", str(work / "out"), *sources], capture_output=True, text=True)
        if compiled.returncode:
            print(compiled.stdout + compiled.stderr)
            raise SystemExit(compiled.returncode)
        result = subprocess.run([java, "-cp", str(work / "out"), "IndependentOverlayChecks"], capture_output=True, text=True)
        print(result.stdout + result.stderr, end="")
        (HERE / (args.output_prefix+"-checks.log")).write_text(result.stdout + result.stderr, encoding="utf-8")
        (HERE / (args.output_prefix+"-source-hashes.json")).write_text(json.dumps(hashes, indent=2) + "\n", encoding="utf-8")
        raise SystemExit(result.returncode)


if __name__ == "__main__":
    main()
