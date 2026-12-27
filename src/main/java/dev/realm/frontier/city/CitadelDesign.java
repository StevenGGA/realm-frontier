package dev.realm.frontier.city;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** Detail the civic survey in local coordinates. No level or entity access. */
final class CitadelDesign {
    private final BlockPos base;
    private final Map<BlockPos, BlockState> plan;
    private final int width, depth, style;
    private final Block ashlar, cap, timber, planks, roof, crest, cloth;

    static void finish(String id, int stage, BlockPos base, int width, int depth, int style,
                       Map<BlockPos, BlockState> blocks) {
        if (stage < 2) return;
        CitadelDesign d = new CitadelDesign(base, width, depth, style, blocks);
        // These two gates receive their guardroom walls in phase two.
        if (id.equals("J12") && width == 17 && depth == 17) d.guardDoor(8, 8);
        if (id.equals("J14") && width == 51 && depth == 34) d.guardDoor(25, 7);
        if (stage == 3) d.draw(id);
    }

    private CitadelDesign(BlockPos origin, int w, int d, int region, Map<BlockPos, BlockState> blocks) {
        base = origin;
        width = w;
        depth = d;
        style = Math.floorMod(region, 6);
        plan = blocks;
        ashlar = style == 2 ? CUT_SANDSTONE : style == 5 ? BRICKS : STONE_BRICKS;
        cap = style == 2 ? SMOOTH_SANDSTONE : POLISHED_ANDESITE;
        timber = style == 2 ? STRIPPED_ACACIA_LOG : style == 1 ? SPRUCE_LOG : DARK_OAK_LOG;
        planks = style == 2 || style == 4 ? OAK_PLANKS : SPRUCE_PLANKS;
        roof = switch (style) {
            case 1, 3 -> DARK_OAK_PLANKS;
            case 2 -> RED_SANDSTONE;
            case 5 -> BRICKS;
            default -> DEEPSLATE_TILES;
        };
        crest = style == 2 ? CUT_SANDSTONE : DEEPSLATE_BRICKS;
        cloth = switch (style) {
            case 1 -> GREEN_WOOL;
            case 2, 4 -> CYAN_WOOL;
            case 5 -> ORANGE_WOOL;
            default -> RED_WOOL;
        };
    }

    private boolean inside(int x, int y, int z) {
        return x >= 0 && x < width && z >= 0 && z < depth && y >= -1;
    }

    private boolean empty(int x, int y, int z) {
        return inside(x, y, z) && !plan.containsKey(base.offset(x, y, z));
    }

    private void put(int x, int y, int z, Block b) {
        put(x, y, z, b.defaultBlockState());
    }

    private void put(int x, int y, int z, BlockState state) {
        if (inside(x, y, z)) plan.putIfAbsent(base.offset(x, y, z), state);
    }

    private void post(int x, int z, int bottom, int top, Block b) {
        for (int y = bottom; y <= top; ++y) put(x, y, z, b);
    }

    private void stairs(int x, int y, int z, Block kind, Direction up) {
        put(x, y, z, kind.defaultBlockState().setValue(HORIZONTAL_FACING, up));
    }

    // New upright or known full wall blocks. Never attach a rung to a wall post.
    private void ladder(int x, int z, int low, int top, Direction out) {
        int ax = x - out.getStepX(), az = z - out.getStepZ();
        if (!inside(ax, low, az)) return;
        for (int y = low; y <= top + 2; ++y) {
            if (!empty(x, y, z)) return;
            BlockState support = plan.get(base.offset(ax, y, az));
            if (y <= top && support != null && !support.is(cap) && !support.is(ashlar)
                    && !support.is(STONE_BRICKS) && !support.is(SPRUCE_LOG) && !support.is(DARK_OAK_LOG)
                    && !support.is(ACACIA_LOG) && !support.is(OAK_LOG)) return;
        }
        post(ax, az, low, top, timber);
        BlockState rung = LADDER.defaultBlockState().setValue(HORIZONTAL_FACING, out);
        for (int y = low; y <= top; ++y) put(x, y, z, rung);
    }

