package dev.realm.frontier.city;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** Finishes WardAcademy's plans in their own local frame. No world or inventory access. */
final class ArtsDesign {
    private static final int[] SIGNS = {-1, 1};
    private static final Block INK = BLUE_TERRACOTTA, JADE = CYAN_TERRACOTTA;
    private static final Block LIGHT = SMOOTH_SANDSTONE, RUST = POLISHED_GRANITE;
    private final Map<BlockPos,BlockState> plan;
    private final BlockPos origin;
    private final int w, d;
    private final Block beam, timber, boards, eave, coping, paving;

    static void finish(String id, int stage, BlockPos base, int width, int depth, int style,
                       Map<BlockPos,BlockState> blocks) {
        if (id == null || !id.startsWith("G") || stage < 1 || stage > 3) return;
        // WardPlans centres a small ward in a larger reservation, notably G01.
        int w = switch (id) {
            case "G01" -> 9;
            case "G05" -> 51;
            case "G07", "G08", "G12", "G13" -> 34;
            default -> 17;
        };
        int d = switch (id) {
            case "G01" -> 9;
            case "G05" -> 51;
            case "G03", "G12", "G13" -> 34;
            default -> 17;
        };
        if (width < w || depth < d) return;
        new ArtsDesign(base.offset((width-w)/2, 0, (depth-d)/2), w, d, style, blocks).draw(id, stage);
    }

    private ArtsDesign(BlockPos origin, int w, int d, int style, Map<BlockPos,BlockState> blocks) {
        this.origin = origin;
        this.w = w;
        this.d = d;
        plan = blocks;
        int region = Math.floorMod(style, 6);
        beam = switch (region) {
            case 1 -> SPRUCE_LOG;
            case 2 -> ACACIA_LOG;
            case 3, 4 -> OAK_LOG;
            default -> DARK_OAK_LOG;
        };
        timber = switch (region) {
            case 1, 3 -> STRIPPED_SPRUCE_LOG;
            case 2 -> STRIPPED_ACACIA_LOG;
            case 4 -> STRIPPED_OAK_LOG;
            default -> STRIPPED_DARK_OAK_LOG;
        };
        boards = region == 2 ? CUT_SANDSTONE : region == 4 ? OAK_PLANKS : SPRUCE_PLANKS;
        eave = switch (region) {
            case 1, 3 -> DARK_OAK_PLANKS;
            case 2 -> RED_SANDSTONE;
            case 4 -> SPRUCE_PLANKS;
            case 5 -> STONE_BRICKS;
            default -> DEEPSLATE_TILES;
        };
        coping = region == 2 ? SANDSTONE_SLAB : region == 4 ? SPRUCE_SLAB : DEEPSLATE_TILE_SLAB;
        paving = region == 2 ? CUT_SANDSTONE : POLISHED_ANDESITE;
    }

    private BlockPos pos(int x, int y, int z) {
        if (x < 0 || z < 0 || x >= w || z >= d || y < -1)
            throw new IllegalArgumentException("Arts detail outside plan: " + x + "," + y + "," + z);
        return origin.offset(x, y, z);
    }

    private void add(int x, int y, int z, Block b) {
        plan.putIfAbsent(pos(x,y,z), b.defaultBlockState());
    }

    private void step(int x, int y, int z, Direction towards) {
        plan.putIfAbsent(pos(x,y,z), STONE_BRICK_STAIRS.defaultBlockState().setValue(HORIZONTAL_FACING, towards));
    }

    private void opening(int x, int y, int z, Block material) {
        BlockPos p = pos(x,y,z);
        BlockState old = plan.get(p);
        if (old != null && old.is(material)) plan.remove(p);
    }

    /** Only light a full new pedestal. The build scheduler places torches after solids. */
    private void light(int x, int y, int z) {
        if (plan.containsKey(pos(x,y,z)) || plan.containsKey(pos(x,y+1,z))) return;
        add(x,y,z,LIGHT);
        add(x,y+1,z,TORCH);
    }

