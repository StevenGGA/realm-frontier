package dev.realm.frontier.world;

import java.util.LinkedHashMap;
import java.util.Map;

/** A world-independent architectural drawing. Integer coordinates are relative to the raised plaza. */
final class SitePlan {
    static final int RX = 15, RZ = 15;
    static final int SOUTH = 0, EAST = 1, NORTH = 2, WEST = 3;
    static final String[] LANDMARKS = {"风车与谷仓", "井架与吊笼", "双烟道炭窑", "轧辊与水槽", "拱券与陶模", "白帆与引航灯"};
    static final String[] FLAGS = {"lime", "red", "black", "cyan", "yellow", "blue"};
    private static final String[] TIMBERS = {"oak", "spruce", "dark_oak", "mangrove", "jungle", "cherry"};
    private static final String[] ROOFS = {"mud_brick", "deepslate_tile", "polished_blackstone_brick",
        "oxidized_cut_copper", "red_sandstone", "prismarine_brick"};
    private static final String[] PLASTER = {"white_terracotta", "light_gray_terracotta", "packed_mud",
        "calcite", "smooth_sandstone", "white_concrete"};
    private static final String[] PAVING = {"packed_mud", "tuff_bricks", "polished_deepslate",
        "polished_andesite", "cut_sandstone", "spruce_planks"};
    record Cell(int x, int y, int z) {}
    record Brick(String id, int face, boolean upper) {}
    final Map<Cell, Brick> cells = new LinkedHashMap<>();
    final int type;
    final String roof, timber, plaster, flag, deck;

    private SitePlan(int type) {
        this.type = type;
        roof = ROOFS[type];
        timber = TIMBERS[type];
        plaster = PLASTER[type];
        flag = FLAGS[type];
        deck = PAVING[type];
    }

    static SitePlan draw(int type) { return draw(type,false); }
    static SitePlan draw(int type, boolean small) {
        SitePlan a = new SitePlan(type);
        a.ground();
        a.house(-3, -6, SOUTH, 4, 3, 2, true);
        a.house(7, -5, SOUTH, 3, 3, 1, false);
        a.house(-8, 3, EAST, 3, 2, 1, false);
        if (!small) {
            a.house(-12, -6, SOUTH, 2, 3, 1, false);
            a.house(-10, 12, EAST, 2, 2, 1, false);
            a.house(10, 12, WEST, 2, 2, 1, false);
            a.quays();
        }
        a.market();
        a.landmark();
        a.court();
        if (small) a.cells.keySet().removeIf(c -> Math.abs(c.x) > 11 || Math.abs(c.z) > 10);
        return a;
    }

    private void put(int x, int y, int z, String id) { face(x, y, z, id, -1); }
    private void face(int x, int y, int z, String id, int direction) {
        cells.put(new Cell(x, y, z), new Brick(id, direction, false));
    }
    private void column(int x, int z, int from, int top, String id) {
        for (int y = from; y <= top; y++) put(x, y, z, id);
    }
    private void ground() {
        for (int x = -RX; x <= RX; x++) for (int z = -RZ; z <= RZ; z++) {
            boolean road = Math.abs(x) <= 1 || Math.abs(z - 12) < 2 || Math.abs(x) == 12 || Math.abs(z - 1) <= 1 || (x >= -4 && x <= -2 && z <= 2)
                || (x >= 4 && x <= 8 && z >= -2 && z <= 3) || (z >= 5 && z <= 7 && x > -7);
            String tile = road ? (Math.floorMod(3*x + 7*z, 9) == 0 ? "andesite" : "stone_bricks") : deck;
            if (x == 0 || z == 1) tile = type == 5 ? "stripped_spruce_wood" : "polished_andesite";
            if (Math.abs(x) == RX || Math.abs(z) == RZ) tile = "cobblestone";
            put(x, 0, z, tile);
            if (Math.abs(z) == RZ && Math.abs(x) < 3) face(x, 0, z, "stone_brick_stairs", z > 0 ? NORTH : SOUTH);
            if (Math.abs(x) == RX && Math.abs(z - 1) < 2) face(x, 0, z, "stone_brick_stairs", x > 0 ? WEST : EAST);
        }
        for (int side : new int[]{-1, 1}) {
            for (int x = 4; x <= 10; x++) put(x * side, 1, 10, "spruce_fence");
            for (int z = 4; z <= 9; z++) put(11 * side, 1, z, "spruce_fence");
            for (int z : new int[]{-1, 8}) {
                int x = side * 2;
                put(x, 1, z, "stone_brick_wall");
                column(x, z, 2, 3, "spruce_fence");
                put(x, 4, z, "lantern");
            }
        }
    }

