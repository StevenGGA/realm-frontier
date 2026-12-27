package dev.realm.frontier.city;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/**
 * Upper works for the seven shore trades. Called on the cumulative drawing,
 * preserving its earlier layers. All offsets are from the NW standing block, never a water
 * level or a town centre. Only the independent WHARF jobs build over the water.
 */
final class WaterfrontDesign {
    private final BlockPos base;
    private final Map<BlockPos, BlockState> plan;
    private final int w, d, c, k;
    private final Block wood, board, stone, stripe, tile, cap;
    private static final int[] SIDES = {-1, 1};

    static void finish(String id, int stage, BlockPos base, int width, int depth, int style,
                       Map<BlockPos, BlockState> blocks) {
        if (id == null || stage != 3 || width < 17 || depth < 17) return;
        WaterfrontDesign shore = new WaterfrontDesign(base, width, depth, style, blocks);
        switch (id) {
            case "F02" -> shore.fishMarket();
            case "F03", "F04" -> {
                if (depth < 34) return;
                shore.roadLink();
                if ("F03".equals(id)) shore.exchange();
                else shore.gantry();
            }
            case "F09" -> { if (width >= 51 && depth >= 34) shore.admiralty(); }
            case "F10" -> shore.lightHouse();
            case "F11" -> { if (width >= 51 && depth >= 68) shore.hangar(); }
            case "F12" -> { if (width >= 51 && depth >= 68) shore.aerodrome(); }
        }
    }

    private WaterfrontDesign(BlockPos base, int width, int depth, int style, Map<BlockPos, BlockState> blocks) {
        this.base = base;
        plan = blocks;
        w = width;
        d = depth;
        c = width / 2;
        k = depth / 2;
        int region = Math.floorMod(style, 6);
        wood = switch (region) {
            case 1 -> STRIPPED_SPRUCE_LOG;
            case 2 -> STRIPPED_ACACIA_LOG;
            case 3, 4 -> STRIPPED_OAK_LOG;
            default -> STRIPPED_DARK_OAK_LOG;
        };
        board = region == 2 ? ACACIA_PLANKS : region == 1 || region == 4 ? SPRUCE_PLANKS : OAK_PLANKS;
        stone = region == 2 ? CUT_SANDSTONE : region == 5 ? BRICKS : STONE_BRICKS;
        stripe = switch (region) {
            case 1 -> GREEN_WOOL;
            case 2 -> CYAN_WOOL;
            case 3 -> ORANGE_WOOL;
            case 4 -> BLUE_WOOL;
            case 5 -> YELLOW_WOOL;
            default -> RED_WOOL;
        };
        tile = region == 2 ? RED_SANDSTONE : region == 5 ? BRICKS : DEEPSLATE_TILES;
        cap = region == 2 ? RED_SANDSTONE_SLAB : region == 5 ? BRICK_SLAB : DEEPSLATE_TILE_SLAB;
    }

    private void add(int x, int y, int z, BlockState state) {
        if (x < 0 || z < 0 || x >= w || z >= d || y < -1 || y > 43) return;
        plan.putIfAbsent(base.offset(x, y, z), state);
    }

    private void add(int x, int y, int z, Block block) {
        add(x, y, z, block.defaultBlockState());
    }

    private void post(int x, int z, int low, int high, Block block) {
        for (int y = low; y <= high; y++) add(x, y, z, block);
    }

    private void across(int left, int right, int y, int z) {
        BlockState beam = wood.defaultBlockState().setValue(AXIS, Direction.Axis.X);
        for (int x = left; x <= right; x++) add(x, y, z, beam);
    }

    private void along(int x, int y, int north, int south) {
        BlockState beam = wood.defaultBlockState().setValue(AXIS, Direction.Axis.Z);
        for (int z = north; z <= south; z++) add(x, y, z, beam);
    }

