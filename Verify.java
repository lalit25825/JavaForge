import java.lang.invoke.MethodHandle;
import java.nio.file.*;
import java.util.*;

public final class Verify {
    static final Random rng=new Random(203);
    static String generate(int depth) {
        if(depth==0 || rng.nextInt(9)==0)
            return rng.nextBoolean()?"x":Integer.toString(rng.nextInt(25));
        if(rng.nextInt(5)==0)
            return "("+generate(depth-1)+"?"+generate(depth-1)+":"+generate(depth-1)+")";
        return "("+generate(depth-1)+"+-*/%".charAt(rng.nextInt(5))+generate(depth-1)+")";
    }
    static Object outcome(MethodHandle fn,int x) throws Throwable {
        try { return (int)fn.invokeExact(x); }
        catch(ArithmeticException e) { return "zero"; }
    }
    public static void main(String[] args) throws Throwable {
        Set<String> corpus=new LinkedHashSet<>(List.of("1+2*3","x?1:1/0","x?0?5:9:3","0*(x/0)",
            "-x%3"," 1 - 2 - 3 ","x?100/x:7","x*2147483647+1","x/(-1)","-(x+3)*2"));
        while(corpus.size()<1000) corpus.add(generate(4));
        int before=0,after=0,cases=0,errors=0;
        for(String text:corpus) {
            var expr=new JavaForge.Parser(text).parse();
            var raw=JavaForge.compile(expr);
            var opt=JavaForge.compile(expr.fold());
            before+=JavaForge.instructions(raw);
            after+=JavaForge.instructions(opt);
            var f=JavaForge.link(raw);
            var g=JavaForge.link(opt);
            for(int x:new int[]{Integer.MIN_VALUE,-999,-7,-1,0,1,2,5,44,Integer.MAX_VALUE}) {
                Object expected;
                try { expected=expr.eval(x); }
                catch(ArithmeticException e) { expected="zero";errors++; }
                if(!expected.equals(outcome(f,x)) || !expected.equals(outcome(g,x)))
                    throw new AssertionError(text+" x="+x);
                cases++;
            }
        }
        for(String bad:List.of("","x+","(3","x 3","x?:0","x?1","x#","a","2147483648","*1")) {
            try { new JavaForge.Parser(bad).parse(); throw new AssertionError(bad); }
            catch(IllegalArgumentException expected) { }
        }
        String report=String.format(Locale.ROOT,
            "{\"expressions\":%d,\"cases\":%d,\"mismatches\":0,\"expected_arithmetic_exceptions\":%d,\"instructions_before\":%d,\"instructions_after\":%d,\"reduction_pct\":%.2f}%n",
            corpus.size(),cases,errors,before,after,100.0*(before-after)/before);
        System.out.print(report);
        Files.writeString(Path.of("metrics.json"),report);
    }
}