    // Short swallowtail above the roof. Two folds give it thickness from the road.
    private void standard(int x, int y, int z, int dx) {
        post(x, z, y, y + 6, SPRUCE_FENCE);
        for (int k = 1; k <= 5; ++k) {
            int a = x + k * dx, b = z + (k >= 3 ? 1 : 0);
            for (int h = 3; h <= 5; ++h) {
                if (h == 4 && k >= 4) continue;
                Block c = k == 2 && h == 4 ? WHITE_WOOL : cloth;
                if (k == 3) put(a, y + h, z, c);
                put(a, y + h, b, c);
            }
        }
    }

    private static boolean oct(int x, int z, int r) {
        return Math.max(Math.abs(x), Math.abs(z)) <= r && Math.abs(x) + Math.abs(z) <= r + (r + 1) / 2;
    }

    private void platform(int x, int y, int z, int r) {
        for (int i = -r; i <= r; ++i) for (int j = -r; j <= r; ++j)
            if (oct(i, j, r)) put(x+i, y, z+j, oct(i, j, r-1) ? planks : cap);
    }

    /** One continuous stepped shell. A drum can rise through the open middle. */
    private void helm(int x, int y, int z, int radius, int well) {
        for (int i = -radius; i <= radius; ++i) for (int j = -radius; j <= radius; ++j) {
            if (!oct(i, j, radius) || oct(i, j, well)) continue;
            int r = radius;
            while (r > 0 && oct(i, j, r-1)) --r;
            int k = radius - r;
            int h = y + (style == 1 && well < 0 ? k : (k+1)/2);
            boolean rib = i == 0 || j == 0 || Math.abs(i) == Math.abs(j);
            put(x+i, h, z+j, rib || k == 0 ? crest : roof);
            if (rib && k > 0) put(x+i, h-1, z+j, roof);
            if (k == 0 && (Math.abs(i) == 2 || Math.abs(j) == 2))
                put(x+i, h-1, z+j, timber);
        }
    }

    // Remove only the three plain bricks sealing the existing west supply barrel.
    private void guardDoor(int x, int z) {
        for (int y = 0; y < 3; ++y)
            plan.remove(base.offset(x-3, y, z), STONE_BRICKS.defaultBlockState());
    }

    private void landing(int x, int z) {
        plan.remove(base.offset(x, 7, z), COBBLESTONE_WALL.defaultBlockState());
        plan.remove(base.offset(x, 8, z), STONE_BRICKS.defaultBlockState());
    }

    /** Only J15 builds the entire curtain in phase three. Move a complete plain
     * five-block slice, never a previous storey, a roof or a piece of equipment. */
    private void fold(int x, int z, int dx, int dz, int shift) {
        BlockState[][] lift = new BlockState[5][9];
        for (int i = 0; i < 5; ++i) {
            int a = x+i*dx, b = z+i*dz;
            for (int y = 0; y <= 8; ++y) {
                BlockState s = plan.get(base.offset(a, y, b));
                if (y <= 6 && s == null) return;
                if (s != null && !s.is(STONE_BRICKS) && !s.is(COBBLESTONE_WALL)
                        && !s.is(COBBLESTONE) && !s.is(POLISHED_GRANITE) && !s.is(SANDSTONE)
                        && !s.is(SPRUCE_LOG) && !s.is(DARK_OAK_LOG) && !s.is(ACACIA_LOG) && !s.is(OAK_LOG)) return;
                if ((i+shift < 0 || i+shift >= 5) && !empty(a+dx*shift, y, b+dz*shift)) return;
                lift[i][y] = s;
            }
        }
        for (int i = 0; i < 5; ++i) for (int y = 0; y <= 8; ++y)
            if (lift[i][y] != null) plan.remove(base.offset(x+i*dx, y, z+i*dz));
        for (int i = 0; i < 5; ++i) for (int y = 0; y <= 8; ++y)
            if (lift[i][y] != null) put(x+(i+shift)*dx, y, z+(i+shift)*dz, lift[i][y]);
    }

