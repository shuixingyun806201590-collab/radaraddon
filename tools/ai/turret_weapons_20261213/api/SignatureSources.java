import com.sun.source.tree.*;
import com.sun.source.util.*;
import javax.tools.*;
import javax.lang.model.element.Modifier;
import java.nio.file.*;
import java.util.*;

/** Compile-only sibling declarations, copied from parsed real sources. Never a game implementation. */
public final class SignatureSources {
    private static String simple;
    private static Set<String> wanted;
    private static String sourceText;
    private static CompilationUnitTree sourceUnit;
    private static SourcePositions sourcePositions;
    private static String flags(ModifiersTree m) {
        StringBuilder s=new StringBuilder();
        for(Modifier f:m.getFlags()) s.append(f).append(' ');
        return s.toString();
    }
    private static String zero(Tree type) {
        return switch(type.toString()) {case "boolean"->"false";case "byte","short","int","long","char","float","double"->"0";default->"null";};
    }
    private static boolean constant(ExpressionTree expression) {
        if(expression==null)return false;
        return switch(expression.getKind()) {
            case STRING_LITERAL,INT_LITERAL,LONG_LITERAL,FLOAT_LITERAL,DOUBLE_LITERAL,BOOLEAN_LITERAL,CHAR_LITERAL,NULL_LITERAL -> true;
            case UNARY_MINUS,UNARY_PLUS,BITWISE_COMPLEMENT,LOGICAL_COMPLEMENT -> constant(((UnaryTree)expression).getExpression());
            case MULTIPLY,DIVIDE,REMAINDER,PLUS,MINUS,LEFT_SHIFT,RIGHT_SHIFT,UNSIGNED_RIGHT_SHIFT,AND,OR,XOR -> constant(((BinaryTree)expression).getLeftOperand())&&constant(((BinaryTree)expression).getRightOperand());
            default -> false;
        };
    }
    private static String type(ClassTree c) {
        String old=simple;simple=c.getSimpleName().toString();
        StringBuilder s=new StringBuilder(flags(c.getModifiers()));
        if(c.getKind()==Tree.Kind.ENUM || c.getKind()==Tree.Kind.RECORD) {
            simple=old;return sourceText.substring((int)sourcePositions.getStartPosition(sourceUnit,c),(int)sourcePositions.getEndPosition(sourceUnit,c));
        }
        s.append(c.getKind()==Tree.Kind.INTERFACE?"interface ":"class ").append(simple);
        if(!c.getTypeParameters().isEmpty()) s.append('<').append(join(c.getTypeParameters())).append('>');
        if(c.getExtendsClause()!=null)s.append(" extends ").append(c.getExtendsClause());
        if(!c.getImplementsClause().isEmpty())s.append(c.getKind()==Tree.Kind.INTERFACE?" extends ":" implements ").append(join(c.getImplementsClause()));
        s.append(" {\n");
        for(Tree t:c.getMembers()) {
            if(t instanceof ClassTree inner) {if(!inner.getModifiers().getFlags().contains(Modifier.PRIVATE))s.append(type(inner)).append('\n');}
            else if(t instanceof VariableTree v) {
                if(v.getModifiers().getFlags().contains(Modifier.PRIVATE))continue;
                if(wanted!=null&&!wanted.contains(v.getName().toString()))continue;
                s.append(flags(v.getModifiers())).append(v.getType()).append(' ').append(v.getName()).append(" = ");
                s.append(constant(v.getInitializer())?v.getInitializer():zero(v.getType())).append(";\n");
            } else if(t instanceof MethodTree m) {
                if(m.getModifiers().getFlags().contains(Modifier.PRIVATE))continue;
                if(wanted!=null&&m.getReturnType()==null&&wanted.contains("__no_constructors"))continue;
                if(wanted!=null&&m.getReturnType()!=null&&c.getImplementsClause().isEmpty()&&!wanted.contains(m.getName().toString()))continue;
                s.append(flags(m.getModifiers()));
                if(!m.getTypeParameters().isEmpty())s.append('<').append(join(m.getTypeParameters())).append("> ");
                if(m.getReturnType()!=null)s.append(m.getReturnType()).append(' ');
                s.append(m.getReturnType()==null?simple:m.getName()).append('(').append(join(m.getParameters())).append(')');
                if(!m.getThrows().isEmpty())s.append(" throws ").append(join(m.getThrows()));
                if(m.getBody()==null && !m.getModifiers().getFlags().contains(Modifier.DEFAULT))s.append(';');
                else {
                    s.append(" { ");
                    if(m.getReturnType()==null && m.getBody()!=null && !m.getBody().getStatements().isEmpty()) {
                        String first=m.getBody().getStatements().get(0).toString();
                        if(first.startsWith("super(")||first.startsWith("this("))s.append(first).append(' ');
                    }
                    s.append("throw new UnsupportedOperationException(\"Compile-only sibling API boundary\"); }");
                }
                s.append('\n');
            }
        }
        simple=old;return s.append("}\n").toString();
    }
    private static String join(List<? extends Tree> trees){return String.join(",",trees.stream().map(Object::toString).toList());}
    public static void main(String[] args)throws Exception {
        if(args[0].equals("--batch")) {for(String line:Files.readAllLines(Path.of(args[1])))extract(line.split("\\t"));return;}
        extract(args);
    }
    private static void extract(String[] args)throws Exception {
        wanted=null;simple=null;sourceText=Files.readString(Path.of(args[0]));
        if(args.length>2)wanted=new HashSet<>(Files.readAllLines(Path.of(args[2])));
        JavaCompiler compiler=ToolProvider.getSystemJavaCompiler();
        try(StandardJavaFileManager fm=compiler.getStandardFileManager(null,null,null)) {
            var files=fm.getJavaFileObjects(Path.of(args[0]));
            var task=(JavacTask)compiler.getTask(null,fm,null,List.of("-proc:none"),null,files);
            sourcePositions=Trees.instance(task).getSourcePositions();
            for(var unit:task.parse()) {
                sourceUnit=unit;
                StringBuilder body=new StringBuilder();for(Tree t:unit.getTypeDecls())if(t instanceof ClassTree c)body.append(type(c));
                StringBuilder out=new StringBuilder("package "+unit.getPackageName()+";\n");
                for(ImportTree i:unit.getImports()) {
                    String q=i.getQualifiedIdentifier().toString();String n=q.substring(q.lastIndexOf('.')+1);
                    if(n.equals("*")||java.util.regex.Pattern.compile("\\b"+java.util.regex.Pattern.quote(n)+"\\b").matcher(body).find())out.append(i).append('\n');
                }
                out.append(body);Files.writeString(Path.of(args[1]),out);
            }
        }
    }
}
