import java.lang.classfile.*;
import java.lang.constant.*;
import java.lang.invoke.*;
import java.nio.file.*;
import static java.lang.constant.ConstantDescs.CD_int;

/** A small expression compiler. No source string is passed to javac or a shell. */
public final class JavaForge {
    sealed interface Expr permits Num, Input, Binary, Choose {
        int eval(int x);
        void emit(CodeBuilder b);
        default Expr fold() { return this; }
    }
    record Num(int value) implements Expr {
        public int eval(int x) { return value; }
        public void emit(CodeBuilder b) { b.ldc(value); }
    }
    record Input() implements Expr {
        public int eval(int x) { return x; }
        public void emit(CodeBuilder b) { b.iload(0); }
    }
    record Binary(char op, Expr left, Expr right) implements Expr {
        public int eval(int x) {
            int a=left.eval(x), b=right.eval(x);
            return switch(op) {
                case '+' -> a+b;
                case '-' -> a-b;
                case '*' -> a*b;
                case '/' -> a/b;
                case '%' -> a%b;
                default -> throw new AssertionError(op);
            };
        }
        public void emit(CodeBuilder b) {
            left.emit(b);
            right.emit(b);
            switch(op) {
                case '+' -> b.iadd();
                case '-' -> b.isub();
                case '*' -> b.imul();
                case '/' -> b.idiv();
                case '%' -> b.irem();
                default -> throw new AssertionError(op);
            }
        }
        public Expr fold() {
            Expr a=left.fold(), b=right.fold();
            Binary rebuilt=new Binary(op,a,b);
            if (a instanceof Num && b instanceof Num) {
                // Division by zero belongs at runtime, possibly on an untaken path.
                try { return new Num(rebuilt.eval(0)); }
                catch (ArithmeticException ignored) { return rebuilt; }
            }
            if (b instanceof Num(int n) &&
                ((n==0 && (op=='+' || op=='-')) || (n==1 && (op=='*' || op=='/')))) return a;
            return rebuilt;
        }
    }
    record Choose(Expr condition, Expr yes, Expr no) implements Expr {
        public int eval(int x) { return condition.eval(x)!=0 ? yes.eval(x) : no.eval(x); }
        public void emit(CodeBuilder b) {
            condition.emit(b);
            Label otherwise=b.newLabel(), done=b.newLabel();
            b.ifeq(otherwise);
            yes.emit(b);
            b.goto_(done).labelBinding(otherwise);
            no.emit(b);
            b.labelBinding(done);
        }
        public Expr fold() {
            Expr c=condition.fold();
            if (c instanceof Num(int n)) return (n==0 ? no : yes).fold();
            return new Choose(c,yes.fold(),no.fold());
        }
    }
    static final class Parser {
        final String src;
        int i;
        Parser(String text) {
            if (text.length()>512) throw new IllegalArgumentException("Limit is 512 characters");
            src=text;
        }
        char peek() {
            while(i<src.length() && Character.isWhitespace(src.charAt(i))) i++;
            return i<src.length()?src.charAt(i):'\0';
        }
        boolean take(char c) {
            if(peek()!=c) return false;
            i++;
            return true;
        }
        void need(char c) {
            if(!take(c)) throw error("Expected "+c);
        }
        IllegalArgumentException error(String message) {
            return new IllegalArgumentException(message+" at column "+(i+1)+"\n"+src+"\n"+" ".repeat(i)+"^");
        }
        Expr atom() {
            if(take('x')) return new Input();
            if(take('-')) return new Binary('-',new Num(0),atom());
            if(take('(')) {
                Expr value=expression();
                need(')');
                return value;
            }
            int start=i;
            while(i<src.length() && Character.isDigit(src.charAt(i))) i++;
            if(start==i) throw error("Expected integer, x or (");
            try { return new Num(Integer.parseInt(src.substring(start,i))); }
            catch(NumberFormatException e) { throw error("Integer out of range"); }
        }
        Expr product() {
            Expr e=atom();
            while("*/%".indexOf(peek())>=0) e=new Binary(src.charAt(i++),e,atom());
            return e;
        }
        Expr expression() {
            Expr e=product();
            while("+-".indexOf(peek())>=0) e=new Binary(src.charAt(i++),e,product());
            if(!take('?')) return e;
            Expr positive=expression();
            need(':');
            return new Choose(e,positive,expression());
        }
        Expr parse() {
            Expr e=expression();
            peek();
            if(i!=src.length()) throw error("Unexpected token");
            return e;
        }
    }
    static byte[] compile(Expr root) {
        ClassFile cf=ClassFile.of();
        byte[] bytes=cf.build(ClassDesc.of("Formula"), c ->
            c.withMethodBody("run",MethodTypeDesc.of(CD_int,CD_int),
                ClassFile.ACC_PUBLIC|ClassFile.ACC_STATIC, b -> {
                    root.emit(b);
                    b.ireturn();
                }));
        var errors=cf.verify(bytes);
        if(!errors.isEmpty()) throw errors.getFirst();
        return bytes;
    }
    static MethodHandle link(byte[] code) throws Exception {
        var lookup=MethodHandles.lookup().defineHiddenClass(code,true);
        return lookup.findStatic(lookup.lookupClass(),"run",MethodType.methodType(int.class,int.class));
    }
    static int instructions(byte[] bytes) {
        var method=ClassFile.of().parse(bytes).methods().getFirst();
        return (int)method.code().orElseThrow().elementStream().filter(Instruction.class::isInstance).count();
    }
    public static void main(String[] args) throws Throwable {
        Expr ast=new Parser(args.length==0?"x ? (3+4)*x : 99":args[0]).parse();
        int x=args.length<2?5:Integer.parseInt(args[1]);
        byte[] raw=compile(ast), optimized=compile(ast.fold());
        System.out.println("AST "+ast+"\nOptimized "+ast.fold());
        System.out.printf("Instructions %d -> %d%n",instructions(raw),instructions(optimized));
        Files.write(Path.of("Formula.class"),optimized);
        System.out.println("Output "+(int)link(optimized).invokeExact(x));
    }
}
