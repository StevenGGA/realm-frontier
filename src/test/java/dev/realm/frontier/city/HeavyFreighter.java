package dev.realm.frontier.city;

import net.minecraft.core.BlockPos;
import java.util.LinkedHashMap;
import java.util.Map;

/** 瀚岳. Steam-drive hull. Z increases aft, bottom Y=0. */
public final class HeavyFreighter {
    private static final int[] SIDES = {-1, 1};
    private static final String STEEL="polished_andesite", DARK="polished_deepslate", INK="black_concrete",
        WHITE="white_concrete", GLASS="light_blue_stained_glass",
        GOLD="yellow_terracotta", TEAL="dark_prismarine", RED="red_terracotta", LIGHT="sea_lantern";
    private final Map<BlockPos,String> blocks=new LinkedHashMap<>();

    public static Map<BlockPos,String> plan() {
        HeavyFreighter f=new HeavyFreighter();
        f.hull();
        f.forecastle();
        f.cargo();
        f.crane(-8,-33,-1);
        f.crane(8,18,1);
        f.house();
        f.machinery();
        f.lighten();
        f.trim();
        return f.blocks;
    }

    private void lighten(){
        // Stone and concrete sank in the 20-block tank. The ship is built from light blocks in-world,
        // with no density overrides. Keep the coloured plating, structural outline and all working sites.
        blocks.replaceAll((pos,id)->switch(id){
            case "minecraft:polished_andesite" -> "minecraft:light_gray_wool";
            case "minecraft:polished_deepslate" -> "minecraft:gray_wool";
            case "minecraft:oxidized_copper","minecraft:dark_prismarine" -> "minecraft:cyan_wool";
            case "minecraft:white_terracotta","minecraft:white_concrete" -> "minecraft:white_wool";
            case "minecraft:light_gray_concrete" -> "minecraft:light_gray_wool";
            case "minecraft:orange_concrete" -> "minecraft:orange_wool";
            case "minecraft:gray_terracotta","minecraft:gray_concrete" -> "minecraft:gray_wool";
            case "minecraft:black_concrete" -> "minecraft:black_wool";
            case "minecraft:red_terracotta","minecraft:red_concrete" -> "minecraft:red_wool";
            case "minecraft:blue_terracotta" -> "minecraft:blue_wool";
            case "minecraft:cyan_terracotta" -> "minecraft:cyan_wool";
            case "minecraft:yellow_terracotta" -> "minecraft:yellow_wool";
            default -> id;
        });
        // Closed, low double bottom. Leave ladders and cargo aisles above the solid hold floor alone.
        for(int y=1;y<=2;y++)for(int x=-10;x<=10;x++)for(int z=-57;z<=57;z++)
            blocks.putIfAbsent(new BlockPos(x,y,z),"minecraft:gray_wool");
    }

    private void trim(){
        // Prior trial: stern 3.92 blocks deeper than midships. Extend the double bottom aft
        // under the engine beds. Stay one block inside the curved shell, below all service decks.
        for(int z=59;z<=85;z++)for(int y=3;y<=7;y++){
            int r=Math.min(12,radius(y,z)-2);
            for(int x=-r;x<=r;x++)blocks.putIfAbsent(new BlockPos(x,y,z),"minecraft:gray_wool");
        }
        // Paired low stone trim strips just forward of the first hatch. No global density changes.
        for(int z=-57;z<=-42;z++)for(int s:SIDES)for(int x=2;x<=5;x++)p(s*x,1,z,"stone");
    }

    // Later passes replace plating with windows, equipment or access openings.
    private void p(int x,int y,int z,String material) {
        BlockPos pos=new BlockPos(x,y,z);
        if(material==null) blocks.remove(pos);
        else blocks.put(pos,material.startsWith("simulated:")?material:"minecraft:"+material);
    }
    private void box(int x0,int x1,int y0,int y1,int z0,int z1,String m) {
        for(int z=z0;z<=z1;z++) for(int y=y0;y<=y1;y++) for(int x=x0;x<=x1;x++) p(x,y,z,m);
    }
    private void post(int x,int lo,int hi,int z,String m) { box(x,x,lo,hi,z,z,m); }
    private void ladder(int x,int lo,int hi,int z) {
        post(x,lo,hi,z+1,STEEL);
        post(x,lo,hi,z,"ladder[facing=north]");
    }