    private void post(int x, int z, int low, int high, Block b) {
        for (int y = low; y <= high; ++y) add(x,y,z,b);
    }

    private void pad(int x1, int x2, int y, int z1, int z2, Block b) {
        for (int x=x1; x<=x2; ++x) for (int z=z1; z<=z2; ++z) add(x,y,z,b);
    }

    /** Inlays only change ordinary, solid paving, never water, foundations with machinery or props. */
    private void inlay(int x, int z, Block b) {
        BlockPos p = pos(x,-1,z);
        BlockState old = plan.get(p);
        if (old == null || old.is(ANDESITE) || old.is(COBBLESTONE) || old.is(STONE_BRICKS)
                || old.is(SANDSTONE) || old.is(POLISHED_ANDESITE) || old.is(POLISHED_GRANITE))
            plan.put(p,b.defaultBlockState());
    }

    /** Reserve the climb from the first phase that closes the ceiling. A later putIfAbsent
     * ladder alone would leave the previous floor across its shaft. Backing goes in first. */
    private void hatch(int x, int z, int low, int high) {
        post(x,z-1,low,high,beam);
        BlockState ladder = LADDER.defaultBlockState().setValue(HORIZONTAL_FACING,SOUTH);
        for (int y=low; y<=high; ++y) {
            BlockPos p = pos(x,y,z);
            BlockState old = plan.get(p);
            if (old == null || old.is(OAK_PLANKS) || old.is(SPRUCE_PLANKS)) plan.put(p,ladder);
        }
    }

    private void draw(String id, int stage) {
        switch (id) {
            case "G01" -> study(stage);
            case "G02" -> track(stage);
            case "G03" -> range(stage);
            case "G04" -> library(stage);
            case "G05" -> academy(stage);
            case "G06", "G07", "G08", "G09", "G10" -> workshops(id,stage);
            case "G11" -> enchantment(stage);
            case "G12" -> institute(stage);
            case "G13" -> observatory(stage);
            case "G14" -> bastion(stage);
            default -> { }
        }
    }

    private void study(int stage) {
        if (stage < 2) return;
        for (int s : SIGNS) {
            for (int k=-1; k<=1; ++k) {
                inlay(4+2*s,4+k,k==0 ? LIGHT : JADE);
                inlay(4+k,4+2*s,k==0 ? LIGHT : JADE);
            }
            if (stage==3) {
                for (int i=0; i<3; ++i) {
                    add(4+s*(i+1),7,4,i==2 ? LIGHT : JADE);
                    add(4+s*(i+1),8,4,coping);
                }
            }
        }
        if (stage==3) post(4,4,6,8,INK);
    }

    private void track(int stage) {
        if (stage<2) return;
        // Two flush loops: a paced inner walk and a clear, two-block outer track.
        for (int i=-8; i<=8; ++i) for (int j=-8; j<=8; ++j) {
            int a=Math.max(Math.abs(i),Math.abs(j)), b=Math.min(Math.abs(i),Math.abs(j));
            int r=Math.max(a,a+b-6);
            if (a+b>14) continue;
            if (r==8) inlay(8+i,8+j,b==0 ? RUST : paving);
            else if (r==7) inlay(8+i,8+j,b%3==0 ? LIGHT : boards);
            else if (r==6 && (i>=0 || j>=0)) inlay(8+i,8+j,JADE);
        }
        if (stage<3) return;
        // Curved bench in the lee of the existing meditation hut.
        for (int[] p : new int[][]{{11,5},{12,6},{12,7},{12,8},{12,9},{12,10},{11,11}})
            add(p[0],0,p[1],STONE_BRICK_SLAB);
        for (int z : new int[]{5,11}) {
            post(12,z,0,3,timber);
            add(12,4,z,LIGHT);
        }
        for (int z=5; z<=11; ++z) {
            int y=5-Math.abs(z-8)/2;
            for (int x=11; x<=13; ++x) add(x,y,z,x==12 ? JADE : coping);
        }
    }