    // Each west-facing run has a full backing column on its east. The site
    // scheduler installs ladders after the frame, see SiteBuild.Change.phase.
    private void access(int x, int z, int deck) {
        for (int y = 0; y <= deck + 2; y++)
            if (plan.containsKey(base.offset(x, y, z))) return;
        for (int y = 0; y <= deck; y++) {
            BlockState b = plan.get(base.offset(x + 1, y, z));
            if (b != null && !b.is(wood) && !b.is(stone) && !b.is(POLISHED_DEEPSLATE)
                    && !b.is(board) && !b.is(BRICKS) && !b.is(WHITE_TERRACOTTA)
                    && !b.is(STRIPPED_SPRUCE_WOOD) && !b.is(SMOOTH_SANDSTONE)) return;
        }
        pile(x + 1, z, deck);
        add(x, -1, z, stone);
        BlockState ladder = LADDER.defaultBlockState().setValue(HORIZONTAL_FACING, Direction.WEST);
        for (int y = 0; y <= deck; y++) add(x, y, z, ladder);
    }

    // Squared foot, salt line and a contrasting collar, always on the plot itself.
    private void pile(int x, int z, int top) {
        post(x, z, -1, 1, stone);
        post(x, z, 2, top - 2, wood);
        add(x, top - 1, z, POLISHED_DEEPSLATE);
        add(x, top, z, wood);
    }

    private void pennant(int x, int y, int z, int side, int length, Block colour) {
        for (int n = 1; n <= length; n++) {
            int drop = n > length / 2 ? 1 : 0;
            add(x + n * side, y - drop, z, colour);
            if (n < length) add(x + n * side, y - 1 - drop, z, n == 1 ? WHITE_WOOL : colour);
        }
    }

    // A catenary net drying between two sheer legs. Alternate open meshes
    // keep the view through to the water from the auction aisle.
    private void fishMarket() {
        int rail = 11;
        add(11, 0, 5, LOOM);
        add(12, 0, 5, CRAFTING_TABLE);
        for (int x : new int[]{3, w - 4}) {
            pile(x, rail, 13);
            along(x, 9, rail - 3, rail + 2);
            post(x, rail + 2, 7, 8, CHAIN);
            add(x, 6, rail + 2, WHITE_WOOL);
            add(x, 5, rail + 2, RED_WOOL);
        }
        pennant(3, 13, rail, 1, 4, stripe);
        across(2, w - 3, 11, rail);
        for (int x = 4; x < w - 4; x++) {
            int edge = Math.min(x - 3, w - 4 - x);
            int low = 9 - (edge + 1) / 2;
            for (int y = low + 1; y < 11; y++)
                if (x % 2 == 0 || y % 2 == 0) add(x, y, rail, SPRUCE_FENCE);
            add(x, low, rail, (x & 1) == 0 ? WHITE_WOOL : stripe);
        }
    }

    // At contiguous berths the neighbouring plot starts immediately beyond
    // the apron. Turn east within the site and join the road at its cross arm.
    private void roadLink() {
        for (int x = c; x < w; x++) add(x, -1, d - 1, stone);
        for (int z = d - 10; z < d; z++) {
            add(w - 2, -1, z, board);
            add(w - 1, -1, z, stone);
        }
    }

