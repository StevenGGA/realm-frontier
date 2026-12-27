package dev.realm.frontier.city;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import static net.minecraft.world.level.block.Blocks.*;

/** Only the five process bays of UNION. Local Y is the top course of
 * masonry, not the standing position. The shafts are reserved at every Y. */
final class UnionDeck {
    private static final Block WEB = POLISHED_DEEPSLATE;
    private static final Block FLANGE = DEEPSLATE_TILES;
    private static final Block GRILLE = CYAN_STAINED_GLASS;
    private static final Block JOINT = CHISELED_TUFF_BRICKS;
    private static final Block STRIPE = SMOOTH_STONE;

    private enum Bay {
        Q(25, 25, 12, YELLOW_TERRACOTTA),
        M(59, 25, 9, GREEN_TERRACOTTA),
        W(59, 42, 6, CYAN_TERRACOTTA),
        P(25, 42, 3, RED_TERRACOTTA),
        STORE(59, 59, 0, PURPLE_TERRACOTTA);

        final int x, z, h;
        final Block color;
        Bay(int x, int z, int h, Block color) {
            this.x = x;
            this.z = z;
            this.h = h;
            this.color = color;
        }
    }

    private final BlockPos base;
    private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
    private final Block foot, tread, glass;

    static Map<BlockPos, BlockState> plan(BlockPos base, int style) {
        UnionDeck deck = new UnionDeck(base, style);
        // The original machines' deck, ramps and markings always take precedence.
        for (Bay b : Bay.values()) deck.substructure(b);
        deck.serviceSpine();
        for (Bay b : Bay.values()) {
            deck.frame(b);
            deck.floor(b);
            deck.mark(b);
        }
        deck.transitions();
        UnionGallery.add(base,deck.blocks);
        return deck.blocks;
    }

    private UnionDeck(BlockPos base, int style) {
        this.base = base;
        int region = Math.floorMod(style, 6);
        foot = switch (region) {
            case 1 -> STONE_BRICKS;
            case 2 -> CUT_SANDSTONE;
            case 3 -> MUD_BRICKS;
            case 5 -> BRICKS;
            default -> TUFF_BRICKS;
        };
        tread = region == 2 ? SMOOTH_SANDSTONE : region == 5 ? POLISHED_GRANITE : POLISHED_ANDESITE;
        glass = region == 2 || region == 5 ? ORANGE_STAINED_GLASS : LIGHT_BLUE_STAINED_GLASS;
    }

    private static Bay bay(int x, int z) {
        if (x >= 17 && x <= 84 && z >= 17 && z <= 50)
            return z <= 33 ? (x <= 50 ? Bay.Q : Bay.M) : (x <= 50 ? Bay.P : Bay.W);
        if (x >= 51 && x <= 84 && z >= 51 && z <= 67) return Bay.STORE;
        throw new IllegalArgumentException("Outside UNION bay " + x + "," + z);
    }

    private void set(int x, int y, int z, BlockState state) {
        Bay b = bay(x, z);
        int u = x - b.x, v = z - b.z;
        if ((u == 0 || u == 17) && v >= -2 && v <= 0) return;
        if (y < 0 || y >= b.h + 6 || (y > b.h && Math.abs(v) < 7))
            throw new IllegalArgumentException("UNION clearance " + x + "," + y + "," + z);
        blocks.put(base.offset(x, y, z), state);
    }

    private void put(int x, int y, int z, Block block) {
        set(x, y, z, block.defaultBlockState());
    }

    private void paving(int left, int right, int front, int back, int y, Block material) {
        for (int x = left; x <= right; x++)
            for (int z = front; z <= back; z++) put(x, y, z, material);
    }