    // A north stair inside the hall, a south stair out in the court, and a
    // sheltered last ascent to the signal drum. Floor openings precede infill.
    private void keep(int x, int z) {
        for (int i = -7; i <= 7; ++i) for (int j = -7; j <= 7; ++j) {
            if (!oct(i, j, 7)) continue;
            boolean edge = !oct(i, j, 6);
            boolean door = Math.abs(j) <= 1 || (j < 0 && Math.abs(i) <= 1);
            int a = x+i, b = z+j;
            put(a, -1, b, ashlar);
            if (edge) {
                if (!door) {
                    put(a, 0, b, crest);
                    if ((i+j)%3 != 0) post(a, b, 1, 2, ashlar);
                    else put(a, 1, b, OAK_FENCE);
                }
                put(a, 3, b, ashlar);
                if (j != 7 || Math.abs(i) > 2) put(a, 5, b, cap);
                put(a, 11, b, (i+j)%3 == 0 ? ashlar : SPRUCE_FENCE);
                if (Math.abs(i) == 3 && Math.abs(j) == 7 || Math.abs(j) == 3 && Math.abs(i) == 7) {
                    post(a, b, 6, 9, timber);
                    post(a, b, 12, 15, timber);
                    put(a, 9, b+(j == 7 ? 1 : 0), cap);
                }
            }
            put(a, 4, b, edge ? cap : planks);
            if (!((i == -5 || i == -4) && j >= -2 && j <= 3))
                put(a, 10, b, edge ? crest : planks);
            if (i == 0 || j == 0 || edge) put(a, 15, b, timber);
        }
        for (int i = -2; i <= 2; ++i) for (int h = 0; h < 5; ++h) {
            int b = z+12-h;
            post(x+i, b, -1, h-1, ashlar);
            stairs(x+i, h, b, STONE_BRICK_STAIRS, NORTH);
        }
        for (int i = -5; i <= -4; ++i) for (int h = 0; h < 6; ++h) {
            int b = z+3-h;
            post(x+i, b, 5, 4+h, planks);
            stairs(x+i, 5+h, b, SPRUCE_STAIRS, NORTH);
        }
        for (int side : new int[]{-1, 1}) {
            for (int j : new int[]{-3, 3}) {
                put(x+4*side, 0, z+j, BARREL);
                post(x+3*side, z+j, 0, 3, timber);
                post(x+3*side, z+j, 5, 9, timber);
            }
            put(x+3*side, 5, z+6, cap);
            put(x+3*side, 6, z+6, TORCH);
            put(x+2*side, 11, z+2, CARTOGRAPHY_TABLE);
            put(x+side, 11, z+2, planks);
            put(x+4*side, 11, z-4, BARREL);
            for (int j = -2; j <= 2; ++j) {
                put(x+6*side, 11, z+j, cap);
                put(x+6*side, 12, z+j, j == 0 ? WHITE_WOOL : cloth);
            }
        }
        put(x, 11, z+2, LECTERN);
        put(x+3, 5, z-2, CARTOGRAPHY_TABLE);
        put(x+4, 5, z-2, LECTERN);
        helm(x, 16, z, 8, 3);
        ladder(x+1, z-1, 11, 18, SOUTH);
        platform(x, 18, z, 3);
        for (int i : new int[]{-2, 2}) for (int j : new int[]{-2, 2})
            post(x+i, z+j, 19, 22, timber);
        for (int i = -3; i <= 3; ++i) for (int j = -3; j <= 3; ++j)
            if (oct(i, j, 3) && !oct(i, j, 2)) put(x+i, 19, z+j, SPRUCE_FENCE);
        helm(x, 23, z, 4, -1);
        standard(x, style == 1 ? 28 : 26, z, 1);
    }

    private void castle() {
        for (int z = 20; z <= 36; ++z)
            fold(62, z, 1, 0, -Math.min(6, Math.min(z-19, 37-z)));
        for (int x = 26; x <= 40; ++x)
            fold(x, 60, 0, 1, Math.min(3, Math.min(x-25, 41-x)));
        for (int x : new int[]{17, 50}) {
            guardDoor(x, 62);
            gate(x, 62);
        }
        for (int x : new int[]{5, 62}) for (int z : new int[]{5, 61}) watch(x, z);
        firingLine(4);
        post(48, 13, 10, 16, timber);
        keep(31, 43);
        // Both gate axes run past the keep. The centre stair ends between them.
        for (int x : new int[]{17, 50}) for (int z = 34; z <= 67; ++z)
            for (int i = -2; i <= 2; ++i) put(x+i, -1, z, Math.abs(i) == 2 ? cap : ANDESITE);
        // The east fold carries an open, climbable redoubt, not another closed box.
        for (int i : new int[]{-3, 3}) for (int j : new int[]{-3, 3}) {
            post(59+i, 28+j, -1, 5, ashlar);
            post(59+i, 28+j, 7, 11, timber);
        }
        landing(56, 28);
        ladder(55, 28, 0, 6, WEST);
        platform(59, 6, 28, 5);
        for (int i = -5; i <= 5; ++i) for (int j = -5; j <= 5; ++j) {
            if (!oct(i,j,5) || oct(i,j,4) || (Math.abs(j) >= 4 && i <= 0)) continue;
            put(59+i, 7, 28+j, (i+j)%2 == 0 ? ashlar : SPRUCE_FENCE);
        }
        put(61, 7, 28, CARTOGRAPHY_TABLE);
        put(61, 7, 29, BARREL);
        helm(59, 12, 28, 5, -1);
        // A second entry to the south wall from inside the parade court.
        landing(33, 63);
        ladder(33, 62, 0, 6, NORTH);
        for (int x = 29; x <= 37; ++x) if (x != 33)
            put(x, 7, 66, x == 31 || x == 35 ? CARTOGRAPHY_TABLE : cap);
        for (int z = 60; z <= 64; ++z) post(41, z, 5, 6, ashlar);
        landing(37, 5);
        ladder(37, 6, 0, 6, SOUTH);
    }