    // Open-ended hall. Three fabric bays are stretched corner-to-corner,
    // with a separate clock face visible above the street frontage.
    private void exchange() {
        int left = 3, right = w - 4;
        int north = 17, south = d - 5;
        for (int x : new int[]{left, right}) {
            for (int z : new int[]{north, south}) pile(x, z, 15);
            along(x, 13, north - 2, south + 1);
            add(x, 16, south, LANTERN);
        }
        for (int n = 0; n < 3; n++) {
            int a = north + (south - north) * n / 3;
            int b = north + (south - north) * (n + 1) / 3;
            across(left, right, 13, a);
            for (int z = a + 1; z < b; z++) {
                int cut = Math.min(z - a, b - z) / 2;
                for (int x = left + cut; x <= right - cut; x++) {
                    int hem = Math.min(x - left, right - x) - cut;
                    int lift = Math.min(3, Math.min(hem, Math.min(z - a, b - z)));
                    add(x, 13 - lift, z, hem == 0 || z == a + 1 ? stripe : WHITE_WOOL);
                }
            }
        }
        across(left, right, 13, south);
        for (int x : new int[]{c - 2, c + 2}) post(x, south, 14, 17, wood);
        for (int i = -3; i <= 3; i++) for (int j = -3; j <= 3; j++) {
            int r = i * i + j * j;
            if (r <= 10) add(c + i, 17 + j, south, r >= 8 ? tile :
                    (i == 0 || j == 0) && r == 4 ? stripe : WHITE_TERRACOTTA);
        }
        post(c, south + 1, 17, 19, POLISHED_DEEPSLATE);
        add(c + 1, 17, south + 1, POLISHED_DEEPSLATE);
        add(c + 2, 17, south + 1, POLISHED_DEEPSLATE);
        add(c, 21, south, cap);
        pennant(left, 15, north, 1, 4, stripe);
    }

    // Twin longitudinal lattice rails and a transverse bridge crane. The fall
    // hangs inside the site, high enough to leave the warehouse front open.
    private void gantry() {
        int north = 3, south = d - 10, trolley = k + 3;
        for (int x : new int[]{2, w - 3}) {
            for (int z : new int[]{north, k, south}) {
                pile(x, z, 18);
                for (int s : SIDES) for (int t = 1; t <= 3; t++) {
                    int p = z + s * t;
                    if (p >= north && p <= south) add(x, 11 + t, p, wood);
                }
            }
            along(x, 15, north - 2, south + 2);
            along(x, 18, north - 2, south + 2);
            for (int z = north - 2; z <= south + 2; z++) {
                int t = Math.floorMod(z - north, 4);
                add(x, t == 0 || t == 3 ? 16 : 17, z, POLISHED_DEEPSLATE);
            }
        }
        for (int z : new int[]{trolley - 1, trolley + 1, south}) {
            across(1, w - 2, 18, z);
            across(1, w - 2, 21, z);
            for (int x = 1; x < w - 1; x++) {
                if (z == trolley + 1 && x < 4) continue;
                int t = (x - 1) % 4;
                add(x, t == 0 || t == 3 ? 19 : 20, z, POLISHED_DEEPSLATE);
                if (x % 4 == 1) post(x, z, 19, 20, wood);
                if (z == south) add(x, 22, z, x % 4 < 2 ? YELLOW_WOOL : BLACK_WOOL);
            }
        }
        for (int x : new int[]{2, w - 3}) {
            post(x, south, 19, 23, wood);
            add(x, 24, south, LANTERN);
        }
        for (int x = c - 2; x <= c + 2; x++) {
            along(x, 18, trolley - 1, trolley + 1);
            add(x, 19, trolley, x == c ? tile : board);
        }
        for (int s : SIDES) {
            post(c + 2 * s, trolley, 12, 17, CHAIN);
            post(c + 2 * s, trolley, 10, 11, POLISHED_DEEPSLATE);
        }
        across(c - 2, c + 2, 10, trolley);
        // A ladder through the cab floor behind the lift leaves the existing
        // rope pulley at z=17 and the frogport at z=27 free.
        access(1, 22, 18);
        for (int x = 1; x <= 4; x++) for (int z = 18; z <= 23; z++) {
            add(x, 18, z, board);
            if ((x == 1 || x == 4 || z == 18 || z == 23) && !(x == 1 && z == 22)) {
                add(x, 19, z, stripe);
                post(x, z, 20, 21, (x == 1 || x == 4) && (z == 18 || z == 23) ?
                        wood : LIGHT_BLUE_STAINED_GLASS);
            }
            add(x, 22, z, cap);
        }
        add(3, 19, 20, CARTOGRAPHY_TABLE);
        add(3, 20, 20, LANTERN);
    }

