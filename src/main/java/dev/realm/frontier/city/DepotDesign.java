package dev.realm.frontier.city;

import com.simibubi.create.AllBlocks;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.Half;

import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.ATTACH_FACE;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HALF;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_AXIS;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** Final trade drawings, in coordinates relative to the NW standing block.
 * The underlying plan owns every earlier phase, apron, machine and bed. */
final class DepotDesign {
    private static final int[] SIDES = {-1, 1};
    private static final Block STEEL = POLISHED_DEEPSLATE, RIM = WAXED_EXPOSED_CUT_COPPER;
    private final Map<BlockPos, BlockState> blocks;
    private final BlockPos base;
    private final int w, d, c;
    private final Block beam, pier, tile, lip, paint, glass;

    static void finish(String id, int stage, BlockPos base, int width, int depth, int style,
                       Map<BlockPos, BlockState> blocks) {
        if (stage != 3 || id == null || !id.startsWith("E") || width < 17 || depth < 17) return;
        new DepotDesign(base, width, depth, style, blocks).draw(id);
    }

    private DepotDesign(BlockPos base, int w, int d, int style, Map<BlockPos, BlockState> blocks) {
        this.blocks = blocks;
        this.base = base;
        this.w = w;
        this.d = d;
        c = w / 2;
        beam = switch (style) {
            case 1 -> SPRUCE_LOG;
            case 2 -> STRIPPED_ACACIA_LOG;
            case 3, 4 -> STRIPPED_OAK_LOG;
            default -> STRIPPED_DARK_OAK_LOG;
        };
        pier = switch (style) {
            case 1 -> STONE_BRICKS;
            case 2 -> CUT_SANDSTONE;
            case 5 -> BRICKS;
            default -> TUFF_BRICKS;
        };
        tile = switch (style) {
            case 2 -> RED_SANDSTONE;
            case 3, 4 -> DARK_PRISMARINE;
            case 5 -> BRICKS;
            default -> DEEPSLATE_TILES;
        };
        lip = switch (style) {
            case 2 -> RED_SANDSTONE_STAIRS;
            case 3, 4 -> DARK_PRISMARINE_STAIRS;
            case 5 -> BRICK_STAIRS;
            default -> DEEPSLATE_TILE_STAIRS;
        };
        paint = switch (style) {
            case 1 -> GREEN_TERRACOTTA;
            case 2 -> CYAN_TERRACOTTA;
            case 3, 4 -> BLUE_TERRACOTTA;
            case 5 -> YELLOW_TERRACOTTA;
            default -> RED_TERRACOTTA;
        };
        glass = style == 2 || style == 5 ? ORANGE_STAINED_GLASS : LIGHT_BLUE_STAINED_GLASS;
    }