    // A real firing lane. Targets are already present in WardCivic. A hit powers
    // the neighbouring note block. Keep the sound outlet directly above it open.
    private void firingLine(int offset) {
        int x = 19+offset;
        for (int z = 9+offset; z <= 21+offset; z += 4) {
            for (int j = -1; j <= 1; ++j) {
                post(x+1, z+j, 0, 2, j == 0 ? planks : timber);
                put(x+1, 3, z+j, cap);
            }
            post(x, z+1, 0, 1, planks);
            put(x, 2, z+1, NOTE_BLOCK);
            put(x-6, 0, z, WHITE_CARPET);
        }
    }

    /** Span the entry without a single pier on the central five-wide route.
     * A public flight from the south and a west ladder join the review walk. */
    private void drill(boolean horse) {
        if (!horse) firingLine(0);
        put(14, 0, 3, horse ? BARREL : CARTOGRAPHY_TABLE);
        put(18, 0, 3, horse ? CAULDRON : LECTERN);
        for (int x : new int[]{7, 10, 23, 28}) {
            for (int z : new int[]{27, 30}) {
                post(x, z, -1, 0, ashlar);
                post(x, z, 1, 3, timber);
            }
        }
        for (int h = 0; h < 5; ++h) for (int x = 20; x <= 22; ++x) {
            post(x, 33-h, -1, h-1, ashlar);
            stairs(x, h, 33-h, STONE_BRICK_STAIRS, NORTH);
        }
        for (int x = 7; x <= 26; ++x) for (int z = 27; z <= 29; ++z) {
            put(x, 4, z, z == 28 ? planks : timber);
            if ((z == 27 || z == 29 && (x < 20 || x > 22)) && (x < 12 || x > 14) && x > 10 && x < 24)
                put(x, 5, z, SPRUCE_FENCE);
        }
        platform(8, 4, 29, 3);
        ladder(8, 33, 0, 4, SOUTH);
        put(7, 5, 29, BARREL);
        put(9, 5, 29, horse ? CAULDRON : FLETCHING_TABLE);
        for (int i = -3; i <= 3; ++i) for (int j = -3; j <= 3; ++j)
            if (oct(i,j,3) && !oct(i,j,2) && i < 2 && !(i == 0 && j == 3))
                put(8+i, 5, 29+j, SPRUCE_FENCE);
        platform(26, 4, 29, 3);
        for (int x : new int[]{24, 28}) for (int z : new int[]{27, 31})
            post(x, z, 5, 8, timber);
        for (int x = 25; x <= 27; ++x) {
            put(x, 5, 32, SPRUCE_FENCE);
            put(x, 5, 26, SPRUCE_FENCE);
        }
        put(26, 5, 29, CARTOGRAPHY_TABLE);
        put(27, 5, 29, LECTERN);
        put(28, 5, 30, BARREL);
        helm(26, 9, 29, 4, -1);
        standard(26, style == 1 ? 14 : 12, 29, -1);
        for (int x : new int[]{12, 20}) {
            post(x, 28, 0, 3, timber);
            put(x, 3, 29, cloth);
        }
        for (int x = 14; x <= 18; ++x) for (int z = 0; z < 34; ++z)
            put(x, -1, z, Math.abs(x-16) == 2 ? cap : horse ? COARSE_DIRT : ANDESITE);
    }

