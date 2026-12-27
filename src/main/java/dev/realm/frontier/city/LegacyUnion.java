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
final class LegacyUnion {
    static int cols() { return 6; }
    static int rows() { return 5; }

    static Map<BlockPos, BlockState> plan(BlockPos base, int style) {
        LegacyUnion works = new LegacyUnion(base, style);
        works.draw();
        return works.blocks;
    }

    private final BlockPos base;
    private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
    private static final int W = 102, D = 85, DECK = 17;
    private static final Block FOOT = TUFF_BRICKS, IRON = POLISHED_DEEPSLATE;
    private static final Block JOINT = CHISELED_TUFF_BRICKS;
    private static final Block LIGHT = LIGHT_GRAY_STAINED_GLASS, MARK = YELLOW_TERRACOTTA;
    private final boolean[][] walk = new boolean[W][D];
    private final Block brick, band, roof, rim, frame, window;

    private LegacyUnion(BlockPos base, int style) {
        this.base = base;
        int s = Math.floorMod(style, 6);
        brick = switch (s) {
            case 1 -> STONE_BRICKS;
            case 2 -> CUT_RED_SANDSTONE;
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
            case 2 -> SMOOTH_RED_SANDSTONE;
            case 3 -> DARK_OAK_PLANKS;
            default -> DEEPSLATE_TILES;
        };
        rim = s == 2 ? POLISHED_BLACKSTONE : POLISHED_TUFF;
        frame = s == 2 ? STRIPPED_ACACIA_LOG : s == 3 ? STRIPPED_OAK_LOG : STRIPPED_SPRUCE_LOG;
        window = s == 1 || s == 4 ? LIGHT_BLUE_STAINED_GLASS : LIGHT;
    }

    // The lower L is not a foundation. It belongs exclusively to PlantBuilding.
    private static boolean plant(int x, int z) {
        return x >= 17 && x <= 84 && z >= 17 && (z <= 50 || x >= 51 && z <= 67);
    }
    private void put(int x, int y, int z, BlockState state) {
        if (x < 0 || x >= W || z < 0 || z >= D || y < -1 || y > 46 || y <= 16 && plant(x, z))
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
        yard();
        arcade();
        // Both vaults spring from the same open lattice girder. The longer
        // east aisle continues over the generator, leaving a recessed west court.
        vault(32, 54, 12);
        vault(68, 70, 8);
        circulation();
        stack(7, 54, 46);
        stack(94, 14, 39);
        stairway(40, 76);
        stairway(93, 51);
        shops();
    }

    private void yard() {
        // Only the wearing surface at -1. No underground supports or cavities.
        for (int x = 0; x < W; x++) for (int z = 0; z < D; z++) {
            if (plant(x, z)) continue;
            int lane = Math.min(Math.abs(x - 25), Math.min(Math.abs(x - 59), Math.abs(x - 76)));
            int cross = Math.min(Math.abs(z - 33), Math.min(Math.abs(z - 50), Math.abs(z - 74)));
            boolean route = lane <= 3 || cross <= 3 || x >= 13 && x <= 16 || x >= 85 && x <= 88;
            if (!route && (x < 2 || x > 99 || z < 2 || z > 81)) continue;
            Block p = route ? POLISHED_ANDESITE : (x % 8 == 0 || z % 8 == 0) ? STONE_BRICKS : ANDESITE;
            if (lane == 3 || cross == 3 && lane > 3) p = rim;
            if (lane == 2 && (z & 3) == 0) p = MARK;
            put(x, -1, z, p);
        }
        // Arrows on the incoming apron, with separate paths for stores and power.
        for (int x : new int[]{25, 59, 76}) for (int z : new int[]{72, 80})
            for (int i = -2; i <= 2; i++) put(x + i, -1, z + Math.abs(i), i == 0 ? MARK : band);
        for (int x : new int[]{25, 42, 59, 76})
            for (int i = -1; i <= 1; i++) put(x + i, -1, 16, x < 51 ? RED_TERRACOTTA : CYAN_TERRACOTTA);
    }