    private void draw(String id) {
        switch (id) {
            case "E01", "E03" -> {
                hood(6, true);
                for (int s : SIDES) locker(c + s * 6, d - 2, s, true);
                if (id.equals("E01")) {
                    monitor(3, 13, 6, 12);
                    vaultEnd(4, 7, WEST);
                    vaultEnd(12, 7, EAST);
                } else {
                    vaultEnd(4, 11, SOUTH);
                    vaultEnd(12, 11, SOUTH);
                }
            }
            case "E02" -> {
                hood(5, false);
                locker(c - 6, d - 2, -1, false);
                locker(c + 6, d - 2, 1, false);
            }
            case "E04" -> {
                hood(6, true);
                vaultEnd(4, 7, WEST);
                vaultEnd(12, 7, EAST);
                monitor(7, 13, 6, 10);
            }
            case "E06" -> {
                hood(6, true);
                // Existing ladder on the west jamb; keep the wheel and its
                // horizontal chain at y=9 clear of the service landing.
                for (int x = 6; x <= 11; x++) for (int z = 9; z <= 12; z++) {
                    if (x == 6 && z == 11) continue;
                    at(x, 5, z, z == 12 || x == 11 ? STEEL : SPRUCE_PLANKS);
                    if (z == 12 || x == 11) at(x, 6, z, WAXED_WEATHERED_COPPER_GRATE);
                }
                for (int x : new int[]{3, 13}) {
                    for (int y = 7; y <= 11; y++)
                        at(x + (x == 3 ? 1 : -1), y, 9, y == 10 ? RIM : paint);
                    at(x, 15, 9, tile);
                }
            }
            case "E07", "E12" -> {
                hood(5, false);
                stall(c - 11, d - 3, id.equals("E07") ? SMITHING_TABLE : CARTOGRAPHY_TABLE);
                stall(c + 11, d - 3, id.equals("E07") ? CAULDRON : CRAFTING_TABLE);
            }
            case "E08" -> {
                hood(7, false);
                bank(13, 12);
                bank(37, 12);
                monitor(20, 32, 8, 12);
            }
            case "E10" -> {
                hood(7, false);
                serviceWalk();
                stall(38, d - 3, SMITHING_TABLE);
                monitor(7, 25, 14, 22);
            }
            case "E11" -> {
                hood(7, false);
                // The incoming inspection desk is west of the gantry.
                // The east transfer rack discharges onto the dry street.
                bank(27, 30);
                for (int x : new int[]{24, 30}) post(x, 30, 5);
                cross(24, 30, 5, 30);
                for (int x = 23; x <= 31; x++) {
                    at(x, 6, 30, x % 3 == 0 ? paint : tile);
                    stair(x, 5, 31, lip, NORTH, false);
                }
                for (int row : new int[]{5, 11, 17}) {
                    vaultEnd(12, row, EAST);
                    vaultEnd(29, row, EAST);
                }
            }
            case "E09" -> {
                hood(7, false);
                for (int s : SIDES) {
                    for (int y = 5; y <= 11; y++) at(c + 4 * s, y, d - 2, y == 9 ? RIM : beam);
                    at(c + 4 * s, 12, d - 2, STEEL);
                }
                cross(c - 4, c + 4, 8, d - 2);
                roundel(c, 11, d - 2, 3, true);
            }
            case "E05" -> {
                if (w < 51 || d < 34) return;
                transferHall();
                hood(7, true);
            }
            default -> { return; }
        }
        // Tie outlying collection bays back to the paved centre. The bottom
        // course is part of the drawing even on an unsupported plot edge.
        for (int x = 1; x < w - 1; x++) for (int z = d - 3; z < d; z++)
            at(x, -1, z, z == d - 1 && x % 4 == 0 ? pier : SMOOTH_STONE);
    }

    /** A raised ventilating strip above the original east-west roof ridge.
     * Its glass cheeks spring from the two sloping faces, clear of the skylights. */
    private void monitor(int left, int right, int z, int peak) {
        for (int x = left; x <= right; x++) {
            boolean rib = x == right || (x - left) % 3 == 0;
            for (int s : SIDES) {
                for (int y = peak; y <= peak + 2; y++)
                    at(x, y, z + s, rib ? beam : y == peak + 1 ? glass : paint);
                stair(x, peak + 3, z + s, lip, s < 0 ? SOUTH : NORTH, false);
                stair(x, peak + 2, z + 2 * s, lip, s < 0 ? SOUTH : NORTH, false);
            }
            if (x == left || x == right) {
                at(x, peak + 2, z, glass);
                at(x, peak + 3, z, RIM);
            }
            at(x, peak + 4, z, tile);
        }
    }

    /** Fit the outer end of an existing ground-level vault. The supply hatch
     * feeds down into the vault. A side packager faces away from the central aisle. */
    private void vaultEnd(int x, int z, Direction face) {
        int px = x + face.getStepX(), pz = z + face.getStepZ();
        BlockState old = blocks.get(base.offset(x, 0, z));
        if (old == null || !AllBlocks.ITEM_VAULT.has(old)
            || !vacant(x, 1, z) || !vacant(x, 2, z) || !vacant(px, 0, pz)
            || !vacant(px, 1, pz)) return;
        at(x, 1, z, HOPPER);
        barrel(x, 2, z, SOUTH);
        at(px, 0, pz, AllBlocks.PACKAGER.getDefaultState().setValue(FACING, face));
        if (face == SOUTH) pulse(px + (px < c ? -1 : 1), pz);
        else pulse(px, pz - 1);
    }

    private void pulse(int x, int z) {
        if (!vacant(x, 0, z)) return;
        at(x, -1, z, pier);
        at(x, 0, z, STONE_BUTTON.defaultBlockState().setValue(ATTACH_FACE, AttachFace.FLOOR)
            .setValue(HORIZONTAL_FACING, SOUTH));
    }

