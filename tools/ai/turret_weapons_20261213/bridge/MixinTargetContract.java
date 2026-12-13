import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewArrayTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.JavacTask;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.tools.ToolProvider;

/** Parse real method declarations and injector selectors, without resolving or replacing engine code. */
public final class MixinTargetContract {
    private static String simple(AnnotationTree annotation) {
        String text = annotation.getAnnotationType().toString();
        return text.substring(text.lastIndexOf('.') + 1);
    }
    private static String side(List<? extends AnnotationTree> annotations) {
        for (AnnotationTree annotation : annotations) {
            if (simple(annotation).equals("OnlyIn")) {
                String value = annotation.getArguments().get(0).toString();
                if (value.endsWith(".CLIENT")) return "CLIENT";
                if (value.endsWith(".DEDICATED_SERVER")) return "DEDICATED_SERVER";
                throw new IllegalArgumentException("Unrecognized actual OnlyIn value: " + value);
            }
        }
        return "COMMON";
    }
    private static void strings(ExpressionTree value, List<String> result) {
        if (value instanceof LiteralTree literal && literal.getValue() instanceof String text) result.add(text);
        else if (value instanceof NewArrayTree array && array.getInitializers() != null)
            for (ExpressionTree item : array.getInitializers()) strings(item, result);
        else throw new IllegalArgumentException("Unrecognized actual injector selector: " + value);
    }
    public static void main(String[] args) throws Exception {
        var compiler = ToolProvider.getSystemJavaCompiler();
        try (var files = compiler.getStandardFileManager(null, null, java.nio.charset.StandardCharsets.UTF_8)) {
            var units = files.getJavaFileObjects(Path.of(args[1]));
            JavacTask task = (JavacTask) compiler.getTask(null, files, null, List.of("-proc:none"), null, units);
            for (var unit : task.parse()) for (Tree declaration : unit.getTypeDecls()) {
                if (!(declaration instanceof ClassTree type)) continue;
                String classSide = side(type.getModifiers().getAnnotations());
                for (Tree member : type.getMembers()) {
                    if (!(member instanceof MethodTree method)) continue;
                    if (args[0].equals("target")) {
                        String methodSide = side(method.getModifiers().getAnnotations());
                        System.out.println("M\t" + method.getName() + "\t" + (classSide.equals("COMMON") ? methodSide : classSide));
                    } else {
                        for (AnnotationTree annotation : method.getModifiers().getAnnotations()) {
                            if (!List.of("Inject", "Redirect", "ModifyArg", "ModifyVariable", "ModifyConstant").contains(simple(annotation))) continue;
                            List<String> selectors = new ArrayList<>();
                            int require = -1;
                            for (ExpressionTree argument : annotation.getArguments()) {
                                if (!(argument instanceof AssignmentTree assigned)) continue;
                                String key = assigned.getVariable().toString();
                                if (key.equals("method")) strings(assigned.getExpression(), selectors);
                                if (key.equals("require")) require = Integer.parseInt(assigned.getExpression().toString());
                            }
                            if (selectors.isEmpty()) throw new IllegalArgumentException("Missing selector on " + method.getName());
                            System.out.println("I\t" + method.getName() + "\t" + require + "\t" + String.join("|", selectors));
                        }
                    }
                }
            }
        }
    }
}
