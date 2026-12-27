package dev.realm.frontier.city;

import java.util.Map;
import net.minecraft.core.BlockPos;

/** 瀚岳 · 南洋茶轮. Fit to a mutable copy of HeavyFreighter.plan() before cargo and drives. */
public final class OceanTramp {
    private static final int[] SIDES = {-1, 1};
    private static final String INK = "black_wool", RED = "red_wool", GOLD = "yellow_wool",
        IVORY = "white_wool", GREEN = "cyan_wool", SEAM = "gray_wool", TEAK = "spruce_planks",
        OAK = "dark_oak_planks", SPAR = "stripped_spruce_log[axis=z]", ROPE = "brown_wool",
        LIGHT = "ochre_froglight", CHAIN = "chain[axis=y]";
    private final Map<BlockPos, String> plan;

    private OceanTramp(Map<BlockPos, String> plan) {
        this.plan = plan;
    }

    public static void decorate(Map<BlockPos, String> plan) {
        new OceanTramp(plan).fit();
    }

    private void fit() {
        // Strip only the old deck cargo/cranes, radomes and upper stack. The hold, outer
        // X=±16 walks and ports, machinery and all bridge instruments stay in place.
        plan.keySet().removeIf(pos -> {
            int x = Math.abs(pos.getX()), y = pos.getY(), z = pos.getZ();
            return (x <= 15 && y >= 17 && z >= -65 && z <= 50)
                || (x >= 9 && x <= 11 && y >= 36 && z >= 60 && z <= 62)
                || (x <= 5 && y >= 24 && z >= 74 && z <= 82);
        });
        for (int z = -58; z <= 44; z += 17) hatch(z);
        awning(-58);
        awning(44);
        derricks(-33, 41);
        derricks(18, 38);
        wheelhouse();
        funnel();
    }

    private void put(int x, int y, int z, String id) {
        plan.put(new BlockPos(x, y, z), "minecraft:" + id);
    }

    private void post(int x, int z, int bottom, int top, String id) {
        for (int y = bottom; y <= top; y++) put(x, y, z, id);
    }

    // Paired cambered covers. Timber boards alternate with canvas and transverse
    // battens, leaving the three-block centre passage and the transverse gaps open.
    private void hatch(int z) {
        for (int side : SIDES) {
            for (int dz = -6; dz <= 5; dz++) {
                int end = Math.min(dz + 6, 5 - dz);
                boolean strap = dz == -4 || dz == 3;
                for (int x = 2; x <= 14; x++) {
                    int edge = Math.min(end, Math.min(x - 2, 14 - x));
                    if (end == 0 && (x == 2 || x == 14)) continue;
                    if (edge == 0) {
                        put(side * x, 17, z + dz, strap ? GOLD : OAK);
                        continue;
                    }
                    int y = edge >= 2 ? 19 : 18;
                    if (edge == 1) put(side * x, 17, z + dz, SEAM);
                    String board = x == 8 ? SPAR : x % 2 == 0 ? ROPE : TEAK;
                    put(side * x, y, z + dz, strap ? INK : board);
                    // Bed the crown into its shoulder, including the end slopes.
                    if (edge == 2) put(side * x, 18, z + dz, OAK);
                }
            }
        }
    }

    // Ridged sun cloth, bound in vermilion. Four stays sit on the old hatch sill.
    private void awning(int z) {
        for (int side : SIDES) {
            for (int end : SIDES) {
                post(14 * side, z + 5 * end, 17, 21, "spruce_fence");
            }
        }
        for (int dz = -5; dz <= 5; dz++) {
            for (int x = -14; x <= 14; x++) {
                int a = Math.abs(x), y = 25 - a / 4;
                String cloth = Math.abs(dz) == 5 ? RED : dz == 0 ? GOLD : IVORY;
                put(x, y, z + dz, a == 0 ? SPAR : a == 14 && Math.abs(dz) == 5 ? GOLD : cloth);
                if (a > 0 && a % 4 == 0) put(x, y + 1, z + dz, cloth);
                if (a == 14 && dz % 2 == 0) put(x, y - 1, z + dz, RED);
            }
        }
    }

