# Complexity Analyzer

Paste Java code, get its time and space complexity — with the reasoning,
line by line.

**Live:** https://complexity-analyzer-rr2k.onrender.com (free tier, first load can take ~30s to wake)

Built with Spring Boot 3 and Java 21. The analysis runs on a real AST
(JavaParser), not regex and not an LLM, so every verdict can be traced back
to the loop bound, call, or allocation that decided it.

## How it works

1. **Parse.** A full class, a bare method, or bare statements are all
   accepted. The code is parsed into an AST; invalid Java is rejected with
   the parser's message.
2. **Loops.** Each loop is classified from its bound and its update:
   `i < n, i++` is O(n), `i *= 2` is O(log n), `i * i < n` is O(√n),
   a constant bound is O(1), a triangular inner loop is still O(n).
   Nested loops multiply; sequential blocks take the maximum.
   While loops are recognised by pattern: binary search (midpoint),
   Euclid (remainder), queue/stack drain, linked-list walk, two pointers.
3. **Known calls.** JDK calls carry their real cost, decided by the
   receiver's declared type: `Arrays.sort` is O(n log n),
   `List.contains` is O(n) but `HashSet.contains` is O(1),
   `PriorityQueue.offer` is O(log n), string concatenation in a loop
   is O(n) per append.
4. **Recursion.** The call graph finds self and mutual recursion.
   Recursive calls are counted per execution path (two calls in different
   `return` branches count once; two in sequence count twice), and the
   argument shrink is read off the call site (`n - 1` vs `n / 2` vs a
   pivot split). The recurrence is then solved with the Master theorem,
   so merge sort reads `T(n) = 2T(n/2) + O(n)` → O(n log n), naive
   Fibonacci reads `T(n) = 2T(n-1) + O(1)` → O(2^n), and memoised
   Fibonacci is recognised as O(n) states.
5. **Space.** Allocation sizes from the AST (`new int[n][n]` is O(n^2),
   `new int[26]` is O(1)), growable collections, and recursion stack depth.

Anything the analyzer cannot know — an unknown method call, a
data-dependent loop condition — is reported under **Assumptions** with the
guess that was made, and the confidence drops. It never silently guesses.

## Accuracy

`CorpusTest` runs 52 known algorithms (sorts, searches, DP, graph
traversal, string algorithms) against their textbook complexity:

```
Accuracy: 48/52 = 92.3%
```

The four misses are documented in the test, not hidden. All four are
amortised patterns where a static loop count overestimates because the
inner loop's total work across the whole run is bounded:

| algorithm | actual | reported | why |
|---|---|---|---|
| sliding window | O(n) | O(n^2) | left pointer only moves forward |
| monotonic stack | O(n) | O(n^2) | each element is pushed/popped once |
| counting sort | O(n) | O(n^2) | inner loop runs n times in total |
| sieve of Eratosthenes | O(n log log n) | O(n^1.5) | harmonic series, not a product |

Run it yourself:

```bash
mvn test -Dtest=CorpusTest
```

## Known limits

- **One size variable.** Everything scales with a single `n`. A loop over
  `m` inside a loop over `n` reads as O(n^2), not O(n·m).
- **No amortised analysis** (see the misses above).
- **Unknown calls are assumed O(1)** and flagged. If your helper scans its
  input, the real cost is higher.
- **Data-dependent loops** (`while (x > 0) x = f(x)`) are assumed O(n)
  and flagged with low confidence.
- **Quicksort-style partition recursion** is reported as the average case
  O(n log n) with a worst-case warning.
- **Backtracking** (recursive call inside a loop that revisits choices,
  e.g. permutations) is reported as O(n) traversal with a warning that it
  can be O(n!).
- Growable collections (`new ArrayList<>()`, `new HashMap<>()`) are counted
  as O(n) space, since they can grow with the input.

## Run locally

```bash
mvn spring-boot:run
# http://localhost:8080
```

Or with Docker:

```bash
docker build -t complexity-analyzer .
docker run -p 8080:8080 complexity-analyzer
```

## API

```bash
curl -X POST localhost:8080/api/analyze \
  -H 'Content-Type: application/json' \
  -d '{"code": "long fib(int n) { if (n <= 1) return n; return fib(n-1) + fib(n-2); }"}'
```

```json
{
  "time": "O(2^n)",
  "space": "O(n)",
  "confidence": "High",
  "methods": [ { "name": "fib", "time": "O(2^n)", "space": "O(n)",
                 "recursive": true, "recurrence": "T(n) = 2T(n-1) + O(1)",
                 "evidence": ["..."] } ],
  "evidence": ["recurrence: T(n) = 2T(n-1) + O(1)  →  O(2^n), call stack O(n)"],
  "warnings": []
}
```

## Stack

Java 21 · Spring Boot 3 · JavaParser · vanilla HTML/CSS/JS frontend
served from the same jar · JUnit 5
