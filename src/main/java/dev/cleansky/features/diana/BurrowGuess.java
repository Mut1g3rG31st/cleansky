package dev.cleansky.features.diana;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Where the spade's particle trail leads. The trail is the start of a cubic curve through equally spaced points; how far
 * it goes follows from the pitch it starts with (relation documented by SkyHanni). No Minecraft state, so it can be
 * tested on its own.
 */
final class BurrowGuess {
    private static final int TERMS = 4;
    private static final double MAX_GAP = 3;
    private static final double SAME = 0.01;

    private final List<Vec3> points = new ArrayList<>();

    void reset() {
        points.clear();
    }

    int size() {
        return points.size();
    }

    /** False if the point doesn't belong to the trail (too far from the last one, or repeated). */
    boolean add(Vec3 p) {
        if (!points.isEmpty() && points.get(points.size() - 1).distanceTo(p) > MAX_GAP
                || points.stream().anyMatch(o -> o.distanceTo(p) < SAME)) {
            return false;
        }
        points.add(p);
        return true;
    }

    /** End of the curve, or null while there are too few points. */
    Vec3 solve() {
        if (points.size() < TERMS) {
            return null;
        }
        double[] x = fit(points.stream().mapToDouble(p -> p.x).toArray());
        double[] y = fit(points.stream().mapToDouble(p -> p.y).toArray());
        double[] z = fit(points.stream().mapToDouble(p -> p.z).toArray());
        if (x == null || y == null || z == null) {
            return null;
        }
        Vec3 start = new Vec3(x[1], y[1], z[1]);
        double speed = start.length();
        if (speed < 1.0E-6) {
            return null;
        }
        double t = 3 * Math.sqrt(24 * Math.sin(viewPitch(start) - Math.PI) + 25) / speed;
        Vec3 end = new Vec3(at(x, t), at(y, t), at(z, t));
        return Double.isFinite(end.x) && Double.isFinite(end.y) && Double.isFinite(end.z) ? end : null;
    }

    private static double at(double[] c, double t) {
        return ((c[3] * t + c[2]) * t + c[1]) * t + c[0];
    }

    /** The server bends the start down: visible pitch = atan2(sin(p) - 0.75, cos(p)). Rises with p, so halving finds p. */
    private static double viewPitch(Vec3 direction) {
        double seen = -Math.atan2(direction.y, Math.hypot(direction.x, direction.z));
        double low = -Math.PI / 2;
        double high = Math.PI / 2;
        for (int i = 0; i < 60; i++) {
            double mid = (low + high) / 2;
            if (Math.atan2(Math.sin(mid) - 0.75, Math.cos(mid)) < seen) {
                low = mid;
            } else {
                high = mid;
            }
        }
        return (low + high) / 2;
    }

    /** Least-squares cubic through (0, v[0]), (1, v[1]) ..., coefficients from low to high; null if not solvable. */
    private static double[] fit(double[] v) {
        double[][] m = new double[TERMS][TERMS + 1];
        for (int i = 0; i < v.length; i++) {
            for (int r = 0; r < TERMS; r++) {
                for (int c = 0; c < TERMS; c++) {
                    m[r][c] += Math.pow(i, r + c);
                }
                m[r][TERMS] += Math.pow(i, r) * v[i];
            }
        }
        for (int col = 0; col < TERMS; col++) {
            int pivot = col;
            for (int r = col + 1; r < TERMS; r++) {
                if (Math.abs(m[r][col]) > Math.abs(m[pivot][col])) {
                    pivot = r;
                }
            }
            double[] swap = m[col];
            m[col] = m[pivot];
            m[pivot] = swap;
            if (Math.abs(m[col][col]) < 1.0E-9) {
                return null;
            }
            for (int r = 0; r < TERMS; r++) {
                if (r != col) {
                    double f = m[r][col] / m[col][col];
                    for (int c = col; c <= TERMS; c++) {
                        m[r][c] -= f * m[col][c];
                    }
                }
            }
        }
        double[] out = new double[TERMS];
        for (int i = 0; i < TERMS; i++) {
            out[i] = m[i][TERMS] / m[i][i];
        }
        return out;
    }
}
