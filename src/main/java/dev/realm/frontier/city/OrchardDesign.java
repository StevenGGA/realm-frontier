package dev.realm.frontier.city;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;

import static net.minecraft.core.Direction.EAST;
import static net.minecraft.core.Direction.WEST;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.SLAB_TYPE;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;

/** Agricultural elevations and yards. All coordinates are relative to the north-west
 * standing block. EstatePlans owns the work sites, gates, machine and planting list. */
final class OrchardDesign {
    private static final int[] SIDES = {-1, 1};
    private final Map<BlockPos, BlockState> plan;
    private final BlockPos base;
    private final String id;
    private final int stage, w, d, x, z, style;
    private final Block beam, board, stone, plaster, roof, steps, cap, paint;
    private final boolean[][] reserved;

    static void finish(String id, int stage, BlockPos base, int width, int depth, int style,
                       Map<BlockPos, BlockState> blocks) {
        if (id == null || stage < 1 || stage > 3 || width < 17 || depth < 17 || blocks.isEmpty()) return;
        new OrchardDesign(id, stage, base, width, depth, style, blocks).draw();
    }

    private OrchardDesign(String id, int stage, BlockPos base, int width, int depth, int region,
                          Map<BlockPos, BlockState> blocks) {
        this.id = id;
        this.stage = stage;
        this.base = base;
        plan = blocks;
        w = width;
        d = depth;
        x = w / 2;
        z = d / 2;
        style = Math.floorMod(region, 6);
        beam = switch (style) {
            case 1, 3 -> SPRUCE_LOG;
            case 2 -> STRIPPED_ACACIA_LOG;
            case 4 -> STRIPPED_OAK_LOG;
            default -> DARK_OAK_LOG;
        };
        board = switch (style) {
            case 1, 3 -> SPRUCE_PLANKS;
            case 2 -> ACACIA_PLANKS;
            default -> OAK_PLANKS;
        };
        stone = style == 2 ? CUT_SANDSTONE : style == 5 ? GRANITE : COBBLESTONE;
        plaster = style == 2 ? SMOOTH_SANDSTONE : style == 1 ? STRIPPED_SPRUCE_WOOD : WHITE_TERRACOTTA;
        roof = switch (style) {
            case 1, 3 -> SPRUCE_PLANKS;
            case 2 -> RED_SANDSTONE;
            case 4, 5 -> BRICKS;
            default -> DEEPSLATE_TILES;
        };
        steps = switch (style) {
            case 1, 3 -> SPRUCE_STAIRS;
            case 2 -> RED_SANDSTONE_STAIRS;
            case 4, 5 -> BRICK_STAIRS;
            default -> DEEPSLATE_TILE_STAIRS;
        };
        cap = switch (style) {
            case 1, 3 -> SPRUCE_SLAB;
            case 2 -> RED_SANDSTONE_SLAB;
            case 4, 5 -> BRICK_SLAB;
            default -> DEEPSLATE_TILE_SLAB;
        };
        paint = switch (id) {
            case "A02", "A05", "A09", "B05", "B08" -> GREEN_TERRACOTTA;
            case "A04", "A06", "A12", "A14", "B10" -> CYAN_TERRACOTTA;
            case "A01", "A11", "A13", "B02", "B03" -> YELLOW_TERRACOTTA;
            default -> RED_TERRACOTTA;
        };
        // Read the actual plan, not a duplicate of the seasonal field formulas.
        // Leave crops and birch crowns clear. The glasshouse has a separate
        // pass for its transparent roof, well above the planting positions.
        reserved = new boolean[w][d];
        for (var entry : blocks.entrySet()) {
            BlockPos p = entry.getKey();
            if (p.getY() != base.getY() - 1) continue;
            BlockState b = entry.getValue();
            if (!b.is(FARMLAND) && !b.is(SOUL_SAND) && !b.is(DIRT)) continue;
            int u = p.getX() - base.getX(), v = p.getZ() - base.getZ();
            int radius = id.equals("A07") ? 3 : 0;
            for (int i = Math.max(0, u - radius); i <= Math.min(w - 1, u + radius); i++)
                for (int k = Math.max(0, v - radius); k <= Math.min(d - 1, v + radius); k++)
                    reserved[i][k] = true;
        }
    }