    /** Service walk west of the middle pulley beam. Under the deck each of
     * the three through tracks retains five blocks of vertical clearance. */
    private void serviceWalk() {
        for (int y = 0; y <= 5; y++) if (!vacant(20, y, 10) || !vacant(20, y, 11)) return;
        post(20, 10, 5);
        for (int z = 4; z <= 24; z++) {
            for (int x = 19; x <= 21; x++) {
                if (x == 20 && z == 11) continue;
                at(x, 5, z, x == 19 ? STEEL : SPRUCE_PLANKS);
                if (x == 19 || z == 4 || z == 24)
                    at(x, 6, z, z % 8 == 6 ? OCHRE_FROGLIGHT : WAXED_WEATHERED_COPPER_GRATE);
            }
            if (z != 6 && z != 14 && z != 22) {
                at(22, 5, z, STEEL);
                at(22, 6, z, WAXED_WEATHERED_COPPER_GRATE);
            }
        }
        for (int y = 0; y <= 5; y++)
            at(20, y, 11, LADDER.defaultBlockState().setValue(HORIZONTAL_FACING, SOUTH));
    }

    /** Manual dispatch pigeonholes, separate from both registered barrels. */
    private void locker(int x, int z, int side, boolean bulk) {
        for (int y = 0; y < 4; y++)
            if (!vacant(x, y, z) || !vacant(x, y, z + 1)) return;
        at(x, -1, z, pier);
        at(x, -1, z + 1, SMOOTH_STONE);
        at(x, 0, z, bulk ? STEEL : side < 0 ? CARTOGRAPHY_TABLE : CRAFTING_TABLE);
        barrel(x, 1, z, SOUTH);
        if (bulk) barrel(x, 2, z, SOUTH);
        else at(x, 2, z, side < 0 ? BLUE_TERRACOTTA : ORANGE_TERRACOTTA);
        cross(x, x, 3, z);
        stair(x, 3, z + 1, lip, NORTH, false);
        at(x, 4, z, tile);
    }

    /** Cart-side tools and bonded baggage under a scalloped lean-to. */
    private void stall(int x, int z, Block counter) {
        for (int u = -2; u <= 2; u++) for (int h = 0; h <= 3; h++)
            if (!vacant(x + u, h, z) || !vacant(x + u, h, z + 1)) return;
        for (int u = -2; u <= 2; u++) {
            for (int j = 0; j <= 2; j++) at(x + u, -1, z + j, pier);
            at(x + u, 5, z, tile);
            at(x + u, 4, z + 1, (u & 1) == 0 ? paint : WHITE_TERRACOTTA);
            stair(x + u, 4, z + 2, lip, NORTH, false);
        }
        for (int s : SIDES) {
            post(x + 2 * s, z, 4);
            barrel(x + s, 0, z, SOUTH);
            stair(x + s * 2, 3, z + 1, STONE_BRICK_STAIRS, NORTH, true);
        }
        at(x, 0, z, counter);
        cross(x - 2, x + 2, 4, z);
    }

    /** The old low transverse shed ends at z=31. Under its projecting eave
     * both five-wide banks have two clear blocks of public apron to the south. */
    private void transferHall() {
        int z = d - 3;
        for (int s : SIDES) {
            int x = c + s * 12;
            if (bank(x, z)) {
                for (int a : SIDES) post(x + a * 3, z, 8);
                cross(x - 3, x + 3, 5, z);
                for (int u = -2; u <= 2; u++) {
                    at(x + u, 6, z, u == 0 ? OCHRE_FROGLIGHT : s < 0 ? BLUE_TERRACOTTA : ORANGE_TERRACOTTA);
                    at(x + u, 7, z, Math.abs(u) == 2 ? beam : glass);
                }
                cross(x - 3, x + 3, 8, z);
            }
        }
        // Refill the four original packager rows from accessible upper
        // barrels. Never extract from the town's own construction stock.
        for (int row : new int[]{5, 11, 17, 23}) {
            BlockState v = blocks.get(base.offset(15, 0, row));
            BlockState p = blocks.get(base.offset(18, 0, row));
            if (v == null || !AllBlocks.ITEM_VAULT.has(v) || p == null || !AllBlocks.PACKAGER.has(p)) continue;
            if (!vacant(15, 1, row) || !vacant(15, 2, row)) continue;
            at(15, 1, row, HOPPER);
            barrel(15, 2, row, SOUTH);
            pulse(18, row - 1);
        }
        gallery();
        arcade(2, 11, -1);
        arcade(47, 8, 1);

        // Bowstring over the sorting court. Light passes between its two ribs.
        for (int x = -16; x <= 16; x++) {
            int a = Math.abs(x);
            int y = 21 - (a * a + 10) / 20;
            for (int j = -3; j <= 1; j++) {
                Block top = j == -3 || j == 1 ? STEEL : a % 4 == 0 ? beam : glass;
                at(c + x, y, z + j, top);
                if (a >= 10 || j == -3 || j == 1) at(c + x, y - 1, z + j, tile);
                if (j == -3 || j == 1) {
                    at(c + x, y - 2, z + j, a % 4 == 0 ? RIM : pier);
                    if (a % 4 == 0 && a >= 8)
                        for (int h = 9; h < y - 2; h++) at(c + x, h, z + j, beam);
                }
            }
        }
        for (int j : new int[]{-3, 1}) {
            cross(c - 16, c + 16, 8, z + j);
            for (int u = -14; u <= 14; u++) {
                int a = Math.abs(u);
                if (a > 4 && a < 14) {
                    at(c + u, 9 + (13 - a) / 2, z + j, STEEL);
                    at(c + u, 9 + (13 - a) / 2, z + j - 1, paint);
                }
            }
        }
        roundel(c, 14, z + 1, 5, false);
    }

