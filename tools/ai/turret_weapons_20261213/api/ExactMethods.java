import com.sun.source.tree.*;
import com.sun.source.util.*;
import javax.tools.*;
import java.nio.file.*;
import java.util.*;

/** Reads exact raw method spans with the JDK parser; it never rewrites method bodies. */
public final class ExactMethods {
    public static void main(String[] args)throws Exception {
        Path source=Path.of(args[0]),out=Path.of(args[1]);Files.createDirectories(out);
        Set<String> names=new LinkedHashSet<>(Arrays.asList(args).subList(2,args.length));
        String raw=Files.readString(source);
        JavaCompiler compiler=ToolProvider.getSystemJavaCompiler();
        try(StandardJavaFileManager fm=compiler.getStandardFileManager(null,null,null)) {
            var task=(JavacTask)compiler.getTask(null,fm,null,List.of("-proc:none"),null,fm.getJavaFileObjects(source));
            SourcePositions positions=Trees.instance(task).getSourcePositions();
            for(var unit:task.parse())for(Tree declaration:unit.getTypeDecls())if(declaration instanceof ClassTree type)
                for(Tree member:type.getMembers())if(member instanceof MethodTree method&&names.contains(method.getName().toString())) {
                    String name=method.getName().toString();Path p=out.resolve(name+".java.txt");
                    if(Files.exists(p))throw new IllegalArgumentException("Ambiguous method "+name);
                    int a=(int)positions.getStartPosition(unit,method),b=(int)positions.getEndPosition(unit,method);
                    Files.writeString(p,raw.substring(a,b));names.remove(name);
                }
        }
        if(!names.isEmpty())throw new IllegalArgumentException("Missing methods "+names);
    }
}