    private void draw() {
        switch (id) {
            case "A01", "A02", "A03", "A04", "A05", "A06" -> garden();
            case "A07" -> forest();
            case "A08", "A09", "A10", "A11", "A12" -> pasture();
            case "B01" -> mill();
            case "A13", "A14", "A15", "A16" -> yard();
            case "B02", "B03", "B04", "B05", "B06", "B07", "B08", "B09", "B10", "B11" -> shop();
        }
    }

    private boolean inside(int i, int k) {
        return i >= 0 && i < w && k >= 0 && k < d;
    }

    private BlockState at(int i, int y, int k) {
        return plan.get(base.offset(i, y, k));
    }

    private void put(int i, int y, int k, BlockState state) {
        if (!inside(i, k) || y < -1 || y > 20 || reserved[i][k]) return;
        plan.putIfAbsent(base.offset(i, y, k), state);
    }

    private void put(int i, int y, int k, Block block) {
        put(i, y, k, block.defaultBlockState());
    }

    private BlockState timber(Direction.Axis axis) {
        return beam.defaultBlockState().setValue(AXIS, axis);
    }

    private void post(int i, int k, int high) {
        put(i, -1, k, stone);
        put(i, 0, k, stone);
        for (int y = 1; y <= high; y++) put(i, y, k, beam);
    }

    private void lamp(int i, int k) {
        if (!inside(i, k) || reserved[i][k] || at(i, 0, k) != null) return;
        post(i, k, 2);
        put(i, 3, k, TORCH);
    }

    private void lane(int i, int k, int r, boolean across) {
        for (int j = -r; j <= r; j++) {
            int a = across ? i : i + j, b = across ? k + j : k;
            int n = Math.floorMod(a * 13 + b * 7 + a * b, 17);
            put(a, -1, b, Math.abs(j) == r && n < 6 ? COARSE_DIRT : n == 7 ? stone : PACKED_MUD);
        }
    }

    // Bottom slabs give a shallow channel with a visible surface. Solid planks
    // carry foot traffic at crossings without draining through the plot floor.
    private void leat(int i, int k, boolean bridge) {
        if (i < 1 || i >= w - 1 || k < 1 || k >= d - 1 || reserved[i][k]) return;
        if (at(i, 0, k) != null) return;
        if (bridge) put(i, -1, k, board);
        else put(i, -1, k, STONE_BRICK_SLAB.defaultBlockState().setValue(SLAB_TYPE, SlabType.BOTTOM)
                .setValue(WATERLOGGED, true));
    }

    private void bank(int i, int k) {
        put(i - 1, -1, k, stone);
        put(i + 1, -1, k, stone);
        put(i, -1, k - 1, stone);
        put(i, -1, k + 1, stone);
    }

    private void channel(int i, int start, int end, int crossing) {
        for (int k = start; k <= end; k++) leat(i, k, Math.abs(k - crossing) <= 1);
        for (int k = start; k <= end; k++) bank(i, k);
    }

    private void hedge(int i, int k) {
        if (!inside(i, k) || reserved[i][k] || at(i, 0, k) != null) return;
        put(i, -1, k, COARSE_DIRT);
        int n = Math.floorMod(i * 5 + k * 3, 11);
        if (n < 3) put(i, 0, k, COBBLESTONE_SLAB);
        else if (n < 6) put(i, 0, k, n == 3 ? MOSSY_COBBLESTONE : stone);
        else put(i, 0, k, OAK_LEAVES.defaultBlockState().setValue(PERSISTENT, true));
    }

    /** The ends turn into the yard and stop short of the delivery throat. */
    private void boundary() {
        for (int side : SIDES) {
            for (int k = 5; k < d - 4; k++) {
                if (Math.abs(k - z) <= 1 || (side > 0 && k < 8)) continue;
                int offset = k > d - 8 ? 2 : 1;
                hedge(side < 0 ? offset : w - 1 - offset, k);
            }
            for (int i = 3; i < x - 3; i++) {
                int a = side < 0 ? i : w - 1 - i;
                int chamfer = Math.max(0, 6 - i);
                hedge(a, d - 2 - chamfer - (side > 0 && i > 10 ? 1 : 0));
            }
        }
    }

