package dev.krishnaa.complexity;

import dev.krishnaa.complexity.engine.Analyzer;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Accuracy corpus: known algorithms with their textbook complexity.
 * The test prints every verdict and fails if a case that used to pass
 * regresses. Four cases are documented misses — amortised patterns
 * (sliding window, monotonic stack, sieve) where a static loop count
 * overestimates; they stay in the corpus so the accuracy number is honest.
 */
class CorpusTest {

    record Case(String name, String code, String time, String space) {
    }

    private static final Set<String> KNOWN_MISSES =
            Set.of("sliding window", "monotonic stack", "sieve of eratosthenes", "counting sort");

    private static Case c(String name, String time, String space, String code) {
        return new Case(name, code, time, space);
    }

    private static final List<Case> CASES = List.of(
            c("constant", "O(1)", "O(1)", """
                    int add(int a, int b) { return a + b; }"""),
            c("constant loop", "O(1)", "O(1)", """
                    int letters() {
                        int count = 0;
                        for (int i = 0; i < 26; i++) count++;
                        return count;
                    }"""),
            c("linear scan", "O(n)", "O(1)", """
                    int sum(int[] a) {
                        int s = 0;
                        for (int i = 0; i < a.length; i++) s += a[i];
                        return s;
                    }"""),
            c("for each", "O(n)", "O(1)", """
                    int max(int[] a) {
                        int m = a[0];
                        for (int x : a) if (x > m) m = x;
                        return m;
                    }"""),
            c("nested pairs", "O(n^2)", "O(1)", """
                    int pairs(int[] a) {
                        int count = 0;
                        for (int i = 0; i < a.length; i++)
                            for (int j = 0; j < a.length; j++)
                                if (a[i] == a[j]) count++;
                        return count;
                    }"""),
            c("triangular loop", "O(n^2)", "O(1)", """
                    void printPairs(int n) {
                        for (int i = 0; i < n; i++)
                            for (int j = 0; j < i; j++)
                                System.out.println(i + " " + j);
                    }"""),
            c("matrix multiply", "O(n^3)", "O(1)", """
                    void multiply(int[][] a, int[][] b, int[][] out) {
                        int n = a.length;
                        for (int i = 0; i < n; i++)
                            for (int j = 0; j < n; j++)
                                for (int k = 0; k < n; k++)
                                    out[i][j] += a[i][k] * b[k][j];
                    }"""),
            c("halving loop", "O(log n)", "O(1)", """
                    int digits(int n) {
                        int d = 0;
                        while (n > 0) { n /= 10; d++; }
                        return d;
                    }"""),
            c("doubling loop", "O(log n)", "O(1)", """
                    int doublings(int n) {
                        int count = 0;
                        for (int i = 1; i < n; i *= 2) count++;
                        return count;
                    }"""),
            c("sqrt loop", "O(√n)", "O(1)", """
                    boolean isPrime(int n) {
                        for (int i = 2; i * i <= n; i++)
                            if (n % i == 0) return false;
                        return true;
                    }"""),
            c("linear with log inner", "O(n log n)", "O(1)", """
                    void f(int n) {
                        for (int i = 0; i < n; i++)
                            for (int j = 1; j < n; j *= 2)
                                System.out.println(i + j);
                    }"""),
            c("binary search iterative", "O(log n)", "O(1)", """
                    int search(int[] a, int target) {
                        int lo = 0, hi = a.length - 1;
                        while (lo <= hi) {
                            int mid = lo + (hi - lo) / 2;
                            if (a[mid] == target) return mid;
                            if (a[mid] < target) lo = mid + 1;
                            else hi = mid - 1;
                        }
                        return -1;
                    }"""),
            c("binary search recursive", "O(log n)", "O(log n)", """
                    int search(int[] a, int lo, int hi, int target) {
                        if (lo > hi) return -1;
                        int mid = (lo + hi) / 2;
                        if (a[mid] == target) return mid;
                        if (a[mid] < target) return search(a, mid + 1, hi, target);
                        return search(a, lo, mid - 1, target);
                    }"""),
            c("bubble sort", "O(n^2)", "O(1)", """
                    void bubbleSort(int[] a) {
                        for (int i = 0; i < a.length; i++)
                            for (int j = 0; j < a.length - i - 1; j++)
                                if (a[j] > a[j + 1]) {
                                    int t = a[j]; a[j] = a[j + 1]; a[j + 1] = t;
                                }
                    }"""),
            c("insertion sort", "O(n^2)", "O(1)", """
                    void insertionSort(int[] a) {
                        for (int i = 1; i < a.length; i++) {
                            int key = a[i], j = i - 1;
                            while (j >= 0 && a[j] > key) { a[j + 1] = a[j]; j--; }
                            a[j + 1] = key;
                        }
                    }"""),
            c("selection sort", "O(n^2)", "O(1)", """
                    void selectionSort(int[] a) {
                        for (int i = 0; i < a.length; i++) {
                            int min = i;
                            for (int j = i + 1; j < a.length; j++)
                                if (a[j] < a[min]) min = j;
                            int t = a[i]; a[i] = a[min]; a[min] = t;
                        }
                    }"""),
            c("merge sort", "O(n log n)", "O(n)", """
                    void sort(int[] a, int lo, int hi) {
                        if (lo >= hi) return;
                        int mid = (lo + hi) / 2;
                        sort(a, lo, mid);
                        sort(a, mid + 1, hi);
                        merge(a, lo, mid, hi);
                    }
                    void merge(int[] a, int lo, int mid, int hi) {
                        int[] tmp = new int[hi - lo + 1];
                        int i = lo, j = mid + 1, k = 0;
                        while (i <= mid && j <= hi)
                            tmp[k++] = a[i] <= a[j] ? a[i++] : a[j++];
                        while (i <= mid) tmp[k++] = a[i++];
                        while (j <= hi) tmp[k++] = a[j++];
                        for (int t = 0; t < tmp.length; t++) a[lo + t] = tmp[t];
                    }"""),
            c("quick sort", "O(n log n)", "O(log n)", """
                    void quickSort(int[] a, int lo, int hi) {
                        if (lo >= hi) return;
                        int p = partition(a, lo, hi);
                        quickSort(a, lo, p - 1);
                        quickSort(a, p + 1, hi);
                    }
                    int partition(int[] a, int lo, int hi) {
                        int pivot = a[hi], i = lo;
                        for (int j = lo; j < hi; j++)
                            if (a[j] < pivot) {
                                int t = a[i]; a[i] = a[j]; a[j] = t; i++;
                            }
                        int t = a[i]; a[i] = a[hi]; a[hi] = t;
                        return i;
                    }"""),
            c("library sort", "O(n log n)", "O(log n)", """
                    void sortIt(int[] a) { java.util.Arrays.sort(a); }"""),
            c("sort then scan", "O(n log n)", null, """
                    boolean hasDuplicate(int[] a) {
                        java.util.Arrays.sort(a);
                        for (int i = 1; i < a.length; i++)
                            if (a[i] == a[i - 1]) return true;
                        return false;
                    }"""),
            c("sort inside loop", "O(n^2 log n)", null, """
                    void f(int[][] rows) {
                        for (int i = 0; i < rows.length; i++)
                            java.util.Arrays.sort(rows[i]);
                    }"""),
            c("two sum brute force", "O(n^2)", "O(1)", """
                    int[] twoSum(int[] nums, int target) {
                        for (int i = 0; i < nums.length; i++)
                            for (int j = i + 1; j < nums.length; j++)
                                if (nums[i] + nums[j] == target) return new int[] { i, j };
                        return new int[0];
                    }"""),
            c("two sum hash map", "O(n)", "O(n)", """
                    int[] twoSum(int[] nums, int target) {
                        java.util.Map<Integer, Integer> seen = new java.util.HashMap<>();
                        for (int i = 0; i < nums.length; i++) {
                            int need = target - nums[i];
                            if (seen.containsKey(need))
                                return new int[] { seen.get(need), i };
                            seen.put(nums[i], i);
                        }
                        return new int[0];
                    }"""),
            c("contains duplicate hash set", "O(n)", "O(n)", """
                    boolean hasDuplicate(int[] a) {
                        java.util.Set<Integer> seen = new java.util.HashSet<>();
                        for (int x : a) {
                            if (seen.contains(x)) return true;
                            seen.add(x);
                        }
                        return false;
                    }"""),
            c("list contains in loop", "O(n^2)", "O(n)", """
                    boolean hasDuplicate(java.util.List<Integer> list) {
                        java.util.List<Integer> seen = new java.util.ArrayList<>();
                        for (int x : list) {
                            if (seen.contains(x)) return true;
                            seen.add(x);
                        }
                        return false;
                    }"""),
            c("factorial recursive", "O(n)", "O(n)", """
                    long factorial(int n) {
                        if (n <= 1) return 1;
                        return n * factorial(n - 1);
                    }"""),
            c("fibonacci naive", "O(2^n)", "O(n)", """
                    long fib(int n) {
                        if (n <= 1) return n;
                        return fib(n - 1) + fib(n - 2);
                    }"""),
            c("fibonacci memoised", "O(n)", "O(n)", """
                    long fib(int n, long[] memo) {
                        if (n <= 1) return n;
                        if (memo[n] != 0) return memo[n];
                        memo[n] = fib(n - 1, memo) + fib(n - 2, memo);
                        return memo[n];
                    }"""),
            c("tower of hanoi", "O(2^n)", "O(n)", """
                    void hanoi(int n, char from, char to, char aux) {
                        if (n == 0) return;
                        hanoi(n - 1, from, aux, to);
                        System.out.println(from + " -> " + to);
                        hanoi(n - 1, aux, to, from);
                    }"""),
            c("fast power recursive", "O(log n)", "O(log n)", """
                    long power(long x, int n) {
                        if (n == 0) return 1;
                        long half = power(x, n / 2);
                        return n % 2 == 0 ? half * half : half * half * x;
                    }"""),
            c("gcd euclid", "O(log n)", "O(1)", """
                    int gcd(int a, int b) {
                        while (b != 0) {
                            int t = a % b;
                            a = b;
                            b = t;
                        }
                        return a;
                    }"""),
            c("recursion with linear work", "O(n^2)", "O(n)", """
                    void printTriangle(int n) {
                        if (n == 0) return;
                        for (int i = 0; i < n; i++) System.out.print("*");
                        System.out.println();
                        printTriangle(n - 1);
                    }"""),
            c("subsets recursion", "O(2^n)", "O(n)", """
                    void subsets(int[] a, int index, java.util.List<Integer> cur) {
                        if (index == a.length) {
                            System.out.println(cur);
                            return;
                        }
                        subsets(a, index + 1, cur);
                        cur.add(a[index]);
                        subsets(a, index + 1, cur);
                        cur.remove(cur.size() - 1);
                    }"""),
            c("tree inorder", "O(n)", "O(n)", """
                    class Solution {
                        static class Node { int val; Node left, right; }
                        void inorder(Node root) {
                            if (root == null) return;
                            inorder(root.left);
                            System.out.println(root.val);
                            inorder(root.right);
                        }
                    }"""),
            c("bfs adjacency list", "O(n)", "O(n)", """
                    void bfs(java.util.List<java.util.List<Integer>> adj, int start) {
                        boolean[] visited = new boolean[adj.size()];
                        java.util.Queue<Integer> queue = new java.util.ArrayDeque<>();
                        queue.offer(start);
                        visited[start] = true;
                        while (!queue.isEmpty()) {
                            int u = queue.poll();
                            for (int v : adj.get(u)) {
                                if (!visited[v]) {
                                    visited[v] = true;
                                    queue.offer(v);
                                }
                            }
                        }
                    }"""),
            c("knapsack dp", "O(n^2)", "O(n^2)", """
                    int knapsack(int[] wt, int[] val, int cap) {
                        int n = wt.length;
                        int[][] dp = new int[n + 1][cap + 1];
                        for (int i = 1; i <= n; i++)
                            for (int w = 0; w <= cap; w++)
                                if (wt[i - 1] <= w)
                                    dp[i][w] = Math.max(dp[i - 1][w],
                                            val[i - 1] + dp[i - 1][w - wt[i - 1]]);
                                else
                                    dp[i][w] = dp[i - 1][w];
                        return dp[n][cap];
                    }"""),
            c("lcs dp", "O(n^2)", "O(n^2)", """
                    int lcs(String a, String b) {
                        int[][] dp = new int[a.length() + 1][b.length() + 1];
                        for (int i = 1; i <= a.length(); i++)
                            for (int j = 1; j <= b.length(); j++)
                                if (a.charAt(i - 1) == b.charAt(j - 1))
                                    dp[i][j] = dp[i - 1][j - 1] + 1;
                                else
                                    dp[i][j] = Math.max(dp[i - 1][j], dp[i][j - 1]);
                        return dp[a.length()][b.length()];
                    }"""),
            c("coin change dp", "O(n^2)", "O(n)", """
                    int coinChange(int[] coins, int amount) {
                        int[] dp = new int[amount + 1];
                        for (int i = 1; i <= amount; i++) {
                            dp[i] = amount + 1;
                            for (int coin : coins)
                                if (coin <= i)
                                    dp[i] = Math.min(dp[i], dp[i - coin] + 1);
                        }
                        return dp[amount];
                    }"""),
            c("prefix sum", "O(n)", "O(n)", """
                    int[] prefix(int[] a) {
                        int[] out = new int[a.length + 1];
                        for (int i = 0; i < a.length; i++)
                            out[i + 1] = out[i] + a[i];
                        return out;
                    }"""),
            c("kadane", "O(n)", "O(1)", """
                    int maxSubarray(int[] a) {
                        int best = a[0], cur = a[0];
                        for (int i = 1; i < a.length; i++) {
                            cur = Math.max(a[i], cur + a[i]);
                            best = Math.max(best, cur);
                        }
                        return best;
                    }"""),
            c("palindrome two pointers", "O(n)", "O(1)", """
                    boolean isPalindrome(String s) {
                        int lo = 0, hi = s.length() - 1;
                        while (lo < hi) {
                            if (s.charAt(lo) != s.charAt(hi)) return false;
                            lo++;
                            hi--;
                        }
                        return true;
                    }"""),
            c("string reverse builder", "O(n)", "O(n)", """
                    String reverse(String s) {
                        StringBuilder sb = new StringBuilder();
                        for (int i = s.length() - 1; i >= 0; i--)
                            sb.append(s.charAt(i));
                        return sb.toString();
                    }"""),
            c("string concat in loop", "O(n^2)", "O(n)", """
                    String joinAll(String[] parts) {
                        String s = "";
                        for (int i = 0; i < parts.length; i++)
                            s += parts[i];
                        return s;
                    }"""),
            c("anagram frequency", "O(n)", "O(1)", """
                    boolean isAnagram(String a, String b) {
                        int[] count = new int[26];
                        for (int i = 0; i < a.length(); i++) count[a.charAt(i) - 'a']++;
                        for (int i = 0; i < b.length(); i++) count[b.charAt(i) - 'a']--;
                        for (int v : count) if (v != 0) return false;
                        return true;
                    }"""),
            c("counting sort", "O(n)", "O(n)", """
                    void countingSort(int[] a, int max) {
                        int[] count = new int[max + 1];
                        for (int x : a) count[x]++;
                        int idx = 0;
                        for (int v = 0; v <= max; v++)
                            for (int k = 0; k < count[v]; k++)
                                a[idx++] = v;
                    }"""),
            c("linked list traversal", "O(n)", "O(1)", """
                    class Solution {
                        static class Node { int val; Node next; }
                        int length(Node head) {
                            int count = 0;
                            Node cur = head;
                            while (cur != null) {
                                count++;
                                cur = cur.next;
                            }
                            return count;
                        }
                    }"""),
            c("priority queue offers", "O(n log n)", "O(n)", """
                    int kthLargest(int[] a, int k) {
                        java.util.PriorityQueue<Integer> pq = new java.util.PriorityQueue<>();
                        for (int x : a) {
                            pq.offer(x);
                            if (pq.size() > k) pq.poll();
                        }
                        return pq.peek();
                    }"""),
            c("stream pipeline", "O(n)", "O(n)", """
                    java.util.List<Integer> doubled(java.util.List<Integer> list) {
                        return list.stream().map(x -> x * 2).toList();
                    }"""),
            c("matrix transpose alloc", "O(n^2)", "O(n^2)", """
                    int[][] transpose(int[][] a) {
                        int n = a.length;
                        int[][] out = new int[n][n];
                        for (int i = 0; i < n; i++)
                            for (int j = 0; j < n; j++)
                                out[j][i] = a[i][j];
                        return out;
                    }"""),
            c("sliding window", "O(n)", "O(1)", """
                    int longestSubarray(int[] a, int k) {
                        int left = 0, sum = 0, best = 0;
                        for (int right = 0; right < a.length; right++) {
                            sum += a[right];
                            while (sum > k) {
                                sum -= a[left];
                                left++;
                            }
                            best = Math.max(best, right - left + 1);
                        }
                        return best;
                    }"""),
            c("monotonic stack", "O(n)", "O(n)", """
                    int[] nextGreater(int[] a) {
                        int[] out = new int[a.length];
                        java.util.Deque<Integer> stack = new java.util.ArrayDeque<>();
                        for (int i = 0; i < a.length; i++) {
                            while (!stack.isEmpty() && a[stack.peek()] < a[i])
                                out[stack.pop()] = a[i];
                            stack.push(i);
                        }
                        return out;
                    }"""),
            c("sieve of eratosthenes", "O(n log log n)", "O(n)", """
                    boolean[] sieve(int n) {
                        boolean[] prime = new boolean[n + 1];
                        for (int i = 2; i <= n; i++) prime[i] = true;
                        for (int i = 2; i * i <= n; i++)
                            if (prime[i])
                                for (int j = i * i; j <= n; j += i)
                                    prime[j] = false;
                        return prime;
                    }""")
    );