    /** Continuous stone apron with long drainage bands. The same zero course
     * runs below the four raised bays and meets the low warehouse threshold.
     * All six shaft cells per bay still go through set()'s exclusion. */
    private void substructure(Bay b) {
        for (int u = -8; u <= 25; u++) for (int v = -8; v <= 8; v++) {
            int x = b.x + u, z = b.z + v;
            boolean seam = x == 49 || x == 52 || z == 33 || z == 34;
            boolean kerb = u == 6 || u == 10 || v == 1 || v == 4;
            Block material = seam ? DEEPSLATE_BRICKS : kerb ? POLISHED_TUFF :
                v <= -5 || v >= 5 ? STONE_BRICKS : ANDESITE;
            put(x, 0, z, material);
        }
        if (b.h == 0) return;
        for (int axle : new int[]{b.x, b.x + 17}) shaftBay(b, axle);

        // Flared masonry feet and dark transverse lintels under the actual
        // support points checked by UnionFlow.foundation. Keep both streets open.
        for (int u : new int[]{-2, 2, 15, 19}) {
            int x = b.x + u;
            for (int sign : new int[]{-1, 1}) {
                int z = b.z + 3 * sign;
                int outer = z + sign * (sign > 0 ? 2 : 1);
                if (b.h > 3) {
                    for (int j = Math.min(z, outer); j <= Math.max(z, outer); j++)
                        put(x, b.h - 1, j, WEB);
                    put(x, b.h - 2, z + sign, JOINT);
                }
                for (int y = 1; y < b.h - 1; y++)
                    put(x, y, outer, y <= 2 ? foot : y == b.h - 2 ? JOINT : WEB);
            }
        }

        // Brick springers pick up the overhang. Leave the three central
        // service lanes full height even below the low pressing floor.
        for (int u : new int[]{-5, 3, 13, 22}) {
            int x = b.x + u;
            for (int sign : new int[]{-1, 1}) {
                int z = b.z + (sign < 0 ? -5 : 6);
                for (int dx = -1; dx <= 1; dx++) {
                    put(x + dx, 1, z, foot);
                    if (b.h > 3) put(x + dx, 2, z, dx == 0 ? JOINT : STONE_BRICKS);
                    put(x + dx, b.h - 1, z, WEB);
                }
                for (int y = 3; y < b.h - 1; y++) {
                    // Recess the springer beside the elevated walk.
                    if (sign > 0 && (y == 4 || y == 5)) continue;
                    put(x, y, z, y == 3 || y == b.h - 2 ? JOINT : DEEPSLATE_BRICKS);
                }
            }
        }
    }