    // All three interiors have real openings and are entered from public streets.
    private void house(int ox, int oz, int turn, int w, int d, int floors, boolean hall) {
        class Local {
            Cell at(int x, int y, int z) {
                return turn == EAST ? new Cell(ox + z, y, oz - x) : turn == WEST ? new Cell(ox - z, y, oz + x) : new Cell(ox + x, y, oz + z);
            }
            void b(int x, int y, int z, String id) { cells.put(at(x,y,z), new Brick(id, -1, false)); }
            void s(int x, int y, int z, String id, int face, boolean top) {
                cells.put(at(x,y,z), new Brick(id, (face + turn) % 4, top));
            }
        }
        Local h = new Local();
        int eave = floors * 4 + 1;
        for (int x = -w; x <= w; x++) for (int z = -d; z <= d; z++) {
            boolean front = z == d;
            boolean perimeter = Math.abs(x) == w || Math.abs(z) == d;
            boolean door = front && Math.abs(x) <= (hall ? 1 : 0);
            h.b(x, 0, z, timber + "_planks");
            if (hall && !(x == -w + 1 && z < d)) h.b(x, 4, z, timber + "_planks");
            if (!perimeter) continue;
            boolean pillar = (Math.abs(x) == w && (Math.abs(z) == d || z == 0))
                || (Math.abs(z) == d && Math.abs(x) == (hall ? 2 : 1));
            for (int y = 1; y <= eave; y++) {
                if (door && y <= 3) continue;
                boolean window = (y % 4 == 2 || y % 4 == 3)
                    && (Math.abs(z) == d ? Math.abs(x) == w-1 || hall && x == 0 : Math.abs(z) == 1);
                String id = y == 1 ? "stone_bricks" : pillar ? "stripped_dark_oak_log"
                    : (y % 4 == 0 || y == eave) ? "dark_oak_wood"
                    : window ? (type == 4 ? "yellow_stained_glass" : "light_blue_stained_glass") : plaster;
                h.b(x, y, z, id);
            }
        }
        // Stair flights, cross beams, loft openings, seating and work surfaces.
        if (hall) {
            for (int i = 0; i < 4; i++) h.s(-w + 1, i+1, 2-i, timber + "_stairs", NORTH, false);
            h.b(-w+1, 4, -2, timber + "_planks");
            for (int x = -2; x <= 2; x++) {
                h.b(x, 4, d+1, timber + "_planks");
                h.b(x, 5, d+1, timber + "_fence");
            }
            for (int dx : new int[]{-1,1}) {
                h.s(dx, 3, d, timber + "_stairs", dx < 0 ? WEST : EAST, true);
                h.s(dx*2, 3, d+1, "dark_oak_stairs", NORTH, true);
                h.s(dx*2, 7, d+1, flag + "_wall_banner", SOUTH, false);
                h.b(dx*3, 5, d+1, "spruce_slab");
            }
            h.b(1, 5, 0, "cartography_table");
            h.b(2, 5, 0, "lantern");
        } else {
            h.s(1, 3, d+1, flag + "_wall_banner", SOUTH, false);
            h.s(-1, 3, d+1, "spruce_stairs", NORTH, true);
            h.b(-1, 4, d+1, "lantern");
        }
        h.b(w-1, 1, -d+1, "crafting_table");
        h.b(w-1, 2, -d+1, "lantern");
        h.s(w-1, 1, 1, timber + "_stairs", EAST, false);
        for (int side : new int[]{-1,1}) {
            h.s(side*(w-1), 1, d+1, "spruce_stairs", NORTH, true);
            for (int z = -d-1; z <= d+1; z++)
                h.s(side*w, eave-1, z, "dark_oak_stairs", side == -1 ? EAST : WEST, true);
        }
        // Overhanging stair planes with contrasting bargeboards, solid gables and capped ridges.
        for (int x = -w-1; x <= w+1; x++) {
            int rise = w + 1 - Math.abs(x);
            boolean shallow = (type == 3 || type == 5 || type == 4 && !hall);
            int y = eave + (shallow ? rise / 2 : rise);
            for (int z = -d-1; z <= d+1; z++) {
                String trim = Math.abs(z) == d+1 ? "dark_oak" : roof;
                if (x == 0 || shallow && rise % 2 == 0) h.b(x, y, z, trim + "_slab");
                else h.s(x, y, z, trim + "_stairs", x < 0 ? EAST : WEST, false);
                if (Math.abs(z) == d) {
                    for (int gy = eave; gy < y; gy++)
                        h.b(x, gy, z, gy == eave || x == 0 ? "dark_oak_wood" : plaster);
                }
            }
        }
        if (hall) {
            h.b(0, eave+2, d+1, "chiseled_stone_bricks");
            int ridge = eave + (type == 3 || type == 5 ? (w+1)/2 : w+1);
            h.b(0, ridge, 0, "dark_oak_wood");
            h.b(0, ridge+1, 0, "stripped_spruce_log");
            h.b(0, ridge+2, 0, flag + "_banner");
        }
    }

