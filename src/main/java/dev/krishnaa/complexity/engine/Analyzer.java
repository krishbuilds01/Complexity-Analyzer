package dev.krishnaa.complexity.engine;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseProblemException;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.ArrayAccessExpr;
import com.github.javaparser.ast.expr.ArrayCreationExpr;
import com.github.javaparser.ast.expr.ArrayInitializerExpr;
import com.github.javaparser.ast.expr.AssignExpr;
import com.github.javaparser.ast.expr.BinaryExpr;
import com.github.javaparser.ast.expr.CastExpr;
import com.github.javaparser.ast.expr.ConditionalExpr;
import com.github.javaparser.ast.expr.EnclosedExpr;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.FieldAccessExpr;
import com.github.javaparser.ast.expr.IntegerLiteralExpr;
import com.github.javaparser.ast.expr.LambdaExpr;
import com.github.javaparser.ast.expr.LongLiteralExpr;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.ast.expr.ObjectCreationExpr;
import com.github.javaparser.ast.expr.StringLiteralExpr;
import com.github.javaparser.ast.expr.SwitchExpr;
import com.github.javaparser.ast.expr.UnaryExpr;
import com.github.javaparser.ast.stmt.BlockStmt;
import com.github.javaparser.ast.stmt.DoStmt;
import com.github.javaparser.ast.stmt.ForEachStmt;
import com.github.javaparser.ast.stmt.ForStmt;
import com.github.javaparser.ast.stmt.IfStmt;
import com.github.javaparser.ast.stmt.SwitchStmt;
import com.github.javaparser.ast.stmt.TryStmt;
import com.github.javaparser.ast.stmt.WhileStmt;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Static complexity analysis over a real Java AST (JavaParser), not regex.
 *
 * <p>How a verdict is reached:
 * <ul>
 *   <li>Every loop is classified from its bound and update
 *       ({@code i < n, i++} is O(n); {@code i *= 2} is O(log n);
 *       {@code i * i < n} is O(√n); a constant bound is O(1)).</li>
 *   <li>Nested loops multiply, sequential blocks take the maximum.</li>
 *   <li>Known JDK calls carry their real cost (sort, contains, hash lookups).</li>
 *   <li>Recursion is found from the call graph, the number of recursive calls
 *       per path and how the argument shrinks are read off the AST, and the
 *       recurrence is solved with the Master theorem.</li>
 *   <li>Space comes from allocation sizes plus the recursion stack depth.</li>
 * </ul>
 *
 * <p>Anything it cannot know (an unknown method call, a data-dependent loop)
 * is reported as a warning with the assumption that was made, never hidden.
 */
public final class Analyzer {

    public record MethodResult(String name, String time, String space, boolean recursive,
                               String recurrence, List<String> evidence) {
    }

    public record Result(String time, String space, String confidence,
                         List<MethodResult> methods, List<String> evidence,
                         List<String> warnings) {
    }

    public static final class ParseException extends RuntimeException {
        public ParseException(String message) {
            super(message);
        }
    }

    private static final Set<String> GROWABLE = Set.of(
            "ArrayList", "LinkedList", "HashMap", "HashSet", "TreeMap", "TreeSet",
            "PriorityQueue", "ArrayDeque", "Stack", "Vector", "StringBuilder", "StringBuffer");

    private final Map<String, List<MethodInfo>> byName = new LinkedHashMap<>();
    private final List<MethodInfo> methods = new ArrayList<>();
    private final Map<String, String> fieldTypes = new HashMap<>();
    private final Set<String> warnings = new LinkedHashSet<>();
    private int lineOffset;

    private Analyzer() {
    }

    public static Result analyze(String code) {
        return new Analyzer().run(code);
    }

    // ------------------------------------------------------------------ setup

    private Result run(String code) {
        CompilationUnit cu = parse(code);

        cu.findAll(FieldDeclaration.class).forEach(f -> f.getVariables()
                .forEach(v -> fieldTypes.put(v.getNameAsString(), simpleType(v.getTypeAsString()))));

        for (MethodDeclaration decl : cu.findAll(MethodDeclaration.class)) {
            if (decl.getBody().isEmpty()) continue;
            MethodInfo info = new MethodInfo(decl);
            info.varTypes.putAll(fieldTypes);
            decl.getParameters().forEach(p ->
                    info.varTypes.put(p.getNameAsString(), simpleType(p.getTypeAsString())));
            decl.getBody().get().findAll(VariableDeclarator.class).forEach(v ->
                    info.varTypes.put(v.getNameAsString(), simpleType(v.getTypeAsString())));
            methods.add(info);
            byName.computeIfAbsent(info.name, k -> new ArrayList<>()).add(info);
        }
        if (methods.isEmpty()) {
            throw new ParseException("No method found. Paste a Java method or a full class.");
        }

        buildCallGraph();
        methods.forEach(this::compute);

        MethodInfo headline = methods.stream()
                .filter(m -> m.name.equals("main"))
                .findFirst()
                .orElseGet(() -> methods.stream()
                        .max((a, b) -> a.time.compareTo(b.time)).orElseThrow());

        List<MethodResult> results = methods.stream()
                .map(m -> new MethodResult(m.name, m.time.toString(), m.space.toString(),
                        m.recursive, m.recurrence, List.copyOf(m.evidence)))
                .toList();

        String confidence = warnings.isEmpty() ? "High"
                : warnings.stream().anyMatch(w -> w.contains("data-dependent")) ? "Low" : "Medium";

        return new Result(headline.time.toString(), headline.space.toString(), confidence,
                results, List.copyOf(headline.evidence), List.copyOf(warnings));
    }