    private void range(int stage) {
        for (int z=2; z<=31; ++z) for (int x : new int[]{3,6,9,11})
            inlay(x,z,z%5==1 ? LIGHT : (x==3 || x==11) ? JADE : paving);
        if (stage<2) return;
        for (int y=0; y<=1; ++y) opening(13,y,3,STONE_BRICKS);
        for (int x : new int[]{4,7,10}) {
            for (int i=-1; i<=1; ++i) add(x+i,4,1,i==0 ? RUST : eave);
            add(x,5,1,LIGHT);
        }
        if (stage<3) return;
        // A return lane outside the right wall lets players collect shots off the range.
        pad(14,15,-1,3,32,paving);
        add(13,-1,3,paving);
        for (int z=4; z<=24; z+=5) {
            for (int x : new int[]{1,13}) {
                post(x,z,3,5,timber);
                add(x,6,z,LIGHT);
                add(x,7,z,coping);
            }
            add(14,4,z,JADE);
            add(15,4,z,boards);
        }
        for (int z=4; z<=24; ++z) {
            add(14,5,z,eave);
            add(15,5,z,JADE);
            add(16,5,z,coping);
        }
    }

    private void library(int stage) {
        if (stage<2) return;
        for (int s : SIGNS) {
            add(8+s*3,5,8,LECTERN);
            add(8+s*3,5,7,SPRUCE_SLAB);
        }
        if (stage<3) return;
        // Small projecting reading bays on the upper storey, kept open opposite its doors.
        for (int s : SIGNS) {
            int x=8+s*6;
            for (int z=5; z<=9; ++z) {
                add(x,4,z,boards);
                add(x+s,4,z,timber);
                add(x+s,5,z,STONE_BRICK_SLAB);
                add(x,9,z,boards);
                add(x+s,9,z,eave);
                add(x+2*s,9,z,coping);
                if (z==5 || z==9) post(x+s,z,0,8,timber);
            }
            for (int z : new int[]{5,9}) {
                add(x,5,z,JADE);
                add(x+s,8,z,LIGHT);
            }
        }
    }