    private void market() {
        for (int x = 4; x <= 10; x++) {
            for (int z = 4; z <= 8; z++) {
                int height = z == 6 ? 5 : 4;
                put(x, height, z, x % 2 == 0 ? flag + "_wool" : "white_wool");
                if (z == 6) put(x, 4, z, "spruce_wood");
            }
            if (x > 4 && x < 10) put(x, 1, 7, "spruce_planks");
        }
        for (int x : new int[]{4,10}) for (int z : new int[]{4,8}) {
            column(x, z, 1, 3, "spruce_fence");
            put(x, 5, z, "lantern");
        }
        put(5, 2, 7, "lantern");
        put(9, 2, 7, flag + "_carpet");
        for (int x : new int[]{-10,-6}) {
            put(x, 1, 8, "mossy_cobblestone");
            column(x, 8, 2, 3, "azalea_leaves");
            put(x, 4, 8, "flowering_azalea_leaves");
        }
    }

    private void court() {
        for (int x = -4; x <= -2; ++x) for (int z = 4; z <= 6; ++z) {
            if (x == -3 && z == 5) put(x, 1, z, "blue_stained_glass");
            else put(x, 1, z, "stone_brick_slab");
        }
        for (int x : new int[]{-4,-2}) {
            column(x, 5, 2, 3, "oak_fence");
            for (int z = 4; z <= 6; z++) face(x, 4, z, roof+"_stairs", x == -4 ? EAST : WEST);
        }
        for (int z = 4; z <= 6; z++) put(-3, 5, z, roof + "_slab");
        put(-3, 4, 5, "spruce_wood");
        put(-3, 3, 5, "chain");
    }