    // Transverse offsets per frame: z, keel, bulb, waterline, topside, deck.
    private static final int[][] FRAMES={
        {-100,-1,-1,-1,-1, 0}, {-97,-1, 1,-1, 0, 3}, {-94,-1, 2, 0, 3, 5},
        {-90, 0, 2, 2, 5, 8}, {-85, 1, 3, 5, 8,11}, {-78, 3, 7, 9,12,14},
        {-69, 7,11,14,16,17}, {-58,11,15,17,18,19}, {-43,14,17,19,19,19},
        { 51,14,17,19,19,19}, { 66,11,15,18,19,19}, { 77, 6,10,15,17,18},
        { 86, 2, 5,11,15,17}, { 91, 1, 2, 8,14,16}, { 95,-1, 1, 5,13,15},
        { 98,-1,-1, 2, 7,11}, { 99,-1,-1,-1,-1, 7}, {100,-1,-1,-1,-1, 3}
    };
    private static int radius(int y,int z) {
        if(z< -100||z>100||y<0||y>15)return -1;
        int i=1;
        while(FRAMES[i][0]<z)i++;
        int[] a=FRAMES[i-1], b=FRAMES[i];
        int j=1+y/4;
        double t=(z-a[0])/(double)(b[0]-a[0]), h=(y%4)/(j==4?3.0:4.0);
        double left=a[j]+h*(a[j+1]-a[j]), right=b[j]+h*(b[j+1]-b[j]);
        return (int)Math.round(left+t*(right-left));
    }

    private void hull() {
        for(int z=-100;z<=100;z++)for(int y=0;y<=15;y++){
            int r=radius(y,z);
            if(r<0)continue;
            // Overlap the next frame by a block to join even steep chines by faces.
            int inner=Math.min(r,Math.min(Math.min(radius(y-1,z),radius(y+1,z)),
                Math.min(radius(y,z-1),radius(y,z+1))));
            String m=y==0?DARK:y<6?RED:y==6?"red_concrete":y<=8?INK:
                y==14?WHITE:y==15?STEEL:"gray_concrete";
            for(int x=-r;x<=r;x++)if(Math.abs(x)>=inner)p(x,y,z,m);
        }
        for(int side:SIDES){
            for(int z=-72;z<=96;z++){
                int x=side*radius(15,z);
                if(z==-5||z==-4||z==64||z==65)continue;
                p(x,16,z,z%14==0?LIGHT:"polished_andesite_slab");
                if(z%14==0)for(int y=10;y<=12;y++)p(side*radius(y,z),y,z,DARK);
            }
            // Sea-green sweep and brass diamond on each broadside.
            for(int z=-42;z<=43;z++){
                int h=10+(int)Math.round(1.5+1.5*Math.cos((z+8)*Math.PI/42));
                p(19*side,h,z,TEAL);
                int d=Math.abs(z+8);
                if(d<=3)for(int y=9;y<=14;y++)
                    if(Math.abs(2*y-23)+2*d<=6)p(19*side,y,z,d==0?WHITE:GOLD);
            }
            for(int z=57;z<=83;z+=4)p(side*radius(12,z),12,z,GLASS);
        }
        // Uninterrupted lower hold, with frame knees and side ladders.
        box(-12,12,3,3,-63,58,STEEL);
        for(int z=-50;z<=52;z+=17){
            for(int side:SIDES){
                int x=side*12;
                post(x,4,14,z,DARK);
                post(x-side,12,14,z,DARK);
                p(x-side,11,z,LIGHT);
                p(x-side,4,z,"barrel[facing=up]");
            }
            box(-10,10,14,14,z,z,STEEL);
        }
        for(int s:SIDES){
            // A lit line and lashing points on the two long, clear side walks.
            for(int z=-59;z<=50;z++){
                p(16*s,15,z,z%12==0?LIGHT:GOLD);
                if(z%17==0)p(17*s,16,z,"polished_blackstone_slab");
            }
        }
        for(int x:new int[]{-10,10}){
            ladder(x,4,15,52);
            box(x-1,x+1,16,16,53,53,GOLD);
        }
    }

