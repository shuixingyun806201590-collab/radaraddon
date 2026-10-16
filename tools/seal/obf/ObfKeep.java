package obftool;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java rules for {@code obfuscateCores}: which classes are in the protected
 * core, whether a member may be renamed, and deterministic name assignment.
 *
 * <p>No ASM imports on purpose — this half carries all the policy so it can be
 * unit-tested with a stock JDK even when ASM is not available.
 */
public final class ObfKeep {

    /** Internal-name prefixes of the core packages (and their sub-packages). */
    public static final String[] CORE_PREFIXES = {
            "com/yourname/radaraddon/radar/",
            "com/yourname/radaraddon/sensor/",
            "com/yourname/radaraddon/flight/",
            "com/yourname/radaraddon/guidance/",
            "com/yourname/radaraddon/aam/",
            "com/yourname/radaraddon/ew/",
    };

    // java.lang.reflect.Modifier values, repeated here so this file needs no imports.
    private static final int ACC_PRIVATE = 0x0002;
    private static final int ACC_SYNTHETIC = 0x1000;

    private ObfKeep() {
    }

    /** True when {@code internalName} (slashes) lives in a protected core package. */
    public static boolean isCore(String internalName) {
        for (String p : CORE_PREFIXES) {
            if (internalName.startsWith(p)) {
                return true;
            }
        }
        return false;
    }

    /** Parsed do-not-rename rules. */
    public static final class KeepList {
        /** Fully internal class names whose members are all kept. */
        public final Set<String> classes = new LinkedHashSet<>();
        /** {@code owner#member} pairs kept (owner in internal form). */
        public final Set<String> members = new LinkedHashSet<>();
        /** Bare member names kept wherever they appear. */
        public final Set<String> names = new LinkedHashSet<>();

        boolean skipsClass(String owner) {
            return classes.contains(owner);
        }

        boolean skipsMember(String owner, String name) {
            return members.contains(owner + "#" + name);
        }

        boolean skipsName(String name) {
            return names.contains(name);
        }
    }

    /**
     * Reads a keep file. Blank lines and {@code #} comments are ignored. Directives:
     * <pre>
     *   class  com.pkg.Type         # keep every member of this class
     *   member com.pkg.Type#field   # keep one named member of this class
     *   name   fieldOrMethodName    # keep this member name everywhere
     * </pre>
     * Dotted class names are accepted and normalised to internal (slash) form.
     */
    public static KeepList loadKeep(Path file) throws IOException {
        KeepList keep = new KeepList();
        if (file == null || !Files.isRegularFile(file)) {
            return keep;
        }
        for (String raw : Files.readAllLines(file)) {
            String line = stripComment(raw).trim();
            if (line.isEmpty()) {
                continue;
            }
            int sp = line.indexOf(' ');
            if (sp < 0) {
                throw new IllegalArgumentException("bad keep line: " + raw);
            }
            String kind = line.substring(0, sp).trim();
            String arg = line.substring(sp + 1).trim();
            switch (kind) {
                case "class":
                    keep.classes.add(intern(arg));
                    break;
                case "member": {
                    int hash = arg.indexOf('#');
                    if (hash < 0) {
                        throw new IllegalArgumentException("member needs Owner#name: " + raw);
                    }
                    keep.members.add(intern(arg.substring(0, hash)) + "#" + arg.substring(hash + 1).trim());
                    break;
                }
                case "name":
                    keep.names.add(arg);
                    break;
                default:
                    throw new IllegalArgumentException("unknown keep directive: " + kind);
            }
        }
        return keep;
    }

    private static String stripComment(String line) {
        int h = line.indexOf('#');
        return h < 0 ? line : line.substring(0, h);
    }

    private static String intern(String name) {
        return name.replace('.', '/');
    }

    /**
     * Decides whether a member may be renamed. Only {@code private} members that are
     * not synthetic, not constructors, not {@code serialVersionUID}, not compiler
     * helpers ({@code lambda$*}, {@code access$*}, {@code $*}), not inside a record,
     * and not covered by the keep list are eligible.
     */
    public static boolean renamable(int access, String name, boolean recordClass,
                                    String ownerInternal, KeepList keep) {
        if ((access & ACC_PRIVATE) == 0) {
            return false;
        }
        if ((access & ACC_SYNTHETIC) != 0) {
            return false;
        }
        if (recordClass) {
            return false;
        }
        if (name.equals("<init>") || name.equals("<clinit>")) {
            return false;
        }
        if (name.equals("serialVersionUID")) {
            return false;
        }
        if (name.startsWith("lambda$") || name.startsWith("access$") || name.startsWith("$")) {
            return false;
        }
        if (keep.skipsClass(ownerInternal) || keep.skipsName(name)
                || keep.skipsMember(ownerInternal, name)) {
            return false;
        }
        return true;
    }

    /** The {@code i}-th obfuscated candidate name: a, b, .. z, aa, ab, .. (deterministic). */
    public static String candidate(int i) {
        StringBuilder sb = new StringBuilder();
        int n = i;
        do {
            sb.insert(0, (char) ('a' + (n % 26)));
            n = n / 26 - 1;
        } while (n >= 0);
        return sb.toString();
    }

    /**
     * Deterministically maps each old member name to a short new name, skipping any
     * name in {@code taken} (kept members of the same class) and any name already
     * assigned. {@code oldNames} must already be in the caller's stable (sorted) order.
     */
    public static Map<String, String> assign(List<String> oldNames, Set<String> taken) {
        Map<String, String> out = new LinkedHashMap<>();
        Set<String> used = new LinkedHashSet<>(taken);
        int i = 0;
        for (String old : oldNames) {
            if (out.containsKey(old)) {
                continue;
            }
            String next;
            do {
                next = candidate(i++);
            } while (used.contains(next));
            used.add(next);
            out.put(old, next);
        }
        return out;
    }

    /** Convenience for tests: sorted unique copy. */
    public static List<String> sortedUnique(Set<String> in) {
        List<String> list = new ArrayList<>(new LinkedHashSet<>(in));
        list.sort(String::compareTo);
        return list;
    }
}