    /** Each shop keeps WardAcademy's two front barrels and central aisle. Heat, paper
     * and crystal work have deliberately different daylight and exhaust profiles. */
    private void workshops(String id, int stage) {
        boolean herb=id.equals("G06") || id.equals("G07");
        boolean forge=id.equals("G08"), script=id.equals("G09");
        Block colour=herb ? GREEN_TERRACOTTA : forge ? RED_TERRACOTTA : script ? INK : JADE;
        for (int z=4; z<=12; ++z) for (int x : new int[]{6,10})
            inlay(x,z,z%4==0 ? LIGHT : colour);
        if (stage<2) return;
        if (herb || forge) {
            // The hood sits above, never inside, the cauldron or smithing station.
            int x=herb ? 6 : 8;
            pad(x-1,x+1,3,3,4,STONE_BRICKS);
            post(x,3,4,herb ? 10 : 13,BRICKS);
            int y=herb ? 11 : 14;
            pad(x-1,x+1,y,2,4,STONE_BRICK_SLAB);
            add(x,y+1,3,colour);
            if (forge) {
                post(11,4,4,10,STONE_BRICKS);
                pad(10,12,11,3,5,coping);
                add(11,12,4,RUST);
            }
        } else if (script) {
            // Solid backstop and an unobstructed three-tile test lane for a player's frame.
            post(4,5,0,2,timber);
            for (int x=5; x<=7; ++x) inlay(x,5,x==7 ? LIGHT : INK);
            add(4,0,9,LECTERN);
        } else {
            // An unpowered, clear three-block test bench east of the through aisle.
            pad(10,12,0,5,5,POLISHED_ANDESITE);
            for (int x : new int[]{10,12}) {
                add(x,3,5,LIGHT);
                post(x,5,4,7,timber);
            }
        }
        if (stage<3) return;
        light(4,0,10);
        light(12,0,10);
        if (herb && w==17) {
            for (int z : new int[]{4,10}) post(15,z,0,4,timber);
            for (int z=4; z<=10; ++z) {
                add(15,4,z,boards);
                add(16,4,z,colour);
                if (z!=7) add(15,0,z,SPRUCE_SLAB);
            }
        } else if (script) {
            for (int z=2; z<=11; ++z) {
                int y=9+Math.min(z-2,11-z)/2;
                for (int x=6; x<=10; ++x)
                    add(x,y,z,x==8 ? LIGHT : x%2==0 ? INK : boards);
                if (z==2 || z==11) for (int x : new int[]{6,10}) post(x,z,5,y-1,timber);
            }
        } else if (w==17) {
            crystal(8,7,10);
        } else {
            // Two formerly separate roofs now enclose a high, open delivery throat.
            for (int x : new int[]{15,18}) for (int z : new int[]{3,11}) {
                post(x,z,0,9,timber);
                add(x,10,z,LIGHT);
            }
            for (int z=2; z<=12; ++z) {
                int y=12-Math.abs(z-7)/2;
                for (int x=14; x<=19; ++x) {
                    add(x,y,z,x==14 || x==19 ? eave : x==16 ? LIGHT : colour);
                    if (x==14 || x==19) add(x,y+1,z,coping);
                }
            }
            pad(15,18,-1,0,13,paving);
            add(22,5,5,herb ? CAULDRON : SMITHING_TABLE);
            add(28,5,5,CRAFTING_TABLE);
            for (int x : new int[]{22,28}) {
                add(x,5,9,SPRUCE_SLAB);
                for (int z=5; z<=9; ++z) inlay(x,z,z==7 ? LIGHT : colour);
            }
            if (herb) {
                // Graduated drying shelves leave an aisle through the north and side doors.
                for (int z : new int[]{4,10}) for (int x=23; x<=27; ++x)
                    if (x!=25) add(x,5,z,SPRUCE_SLAB);
            } else {
                // One clear maintenance bench on each side of the original grindstone.
                add(22,0,6,CRAFTING_TABLE);
                add(22,0,8,SMITHING_TABLE);
            }
        }
    }

    private void crystal(int x, int z, int y) {
        post(x,z,y-3,y+1,timber);
        for (int k=0; k<=6; ++k) {
            int r=(4-Math.abs(3-k))/2;
            add(x,y+k,z,JADE);
            for (int i=-r; i<=r; ++i) for (int j=-r; j<=r; ++j) {
                int a=Math.abs(i)+Math.abs(j);
                if (a>0 && a<=r) add(x+i,y+k,z+j,k==3 && a==r ? LIGHT : CYAN_STAINED_GLASS);
            }
        }
    }

    private void enchantment(int stage) {
        hatch(5,5,0,stage==1 ? 4 : 9);
        if (stage<2) return;
        // The entire bookshelf clearance ring at y=0,1 is left untouched.
        for (int k=-5; k<=5; ++k) for (int s : SIGNS) {
            add(8+k,9,8+s*5,Math.abs(k)%3==0 ? LIGHT : JADE);
            add(8+s*5,9,8+k,Math.abs(k)%3==0 ? LIGHT : JADE);
        }
        if (stage<3) return;
        for (int i : SIGNS) for (int j : SIGNS) {
            int x=8+5*i,z=8+5*j;
            post(x,z,5,14,timber);
            for (int y : new int[]{6,11,14}) {
                add(x-i,y,z,LIGHT);
                add(x,y,z-j,INK);
            }
        }
        crystal(8,8,19);
    }