    /** Faceted lookouts flank the parade gate. The signal yard leaves the
     * centre of the square open and carries the two international side colours. */
    private void admiralty() {
        int line = d - 6;
        for (int s : SIDES) {
            int x = c + s * (c - 7);
            for (int a : SIDES) for (int b : SIDES) pile(x + 3 * a, line + 2 * b, 17);
            access(x - 1, line + 1, 17);
            for (int i = -5; i <= 5; i++) for (int j = -5; j <= 5; j++) {
                int u = Math.abs(i), v = Math.abs(j);
                int radius = Math.max(Math.max(u, v), ((u + v) * 2 + 2) / 3);
                if (radius > 5) continue;
                int ax = x + i, az = line + j;
                add(ax, 17, az, radius == 5 ? tile : board);
                if (radius == 5) add(ax, 18, az, STONE_BRICK_WALL);
                if (radius == 4) {
                    add(ax, 18, az, stone);
                    post(ax, az, 19, 20, i % 3 == 0 || j % 3 == 0 ? wood : LIGHT_BLUE_STAINED_GLASS);
                    add(ax, 21, az, wood);
                }
                add(ax, 22 + (5 - radius) / 2, az, radius == 5 ? cap : tile);
            }
            add(x + 1, 18, line + 1, CARTOGRAPHY_TABLE);
            add(x + 1, 19, line + 1, LANTERN);
            post(x, line, 24, 30, wood);
            across(x - 3, x + 3, 26, line);
            add(x, 31, line, LANTERN);
            pennant(x, 30, line, -s, 6, s < 0 ? RED_WOOL : GREEN_WOOL);
            for (int a : SIDES) {
                add(x + 3 * a, 25, line, CHAIN);
                add(x + 3 * a, 24, line, a == s ? stripe : WHITE_WOOL);
            }
        }
        // A dark transom and a projecting ivory anchor on the public side.
        across(7, w - 8, 15, line);
        across(7, w - 8, 17, line);
        for (int x = 8; x < w - 8; x += 3) add(x, 16, line, wood);
        for (int i = -5; i <= 5; i++)
            post(c + i, line, 13 + Math.abs(i) / 3, 22 - Math.abs(i) / 3, BLUE_WOOL);
        int face = line + 1;
        post(c, face, 14, 21, WHITE_WOOL);
        for (int i = -2; i <= 2; i++) add(c + i, 19, face, WHITE_WOOL);
        for (int s : SIDES) for (int n = 1; n <= 4; n++) {
            add(c + n * s, 14 + n / 3, face, WHITE_WOOL);
            if (n >= 3) add(c + n * s, 16, face, WHITE_WOOL);
        }
    }

    private void lightHouse() {
        // Extend the existing second landing. The entire central shaft,
        // the glass lens and the lightning rod are outside this annulus.
        int z = 7, deck = 17;
        access(c - 6, z, deck);
        for (int i = -7; i <= 7; i++) for (int j = -7; j <= 7; j++) {
            int r2 = i * i + j * j;
            if (r2 < 16 || r2 > 49) continue;
            int a = c + i, b = z + j;
            add(a, deck, b, r2 > 36 ? tile : board);
            if (r2 > 36) add(a, deck + 1, b, OAK_FENCE);
            if (r2 == 32) {
                post(a, b, deck - 2, deck - 1, wood);
                post(a, b, deck + 1, deck + 3, wood);
                add(a, deck + 4, b, LANTERN);
            }
            if (r2 >= 20 && r2 <= 32) add(a, 26, b, cap);
        }
        for (int s : SIDES) {
            for (int a : SIDES) {
                across(c + 3 * s - 1, c + 3 * s + 1, deck - 1, z + 4 * a);
                along(c + 3 * s, deck - 1, z + 3 * a - 1, z + 3 * a + 1);
            }
            post(c + 5 * s, z + 2, deck + 1, deck + 5, wood);
            pennant(c + 5 * s, deck + 5, z + 2, -s, 2, s < 0 ? RED_WOOL : GREEN_WOOL);
        }
    }

