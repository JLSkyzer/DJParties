package fr.killian.djparties.block;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Formes d'un bloc dessine face au NORD (avant a z = 0), tournees selon l'orientation. */
final class RegieShapes {
    static VoxelShape[] horizontal(double x1, double y1, double z1, double x2, double y2, double z2) {
        VoxelShape[] shapes = new VoxelShape[4];
        for (Direction d : Direction.Plane.HORIZONTAL) {
            double[] b = switch (d) {
                case EAST -> new double[]{16 - z2, y1, x1, 16 - z1, y2, x2};
                case SOUTH -> new double[]{16 - x2, y1, 16 - z2, 16 - x1, y2, 16 - z1};
                case WEST -> new double[]{z1, y1, 16 - x2, z2, y2, 16 - x1};
                default -> new double[]{x1, y1, z1, x2, y2, z2};
            };
            shapes[d.get2DDataValue()] = Block.box(b[0], b[1], b[2], b[3], b[4], b[5]);
        }
        return shapes;
    }

    private RegieShapes() {}
}
