package dev.realm.frontier.city;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;

import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HALF;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** UNION. The five live plants are placed separately by the city. */
final class UnionDesign {
    static int cols() { return 6; }
    static int rows() { return 5; }

    static Map<BlockPos, BlockState> plan(BlockPos base, int style) {
        UnionDesign works = new UnionDesign(base, style);
        works.draw();
        return works.blocks;
    }

    private final BlockPos base;
    private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
    private static final int W = 102, D = 85;
    private static final Block FOOT = TUFF_BRICKS, IRON = POLISHED_DEEPSLATE;
    private static final Block JOINT = CHISELED_TUFF_BRICKS;
    private static final Block LIGHT = LIGHT_GRAY_STAINED_GLASS, MARK = YELLOW_TERRACOTTA;
    private final Block brick, band, roof, rim, frame, window;

    private UnionDesign(BlockPos base, int style) {
        this.base = base;
        int s = Math.floorMod(style, 6);
        brick = switch (s) {
            case 1 -> STONE_BRICKS;
            case 2 -> ORANGE_TERRACOTTA;
            case 3 -> MUD_BRICKS;
            case 4 -> TUFF_BRICKS;
            default -> BRICKS;
        };
        band = switch (s) {
            case 1 -> LIGHT_GRAY_TERRACOTTA;
            case 2 -> SMOOTH_SANDSTONE;
            case 5 -> POLISHED_GRANITE;
            default -> WHITE_TERRACOTTA;
        };
        roof = switch (s) {
            case 1, 4 -> DEEPSLATE_BRICKS;
            case 2 -> SMOOTH_SANDSTONE;
            case 3 -> DARK_OAK_PLANKS;
            default -> DEEPSLATE_TILES;
        };
        rim = s == 2 ? POLISHED_DEEPSLATE : POLISHED_TUFF;
        frame = s == 2 ? STRIPPED_ACACIA_LOG : s == 3 ? STRIPPED_OAK_LOG : STRIPPED_SPRUCE_LOG;
        window = s == 1 || s == 4 ? LIGHT_BLUE_STAINED_GLASS : LIGHT;
    }

    // Machine terraces, their supports and all drive and shipping clearances
    // through +29 are owned by the city. Do not clip mistakes silently.
    private static boolean plant(int x, int z) {
        return x >= 17 && x <= 84 && z >= 17 && (z <= 50 || x >= 51 && z <= 67);
    }
    private void put(int x, int y, int z, BlockState state) {
        if (x < 0 || x >= W || z < 0 || z >= D || y < -1 || y > 46 || y <= 29 && plant(x, z))
            throw new IllegalArgumentException("UNION clearance at " + x + "," + y + "," + z);
        blocks.put(base.offset(x, y, z), state);
    }
    private void put(int x, int y, int z, Block b) { put(x, y, z, b.defaultBlockState()); }
    private void post(int x, int z, int low, int high, Block b) {
        for (int y = low; y <= high; y++) put(x, y, z, b);
    }
    private void step(int x, int y, int z, Block b, Direction face, boolean top) {
        put(x, y, z, b.defaultBlockState().setValue(HORIZONTAL_FACING, face)
                .setValue(HALF, top ? Half.TOP : Half.BOTTOM));
    }
    private void timber(int x, int y, int z, Direction.Axis axis) {
        put(x, y, z, frame.defaultBlockState().setValue(AXIS, axis));
    }
    private void lamp(int x, int y, int z) {
        put(x, y, z, JOINT);
        put(x, y + 1, z, LANTERN);
    }

    private void draw() {
        paving();
        approach();
        side(false);
        side(true);
        northHall();
        tower(5, 46);
        tower(96, 42);
        loading();
    }

    private void flat(int x1, int z1, int x2, int z2, int y, Block block) {
        for (int x = x1; x <= x2; x++) for (int z = z1; z <= z2; z++) put(x, y, z, block);
    }

    private void paving() {
        for (int x = 0; x < W; x++) for (int z = 0; z < D; z++) {
            if (plant(x, z)) continue;
            int lane = Math.min(Math.abs(x - 25), Math.min(Math.abs(x - 59), Math.abs(x - 76)));
            boolean main = lane <= 4 || x >= 11 && x <= 16 || x >= 85 && x <= 90 || z >= 73 && z <= 78;
            Block b = main ? POLISHED_ANDESITE : x % 9 == 0 || z % 9 == 0 ? rim : ANDESITE;
            if (lane == 4 && z > 50) b = FOOT;
            if (lane == 3 && z > 50 && z % 4 == 0) b = MARK;
            if (x > 31 && x < 51 && z > 50 && z % 6 == 0) b = STONE_BRICKS;
            put(x, -1, z, b);
        }
    }

