package dev.realm.frontier.city;

import static net.minecraft.world.level.block.Blocks.*;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Local south-facing shell. Machinery is owned by PlantMachines. Coordinates 0 and 17 are the two bays. */
final class IndustrialHall {
    private record Key(Architecture.Region region,Plant kind,int stage) {}
    private static final Map<Key,Map<BlockPos,BlockState>> CACHE=new ConcurrentHashMap<>();
    private static final int[] BOTH={-1,1};
    private record Stone(Block paving,Block column,Block render,Block roof,Block edge,Block light,Block glass) {}
    private static Stone style(Architecture.Region r) {
        return switch(r) {
            case MEADOW -> new Stone(STONE_BRICKS,BROWN_TERRACOTTA,WHITE_TERRACOTTA,BRICKS,MUD_BRICKS,OCHRE_FROGLIGHT,YELLOW_STAINED_GLASS);
            case PINE -> new Stone(POLISHED_ANDESITE,POLISHED_BASALT,SMOOTH_STONE,DEEPSLATE_BRICKS,GREEN_TERRACOTTA,SEA_LANTERN,LIGHT_GRAY_STAINED_GLASS);
            case RIVER -> new Stone(POLISHED_TUFF,RED_TERRACOTTA,WHITE_CONCRETE,DEEPSLATE_TILES,POLISHED_BLACKSTONE_BRICKS,OCHRE_FROGLIGHT,LIGHT_BLUE_STAINED_GLASS);
            case DUNE -> new Stone(CUT_SANDSTONE,RED_SANDSTONE,SMOOTH_SANDSTONE,SMOOTH_RED_SANDSTONE,WAXED_OXIDIZED_CUT_COPPER,OCHRE_FROGLIGHT,ORANGE_STAINED_GLASS);
            case HARBOR -> new Stone(TUFF_BRICKS,PRISMARINE_BRICKS,WHITE_TERRACOTTA,DARK_PRISMARINE,BLUE_TERRACOTTA,SEA_LANTERN,CYAN_STAINED_GLASS);
            case HILL -> new Stone(ANDESITE,BRICKS,GRANITE,RED_NETHER_BRICKS,CHISELED_STONE_BRICKS,PEARLESCENT_FROGLIGHT,WHITE_STAINED_GLASS);
        };
    }
    private static final Block STEEL=POLISHED_DEEPSLATE;
    private static final Block COPPER=WAXED_EXPOSED_CUT_COPPER;
    private static final Block GRILLE=WAXED_WEATHERED_COPPER_GRATE;
    private final Architecture.Region region;
    private final Plant kind;
    private final Stone s;
    private final Block paint;
    private final Map<BlockPos,BlockState> blocks=new LinkedHashMap<>();
    private int cx;

    static Map<BlockPos,BlockState> shell(Architecture.Region r, Plant kind, int stage) {
        if(stage<1 || stage>3) throw new IllegalArgumentException("industrial stage "+stage);
        return CACHE.computeIfAbsent(new Key(r,kind,stage), key -> new IndustrialHall(key).plan(stage));
    }

    private IndustrialHall(Key key) {
        region=key.region;
        s=style(region);
        kind=switch(key.kind) {
            case CRUSH -> Plant.MILL;
            case SOUL,KILN,SMELT -> Plant.WASH;
            case PLATE,ALLOY -> Plant.PACK;
            default -> key.kind;
        };
        paint=switch(kind) {
            case QUARRY -> YELLOW_CONCRETE;
            case MILL -> LIME_TERRACOTTA;
            case WASH -> CYAN_CONCRETE;
            case PACK -> RED_CONCRETE;
            case POWER -> PURPLE_CONCRETE;
            default -> throw new IllegalArgumentException(kind.name());
        };
    }

    private Map<BlockPos,BlockState> plan(int stage) {
        wing(0);
        if(stage>=2) {
            wing(17);
            cx=0;
            link();
        }
        if(stage>=3) {
            for(int centre:new int[]{0,17}) {
                cx=centre;
                finish();
            }
            cx=0;
            skybridge();
        }
        return Collections.unmodifiableMap(blocks);
    }

