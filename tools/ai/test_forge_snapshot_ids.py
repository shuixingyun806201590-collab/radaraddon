"""Test Forge 47 registry snapshot insertion against the real fastutil tree."""
import pathlib
import subprocess
import sys
import tempfile

root = pathlib.Path(__file__).resolve().parents[2]
mixin = root / 'src/main/java/com/yourname/radaraddon/mixin/perf/MixinForgeSnapshotIds.java'
s = mixin.read_text(encoding='utf-8')
method = s[s.index('    private Integer radaraddon$putSnapshotId'):s.rindex('}')]
if len(sys.argv) > 1:
    jar = pathlib.Path(sys.argv[1])
else:
    jar = next((pathlib.Path.home() / '.gradle/caches/modules-2/files-2.1/it.unimi.dsi/fastutil/8.5.9').glob('*/fastutil-8.5.9.jar'))
code = """
import it.unimi.dsi.fastutil.objects.*;
import java.util.*;
class IdProbe {
""" + method + """
    static long n;
    static final Comparator<Object> cmp = (a, b) -> {
        ++n;
        return ((String)a).compareTo((String)b);
    };
    void check(int defaultId, List<String> keys) {
        Object2IntMap<Object> ref = new Object2IntRBTreeMap<>(cmp);
        Object2IntMap<Object> fast = new Object2IntRBTreeMap<>(cmp);
        ref.defaultReturnValue(defaultId);
        fast.defaultReturnValue(defaultId);
        long boxed = 0, primitive = 0;
        int i = 0;
        for (String key : keys) {
            Integer id = i % 7 == 0 ? defaultId : i;
            n = 0;
            Integer want = ref.put(key, id);
            boxed += n;
            n = 0;
            Integer got = radaraddon$putSnapshotId(fast, key, id);
            primitive += n;
            if (!Objects.equals(want, got) || ref.size() != fast.size()) throw new AssertionError(i);
            ++i;
        }
        if (!ref.equals(fast) || !Arrays.equals(ref.object2IntEntrySet().toArray(),
                fast.object2IntEntrySet().toArray())) throw new AssertionError("IDs or order");
        if (boxed != 2 * primitive) throw new AssertionError("tree probes " + boxed + "/" + primitive);
        System.out.println(keys.size()+" writes / "+ref.size()+" IDs / comparisons "+boxed+" -> "+primitive);
    }
    public static void main(String[] args) {
        IdProbe probe = new IdProbe();
        List<String> keys = new ArrayList<>();
        for (int i=0; i<32000; ++i) keys.add("addon"+(i%47)+":block_"+i);
        Collections.shuffle(keys, new Random(54));
        probe.check(0,keys);
        keys.addAll(new ArrayList<>(keys.subList(0,9000)));
        probe.check(-1,keys);
        Collections.sort(keys);
        probe.check(Integer.MAX_VALUE,keys);
    }
}
"""
with tempfile.TemporaryDirectory(prefix="forge-snapshot-") as d:
    src = pathlib.Path(d) / "IdProbe.java"
    src.write_text(code,encoding="utf-8")
    subprocess.run(["java", "-Xmx192m", "-cp", str(jar), str(src)], check=True)
