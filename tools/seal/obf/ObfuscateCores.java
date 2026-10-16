package obftool;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Opt-in release step: renames only the <em>private</em> members of the protected
 * core packages and strips debug attributes, so a decompiled release jar does not
 * read back as source. Runs after {@code reobfJar} and before {@code sealCores}.
 *
 * <p>Deterministic: same input jar -> same renames, same mapping file. Writes the
 * old-&gt;new mapping next to the jar under {@code build/} (never inside the jar) so
 * release stack traces can be decoded. Never touches public/protected/package API,
 * record components, enum constants, {@code serialVersionUID}, or names on the keep
 * list. See {@link ObfKeep} for the full policy and {@code tools/seal/obfuscate-keep.txt}.
 */
public final class ObfuscateCores {

    private static final int ASM_API = Opcodes.ASM9;

    private ObfuscateCores() {
    }

    public static void main(String[] args) throws Exception {
        Path keepFile = null;
        boolean stripLines = false;
        List<Path> jars = new ArrayList<>();
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            switch (a) {
                case "--keep":
                    keepFile = Path.of(args[++i]);
                    break;
                case "--strip-lines":
                    stripLines = true;
                    break;
                default:
                    jars.add(Path.of(a));
                    break;
            }
        }
        if (jars.isEmpty()) {
            throw new IllegalArgumentException("jar path");
        }
        ObfKeep.KeepList keep = ObfKeep.loadKeep(keepFile);
        for (Path jar : jars) {
            if (!Files.isRegularFile(jar)) {
                System.out.println("obfuscate skip missing " + jar);
                continue;
            }
            obfuscate(jar, keep, stripLines);
        }
    }

    private static void obfuscate(Path jar, ObfKeep.KeepList keep, boolean stripLines) throws Exception {
        // Read every entry, preserving order, so non-core entries pass through byte-for-byte.
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            Enumeration<? extends ZipEntry> it = zip.entries();
            while (it.hasMoreElements()) {
                ZipEntry entry = it.nextElement();
                if (entry.isDirectory()) {
                    continue;
                }
                try (InputStream in = zip.getInputStream(entry)) {
                    entries.put(entry.getName(), in.readAllBytes());
                }
            }
        }

        // Pass 1: build the global rename map over core classes (deterministic order).
        Map<String, Map<String, String>> renames = new TreeMap<>();
        for (Map.Entry<String, byte[]> e : new TreeMap<>(entries).entrySet()) {
            if (!isCoreClassEntry(e.getKey())) {
                continue;
            }
            collectRenames(e.getValue(), keep, renames);
        }

        // Pass 2: rewrite core classes (rename refs + strip debug); others untouched.
        int rewritten = 0;
        for (Map.Entry<String, byte[]> e : entries.entrySet()) {
            if (!isCoreClassEntry(e.getKey())) {
                continue;
            }
            e.setValue(rewrite(e.getValue(), renames, stripLines));
            rewritten++;
        }

        writeJar(jar, entries);
        writeMapping(jar, renames);

        int members = 0;
        for (Map<String, String> m : renames.values()) {
            members += m.size();
        }
        System.out.println("obfuscated " + jar + " classes=" + rewritten
                + " renamedClasses=" + renames.size() + " members=" + members
                + " lines=" + (stripLines ? "stripped" : "kept"));
    }

    private static boolean isCoreClassEntry(String name) {
        return name.endsWith(".class") && ObfKeep.isCore(name);
    }

    private static void collectRenames(byte[] classBytes, ObfKeep.KeepList keep,
                                       Map<String, Map<String, String>> out) {
        ClassReader cr = new ClassReader(classBytes);
        final String owner = cr.getClassName();
        final boolean[] record = {false};
        final Set<String> all = new TreeSet<>();      // every member name (collision avoidance)
        final Set<String> renamable = new TreeSet<>();

        cr.accept(new ClassVisitor(ASM_API) {
            @Override
            public void visit(int version, int access, String name, String sig, String sup, String[] itf) {
                record[0] = (access & Opcodes.ACC_RECORD) != 0;
            }

            @Override
            public FieldVisitor visitField(int access, String name, String desc, String sig, Object val) {
                all.add(name);
                if (ObfKeep.renamable(access, name, record[0], owner, keep)) {
                    renamable.add(name);
                }
                return null;
            }

            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String sig,
                                             String[] exceptions) {
                all.add(name);
                if (ObfKeep.renamable(access, name, record[0], owner, keep)) {
                    renamable.add(name);
                }
                return null;
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);

        if (renamable.isEmpty()) {
            return;
        }
        Set<String> taken = new TreeSet<>(all);
        taken.removeAll(renamable);
        Map<String, String> map = ObfKeep.assign(ObfKeep.sortedUnique(renamable), taken);
        if (!map.isEmpty()) {
            out.put(owner, map);
        }
    }

    private static String remap(Map<String, Map<String, String>> renames, String owner, String name) {
        Map<String, String> m = renames.get(owner);
        if (m == null) {
            return name;
        }
        String n = m.get(name);
        return n == null ? name : n;
    }

    private static Handle remapHandle(Map<String, Map<String, String>> renames, Handle h) {
        String n = remap(renames, h.getOwner(), h.getName());
        if (n.equals(h.getName())) {
            return h;
        }
        return new Handle(h.getTag(), h.getOwner(), n, h.getDesc(), h.isInterface());
    }

    private static byte[] rewrite(byte[] classBytes, Map<String, Map<String, String>> renames,
                                  boolean stripLines) {
        ClassReader cr = new ClassReader(classBytes);
        // flags=0: we only rename members (no descriptor/type/control-flow change), so the
        // original frames and max stack/locals stay valid and no class loading is needed.
        ClassWriter cw = new ClassWriter(0);

        ClassVisitor cv = new ClassVisitor(ASM_API, cw) {
            @Override
            public void visitSource(String source, String debug) {
                // Drop SourceFile and SourceDebugExtension on core classes.
                super.visitSource(null, null);
            }

            @Override
            public void visitOuterClass(String owner, String name, String desc) {
                // EnclosingMethod may point at a renamed private enclosing method.
                super.visitOuterClass(owner, name == null ? null : remap(renames, owner, name), desc);
            }

            @Override
            public FieldVisitor visitField(int access, String name, String desc, String sig, Object val) {
                return super.visitField(access, remap(renames, cr.getClassName(), name), desc, sig, val);
            }

            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String sig,
                                             String[] exceptions) {
                MethodVisitor mv = super.visitMethod(access,
                        remap(renames, cr.getClassName(), name), desc, sig, exceptions);
                if (mv == null) {
                    return null;
                }
                return new MethodVisitor(ASM_API, mv) {
                    @Override
                    public void visitFieldInsn(int opcode, String owner, String name, String desc) {
                        super.visitFieldInsn(opcode, owner, remap(renames, owner, name), desc);
                    }

                    @Override
                    public void visitMethodInsn(int opcode, String owner, String name, String desc,
                                                boolean itf) {
                        super.visitMethodInsn(opcode, owner, remap(renames, owner, name), desc, itf);
                    }

                    @Override
                    public void visitInvokeDynamicInsn(String name, String desc, Handle bsm,
                                                       Object... bsmArgs) {
                        Object[] copy = bsmArgs.clone();
                        for (int i = 0; i < copy.length; i++) {
                            if (copy[i] instanceof Handle) {
                                copy[i] = remapHandle(renames, (Handle) copy[i]);
                            }
                        }
                        super.visitInvokeDynamicInsn(name, desc, remapHandle(renames, bsm), copy);
                    }

                    @Override
                    public void visitLdcInsn(Object value) {
                        if (value instanceof Handle) {
                            super.visitLdcInsn(remapHandle(renames, (Handle) value));
                        } else {
                            super.visitLdcInsn(value);
                        }
                    }

                    @Override
                    public void visitLocalVariable(String name, String desc, String sig,
                                                   org.objectweb.asm.Label start,
                                                   org.objectweb.asm.Label end, int index) {
                        // Strip LocalVariableTable / LocalVariableTypeTable.
                    }

                    @Override
                    public void visitParameter(String name, int access) {
                        // Strip MethodParameters names.
                    }

                    @Override
                    public void visitLineNumber(int line, org.objectweb.asm.Label start) {
                        if (!stripLines) {
                            super.visitLineNumber(line, start);
                        }
                    }
                };
            }
        };
        cr.accept(cv, 0);
        return cw.toByteArray();
    }

    // Fixed DOS timestamp so rewriting never introduces build-time entropy.
    private static final long FIXED_TIME = 0x21810000L; // 1996-01-01 00:00:00 local, constant

    private static void writeJar(Path jar, Map<String, byte[]> entries) throws Exception {
        Path tmp = jar.resolveSibling(jar.getFileName().toString() + ".obfuscating");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(tmp))) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                ZipEntry ze = new ZipEntry(entry.getKey());
                ze.setTime(FIXED_TIME);
                out.putNextEntry(ze);
                out.write(entry.getValue());
                out.closeEntry();
            }
        }
        Files.move(tmp, jar, StandardCopyOption.REPLACE_EXISTING);
    }

    private static void writeMapping(Path jar, Map<String, Map<String, String>> renames) throws Exception {
        StringBuilder sb = new StringBuilder();
        sb.append("# obfuscateCores mapping (old -> new). Decodes release stack traces.\n");
        sb.append("# jar: ").append(jar.getFileName()).append('\n');
        for (Map.Entry<String, Map<String, String>> cls : renames.entrySet()) {
            sb.append("class ").append(cls.getKey()).append('\n');
            for (Map.Entry<String, String> m : new TreeMap<>(cls.getValue()).entrySet()) {
                sb.append("    ").append(m.getKey()).append(" -> ").append(m.getValue()).append('\n');
            }
        }
        Path map = jar.resolveSibling(jar.getFileName().toString() + ".obfmap.txt");
        try (OutputStream os = Files.newOutputStream(map)) {
            os.write(sb.toString().getBytes(StandardCharsets.UTF_8));
        }
        System.out.println("mapping " + map);
    }
}
