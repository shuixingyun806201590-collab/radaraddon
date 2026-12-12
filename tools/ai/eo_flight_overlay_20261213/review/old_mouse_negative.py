"""Execute the original I/mouse conflict on immutable baseline production classes.

This complements the short-T old-code negative control. It records the original
manual-seeker mouse ownership; it does not assert that standalone I should change.
The new central T route is what permits flight and the seeker simultaneously.
"""
from pathlib import Path
import importlib.util
import sys

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("behavior_fixture", HERE.parent / "behavior_check.py")
base = importlib.util.module_from_spec(spec)
spec.loader.exec_module(base)
base.SHORT = r'''public class ShortTContract {
 public static void main(String[] args)throws Exception {
  Env.init();RackSeekerTile.toggleControl();
  Env.ok(RackSeekerTile.controlling(),"original I actually gains the rack seeker");
  double before=Env.aim().yaw();EoMouseInput.capture(20,0);
  System.out.println("Baseline I + mouse: aircraft yaw delta="+(Env.aim().yaw()-before)+"; requested flight delta=3.0");
  Env.near(Env.aim().yaw()-before,3,1e-9,"original mouse ownership cannot steer aircraft and manual seeker together");
  Env.finish();
 }
}'''

if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit("usage: old_mouse_negative.py <local immutable baseline ref>")
    baseline_ref = sys.argv[1]
    sys.argv = [str(Path(base.__file__)), "--negative", "--baseline-ref", baseline_ref,
                "--keep", str(HERE / "original_mouse_negative")]
    base.main()