    // Long loading incline to the press and a single low sill at the power bay.
    private void approach() {
        for (int i = 0; i < 16; i++) {
            int z = 66 - i, y = i >> 2;
            for (int x = 20; x <= 30; x++) {
                post(x, z, 0, y - 1, FOOT);
                if (x == 20 || x == 30) put(x, y, z, (i & 3) < 2 ? IRON : MARK);
                else if (i % 4 == 0) step(x, y, z, POLISHED_TUFF_STAIRS, NORTH, false);
                else put(x, y, z, x == 22 || x == 28 ? rim : STONE_BRICKS);
            }
        }
        for (int x = 51; x <= 84; x++) {
            put(x, 0, 68, x % 6 == 0 ? JOINT : POLISHED_ANDESITE);
            step(x, 0, 69, STONE_BRICK_STAIRS, NORTH, false);
        }
        for (int x : new int[]{13, 25, 59, 76, 88}) {
            for (int k = -2; k <= 2; k++)
                put(x + k, -1, 77 + Math.abs(k), k == 0 ? MARK : band);
            for (int sign : new int[]{-1, 1}) lamp(x + sign * 4, 0, 81);
        }
    }

    // West goes 0 -> press 4 -> quarry 13. East goes 0 -> generator 1 ->
    // wash 7 -> mill 10. These figures are feet, one above the landing blocks.
    private int level(boolean east, int z) {
        if (east) return z >= 51 ? 0 : z >= 45 ? 51 - z : z >= 37 ? 6 : z >= 34 ? 43 - z : 9;
        return z >= 51 ? 54 - z : z >= 39 ? 3 : z >= 30 ? 42 - z : 12;
    }

    private void side(boolean east) {
        int inner = east ? 85 : 16, s = east ? 1 : -1;
        int start = east ? 68 : 54;
        for (int z = start; z >= 16; z--) {
            int y = level(east, z);
            boolean climb = z == start || y > level(east, z + 1);
            boolean gate = Math.abs(z - 25) <= 4 || Math.abs(z - 42) <= 2 ||
                    east && Math.abs(z - 59) <= 6;
            for (int n = 0; n <= 5; n++) {
                int x = inner + n * s;
                if (y > 0) put(x, y - 1, z, n == 5 || n == 0 ? IRON : FOOT);
                if (climb) step(x, y, z, n == 2 || n == 3 ? POLISHED_TUFF_STAIRS : STONE_BRICK_STAIRS, NORTH, false);
                else put(x, y, z, n == 1 || n == 4 ? rim : STONE_BRICKS);
                if (n != 0 && n != 5) continue;
                if ((z - 16) % 6 == 0 || z == start) post(x, z, 0, y - 2, brick);
                if (n == 0 && gate) {
                    put(x, y, z, z < 34 ? east ? GREEN_TERRACOTTA : MARK :
                            z < 51 ? east ? CYAN_TERRACOTTA : RED_TERRACOTTA : PURPLE_TERRACOTTA);
                } else if (n == 5 && z % 8 == 0) lamp(x, y + 1, z);
                else put(x, y + 1, z, n == 0 ? window : rim);
            }
        }
        // Two service perches face each pair of production levels. Neither
        // blocks the outer edge of the machines or runs above their shafts.
        overlook(east, 25, 20);
        overlook(east, 42, 13);
        if (east) overlook(true, 59, 10);
        // Connect the two high northern landings to the rear inspection walk.
        int a = east ? 92 : 5;
        flat(a, 11, a + 4, 21, 20, FOOT);
        for (int z = 11; z <= 21; z++) {
            put(east ? 96 : 5, 21, z, rim);
            if (z > 15) put(east ? 92 : 9, 21, z, window);
        }
    }

    private void ladder(int x, int z, int high) {
        post(x, z - 1, 0, high, brick);
        for (int y = 0; y <= high; y++)
            put(x, y, z, LADDER.defaultBlockState().setValue(HORIZONTAL_FACING, SOUTH));
    }