    private void derricks(int z, int top) {
        for (int s : SIDES) {
            int x = s * 8;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    put(x + dx, 16, z + dz, OAK);
                    post(x + dx, z + dz, 17, 18, dz == 0 ? GOLD : SEAM);
                }
            }
            post(x, z, 19, top - 1, "stripped_dark_oak_log[axis=y]");
            for (int y : new int[]{19, 21, top - 7, top - 3}) put(x, y, z, GOLD);
            put(x, top, z, LIGHT);
            // Opposed lifting booms, topping lifts, hanging purchases and brass hooks.
            for (int d : SIDES) {
                int reach = d == s ? 13 : 10, tip = z + d * reach;
                int y = d == s ? 30 : 27;
                stay(x, 20, z, tip, y, SPAR);
                stay(x, top - 3, z, tip, y, ROPE);
                put(x, y, tip, GOLD);
                post(x, tip, 23, y - 1, CHAIN);
                put(x, 22, tip, INK);
                put(x + s, 22, tip, GOLD);
            }
            // A swallowtail signal on each mast.
            for (int i = 1; i <= 5; i++) {
                put(x, top - 1, z + i, RED);
                if (i < 5) put(x, top - 2, z + i, i <= 2 ? GOLD : RED);
                put(x, top - 3, z + i, RED);
            }
            post(11 * s, z, top - 9, top - 8, CHAIN);
            put(11 * s, top - 10, z, LIGHT);
        }
        for (int x = -11; x <= 11; x++)
            put(x, top - 7, z, Math.abs(x) == 8 ? GOLD : "stripped_spruce_log[axis=x]");
    }

    // Fill each vertical riser before advancing again, so even steep ropes are
    // face-connected in the assembled voxel hull.
    private void stay(int x, int start, int z, int tip, int finish, String id) {
        int last = start;
        int step = Integer.signum(tip - z);
        for (int a = z + step; a != tip + step; a += step) {
            int y = start + Math.round((float) (finish - start) * (a - z) / (tip - z));
            post(x, a, Math.min(y, last), Math.max(y, last), id);
            last = y;
        }
    }

    private void wheelhouse() {
        plan.replaceAll((pos, id) -> {
            int y = pos.getY(), z = pos.getZ(), x = Math.abs(pos.getX());
            if (!id.equals("minecraft:cyan_wool")) return id;
            if (y == 32 && z >= 55 && z <= 65) return "minecraft:" + OAK;
            if (y == 35 && z >= 55 && z <= 65 && (x >= 14 || z == 55 || z == 65))
                return "minecraft:" + RED;
            return id;
        });
        // Forward-facing ventilator cowls in place of the modern domes.
        for (int s : SIDES) {
            int x = 10 * s;
            post(x, 61, 36, 38, IVORY);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    put(x + dx, 39 + dy, 61, IVORY);
                    put(x + dx, 39 + dy, 60, dx == 0 && dy == 0 ? INK : RED);
                }
            }
        }
    }

    // Raked, open-topped funnel. A gold lozenge on both flanks echoes the old
    // broadside badge. Keep the engine-room roof and ladder at Z=85 untouched.
    private void funnel() {
        for (int dz = -4; dz <= 4; dz++) {
            int w = Math.min(5, 7 - Math.abs(dz));
            for (int x = -w; x <= w; x++) put(x, 24, 78 + dz, SEAM);
        }
        for (int y = 25; y <= 41; y++) {
            int middle = 78 + (y - 25) / 6;
            for (int dz = -3; dz <= 3; dz++) {
                int w = Math.min(4, 5 - Math.abs(dz));
                for (int x = -w; x <= w; x++) {
                    int a = Math.abs(x), d = Math.abs(dz);
                    if (d < 3 && a < (d == 0 ? w : w - 1)) continue;
                    String band = y >= 38 || y == 25 ? INK : y == 37 || y == 27 ? IVORY : RED;
                    int diamond = Math.abs(y - 32) + d;
                    if (d <= 1 && a == 4 && diamond <= 2) band = diamond == 0 ? INK : GOLD;
                    put(x, y, middle + dz, band);
                }
            }
        }
    }
}
