package dev.krishnaa.complexity.engine;

import java.util.Set;

/**
 * Costs of common JDK calls, so {@code Arrays.sort} inside a loop is not
 * mistaken for O(1) work. The receiver's declared type decides the cost:
 * {@code contains} is O(1) on a HashSet and O(n) on a List.
 *
 * <p>Returns {@code null} for a call we know nothing about; the caller
 * reports it as an assumption instead of silently guessing.
 */
final class KnownCalls {

    private KnownCalls() {
    }

    private static final Set<String> HASH_TYPES =
            Set.of("HashMap", "HashSet", "Map", "Set", "Hashtable", "IdentityHashMap", "WeakHashMap");
    private static final Set<String> TREE_TYPES =
            Set.of("TreeMap", "TreeSet", "NavigableMap", "NavigableSet", "SortedMap", "SortedSet");
    private static final Set<String> LIST_TYPES =
            Set.of("List", "ArrayList", "LinkedList", "Vector", "Stack", "Collection", "Iterable");
    private static final Set<String> QUEUE_TYPES =
            Set.of("Queue", "Deque", "ArrayDeque", "LinkedList");
    private static final Set<String> BUILDER_TYPES = Set.of("StringBuilder", "StringBuffer");

    /** Calls cheap enough to never warn about. */
    private static final Set<String> TRIVIAL = Set.of(
            "print", "println", "printf", "hashCode", "getClass", "length", "size", "isEmpty",
            "charAt", "codePointAt", "get", "peek", "poll", "pop", "push", "offer", "add",
            "abs", "max", "min", "pow", "sqrt", "log", "floor", "ceil", "round", "random",
            "valueOf", "parseInt", "parseLong", "parseDouble", "toString", "equals", "compareTo",
            "next", "hasNext", "iterator", "keySet", "values", "entrySet", "getOrDefault",
            "computeIfAbsent", "merge", "putIfAbsent", "containsKey", "containsValue");

    static boolean isTrivial(String method) {
        return TRIVIAL.contains(method);
    }

    /**
     * @param receiverType declared type of the receiver, or the class name for
     *                     static calls like {@code Arrays.sort}; may be null
     * @param method       method name
     */
    static Complexity cost(String receiverType, String method) {
        String type = receiverType == null ? "" : receiverType;

        // Static utility classes.
        switch (type) {
            case "Arrays", "Collections" -> {
                return switch (method) {
                    case "sort", "parallelSort" -> Complexity.N_LOG_N;
                    case "binarySearch" -> Complexity.LOG;
                    case "fill", "copyOf", "copyOfRange", "equals", "toString", "asList",
                         "reverse", "shuffle", "max", "min", "frequency", "rotate", "swap",
                         "stream", "setAll", "parallelSetAll" -> Complexity.N;
                    default -> null;
                };
            }
            case "Math", "Integer", "Long", "Double", "Float", "Character", "Boolean",
                 "Objects", "System", "String" -> {
                if (type.equals("String") && (method.equals("join") || method.equals("format"))) {
                    return Complexity.N;
                }
                return Complexity.ONE;
            }
            default -> {
                // fall through to instance rules
            }
        }

        // Sorting / searching on any receiver.
        switch (method) {
            case "sort" -> {
                return Complexity.N_LOG_N;
            }
            case "binarySearch" -> {
                return Complexity.LOG;
            }
            default -> {
            }
        }

        if (HASH_TYPES.contains(type)) {
            return switch (method) {
                case "get", "put", "remove", "contains", "containsKey", "containsValue", "add",
                     "getOrDefault", "putIfAbsent", "computeIfAbsent", "merge" -> Complexity.ONE;
                case "keySet", "values", "entrySet", "toString", "equals" -> Complexity.N;
                default -> null;
            };
        }
        if (TREE_TYPES.contains(type) || type.equals("PriorityQueue")) {
            return switch (method) {
                case "get", "put", "remove", "contains", "containsKey", "add", "offer", "poll" ->
                        Complexity.LOG;
                case "firstKey", "lastKey", "peek", "first", "last" -> Complexity.ONE;
                default -> null;
            };
        }
        if (BUILDER_TYPES.contains(type)) {
            return switch (method) {
                case "append", "length", "charAt", "setLength" -> Complexity.ONE; // amortised
                case "toString", "substring", "insert", "delete", "reverse", "indexOf" -> Complexity.N;
                default -> null;
            };
        }
        if (type.equals("String")) {
            return switch (method) {
                case "length", "charAt", "isEmpty", "isBlank" -> Complexity.ONE;
                case "substring", "indexOf", "lastIndexOf", "contains", "equals", "compareTo",
                     "toCharArray", "split", "replace", "replaceAll", "trim", "strip",
                     "toLowerCase", "toUpperCase", "concat", "repeat", "startsWith",
                     "endsWith", "toString" -> Complexity.N;
                default -> null;
            };
        }
        if (QUEUE_TYPES.contains(type)) {
            return switch (method) {
                case "offer", "poll", "peek", "push", "pop", "add", "remove", "isEmpty", "size" ->
                        Complexity.ONE;
                case "contains" -> Complexity.N;
                default -> null;
            };
        }
        if (LIST_TYPES.contains(type)) {
            return switch (method) {
                case "contains", "indexOf", "lastIndexOf", "remove", "toString", "equals",
                     "subList", "toArray", "forEach", "stream" -> Complexity.N;
                case "add", "get", "set", "size", "isEmpty", "iterator" ->
                        type.equals("LinkedList") && method.equals("get")
                                ? Complexity.N : Complexity.ONE;
                default -> null;
            };
        }

        // Receiver type unknown: only answer where the name alone is decisive.
        return switch (method) {
            case "toCharArray", "split" -> Complexity.N;
            default -> null;
        };
    }

    /** Extra space a known call needs, e.g. the sort call stack. */
    static Complexity space(String receiverType, String method) {
        if (method.equals("sort") || method.equals("parallelSort")) {
            return Complexity.LOG;
        }
        if (method.equals("toCharArray") || method.equals("split") || method.equals("collect")
                || method.equals("toList") || method.equals("toArray")) {
            return Complexity.N;
        }
        return Complexity.ONE;
    }
}
