package dev.realm.frontier.city;

import dev.realm.frontier.fleet.YardPlans;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;

import static net.minecraft.world.level.block.Blocks.*;

/** The exhibition map uses the production drawings without registering ships, orders or sublevels. */
final class CrownHarbor {
    private static final int YARD_Z=-19;
    private static final Block BRONZE=WAXED_EXPOSED_CUT_COPPER;
    private static final Block COPING=POLISHED_DEEPSLATE;

    static void build(CrownMap m){
        quay(m);
        // A full third-stage parallel slip. Keep the inner walk above the canal entrance.
        m.box(104,-2,YARD_Z-8,108,0,YARD_Z+8,STONE_BRICKS);
        Wharf.design(Architecture.Region.HARBOR,3).blocks().forEach((b,s)->{
            BlockPos v=b.rotate(Rotation.CLOCKWISE_90);
            m.set(100+v.getX(),v.getY(),YARD_Z+v.getZ(),s.rotate(Rotation.CLOCKWISE_90));
        });
        PierPlan.blocks(3,1,1).forEach((b,s)->{
            int x=100+b.getX(),z=YARD_Z+b.getZ();
            if(x<=110&&z>=-8&&z<=3)return;
            m.set(x,b.getY(),z,s);
        });
        bridge(m,95,100,0);
        bridge(m,108,111,1);
        m.box(164,1,-113,166,1,-110,SPRUCE_PLANKS);
        light(m,165,-117);
        for(int z:new int[]{-85,-46,24,69,108})shed(m,z);
        crane(m,-73,14,RED_WOOL);
        crane(m,35,12,CYAN_WOOL);
        crane(m,82,15,YELLOW_WOOL);

        // Three lower red courses of the big ship and one on the coaster meet the sea.
        ship(m,"han_yue",137,-5,YARD_Z);
        ship(m,"lu_jiang_silk",190,-3,3);
        for(int z:new int[]{-36,38}){
            m.box(167,1,z-1,171,1,z+1,SPRUCE_PLANKS);
            for(int edge:new int[]{z-1,z+1}){
                m.box(171,-4,edge,171,2,edge,STRIPPED_SPRUCE_LOG);
                m.set(171,3,edge,POLISHED_BLACKSTONE_SLAB);
            }
        }
    }

    private static void ship(CrownMap m,String name,int x,int y,int z){
        var ship=YardPlans.get(name);
        if(ship==null)throw new IllegalStateException("Missing ship drawing "+name);
        Map<BlockState,BlockState> palette=new IdentityHashMap<>();
        var cells=YardPlans.blocks(ship);
        cells.forEach((b,s)->{
            int u=x+b.getX(),v=z+b.getZ();
            if(u<104||u>208||v< -125||v>124)throw new IllegalStateException("Ship outside port "+name);
            m.set(u,y+b.getY(),v,palette.computeIfAbsent(s,CrownHarbor::display));
        });
        System.out.println("REALM_CROWN HARBOR "+name+" cells="+cells.size()+" keel="+m.at(x,y,z));
    }

    // Preserve each drawn position. No glue entities, BE data, rotors, live heat, liquid or redstone.
    private static BlockState display(BlockState s){
        var id=BuiltInRegistries.BLOCK.getKey(s.getBlock());
        if(id.getNamespace().equals("minecraft")&&!s.hasBlockEntity()&&!s.is(WATER)
                &&!s.is(LEVER)&&!s.is(LIGHTNING_ROD)&&!s.is(COMPOSTER))return s;
        Block material=switch(id.getPath()){
            case "black_symmetric_sail" -> BLACK_WOOL;
            case "fluid_tank","water" -> CYAN_STAINED_GLASS;
            case "barrel","chest","composter","lectern" -> STRIPPED_SPRUCE_WOOD;
            case "cyan_bed" -> CYAN_WOOL;
            case "navigation_table","cargo_gate","steam_engine","propeller_bearing",
                 "arcane_heater","engine_telegraph","red_portable_engine" -> BRONZE;
            case "item_vault" -> CHISELED_DEEPSLATE;
            case "lightning_rod","lever" -> WAXED_CUT_COPPER_SLAB;
            default -> COPING;
        };
        return material.defaultBlockState();
    }

    private static void quay(CrownMap m){
        for(int z=-125;z<=124;z++){
            if(z>=-6&&z<=1)continue;
            m.box(92,0,z,102,0,z,STONE_BRICKS);
            m.box(103,-3,z,103,0,z,COPING);
            if(z>=YARD_Z-8&&z<=YARD_Z+8)continue;
            for(int x:new int[]{93,101})m.set(x,0,z,POLISHED_ANDESITE);
            if(Math.floorMod(z,10)==4){
                m.box(104,-4,z,104,1,z,STRIPPED_SPRUCE_LOG);
                m.set(104,2,z,POLISHED_BLACKSTONE_SLAB);
            }
            if(Math.floorMod(z,20)==11&&Math.abs(z)>12){
                m.box(93,1,z,93,3,z,DARK_OAK_FENCE);
                m.set(93,4,z,SEA_LANTERN);m.set(93,5,z,DARK_PRISMARINE_SLAB);
            }
        }
    }