    private void forecastle() {
        for(int z=-100;z<=-73;z++){
            int w=radius(15,z), h=z<=-90?18:z<=-82?17:16;
            box(-w,w,16,h,z,z,TEAL);
            for(int s:SIDES)p(w*s,h+1,z,WHITE);
        }
        for(int s:SIDES){
            for(int z=-87;z<=-79;z++)p(4*s,z<=-82?18:17,z,"chain[axis=z]");
            post(4*s,17,19,-78,DARK);
            p(4*s,20,-78,GOLD);
            for(int y=10;y<=14;y++)p(radius(y,-84)*s,y,-84,INK);
            for(int z=-86;z<=-82;z++)p(radius(11,z)*s,11,z,INK);
            post(10*s,17,18,-74,INK);
            p(10*s,19,-74,LIGHT);
        }
        post(0,18,29,-87,WHITE);
        box(-3,3,25,25,-87,-87,GOLD);
        p(0,30,-87,LIGHT);
        box(-2,2,16,16,-72,-69,STEEL);
    }

    private void cargo() {
        String[] paint={"cyan_terracotta","blue_terracotta","oxidized_copper","white_terracotta",
            "gray_terracotta","red_terracotta","light_gray_concrete","cyan_terracotta"};
        int[] tiers={1,2,2,3,2,2,1};
        int cells=0,transverse=0;
        for(int b=0;b<7;b++){
            int z=-58+17*b;
            box(-15,15,16,16,z-7,z+6,DARK);
            // Each hatch has two corresponding lower-hold racks. Keep a 13-block clear centre aisle.
            for(int side:SIDES){
                int rack=7*side;
                String face=side<0?"east":"west";
                for(int dz=-4;dz<=4;dz++){
                    for(int y=4;y<=5;y++)p(rack,y,z+dz,"barrel[facing="+face+"]");
                    p(rack,6,z+dz,dz==0?LIGHT:paint[b]);
                }
                p(5*side,3,z,LIGHT);
            }
            for(int row=0;row<6;row++){
                // Every 4-wide container has a mirror about x=0. The previous extra
                // starboard offset and unpaired top tier caused a persistent list.
                int x=row*5-14;
                int pair=Math.min(row,5-row);
                boolean extra=((b==0||b==5)&&pair==1)||((b==1||b==6)&&pair==0);
                int height=tiers[b]+(extra?1:0);
                for(int n=0;n<height;n++){
                    int y=17+4*n;
                    String color=paint[(b*5+row*3+n*2)%paint.length];
                    for(int dz=0;dz<12;dz++)for(int dx=0;dx<4;dx++)for(int dy=0;dy<4;dy++){
                        boolean edge=dx==0||dx==3, end=dz==0||dz==11;
                        if(!edge&&!end&&dy>0&&dy<3)continue;
                        String mat=edge&&end?DARK:end&&dy==1?STEEL:color;
                        p(x+dx,y+dy,z-6+dz,mat);
                        cells++;
                        transverse+=x+dx;
                    }
                }
            }
        }
        if(cells!=86*152||transverse!=0)throw new AssertionError("container balance "+cells+" / "+transverse);
    }

    private void crane(int x,int z,int dir) {
        box(x-1,x+1,16,19,z-1,z+1,DARK);
        box(x-1,x+1,20,30,z-1,z+1,GOLD);
        box(x-2,x+2,31,31,z-2,z+2,STEEL);
        box(x-1,x+1,32,34,z-1,z+1,GOLD);
        // Face both crane cabs outboard so the glass and canopy loads balance.
        int left=x+(x<0?-3:2);
        box(left,left+1,32,33,z-1,z+1,GLASS);
        box(left,left+1,34,34,z-1,z+1,WHITE);
        for(int i=-5;i<=18;i++){
            int h=34+Math.max(0,i)/4, a=z+i*dir;
            box(x-1,x+1,h,h,a,a,i< -1?DARK:GOLD);
            if(i< -1)box(x-1,x+1,h-1,h-1,a,a,DARK);
            if(i>=0){
                p(x,h+1,a,i==18?LIGHT:INK);
                if(i%4==3)box(x-1,x+1,h+1,h+1,a,a,GOLD);
            }
        }
        post(x,29,37,z+18*dir,"chain[axis=y]");
        p(x,28,z+18*dir,INK);
        p(x+1,28,z+18*dir,GOLD);
    }

