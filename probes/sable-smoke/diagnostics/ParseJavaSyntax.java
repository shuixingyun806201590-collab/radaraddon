import com.sun.source.util.JavacTask;
import javax.tools.*;
import java.util.*;
/** Syntax-only check using the real JDK parser; never a substitute for compilation. */
public class ParseJavaSyntax {
    public static void main(String[] args) throws Exception {
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("No compiler API");
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (var files = compiler.getStandardFileManager(diagnostics, null, null)) {
            var task = (JavacTask) compiler.getTask(null, files, diagnostics,
                List.of("-proc:none"), null, files.getJavaFileObjectsFromStrings(List.of(args)));
            for (var tree : task.parse()) System.out.println("Parsed: " + tree.getSourceFile().getName());
            for (var d : diagnostics.getDiagnostics()) System.out.println(d);
            if (diagnostics.getDiagnostics().stream().anyMatch(d -> d.getKind() == Diagnostic.Kind.ERROR)) System.exit(1);
            System.out.println("JAVA SYNTAX PARSE PASS; no symbol attribution, API compile or game launch performed.");
        }
    }
}