    /** Open-sided tally sheds leave the continuous three-block quay lane free. */
    private static void shed(CrownMap m,int z){
        for(int d=-7;d<=7;d++){
            boolean post=(d+7)%7==0;
            m.box(92,1,z+d,92,4,z+d,post?STRIPPED_DARK_OAK_LOG:BRICKS);
            if(post)m.box(96,1,z+d,96,4,z+d,STRIPPED_DARK_OAK_LOG);
            else if(Math.abs(d)%7>=2&&Math.abs(d)%7<=5)
                m.box(92,2,z+d,92,3,z+d,LIGHT_BLUE_STAINED_GLASS);
            for(int x=92;x<=96;x++){
                int roof=7-Math.abs(x-94);
                if(post)m.box(x,4,z+d,x,roof-1,z+d,STRIPPED_DARK_OAK_WOOD);
                if(x==94)m.set(x,roof,z+d,DEEPSLATE_TILE_SLAB);
                else m.set(x,roof,z+d,DARK_PRISMARINE_STAIRS.defaultBlockState()
                    .setValue(StairBlock.FACING,x<94?Direction.EAST:Direction.WEST));
            }
            if(!post&&Math.abs(d)<6&&Math.abs(d)>1){
                m.box(93,1,z+d,94,Math.floorMod(z+d,3)==0?2:1,z+d,STRIPPED_SPRUCE_WOOD);
                if(d==3||d==-4)m.set(95,1,z+d,BARREL);
            }
        }
        for(int side:new int[]{-7,0,7}){
            m.set(96,4,z+side,BRONZE);
            m.set(96,3,z+side,SEA_LANTERN);
        }
        for(int sign:new int[]{-1,1}){
            int p=z+4*sign;
            m.box(100,1,p-2,102,1,p+2,STRIPPED_DARK_OAK_WOOD);
            m.box(100,2,p-1,101,3,p+1,sign<0?RED_TERRACOTTA:CYAN_TERRACOTTA);
            m.box(100,4,p-1,101,4,p+1,SPRUCE_SLAB);
        }
    }

    /** Inshore cargo derrick with a suspended bale. The production gantry remains at the yard. */
    private static void crane(CrownMap m,int z,int h,Block paint){
        for(int s:new int[]{-1,1}){
            for(int x:new int[]{100,103}){
                m.box(x,1,z+2*s,x,3,z+2*s,STONE_BRICKS);
                m.box(x,4,z+2*s,x,h-1,z+2*s,STRIPPED_DARK_OAK_LOG);
                m.set(x,h,z+2*s,BRONZE);
                m.box(x,h-1,z-1,x,h-1,z+1,COPING);
            }
            for(int j=0;j<h-5;j++)m.set(101+Math.floorMod(j,2),4+j,z+2*s,BRONZE);
            m.box(97,h,z+s,112,h,z+s,COPING);
            m.box(97,h+2,z+s,112,h+2,z+s,paint);
            for(int x=97;x<=112;x+=2)m.set(x,h+1,z+s,STRIPPED_DARK_OAK_LOG);
            m.box(97,h-2,z+s,99,h-1,z+s,DEEPSLATE_BRICKS);
        }
        m.box(100,h,z,103,h+5,z,STRIPPED_DARK_OAK_WOOD);
        m.box(111,h,z,112,h+2,z,BRONZE);
        m.box(111,h-5,z,111,h-1,z,CHAIN);
        m.box(110,h-7,z-1,112,h-6,z+1,STRIPPED_SPRUCE_WOOD);
        m.box(111,h-7,z-1,111,h-6,z+1,paint);
        for(int j=0;j<7;j++)m.set(104+j,h+5-j/2,z,IRON_BARS);
        m.set(102,h+6,z,SEA_LANTERN);
    }

    private static void bridge(CrownMap m,int lo,int hi,int base){
        m.box(lo,4,-6,hi,4,1,DARK_OAK_PLANKS);
        for(int x=lo;x<=hi;x++)for(int j=base;j<4;j++){
            m.set(x,j+1,-10+j,SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING,Direction.SOUTH));
            m.set(x,j+1,5-j,SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING,Direction.NORTH));
        }
        for(int x:new int[]{lo,hi}){
            m.box(x,5,-6,x,5,1,DARK_OAK_FENCE);
            for(int z:new int[]{-7,2}){
                m.box(x,-3,z,x,4,z,STRIPPED_DARK_OAK_LOG);
                m.set(x,5,z,BRONZE);m.set(x,6,z,LANTERN);
            }
        }
    }

    private static void light(CrownMap m,int x,int z){
        for(int y=-4;y<=28;y++){
            int radius=y<=1?6:y<8?4:y<18?3:y<=19?5:y<=24?3:28-y;
            for(int i=-radius;i<=radius;i++)for(int k=-radius;k<=radius;k++){
                int d=i*i+k*k;
                if(d>radius*radius+radius/2)continue;
                Block b;
                if(y<=1)b=y==1?COPING:STONE_BRICKS;
                else if(y>=25)b=y==28?BRONZE:DARK_PRISMARINE;
                else if(y>=20)b=d<4?SEA_LANTERN:d<7?GLASS:YELLOW_STAINED_GLASS;
                else if(y>=18)b=y==19?BRONZE:COPING;
                else if((i==0||k==0)&&d>=radius*radius-2&&(y%5==4||y%5==0))b=LIGHT_BLUE_STAINED_GLASS;
                else b=y<=3||y>=9&&y<=11||y>=16?BRICKS:SMOOTH_QUARTZ;
                m.set(x+i,y,z+k,b);
            }
        }
        for(int i=-5;i<=5;i++)for(int k=-5;k<=5;k++){
            int d=i*i+k*k;
            if(d>=19&&d<=27)m.set(x+i,20,z+k,DARK_OAK_FENCE);
        }
        m.box(x,29,z,x,31,z,DARK_OAK_FENCE);
        m.box(x+1,30,z,x+4,31,z,RED_WOOL);
        m.set(x+5,31,z,WHITE_WOOL);
    }

    private CrownHarbor(){}
}
