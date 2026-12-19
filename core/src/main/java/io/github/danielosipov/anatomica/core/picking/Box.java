package io.github.danielosipov.anatomica.core.picking;

/**
 * Axis-aligned box in a bone's local model-pixel space (the {@code CubeListBuilder}/Blockbench convention).
 */
public record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
    public Box {
        double[] all = {minX, minY, minZ, maxX, maxY, maxZ};
        for (double value : all) {
            if (!Double.isFinite(value)) {
                throw new IllegalArgumentException("Box bounds must be finite");
            }
        }
        if (minX > maxX || minY > maxY || minZ > maxZ) {
            throw new IllegalArgumentException("Box min must not exceed max");
        }
    }

    /** Box from a corner and a size that is greater than 0 on every axis. */
    public static Box fromSize(double x, double y, double z, double sizeX, double sizeY, double sizeZ) {
        if (!(sizeX > 0) || !(sizeY > 0) || !(sizeZ > 0)) {
            throw new IllegalArgumentException("size must be greater than 0 on every axis");
        }
        return new Box(x, y, z, x + sizeX, y + sizeY, z + sizeZ);
    }
}