    /** A manned gate has two independent corridors at x=-2..2 and +5..6.
     * Buttresses are entirely outside both. The original south ladder is at -4. */
    private void gate(int x, int z) {
        put(x-6, 0, z-1, CARTOGRAPHY_TABLE);
        put(x-6, 0, z+1, LECTERN);
        put(x+4, 7, z, BARREL);
        put(x+3, 7, z, CARTOGRAPHY_TABLE);
        for (int sign : new int[]{-1, 1}) {
            for (int i : new int[]{-7, -3, 3, 7}) {
                int a = x+i, b = z+sign*4;
                post(a, b, -1, 1, ashlar);
                post(a, b, 2, 5, Math.abs(i) == 3 ? timber : ashlar);
                put(a, 6, b, cap);
                if (Math.abs(i) == 7) {
                    post(a, b+sign, -1, 1, ashlar);
                    put(a, 2, b+sign, TORCH);
                    post(a, b, 7, 8, crest);
                } else {
                    post(a, b, 7, 9, cloth);
                    put(a, 10, b, WHITE_WOOL);
                }
            }
            for (int i = -2; i <= 2; ++i)
                put(x+i, 6, z+4*sign, i == 0 ? CHISELED_STONE_BRICKS : crest);
        }
    }

    // Project an eight-sided gallery from the highest occupied sentry level.
    private void watch(int x, int z) {
        platform(x, 9, z, 4);
        for (int i = -4; i <= 4; ++i) for (int j = -4; j <= 4; ++j) {
            if (!oct(i,j,4) || oct(i,j,3)) continue;
            put(x+i, 10, z+j, (i+j)%2 == 0 ? SPRUCE_FENCE : cap);
            if (i == 0 || j == 0) {
                put(x+i, 8, z+j, timber);
                put(x+i, 11, z+j, TORCH);
            }
        }
        put(x+1, 10, z, CARTOGRAPHY_TABLE);
        put(x+1, 10, z+1, BARREL);
        put(x-1, 5, z+1, LECTERN);
    }

    private void wall() {
        for (int x : new int[]{1, 6, 10, 15}) for (int sign : new int[]{-1, 1}) {
            int z = 8+sign*3;
            post(x, z, -1, 4, ashlar);
            post(x, z+sign, -1, 1, ashlar);
            stairs(x, 2, z+sign, STONE_BRICK_STAIRS, sign == 1 ? NORTH : SOUTH);
            put(x, 5, z, crest);
            put(x, 6, z, cap);
            put(x, 7, z, TORCH);
        }
        for (int x = 6; x <= 10; ++x) for (int z = 3; z <= 5; ++z) {
            put(x, 6, z, planks);
            if (z == 3 || x == 6 || x == 10) put(x, 7, z, SPRUCE_FENCE);
        }
        landing(8, 6);
        put(9, 7, 4, BARREL);
    }

    private void borderFort() {
        watch(8, 7);
        gate(25, 7);
        // Covered inspection pier on one side, open ramp to the map desk on the other.
        for (int z : new int[]{17, 23, 29}) for (int x : new int[]{17, 21}) {
            post(x, z, -1, 0, ashlar);
            post(x, z, 1, 4, timber);
        }
        for (int x = 16; x <= 22; ++x) for (int z = 16; z <= 30; ++z) {
            if ((z == 16 || z == 30) && (x == 16 || x == 22)) continue;
            put(x, -1, z, cap);
            put(x, 5+Math.max(0, 2-Math.abs(x-19)), z, x == 19 ? crest : roof);
        }
        for (int z : new int[]{18, 20, 26, 28}) put(18, 0, z, BARREL);
        put(20, 0, 23, LECTERN);
        platform(31, 2, 24, 3);
        for (int x : new int[]{29, 33}) for (int z : new int[]{22, 26}) post(x, z, -1, 1, ashlar);
        for (int h = 0; h < 3; ++h) for (int x = 30; x <= 32; ++x) {
            post(x, 30-h, -1, h-1, ashlar);
            stairs(x, h, 30-h, STONE_BRICK_STAIRS, NORTH);
        }
        put(31, 3, 23, CARTOGRAPHY_TABLE);
        put(32, 3, 23, LECTERN);
    }