    private void house() {
        // Recessed corners, promenade decks, exterior doors and a continuous ladder trunk.
        for(int level=0;level<5;level++){
            int y=16+4*level, w=12-level, front=54+level, back=level<3?70:68;
            if(level==4){w=14;front=55;back=65;}
            for(int z=front;z<=back;z++){
                int span=w-Math.max(0,2-Math.min(z-front,back-z));
                for(int x=-span;x<=span;x++){
                    boolean end=z==front||z==back;
                    boolean wall=end||Math.abs(x)==span;
                    if(wall)for(int dy=0;dy<3;dy++){
                        boolean window=(dy==1||level==4&&dy==2)&&
                            (end?Math.abs(x)%4!=3:(z-front)%4!=0);
                        p(x,y+dy,z,window?GLASS:dy==0&&level==4?TEAL:WHITE);
                    }
                }
                box(-span-1,span+1,y+3,y+3,z,z,level==4?TEAL:WHITE);
            }
            // Floor of a projecting bridge is supported by frames on both sides.
            if(level==3){
                box(-16,16,31,31,55,66,WHITE);
                for(int s:SIDES){
                    for(int k=0;k<4;k++)for(int z:new int[]{59,64})
                        box(s*10+k*s-1,s*10+k*s+1,27+k,27+k,z,z,STEEL);
                    post(16*s,32,32,59,s<0?"red_concrete":"lime_concrete");
                    p(16*s,33,59,LIGHT);
                }
            }
            box(-1,1,y,y+1,front,front,level==4?GLASS:null);
            if(level==0)for(int s:SIDES)box(w*s,w*s,y,y+1,65,66,null);
            for(int x:new int[]{-4,4})p(x,y+3,62,LIGHT);
        }
        // Aft galley, stores and mess. Beds have both vanilla halves and solid floors.
        for(int s:SIDES){
            for(int z=58;z<=68;z+=2){
                p(s*10,16,z,"barrel[facing=up]");
                String dir=s<0?"west":"east";
                p(s*8,20,z,"cyan_bed[facing="+dir+",part=foot]");
                p(s*9,20,z,"cyan_bed[facing="+dir+",part=head]");
                p(s*7,24,z,"bookshelf");
            }
            for(int z=59;z<=66;z++){
                p(5*s,16,z,"spruce_planks");
                if(z%2==0)p(6*s,16,z,"spruce_stairs[facing="+(s<0?"east":"west")+"]");
            }
            p(7*s,16,69,"smoker[facing=north]");
            p(6*s,16,69,"crafting_table");
            p(5*s,16,69,"cauldron");
            p(6*s,28,64,"cartography_table");
            p(7*s,28,64,"composter");
        }
        ladder(0,16,35,63);
        // Empty X=1 between chart table and lectern is reserved for the bridge controller.
        p(0,32,57,"lectern[facing=south]");
        p(2,32,57,"simulated:navigation_table[facing=up]");
        p(0,16,51,"simulated:physics_assembler[face=floor,facing=north]");
        p(-2,32,57,"crafting_table");
        for(int s:SIDES){
            box(s*7-2,s*7+2,32,32,57,57,DARK);
            p(s*7,33,57,"lightning_rod[facing=up]");
            post(s*10,36,37,61,STEEL);
            box(s*10-1,s*10+1,38,39,60,62,WHITE);
            p(s*10,40,61,WHITE);
        }
        post(0,36,46,60,WHITE);
        box(-6,6,40,40,60,60,TEAL);
        box(-3,3,43,43,60,60,WHITE);
        p(0,47,60,LIGHT);
        box(1,4,44,45,60,60,RED);
        box(2,4,44,44,60,60,GOLD);

        // Twin davits over each lifeboat, contrasting orange against the white house.
        for(int s:SIDES){
            int x=15*s;
            for(int z:new int[]{60,67}){
                post(13*s,16,24,z,DARK);
                box(x-2,x+2,24,24,z,z,WHITE);
                post(x,21,23,z,"chain[axis=y]");
            }
            for(int z=58;z<=69;z++){
                int w=Math.min(2,Math.min(z-58,69-z));
                box(x-w,x+w,19,19,z,z,"orange_concrete");
                if(w==2)box(x-1,x+1,20,20,z,z,z==62||z==65?GLASS:WHITE);
                else p(x,20,z,"orange_concrete");
            }
        }
        // Funnel with a white waist and three dark exhaust stacks, above the engine flat.
        for(int z=74;z<=82;z++){
            int w=Math.min(5,3+Math.min(z-74,82-z));
            for(int y=16;y<=33;y++)for(int x=-w;x<=w;x++){
                if(Math.abs(x)==w||z==74||z==82||y==33)
                    p(x,y,z,y<23?TEAL:y<27||y==30?RED:y<30?WHITE:INK);
            }
        }
        for(int x:new int[]{-3,0,3}){
            box(x-1,x+1,34,34,77,79,DARK);
            box(x,x,35,35,77,79,INK);
        }
    }