    private void landmark() {
        switch (type) {
            case 0 -> {
                // Four swept linen sails, each with its canvas on the trailing edge.
                int x = -3, y = 10, z = -1;
                put(x, y, z-1, "spruce_wood");
                put(x, y, z, "stripped_oak_wood");
                for (int[] dir : new int[][]{{0,1},{1,0},{0,-1},{-1,0}}) {
                    for (int i = 1; i <= 3; i++) {
                        put(x+dir[0]*i, y+dir[1]*i, z, "spruce_wood");
                        if (i>1) put(x+dir[0]*i+dir[1], y+dir[1]*i-dir[0], z, "white_wool");
                    }
                }
                for (int i = 0; i < 4; i++) if (i != 2) put(5+i, 1, -1, "hay_block");
                put(8, 2, -1, "hay_block");
            }
            case 1 -> {
                for (int x : new int[]{4,9}) column(x, 0, 1, 7, "stripped_spruce_log");
                for (int x = 3; x <= 10; x++) put(x, 7, 0, "dark_oak_wood");
                for (int i = 0; i < 3; i++) put(5+i, 6-i, 0, "spruce_fence");
                column(8, 0, 3, 6, "chain");
                put(8, 2, 0, "chiseled_tuff");
                put(4, 8, 0, "lantern");
                put(9, 8, 0, "lantern");
            }
            case 2 -> {
                for (int x : new int[]{5,9}) {
                    int top = x == 5 ? 10 : 12;
                    column(x, -6, 1, top, "polished_basalt");
                    put(x, top+1, -6, "polished_blackstone_wall");
                    put(x, top+2, -6, "lantern");
                }
                for (int x = 8; x <= 10; x++) for (int z = -1; z <= 0; z++)
                    column(x,z,1,x == 9 ? 2 : 1,"blackstone");
            }
            case 3 -> {
                for (int x = 4; x <= 10; x++) {
                    put(x, 1, 0, "polished_andesite");
                    if (x>4 && x<10) put(x, 2, 0, "cyan_stained_glass");
                }
                for (int x : new int[]{4,10}) column(x, 0, 2, 4, "polished_deepslate");
                for (int x = 5; x < 10; x++) put(x, 4, 0, "chiseled_tuff_bricks");
                put(7, 3, 0, "smooth_stone_slab");
            }
            case 4 -> {
                for (int x : new int[]{5,9}) {
                    column(x, 0, 1, 3, "chiseled_sandstone");
                    put(x, 4, 0, "red_sandstone");
                    put(x, 5, 0, "lantern");
                }
                for (int x = 6; x < 9; x++) put(x, 4, 0, "cut_sandstone");
                for (int x : new int[]{6,8}) face(x, 3, 0, "smooth_sandstone_stairs", x == 6 ? WEST : EAST);
                put(7, 1, 0, "orange_glazed_terracotta");
                put(7, 5, 0, "yellow_terracotta");
            }
            case 5 -> {
                column(5, 0, 1, 10, "stripped_spruce_log");
                put(5, 11, 0, "lantern");
                for (int x = 6; x <= 10; x++) {
                    put(x, 3, 0, "spruce_wood");
                    for (int y = 4; y <= 14-x; y++) put(x, y, 0, y == 5 ? "blue_wool" : "white_wool");
                }
                for (int z = -1; z <= 1; z++) column(10,z,1,2,"dark_oak_log");
            }
            default -> throw new IllegalArgumentException("Unknown district");
        }
    }

    private void quays() {
        // A lantern gate frames the approach; the opposite edge is a working yard.
        for (int x : new int[]{-3,3}) {
            column(x, 14, 1, 2, "stone_bricks");
            column(x, 14, 3, 6, "stripped_dark_oak_log");
            face(x, 4, 15, flag+"_wall_banner", SOUTH);
            put(x, 7, 14, "lantern");
        }
        for (int x = -2; x <= 2; x++) {
            put(x, 5, 14, "dark_oak_wood");
            put(x, 6, 14, roof+"_slab");
        }
        for (int x = -13; x <= 13; x++) {
            put(x, 1, -14, "spruce_fence");
            if (Math.abs(x) % 4 == 0) put(x, 2, -14, "lantern");
            if (Math.abs(x) <= 1) continue;
            String stock = switch(type) {
                case 0 -> "hay_block";
                case 1 -> "chiseled_tuff";
                case 2 -> "polished_basalt";
                case 3 -> "polished_tuff";
                case 4 -> "terracotta";
                default -> "stripped_oak_log";
            };
            if (x % 4 != 0) column(x, -12, 1, 1 + Math.abs(x) % 2, stock);
        }
        for (int z = -9; z <= 7; z+=4) {
            column(14,z,1,3,"oak_log");
            for (int dx=-1;dx<=1;dx++) for (int dz=-1;dz<=1;dz++)
                put(14+dx, 4, z+dz, type == 5 ? "cherry_leaves" : "oak_leaves");
            put(14,5,z, "flowering_azalea_leaves");
        }
    }
}
