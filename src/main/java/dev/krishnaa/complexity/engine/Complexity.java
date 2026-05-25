package dev.krishnaa.complexity.engine;

import java.util.Objects;

/**
 * One asymptotic term, e.g. n^2 log n or 2^n.
 *
 * <p>Kept as three numbers instead of a string so costs can be combined
 * properly: nested loops multiply (exponents add), sequential blocks take
 * the maximum, and an exponential always dominates a polynomial.
 */
public final class Complexity implements Comparable<Complexity> {

    public static final Complexity ONE = new Complexity(0, 0, 0);
    public static final Complexity LOG = new Complexity(0, 1, 0);
    public static final Complexity SQRT = new Complexity(0.5, 0, 0);
    public static final Complexity N = new Complexity(1, 0, 0);
    public static final Complexity N_LOG_N = new Complexity(1, 1, 0);
    public static final Complexity N2 = new Complexity(2, 0, 0);

    private final double poly;    // exponent of n: 0, 0.5, 1, 2, 3 ...
    private final int logPow;     // exponent of log n
    private final double expBase; // 0 = not exponential, otherwise base in base^n

    private Complexity(double poly, int logPow, double expBase) {
        this.poly = poly;
        this.logPow = logPow;
        this.expBase = expBase;
    }

    public static Complexity poly(double exponent) {
        return new Complexity(exponent, 0, 0);
    }

    public static Complexity of(double poly, int logPow) {
        return new Complexity(poly, logPow, 0);
    }

    public static Complexity exponential(double base) {
        return new Complexity(0, 0, base);
    }

    public double poly() {
        return poly;
    }

    public int logPow() {
        return logPow;
    }

    public boolean isExponential() {
        return expBase > 1;
    }

    public boolean isOne() {
        return equals(ONE);
    }

    /** Cost of running {@code this} work inside a loop that costs {@code other}. */
    public Complexity multiply(Complexity other) {
        if (isExponential() || other.isExponential()) {
            double base = Math.max(expBase, other.expBase);
            // n * 2^n is still reported as 2^n; the polynomial factor is absorbed.
            return new Complexity(0, 0, base);
        }
        return new Complexity(poly + other.poly, logPow + other.logPow, 0);
    }

    public static Complexity max(Complexity a, Complexity b) {
        return a.compareTo(b) >= 0 ? a : b;
    }

    @Override
    public int compareTo(Complexity other) {
        if (isExponential() != other.isExponential()) {
            return isExponential() ? 1 : -1;
        }
        if (isExponential()) {
            return Double.compare(expBase, other.expBase);
        }
        if (Math.abs(poly - other.poly) > 1e-9) {
            return Double.compare(poly, other.poly);
        }
        return Integer.compare(logPow, other.logPow);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof Complexity c)) return false;
        return Math.abs(poly - c.poly) < 1e-9 && logPow == c.logPow
                && Math.abs(expBase - c.expBase) < 1e-9;
    }

    @Override
    public int hashCode() {
        return Objects.hash(poly, logPow, expBase);
    }

    @Override
    public String toString() {
        if (isExponential()) {
            String base = expBase == Math.floor(expBase)
                    ? String.valueOf((long) expBase) : String.valueOf(expBase);
            return "O(" + base + "^n)";
        }
        if (isOne()) return "O(1)";

        StringBuilder sb = new StringBuilder("O(");
        boolean wrote = false;
        if (poly > 0) {
            if (poly == 0.5) {
                sb.append("√n");
            } else if (poly == 1) {
                sb.append("n");
            } else if (poly == Math.floor(poly)) {
                sb.append("n^").append((long) poly);
            } else {
                sb.append("n^").append(poly);
            }
            wrote = true;
        }
        if (logPow > 0) {
            if (wrote) sb.append(" ");
            sb.append(logPow == 1 ? "log n" : "log^" + logPow + " n");
        }
        return sb.append(")").toString();
    }
}