    private void machinery() {
        // The former decorative engine batteries become two working forward repair bays.
        // The unchanged storage racks have their own clear aisle on the inside (X = +/-6).
        for(int s:SIDES){
            for(int z=-46;z<=-38;z+=2){
                p(s*10,4,z,"blast_furnace[facing="+(s<0?"east":"west")+"]");
                p(s*10,4,z+1,"barrel[facing=up]");
                p(s*10,5,z,z==-42?LIGHT:TEAL);
            }
            // Both bays are recessed one step below the weather deck. The forward crosswalk
            // and two independent inside aisles lead from either gangway to either gearbox.
            int c=s*10;
            box(c-4,c+4,14,14,72,93,STEEL);
            box(c-4,c+4,15,22,73,92,null);
            for(int z=73;z<=92;z++){
                for(int y=15;y<=22;y++){
                    if(z==90&&y==19)continue; // lateral drive line to the outboard propeller
                    boolean window=y>=17&&y<=20&&z%4!=0&&z<89;
                    p(s*15,y,z,window?GLASS:y==15||y==21?TEAL:y==16?GOLD:WHITE);
                }
                for(int x=5;x<=15;x++){
                    boolean skylight=x>=8&&x<=12&&z%4!=0&&z>73&&z<92;
                    p(s*x,23,z,skylight?GLASS:x==15||z==92?TEAL:WHITE);
                }
                // The centreline exhaust trunk is flanked by inspection windows, not solid bulkheads.
                if(z>=83&&z<92)for(int y=18;y<=22;y++)
                    p(s*5,y,z,y==18||y==22?DARK:z%4==0?WHITE:GLASS);
            }
            for(int z:new int[]{72,93}){
                post(s*15,15,22,z,TEAL);
                for(int x=6;x<=14;x++){
                    int sill=z==72?19:22;
                    for(int y=sill;y<=22;y++)p(s*x,y,z,y==sill?TEAL:GLASS);
                }
            }
            ladder(4*s,16,23,85);
            p(4*s,23,86,LIGHT);
            // Raised foundations for the independent shaft beds. The fitter places the Y=17 deck.
            box(c-2,c+2,15,16,93,99,DARK);
            for(int z=93;z<=99;z++)for(int dx:new int[]{-3,3}){
                p(c+dx,15,z,STEEL);
                p(c+dx,16,z,z==93||z==99?LIGHT:GOLD);
            }
        }
        // Central skeg remains below the propeller plane.
        box(-1,1,2,8,91,96,DARK);
        box(0,0,1,7,95,99,RED);
    }
}