    /** Paired laminated bow ribs. The long roof monitor admits light between
     * the assembly bays. The rib feet stay clear of the central launch line. */
    private void hangar() {
        int radius = c - 2, end = d - 5;
        for (int z = 4; z <= end; z += 8) {
            for (int s : SIDES) {
                int foot = c + s * radius;
                pile(foot, z, 17);
                for (int y = 8; y < 17; y++)
                    add(foot - s * ((y - 8) / 2), y, z, wood);
            }
        }
        for (int s : SIDES) {
            along(c + s * radius, 17, 3, end);
            pile(c + s * radius, end, 17);
        }
        for (int i = -radius; i <= radius; i++) {
            int a = Math.abs(i);
            int h = crown(a, radius);
            int below = a == radius ? 17 : crown(a + 1, radius);
            for (int z = 3; z <= end; z++) {
                boolean rib = (z - 4) % 8 == 0 || z == end || z == 3;
                if (rib) {
                    post(c + i, z, below - 1, h, wood);
                    add(c + i, h + 1, z, cap);
                } else if (a >= radius - 3 || a <= 4) {
                    add(c + i, h, z, a == 0 || a == 4 || a == radius ? tile :
                            a <= 4 ? LIGHT_BLUE_STAINED_GLASS : board);
                }
            }
        }
        // Suspend a full-size propeller study from the street-end arch.
        // Its lowest tip is above the work line, including the long keel.
        int face = end + 1;
        post(c, face, 22, 31, wood);
        add(c, 22, face + 1, POLISHED_ANDESITE);
        for (int s : SIDES) {
            for (int n = 1; n <= 7; n++) {
                int u = n / 3;
                Block blade = n >= 6 ? stripe : board;
                add(c + s * n, 22 + s * u, face + 1, blade);
                add(c - s * u, 22 + s * n, face + 1, blade);
                if (n >= 2 && n <= 6) {
                    add(c + s * n, 22 + s * (u - 1), face + 1, blade);
                    add(c - s * (u - 1), 22 + s * n, face + 1, blade);
                }
            }
            int x = c + 4 * s;
            along(x, crown(4, radius) - 1, 3, end);
            for (int z = 4; z <= end; z += 8) {
                post(x, z, crown(4, radius) - 4, crown(4, radius) - 2, CHAIN);
                add(x, crown(4, radius) - 5, z, stripe);
            }
        }
    }

    private static int crown(int offset, int radius) {
        double p = (double) offset / radius;
        return 17 + (int) Math.round(14 * Math.sqrt(Math.max(0, 1 - p * p)));
    }

    private void aerodrome() {
        int x = 11;
        // The static packet uses the western berth. Keep x=24..35 clear of
        // new overhead work between the north awning and the boarding deck.
        int y = 32, z = k - 6;
        packet(x, y, z);
        pile(x, z - 20, y + 1);
        add(x, y + 2, z - 20, LANTERN);
        for (int t = -2; t <= 2; t++) across(x - 2, x + 2, y - 3, z - 20 + t);
        int floor = y - 11;
        access(x + 8, z - 3, floor);
        for (int a = x + 3; a <= x + 10; a++) {
            for (int b = z - 4; b <= z - 2; b++) {
                add(a, floor, b, board);
                if (b != z - 3) add(a, floor + 1, b, SPRUCE_FENCE);
            }
            if (a >= x + 5) add(a, floor - 1 - (a - x - 5), z - 4, wood);
        }
        for (int b = z - 4; b <= z - 2; b++)
            add(x + 10, floor + 1, b, b == z - 3 ? wood : SPRUCE_FENCE);
        pile(x + 9, z - 4, floor);
        add(x + 10, floor + 2, z - 3, LANTERN);

        // Swept wing over the southern ticket hall, behind all three mast
        // ladders. Two glazed strips keep daylight on the original ridge.
        int spine = d - 8;
        for (int n = 0; n <= 40; n++) {
            int station = 5 + n;
            int span = 2 + (int) Math.round(4 * Math.sin(Math.PI * n / 40));
            int high = 13 + Math.abs(n - 20) / 5;
            if (n == 0 || n == 40) pile(station, spine, high);
            add(station, high, spine, wood);
            for (int i = -span; i <= span; i++) {
                int h = high + (i * i + 3) / 7;
                Block skin = Math.abs(i) == span || n % 8 == 0 ? stripe :
                        Math.abs(i) == 1 ? LIGHT_BLUE_STAINED_GLASS : WHITE_WOOL;
                add(station, h, spine + i, skin);
                if (n % 8 == 0 || i == 0) add(station, h - 1, spine + i, wood);
            }
        }
    }

