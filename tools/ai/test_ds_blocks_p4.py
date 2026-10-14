"""P4: the block editor snaps, undoes, rehearses and refuses an oversized packet."""
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
V2 = ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/v2"
SCREEN = ROOT / "src/main/java/com/yourname/radaraddon/client/screen/DsAiWorkbenchScreen.java"
JDK = Path(r"C:\Program Files\BellSoft\LibericaJDK-17\bin")
HARNESS = r"""
import com.yourname.radaraddon.deadlystrike.v2.*;
import com.yourname.radaraddon.deadlystrike.v2.blocks.*;
public class P4Test {
  static int n;
  static void check(boolean v, String m) { n++; if (!v) throw new AssertionError(m); }
  public static void main(String[] args) {
    DsBlockEditor editor = new DsBlockEditor();
    check(!editor.palette("事件").isEmpty() && editor.color("武器") == 0xFF7A7A, "palette keeps a color per category");
    check(editor.sentence(DsBlockCatalog.find("nose_gun")).contains("机炮"), "a block is a Chinese sentence");
    String refused = editor.place(DsBlock.fresh("c1", "has_air_target"));
    check(refused.contains("条件格"), "a condition does not snap onto a line");
    check(editor.place(DsBlock.fresh("h", "on_tick")).isEmpty(), "an event snaps");
    check(editor.hint(editor.program().stacks.get(0).get(0)).contains("可以保存"), "a stack with no action can still be saved");
    check(editor.fieldProblem("wait", "sec", "0") != null && editor.fieldProblem("wait", "sec", "3") == null,
        "a number outside its range is marked");
    check(editor.undo() && editor.program().stacks.isEmpty() && !editor.undo(), "undo returns to empty and stops");
    editor.place(DsBlock.fresh("h", "on_tick"));
    DsBlock gun = DsBlock.fresh("g", "nose_gun");
    DsBlock copied = editor.copy(gun);
    check(copied != null && !copied.id.equals(gun.id), "a copy gets a new id");
    editor.place(DsBlock.fresh("f", "fly_to_target"));
    check(editor.rehearse("none").get(0).contains("批准"), "rehearsal shows the request that was approved");
    check("可用".equals(DsBlockEditor.card(true, "")) && "已关闭".equals(DsBlockEditor.card(false, ""))
        && DsBlockEditor.card(true, "NO_NOSE_GUN").startsWith("缺武器"), "a capability card shows the three states");
    DsUserModule forked = DsBlockEditor.forkBuiltin("radaraddon:gun_attack", "user_gun");
    check(forked != null && forked.revision == 1 && forked.graph.startsWith("B1"), "editing a builtin saves a new module");
    String big = "B1" + "x".repeat(DsBlockCodec.MAX_TEXT);
    check(DsBlockEditor.packet("B1\n") != null && DsBlockEditor.packet(big) == null && DsBlockEditor.packet("no") == null,
        "a packet is B1 text within the codec limit");
    System.out.println("PASS " + n + " p4");
  }
}
"""


def main():
    screen = SCREEN.read_text(encoding="utf-8")
    if "submitBlocks" not in screen or "事件  控制  判断" not in screen:
        raise SystemExit("workbench screen does not show the palette")
    work = Path(tempfile.mkdtemp(prefix="ds-p4-"))
    src = work / "P4Test.java"
    src.write_text(HARNESS, encoding="utf-8")
    files = [src, *V2.glob("*.java"), *(V2 / "blocks").glob("*.java")]
    subprocess.run([str(JDK / "javac.exe"), "-encoding", "UTF-8", "-d", str(work), *map(str, files)], check=True)
    subprocess.run([str(JDK / "java.exe"), "-cp", str(work), "P4Test"], check=True)


if __name__ == "__main__":
    main()
