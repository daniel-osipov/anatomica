package io.github.danielosipov.anatomica.core.picking;

import java.util.Optional;

/**
 * Affine 3D transform (a 3×4 matrix: linear part plus translation), e.g. a posed bone's local → GUI-pixel matrix.
 */
public final class Affine {
    public static final Affine IDENTITY = rowMajor(
            1, 0, 0, 0,
            0, 1, 0, 0,
            0, 0, 1, 0);

    private final double[] m;

    private Affine(double[] m) {
        for (double value : m) {
            if (!Double.isFinite(value)) {
                throw new IllegalArgumentException("Transform entries must be finite");
            }
        }
        this.m = m;
    }

    /** The 12 entries row by row: {@code m00 m01 m02 m03, m10 … m13, m20 … m23}; column 3 is the translation. */
    public static Affine rowMajor(double... m) {
        if (m.length != 12) {
            throw new IllegalArgumentException("Expected 12 entries, got " + m.length);
        }
        return new Affine(m.clone());
    }

    /** From a column-major 4×4 matrix (OpenGL/JOML layout); the projective bottom row is ignored. */
    public static Affine fromColumnMajor(float[] m4) {
        if (m4.length != 16) {
            throw new IllegalArgumentException("Expected 16 entries, got " + m4.length);
        }
        return new Affine(new double[] {
                m4[0], m4[4], m4[8], m4[12],
                m4[1], m4[5], m4[9], m4[13],
                m4[2], m4[6], m4[10], m4[14]});
    }

    public double[] transformPoint(double x, double y, double z) {
        return new double[] {
                m[0] * x + m[1] * y + m[2] * z + m[3],
                m[4] * x + m[5] * y + m[6] * z + m[7],
                m[8] * x + m[9] * y + m[10] * z + m[11]};
    }

    public double[] transformDirection(double x, double y, double z) {
        return new double[] {
                m[0] * x + m[1] * y + m[2] * z,
                m[4] * x + m[5] * y + m[6] * z,
                m[8] * x + m[9] * y + m[10] * z};
    }

    /** The inverse transform, or empty when the linear part is singular (e.g. a bone scaled to 0). */
    public Optional<Affine> inverse() {
        double c00 = m[5] * m[10] - m[6] * m[9];
        double c01 = m[2] * m[9] - m[1] * m[10];
        double c02 = m[1] * m[6] - m[2] * m[5];
        double det = m[0] * c00 + m[4] * c01 + m[8] * c02;
        if (det == 0 || !Double.isFinite(det)) {
            return Optional.empty();
        }
        double[] i = new double[12];
        i[0] = c00 / det;
        i[1] = c01 / det;
        i[2] = c02 / det;
        i[4] = (m[6] * m[8] - m[4] * m[10]) / det;
        i[5] = (m[0] * m[10] - m[2] * m[8]) / det;
        i[6] = (m[2] * m[4] - m[0] * m[6]) / det;
        i[8] = (m[4] * m[9] - m[5] * m[8]) / det;
        i[9] = (m[1] * m[8] - m[0] * m[9]) / det;
        i[10] = (m[0] * m[5] - m[1] * m[4]) / det;
        for (int row = 0; row < 3; row++) {
            int r = row * 4;
            i[r + 3] = -(i[r] * m[3] + i[r + 1] * m[7] + i[r + 2] * m[11]);
        }
        return Optional.of(new Affine(i));
    }
}