    private void institute(int stage) {
        if (stage<2) return;
        for (int x : new int[]{8,25}) {
            for (int z=12; z<=33; ++z)
                for (int s : SIGNS) inlay(x+2*s,z,z%5==0 ? LIGHT : x==8 ? INK : JADE);
            post(x-4,23,0,2,timber);
            for (int a=-3; a<=-1; ++a) inlay(x+a,23,a==-1 ? LIGHT : RUST);
        }
        if (stage<3) return;
        // Paired reference benches and a gallery over the existing transverse corridor.
        for (int x : new int[]{20,28}) {
            add(x,5,5,CARTOGRAPHY_TABLE);
            add(x,5,9,LECTERN);
        }
        opening(24,5,13,OAK_FENCE);
        step(24,5,14,SOUTH);
        step(24,6,15,SOUTH);
        add(24,4,14,timber);
        add(24,5,15,timber);
        for (int x=6; x<=29; ++x) {
            for (int z=15; z<=17; ++z) add(x,6,z,x%4==0 ? timber : boards);
            if (x!=24) add(x,7,15,boards);
            add(x,7,17,boards);
            if (x==6 || x==29) add(x,7,16,JADE);
        }
        for (int x : new int[]{7,15,23,27}) for (int z : new int[]{14,18}) {
            post(x,z,0,5,timber);
            add(x,6,z,LIGHT);
        }
    }

    private void bastion(int stage) {
        for (int z=11; z<17; ++z) inlay(8,z,z==14 ? LIGHT : INK);
        if (stage<2) return;
        for (int s : SIGNS) for (int t : SIGNS) {
            int x=8+6*s,z=8+6*t;
            add(x,0,z,STONE_BRICKS);
            post(x,z,1,5,timber);
            if (stage==3) {
                for (int k=0; k<=3; ++k) {
                    int y=6+k*2;
                    post(x-s*k,z-t*k,y,y+1,k%2==0 ? JADE : eave);
                    add(x-s*k,y+1,z-t*(k+1),LIGHT);
                }
            }
        }
        if (stage<3) return;
        for (int s : SIGNS) for (int k=-2; k<=2; ++k) {
            int y=15-Math.abs(k);
            post(8+k,8+4*s,y,15,k==0 ? LIGHT : INK);
            post(8+4*s,8+k,y,15,k==0 ? LIGHT : INK);
        }
    }

    private void academy(int stage) {
        hatch(28,32,0,4);
        for (int z=43; z<=50; ++z) for (int side : SIGNS)
            inlay(34+side*2,z,z%3 == 0 ? LIGHT : JADE);
        if (stage < 2) return;
        // Mark ranges on the pavement, outside the three firing axes.
        for (int z=6; z<=42; ++z) for (int x : new int[]{6,10,14,18})
            inlay(x,z,(z-5)%5 == 0 ? LIGHT : z%2 == 0 ? JADE : paving);
        for (int x : new int[]{8,12,16}) {
            for (int a=-1; a<=1; ++a) add(x+a,5,5,a == 0 ? LIGHT : INK);
            add(x,6,5,coping);
        }
        if (stage < 3) return;
        // South fork: both flights land on the existing three-wide upper doorway.
        // The wall-side end is cantilevered to keep the cross street below it open.
        for (int s : SIGNS) {
            pad(34+s*4,34+s*4,-1,45,50,paving);
            pad(34+s*3,34+s*3,-1,45,50,paving);
            for (int i=0; i<5; ++i) for (int k=3; k<=4; ++k) {
                int x=34+s*k, z=49-i;
                if (i>0) add(x,i-1,z,boards);
                step(x,i,z,NORTH);
            }
            for (int x : new int[]{34+s*2,34+s*5}) {
                post(x,43,0,3,timber);
                add(x,4,43,LIGHT);
            }
            for (int k=3; k<=7; ++k) {
                int x=34+s*k;
                add(x,9,43,k%2==0 ? JADE : boards);
                add(x,10,44,k%2==0 ? LIGHT : eave);
            }
        }
        pad(28,40,4,43,44,boards);
        // From the west side door at y=5 to the top of the old covered walk at y=7.
        step(26,5,36,WEST);
        step(25,6,36,WEST);
        add(26,4,36,timber);
        add(25,5,36,timber);
        gallery();
        skyCourt();
    }