    /** Tall west receiving shed and lower east picking shed. Use the gaps
     * between the existing six-block trusses as open cart doors. */
    private void arcade(int x, int eave, int outside) {
        for (int bay = 2; bay < 26; bay += 6) {
            for (int u = 1; u < 6; u++) {
                int z = bay + u, rise = Math.min(u, 6 - u);
                int spring = eave - 5 + rise;
                at(x, spring, z, pier);
                at(x + outside, spring, z, u == 3 ? RIM : STEEL);
                for (int y = spring + 1; y < eave; y++)
                    at(x, y, z, y == eave - 1 ? paint : u == 3 ? beam : glass);
            }
            at(x + outside, eave - 2, bay, beam);
            at(x + outside, eave - 3, bay, OCHRE_FROGLIGHT);
            at(x + outside, eave - 4, bay, STEEL);
        }
    }

    /** Join the two pre-existing frogport decks along the valley of the
     * asymmetric roofs. Stay below the crank at y=13 and wheels at y=14.
     * The original west ladders end under the eave; give them a clear bypass. */
    private void gallery() {
        // Two separate return drops. Players move parcels from the port to
        // these hatches by hand; neither chute can drain a live port barrel.
        for (int z : new int[]{13, 19}) {
            boolean clear = true;
            for (int y = 0; y <= 11; y++) if (!vacant(24, y, z)) clear = false;
            if (!clear) continue;
            barrel(24, 0, z, EAST);
            for (int y = 1; y <= 10; y++) at(24, y, z, AllBlocks.CHUTE.get());
            barrel(24, 11, z, EAST);
        }
        for (int z = 8; z <= 24; z++) {
            for (int x = 23; x <= 27; x++) {
                boolean edge = x == 23 || x == 27 || z == 8 || z == 24;
                if ((x == 23 && (z == 11 || z == 23)) || (x == 24 && z == 16)) continue;
                at(x, 10, z, edge ? STEEL : SPRUCE_PLANKS);
                if (edge) at(x, 11, z, z % 4 == 0 ? OCHRE_FROGLIGHT : WAXED_WEATHERED_COPPER_GRATE);
            }
        }
        for (int y = 0; y <= 10; y++)
            if (!vacant(24, y, 16) || (y < 10 && !vacant(24, y, 15))) return;
        post(24, 15, 10);
        for (int y = 0; y <= 10; y++)
            at(24, y, 16, LADDER.defaultBlockState().setValue(HORIZONTAL_FACING, SOUTH));
    }

    /** Static station dial / open spoked truss. The ring is two blocks deep;
     * the front face and keyed hub project from the main structural plane. */
    private void roundel(int cx, int cy, int z, int radius, boolean dial) {
        for (int u = -radius; u <= radius; u++) for (int v = -radius; v <= radius; v++) {
            int ring = (int) Math.round(Math.hypot(u, v));
            if (ring > radius) continue;
            int x = cx + u, y = cy + v;
            boolean cardinal = u == 0 || v == 0;
            if (ring == radius) {
                at(x, y, z, STEEL);
                at(x, y, z + 1, cardinal ? OCHRE_FROGLIGHT : RIM);
            } else if (dial) {
                at(x, y, z, WHITE_TERRACOTTA);
                if ((u == 0 && v >= 0) || (u == v && u < 0)) at(x, y, z + 1, STEEL);
            } else if (cardinal || Math.abs(u) == Math.abs(v)) {
                at(x, y, z, beam);
                if (ring == 1) at(x, y, z + 1, STEEL);
            }
        }
        at(cx, cy, z + 1, RIM);
    }