    private void range(boolean magic) {
        for (int x : new int[]{4, 8, 12}) {
            post(x, 0, -1, 1, planks);
            put(x, 2, 0, NOTE_BLOCK);
            for (int d : new int[]{6, 11, 16, 21}) put(x, 0, d, d == 21 ? RED_CARPET : WHITE_CARPET);
        }
        for (int z : new int[]{3, 9, 15, 21}) for (int x : new int[]{1, 14}) {
            post(x, z, 3, 4, timber);
            put(x, 5, z, TORCH);
        }
        put(11, 0, 27, BARREL);
        put(10, 0, 27, magic ? LECTERN : CRAFTING_TABLE);
    }

    /** A gantry and timber wheel, deliberately static. No simulated motor. */
    private void siegeYard() {
        for (int x : new int[]{36, 48}) {
            post(x, 23, -1, 9, timber);
            for (int z = 10; z <= 23; ++z) put(x, 9, z, timber);
            for (int z : new int[]{10, 23}) {
                int side = x == 36 ? 1 : -1;
                for (int k = 1; k <= 3; ++k) put(x+side*k, 5+k, z, planks);
            }
        }
        for (int x = 36; x <= 48; ++x) {
            put(x, 9, 23, timber);
            put(x, 9, 16, timber);
        }
        for (int j = -4; j <= 4; ++j) for (int h = -4; h <= 4; ++h) {
            int r = j*j + h*h;
            if (r >= 12 && r <= 20) put(42, 9+h, 16+j, crest);
            else if (r < 12 && (j == 0 || h == 0 || Math.abs(j) == Math.abs(h)))
                put(42, 9+h, 16+j, planks);
        }
        for (int z : new int[]{8, 14, 20, 26}) {
            put(37, 0, z, BARREL);
            put(47, 0, z, z == 14 ? CRAFTING_TABLE : planks);
        }
    }

    private void council() {
        for (int s : new int[]{-1, 1}) {
            int x = 16+s*3;
            put(x, 0, 4, LECTERN);
            put(x+s, 0, 4, CARTOGRAPHY_TABLE);
            post(x, 3, 1, 4, cloth);
            put(x, 5, 3, timber);
            post(x+s*4, 3, 0, 2, BOOKSHELF);
            put(16+s*13, 0, 10, BARREL);
            post(16+s*5, 15, -1, 0, cap);
            post(16+s*5, 15, 1, 3, timber);
        }
        // Raised front pediment above the existing public walkway.
        for (int i = -6; i <= 6; ++i) {
            int h = 6+(6-Math.abs(i))/2;
            for (int z = 13; z <= 16; ++z) {
                post(16+i, z, 5, h-1, z == 16 ? RED_TERRACOTTA : timber);
                put(16+i, h, z, i != 0 ? roof : z == 16 ? CHISELED_STONE_BRICKS : crest);
            }
        }
    }

    private void fieldStation(String id) {
        boolean aid = id.equals("J10"), store = id.equals("J07");
        // The middle aisle and both side doors remain free for stretchers.
        for (int x : new int[]{4, 12}) {
            put(x, 0, 12, aid ? CAULDRON : BARREL);
            post(x, 14, -1, 0, cap);
            post(x, 14, 1, 2, timber);
            put(x, 3, 14, TORCH);
        }
        put(6, 0, 3, aid ? BARREL : store ? CRAFTING_TABLE : CARTOGRAPHY_TABLE);
        put(10, 0, 3, LECTERN);
        for (int x = 6; x <= 10; ++x) for (int z = 11; z <= 16; ++z)
            put(x, -1, z, x == 6 || x == 10 ? cap : planks);
        if (store) {
            for (int x : new int[]{3, 13}) {
                put(x, 0, 5, BARREL);
                put(x, 0, 9, BARREL);
            }
        } else {
            for (int x : new int[]{5, 11}) post(x, 12, -1, 3, timber);
            for (int x = 4; x <= 12; ++x) for (int z = 10; z <= 13; ++z)
                put(x, 4+(Math.abs(x-8) <= 2 ? 1 : 0), z,
                    x%3 == 0 ? timber : aid ? WHITE_WOOL : cloth);
        }
    }

