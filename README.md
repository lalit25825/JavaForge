# JavaForge | From expression to verified JVM bytecode

The optimizer reduced static JVM instructions from 34,810 to 26,904 (**22.71%**) across 1,000 expressions. Both compiled versions matched the interpreter in **10,000 test cases**. [Inspect the results](metrics.json) · [Reproduce the comparison](Verify.java)

A standalone compiler rebuild using the JDK 24 Class-File API. Run the same input through an interpreter and two generated JVM methods to check the optimizer. The compiler accepts a small integer expression language with one input variable x, parentheses, unary minus, arithmetic and lazy conditionals. It does not compile arbitrary Java source.

## Try it

```sh
javac JavaForge.java Verify.java
java JavaForge "x ? (3 + 4) * x : 99" 5
javap -c -v Formula.class
java Verify
```

For x = 5 the example returns 35. With zero it takes the other branch and returns 99. Inspect the emitted instructions and constant pool with javap.

## Compiler pipeline

A recursive descent parser builds a sealed expression tree and points to malformed tokens by column. The optimizer folds constants, removes identity operations and prunes unreachable branches. The bytecode emitter binds JVM labels to preserve conditional evaluation. The Class-File API verifies the generated method before it is loaded as a hidden class. Operations use Java signed int arithmetic, including overflow. A division by zero must still fail if its branch runs. Multiplication by zero cannot generally discard a potentially failing operand.

## Differential testing

[Recorded results](metrics.json) cover 1,000 distinct expressions evaluated with ten inputs each, including both integer limits. An AST interpreter, raw bytecode and optimized bytecode agreed on **10,000 cases**, including 3,766 expected arithmetic exceptions. Ten invalid inputs also exercised parser rejection.

The optimizer reduced the total static instruction count from **34,810 to 26,904** (22.71%) across these expressions. This measures emitted instructions only. No execution time improvement is implied. Seed 203 fixes the corpus. The interpreter shares the parser with both emitters, so these comparisons cannot independently verify the grammar.