    private boolean inside(int x, int y, int z) {
        return x >= 0 && x < w && z >= 0 && z < d && y >= -1 && y <= 43;
    }

    private boolean vacant(int x, int y, int z) {
        return inside(x, y, z) && !blocks.containsKey(base.offset(x, y, z));
    }

    private void at(int x, int y, int z, BlockState state) {
        if (inside(x, y, z)) blocks.putIfAbsent(base.offset(x, y, z), state);
    }

    private void at(int x, int y, int z, Block block) {
        at(x, y, z, block.defaultBlockState());
    }

    private void cross(int left, int right, int y, int z) {
        BlockState timber = beam.defaultBlockState().setValue(AXIS, Direction.Axis.X);
        for (int x = left; x <= right; x++) at(x, y, z, timber);
    }

    private void stair(int x, int y, int z, Block material, Direction front, boolean inverted) {
        at(x, y, z, material.defaultBlockState().setValue(HORIZONTAL_FACING, front)
            .setValue(HALF, inverted ? Half.TOP : Half.BOTTOM));
    }

    /** The trade apron already has a pair of lamps, a tie beam and two parcel
     * stations. Corbels spring from that beam, not from the loading square. */
    private void hood(int radius, boolean steep) {
        int tie = d - 2;
        for (int u = -radius; u <= radius; u++) {
            int a = Math.abs(u);
            int y = 5 + (steep ? Math.max(0, 5 - a) : Math.max(0, 5 - a) / 2);
            Direction rise = u < 0 ? EAST : WEST;
            for (int z = tie - 1; z <= tie + 1; z++) {
                if (u == 0 || a > 5) at(c + u, y, z, u == 0 ? STEEL : tile);
                else stair(c + u, y, z, lip, rise, false);
            }
            if (a <= 4) {
                at(c + u, y - 1, tie, beam);
                for (int j = 5; j < y - 1; j++)
                    at(c + u, j, tie, a == 0 ? paint : j == 5 ? WHITE_TERRACOTTA : glass);
            }
            if (a == 4) stair(c + u, 4, tie + 1, STONE_BRICK_STAIRS, NORTH, true);
        }
        at(c, 6, tie + 1, RIM);
        if (steep) {
            at(c, 7, tie + 1, OCHRE_FROGLIGHT);
            at(c, 8, tie + 1, RIM);
            for (int side : SIDES) at(c + side, 7, tie + 1, RIM);
        }
    }

    private void post(int x, int z, int top) {
        at(x, -1, z, pier);
        for (int y = 0; y <= top; y++)
            at(x, y, z, y < 2 ? pier : y == top - 1 ? RIM : beam);
    }

    private void barrel(int x, int y, int z, Direction front) {
        at(x, y, z, BARREL.defaultBlockState().setValue(FACING, front));
    }

    private void lever(int x, int y, int z) {
        at(x, y, z, LEVER.defaultBlockState().setValue(ATTACH_FACE, AttachFace.FLOOR)
            .setValue(HORIZONTAL_FACING, SOUTH));
    }

    /** A complete, independent gravity store. From the south aisle the upper
     * barrel and both lower barrels can be opened without climbing. Each lever
     * strongly powers the solid block beneath it beside one extraction hopper. */
    private boolean bank(int x, int z) {
        for (int i = -2; i <= 2; i++) {
            for (int y = 0; y <= 4; y++) if (!vacant(x + i, y, z)) return false;
            for (int y = 0; y <= 1; y++) if (!vacant(x + i, y, z + 1)) return false;
        }
        for (int i = -2; i <= 2; i++) {
            at(x + i, -1, z, pier);
            at(x + i, -1, z + 1, SMOOTH_STONE);
        }
        at(x, 0, z, STEEL);
        at(x, 1, z, RIM);
        for (int s : SIDES) {
            barrel(x + s, 0, z, SOUTH);
            at(x + s, 1, z, HOPPER);
            at(x + 2 * s, 0, z, s < 0 ? BLUE_TERRACOTTA : ORANGE_TERRACOTTA);
            at(x + 2 * s, 1, z, POLISHED_ANDESITE);
            lever(x + 2 * s, 2, z);
        }
        BlockState vault = AllBlocks.ITEM_VAULT.getDefaultState().setValue(HORIZONTAL_AXIS, Direction.Axis.X);
        for (int i = -1; i <= 1; i++) at(x + i, 2, z, vault);
        at(x, 3, z, HOPPER);
        barrel(x, 4, z, SOUTH);
        return true;
    }
}
