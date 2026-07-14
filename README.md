# Complexity Analyzer

Static time and space complexity analysis for Java code, built on a real
AST — not regex, not an LLM. Paste a method or a full class and get the
verdict with the reasoning, line by line.

**Live demo:** https://bigoanalyzer.vercel.app
(frontend on Vercel, Spring Boot backend on Render free tier — the first
analysis after idle can take ~50s while the backend wakes)

![Complexity Analyzer](docs/screenshot.png)

## Features

- **Loop analysis from bound and update** — `i < n, i++` is O(n),
  `i *= 2` is O(log n), `i * i < n` is O(√n), a constant bound is O(1),
  a triangular inner loop is still O(n). Nested loops multiply,
  sequential blocks take the maximum.
- **While-loop patterns** — binary search (midpoint), Euclid's algorithm
  (remainder), queue/stack drain, linked-list walk, two pointers.
- **Known JDK call costs, by receiver type** — `Arrays.sort` is
  O(n log n), `List.contains` is O(n) but `HashSet.contains` is O(1),
  `PriorityQueue.offer` is O(log n), string concatenation in a loop is
  O(n) per append.
- **Recursion via the call graph** — self and mutual recursion, recursive
  calls counted per execution path (two calls in different `return`
  branches count once; two in sequence count twice), argument shrink read
  from the call site (`n - 1` vs `n / 2` vs a pivot split), recurrence
  solved with the Master theorem. Merge sort reads
  `T(n) = 2T(n/2) + O(n)` → O(n log n); naive Fibonacci reads
  `T(n) = 2T(n-1) + O(1)` → O(2^n); memoised Fibonacci is recognised as
  O(n) states.
- **Space analysis** — allocation sizes from the AST (`new int[n][n]` is
  O(n^2), `new int[26]` is O(1)), growable collections, and recursion
  stack depth.
- **Honest uncertainty** — unknown method calls and data-dependent loops
  are reported under *Assumptions* with the guess that was made, and the
  confidence drops. Nothing is silently guessed.
- **Flexible input** — a full class, a bare method, or bare statements.

## Accuracy

`CorpusTest` runs 52 known algorithms — sorts, searches, dynamic
programming, graph traversal, string algorithms — against their textbook
time and space complexity:

```
Accuracy: 48/52 = 92.3%
```

The four misses are documented in the test, not hidden. All four are
amortised patterns where a static loop count overestimates, because the
inner loop's total work across the whole run is bounded:

| Algorithm | Actual | Reported | Why |
|---|---|---|---|
| Sliding window | O(n) | O(n^2) | Left pointer only moves forward |
| Monotonic stack | O(n) | O(n^2) | Each element is pushed/popped once |
| Counting sort | O(n) | O(n^2) | Inner loop runs n times in total |
| Sieve of Eratosthenes | O(n log log n) | O(n^1.5) | Harmonic series, not a product |

```bash
mvn test -Dtest=CorpusTest   # prints the full table
mvn test                     # corpus + unit + API tests
```

## How it works

```
Java source
    │
    ▼
JavaParser AST ──► call graph ──► per-method analysis
                                      │
              ┌───────────────────────┼────────────────────────┐
              ▼                       ▼                        ▼
       loop classification     known JDK call costs     recursion solver
       (bound + update)        (by receiver type)       (Master theorem)
              └───────────────────────┼────────────────────────┘
                                      ▼
                    time, space, evidence, warnings
```

Costs are kept as an algebraic term (polynomial exponent, log power,
exponential base) instead of strings, so they combine correctly:
multiplication for nesting, maximum for sequencing, exponentials dominate
polynomials.

## API

```bash
curl -X POST https://bigoanalyzer.vercel.app/api/analyze \
  -H 'Content-Type: application/json' \
  -d '{"code": "long fib(int n) { if (n <= 1) return n; return fib(n-1) + fib(n-2); }"}'
```

```json
{
  "time": "O(2^n)",
  "space": "O(n)",
  "confidence": "High",
  "methods": [{
    "name": "fib",
    "time": "O(2^n)",
    "space": "O(n)",
    "recursive": true,
    "recurrence": "T(n) = 2T(n-1) + O(1)",
    "evidence": ["recurrence: T(n) = 2T(n-1) + O(1)  →  O(2^n), call stack O(n)"]
  }],
  "evidence": ["recurrence: T(n) = 2T(n-1) + O(1)  →  O(2^n), call stack O(n)"],
  "warnings": []
}
```

| Endpoint | Description |
|---|---|
| `POST /api/analyze` | Analyse Java code (`{"code": "..."}`, max 50,000 chars) |
| `GET /api/health` | Health check |

## Run locally

Requires Java 21 and Maven.

```bash
mvn spring-boot:run
# http://localhost:8080
```

Or with Docker:

```bash
docker build -t complexity-analyzer .
docker run -p 8080:8080 complexity-analyzer
```

## Deployment

- **Frontend** — static HTML/CSS/JS in `src/main/resources/static`,
  served by Vercel (`vercel.json` points the output directory there and
  rewrites `/api/*` to the backend).
- **Backend** — Spring Boot fat jar in a Docker image (`Dockerfile`),
  deployed on Render's free tier from `render.yaml`. The same jar also
  serves the frontend, so it runs standalone anywhere.

## Project structure

```
src/main/java/dev/krishnaa/complexity/
├── ComplexityAnalyzerApplication.java
├── api/
│   └── AnalyzeController.java      REST endpoints
└── engine/
    ├── Analyzer.java               AST walk, loops, recursion, space
    ├── Complexity.java             asymptotic term algebra
    └── KnownCalls.java             JDK call cost table
src/main/resources/static/          frontend (vanilla HTML/CSS/JS)
src/test/java/dev/krishnaa/complexity/
├── CorpusTest.java                 52-algorithm accuracy corpus
├── AnalyzerTest.java               engine behaviour
└── AnalyzeControllerTest.java      API tests
```

## Known limits

- **One size variable.** Everything scales with a single `n`; a loop over
  `m` inside a loop over `n` reads as O(n^2), not O(n·m).
- **No amortised analysis** — see the four corpus misses above.
- **Unknown calls are assumed O(1)** and flagged. If a helper scans its
  input, the real cost is higher.
- **Data-dependent loops** are assumed O(n) and flagged with low
  confidence.
- **Partition recursion** (quicksort) is reported as the average case
  O(n log n) with a worst-case warning.
- **Backtracking** (recursive call inside a loop that revisits choices,
  e.g. permutations) is reported as O(n) traversal with a warning that it
  can be O(n!).
- Growable collections (`new ArrayList<>()`, `new HashMap<>()`) count as
  O(n) space, since they can grow with the input.

## Tech stack

Java 21 · Spring Boot 3 · JavaParser · JUnit 5 · vanilla HTML/CSS/JS ·
Docker · Vercel · Render