    private void hall(boolean supply) {
        // Issue at the west counter and book returns at the east one.
        put(11, 0, 5, supply ? CRAFTING_TABLE : LECTERN);
        put(11, 0, 6, supply ? BARREL : BOOKSHELF);
        put(22, 0, 6, supply ? BARREL : LECTERN);
        put(27, 5, 8, supply ? BARREL : CARTOGRAPHY_TABLE);
        for (int x : new int[]{14, 19}) {
            post(x, 11, -1, 0, cap);
            post(x, 11, 1, 3, timber);
        }
        for (int x = 14; x <= 19; ++x) for (int z = 10; z <= 12; ++z)
            put(x, 4, z, supply ? roof : planks);
        if (!supply) {
            for (int x : new int[]{6, 10}) for (int z : new int[]{8, 10})
                stairs(x, 0, z, SPRUCE_STAIRS, SOUTH);
        }
    }

    private void civic(String id) {
        switch (id) {
            case "I01" -> {
                int x = (width-9)/2+4, z = (depth-9)/2+4;
                put(x+2, 0, z-1, LECTERN);
                put(x+2, 5, z+1, BARREL);
                put(x-1, 5, z+1, CARTOGRAPHY_TABLE);
            }
            case "I02" -> {
                for (int x : new int[]{8, 25}) {
                    put(x-2, 0, 10, LECTERN);
                    put(x+2, 0, 10, x == 8 ? BARREL : CARTOGRAPHY_TABLE);
                    for (int j = -3; j <= 3; ++j) if (Math.abs(j) > 1)
                        put(x+j, 5, 5, BOOKSHELF);
                }
                for (int x : new int[]{14, 18}) {
                    post(x, 11, -1, 0, ashlar);
                    post(x, 11, 1, 4, timber);
                }
                for (int x = 13; x <= 19; ++x) for (int z = 9; z <= 12; ++z)
                    put(x, 5+Math.max(0,2-Math.abs(x-16)), z, x == 16 ? crest : roof);
            }
            case "I03" -> council();
            case "I04" -> {
                put(10, 0, 9, LECTERN);
                put(6, 5, 6, CARTOGRAPHY_TABLE);
                put(10, 5, 6, BOOKSHELF);
            }
            case "I05" -> {
                put(4, 0, 8, CRAFTING_TABLE);
                put(13, 0, 10, BARREL);
            }
            case "I06" -> {
                for (int x = 20; x <= 30; ++x) {
                    int h = Math.min(x-20, 30-x);
                    put(x, 7+h/2, 8, timber);
                    if (h%2 == 0) post(x, 8, 7, 6+h/2, planks);
                }
                put(24, 0, 6, STONECUTTER);
                put(27, 0, 6, CRAFTING_TABLE);
                put(22, 0, 9, BARREL);
            }
            case "I07" -> {
                put(10, 0, 9, BARREL);
                put(11, 0, 9, LECTERN);
                put(9, 5, 6, CARTOGRAPHY_TABLE);
            }
            case "I08" -> {
                put(10, 0, 5, LECTERN);
                put(6, 0, 9, BARREL);
                put(10, 0, 9, BARREL);
            }
            case "I09" -> {
                put(6, 0, 9, LECTERN);
                for (int x : new int[]{5, 11}) for (int z : new int[]{5, 9}) put(x, 5, z, BARREL);
            }
            case "I10" -> {
                post(7, 7, 10, 14, timber);
                put(6, 0, 14, CARTOGRAPHY_TABLE);
                put(10, 0, 14, LECTERN);
            }
            case "I11" -> {
                put(6, 1, 10, LECTERN);
                put(10, 0, 5, CARTOGRAPHY_TABLE);
            }
            case "I12" -> {
                put(10, 0, 5, LECTERN);
                put(6, 5, 9, LECTERN);
                put(10, 5, 9, BARREL);
            }
            default -> { }
        }
    }

    private void draw(String id) {
        switch (id) {
            case "J15" -> { if (width == 68 && depth == 68) castle(); }
            case "J14" -> { if (width == 51 && depth == 34) borderFort(); }
            case "J13" -> watch((width-9)/2+4, (depth-9)/2+4);
            case "J12" -> gate(8, 8);
            case "J11" -> wall();
            case "J02", "J04" -> { if (width == 34 && depth == 34) drill(id.equals("J04")); }
            case "J03", "J05" -> range(id.equals("J05"));
            case "J08" -> siegeYard();
            case "J01", "J07", "J10" -> fieldStation(id);
            case "J06", "J09" -> hall(id.equals("J06"));
            default -> civic(id);
        }
    }
}