    // The two clear roof squares carry the vertical drive and parcel lifts. The chain runs above y=11.
    private void at(int x,int y,int z,Block block) {
        int gx=x+cx, u=gx<9?gx:gx-17;
        int a=Math.abs(u), b=Math.abs(z);
        if(y==0 && u==0 && z>=-2 && z<=0)return;
        if(y>0 && y<=5 && b<=4 && (a<=5 || gx==11))return;
        if(y>0 && a<=1 && b<=1)return;
        if(y>0 && y<=3 && (a<=1 || b<=1 || (a==4 && z>=3)))return;
        // Earlier construction phases, including their exact block states, always win.
        blocks.putIfAbsent(new BlockPos(gx,y,z),block.defaultBlockState());
    }
    private void column(int x,int z,int min,int max,Block block) {
        for(int y=min;y<=max;y++)at(x,y,z,block);
    }
    private void wing(int centre) {
        cx=centre;
        for(int x=-7;x<=7;x++)for(int z=-7;z<=7;z++) {
            int ax=Math.abs(x), az=Math.abs(z);
            Block stone=s.paving;
            if(ax==7||az==7)stone=s.edge;
            else if(ax==1||az==1)stone=POLISHED_ANDESITE;
            else if(ax==5 && az<=4)stone=(z&1)==0?paint:STEEL;
            else if(ax==4 && z>=3)stone=x<0?LIGHT_BLUE_TERRACOTTA:ORANGE_TERRACOTTA;
            else if(ax==3 && az==5)stone=s.light;
            at(x,0,z,stone);
        }
        switch(kind) {
            case QUARRY -> quarry();
            case MILL -> mill();
            case WASH -> wash();
            case PACK -> press();
            case POWER -> station();
            default -> throw new IllegalStateException();
        }
        regional();
    }

    // Solid glass avoids connection changes and preserves the stained-glass shadows through upgrades.
    private void walls(int height,Block window) {
        for(int sign:BOTH) {
            for(int z=-6;z<=6;z++)for(int y=1;y<=height;y++) {
                boolean rib=z%3==0;
                Block b=rib?s.column:y==1?STEEL:y==height?s.roof:y==height-1?s.render:window;
                if(rib && y==4)b=s.light;
                at(sign*7,y,z,b);
            }
            for(int x=-6;x<=6;x++)for(int y=1;y<=height;y++) {
                int a=Math.abs(x);
                boolean pier=a==2||a==6;
                Block b=pier?s.column:y==height?s.roof:y==1?s.edge:a<=1?s.render:s.glass;
                if(pier && y==5)b=paint;
                if(a==4 && y==4)b=s.light;
                at(x,y,sign*6,b);
            }
        }
    }

    // Gantry crane: see-through trusses, striped end carriages and a suspended cage of rough stone.
    private void quarry() {
        int top=cx==0?8:10;
        for(int side:BOTH) {
            for(int z:new int[]{-4,4}) {
                column(7*side,z,1,2,s.paving);
                for(int y=3;y<=top;y++) {
                    at(7*side,y,z,y%3==0?s.column:paint);
                    if(y>=6)at((7-((y-6)%3))*side,y,z,STEEL);
                }
                at(side*7,top+1,z,s.light);
            }
            for(int z=-5;z<=5;z++) at(side*7,top,z,STEEL);
            for(int x=-6;x<=6;x++) {
                int z=side*4;
                at(x,top-1,z,STEEL);
                at(x,top,z,Math.abs(x)>=4 && (x&1)==0?BLACK_CONCRETE:paint);
                at(x,top+1,z,Math.abs(x)%3==0?COPPER:paint);
                if(x%3==0)at(x,top,z-side,GRILLE);
            }
            for(int x=2;x<=6;x++) {
                int h=1+(x+side+3)%3;
                column(x*side,-6,1,h,side<0?TUFF:GRANITE);
                at(x*side,h+1,-6,x%2==0?POLISHED_ANDESITE:CALCITE);
            }
            for(int z:new int[]{-3,3})column(side*7,z,1,2,s.edge);
        }
        int crane=cx==0?3:-3;
        for(int z=-3;z<=3;z++) {
            at(crane,top,z,paint);
            at(crane+1,top,z,STEEL);
        }
        for(int x=crane-1;x<=crane+1;x++) {
            at(x,top+1,1,x==crane?s.light:paint);
            at(x,6,1,x==crane?CHISELED_TUFF:GRILLE);
        }
        column(crane,1,7,top-1,STEEL);
        for(int side:BOTH) {
            for(int x=2;x<=6;x++)at(x*side,5,6,(x&1)==0?s.roof:paint);
            column(side*6,6,1,4,s.column);
            at(side*6,4,5,s.light);
        }
    }