    /** An occupied bow gallery above the range wall. The 31-block span has open sides,
     * two continuous arched ribs, shaded bays and an unbroken view down to the targets. */
    private void gallery() {
        for (int z=7; z<=37; ++z) {
            boolean bay=(z-7)%5 == 0;
            int h=17-(z-22)*(z-22)/30;
            for (int x=19; x<=25; ++x) {
                add(x,6,z,bay ? timber : boards);
                boolean edge=x==19 || x==25;
                if ((edge || z==7 || z==37) && !(x==25 && z==36)) {
                    if (bay && edge && z>7 && z<37) light(x,7,z);
                    else add(x,7,z,bay ? RUST : boards);
                }
                if (x==20 || x==24) {
                    if (bay) {
                        if (x==20) post(x,z,3,5,timber);
                        post(x,z,7,h-2,timber);
                        add(x,h-1,z,LIGHT);
                    }
                    add(x,h,z,INK);
                    add(x,h+1,z,LIGHT);
                } else {
                    add(x,h,z,edge ? eave : bay ? timber : JADE);
                    if (edge) add(x,h+1,z,coping);
                }
                if (bay && x>=20 && x<=24) add(x,h-2,z,timber);
            }
            if (bay) {
                add(19,h-1,z,JADE);
                add(19,h-2,z,INK);
                add(19,h-3,z,LIGHT);
            }
        }
    }

    /** Open, flared annular roof over the northeast practice compass. A fixed plumb
     * bob marks the common origin of the two practice charts, high above the player. */
    private void skyCourt() {
        int x=36,z=14;
        for (int s : SIGNS) {
            for (int t : SIGNS) {
                int a=x+8*s, b=z+4*t;
                add(a,0,b,STONE_BRICKS);
                post(a,b,1,12,timber);
                post(a,b,13,15,RUST);
                for (int k=-1; k<=1; ++k) {
                    add(a+k,14,b,LIGHT);
                    add(a,15,b+k,timber);
                }
            }
            for (int j=-4; j<=4; ++j) add(x+s*8,15,z+j,timber);
        }
        for (int i=-10; i<=10; ++i) for (int j=-10; j<=10; ++j) {
            int q=i*i+j*j;
            if (q<36 || q>105) continue;
            int h=16+(q<50 ? 2 : q<68 ? 1 : q>95 ? 1 : 0);
            boolean spoke=i==0 || j==0 || Math.abs(i)==Math.abs(j);
            add(x+i,h,z+j,spoke ? LIGHT : q<50 ? JADE : eave);
            if (q<49 || q>87) add(x+i,h-1,z+j,q<49 ? INK : timber);
            if (spoke || q>95) add(x+i,h+1,z+j,spoke ? SANDSTONE_SLAB : coping);
        }
        for (int i=-8; i<=8; ++i) {
            int y=24-i*i/10;
            post(x+i,z,y-1,y,i%4==0 ? LIGHT : timber);
            if (Math.abs(i)>=6) post(x+i,z,16,y-2,INK);
        }
        post(x,z,11,22,timber);
        for (int y=7; y<=13; ++y) {
            int r=(4-Math.abs(y-10))/2;
            for (int i=-r; i<=r; ++i) for (int j=-r; j<=r; ++j)
                if (Math.abs(i)+Math.abs(j)<=r)
                    add(x+i,y,z+j,y==10 ? LIGHT : y==7 ? RUST : LIGHT_BLUE_STAINED_GLASS);
        }
    }