    // Buttresses stay outside all five machine envelopes, including their margins.
    private void pier(int x, int z) {
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
            int d = Math.abs(i) + Math.abs(j);
            for (int y = 0; y < DECK; y++) {
                if (d == 2 && y > 2 && y < 15) continue;
                Block b = y <= 1 ? FOOT : y == 2 || y == 14 ? JOINT : y == 3 || y == 13 ? band :
                        y >= 15 ? IRON : i == 0 ? brick : rim;
                put(x + i, y, z + j, b);
            }
        }
    }
    private void arcade() {
        for (int x : new int[]{14, 50, 86}) {
            int end = x == 14 ? 54 : 70;
            for (int z = 14; z <= end; z += 8) {
                if (x == 50 && z > 14 && z < 54) continue;
                // The middle foot shifts one block into the open court
                // beside the south-east power station.
                pier(x == 50 && z >= 54 && z < 70 ? 49 : x, z);
                if (z == end || x == 50 && z == 14) continue;
                for (int dz = 1; dz < 8; dz++) {
                    int d = Math.min(dz, 8 - dz);
                    int spring = 11 + d;
                    post(x, z + dz, spring, 16, brick);
                    put(x, spring, z + dz, band);
                    step(x, spring - 1, z + dz, STONE_BRICK_STAIRS, dz <= 4 ? NORTH : SOUTH, true);
                }
            }
        }
        // North and south transepts: the intermediate piers divide the paired
        // plants without ever standing in front of a machine door.
        for (int[] bay : new int[][]{{14, 14}, {50, 14}, {14, 54}, {50, 70}}) {
            int x0 = bay[0], z = bay[1];
            pier(x0 + 18, z);
            for (int x = 1; x < 36; x++) {
                int d = Math.min(x % 18, 18 - x % 18);
                if (d < 2) continue;
                int y = 9 + (int)Math.round(6 * Math.sqrt(1 - Math.pow((9 - d) / 9.0, 2)));
                for (int k = y; k <= 16; k++) put(x0 + x, k, z, k == y ? band : brick);
                for (int sign : new int[]{-1, 1}) {
                    put(x0 + x, y, z + sign, d == 9 ? JOINT : rim);
                    put(x0 + x, 16, z + sign, IRON);
                }
            }
        }
    }

    private int rise(int distance, int height) {
        return (int)Math.round(height * Math.sqrt(1.0 - distance * distance / 324.0));
    }
    private void vault(int cx, int end, int height) {
        int crown = 23 + height;
        for (int z = 13; z <= end + 1; z++) {
            boolean rib = (z - 14) % 8 == 0;
            boolean gable = z == 14 || z == end;
            int part = Math.floorMod(z - 14, 8);
            for (int dx = -18; dx <= 18; dx++) {
                int x = cx + dx, d = Math.abs(dx);
                int top = 23 + rise(d, height);
                int prev = d == 18 ? 22 : 23 + rise(d + 1, height);
                if (d >= 3) {
                    boolean light = d <= 14 && (part == 3 || part == 4 || d == 8 || d == 9);
                    Block cover = rib ? IRON : light ? window : roof;
                    post(x, z, Math.min(top, prev), top, cover);
                    if (rib) {
                        put(x, top + 1, z, d % 5 == 0 ? JOINT : rim);
                        post(x, z, Math.max(22, prev - 1), top - 1, frame);
                    }
                }
                if (gable) {
                    int face = z == 14 ? -1 : 1;
                    for (int y = 22; y <= top; y++) {
                        boolean mullion = d % 4 == 0 || y == 23 || y == 26;
                        put(x, y, z, y >= top - 1 ? brick : mullion ? rim : window);
                    }
                    put(x, top, z + face, band);
                    if (d > 2) put(x, top + 1, z + face, IRON);
                }
                if (rib) {
                    timber(x, 22, z, Direction.Axis.X);
                    if (d > 0 && d < 17) {
                        int truss = Math.min(top - 1, 22 + Math.min(4, Math.min(d, 18 - d)));
                        post(x, z, Math.max(22, truss - 1), truss, IRON);
                        if (d % 6 == 0) post(x, z, 23, top - 1, frame);
                    }
                }
            }
            // A continuous raised lantern above the crown. Individual clerestory
            // panes stop at every cross frame, so the ribs read from ground level.
            for (int i = -3; i <= 3; i++) {
                int x = cx + i, d = Math.abs(i);
                if (d == 3 || gable) post(x, z, crown, crown + 2, rib && d == 3 ? frame : window);
                post(x, z, crown + 3, crown + 3 + (3 - d) / 2, rib ? IRON : roof);
                if (d == 0) put(x, crown + 5, z, rim);
            }
        }
        fanlight(cx, 14, -1, height);
        fanlight(cx, end, 1, height);
    }

    // A spoked, toothed tracery window, deliberately not a fake kinetic block.
    private void fanlight(int cx, int z, int face, int height) {
        int r = height == 12 ? 7 : 5, cy = 21 + r;
        for (int dx = -r - 1; dx <= r + 1; dx++) for (int dy = -r - 1; dy <= r + 1; dy++) {
            int d = dx * dx + dy * dy;
            boolean tooth = (Math.abs(dx) <= 1 || Math.abs(dy) <= 1 || Math.abs(dx) == Math.abs(dy));
            if (d > r * r && !(tooth && d <= (r + 1) * (r + 1))) continue;
            boolean ring = d >= (r - 1) * (r - 1);
            boolean spoke = dx == 0 || dy == 0 || Math.abs(dx) == Math.abs(dy);
            Block b = d <= 2 ? JOINT : ring ? IRON : spoke ? MARK : d < 10 ? YELLOW_STAINED_GLASS : window;
            // Keep the catwalk headroom beneath the wheel clear.
            if (cy + dy >= 21) put(cx + dx, cy + dy, z + face, b);
            if ((ring && tooth || d <= 2) && cy + dy >= 21)
                put(cx + dx, cy + dy, z + 2 * face, d <= 2 ? MARK : rim);
        }
    }

    private void deck(int x1, int z1, int x2, int z2) {
        for (int x = x1; x <= x2; x++) for (int z = z1; z <= z2; z++) walk[x][z] = true;
    }
    private boolean onDeck(int x, int z) {
        return x >= 0 && z >= 0 && x < W && z < D && walk[x][z];
    }
    private static boolean octagon(int x, int z, int r) {
        return Math.max(Math.abs(x), Math.abs(z)) <= r && Math.abs(x) + Math.abs(z) <= r + r / 2;
    }
    private void circulation() {
        deck(12, 12, 16, 56);
        deck(48, 12, 52, 72);
        deck(84, 12, 88, 72);
        deck(12, 12, 88, 16);
        deck(12, 31, 88, 35);
        deck(12, 52, 52, 56);
        deck(48, 68, 88, 72);
        deck(85, 27, 96, 31);
        for (int[] c : new int[][]{{7, 54}, {94, 14}})
            for (int dx = -7; dx <= 7; dx++) for (int dz = -7; dz <= 7; dz++)
                if (octagon(dx, dz, 7)) walk[c[0] + dx][c[1] + dz] = true;
        for (int x = 0; x < W; x++) for (int z = 0; z < D; z++) {
            if (!onDeck(x, z)) continue;
            boolean edge = !onDeck(x - 1, z) || !onDeck(x + 1, z) || !onDeck(x, z - 1) || !onDeck(x, z + 1);
            boolean gate = z == 56 && x >= 38 && x <= 42 || z == 31 && x >= 91 && x <= 95;
            boolean sight = z == 33 || x == 50 || x == 14 || x == 86;
            put(x, DECK, z, edge ? IRON : sight ? LIGHT : SPRUCE_PLANKS);
            if (edge && !gate) {
                if ((x + z) % 9 == 0) lamp(x, 18, z);
                else put(x, 18, z, (x + z) % 3 == 0 ? rim : window);
            }
        }
        // The spine hangs between the north wall and court. Keep three lanes
        // clear inside its side trusses and break the diagonals at each crossing.
        for (int z = 14; z <= 70; z++) {
            boolean door = z <= 16 || Math.abs(z - 33) <= 2 || Math.abs(z - 54) <= 2 || z >= 68;
            for (int x : new int[]{48, 52}) {
                timber(x, 22, z, Direction.Axis.Z);
                if (door) continue;
                int k = Math.floorMod(z - 17, 8);
                if (k == 0) post(x, z, 18, 21, IRON);
                else {
                    int h = 18 + Math.min(k, 8 - k);
                    post(x, z, h - 1, h, rim);
                }
            }
        }
        for (int x : new int[]{14, 50, 86}) {
            int end = x == 14 ? 54 : 70;
            for (int z = 14; z <= end; z++) {
                put(x, 22, z, IRON);
                if ((z - 14) % 8 == 0) {
                    post(x, z, 18, 21, frame);
                    put(x, 21, z, JOINT);
                }
            }
        }
        for (int x : new int[]{22, 32, 42, 58, 68, 78}) {
            for (int z : new int[]{31, 35}) {
                post(x, z, 18, 22, IRON);
                timber(x, 23, z, Direction.Axis.Z);
            }
            for (int z = 31; z <= 35; z++) timber(x, 22, z, Direction.Axis.Z);
            // Hangers reach the roof instead of ending in mid-air.
            int d = Math.abs(x - (x < 50 ? 32 : 68));
            int h = 23 + rise(d, x < 50 ? 12 : 8);
            post(x, 33, 23, h, frame);
        }
    }

    // Two independent five-wide stairs. Nine steps, a two-block rest, then
    // nine more steps. The open bays below are usable cross passages.
    private void stairway(int cx, int south) {
        for (int i = 0; i < 20; i++) {
            int z = south - i;
            int y = i <= 8 ? i : i <= 10 ? 8 : i - 2;
            boolean rest = i == 9 || i == 10;
            for (int x = cx - 2; x <= cx + 2; x++) {
                if (y > 0) put(x, y - 1, z, i % 5 == 0 ? IRON : FOOT);
                if (rest) put(x, y, z, POLISHED_ANDESITE);
                else step(x, y, z, x == cx ? POLISHED_TUFF_STAIRS : STONE_BRICK_STAIRS, NORTH, false);
            }
            for (int x : new int[]{cx - 3, cx + 3}) {
                if (i <= 4 || i == 9 || i == 10 || i == 15 || i == 19) {
                    post(x, z, 0, y, brick);
                    put(x, 0, z, FOOT);
                } else {
                    post(x, z, y - 2, y, IRON);
                    step(x, y - 3, z, STONE_BRICK_STAIRS, i % 5 < 3 ? SOUTH : NORTH, true);
                }
                if (i == 0 || i == 9 || i == 19) lamp(x, y + 1, z);
                else put(x, y + 1, z, rest ? MARK : rim);
            }
        }
    }

    // Hollow, battered flues over real furnace recesses. A backed ladder on
    // the south face links the ground, chain gallery and upper sweep's ring.
    private void stack(int cx, int cz, int top) {
        for (int y = 0; y <= top; y++) {
            int r = y <= 1 ? 5 : y < 22 ? 4 : y < 32 ? 3 : y >= top - 2 ? 3 : 2;
            boolean collar = y == 2 || y == 9 || y == 16 || y == 21 || y == 29 || y == top - 3 || y == top;
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                // Interlock each receding course and both lips of the flue.
                boolean lip = y == 1 || y == 21 || y == 31 || y == top - 2 || y == top;
                if (!octagon(dx, dz, r) || octagon(dx, dz, r - (lip ? 2 : 1))) continue;
                boolean fin = Math.abs(dx) == Math.abs(dz) || dx == 0 || dz == 0;
                Block b = y < 2 ? FOOT : collar ? IRON : y == top - 1 || y == 20 || y == 8 ? band :
                        fin && y < 16 ? rim : brick;
                put(cx + dx, y, cz + dz, b);
            }
        }
        for (int dx = -7; dx <= 7; dx++) for (int dz = -7; dz <= 7; dz++) {
            if (!octagon(dx, dz, 7) || octagon(dx, dz, 3)) continue;
            boolean outer = Math.abs(dx) == 7 || Math.abs(dz) == 7 || Math.abs(dx) + Math.abs(dz) == 10;
            put(cx + dx, 30, cz + dz, outer ? IRON : FOOT);
            if (outer) put(cx + dx, 31, cz + dz, Math.abs(dx) == 7 || Math.abs(dz) == 7 ? rim : LIGHT);
            if (Math.abs(dx) == Math.abs(dz) || dx == 0 || dz == 0) {
                int h = 23 + Math.max(Math.abs(dx), Math.abs(dz));
                post(cx + dx, cz + dz, h - 1, 29, IRON);
            }
        }
        for (int side : new int[]{-1, 1}) {
            for (int i = -1; i <= 1; i++) {
                put(cx + 5 * side, 0, cz + i, (i == 0 ? BLAST_FURNACE : FURNACE)
                        .defaultBlockState().setValue(HORIZONTAL_FACING, side < 0 ? WEST : EAST));
                put(cx + 5 * side, 1, cz + i, IRON);
                step(cx + 5 * side, 2, cz + i, BRICK_STAIRS, side < 0 ? EAST : WEST, false);
            }
            lamp(cx + 3 * side, 31, cz + 5);
        }
        post(cx, cz + 4, 0, 31, brick);
        for (int y = 0; y <= 30; y++)
            put(cx, y, cz + 5, LADDER.defaultBlockState().setValue(HORIZONTAL_FACING, SOUTH));
    }

    // Short side galleries at the machine eaves, halfway up the public loop.
    // A single through well serves both the timber floor and the high gallery.
    private void overlook(int x, int z, int side) {
        int well = side < 0 ? 13 : 87;
        for (int i = -2; i <= 2; i++) for (int j = -3; j <= 3; j++) {
            int u = x + i, v = z + j;
            put(u, 9, v, Math.abs(i) == 2 ? IRON : SPRUCE_PLANKS);
            if (Math.abs(i) == 2 || Math.abs(j) == 3) {
                if (Math.abs(j) == 3 && Math.abs(i) == 2) {
                    post(u, v, 10, 16, frame);
                    put(u, 15, v, JOINT);
                } else put(u, 10, v, i == -2 * side ? window : rim);
            }
        }
        post(well, z - 1, 0, 17, brick);
        for (int y = 0; y <= 17; y++)
            put(well, y, z, LADDER.defaultBlockState().setValue(HORIZONTAL_FACING, SOUTH));
        lamp(x + 2 * side, 10, z - 2);
        lamp(x + 2 * side, 10, z + 2);
    }

    // Separate stores, not intake/output barrels of a Plant. The north-light
    // roofs have a steep glazed return and an overhanging lip above each counter.
    private void shed(int cx, int cz, int half, int depth, int high, Block colour, Block bench) {
        int back = cz - depth, front = cz + depth;
        for (int dx = -half; dx <= half; dx++) {
            int x = cx + dx;
            boolean column = Math.abs(dx) == half || dx == 0;
            if (column) {
                post(x, back, 0, high - 1, brick);
                post(x, front, 0, high - 1, frame);
                put(x, 0, front, FOOT);
                put(x, high - 2, front, JOINT);
            } else {
                put(x, 0, back, FOOT);
                for (int y = 1; y < high - 1; y++)
                    put(x, y, back, y <= 2 ? brick : window);
                if (Math.abs(dx) >= half - 1)
                    step(x, high - 2, front, STONE_BRICK_STAIRS, dx > 0 ? EAST : WEST, true);
            }
            timber(x, high - 1, front, Direction.Axis.X);
            timber(x, high - 1, back, Direction.Axis.X);
            for (int z = back - 1; z <= front + 1; z++) {
                int rise = (front + 1 - z) / 2;
                int level = high + rise;
                boolean rib = column || Math.abs(dx) == half - 1;
                if (z == back - 1) timber(x, level - 1, z, Direction.Axis.X);
                if ((front + 1 - z) % 2 == 0)
                    step(x, level, z, rib ? POLISHED_TUFF_STAIRS : DEEPSLATE_TILE_STAIRS, NORTH, false);
                else put(x, level, z, rib ? rim : roof);
                if (z == back || Math.abs(dx) == half && z > back && z < front) {
                    for (int y = high; y < level; y++) put(x, y, z, column ? frame : window);
                }
                if (Math.abs(dx) == half && Math.abs(z - cz) < depth) {
                    put(x, 0, z, FOOT);
                    if (z == cz) post(x, z, 1, high - 1, brick);
                    else for (int y = 1; y < high; y++) put(x, y, z, y == 1 ? band : window);
                }
            }
            // Two open loading bays, each with a reachable work surface.
            if (Math.abs(dx) > 1 && Math.abs(dx) < half) {
                put(x, 0, back + 1, Math.abs(dx) == 2 ? bench : SPRUCE_PLANKS);
                if (Math.abs(dx) == half - 1)
                    put(x, 1, back + 1, BARREL.defaultBlockState().setValue(FACING, SOUTH));
            }
            if (Math.abs(dx) == half - 1) lamp(x, 0, front - 1);
            put(x, high - 1, front + 1, column ? rim : colour);
        }
    }

    private void shops() {
        for (int z : new int[]{25, 42}) overlook(14, z, -1);
        for (int z : new int[]{25, 42, 59}) overlook(87, z, 1);

        // Die repair and wash-line packing on the north road; sampling hut at
        // the quarry gate; picking/loading opposite the power station's vaults.
        shed(33, 6, 6, 4, 7, RED_TERRACOTTA, SMITHING_TABLE);
        shed(68, 6, 5, 3, 6, CYAN_TERRACOTTA, CRAFTING_TABLE);
        shed(18, 68, 4, 4, 5, MARK, STONECUTTER);
        shed(68, 77, 5, 3, 6, PURPLE_TERRACOTTA, CRAFTING_TABLE);
        shed(94, 66, 5, 5, 7, GREEN_TERRACOTTA, STONECUTTER);
        shed(6, 31, 4, 5, 6, RED_TERRACOTTA, SMITHING_TABLE);

        // Paired runners and loading skids. Nothing here imports, generates or
        // counts industrial stock. Empty barrels are for player handoff only.
        for (int z : new int[]{62, 69}) {
            for (int x = 30; x <= 34; x++) {
                put(x, 0, z, FOOT);
                timber(x, 0, z + 1, Direction.Axis.X);
                put(x, 0, z + 2, FOOT);
                if (x == 30 || x == 34) {
                    put(x, 1, z + 1, BARREL.defaultBlockState().setValue(FACING, SOUTH));
                    put(x, 1, z, JOINT);
                }
            }
            step(32, 0, z + 2, STONE_BRICK_STAIRS, NORTH, false);
        }
        for (int x : new int[]{21, 29, 55, 63, 72, 80}) {
            post(x, 80, 0, 1, FOOT);
            lamp(x, 2, 80);
        }
    }
}