    private void overlook(boolean east, int z, int y) {
        int a = east ? 85 : 3, b = east ? 98 : 16;
        int outer = east ? 98 : 3, inner = east ? 85 : 16;
        int support = east ? 92 : 9;
        for (int x = a; x <= b; x++) for (int j = -4; j <= 5; j++) {
            boolean edge = j == -4 || j == 5 || x == a || x == b;
            put(x, y, z + j, edge ? IRON : Math.abs(x - inner) == 1 ? LIGHT : SPRUCE_PLANKS);
            if (edge && !(y == 20 && j == -4 && x >= (east ? 93 : 6) && x <= (east ? 95 : 8)))
                put(x, y + 1, z + j, x == inner || j == 5 ? window : rim);
        }
        for (int j : new int[]{-4, 5}) {
            for (int x : new int[]{outer, support}) {
                post(x, z + j, 0, y - 1, brick);
                put(x, 1, z + j, FOOT);
                put(x, y - 2, z + j, JOINT);
            }
            for (int u = 0; u <= 5; u++) {
                int x = support + (east ? -u : u);
                post(x, z + j, y - 7 + u, y - 1, IRON);
            }
            lamp(outer, y + 1, z + j);
        }
        if (y != 20) {
            ladder(east ? 94 : 7, z, y);
            put(east ? 96 : 5, y + 1, z - 2, CRAFTING_TABLE);
            put(east ? 96 : 5, y + 1, z - 1, BARREL.defaultBlockState().setValue(FACING, SOUTH));
        }
    }

    private void northHall() {
        // Deep rear wall with a glazed upper register and open lower repair bays.
        // The rear way is the only crosswalk. It is entirely behind Q and M.
        flat(8, 11, 93, 15, 20, FOOT);
        for (int x = 8; x <= 93; x++) {
            int m = (x - 8) % 17;
            boolean pier = m == 0 || m == 1 || m == 16;
            put(x, 21, 11, rim);
            if (x >= 10 && x <= 91) put(x, 21, 15, x % 6 == 0 ? JOINT : window);
            for (int y = 0; y <= 34; y++) {
                if (pier) {
                    put(x, y, 5, y < 3 ? FOOT : y % 9 == 0 ? band : brick);
                    put(x, y, 6, m == 0 ? IRON : brick);
                } else if (y >= 7 || m < 6 || m > 11) {
                    boolean sill = y % 7 == 0 || y == 34 || y == 19;
                    put(x, y, 5, sill ? rim : y < 9 ? brick : m % 4 == 0 ? frame : window);
                }
            }
            if (m == 0) {
                post(x, 9, 0, 34, IRON);
                for (int z = 6; z <= 16; z++) {
                    timber(x, 34, z, Direction.Axis.Z);
                    if (z <= 15) put(x, 19, z, IRON);
                }
                for (int k = 1; k <= 4; k++) post(x, 9 + k, 14 + k, 19, rim);
            }
            if (m == 8) {
                lamp(x, 21, 11);
                put(x, 0, 8, SMITHING_TABLE);
                put(x - 1, 0, 8, CRAFTING_TABLE);
                put(x + 1, 0, 8, BARREL.defaultBlockState().setValue(FACING, SOUTH));
            }
        }
        // Two full-width teeth, then two broken teeth. No south facade, no
        // intermediate ceiling: the central slot stays open to the sky.
        tooth(8, 93, 1, 35);
        tooth(8, 93, 9, 35);
        tooth(11, 29, 17, 35);
        tooth(72, 90, 17, 35);
        tooth(11, 21, 25, 35);
        tooth(80, 90, 25, 35);
        truss(10, 91, 16, 30);
        for (int x : new int[]{10, 91}) {
            for (int z = 16; z <= 32; z++)
                post(x, z, 33, 34, IRON);
            for (int z : new int[]{16, 32}) {
                post(x, z, 0, 34, brick);
                for (int y = 0; y < 34; y += 6) put(x, y, z, JOINT);
            }
        }
        for (int z : new int[]{24, 32}) {
            truss(10, z == 24 ? 29 : 21, z, 30);
            truss(z == 24 ? 72 : 80, 91, z, 30);
        }
    }

    // North at z. Vertical north glazing, opaque south pitch descending one
    // block every two metres. The crest and gutter repeat at eight-block pitch.
    private void tooth(int a, int b, int z, int sill) {
        for (int x = a; x <= b; x++) {
            boolean rib = x == a || x == b || (x - a) % 6 == 0;
            for (int y = 0; y <= 4; y++)
                put(x, sill + y, z, y == 0 || y == 4 ? IRON : rib ? rim : window);
            for (int dz = 1; dz < 8; dz++) {
                int top = sill + 4 - (dz >> 1);
                put(x, top, z + dz, rib ? rim : roof);
                if ((dz & 1) == 0) put(x, top + 1, z + dz, rib ? IRON : roof);
                if (rib) post(x, z + dz, sill, top - 1, dz == 7 ? IRON : frame);
                if (dz == 7) put(x, sill, z + dz, IRON);
            }
        }
    }