    /** Accepts a full class, a bare method, or bare statements. */
    private CompilationUnit parse(String code) {
        ParserConfiguration config = new ParserConfiguration()
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21);
        JavaParser parser = new JavaParser(config);

        String[][] attempts = {
                {code, "0"},
                {"class Snippet {\n" + code + "\n}", "1"},
                {"class Snippet {\nvoid solve() {\n" + code + "\n}\n}", "2"},
                {"class Snippet {\nObject solve() {\n" + code + "\n}\n}", "2"},
        };
        ParseProblemException first = null;
        for (String[] attempt : attempts) {
            try {
                var result = parser.parse(attempt[0]);
                if (!result.isSuccessful() || result.getResult().isEmpty()) {
                    throw new ParseProblemException(result.getProblems());
                }
                lineOffset = Integer.parseInt(attempt[1]);
                return result.getResult().get();
            } catch (ParseProblemException e) {
                if (first == null) first = e;
            }
        }
        String detail = first != null && !first.getProblems().isEmpty()
                ? first.getProblems().get(0).getMessage() : "could not parse";
        throw new ParseException("That is not valid Java: " + detail);
    }

    private int line(Node node) {
        return node.getBegin().map(p -> Math.max(1, p.line - lineOffset)).orElse(0);
    }

    private static String simpleType(String type) {
        String t = type.replaceAll("<.*>", "").replace("[]", "").replace("...", "").trim();
        int dot = t.lastIndexOf('.');
        return dot >= 0 ? t.substring(dot + 1) : t;
    }

    // ------------------------------------------------------------- call graph

    private void buildCallGraph() {
        for (MethodInfo info : methods) {
            for (MethodCallExpr call : info.body.findAll(MethodCallExpr.class)) {
                MethodInfo target = resolveUserCall(info, call);
                if (target != null) info.calls.add(target);
            }
        }
        for (MethodInfo info : methods) {
            info.recursive = reaches(info, info, new HashSet<>());
        }
        for (MethodInfo info : methods) {
            if (info.recursive) {
                info.group = methods.stream()
                        .filter(other -> other.recursive
                                && reaches(info, other, new HashSet<>())
                                && reaches(other, info, new HashSet<>()))
                        .toList();
            }
        }
    }

    private boolean reaches(MethodInfo from, MethodInfo target, Set<MethodInfo> seen) {
        for (MethodInfo next : from.calls) {
            if (next == target) return true;
            if (seen.add(next) && reaches(next, target, seen)) return true;
        }
        return false;
    }

    /** The user method a call refers to, or null for a JDK / unknown call. */
    private MethodInfo resolveUserCall(MethodInfo current, MethodCallExpr call) {
        List<MethodInfo> candidates = byName.get(call.getNameAsString());
        if (candidates == null) return null;
        boolean ownScope = call.getScope().isEmpty()
                || call.getScope().get().isThisExpr()
                || (call.getScope().get() instanceof NameExpr name
                    && !current.varTypes.containsKey(name.getNameAsString())
                    && Character.isLowerCase(name.getNameAsString().charAt(0)));
        if (!ownScope) return null;
        return candidates.stream()
                .filter(c -> c.arity == call.getArguments().size())
                .findFirst()
                .orElse(candidates.get(0));
    }

    // --------------------------------------------------------------- compute

    private void compute(MethodInfo info) {
        if (info.done || info.computing) return;
        info.computing = true;
        if (info.recursive && !info.timeDone) {
            solveRecursion(info);
        } else if (!info.recursive) {
            Ctx ctx = new Ctx(info, false, false);
            info.time = eval(info.body, ctx);
            info.evidence.addAll(ctx.evidence);
        }
        info.space = computeSpace(info);
        info.computing = false;
        info.done = true;
    }

    private Complexity computeSpace(MethodInfo info) {
        Complexity space = info.stackDepth;
        for (ArrayCreationExpr alloc : info.body.findAll(ArrayCreationExpr.class)) {
            Complexity size = Complexity.ONE;
            for (var level : alloc.getLevels()) {
                if (level.getDimension().isPresent()) {
                    size = size.multiply(boundClass(level.getDimension().get()));
                }
            }
            if (!size.isOne()) {
                info.evidence.add("line " + line(alloc) + ": allocates " + alloc
                        + " — " + size + " space");
            }
            space = Complexity.max(space, size);
        }
        for (ObjectCreationExpr alloc : info.body.findAll(ObjectCreationExpr.class)) {
            String type = simpleType(alloc.getTypeAsString());
            if (GROWABLE.contains(type)) {
                info.evidence.add("line " + line(alloc) + ": new " + type
                        + " can grow to O(n) elements");
                space = Complexity.max(space, Complexity.N);
            }
        }
        for (MethodCallExpr call : info.body.findAll(MethodCallExpr.class)) {
            MethodInfo target = resolveUserCall(info, call);
            if (target != null && !info.group.contains(target)) {
                compute(target);
                space = Complexity.max(space, target.space);
            } else if (target == null) {
                space = Complexity.max(space,
                        KnownCalls.space(receiverType(info, call), call.getNameAsString()));
            }
        }
        for (AssignExpr assign : info.body.findAll(AssignExpr.class)) {
            if (isStringConcatAssign(info, assign)) {
                space = Complexity.max(space, Complexity.N);
            }
        }
        return space;
    }

    // ------------------------------------------------------------------ eval

    private record Ctx(MethodInfo method, boolean inLoop, boolean inDrain,
                       Set<String> evidence) {
        Ctx(MethodInfo method, boolean inLoop, boolean inDrain) {
            this(method, inLoop, inDrain, new LinkedHashSet<>());
        }

        Ctx loop(boolean drain) {
            return new Ctx(method, true, drain || inDrain, evidence);
        }
    }

    private record LoopCost(Complexity factor, String reason, boolean drain) {
    }

    /** Cost of a node; sequential children take the max, loops multiply. */
    private Complexity eval(Node node, Ctx ctx) {
        if (node instanceof MethodDeclaration || node instanceof FieldDeclaration) {
            return Complexity.ONE;
        }
        if (node instanceof ForStmt loop) {
            return loopCost(node, classifyFor(loop), loop.getBody(), ctx);
        }
        if (node instanceof ForEachStmt loop) {
            LoopCost cost = classifyForEach(loop, ctx);
            return loopCost(node, cost, loop.getBody(), ctx);
        }
        if (node instanceof WhileStmt loop) {
            LoopCost cost = classifyWhile(loop.getCondition(), loop.getBody(), node);
            Complexity inner = eval(loop.getBody(), ctx.loop(cost.drain()));
            return finishLoop(node, cost, inner, ctx);
        }
        if (node instanceof DoStmt loop) {
            LoopCost cost = classifyWhile(loop.getCondition(), loop.getBody(), node);
            Complexity inner = eval(loop.getBody(), ctx.loop(cost.drain()));
            return finishLoop(node, cost, inner, ctx);
        }
        if (node instanceof MethodCallExpr call) {
            return evalCall(call, ctx);
        }
        if (node instanceof ArrayCreationExpr alloc) {
            Complexity size = Complexity.ONE;
            for (var level : alloc.getLevels()) {
                if (level.getDimension().isPresent()) {
                    size = size.multiply(boundClass(level.getDimension().get()));
                }
            }
            // A fresh array is zero-filled, so allocation itself costs its size.
            return Complexity.max(size, evalChildren(node, ctx));
        }
        if (node instanceof AssignExpr assign && isStringConcatAssign(ctx.method, assign)) {
            ctx.evidence.add("line " + line(assign)
                    + ": string concatenation copies the whole string each time — O(n) per append");
            return Complexity.max(Complexity.N, evalChildren(node, ctx));
        }
        if (node instanceof BinaryExpr binary
                && binary.getOperator() == BinaryExpr.Operator.PLUS
                && (isStringExpr(ctx.method, binary.getLeft())
                    || isStringExpr(ctx.method, binary.getRight()))) {
            return Complexity.max(Complexity.N, evalChildren(node, ctx));
        }
        if (node instanceof IfStmt ifStmt) {
            Complexity cost = eval(ifStmt.getCondition(), ctx);
            cost = Complexity.max(cost, eval(ifStmt.getThenStmt(), ctx));
            if (ifStmt.getElseStmt().isPresent()) {
                cost = Complexity.max(cost, eval(ifStmt.getElseStmt().get(), ctx));
            }
            return cost;
        }
        if (node instanceof LambdaExpr lambda) {
            return eval(lambda.getBody(), ctx);
        }
        return evalChildren(node, ctx);
    }

    private Complexity evalChildren(Node node, Ctx ctx) {
        Complexity cost = Complexity.ONE;
        for (Node child : node.getChildNodes()) {
            cost = Complexity.max(cost, eval(child, ctx));
        }
        return cost;
    }

    private Complexity loopCost(Node loop, LoopCost cost, Node body, Ctx ctx) {
        Complexity inner = eval(body, ctx.loop(cost.drain()));
        return finishLoop(loop, cost, inner, ctx);
    }

    private Complexity finishLoop(Node loop, LoopCost cost, Complexity inner, Ctx ctx) {
        if (!cost.factor().isOne()) {
            ctx.evidence.add("line " + line(loop) + ": loop runs " + cost.factor()
                    + " — " + cost.reason());
        }
        return cost.factor().multiply(inner);
    }

    private Complexity evalCall(MethodCallExpr call, Ctx ctx) {
        String name = call.getNameAsString();
        Complexity args = Complexity.ONE;
        for (Expression arg : call.getArguments()) {
            args = Complexity.max(args, eval(arg, ctx));
        }
        if (call.getScope().isPresent() && call.getScope().get() instanceof MethodCallExpr scope) {
            args = Complexity.max(args, eval(scope, ctx));
        }

        MethodInfo target = resolveUserCall(ctx.method, call);
        if (target != null) {
            if (ctx.method.group.contains(target)) {
                return args; // recursive call: priced by the recurrence solver
            }
            compute(target);
            if (!target.time.isOne()) {
                ctx.evidence.add("line " + line(call) + ": calls " + target.name
                        + "() which costs " + target.time);
            }
            return Complexity.max(target.time, args);
        }

        // Stream pipelines: each stage walks the whole input.
        String scopeText = call.getScope().map(Object::toString).orElse("");
        if (scopeText.contains(".stream()") || scopeText.contains(".parallelStream()")) {
            return Complexity.max(Complexity.N, args);
        }
        if (name.equals("forEach")) {
            // collection.forEach(x -> ...) runs the lambda once per element.
            return Complexity.N.multiply(args);
        }

        String receiver = receiverType(ctx.method, call);
        Complexity known = KnownCalls.cost(receiver, name);
        if (known == null) {
            if (!KnownCalls.isTrivial(name)) {
                warnings.add("unknown call " + name + "() at line " + line(call)
                        + " assumed O(1) — if it scans its input, the real cost is higher");
            }
            return args;
        }
        if (!known.isOne()) {
            ctx.evidence.add("line " + line(call) + ": " + displayCall(call, receiver)
                    + " costs " + known);
        }
        return Complexity.max(known, args);
    }

    private String displayCall(MethodCallExpr call, String receiver) {
        String scope = call.getScope().map(s -> s.toString() + ".").orElse("");
        return scope + call.getNameAsString() + "(...)";
    }

    private String receiverType(MethodInfo current, MethodCallExpr call) {
        if (call.getScope().isEmpty()) return null;
        Expression scope = call.getScope().get();
        if (scope instanceof NameExpr name) {
            String var = name.getNameAsString();
            String type = current.varTypes.get(var);
            if (type != null) return type;
            // Arrays.sort, Math.max, Collections.sort ... class name as receiver
            return Character.isUpperCase(var.charAt(0)) ? var : null;
        }
        if (scope instanceof FieldAccessExpr field) {
            return current.varTypes.get(field.getNameAsString());
        }
        if (scope instanceof ObjectCreationExpr creation) {
            return simpleType(creation.getTypeAsString());
        }
        if (scope instanceof MethodCallExpr inner) {
            return switch (inner.getNameAsString()) {
                case "entrySet", "keySet" -> "Set";
                case "values" -> "Collection";
                case "stream", "map", "filter", "flatMap" -> "Stream";
                default -> null;
            };
        }
        if (scope instanceof ArrayAccessExpr) return null;
        return null;
    }

    private boolean isStringConcatAssign(MethodInfo method, AssignExpr assign) {
        if (assign.getOperator() != AssignExpr.Operator.PLUS) return false;
        if (assign.getTarget() instanceof NameExpr name) {
            return "String".equals(method.varTypes.get(name.getNameAsString()));
        }
        return false;
    }

    private boolean isStringExpr(MethodInfo method, Expression expr) {
        // A literal alone does not count: "x" + i is cheap, s + i copies s.
        if (expr instanceof StringLiteralExpr) return false;
        if (expr instanceof NameExpr name) {
            return "String".equals(method.varTypes.get(name.getNameAsString()));
        }
        if (expr instanceof BinaryExpr binary && binary.getOperator() == BinaryExpr.Operator.PLUS) {
            return isStringExpr(method, binary.getLeft()) || isStringExpr(method, binary.getRight());
        }
        if (expr instanceof MethodCallExpr call) {
            return Set.of("substring", "toString", "concat", "replace", "trim", "strip",
                    "toLowerCase", "toUpperCase").contains(call.getNameAsString());
        }
        return false;
    }

    // ----------------------------------------------------------------- loops

    private LoopCost classifyFor(ForStmt loop) {
        Set<String> vars = new HashSet<>();
        loop.getInitialization().forEach(init -> {
            init.findAll(VariableDeclarator.class).forEach(v -> vars.add(v.getNameAsString()));
            init.findAll(AssignExpr.class).forEach(a -> {
                if (a.getTarget() instanceof NameExpr n) vars.add(n.getNameAsString());
            });
        });

        boolean multiplicative = loop.getUpdate().stream().anyMatch(this::isMultiplicativeUpdate);
        Complexity bound = loop.getCompare()
                .map(c -> conditionBound(c, vars))
                .orElse(Complexity.N);

        // Counting down from n to a constant: the size is in the initialiser.
        if (bound.isOne()) {
            for (Expression init : loop.getInitialization()) {
                for (VariableDeclarator v : init.findAll(VariableDeclarator.class)) {
                    if (v.getInitializer().isPresent()
                            && !isConstant(v.getInitializer().get())) {
                        bound = boundClass(v.getInitializer().get());
                    }
                }
            }
        }

        String update = loop.getUpdate().isEmpty() ? "" : loop.getUpdate().get(0).toString();
        if (bound.isOne()) {
            return new LoopCost(Complexity.ONE, "constant bound", false);
        }
        if (multiplicative) {
            return new LoopCost(Complexity.LOG,
                    "the counter grows/shrinks multiplicatively (" + update + ")", false);
        }
        return new LoopCost(bound, "bound scales with the input, step " + update, false);
    }

    private LoopCost classifyForEach(ForEachStmt loop, Ctx ctx) {
        Expression iterable = loop.getIterable();
        if (iterable instanceof ArrayInitializerExpr
                || (iterable instanceof ObjectCreationExpr creation
                    && creation.getAnonymousClassBody().isEmpty()
                    && iterable.toString().contains("{"))) {
            return new LoopCost(Complexity.ONE, "fixed-size literal", false);
        }
        if (ctx.inDrain && (iterable instanceof ArrayAccessExpr
                || (iterable instanceof MethodCallExpr call
                    && call.getNameAsString().equals("get")))) {
            // BFS/DFS over an adjacency list: each edge is examined once overall,
            // even though this loop sits inside the queue-draining loop.
            return new LoopCost(Complexity.ONE,
                    "adjacency list inside a traversal — each edge is examined once overall", true);
        }
        return new LoopCost(Complexity.N, "iterates over " + iterable, false);
    }

    private LoopCost classifyWhile(Expression condition, Node body, Node loop) {
        String cond = condition.toString();
        Set<String> condVars = new HashSet<>();
        condition.findAll(NameExpr.class).forEach(n -> condVars.add(n.getNameAsString()));

        // Binary search: a midpoint is computed and a bound moves to it.
        boolean midpoint = body.findAll(AssignExpr.class).stream().anyMatch(a ->
                a.getTarget().toString().toLowerCase().contains("mid")
                        && isMidpointValue(a.getValue().toString()))
                || body.findAll(VariableDeclarator.class).stream().anyMatch(v ->
                        v.getNameAsString().toLowerCase().contains("mid")
                                && v.getInitializer().isPresent()
                                && isMidpointValue(v.getInitializer().get().toString()));
        if (midpoint) {
            return new LoopCost(Complexity.LOG,
                    "binary search pattern — the range halves each iteration", false);
        }

        // Halving / doubling a variable that the condition watches.
        boolean multiplicative = body.findAll(AssignExpr.class).stream().anyMatch(a ->
                a.getTarget() instanceof NameExpr n && condVars.contains(n.getNameAsString())
                        && isMultiplicativeUpdate(a));
        if (multiplicative) {
            return new LoopCost(Complexity.LOG,
                    "the watched variable halves/doubles each iteration", false);
        }

        // Euclid's algorithm: remainder shrinks the values geometrically.
        boolean modulo = body.findAll(AssignExpr.class).stream().anyMatch(a ->
                a.getValue() instanceof BinaryExpr b
                        && b.getOperator() == BinaryExpr.Operator.REMAINDER)
                || body.findAll(VariableDeclarator.class).stream().anyMatch(v ->
                        v.getInitializer().isPresent()
                                && v.getInitializer().get() instanceof BinaryExpr b
                                && b.getOperator() == BinaryExpr.Operator.REMAINDER);
        if (modulo && cond.contains("!=")) {
            return new LoopCost(Complexity.LOG,
                    "Euclid pattern — remainders shrink geometrically", false);
        }

        // Queue/stack/iterator drain: every element leaves exactly once.
        boolean drain = (cond.contains("isEmpty()") || cond.contains("hasNext()")
                || cond.contains("size()"))
                && body.findAll(MethodCallExpr.class).stream().anyMatch(c ->
                        Set.of("poll", "pop", "remove", "next", "removeFirst", "removeLast")
                                .contains(c.getNameAsString()));
        if (drain) {
            return new LoopCost(Complexity.N,
                    "drains a queue/stack — each element is processed once", true);
        }

        // Linked-list walk: node = node.next
        boolean traversal = body.findAll(AssignExpr.class).stream().anyMatch(a ->
                a.getValue() instanceof FieldAccessExpr f
                        && Set.of("next", "right", "left").contains(f.getNameAsString()));
        if (traversal && cond.contains("null")) {
            return new LoopCost(Complexity.N, "walks a linked structure node by node", false);
        }

        // Ordinary counter / two pointers moving by a constant step.
        boolean stepped = body.findAll(UnaryExpr.class).stream().anyMatch(u ->
                        Set.of(UnaryExpr.Operator.PREFIX_INCREMENT, UnaryExpr.Operator.POSTFIX_INCREMENT,
                                UnaryExpr.Operator.PREFIX_DECREMENT, UnaryExpr.Operator.POSTFIX_DECREMENT)
                                .contains(u.getOperator())
                                && u.getExpression() instanceof NameExpr n
                                && condVars.contains(n.getNameAsString()))
                || body.findAll(AssignExpr.class).stream().anyMatch(a ->
                        (a.getOperator() == AssignExpr.Operator.PLUS
                                || a.getOperator() == AssignExpr.Operator.MINUS)
                                && a.getTarget() instanceof NameExpr n
                                && condVars.contains(n.getNameAsString()));
        if (stepped) {
            Complexity bound = conditionBound(condition, condVars);
            // while (n > 0) n-- starts from the input, not from a constant.
            if (bound.isOne()) bound = Complexity.N;
            return new LoopCost(bound, "counter moves by a constant step toward the bound", false);
        }

        warnings.add("data-dependent loop at line " + line(loop)
                + " (" + cond + ") assumed O(n) — its real cost depends on the data");
        return new LoopCost(Complexity.N, "data-dependent condition, assumed linear", false);
    }

    private boolean isMidpointValue(String value) {
        return value.contains("/ 2") || value.contains(">> 1") || value.contains(">>> 1");
    }

    private boolean isMultiplicativeUpdate(Expression expr) {
        if (expr instanceof AssignExpr assign) {
            switch (assign.getOperator()) {
                case MULTIPLY, DIVIDE, LEFT_SHIFT, SIGNED_RIGHT_SHIFT, UNSIGNED_RIGHT_SHIFT -> {
                    return true;
                }
                case PLUS -> {
                    // i += i doubles the counter
                    return assign.getTarget().toString().equals(assign.getValue().toString());
                }
                case ASSIGN -> {
                    if (assign.getValue() instanceof BinaryExpr b) {
                        return Set.of(BinaryExpr.Operator.MULTIPLY, BinaryExpr.Operator.DIVIDE,
                                        BinaryExpr.Operator.LEFT_SHIFT, BinaryExpr.Operator.SIGNED_RIGHT_SHIFT,
                                        BinaryExpr.Operator.UNSIGNED_RIGHT_SHIFT)
                                .contains(b.getOperator())
                                && b.toString().contains(assign.getTarget().toString());
                    }
                }
                default -> {
                }
            }
        }
        return false;
    }

    /** Size class of a bound expression: 26 is O(1), n is O(n), n*n is O(n^2). */
    private Complexity boundClass(Expression expr) {
        if (expr instanceof EnclosedExpr enclosed) return boundClass(enclosed.getInner());
        if (expr instanceof CastExpr cast) return boundClass(cast.getExpression());
        if (isConstant(expr)) return Complexity.ONE;
        if (expr instanceof BinaryExpr binary) {
            if (binary.getOperator() == BinaryExpr.Operator.MULTIPLY) {
                boolean leftConst = isConstant(binary.getLeft());
                boolean rightConst = isConstant(binary.getRight());
                if (!leftConst && !rightConst) {
                    return boundClass(binary.getLeft()).multiply(boundClass(binary.getRight()));
                }
                return boundClass(leftConst ? binary.getRight() : binary.getLeft());
            }
            // n - i, n / 2, lo + hi ... still scale with the input
            return Complexity.max(boundClass(binary.getLeft()), boundClass(binary.getRight()));
        }
        if (expr instanceof MethodCallExpr call) {
            return switch (call.getNameAsString()) {
                case "sqrt" -> Complexity.SQRT;
                case "log", "log10" -> Complexity.LOG;
                case "pow" -> Complexity.N2;
                default -> Complexity.N; // size(), length(), etc.
            };
        }
        return Complexity.N;
    }

    private boolean isConstant(Expression expr) {
        if (expr instanceof IntegerLiteralExpr || expr instanceof LongLiteralExpr) return true;
        if (expr instanceof NameExpr name) {
            String n = name.getNameAsString();
            return n.length() > 1 && n.equals(n.toUpperCase()); // MAX_SIZE style constant
        }
        if (expr instanceof UnaryExpr unary) return isConstant(unary.getExpression());
        if (expr instanceof EnclosedExpr enclosed) return isConstant(enclosed.getInner());
        if (expr instanceof BinaryExpr binary) {
            return isConstant(binary.getLeft()) && isConstant(binary.getRight());
        }
        return false;
    }

    /** Bound implied by a loop condition like {@code i < n} or {@code i * i < n}. */
    private Complexity conditionBound(Expression condition, Set<String> loopVars) {
        if (condition instanceof BinaryExpr binary) {
            Expression left = binary.getLeft();
            Expression right = binary.getRight();
            // i * i < n  ->  i runs to sqrt(n)
            if (left instanceof BinaryExpr product
                    && product.getOperator() == BinaryExpr.Operator.MULTIPLY
                    && product.getLeft() instanceof NameExpr a
                    && product.getRight() instanceof NameExpr b
                    && a.getNameAsString().equals(b.getNameAsString())) {
                return Complexity.SQRT;
            }
            if (left instanceof NameExpr name && loopVars.contains(name.getNameAsString())) {
                if (right instanceof BinaryExpr div
                        && div.getOperator() == BinaryExpr.Operator.DIVIDE
                        && div.getRight() instanceof NameExpr d
                        && d.getNameAsString().equals(name.getNameAsString())) {
                    return Complexity.SQRT; // i <= n / i
                }
                return boundClass(right);
            }
            if (right instanceof NameExpr name && loopVars.contains(name.getNameAsString())) {
                return boundClass(left);
            }
        }
        return Complexity.N;
    }

    // -------------------------------------------------------------- recursion

    private enum Shrink {DIVIDE, PARTITION, DECREMENT, UNKNOWN}

    private void solveRecursion(MethodInfo info) {
        List<MethodInfo> group = info.group;
        group.forEach(m -> m.computing = true);

        int calls = 0;
        boolean inLoop = false;
        boolean treeLike = false;
        boolean memoised = false;
        Shrink shrink = Shrink.UNKNOWN;
        Complexity work = Complexity.ONE;

        for (MethodInfo member : group) {
            calls = Math.max(calls, countRecursiveCalls(member.body, group));
            inLoop |= recursiveCallInLoop(member.body, group, false);
            treeLike |= recursiveArgsAreChildren(member.body, group);
            memoised |= looksMemoised(member.body);
            shrink = stronger(shrink, classifyShrink(member.body, group));

            Ctx ctx = new Ctx(member, false, false);
            work = Complexity.max(work, eval(member.body, ctx));
            member.evidence.addAll(ctx.evidence);
        }
        if (group.size() > 1) {
            info.evidence.add("mutual recursion between "
                    + String.join(" and ", group.stream().map(m -> m.name + "()").toList()));
        }

        Complexity time;
        Complexity stack;
        String recurrence;
        if (memoised) {
            time = Complexity.N.multiply(work);
            stack = Complexity.N;
            recurrence = "memoised recursion: O(n) distinct states, each doing " + work + " work";
        } else if (treeLike || inLoop) {
            time = Complexity.max(Complexity.N, work);
            stack = Complexity.N;
            recurrence = "each recursive call visits a new part of the input (tree/graph traversal)";
            if (inLoop && !treeLike) {
                warnings.add("recursive call inside a loop in " + info.name
                        + "() reported as O(n), assuming each call visits new input; "
                        + "backtracking that revisits choices can be far worse (e.g. O(n!))");
            }
        } else if (shrink == Shrink.DIVIDE || shrink == Shrink.PARTITION) {
            // Master theorem: T(n) = aT(n/2) + O(n^d)
            double c = Math.log(Math.max(calls, 1)) / Math.log(2);
            double d = work.poly();
            if (work.isExponential()) {
                time = work;
            } else if (d < c - 1e-9) {
                time = Complexity.poly(c);
            } else if (Math.abs(d - c) <= 1e-9) {
                time = Complexity.of(d, work.logPow() + 1);
            } else {
                time = work;
            }
            stack = Complexity.LOG;
            recurrence = "T(n) = " + calls + "T(n/2) + " + work;
            if (shrink == Shrink.PARTITION) {
                warnings.add(info.name + "() splits around a pivot: reported "
                        + time + " assumes balanced partitions (average case); "
                        + "worst case is O(n^2)");
            }
        } else {
            if (shrink == Shrink.UNKNOWN) {
                warnings.add("could not tell how the argument shrinks in " + info.name
                        + "() — assumed it drops by a constant each call");
            }
            if (calls >= 2) {
                time = Complexity.exponential(calls);
                recurrence = "T(n) = " + calls + "T(n-1) + " + work;
            } else {
                time = Complexity.N.multiply(work);
                recurrence = "T(n) = T(n-1) + " + work;
            }
            stack = Complexity.N;
        }

        for (MethodInfo member : group) {
            member.time = time;
            member.timeDone = true;
            if (member != info) member.computing = false;
            member.stackDepth = stack;
            member.recurrence = recurrence;
            member.evidence.add("recurrence: " + recurrence + "  →  " + time
                    + ", call stack " + stack);
        }
    }

    private Shrink stronger(Shrink a, Shrink b) {
        return a.ordinal() <= b.ordinal() ? a : b;
    }

    private boolean isGroupCall(MethodInfo current, MethodCallExpr call, List<MethodInfo> group) {
        MethodInfo target = resolveUserCall(current, call);
        return target != null && group.contains(target);
    }

    /** Recursive calls on the worst single path (branches and returns end paths). */
    private int countRecursiveCalls(Node node, List<MethodInfo> group) {
        MethodInfo owner = group.stream().filter(m -> m.body == node)
                .findFirst().orElse(group.get(0));
        return outcomes(node, group, owner).stream()
                .mapToInt(Outcome::calls).max().orElse(0);
    }

    private record Outcome(int calls, boolean exits) {
    }

    /**
     * Possible (recursive calls made, path exited) results of a node.
     * Two recursive calls in different return statements are one per path;
     * two in sequence are two.
     */
    private List<Outcome> outcomes(Node node, List<MethodInfo> group, MethodInfo owner) {
        if (node instanceof BlockStmt block) {
            List<Outcome> alive = List.of(new Outcome(0, false));
            List<Outcome> done = new ArrayList<>();
            for (var stmt : block.getStatements()) {
                List<Outcome> next = new ArrayList<>();
                for (Outcome path : alive) {
                    for (Outcome step : outcomes(stmt, group, owner)) {
                        Outcome merged = new Outcome(path.calls() + step.calls(), step.exits());
                        (step.exits() ? done : next).add(merged);
                    }
                }
                alive = next;
                if (alive.isEmpty()) break;
            }
            List<Outcome> all = new ArrayList<>(done);
            all.addAll(alive);
            return all;
        }
        if (node instanceof IfStmt ifStmt) {
            int cond = countCallsIn(ifStmt.getCondition(), group, owner);
            List<Outcome> all = new ArrayList<>();
            outcomes(ifStmt.getThenStmt(), group, owner)
                    .forEach(o -> all.add(new Outcome(o.calls() + cond, o.exits())));
            if (ifStmt.getElseStmt().isPresent()) {
                outcomes(ifStmt.getElseStmt().get(), group, owner)
                        .forEach(o -> all.add(new Outcome(o.calls() + cond, o.exits())));
            } else {
                all.add(new Outcome(cond, false));
            }
            return all;
        }
        if (node instanceof ConditionalExpr cond) {
            List<Outcome> all = new ArrayList<>(outcomes(cond.getThenExpr(), group, owner));
            all.addAll(outcomes(cond.getElseExpr(), group, owner));
            return all;
        }
        if (node instanceof SwitchStmt || node instanceof SwitchExpr || node instanceof TryStmt) {
            List<Outcome> all = new ArrayList<>();
            node.getChildNodes().forEach(c -> all.addAll(outcomes(c, group, owner)));
            return all.isEmpty() ? List.of(new Outcome(0, false)) : all;
        }
        boolean exits = node.getClass().getSimpleName().equals("ReturnStmt")
                || node.getClass().getSimpleName().equals("ThrowStmt");
        return List.of(new Outcome(countCallsIn(node, group, owner), exits));
    }

    private int countCallsIn(Node node, List<MethodInfo> group, MethodInfo owner) {
        int count = node instanceof MethodCallExpr call && isGroupCall(owner, call, group) ? 1 : 0;
        for (Node child : node.getChildNodes()) {
            count += countCallsIn(child, group, owner);
        }
        return count;
    }

    private boolean recursiveCallInLoop(Node node, List<MethodInfo> group, boolean inLoop) {
        boolean nowInLoop = inLoop || node instanceof ForStmt || node instanceof ForEachStmt
                || node instanceof WhileStmt || node instanceof DoStmt;
        if (nowInLoop && node instanceof MethodCallExpr call
                && group.stream().anyMatch(m -> isGroupCall(m, call, group))) {
            return true;
        }
        return node.getChildNodes().stream()
                .anyMatch(c -> recursiveCallInLoop(c, group, nowInLoop));
    }

    private boolean recursiveArgsAreChildren(Node body, List<MethodInfo> group) {
        return body.findAll(MethodCallExpr.class).stream()
                .filter(call -> group.stream().anyMatch(m -> isGroupCall(m, call, group)))
                .flatMap(call -> call.getArguments().stream())
                .anyMatch(arg -> arg.findAll(FieldAccessExpr.class).stream()
                        .anyMatch(f -> Set.of("left", "right", "child", "children")
                                .contains(f.getNameAsString())));
    }

    private boolean looksMemoised(BlockStmt body) {
        return body.findAll(IfStmt.class).stream().anyMatch(ifStmt -> {
            String cond = ifStmt.getCondition().toString();
            boolean cacheName = cond.contains("memo") || cond.contains("cache")
                    || cond.contains("dp[") || cond.contains("visited[");
            boolean arrayLookup = ifStmt.getCondition().findAll(ArrayAccessExpr.class).size() > 0;
            return cacheName && arrayLookup;
        });
    }

    private Shrink classifyShrink(Node body, List<MethodInfo> group) {
        List<MethodCallExpr> calls = body.findAll(MethodCallExpr.class).stream()
                .filter(call -> group.stream().anyMatch(m -> isGroupCall(m, call, group)))
                .toList();
        String args = calls.stream()
                .flatMap(c -> c.getArguments().stream())
                .map(Object::toString)
                .reduce("", (a, b) -> a + " " + b);

        if (args.contains("/ 2") || args.contains(">> 1") || args.contains(">>> 1")
                || args.contains("mid")) {
            return Shrink.DIVIDE;
        }
        if (calls.size() >= 2 && (args.matches(".*\\bp\\b.*") || args.contains("pivot"))) {
            return Shrink.PARTITION;
        }
        if (args.matches(".*[-+]\\s*[12]\\b.*") || args.contains(".next")
                || args.contains("substring(1)")) {
            return Shrink.DECREMENT;
        }
        return Shrink.UNKNOWN;
    }

    // ------------------------------------------------------------------ types

    private static final class MethodInfo {
        final String name;
        final int arity;
        final BlockStmt body;
        final Map<String, String> varTypes = new HashMap<>();
        final Set<MethodInfo> calls = new HashSet<>();
        final Set<String> evidence = new LinkedHashSet<>();
        List<MethodInfo> group = List.of();
        Complexity time = Complexity.ONE;
        Complexity space = Complexity.ONE;
        Complexity stackDepth = Complexity.ONE;
        boolean recursive;
        boolean computing;
        boolean timeDone;
        boolean done;
        String recurrence;

        MethodInfo(MethodDeclaration decl) {
            this.name = decl.getNameAsString();
            this.arity = decl.getParameters().size();
            this.body = decl.getBody().orElseThrow();
            this.group = List.of(this);
        }
    }
}