    /** A deep, open wagon bay. The long eaves stand on a stone sill and paired
     * timber bents. Only the gable triangles are filled, never the passage. */
    private void barn(int centre, int n, int s, int half, int h) {
        if (centre - half < 0 || centre + half >= w || n < 0 || s >= d || s - n < 3) return;
        for (int i = centre - half; i <= centre + half; i++)
            for (int k = n; k <= s; k++) if (reserved[i][k]) return;
        for (int sign : SIDES) {
            int a = centre + sign * (half - 1);
            post(a, n + 1, h - 1);
            post(a, s - 1, h - 1);
            for (int k = n; k <= s; k++) put(a, h - 1, k, timber(Direction.Axis.Z));
        }
        for (int j = -half; j <= half; j++) {
            int i = centre + j, run = half - Math.abs(j);
            int rise = style == 1 ? run : (run + 1) / 2;
            int top = h + rise;
            for (int k = n; k <= s; k++) {
                if (j == 0) {
                    put(i, top, k, roof);
                    put(i, top + 1, k, cap);
                } else if (style == 1 || run % 2 == 0) {
                    put(i, top, k, steps.defaultBlockState().setValue(HORIZONTAL_FACING, j < 0 ? EAST : WEST));
                } else put(i, top, k, roof);
                if ((k == n + 1 || k == s - 1) && Math.abs(j) < half) {
                    put(i, h - 1, k, timber(Direction.Axis.X));
                    for (int y = h; y < top; y++) {
                        boolean brace = j == 0 || y == top - 1;
                        put(i, y, k, brace ? beam : y == h && Math.abs(j) == 1 ? GLASS : plaster);
                    }
                }
            }
            if (Math.abs(j) < half) put(i, h - 2, s - 1, Math.abs(j) <= 1 ? paint : board);
        }
    }

    private void garden() {
        if (w < 32) return;
        boolean large = w >= 48 && d >= 32;
        if (id.equals("A06") && !large && stage >= 2) greenhouse();
        if (stage >= 2) {
            barn(7, 0, large ? 5 : 3, 6, 4);
            barn(w - 8, 0, large ? 5 : 3, 5, 5);
            boundary();
        }
        if (large) {
            // Two breaks in the field rows carry the race past the threshing floor.
            // Each wet slab costs a water bucket. The starter plot uses its
            // own wells; extend the races separately with the new plots.
            if (stage >= 2) channel(x - 14, 9, d - 4, z + 4);
            if (stage == 3) channel(x + 14, 7, d - 4, z + 5);
            if (stage == 3) {
                barn(x - 1, 0, 7, 5, 6);
                for (int i = x - 6; i <= x + 2; i++) {
                    for (int y = 0; y < 4; y++) put(i, y, 1, y == 0 ? stone : i % 3 == 0 ? beam : plaster);
                }
                put(x - 6, 0, 2, BARREL);
                put(x - 5, 0, 2, BARREL);
                put(x + 2, 0, 2, CRAFTING_TABLE);
                for (int i = x - 6; i <= x + 2; i++)
                    for (int k = 2; k <= 6; k++) put(i, -1, k, board);
                lamp(x - 4, d - 3);
                lamp(x + 4, d - 3);
            }
            for (int k = 7; k < d; k++) {
                int bend = k >= z - 3 && k <= z + 3 ? -4 : 0;
                lane(x + bend, k, 1, false);
            }
            for (int i = 3; i < w - 3; i++) {
                lane(i, z + (i < x ? 4 : 5), 1, true);
                if (i >= x - 4 && i <= x) {
                    lane(i, z - 4, 1, true);
                    lane(i, z + 4, 1, true);
                }
            }
        } else {
            for (int k = 4; k < d; k++) lane(x, k, 1, false);
            if (stage == 3 && !id.equals("A03") && !id.equals("A04")) {
                channel(3, 5, d - 4, z);
                channel(w - 3, 5, d - 4, z);
            }
        }
    }