    private void truss(int a, int b, int z, int low) {
        for (int x = a; x <= b; x++) {
            int m = (x - a) % 8;
            int h = Math.min(m, 8 - m);
            put(x, low, z, IRON);
            put(x, low + 4, z, IRON);
            post(x, z, low + Math.max(0, h - 1), low + h, rim);
            if (m == 0 || x == b) {
                post(x, z, low, low + 4, frame);
                put(x, low, z, MARK);
            } else if (m == 4) put(x, low + 1, z, LANTERN);
        }
    }

    private void tower(int cx, int top) {
        // Two roof access towers. The open, chamfered cage shares a through
        // ladder between ground, the +20 gallery and the upper crane collar.
        for (int y = 0; y <= top; y++) {
            int r = y <= 2 ? 4 : y > 38 ? 2 : 3;
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                int d = Math.abs(dx) + Math.abs(dz);
                if (d > r + 1 || Math.max(Math.abs(dx), Math.abs(dz)) < r && d < r + 1) continue;
                boolean stripe = y == 2 || y == 18 || y == 32 || y == 38 || y == top;
                boolean slot = (dx == 0 || dz == 0) && y > 5 && y < 32;
                put(cx + dx, y, 24 + dz, stripe ? IRON : y % 9 == 0 ? band : slot ? window : brick);
            }
        }
        for (int y : new int[]{2, 38, top}) {
            int r = y == 2 ? 4 : y == top ? 2 : 3;
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++)
                if (Math.abs(dx) + Math.abs(dz) <= r + 1) put(cx + dx, y, 24 + dz, rim);
        }
        for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 6; dz++) {
            if (Math.abs(dx) + Math.abs(dz) > 8) continue;
            boolean edge = Math.abs(dx) == 5 || dz == -5 || dz == 6 || Math.abs(dx) + Math.abs(dz) == 8;
            put(cx + dx, 36, 24 + dz, edge ? IRON : FOOT);
            if (edge) put(cx + dx, 37, 24 + dz, rim);
        }
        ladder(cx, 28, 36);
        lamp(cx + 2, 37, 29);
        lamp(cx - 2, 37, 29);
    }

    private void loading() {
        // A clear vehicle lane under the two static hoisting frames. No kinetic
        // blocks, inventory transfer, entity spawns or stand-in production here.
        for (int z : new int[]{60, 72}) {
            for (int x : new int[]{2, 16}) {
                post(x, z, 0, 13, brick);
                post(x + (x == 2 ? 1 : -1), z, 0, 3, FOOT);
                put(x, 10, z, JOINT);
            }
            truss(2, 16, z, 10);
        }
        for (int x : new int[]{2, 9, 16}) for (int z = 60; z <= 72; z++) put(x, 14, z, IRON);
        for (int z = 64; z <= 67; z++) put(9, 13, z, MARK);
        post(9, 66, 8, 12, CHAIN);
        put(9, 7, 66, JOINT);
        // The rigger can inspect the hook lane and look north along the open
        // press incline. Keep the middle and the entire east apron unobstructed.
        for (int z = 60; z <= 72; z++) for (int x = 11; x <= 16; x++) {
            boolean edge = z == 60 || z == 72 || x == 11 || x == 16;
            put(x, 14, z, edge ? IRON : x == 12 ? LIGHT : SPRUCE_PLANKS);
            if (edge) put(x, 15, z, window);
        }
        ladder(13, 70, 14);
        lamp(11, 15, 60);
        lamp(16, 15, 72);
        for (int x = 16; x < 20; x++)
            for (int z = 64; z <= 66; z++) put(x, 0, z, z == 65 ? rim : FOOT);
        for (int x : new int[]{3, 14, 34, 42, 93}) {
            int z = x < 17 ? 63 : 70;
            flat(x, z, x + 2, z + 4, 0, FOOT);
            put(x, 1, z, BARREL.defaultBlockState().setValue(FACING, SOUTH));
            put(x + 2, 1, z, x == 42 ? SMITHING_TABLE : CRAFTING_TABLE);
            step(x + 1, 0, z + 4, STONE_BRICK_STAIRS, NORTH, false);
        }
        for (int x : new int[]{35, 43, 94}) {
            for (int i = 0; i < 4; i++) {
                int z = 69 - i;
                timber(x, 0, z, Direction.Axis.Z);
                timber(x + 1, 0, z, Direction.Axis.Z);
            }
        }
    }
}