    /** Static, moored mail dirigible. Each longitudinal station is a hollow
     * elliptical frame. The difference to the next station caps the nose and
     * stern without filling the gas bag or spawning an entity. */
    private void packet(int x, int y, int z) {
        int[] radius = {6,6,6,6,6,6,6,6,5,5,5,5,4,4,4,3,3,2,1,0};
        for (int t = -19; t <= 19; t++) {
            int q = Math.abs(t);
            int r = radius[q], next = q == 19 ? 0 : radius[q + 1];
            boolean hoop = q == 6 || q == 13 || q == 17;
            for (int i = -r; i <= r; i++) for (int j = -r; j <= r; j++) {
                int a = i * i + j * j;
                if (a > r * r + r / 2) continue;
                int outward = a + 2 * Math.max(Math.abs(i), Math.abs(j)) + 1;
                if (a <= next * next + next / 2 && outward <= r * r + r / 2) continue;
                Block cloth = hoop || q >= 18 ? wood : j == 0 || j == -1 || (q < 5 && j == 4) ?
                        stripe : j < -3 ? LIGHT_GRAY_WOOL : WHITE_WOOL;
                add(x + i, y + j, z + t, cloth);
            }
        }
        // Vertical rudder and two swept stabilisers at the aft taper.
        for (int n = 0; n <= 5; n++) {
            int span = 3 + n;
            for (int u = 0; u <= span; u++) {
                Block skin = u == span || n == 5 ? stripe : WHITE_WOOL;
                add(x, y + u, z + 12 + n, skin);
                for (int s : SIDES) add(x + s * u, y, z + 12 + n, skin);
            }
        }
        along(x, y - 7, z - 9, z + 9);
        for (int t : new int[]{-6, 6}) {
            across(x - 3, x + 3, y - 8, z + t);
            for (int s : SIDES) {
                post(x + s * 3, z + t, y - 7, y - 5, CHAIN);
                post(x + s * 2, z + t, y - 10, y - 8, wood);
            }
        }
        for (int t = -7; t <= 7; t++) {
            int span = Math.abs(t) < 6 ? 2 : 1;
            for (int i = -span; i <= span; i++) {
                add(x + i, y - 11, z + t, board);
                add(x + i, y - 8, z + t, tile);
                if (i == 2 && t == -3) continue; // two-high door to boarding bridge
                if (Math.abs(i) == span || Math.abs(t) == 7) {
                    add(x + i, y - 10, z + t, wood);
                    add(x + i, y - 9, z + t, t % 3 == 0 ? wood : LIGHT_BLUE_STAINED_GLASS);
                }
            }
        }
        along(x, y - 12, z - 6, z + 6);
        add(x, y - 10, z - 6, CARTOGRAPHY_TABLE);
        add(x, y - 9, z - 6, LANTERN);
        // Two wooden engine nacelles with stopped, three-spoke propellers.
        for (int side : SIDES) {
            int hub = x + 5 * side;
            int rim = x + side * 2;
            across(Math.min(rim, hub), Math.max(rim, hub), y - 9, z + 2);
            along(hub, y - 9, z, z + 4);
            add(hub, y - 9, z + 5, POLISHED_ANDESITE);
            for (int i = 1; i <= 2; i++) {
                add(hub, y - 9 + i, z + 5, board);
                add(hub + i, y - 9 - (i + 1) / 2, z + 5, board);
                add(hub - i, y - 9 - (i + 1) / 2, z + 5, board);
            }
        }
    }
}
