package dev.realm.frontier.city;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.core.Direction.*;

/** East bank. A meridian observatory, book courts, teaching hall and guard exercise yard. */
final class CrownAcademy {
    private static final int[] SIDES={-1,1};
    private static final Block INK=DEEPSLATE_TILES,BLUE=BLUE_CONCRETE,WOOD=STRIPPED_DARK_OAK_LOG,
        CU=WAXED_EXPOSED_CUT_COPPER,BRONZE=WAXED_CUT_COPPER,JADE=WAXED_WEATHERED_CUT_COPPER,
        IVORY=SMOOTH_SANDSTONE,IRON=POLISHED_BLACKSTONE_BRICKS;
    private final CrownMap m;
    private CrownAcademy(CrownMap m){this.m=m;}
    static void build(CrownMap m){new CrownAcademy(m).district();}
    private void p(int x,int y,int z,Block block){m.set(x,y,z,block);}
    private void p(int x,int y,int z,BlockState state){m.set(x,y,z,state);}
    private void f(int x,int y,int z,int a,int b,int c,Block block){m.box(x,y,z,a,b,c,block);}
    private void col(int x,int z,int y,int high,Block b){f(x,y,z,x,high,z,b);}
    private void stair(int x,int y,int z,Block b,Direction face,boolean high){
        p(x,y,z,b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,face)
            .setValue(BlockStateProperties.HALF,high?Half.TOP:Half.BOTTOM));
    }
    private void slab(int x,int y,int z,Block b,boolean high){
        p(x,y,z,b.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE,high?SlabType.TOP:SlabType.BOTTOM));
    }
    private void ladder(int x,int z,int top){
        col(x,z-1,1,top,WOOD);
        for(int h=1;h<=top;h++)p(x,h,z,LADDER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,SOUTH));
    }
    private static int facet(int i,int j){
        return Math.max(Math.abs(i),Math.abs(j))+(Math.min(Math.abs(i),Math.abs(j))+1)/2;
    }
    private void district(){
        // Two axial walks enter at the western gate and the south end of the book court.
        for(int x=6;x<=87;x++)for(int z=-100;z<=-15;z++){
            int a=Math.abs(x-47),b=Math.abs(z+41);
            boolean crossing=a<=3||b<=3||x<52&&Math.abs(z+49)<=2;
            if(crossing||Math.abs(x-28)<=2||Math.abs(x-69)<=2){
                int k=Math.min(a,b);
                p(x,0,z,crossing&&k==3?INK:crossing&&k==2?POLISHED_ANDESITE:
                    Math.floorMod(x-z,5)==0?STONE_BRICKS:SMOOTH_STONE);
            }else if(z<-52&&(x==9||x==85||z==-98||z==-54))p(x,0,z,TUFF_BRICKS);
        }
        observatory(28,-84);
        basin(28,-61);
        library(69,-86,12,7,3,false);
        library(70,-66,10,5,2,false);
        library(26,-30,14,6,2,true);
        arcade(47,-77,19,false);
        arcade(69,-76,13,true);
        for(int side:SIDES){
            cloister(28+side*14,-61);
            for(int dz:new int[]{-82,-93})obelisk(28+side*16,dz);
            for(int dx:new int[]{13,39})tree(dx,-32+side*14,side==1);
        }
        for(int z:new int[]{-36,-28,-20}){
            tree(43,z,false);obelisk(53,z);
        }
        for(int z:new int[]{-93,-70,-58})tree(85,z,true);
        barracks();
        gate(8,-41,true);gate(47,-18,false);
    }
    private void obelisk(int x,int z){
        p(x,1,z,CHISELED_TUFF_BRICKS);col(x,z,2,4,IRON);p(x,5,z,CU);
        p(x,6,z,LIGHT_BLUE_STAINED_GLASS);slab(x,7,z,DEEPSLATE_TILE_SLAB,false);
    }
    private void tree(int x,int z,boolean pine){
        col(x,z,1,6,STRIPPED_SPRUCE_LOG);
        var leaves=(pine?SPRUCE_LEAVES:CHERRY_LEAVES).defaultBlockState().setValue(BlockStateProperties.PERSISTENT,true);
        for(int k=0;k<(pine?6:4);k++){
            int r=pine?2-k/2:k==0||k==3?1:2;
            for(int i=-r;i<=r;i++)for(int j=-r;j<=r;j++)if(i*i+j*j<=r*r+1)
                p(x+i,4+k,z+j,leaves);
        }
    }
    private void observatory(int x,int z){
        for(int a=-14;a<=14;a++)for(int b=-14;b<=14;b++){
            int d=facet(a,b);
            if(d<=14)p(x+a,0,z+b,d==14?POLISHED_BLACKSTONE:d==12?CU:STONE_BRICKS);
        }
        for(int floor=0;floor<4;floor++){
            int y=floor*8,r=new int[]{10,8,6,5}[floor];
            for(int i=-r-3;i<=r+3;i++)for(int j=-r-3;j<=r+3;j++){
                int u=Math.abs(i),v=Math.abs(j),d=facet(i,j);
                if(d<=r+1)p(x+i,y,z+j,d>=r?POLISHED_BLACKSTONE:SPRUCE_PLANKS);
                if(d==r){
                    int t=Math.min(u,v);
                    boolean opening=t<2, pier=t==2||Math.abs(u-v)<=1;
                    if(!opening){
                        p(x+i,y+1,z+j,CHISELED_STONE_BRICKS);
                        for(int k=2;k<=5;k++){
                            Block skin=pier?(k==5?BRONZE:POLISHED_BLACKSTONE):k==5?IVORY:
                                t%3==0?BLUE:CYAN_STAINED_GLASS;
                            if(floor<3||pier)p(x+i,y+k,z+j,skin);
                        }
                    }else if(floor>0)p(x+i,y+1,z+j,DARK_OAK_FENCE);
                    p(x+i,y+6,z+j,BLUE);
                }
                int hole=floor==3?0:floor==2?5:r-2;
                if(d<=r+3&&d>=hole){
                    int lift=u>=r+2&&v<=1||v>=r+2&&u<=1?1:0;
                    int h=y+6+Math.min(2,(r+3-d)/2)+lift;
                    p(x+i,h,z+j,d==r+3?INK:u==v||i==0||j==0?JADE:BLUE);
                    if(d==r+3)slab(x+i,h-1,z+j,DEEPSLATE_TILE_SLAB,true);
                    if(d==r+2&&Math.min(u,v)==1)p(x+i,h+1,z+j,BRONZE);
                    if(d==r+1&&lift==0)p(x+i,h-1,z+j,IRON);
                }
            }
            for(int s:SIDES){
                for(int q:SIDES){
                    col(x+s*2,z+q*r,y+1,y+5,STRIPPED_WARPED_STEM);
                    col(x+s*r,z+q*2,y+1,y+5,STRIPPED_WARPED_STEM);
                }
                for(int i=1;i<=r-2;i++)p(x+s*i,y,z,BLUE_TERRACOTTA);
                p(x+s*3,y+1,z-2,BOOKSHELF);
            }
            p(x,y,z,SEA_LANTERN);
        }
        ladder(x-1,z-2,28);
        // Three meridians around a translucent suspended globe. No moving entities.
        col(x,z,32,52,BRONZE);
        for(int i=-10;i<=10;i++)for(int j=-10;j<=10;j++){
            int q=i*i+j*j;
            if(Math.abs(q-100)<=10)p(x+i,42+j,z,i==0||j==0?GOLD_BLOCK:BRONZE);
            if(Math.abs(q-81)<=9)p(x,42+i,z+j,i==0||j==0?GOLD_BLOCK:CU);
            if(Math.abs(q-64)<=8)p(x+i,42+Math.floorDiv(i,3),z+j,i==0||j==0?GOLD_BLOCK:JADE);
            if(q<=9)for(int k=-3;k<=3;k++)if(q+k*k<=10&&q+k*k>=5)
                p(x+i,42+k,z+j,Math.abs(k)==1?BLUE_STAINED_GLASS:LIGHT_BLUE_STAINED_GLASS);
        }
        p(x,42,z,SEA_LANTERN);p(x,53,z,LIGHTNING_ROD);
    }
    private void basin(int x,int z){
        // Concentric sills and still water, with a low walk across both axes.
        for(int i=-8;i<=8;i++)for(int j=-8;j<=8;j++){
            int d=facet(i,j);if(d>8)continue;
            boolean walk=Math.abs(i)<=1||Math.abs(j)<=1;
            p(x+i,0,z+j,d==8?IRON:d==7?JADE:d<=2?INK:walk?SMOOTH_QUARTZ:WATER);
            if(d==8&&!walk&&Math.abs(i+j)%3==0)slab(x+i,1,z+j,STONE_BRICK_SLAB,false);
        }
        for(int s:SIDES)for(int q:SIDES){
            int i=x+s*4,j=z+q*4;
            p(i,0,j,CU);col(i,j,1,3,PRISMARINE_WALL);
            p(i,4,j,LIGHT_BLUE_STAINED_GLASS);slab(i,5,j,DARK_PRISMARINE_SLAB,false);
        }
        p(x,1,z,CHISELED_QUARTZ_BLOCK);p(x,2,z,SEA_LANTERN);
        p(x,3,z,BLUE_STAINED_GLASS);p(x,4,z,LIGHT_BLUE_STAINED_GLASS);
    }
    private void roof(int x,int z,int y,int w,int d,boolean military){
        Block cap=military?POLISHED_BLACKSTONE:BLUE;
        for(int i=-w;i<=w;i++)for(int j=-d;j<=d;j++){
            int u=w-Math.abs(i),v=d-Math.abs(j),depth=Math.min(v,u+2);
            int curl=Math.max(0,2-u-v),h=y+(depth*depth+d)/(2*d)+curl;
            boolean rib=u+2==v||j==0||u==0||v==0;
            p(x+i,h,z+j,rib?INK:cap);
            if(rib)slab(x+i,h+1,z+j,military?POLISHED_BLACKSTONE_BRICK_SLAB:DARK_PRISMARINE_SLAB,false);
            if(curl>0)p(x+i,h-1,z+j,INK);
            if(u==0&&v==0)p(x+i,h+1,z+j,military?RED_NETHER_BRICKS:CU);
            if(j==0&&u>=d-2){
                p(x+i,h+1,z+j,IRON);
                if(u==d-2)p(x+i,h+2,z+j,BRONZE);
            }
        }
    }
    private void library(int x,int z,int w,int d,int floors,boolean lecture){
        for(int level=0;level<floors;level++){
            int y=level*6;
            f(x-w,y,z-d,x+w,y,z+d,SPRUCE_PLANKS);
            for(int i=-w;i<=w;i++)for(int j=-d;j<=d;j++){
                boolean edge=Math.abs(i)==w;
                if(!edge&&Math.abs(j)<d)continue;
                int n=Math.abs(edge?j:i);
                boolean pier=n%5==2||edge&&Math.abs(j)==d;
                if(pier){
                    col(x+i,z+j,y+1,y+5,WOOD);
                    p(x+i,y+1,z+j,CHISELED_STONE_BRICKS);p(x+i,y+5,z+j,CU);
                }else if(n>=2){
                    p(x+i,y+1,z+j,BLUE_TERRACOTTA);
                    for(int k=2;k<5;k++)p(x+i,y+k,z+j,
                        n%5==0?IVORY:k==4?BLUE_STAINED_GLASS:LIGHT_BLUE_STAINED_GLASS);
                    p(x+i,y+5,z+j,IVORY);
                }else if(level>0)p(x+i,y+1,z+j,DARK_OAK_FENCE);
                p(x+i,y+6,z+j,INK);
            }
            for(int side:SIDES)for(int i=-w;i<=w;i++){
                int j=z+side*(d+1);
                p(x+i,y+5,j,Math.abs(i)%5==2?CU:BLUE);
                if(Math.abs(i)%5==2)
                    stair(x+i,y+4,j,DARK_OAK_STAIRS,side>0?NORTH:SOUTH,true);
                slab(x+i,y+5,j+side,DEEPSLATE_TILE_SLAB,false);
            }
            for(int s:SIDES){
                if(!lecture){
                    for(int i=4;i<w-1;i+=4)for(int j=-d+2;j<=d-2;j++)if(Math.abs(j)>1)
                        col(x+s*i,z+j,y+1,y+3,BOOKSHELF);
                }else{
                    for(int i=3;i<w-1;i+=3)for(int j=-2;j<=4;j+=3){
                        stair(x+s*i,y+1,z+j,SPRUCE_STAIRS,SOUTH,false);
                        p(x+s*i,y+1,z+j-1,CARTOGRAPHY_TABLE);
                    }
                    f(x-5,y+1,z-d+1,x+5,y+1,z-d+3,DARK_OAK_PLANKS);
                    f(x-4,y+2,z-d+1,x+4,y+4,z-d+1,BLUE_TERRACOTTA);
                    p(x,y+3,z-d+1,CU);
                }
                p(x+s*3,y+5,z,SEA_LANTERN);
            }
        }
        ladder(x-w+1,z-d+1,6*(floors-1)+3);
        roof(x,z,floors*6+1,w+2,d+2,false);
        if(lecture){
            // Copper-framed entrance and a book-shaped clerestory.
            for(int side:SIDES)col(x+side*3,z+d+3,1,6,STRIPPED_WARPED_STEM);
            roof(x,z+d+2,7,5,2,false);
            for(int i=-4;i<=4;i++){
                int y=18+Math.abs(i)/2;
                col(x+i,z,y-2,y,Math.abs(i)==4?CU:LIGHT_BLUE_STAINED_GLASS);
                p(x+i,y+1,z,JADE);
            }
        }
    }
    private void arcade(int x,int z,int span,boolean alongX){
        for(int i=-span;i<=span;i++)for(int j=-2;j<=2;j++){
            int a=x+(alongX?i:j),b=z+(alongX?j:i);
            if(Math.abs(j)==2){
                if(i%5==0)col(a,b,1,4,WOOD);
                slab(a,5,b,DEEPSLATE_TILE_SLAB,false);
            }else p(a,5,b,j==0?BLUE:INK);
            if(j==0)slab(a,6,b,DARK_PRISMARINE_SLAB,false);
        }
    }
    private void cloister(int x,int z){
        for(int i=-5;i<=5;i++)for(int j=-5;j<=5;j++){
            int d=facet(i,j);if(d>5)continue;
            if(d<=4)p(x+i,0,z+j,d==4?POLISHED_BLACKSTONE:STRIPPED_OAK_WOOD);
            if(d==3&&Math.min(Math.abs(i),Math.abs(j))==1)col(x+i,z+j,1,5,WOOD);
            int h=5+(5-d)/2;
            p(x+i,h,z+j,d==5||i==0||j==0?INK:BLUE);
            if(d==5)slab(x+i,h-1,z+j,DARK_PRISMARINE_SLAB,true);
        }
        p(x,8,z,CU);p(x,9,z,LIGHTNING_ROD);
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)p(x+i,1,z+j,i==0&&j==0?CYAN_CARPET:BLUE_CARPET);
    }
    private void gate(int x,int z,boolean west){
        for(int i=-6;i<=6;i++){
            int a=x+(west?0:i),b=z+(west?i:0);
            if(Math.abs(i)==3||Math.abs(i)==5){
                col(a,b,1,6,WOOD);p(a,1,b,CHISELED_STONE_BRICKS);p(a,5,b,CU);
            }
            p(a,6,b,BLUE);p(a,7,b,IRON);
            if(Math.abs(i)<=1)p(a,5,b,i==0?BRONZE:BLUE);
            for(int j=-2;j<=2;j++){
                int h=7+(2-Math.abs(j))+(Math.abs(i)==6?1:0);
                p(a+(west?j:0),h,b+(west?0:j),j==0?JADE:INK);
            }
        }
    }
    private void barracks(){
        // Paired garrison wings flank the covered passage to the drill ground.
        int z=-52;
        for(int x:new int[]{62,78}){
            f(x-6,0,z-4,x+6,0,z+4,STONE_BRICKS);
            for(int i=-6;i<=6;i++)for(int j=-4;j<=4;j++){
                if(Math.abs(i)!=6&&Math.abs(j)!=4)continue;
                int n=Math.abs(i)==6?Math.abs(j):Math.abs(i);
                if(n%4==2)col(x+i,z+j,1,5,STRIPPED_MANGROVE_LOG);
                else if(n>=2){
                    col(x+i,z+j,1,4,ANDESITE);
                    if(n%2==1)col(x+i,z+j,2,3,IRON_BARS);
                }
                p(x+i,5,z+j,WOOD);
            }
            for(int side:SIDES){
                for(int k=2;k<=5;k++){
                    p(x+k*side,1,z-2,DARK_OAK_PLANKS);
                    p(x+k*side,1,z-1,RED_WOOL);
                }
                col(x+4*side,z+5,1,5,WOOD);
                col(x+4*side,z+6,3,4,RED_WOOL);
            }
            roof(x,z,6,7,5,true);
        }
        for(int i=55;i<=85;i++)for(int j=-34;j<=-23;j++){
            boolean bound=i==55||i==85||j==-34||j==-23;
            p(i,0,j,bound?TUFF_BRICKS:i==70?WHITE_TERRACOTTA:
                (i+j)%5==0?PACKED_MUD:COARSE_DIRT);
        }
        for(int i:new int[]{58,62,66,74,78,82}){
            col(i,-32,1,3,SPRUCE_FENCE);p(i,2,-32,HAY_BLOCK);p(i,3,-32,CARVED_PUMPKIN);
            p(i-1,2,-32,SPRUCE_FENCE);p(i+1,2,-32,SPRUCE_FENCE);
            col(i,-24,1,2,SPRUCE_LOG);p(i,3,-24,TARGET);
        }
        for(int x:new int[]{59,82}){
            for(int s:SIDES)for(int q:SIDES)col(x+2*s,-19+q*2,1,7,WOOD);
            f(x-2,5,-21,x+2,5,-17,DARK_OAK_PLANKS);
            ladder(x-1,-19,6);
            roof(x,-19,9,4,4,true);
            col(x,-19,12,16,SPRUCE_FENCE);
            f(x+1,14,-19,x+3,16,-19,RED_WOOL);p(x+2,15,-19,YELLOW_WOOL);
        }
    }
}
