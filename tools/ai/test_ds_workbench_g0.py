"""Run the production G0 library, file, and host-scope rules."""
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DS = ROOT / "src" / "main" / "java" / "com" / "yourname" / "radaraddon" / "deadlystrike"
JAVA = Path(r"C:\Program Files\BellSoft\LibericaJDK-17\bin")
STUB = r'''
package net.minecraft.core;
public class BlockPos {
  public final int x, y, z;
  public BlockPos(int x, int y, int z) { this.x = x; this.y = y; this.z = z; }
  public BlockPos immutable() { return this; }
  public int getX() { return x; }
  public int getY() { return y; }
  public int getZ() { return z; }
  public boolean equals(Object o) {
    return o instanceof BlockPos p && x == p.x && y == p.y && z == p.z;
  }
  public int hashCode() { return x * 31 * 31 + y * 31 + z; }
}
'''
HARNESS = r'''
import com.yourname.radaraddon.deadlystrike.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
public class DsG0Harness {
  static int n;
  static void check(boolean v, String m) { if (!v) throw new AssertionError(m); n++; }
  static final class Row implements DsNamedRow {
    String name; int source; boolean local;
    Row(String name, int source) { this.name = name; this.source = source; }
    public String dsName() { return name; }
    public int dsSource() { return source; }
    public void dsMarkLocal() { source = 3; local = true; }
  }
  public static void main(String[] args) throws Exception {
    Row world = new Row("same", 0);
    Row local = new Row("same", 0);
    List<Row> merged = DsLibraryMerge.merge(List.of(world), List.of(local), 3);
    check(merged.size() == 2, "same name stays two rows");
    check(merged.get(0).source == 0 && !merged.get(0).local, "server row stays saved");
    check(merged.get(1).source == 3 && merged.get(1).local, "local row is marked local");
    DsLibraryCatalog catalog = new DsLibraryCatalog();
    for (int i = 0; i < DsLibraryCatalog.MAX; i++) check(catalog.put("p" + i, i), "fill " + i);
    check(!catalog.put("overflow", 1), "full library refuses a new name");
    check(catalog.put("p0", 9), "existing name can still be replaced");
    catalog.airDefault = "p1";
    catalog.bomberDefault = "p1";
    catalog.surfaceDefault = "other";
    check(catalog.rename("p1", "renamed"), "rename moves the program");
    check("renamed".equals(catalog.airDefault) && "renamed".equals(catalog.bomberDefault), "air and bomber defaults follow");
    check("other".equals(catalog.surfaceDefault), "unrelated default stays");
    check(catalog.remove("renamed") && catalog.airDefault.isEmpty() && catalog.bomberDefault.isEmpty(), "delete clears defaults");
    check(!DsHostScope.include(false, 7, 7), "missing yard does not scan");
    check(!DsHostScope.sameShip(0, 0) && !DsHostScope.include(true, 7, 8), "other ship is excluded");
    check(DsHostScope.include(true, 7, 7), "same ship inside the yard is included");
    check(!DsGroupPreserve.mayDeleteWhileListing("轰炸机AGM.dsgroup"), "listing does not delete the old group");
    Path dir = Files.createTempDirectory("ds-g0");
    Path dest = dir.resolve("group.dsgroup");
    Files.write(dest, new byte[] {1});
    check(DsFileWrite.write(dest, new byte[] {2, 3}), "safe write replaces the file");
    check(Arrays.equals(Files.readAllBytes(dest), new byte[] {2, 3}), "new bytes are the file");
    check(!Files.exists(dir.resolve("group.dsgroup.tmp")), "temp file is gone");
    check(!DsFileWrite.write(null, new byte[] {1}) && !DsFileWrite.write(dest, null), "bad write is not success");
    String kept = "[{\"namespace\":\"other\",\"name\":\"same\",\"vehicleType\":\"keep\",\"extra\":\"yes\"}]";
    String next = DsTaovPoolJson.upsert(kept, "radaraddon", "same", "taov_core:ship");
    check(next.contains("\"namespace\":\"other\"") && next.contains("\"vehicleType\":\"keep\"") && next.contains("\"extra\":\"yes\""), "other namespace stays");
    check(next.contains("\"namespace\":\"radaraddon\"") && next.contains("\"vehicleType\":\"taov_core:ship\""), "new identity is added");
    String updated = DsTaovPoolJson.upsert(next, "radaraddon", "same", "taov_core:default");
    check(updated.contains("\"vehicleType\":\"taov_core:default\"") && updated.contains("\"vehicleType\":\"keep\""), "re-register updates only its type");
    check(DsTaovPoolJson.upsert("{\"nested\":true}", "radaraddon", "x", "taov_core:ship") == null, "malformed text is not rewritten");
    check(DsTaovPoolJson.upsert("[{\"name\":{\"bad\":1}}]", "radaraddon", "x", "taov_core:ship") == null, "nested value is not flattened");
    BlockPos pos = new BlockPos(1, 2, 3);
    UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
    check(DsHostGeneration.current("minecraft:overworld", 7, pos) == 0, "generation starts at zero");
    DsEditGrant.remember(id, pos, 7, "minecraft:overworld", 0);
    check(DsEditGrant.matches(id, pos, 7, "minecraft:overworld", 0), "grant matches dim ship and generation");
    check(!DsEditGrant.matches(id, pos, 8, "minecraft:overworld", 0), "wrong ship is refused");
    check(!DsEditGrant.matches(id, pos, 7, "minecraft:the_nether", 0), "wrong dimension is refused");
    check(DsHostGeneration.bump("minecraft:overworld", 7, pos) == 1, "apply bumps the host");
    check(!DsEditGrant.matches(id, pos, 7, "minecraft:overworld", 1), "stale generation is refused");
    System.out.println("PASS " + n + " ds workbench g0");
  }
}
'''


def main():
    work = Path(tempfile.mkdtemp(prefix="ds-g0-"))
    (work / "stub").mkdir()
    stub = work / "BlockPos.java"
    stub.write_text(STUB, encoding="utf-8")
    harness = work / "DsG0Harness.java"
    harness.write_text(HARNESS, encoding="utf-8")
    files = [
        DS / "DsNamedRow.java",
        DS / "DsLibraryMerge.java",
        DS / "DsLibraryCatalog.java",
        DS / "DsHostScope.java",
        DS / "DsGroupPreserve.java",
        DS / "DsFileWrite.java",
        DS / "DsTaovPoolJson.java",
        DS / "DsHostGeneration.java",
        DS / "DsEditGrant.java",
    ]
    subprocess.run(
        [str(JAVA / "javac.exe"), "-encoding", "UTF-8", "-d", str(work), str(stub), str(harness), *map(str, files)],
        check=True,
    )
    subprocess.run([str(JAVA / "java.exe"), "-cp", str(work), "DsG0Harness"], check=True)


if __name__ == "__main__":
    main()