    // The small glasshouse's original walls at +/-7 intersect the new beet
    // beds. Move only those glass and timber frames to the far side of the
    // beds, then span the gap with low glazed wings. Never move equipment.
    private void greenhouse() {
        for (int side : SIDES) {
            int inner = x + side * 7, outer = x + side * 13;
            boolean overlap = false, clear = true;
            for (int k = 4; k <= d - 2; k++) {
                overlap |= reserved[inner][k];
                if (reserved[outer][k]) clear = false;
                for (int y = 0; y < 4; y++) {
                    var b = at(inner, y, k);
                    if (b == null || !(b.is(GLASS) || b.is(STONE_BRICKS) || b.is(DARK_OAK_LOG)
                            || b.is(SPRUCE_LOG) || b.is(STRIPPED_ACACIA_LOG))) clear = false;
                    if (at(outer, y, k) != null) clear = false;
                }
            }
            if (!overlap || !clear) continue;
            for (int k = 4; k <= d - 2; k++) {
                put(outer, -1, k, stone);
                for (int y = 0; y < 4; y++) {
                    BlockState frame = plan.remove(base.offset(inner, y, k));
                    put(outer, y, k, frame);
                }
                for (int j = 8; j <= 13; j++) {
                    // Glazing is above growing height. Keep both ends open
                    // to the gardeners and leave every planting position clear.
                    var pos = base.offset(x + side * j, 4, k);
                    plan.putIfAbsent(pos, k == 4 || k == d - 2 || j == 13
                        ? timber(j == 13 ? Direction.Axis.Z : Direction.Axis.X) : GLASS.defaultBlockState());
                }
            }
        }
    }

    /** Framing firs use stripped timber and persistent foliage. The forester
     * works natural birches only. Omit an entire fir near a registered tree. */
    private void fir(int i, int k, int h, int r) {
        for (int a = -r; a <= r; a++) for (int b = -r; b <= r; b++) {
            if (a * a + b * b > r * r + 1) continue;
            if (!inside(i + a, k + b) || reserved[i + a][k + b]) return;
            for (int y = 0; y <= h; y++) if (at(i + a, y, k + b) != null) return;
        }
        put(i, -1, k, COARSE_DIRT);
        for (int y = 0; y < h; y++) put(i, y, k, STRIPPED_SPRUCE_LOG);
        BlockState needles = SPRUCE_LEAVES.defaultBlockState().setValue(PERSISTENT, true);
        for (int y = 3; y <= h; y++) {
            int spread = Math.min(r, (h - y + 1) / 2);
            if (spread > 1 && (h - y) % 3 == 1) spread--;
            for (int a = -spread; a <= spread; a++) for (int b = -spread; b <= spread; b++)
                if (a * a + b * b <= spread * spread + (spread > 1 ? 1 : 0))
                    put(i + a, y, k + b, needles);
        }
    }

    private void forest() {
        if (w < 48 || d < 32) return;
        // The south edge is a sorting yard. Keep even the overhangs away
        // from the northern planting rows and the last staggered saplings.
        if (stage >= 2) {
            fir(2, 6, 10, 2);
            fir(2, 12, 6, 1);
            fir(w - 5, d - 10, 11, 2);
            fir(w - 9, d - 10, 7, 1);
            barn(8, d - 5, d - 1, 7, 4);
            barn(w - 7, d - 7, d - 1, 5, 5);
            // A winding ground-only track can pass below crowns. putIfAbsent
            // keeps every planted dirt block and every existing paving stone.
            for (int k = 2; k < d - 6; k++) {
                int centre = x + (k < 10 ? 1 : k < 16 ? -1 : k < 22 ? -2 : -1);
                for (int i = centre - 1; i <= centre + 1; i++)
                    plan.putIfAbsent(base.offset(i, -1, k), (i == centre ? PACKED_MUD : COARSE_DIRT).defaultBlockState());
            }
            for (int i = 2; i < w - 2; i++) lane(i, d - 5, 1, true);
            for (int k = d - 7; k < d; k++) lane(x, k, 2, false);
            for (int k = 4; k < d - 5; k++) {
                if (k < z - 1 || k > z + 1) hedge(1, k);
                if (k < d - 9) put(w - 2, -1, k, COARSE_DIRT);
            }
        }
        if (stage < 3) return;
        // Horizontal trunks and the loading gantry stand on different sides
        // of a five-wide cart lane. No ornamental birch or planted saplings.
        BlockState stack = SPRUCE_LOG.defaultBlockState().setValue(AXIS, Direction.Axis.X);
        for (int y = 0; y < 3; y++)
            for (int k = d - 4; k <= d - 2 - y; k++)
                for (int i = x - 8; i <= x - 4; i++) put(i, y, k, stack);
        int a = x + 5, b = x + 11;
        for (int i : new int[]{a, b}) {
            post(i, d - 5, 6);
            post(i, d - 2, 6);
            for (int k = d - 6; k <= d - 1; k++) put(i, 7, k, timber(Direction.Axis.Z));
        }
        for (int i = a - 1; i <= b + 1; i++) {
            put(i, 6, d - 5, timber(Direction.Axis.X));
            put(i, 6, d - 2, timber(Direction.Axis.X));
            put(i, 7, d - 3, timber(Direction.Axis.X));
        }
        for (int side : SIDES) {
            int i = a + 3 + side * 2;
            put(i, 5, d - 2, beam);
            put(i, 5, d - 5, beam);
        }
        for (int i : new int[]{a + 2, a + 4}) {
            put(i, 6, d - 3, OAK_FENCE);
            put(i, 5, d - 3, OAK_FENCE);
        }
        for (int i = a + 2; i <= a + 4; i++) put(i, 4, d - 3, timber(Direction.Axis.X));
        lamp(x - 3, d - 2);
        lamp(x + 3, d - 2);
    }