    @Test
    void corpusAccuracy() {
        List<String> failures = new ArrayList<>();
        int passed = 0;
        System.out.printf("%-32s %-16s %-16s %s%n", "algorithm", "expected", "got", "");
        for (Case testCase : CASES) {
            Analyzer.Result result = Analyzer.analyze(testCase.code());
            boolean timeOk = result.time().equals(testCase.time());
            boolean spaceOk = testCase.space() == null || result.space().equals(testCase.space());
            boolean ok = timeOk && spaceOk;
            if (ok) passed++;
            System.out.printf("%-32s %-16s %-16s %s%n", testCase.name(),
                    testCase.time() + (testCase.space() == null ? "" : " / " + testCase.space()),
                    result.time() + " / " + result.space(),
                    ok ? "ok" : "MISS");
            if (!ok && !KNOWN_MISSES.contains(testCase.name())) {
                failures.add(testCase.name() + ": expected " + testCase.time()
                        + " / " + testCase.space() + " but got "
                        + result.time() + " / " + result.space());
            }
        }
        System.out.printf("%nAccuracy: %d/%d = %.1f%%%n",
                passed, CASES.size(), 100.0 * passed / CASES.size());
        assertTrue(failures.isEmpty(), "Regressions:\n" + String.join("\n", failures));
    }
}