    /** Pair of open service wells below the shaft seats. There are no dummy
     * shafts or storage blocks here. Glazing is on the sides, not in the bore. */
    private void shaftBay(Bay b, int x) {
        for (int dx : new int[]{-1, 1}) {
            for (int y = 1; y < b.h; y++) {
                boolean band = y == 1 || y == 3 || y == b.h - 1;
                put(x + dx, y, b.z - 2, band ? JOINT : WEB);
                put(x + dx, y, b.z, band ? foot : WEB);
                if (band || y == 2 || y == b.h - 2)
                    put(x + dx, y, b.z - 1, band ? FLANGE : GRILLE);
            }
        }
        for (int z : new int[]{b.z - 3, b.z + 1}) {
            for (int dx = -1; dx <= 1; dx++) {
                put(x + dx, 1, z, foot);
                put(x + dx, b.h - 1, z, WEB);
            }
            if (b.h > 3) {
                put(x, 2, z, GRILLE);
                for (int dx : new int[]{-1, 1}) put(x + dx, 2, z, JOINT);
                set(x, b.h - 2, z, JACK_O_LANTERN.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, z < b.z ? Direction.EAST : Direction.WEST));
            }
        }
    }

    /** The +3 walk joins the north galleries to the wash bay down the
     * otherwise empty central slot. Its south elbow meets the existing low
     * landing. No new upper work surface, and two clear blocks below. */
    private void serviceSpine() {
        gallery(21, 80, 31);
        gallery(55, 79, 48);
        // The original P landing ends at x=53. Bridge the last metre on
        // its south lane, clear of the bearing over the north lane.
        put(54, 3, 49, WEB);
        for (int z = 33; z <= 47; z++) {
            for (int x = 51; x <= 53; x++) put(x, 3, z, x == 51 ? WEB : tread);
            if (z >= 35 && z <= 46) {
                if (z == 35 || z == 40 || z == 46) put(51, 4, z, JOINT);
                else set(51, 4, z, IRON_BARS.defaultBlockState()
                    .setValue(BlockStateProperties.NORTH, true).setValue(BlockStateProperties.SOUTH, true));
            }
        }
        // Only the outer shoes touch the ground. No post punctures the
        // transverse service street below or the P-to-store flight above.
        for (int z : new int[]{37, 42, 47}) {
            put(51, 1, z, foot);
            put(51, 2, z, WEB);
        }
        for (int n = 0; n < 3; n++) {
            for (int z = 31; z <= 32; z++) {
                flightStep(18 + n, z, n + 1, Direction.EAST);
                flightStep(83 - n, z, n + 1, Direction.WEST);
            }
            for (int z = 48; z <= 49; z++) flightStep(82 - n, z, n + 1, Direction.WEST);
        }
    }

    private void flightStep(int x, int z, int height, Direction up) {
        for (int y = 1; y < height; y++) put(x, y, z, y == 1 ? foot : WEB);
        tread(x, height, z, up);
    }

    private void gallery(int left, int right, int z) {
        for (int x = left; x <= right; x++) {
            boolean pier = x == left || x == right || x == 28 || x == 38 || x == 47 ||
                x == 54 || x == 62 || x == 72;
            put(x, 3, z, pier ? WEB : tread);
            put(x, 3, z + 1, pier ? WEB : POLISHED_TUFF);
            if (x >= 51 && x <= 53) continue;
            put(x, 3, z + 2, WEB);
            rail(x, 4, z + 2, pier);
            if (pier) {
                put(x, 1, z + 2, foot);
                put(x, 2, z + 2, JOINT);
            }
        }
    }

    /** At grade a two-wide service street runs east-west below each pair
     * of bays. The longitudinal aisles line up with the open end of STORE. */
    private void frame(Bay b) {
        if (b.h == 0) return;
        // Keep the original full-block lighting and build phase. The carved side
        // faces the beam at v=1, or the rear of the ground-level service bench.
        BlockState light = JACK_O_LANTERN.defaultBlockState()
            .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        paving(b.x - 8, b.x + 25, b.z + 2, b.z + 3, 0, tread);
        paving(b.x + 7, b.x + 9, b.z - 8, b.z + 8, 0, tread);
        for (int u : new int[]{-5, 3, 13, 22}) {
            int x = b.x + u;
            for (int v : new int[]{-4, 5}) {
                int z = b.z + v;
                for (int y = 0; y < b.h; y++) {
                    Block part = y == 0 ? foot : y == b.h - 1 ? JOINT : y % 4 == 1 ? b.color : WEB;
                    put(x, y, z, part);
                }
                for (int dx : new int[]{-1, 1}) {
                    put(x + dx, 0, z, foot);
                    put(x + dx, 1, z, JOINT);
                    if (b.h >= 6) put(x + dx, b.h - 2, z, WEB);
                }
            }
            if (b.h >= 6) for (int v = -6; v <= 6; v++)
                set(x, b.h - 1, b.z + v, v == 2 ? light : WEB.defaultBlockState());
        }
        // Pier-to-pier bracing in the two long faces, never through the aisle.
        for (int v : new int[]{-4, 5}) {
            int z = b.z + v;
            for (int u = -5; u <= 22; u++) {
                int x = b.x + u;
                // A continuous two-block headroom through the lowest girder.
                if (u >= 7 && u <= 9 && b.h == 3) continue;
                put(x, b.h - 1, z, FLANGE);
                if (b.h < 6) continue;
                int start = u < 3 ? -5 : u < 13 ? 3 : 13;
                int end = u < 3 ? 3 : u < 13 ? 13 : 22;
                int inset = Math.min(u - start, end - u);
                if (inset > 0) {
                    int brace = b.h - 2 - Math.min(inset, b.h - 4);
                    if (brace > 2 || u < 7 || u > 9) put(x, brace, z, WEB);
                    if (b.h >= 9) put(x, 1 + inset, z, inset == 1 ? JOINT : foot);
                }
            }
        }
        if (b.h >= 6) {
            // A maintenance bench off the cross aisle. Nothing touches an axle.
            paving(b.x + 4, b.x + 6, b.z, b.z + 1, 0, foot);
            put(b.x + 4, 1, b.z, CRAFTING_TABLE);
            put(b.x + 5, 1, b.z, b == Bay.W ? CAULDRON : SMITHING_TABLE);
            put(b.x + 6, 1, b.z, WEB);
            set(b.x + 6, 2, b.z, light);
        }
    }

    /** Solid machine shoes between two open-grid inspection strips. The outer
     * corners stay open except where the landings actually need them. */
    private void floor(Bay b) {
        for (int u = -5; u <= 22; u++) for (int v = -6; v <= 6; v++) {
            int x = b.x + u, z = b.z + v;
            Block material = tread;
            if (v == -6 || v == 6) material = u % 4 == 0 ? WEB : GRILLE;
            else if (v == 5 || v == -5) material = u % 5 == 0 ? STRIPE : b.color;
            else if (u == -5 || u == 22) material = (v & 1) == 0 ? WEB : b.color;
            else if (u == 3 || u == 13 || v == -4) material = POLISHED_TUFF;
            else if (u >= 6 && u <= 11 && (v == -2 || v == 1)) material = glass;
            else if (v == 3 && (u == -4 || u == 4)) material = u < 0 ? BLUE_TERRACOTTA : ORANGE_TERRACOTTA;
            put(x, b.h, z, material);
        }
        for (int side : new int[]{-1, 1}) {
            int z = b.z + side * 7;
            for (int u = -5; u <= 22; u++) {
                int x = b.x + u;
                if (opening(b, side, x)) continue;
                put(x, b.h, z, WEB);
                rail(x, b.h + 1, z, u == -5 || u == 22 || (u + 5) % 6 == 0);
            }
        }
        // Walk around each end without stepping through the operating line.
        for (int u : new int[]{-6, 23}) for (int v = -4; v <= 5; v++)
            put(b.x + u, b.h, b.z + v, (v & 1) == 0 ? GRILLE : WEB);
        // Match the five colour-coded side gates of the outer stairways.
        boolean west = b == Bay.Q || b == Bay.P;
        int half = b == Bay.STORE ? 6 : b.z == 25 ? 4 : 2;
        for (int v = -half; v <= half; v++) for (int i = 0; i < 3; i++)
            put(west ? 17 + i : 84 - i, b.h, b.z + v, Math.abs(v) == half ? b.color : tread);
    }

    private static boolean opening(Bay b, int side, int x) {
        return switch (b) {
            case Q -> side > 0 && x >= 46;
            case M -> side > 0 && (x <= 56 || x >= 77 && x <= 80);
            case W -> side < 0 && (x <= 56 || x >= 77 && x <= 80) || side > 0 && x == 54;
            case P -> x >= 46 || side > 0 && x <= 30;
            case STORE -> side < 0 && (x == 54 || x >= 66 && x <= 68)
                || side > 0 && (x >= 57 && x <= 61 || x >= 65 && x <= 70 || x >= 74 && x <= 78);
        };
    }

    private void rail(int x, int y, int z, boolean post) {
        if (post) put(x, y, z, JOINT);
        else set(x, y, z, IRON_BARS.defaultBlockState().setValue(BlockStateProperties.EAST, true)
            .setValue(BlockStateProperties.WEST, true));
    }

    private void mark(Bay b) {
        switch (b) {
            case Q -> {
                for (int x : new int[]{32, 39, 46}) arrow(b, x, 30, Direction.EAST);
            }
            case M -> {
                for (int x : new int[]{61, 68, 75}) arrow(b, x, 30, Direction.EAST);
                arrow(b, 79, 31, Direction.SOUTH);
            }
            case W -> {
                for (int x : new int[]{73, 66, 59}) arrow(b, x, 37, Direction.WEST);
            }
            case P -> {
                arrow(b, 45, 37, Direction.WEST);
                arrow(b, 35, 41, Direction.SOUTH);
                for (int x : new int[]{39, 46}) arrow(b, x, 47, Direction.EAST);
            }
            case STORE -> {
                for (int x : new int[]{61, 68, 75}) arrow(b, x, 54, Direction.EAST);
                for (int u : new int[]{14, 20})
                    for (int i = -1; i <= 1; i++) put(b.x + u + i, 0, b.z + 4, b.color);
            }
        }
    }

    private void arrow(Bay b, int x, int z, Direction dir) {
        int dx = dir.getStepX(), dz = dir.getStepZ();
        for (int j = -1; j <= 1; j++) {
            int a = x - dx * Math.abs(j) + dz * j, k = z - dz * Math.abs(j) - dx * j;
            put(a, b.h, k, STRIPE);
            put(a - dx, b.h, k - dz, b.color);
        }
        put(x - 3 * dx, b.h, z - 3 * dz, b.color);
    }

    private void tread(int x, int y, int z, Direction up) {
        set(x, y, z, POLISHED_DEEPSLATE_STAIRS.defaultBlockState()
            .setValue(BlockStateProperties.HORIZONTAL_FACING, up));
    }

    private void transitions() {
        // Q -> M along the south lip, W -> P along the north lip.
        across(32, 1, 12, 9, true);
        across(35, -1, 6, 3, false);
        // Two-wide stair down the east end of the mill.
        paving(77, 80, 31, 32, 9, Bay.M.color);
        paving(77, 80, 34, 37, 6, Bay.W.color);
        south(78, 33, 9);

        // P and STORE only meet diagonally. The low landing occupies the
        // unused SW corner of W, below and outside its machine rectangle.
        paving(46, 53, 48, 49, 3, Bay.P.color);
        paving(51, 54, 51, 54, 0, Bay.STORE.color);
        paving(54, 57, 53, 54, 0, Bay.STORE.color);
        south(52, 50, 3);
        for (int x = 46; x <= 50; x++) {
            put(x, 3, 50, WEB);
            rail(x, 4, 50, x == 46 || x == 50);
        }
        // Receive the external press incline at z=51 and the low generator
        // sill at z=68. The middle gap below P is the undercroft entrance.
        paving(20, 30, 49, 50, 3, tread);
        for (int x : new int[]{22, 28}) for (int z = 49; z <= 50; z++)
            put(x, 3, z, Bay.P.color);
        for (int x = 32; x <= 34; x++) tread(x, 0, 50, Direction.NORTH);
        paving(66, 68, 51, 54, 0, tread);
        for (int x : new int[]{57, 65, 74}) {
            int end = x == 65 ? 70 : x + 4;
            paving(x, end, 65, 67, 0, tread);
            for (int z = 65; z <= 67; z++) {
                put(x, 0, z, Bay.STORE.color);
                put(end, 0, z, Bay.STORE.color);
            }
        }
    }

    private void across(int z, int outside, int high, int low, boolean east) {
        for (int x = 46; x <= 56; x++) {
            int level = (x <= 50) == east ? high : low;
            int n = east ? x - 51 : 50 - x;
            boolean step = n >= 0 && n < 3;
            int top = step ? high - n : level;
            put(x, level, z - outside, tread);
            for (int y = level; y <= top; y++) {
                put(x, y, z, WEB);
                put(x, y, z + outside, WEB);
            }
            if (step) tread(x, top, z, east ? Direction.WEST : Direction.EAST);
            else put(x, top, z, STRIPE);
            rail(x, top + 1, z + outside, step || x == 46 || x == 56);
        }
    }

    private void south(int left, int z, int height) {
        for (int n = 0; n < 3; n++) {
            int top = height - n;
            for (int x = left - 1; x <= left + 2; x++) {
                for (int y = height - 3; y <= top; y++) put(x, y, z + n, WEB);
                if (x == left - 1 || x == left + 2) put(x, top + 1, z + n, JOINT);
                else tread(x, top, z + n, Direction.NORTH);
            }
        }
    }
}