    private void pasture() {
        if (w < 32 || d < 32) return;
        // All work blocks, the exact fence trace and its central gate stay
        // untouched. Leave a broad grass strip between the stock and any rails.
        for (int k = 10; k < d; k++) lane(x, k, 1, false);
        if (stage >= 2) {
            int top = id.equals("A12") ? 5 : id.equals("A11") ? 3 : 4;
            int end = 8 + stage;
            for (int i = -4; i <= 4; i++) {
                int rise = (6 - Math.abs(i)) / 2;
                for (int y = top - 1; y < top + rise; y++)
                    put(x + i, y, end, y == top - 1 ? timber(Direction.Axis.X)
                        : (i == 0 || y == top + rise - 1 ? beam : paint).defaultBlockState());
            }
            // Raised gate lintel at the existing aisle. Its legs are on the
            // fence itself; a neighbouring stair or full step would free stock.
            for (int side : SIDES) {
                int i = x + 3 * side;
                for (int y = 1; y <= 4; y++) put(i, y, d - 3, beam);
            }
            for (int j = -4; j <= 4; j++) {
                put(x + j, 4, d - 3, timber(Direction.Axis.X));
                put(x + j, 5, d - 3, j == 0 ? paint : roof);
                put(x + j, 5, d - 2, steps.defaultBlockState().setValue(HORIZONTAL_FACING, Direction.NORTH));
                put(x + j, 5, d - 4, steps.defaultBlockState().setValue(HORIZONTAL_FACING, Direction.SOUTH));
            }
        }
        if (stage == 3) {
            // Offset from the barn so a mounted rider can pass either end.
            int west = w >= 48 ? 10 : 7;
            barn(west, 12, 21, w >= 48 ? 5 : 3, id.equals("A12") ? 5 : 4);
            for (int k = 15; k <= 18; k++) leat(west - 1, k, false);
            for (int k = 15; k <= 18; k++) bank(west - 1, k);
            if (w >= 48) {
                barn(w - 11, 7, 13, 4, 4);
                put(w - 13, 0, 9, BARREL);
                put(w - 13, 0, 10, CAULDRON);
            }
            for (int i = 6; i < w - 6; i++) {
                lane(i, 14, 1, true);
                for (int k = 16; k < d - 7; k++) {
                    int u = i - x, v = k - 21;
                    if (u * u + 3 * v * v < (w - 14) * (w - 14) / 4 && at(i, 0, k) == null)
                        put(i, -1, k, id.equals("A10") && u > 3 && v < 2 ? MUD : GRASS_BLOCK);
                }
            }
        }
    }