    // White drum and four pitched sails in front. The second bay carries two high grain silos.
    private void mill() {
        walls(5,s.glass);
        if(cx==0) {
            for(int x=-7;x<=7;x++)for(int z=-6;z<=6;z++) {
                int d=Math.max(Math.abs(x),Math.abs(z));
                int h=6+(7-d)*2/3;
                boolean rib=x==0||z==0||Math.abs(x)==Math.abs(z);
                at(x,h,z,rib?s.edge:d==2?s.light:d%2==0?s.roof:paint);
                if(d>0 && (7-d)*2/3 != (6-d)*2/3)at(x,h-1,z,s.roof);
            }
            // Four hand-built sails; each blade has a leading spar, ivory cloth and a contrasting tip.
            for(int i=1;i<=3;i++)for(int j=0;j<=i;j++)for(int turn=0;turn<4;turn++) {
                int x=i,y=j;
                for(int rot=0;rot<turn;rot++){int tmp=x;x=-y;y=tmp;}
                if(j==0 && i>1)continue;
                at(x,7+y,7,j==i?s.column:i==3?paint:SMOOTH_QUARTZ);
            }
            for(int i=-1;i<=1;i++)for(int h=6;h<=8;h++)at(i,h,7,i==0&&h==7?s.light:COPPER);
            column(0,6,6,7,s.column);
        } else {
            for(int x=-7;x<=7;x++)for(int z=-6;z<=6;z++)
                if(Math.abs(x)>=6 || Math.abs(z)>=4)at(x,6,z,s.roof);
            for(int sign:BOTH) {
                for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++) {
                    int d=x*x+z*z;
                    if(d>12)continue;
                    int u=4*sign+x;
                    if(d>=6)for(int y=6;y<=9;y++)at(u,y,z,y==8?paint:s.render);
                    at(u,d<3?11:10,z,d<3?s.edge:s.roof);
                    if(d<3)at(u,10,z,s.column);
                }
            }
        }
    }

    // Curved glass over the wash floor. The second bay has amber furnace windows and twin flues.
    private void wash() {
        boolean furnace=cx!=0;
        walls(5,furnace?ORANGE_STAINED_GLASS:LIGHT_BLUE_STAINED_GLASS);
        for(int x=-7;x<=7;x++) {
            int a=Math.abs(x);
            int top=furnace?6+Math.max(0,1-a/4):a>=7?6:a>=6?7:a>=5?8:a>=3?9:10;
            for(int z=-6;z<=6;z++) {
                if(furnace && Math.abs(z+3)<=1 && Math.abs(a-4)<=1)continue;
                boolean rib=z%3==0;
                Block cap=rib?s.roof:furnace?COPPER:a==0?s.light:a%2==0?CYAN_STAINED_GLASS:LIGHT_BLUE_STAINED_GLASS;
                at(x,top,z,cap);
                if(a==3||a==5||a==6||a==7)at(x,top-1,z,rib?s.column:paint);
                if(z==6||z==-6)column(x,z,6,top-1,a%3==0?paint:s.glass);
            }
        }
        if(furnace) {
            for(int side:BOTH) {
                chimney(4*side,-3,side<0?11:10,BRICKS);
                for(int x=2;x<=5;x++) {
                    at(side*x,6,7,DARK_PRISMARINE);
                    at(side*x,5,7,x%2==0?OCHRE_FROGLIGHT:COPPER);
                }
            }
        } else {
            // A glazed roundel with four quarter-turn vanes and a lit central bearing.
            for(int x=-4;x<=4;x++)for(int dy=-3;dy<=4;dy++) {
                int d=x*x+dy*dy;
                if(d>17)continue;
                boolean blade=(x*dy>0 && Math.abs(x)>=Math.abs(dy)) || (x*dy<0 && Math.abs(dy)>Math.abs(x));
                Block b=d==0?SEA_LANTERN:d<=2?COPPER:d>=12?STEEL:blade?paint:WHITE_STAINED_GLASS;
                at(x,7+dy,7,b);
            }
        }
    }
    private void chimney(int x,int z,int top,Block material) {
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++) {
            if(i==0 && j==0) {
                at(x,6,z,OCHRE_FROGLIGHT);
                continue;
            }
            for(int h=6;h<=top;h++) {
                Block b=h==top?STEEL:h==top-1?paint:h==7?s.edge:material;
                at(x+i,h,z+j,b);
            }
        }
    }

    // Cantilever sawtooth roof, illuminated northlights and a suspended forge hammer.
    private void press() {
        walls(5,GRAY_STAINED_GLASS);
        for(int z=-6;z<=6;z++) {
            int pitch=Math.floorMod(z+6,4);
            int ridge=6+pitch;
            for(int x=-7;x<=7;x++) {
                int a=Math.abs(x);
                if(cx!=0 && a>=3 && a<=5 && Math.abs(z+4)<=1)continue;
                Block b=pitch==3?paint:(a==0||a==4)?STEEL:s.roof;
                at(x,ridge,z,b);
                if(pitch==3)column(x,z,6,8,a%3==0?STEEL:ORANGE_STAINED_GLASS);
                else if(a==7)column(x,z,6,ridge-1,s.column);
                else if(pitch>0)at(x,ridge-1,z,s.edge);
            }
        }
        for(int side:BOTH) {
            column(side*5,6,1,9,STEEL);
            column(side*5,7,1,9,paint);
            for(int y:new int[]{4,8})at(side*5,y,5,s.light);
            if(cx!=0)chimney(4*side,-4,11,POLISHED_BASALT);
        }
        for(int x=-5;x<=5;x++) {
            at(x,10,7,STEEL);
            at(x,9,7,Math.abs(x)%2==0?paint:BLACK_CONCRETE);
            if(Math.abs(x)<=1)column(x,7,7,8,COPPER);
            if(Math.abs(x)<=3)at(x,6,7,STEEL);
            if(Math.abs(x)<=2)at(x,5,7,Math.abs(x)==2?OCHRE_FROGLIGHT:ORANGE_TERRACOTTA);
        }
    }

    // Lightning crest, paired induction coils and a flared cooling tower with a hollow core.
    private void station() {
        walls(5,PURPLE_STAINED_GLASS);
        for(int x=-7;x<=7;x++)for(int z=-6;z<=6;z++) {
            int a=Math.abs(x);
            at(x,6,z,(a==3||a==6)?paint:s.roof);
            if(cx!=0) {
                int r=x*x+z*z;
                for(int y=7;y<=11;y++) {
                    int radius=switch(y){case 7,11->5;case 8,10->4;default->3;};
                    if(r>(radius-1)*(radius-1) && r<=radius*radius+2) {
                        Block ring=y==11?COPPER:y==9?CYAN_STAINED_GLASS:(x+z)%3==0?s.edge:s.render;
                        at(x,y,z,ring);
                    }
                }
            } else if(z>=-4 && z<=4 && a<=1) {
                at(x,7,z,a==1?COPPER:SEA_LANTERN);
            }
        }
        if(cx==0) {
            for(int sign:BOTH)for(int y=7;y<=11;y++) {
                int radius=y%2==0?2:1;
                for(int i=-radius;i<=radius;i++)for(int z=-radius;z<=radius;z++) {
                    int r=i*i+z*z;
                    if(r>radius*radius+1)continue;
                    at(sign*4+i,y,z,y==11?SEA_LANTERN:y%2==0?COPPER:r==0?s.light:LIGHT_BLUE_STAINED_GLASS);
                }
            }
        }
        for(int x=-3;x<=3;x++)for(int y=4;y<=9;y++) {
            int bolt=switch(y){case 4->-1;case 5->0;case 6->1;case 7->-1;case 8->0;default->1;};
            at(x,y,7,(x==bolt || y==7 && Math.abs(x)<=1)?SEA_LANTERN:Math.abs(x)==3?COPPER:paint);
        }
        for(int x=-3;x<=3;x++)at(x,10,7,s.edge);
    }

    // Regional silhouettes: river eaves turn up, alpine caps climb, desert parapets alternate,
    // and the harbour sheds have a copper cornice. Keep the interior and all doors traversable.
    private void regional() {
        for(int side:BOTH)for(int end:BOTH) {
            int z=end*6;
            column(side*6,z,1,4,s.column);
            at(side*6,5,z,s.light);
            at(side*6,6,z,s.edge);
            int x=side*7;
            switch(region) {
                case MEADOW -> {
                    column(x,z,1,5,s.column);
                    for(int i=0;i<=2;i++)at(x-side*i,6+i,z,s.roof);
                    at(x-side*2,7,z,s.edge);
                }
                case PINE -> {
                    column(x,z,1,6,s.column);
                    column(x-side,z,6,7,s.roof);
                    at(x-side,8,z,SMOOTH_STONE_SLAB);
                }
                case RIVER -> {
                    column(x,z,1,5,s.column);
                    at(x,6,z,DEEPSLATE_TILE_SLAB);
                    at(x,6,end*7,s.roof);
                    at(x,7,end*7,DEEPSLATE_TILE_SLAB);
                    at(x,5,end*7,s.light);
                }
                case DUNE -> {
                    column(x,z,1,6,s.render);
                    for(int i=0;i<4;i++)at(x-side*i,6,z,s.render);
                    for(int i=0;i<4;i+=2)at(x-side*i,7,z,CUT_SANDSTONE);
                }
                case HARBOR -> {
                    column(x,z,1,5,s.column);
                    for(int i=0;i<=2;i++)at(x-side*i,5,end*7,i==1?s.light:WAXED_OXIDIZED_CUT_COPPER);
                }
                case HILL -> {
                    column(x,z,1,6,s.column);
                    for(int i=1;i<=3;i++)at(x-side*i,6,end*7,BRICKS);
                    at(x-side*2,7,end*7,BRICK_SLAB);
                }
            }
        }
    }

    private void link() {
        for(int x=7;x<=10;x++)for(int z=-3;z<=3;z++) {
            at(x,0,z,Math.abs(z)==3?s.edge:POLISHED_ANDESITE);
            if(Math.abs(z)==3) {
                column(x,z,1,1,STEEL);
                column(x,z,2,4,(x==7||x==10)?s.column:s.glass);
            }
            at(x,5,z,Math.abs(z)==3?paint:z==0?s.light:s.roof);
        }
    }

    // Final expansion adds a rear service court, lamps, an overhead transfer line and facade canopies.
    private void finish() {
        for(int x=-6;x<=6;x++) {
            at(x,0,-8,Math.abs(x)<=1?POLISHED_ANDESITE:s.edge);
            if(Math.abs(x)==6) {
                column(x,-8,1,4,s.column);
                at(x,5,-8,s.light);
            }
            at(x,6,-8,(x&1)==0?paint:s.edge);
            at(x,6,-7,Math.abs(x)==3?s.light:s.roof);
            if(Math.abs(x)>=2 && Math.abs(x)<=6) {
                at(x,0,8,s.paving);
                at(x,4,8,Math.abs(x)%2==0?paint:s.render);
                at(x,4,7,s.roof);
                if(Math.abs(x)==6) {
                    column(x,8,1,2,s.column);
                    at(x,3,8,s.light);
                }
            }
        }
        for(int z=-6;z<=-3;z++)at(-2,6,z,STEEL);
        // Frame the vertical drive without obscuring the opening.
        for(int i=-2;i<=2;i++)for(int side:BOTH) {
            at(i,6,side*2,i==0?s.light:STEEL);
            at(side*2,6,i,i==0?s.light:STEEL);
        }
    }

    private void skybridge() {
        for(int x=4;x<=13;x++) {
            at(x,7,-3,STEEL);
            at(x,8,-3,x==8||x==9?s.light:paint);
            at(x,9,-3,s.edge);
            if(x==7||x==10)column(x,-3,5,8,s.column);
            if(x>=7&&x<=10) {
                at(x,7,-2,COPPER);
                at(x,8,-2,GRILLE);
                at(x,9,-2,paint);
            }
        }
    }
}
