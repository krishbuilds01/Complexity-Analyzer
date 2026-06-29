package dev.krishnaa.complexity;

import dev.krishnaa.complexity.engine.Analyzer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnalyzerTest {

    @Test
    void bareStatementsAreWrapped() {
        Analyzer.Result result = Analyzer.analyze("""
                for (int i = 0; i < n; i++)
                    for (int j = 0; j < n; j++)
                        System.out.println(i + j);
                """);
        assertEquals("O(n^2)", result.time());
    }

    @Test
    void unknownCallsAreFlaggedNotGuessed() {
        Analyzer.Result result = Analyzer.analyze("""
                void f(int[] a) {
                    for (int i = 0; i < a.length; i++)
                        helper(a, i);
                }
                """);
        assertEquals("O(n)", result.time());
        assertTrue(result.warnings().stream().anyMatch(w -> w.contains("helper")));
        assertEquals("Medium", result.confidence());
    }

    @Test
    void mutualRecursionIsDetected() {
        Analyzer.Result result = Analyzer.analyze("""
                boolean isEven(int n) {
                    if (n == 0) return true;
                    return isOdd(n - 1);
                }
                boolean isOdd(int n) {
                    if (n == 0) return false;
                    return isEven(n - 1);
                }
                """);
        assertEquals("O(n)", result.time());
    }

    @Test
    void invalidJavaThrows() {
        assertThrows(Analyzer.ParseException.class,
                () -> Analyzer.analyze("this is not java {{{"));
    }

    @Test
    void evidenceNamesTheDecidingLines() {
        Analyzer.Result result = Analyzer.analyze("""
                void f(int[] a) {
                    java.util.Arrays.sort(a);
                    for (int x : a) System.out.println(x);
                }
                """);
        assertEquals("O(n log n)", result.time());
        assertTrue(result.evidence().stream().anyMatch(e -> e.contains("sort")));
    }
}