    private void mill() {
        if (w < 32 || d < 32) return;
        int r = stage + 2;
        for (int k = z + r + 1; k < d; k++) lane(x, k, 2, false);
        if (stage < 2) return;
        boundary();
        barn(6, 6, 15, 4, 4);
        put(4, 0, 9, BARREL);
        put(4, 0, 10, BARREL);
        for (int i = 3; i < x - r; i++) lane(i, z + 1, 1, true);
        if (stage < 3) return;
        int deck = r + 1;
        // The upper ladder now leads out to the inspection gallery. Cut only
        // the two plain infill blocks, never the shaft, windows or frame.
        int face = z + r - 1;
        if (plaster.defaultBlockState().equals(at(x, 5, face)) && plaster.defaultBlockState().equals(at(x, 6, face))) {
            plan.remove(base.offset(x, 5, face));
            plan.remove(base.offset(x, 6, face));
        }
        var sideRail = SPRUCE_FENCE.defaultBlockState().setValue(FenceBlock.NORTH, true).setValue(FenceBlock.SOUTH, true);
        var frontRail = SPRUCE_FENCE.defaultBlockState().setValue(FenceBlock.EAST, true).setValue(FenceBlock.WEST, true);
        put(x, 5, z + deck, frontRail);
        for (int side : SIDES) {
            for (int j = -2; j <= 2; j++) {
                int i = x + side * deck;
                put(i, 5, z + j, j % 2 == 0 ? beam.defaultBlockState() : sideRail);
                if (Math.abs(j) == 2) put(i, 3, z + j, timber(Direction.Axis.X));
            }
            for (int j = 1; j <= deck / 2; j++) {
                put(x + side * j, 3, z + r + 1, timber(Direction.Axis.Z));
                put(x + side * j, 5, z + r + 1, j == deck / 2 ? beam.defaultBlockState() : frontRail);
            }
        }
        // Turn the race twice around the unloading court. Draw the entire wet
        // line before the banks so that adjacent segments remain continuous.
        for (int k = 3; k <= d - 6; k++) {
            int i = w - 6 - (k > z ? 2 : 0);
            leat(i, k, Math.abs(k - z + 4) <= 1 || Math.abs(k - z - 6) <= 1);
        }
        leat(w - 7, z, false);
        leat(w - 8, z, false);
        for (int k = 3; k <= d - 6; k++) bank(w - 6 - (k > z ? 2 : 0), k);
        bank(w - 7, z);
        bank(w - 8, z);
        for (int i = x + r + 1; i < w - 2; i++) lane(i, z + 6, 1, true);
        lamp(x - 4, d - 5);
        lamp(x + 4, d - 5);
        // Keep the existing sail plane and hub. A second spar behind each
        // linen tip gives thickness without touching the crank or the ladder.
        int front = z + r + 1;
        put(x, 13, front + 1, timber(Direction.Axis.Z));
        for (int[] vec : new int[][]{{1, 0}, {0, 1}, {-1, 0}, {0, -1}}) {
            int a = vec[0], b = vec[1];
            for (int j = 0; j <= 2; j++) {
                int i = x + 7 * a - (2 + j) * b;
                int y = 13 + 7 * b + (2 + j) * a;
                if (at(i, y, front) != null) put(i, y, front - 1, j == 0 ? beam : paint);
            }
        }
    }

    private void yard() {
        if (stage < 2) return;
        if (id.equals("A14")) {
            for (int k = 1; k <= d - 4; k++) {
                put(1, -1, k, board);
                put(w - 2, -1, k, board);
            }
            for (int i = 2; i < w - 2; i++) put(i, -1, d - 4, board);
            if (stage == 3) {
                post(2, d - 4, 4);
                post(6, d - 4, 4);
                for (int i = 1; i <= 7; i++)
                    for (int k = d - 5; k <= d - 3; k++) put(i, 5, k, i % 2 == 0 ? cap : board);
            }
            return;
        }
        barn(x, 0, 4, 7, 5);
        if (stage == 3) {
            boundary();
            for (int k = 5; k < d; k++) lane(x, k, 1, false);
            if (id.equals("A15")) put(3, 0, 6, BARREL);
            if (id.equals("A16")) {
                for (int i = 3; i <= 5; i++) put(i, 0, 7, i == 4 ? ANDESITE : stone);
                put(3, 1, 7, STONECUTTER);
            }
        }
    }

    private void shop() {
        if (stage < 2) return;
        int half = 3 + stage;
        int south = z + half;
        if (south + 1 >= d) return;
        int h = 3 + stage + (id.equals("B02") ? 1 : 0);
        for (int i = -2; i <= 2; i++) {
            put(x + i, h - 2, south + 1, timber(Direction.Axis.Z));
            put(x + i, h - 2, south + 2, i % 2 == 0 ? paint : plaster);
            put(x + i, h - 1, south + 2, cap);
        }
        for (int k = south + 1; k < d; k++) lane(x, k, 1, false);
        if (stage < 3) return;
        for (int sign : SIDES) {
            int i = x + sign * (half - 1);
            put(i, 0, south + 1, stone);
            put(i, 1, south + 1, OAK_LEAVES.defaultBlockState().setValue(PERSISTENT, true));
            put(x + sign * 2, h - 3, south + 1, beam);
        }
        if (id.equals("B03") || id.equals("B07")) {
            int chimney = h + half / 2 + 2;
            put(x + 2, chimney + 1, z - 1, BRICK_SLAB);
        }
    }
}
