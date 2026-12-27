package dev.realm.frontier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;

import static net.minecraft.core.Direction.*;

/** Local coordinates. North is -Z. Missing positions are deliberately left empty. */
final class HarborDesign {
    private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();

    private void put(int x, int y, int z, BlockState state) {
        blocks.put(new BlockPos(x, y, z), state);
    }

    private void put(int x, int y, int z, Block block) {
        put(x, y, z, block.defaultBlockState());
    }

    private static BlockState face(Block block, Direction direction) {
        return block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, direction);
    }

    private static BlockState timber(Block block, Direction.Axis axis) {
        return block.defaultBlockState().setValue(BlockStateProperties.AXIS, axis);
    }

    private static BlockState barrel(Direction direction) {
        return Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, direction);
    }

    private static BlockState brace(Block stairs, Direction direction) {
        return face(stairs, direction).setValue(BlockStateProperties.HALF, Half.TOP);
    }

    private Map<BlockPos, BlockState> finish() {
        var result = new LinkedHashMap<BlockPos, BlockState>();
        blocks.keySet().stream().sorted(Comparator.<BlockPos>comparingInt(BlockPos::getY)
                .thenComparingInt(BlockPos::getZ).thenComparingInt(BlockPos::getX))
                .forEach(pos -> result.put(pos, blocks.get(pos)));
        return result;
    }

    static Map<BlockPos, BlockState> boat() {
        var d = new HarborDesign();
        // A stepped cutwater, broad cargo midsection and flat, twin-engine transom.
        int[] beam = {0, 1, 2, 2, 3, 3, 3, 3, 3, 3, 3, 3, 2};
        for (int i = 0; i < beam.length; i++) {
            int z = i - 7, w = beam[i];
            for (int x = -w; x <= w; x++) {
                if (Math.abs(x) == w || z == 5) {
                    d.put(x, 0, z, timber(Blocks.STRIPPED_SPRUCE_LOG, z == 5 ? Direction.Axis.X : Direction.Axis.Z));
                } else {
                    d.put(x, 0, z, x == 0 || z == -1 || z == 0 ? Blocks.BIRCH_PLANKS : Blocks.LIGHT_GRAY_WOOL);
                }
            }
        }
        d.put(0, 1, -7, Blocks.STRIPPED_ACACIA_LOG);
        d.put(0, 2, -7, Blocks.WARPED_SLAB);
        d.put(0, 1, -6, face(Blocks.BIRCH_STAIRS, NORTH));
        for (int side : new int[]{-1, 1}) {
            int rail = side * 3;
            Direction in = side < 0 ? EAST : WEST;
            d.put(side, 1, -6, Blocks.WARPED_PLANKS);
            d.put(2 * side, 1, -5, Blocks.STRIPPED_ACACIA_LOG);
            d.put(2 * side, 2, -5, Blocks.LANTERN);
            d.put(2 * side, 1, -4, face(Blocks.WARPED_STAIRS, NORTH));
            d.put(side, 1, -3, barrel(UP));
            // The paired boarding cuts line up with the light cross-deck at z=-1,0.
            for (int z : new int[]{-3, -2, 1, 2, 3, 4}) {
                d.put(rail, 1, z, z == -2 || z == 3 ? Blocks.WHITE_WOOL : Blocks.WARPED_SLAB);
            }
            for (int z : new int[]{1, 3}) {
                for (int y = 1; y <= 3; y++) d.put(2 * side, y, z, Blocks.SPRUCE_FENCE);
            }
            // Two open helm benches; a through aisle to both engine controls.
            d.put(side, 1, 3, face(Blocks.BIRCH_STAIRS, SOUTH));
            for (int z = 1; z <= 3; z++) {
                d.put(2 * side, 4, z, face(Blocks.WARPED_STAIRS, in));
                d.put(side, 4, z, Blocks.RED_WOOL);
                d.put(0, 4, z, Blocks.WHITE_WOOL);
            }
        }
        // No blocks above (0,0,0) or either machinery bay. The entire z=6 row is clear.
        return d.finish();
    }

    static Map<BlockPos, BlockState> quay() {
        var d = new HarborDesign();
        d.deck();
        d.warehouse();
        d.roof();
        d.loadingPorch();
        d.jibAndBeacons();
        return d.finish();
    }

    private void pile(int x, int z) {
        for (int y = -3; y <= 0; y++) put(x, y, z, Blocks.SPRUCE_LOG);
    }

    private void deck() {
        // The west side sits on shore. East of x=0 only piles and open frames touch the water.
        for (int x = -8; x <= 0; x++) {
            for (int z = -5; z <= 5; z++) {
                put(x, 0, z, Math.abs(z) >= 4 ? Blocks.STONE_BRICKS
                        : Math.abs(z) <= 1 ? Blocks.OAK_PLANKS : Blocks.SPRUCE_PLANKS);
            }
        }
        for (int x = 1; x <= 7; x++) {
            int w = x <= 2 ? 4 : x <= 4 ? 2 : 7;
            for (int z = -w; z <= w; z++) {
                if (Math.abs(z) == w || x == 7) {
                    put(x, 0, z, timber(Blocks.STRIPPED_SPRUCE_LOG, x == 7 ? Direction.Axis.Z : Direction.Axis.X));
                } else {
                    put(x, 0, z, z == -1 || z == 0 ? Blocks.BIRCH_PLANKS : Blocks.OAK_PLANKS);
                }
            }
        }
        for (int s : new int[]{-1, 1}) {
            int edge = s * 2;
            for (int x = 1; x <= 6; x++) put(x, -1, edge, timber(Blocks.SPRUCE_LOG, Direction.Axis.X));
            for (int x = 3; x <= 4; x++) put(x, 1, edge, Blocks.SPRUCE_FENCE);
            pile(2, 3 * s);
            for (int x : new int[]{5, 7}) {
                for (int z : new int[]{2, 7}) pile(x, z * s);
            }
            put(7, 1, edge, Blocks.STRIPPED_SPRUCE_LOG);
            put(7, 2, edge, Blocks.DARK_OAK_SLAB);
        }
        for (int z = -6; z <= 6; z++) {
            if (Math.abs(z) == 2) continue;
            for (int x : new int[]{5, 7}) put(x, -1, z, timber(Blocks.SPRUCE_LOG, Direction.Axis.Z));
        }
    }

    private void warehouse() {
        // Three-wide, level passage right through the building. Side bays flank the cart track.
        for (int s : new int[]{-1, 1}) {
            int z = s * 4;
            for (int x = -7; x <= 0; x++) {
                boolean post = x == -7 || x == -4 || x == 0;
                for (int y = 1; y <= 4; y++) {
                    boolean window = y == 2 || y == 3;
                    put(x, y, z, post ? Blocks.SPRUCE_LOG : window && x != -1
                            ? Blocks.LIGHT_BLUE_STAINED_GLASS : Blocks.BIRCH_PLANKS);
                }
                if (!post && x != -1) put(x, 1, 5 * s, Blocks.SPRUCE_SLAB);
                put(x, 5, z, timber(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.X));
            }
            for (int x : new int[]{-7, 0}) {
                for (int y = 1; y <= 4; y++) {
                    put(x, y, 2 * s, Blocks.STRIPPED_SPRUCE_LOG);
                    put(x, y, 3 * s, y == 2 || y == 3 ? Blocks.LIGHT_BLUE_STAINED_GLASS : Blocks.BIRCH_PLANKS);
                }
                put(x, 3, s, brace(Blocks.SPRUCE_STAIRS, s == 1 ? SOUTH : NORTH));
            }
            put(-8, 1, 2 * s, Blocks.STONE_BRICKS);
            put(-8, 2, 2 * s, Blocks.LANTERN);
            put(-5, 1, 3 * s, barrel(s == 1 ? NORTH : SOUTH));
            put(-4, 1, 3 * s, barrel(s == 1 ? NORTH : SOUTH));
            put(-5, 2, 3 * s, barrel(s == 1 ? NORTH : SOUTH));
        }
        // A walkable loft and fixed ladder on the inside face of the south post.
        for (int z = -3; z <= 3; z++) {
            for (int x : new int[]{-7, 0}) {
                put(x, 4, z, timber(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.Z));
                put(x, 5, z, timber(Blocks.SPRUCE_LOG, Direction.Axis.Z));
            }
            for (int x = -6; x <= -3; x++) put(x, 5, z, Blocks.OAK_PLANKS);
        }
        for (int y = 1; y <= 5; y++) {
            put(-3, y, 2, Blocks.SPRUCE_LOG);
            put(-2, y, 2, face(Blocks.LADDER, EAST));
        }
        for (int z = -2; z <= 1; z++) put(-3, 6, z, Blocks.SPRUCE_FENCE);
        put(-6, 6, -1, Blocks.CARTOGRAPHY_TABLE);
        put(-6, 7, -1, Blocks.LANTERN);
        put(-6, 6, 1, barrel(EAST));
        put(-1, 1, 3, Blocks.CRAFTING_TABLE);
        put(-1, 1, -3, barrel(UP));
        put(-1, 2, -3, Blocks.LANTERN);
        put(-6, 1, -2, Blocks.STRIPPED_OAK_LOG);
        put(-6, 2, -2, Blocks.LANTERN);
    }

    private void roof() {
        // Steep slate roof over a timber gable. The inverted inner courses close each diagonal.
        for (int x = -8; x <= 1; x++) {
            boolean verge = x == -8 || x == 1;
            put(x, 9, 0, timber(Blocks.SPRUCE_LOG, Direction.Axis.X));
            put(x, 10, 0, timber(Blocks.STRIPPED_WARPED_STEM, Direction.Axis.X));
            for (int z = -6; z <= 6; z++) {
                if (z == 0) continue;
                int y = 11 - Math.abs(z);
                Direction uphill = z < 0 ? SOUTH : NORTH;
                put(x, y, z, face(verge ? Blocks.WARPED_STAIRS : Blocks.DEEPSLATE_TILE_STAIRS, uphill));
                put(x, y - 1, z, brace(verge || y == 5 ? Blocks.SPRUCE_STAIRS
                        : Blocks.DEEPSLATE_TILE_STAIRS, uphill.getOpposite()));
            }
        }
        for (int x : new int[]{-7, 0}) {
            for (int z = -3; z <= 3; z++) {
                for (int y = 6; y <= Math.min(8, 9 - Math.abs(z)); y++) {
                    boolean light = Math.abs(z) == 1 && y < 8;
                    put(x, y, z, z == 0 || Math.abs(z) == 2 ? Blocks.STRIPPED_SPRUCE_LOG
                            : light ? Blocks.LIGHT_BLUE_STAINED_GLASS : Blocks.BIRCH_PLANKS);
                }
            }
        }
        // Red cardinal marks on a white life ring, visible through the rain from the channel.
        for (int z = -1; z <= 1; z++) {
            for (int y = 6; y <= 8; y++) {
                if (z == 0 && y == 7) put(1, y, z, Blocks.LANTERN);
                else put(1, y, z, z == 0 || y == 7 ? Blocks.RED_WOOL : Blocks.WHITE_WOOL);
            }
        }
    }

    private void loadingPorch() {
        for (int s : new int[]{-1, 1}) {
            int z = s * 3;
            for (int y = 1; y <= 3; y++) put(2, y, z, Blocks.STRIPPED_SPRUCE_LOG);
            put(2, 3, 2 * s, brace(Blocks.SPRUCE_STAIRS, s == 1 ? SOUTH : NORTH));
            put(1, 1, z, barrel(EAST));
            put(1, 2, z, Blocks.LANTERN);
        }
        for (int z = -3; z <= 3; z++) {
            Block stripe = z % 2 == 0 ? Blocks.WHITE_WOOL : Blocks.RED_WOOL;
            put(1, 5, z, stripe);
            put(2, 5, z, stripe);
            put(2, 4, z, timber(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.Z));
            put(3, 4, z, stripe);
        }
    }

    private void jibAndBeacons() {
        // North: a static timber hoist with a slung barrel and a lamp on the winch.
        pile(5, -5);
        for (int y = 1; y <= 6; y++) put(5, y, -5, Blocks.STRIPPED_SPRUCE_LOG);
        for (int x = 4; x <= 7; x++) put(x, 6, -5, timber(Blocks.SPRUCE_LOG, Direction.Axis.X));
        put(5, 7, -5, Blocks.WARPED_SLAB);
        put(4, 5, -5, Blocks.STRIPPED_OAK_LOG);
        put(6, 5, -5, brace(Blocks.SPRUCE_STAIRS, WEST));
        put(5, 1, -4, Blocks.OAK_PLANKS);
        put(5, 2, -4, barrel(SOUTH));
        put(5, 3, -4, Blocks.LANTERN);
        for (int y = 3; y <= 5; y++) put(7, y, -5, Blocks.CHAIN);
        put(7, 2, -5, barrel(WEST));
        // South: striped range light. Two low corner lamps mark the full length of the quay.
        for (int z : new int[]{-7, 7}) {
            put(7, 1, z, Blocks.SPRUCE_LOG);
            put(7, 2, z, Blocks.LANTERN);
        }
        for (int y = 1; y <= 5; y++) {
            put(5, y, 7, y == 1 ? Blocks.SPRUCE_LOG : y % 2 == 0 ? Blocks.RED_WOOL : Blocks.WHITE_WOOL);
        }
        put(5, 6, 7, Blocks.LANTERN);
    }
}