    private void observatory(int stage) {
        for (int z=28; z<34; ++z) inlay(16,z,z%2==0 ? RUST : LIGHT);
        if (stage < 2) return;
        // Give each of the three receding eaves a datum line on the cardinal axes.
        for (int t=0; t<3; ++t) for (int s : SIGNS) {
            int r=11-2*t, h=7*t+5;
            for (int i=-2; i<=2; ++i) {
                add(16+i,h+1,15+s*(r-1),i==0 ? LIGHT : JADE);
                add(16+s*(r-1),h+1,15+i,i==0 ? LIGHT : JADE);
            }
        }
        if (stage < 3) return;
        starStair();
        // Long inclined scale in the same plane as the existing inner ring. Leave
        // the northern sky clear, and tie both tips back to the hub along the axle.
        for (int i=-11; i<=11; ++i) {
            int y=30+Math.floorDiv(i,2);
            if (Math.abs(i)>=4) add(16+i,y,17,LIGHT);
            for (int j=-6; j<=11; ++j) {
                int q=i*i+j*j;
                if (q<94 || q>124) continue;
                boolean tick=i==0 || j==0 || Math.abs(i)==j || j==-6;
                add(16+i,y,17+j,tick ? RUST : q>109 ? LIGHT : INK);
                if (tick) add(16+i,y+1,17+j,SANDSTONE_SLAB);
            }
        }
    }

    /** Three flights of seven, with full landings at feet y=7,14,21. The west walk
     * meets the slit between the original two posts, without covering the ladder. */
    private void starStair() {
        for (int[] p : new int[][]{{26,4,6},{15,3,13},{5,2,20},{6,8,20},{6,15,20}}) {
            int x=p[0],z=p[1],top=p[2];
            add(x,-1,z,paving);
            add(x,0,z,STONE_BRICKS);
            for (int y=1; y<top; ++y)
                add(x,y,z,y%7==5 ? LIGHT : y%7==6 ? JADE : timber);
            pad(x-1,x+1,top-1,z-1,z+1,boards);
        }
        // Twin haunched ribs under the high walk. The ground-level cloister passes below.
        for (int z=2; z<=15; ++z) {
            int gap=Math.min(Math.abs(z-2),Math.min(Math.abs(z-8),Math.abs(z-15)));
            int rise=switch (gap) { case 0 -> 13; case 1 -> 16; case 2 -> 18; default -> 19; };
            for (int x : new int[]{5,7}) {
                post(x,z,rise,19,boards);
                add(x,rise-1,z,gap==0 ? LIGHT : JADE);
            }
            if (gap==0) pad(5,7,12,z,z,timber);
        }
        for (int n=0; n<7; ++n) {
            int z=13-n;
            for (int x=26; x<=27; ++x) {
                if (n>0) add(x,n-1,z,boards);
                step(x,n,z,NORTH);
            }
            for (int x : new int[]{25,28}) {
                add(x,n,z,INK);
                add(x,n+1,z,LIGHT);
            }
            for (int f=1; f<=2; ++f) {
                int x=(f==1 ? 23 : 13)-n, y=7*f+n;
                for (int k=3; k<=4; ++k) {
                    add(x,y-1,k,boards);
                    step(x,y,k,WEST);
                }
                for (int k : new int[]{2,5}) {
                    add(x,y,k,INK);
                    add(x,y+1,k,LIGHT);
                }
            }
        }
        pad(24,28,6,2,6,boards);
        pad(14,16,13,2,5,boards);
        pad(5,6,20,2,5,boards);
        pad(5,8,20,6,16,boards);
        pad(9,11,20,14,16,boards);
        for (int x=24; x<=28; ++x) add(x,7,2,JADE);
        for (int z=3; z<=6; ++z) add(28,7,z,JADE);
        for (int x=24; x<=25; ++x) add(x,7,6,JADE);
        for (int x=14; x<=16; ++x) for (int z : new int[]{2,5}) add(x,14,z,JADE);
        for (int z=2; z<=16; ++z) {
            add(5,21,z,JADE);
            if (z>=6 && z<14) add(8,21,z,JADE);
        }
        add(6,21,2,JADE);
        for (int x=6; x<=11; ++x) {
            add(x,21,16,JADE);
            if (x>=8) add(x,21,14,JADE);
        }
        light(24,7,5);
        light(5,22,6);
        light(5,22,15);
    }
}
