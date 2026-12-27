package dev.realm.frontier.city;

import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.core.Direction.*;
import dev.realm.frontier.city.Architecture.Region;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;

/** Additive shipyard. The south path meets the street and the north apron ends on dry land. */
final class Wharf {
    private final Region style;
    private final Map<BlockPos,BlockState> parts=new LinkedHashMap<>();
    private Wharf(Region style){this.style=style;}

    static Works.Design design(Region style){return design(style,1);}
    static String title(int stage){
        return switch(stage){
            case 1 -> "一级小船厂 · 河埠货亭";
            case 2 -> "二级蒸汽船厂";
            case 3 -> "三级远洋造船厂";
            default -> throw new IllegalArgumentException("Invalid yard stage "+stage);
        };
    }

    /** The template is cumulative, but a construction job only bills its new blocks. */
    static Works.Design design(Region style,int stage){
        if(stage<1||stage>3)throw new IllegalArgumentException("Invalid yard stage "+stage);
        Wharf w=new Wharf(style);
        w.apron();
        w.frame();
        switch(style){
            case MEADOW,PINE -> w.gable();
            case HILL,RIVER -> w.crossRidge();
            case DUNE -> w.terrace();
            case HARBOR -> w.sail();
        }
        Set<BlockPos> previous=Set.of();
        if(stage>=2){
            previous=Set.copyOf(w.parts.keySet());
            w.smithy();
        }
        if(stage==3){
            previous=Set.copyOf(w.parts.keySet());
            w.loft();
            w.gantry();
        }
        w.checkAccess();
        Map<BlockPos,BlockState> ordered=new LinkedHashMap<>();
        w.parts.entrySet().stream().sorted(Comparator.comparingInt(e->e.getKey().getY()))
            .forEach(e->ordered.put(e.getKey(),e.getValue()));
        var additions=new LinkedHashMap<>(ordered);
        additions.keySet().removeAll(previous);
        return new Works.Design(Collections.unmodifiableMap(ordered),tally(style,additions),null);
    }

    private void put(int x,int y,int z,BlockState s){
        BlockPos pos=new BlockPos(x,y,z);
        if(Math.abs(x)>8||Math.abs(z)>8||y<0||y>14||parts.putIfAbsent(pos,s)!=null)
            throw new IllegalStateException("Invalid or duplicate wharf block "+pos);
    }
    private void put(int x,int y,int z,Block b){put(x,y,z,b.defaultBlockState());}
    private void beam(int x,int y,int z,Direction.Axis axis){
        put(x,y,z,style.wood.defaultBlockState().setValue(RotatedPillarBlock.AXIS,axis));
    }
    private void tile(int x,int y,int z,Direction facing,Half half){
        put(x,y,z,style.slope.defaultBlockState().setValue(StairBlock.FACING,facing).setValue(StairBlock.HALF,half));
    }

    private void apron(){
        // A full-height path leaves a half-step to either accepted height of the road slabs.
        for(int z=-8;z<=8;z++){
            int half=z<=-4?5:z<=4?3:1;
            for(int x=-half;x<=half;x++)put(x,0,z,OAK_PLANKS);
        }
        for(int s:new int[]{-1,1})
            put(2*s,1,-7,BARREL.defaultBlockState().setValue(BarrelBlock.FACING,UP));
        put(-2,1,1,CRAFTING_TABLE);
        beacon(-4,-7);
        beacon(3,4);

        // A fixed hoist with a counterweight, a hanging bale and a forked pennant.
        for(int y=1;y<=9;y++)put(4,y,-5,style.wood);
        for(int z=-8;z<=-4;z++)if(z!=-5)beam(4,7,z,Direction.Axis.Z);
        put(4,6,-4,OAK_PLANKS);
        beam(4,6,-6,Direction.Axis.Z);
        put(4,6,-8,CHAIN);put(4,5,-8,CHAIN);put(4,4,-8,style.cloth);
        put(5,9,-5,style.cloth);put(5,8,-5,style.cloth);put(6,9,-5,style.cloth);
    }
    private void beacon(int x,int z){
        put(x,1,z,style.wood);put(x,2,z,style.cloth);put(x,3,z,TORCH);
    }
    private void frame(){
        for(int side:new int[]{-1,1}){
            for(int x:new int[]{-3,3})
                for(int y=1;y<=3;y++)put(x,y,side*2,style.wood);
            for(int x=-3;x<=3;x++)beam(x,4,side*2,Direction.Axis.X);
            for(int z=-1;z<=1;z++)beam(3*side,4,z,Direction.Axis.Z);
        }
    }

    /** Gables face the river. Pine country lifts both shoulders to steepen the roof. */
    private void gable(){
        boolean snow=style==Region.PINE;
        int ridge=snow?9:8;
        for(int z=-3;z<=3;z++){
            for(int x=-4;x<=4;x++){
                int d=Math.abs(x),y=8-d+(snow&&d<=1?1:0);
                if(d==0){
                    beam(x,ridge-1,z,Direction.Axis.Z);
                    put(x,ridge,z,OAK_SLAB);
                }else{
                    tile(x,y,z,x<0?EAST:WEST,Half.BOTTOM);
                    if(snow&&d==1)put(x,y-1,z,style.wall);
                }
                if(Math.abs(z)==2&&d<=2){
                    int bottom=d==0?ridge-1:y-(snow&&d==1?1:0);
                    for(int h=5;h<bottom;h++)put(x,h,z,d==0?style.wood:style.wall);
                }
            }
        }
    }

    /** Raised corner tiles in the river district, paired brick arches in the hills. */
    private void crossRidge(){
        boolean river=style==Region.RIVER;
        for(int x=-4;x<=4;x++){
            beam(x,6,0,Direction.Axis.X);
            put(x,7,0,OAK_SLAB);
            if(Math.abs(x)==3)for(int z=-1;z<=1;z++)put(x,5,z,style.wall);
            for(int side:new int[]{-1,1}){
                for(int d=1;d<=3;d++)
                    tile(x,7-d,d*side,side<0?SOUTH:NORTH,Half.BOTTOM);
                if(river&&Math.abs(x)==4)put(x,5,3*side,OAK_SLAB);
                if(!river&&Math.abs(x)==2)tile(x,3,2*side,x<0?WEST:EAST,Half.TOP);
                if(!river&&Math.abs(x)==3)put(x,1,3*side,style.wall);
            }
        }
    }

    private void terrace(){
        for(int x=-3;x<=3;x++)for(int z=-2;z<=2;z++){
            put(x,5,z,style.wall);
            if(Math.abs(x)==3&&z%2==0||Math.abs(z)==2&&Math.abs(x)==1)put(x,6,z,style.cap);
        }
        for(int side:new int[]{-1,1}){
            for(int x=-2;x<=2;x++)put(x,4,side*3,x%2==0?style.cloth:OAK_SLAB);
            for(int z:new int[]{-1,1})put(side,6,z,style.wood);
        }
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)put(x,7,z,x==0?OAK_SLAB:style.cloth);
    }

    /** A blue and white sail instead of requiring a prismarine supply for the first landing. */
    private void sail(){
        for(int z=-3;z<=3;z++){
            beam(0,5,z,Direction.Axis.Z);
            for(int x=-4;x<=4;x++){
                int d=Math.abs(x);
                if(d==2)put(x,5,z,OAK_PLANKS);
                put(x,d>2?5:6,z,z%2==0?WHITE_WOOL:style.cloth);
            }
        }
    }

    private void wing(int s){
        for(int z=-3;z<=6;z++){
            for(int d=z>=5?2:4;d<=8;d++)put(s*d,0,z,OAK_PLANKS);
            for(int d:new int[]{5,8}){
                if(z==-2||z==2||z==5)for(int y=1;y<=3;y++)put(s*d,y,z,style.wood);
                beam(s*d,4,z,Direction.Axis.Z);
            }
            if(z==-2||z==2||z==5)for(int d=6;d<=7;d++)beam(s*d,4,z,Direction.Axis.X);
        }
        for(int z:new int[]{-3,6}){
            put(5*s,1,z,style.wood);
            put(5*s,2,z,TORCH);
        }
    }

    /** Western repair shed. Enter from the street or the central passage at Z=0. */
    private void smithy(){
        wing(-1);
        put(-7,1,0,BLAST_FURNACE.defaultBlockState().setValue(BlastFurnaceBlock.FACING,EAST));
        put(-7,1,3,SMITHING_TABLE);
        for(int z=-3;z<=6;z++){
            for(int d=5;d<=8;d++){
                if(d==8&&z==0)continue;
                int x=-d;
                boolean inner=d==6||d==7;
                switch(style){
                    case HARBOR -> put(x,inner?6:5,z,z%2==0?WHITE_WOOL:style.cloth);
                    case DUNE -> {
                        put(x,5,z,inner?style.cloth:style.wall);
                        if(!inner&&z%2==0)put(x,6,z,style.cap);
                    }
                    default -> {
                        int y=inner?6:5;
                        if(inner&&style==Region.PINE)put(x,y++,z,style.wood);
                        tile(x,y,z,d<=6?WEST:EAST,Half.BOTTOM);
                        if(style==Region.RIVER&&!inner&&(z==-3||z==6))put(x,6,z,OAK_SLAB);
                    }
                }
            }
            // Tie the rising roof to the plates without closing the glazing slots.
            if(z==-2||z==2||z==5)for(int d=6;d<=7;d++)if(style!=Region.DUNE)put(-d,5,z,style.wood);
        }
        for(int y=1;y<=8;y++)if(y!=4)put(-8,y,0,STONE_BRICKS);
        put(-8,9,0,OAK_SLAB);
        for(int y=1;y<=9;y++)put(-5,y,-5,style.wood);
        for(int x=-7;x<=-3;x++)if(x!=-5)beam(x,8,-5,Direction.Axis.X);
        for(int z=-4;z<=-2;z++)put(-5,9,z,style.cloth);
        put(-5,8,-4,style.cloth);
    }

    /** Eastern sail loft. A staggered cloth canopy leaves the two inland benches accessible. */
    private void loft(){
        wing(1);
        put(7,1,0,LOOM);
        put(7,1,3,CARTOGRAPHY_TABLE);
        for(int z=-3;z<=6;z++){
            for(int x=5;x<=8;x++){
                boolean raised=x==6||x==7;
                int y=raised?6:5;
                if(raised&&(z==-2||z==2||z==5))put(x,5,z,style.wood);
                put(x,y,z,(z+3)%3==0?WHITE_WOOL:style.cloth);
            }
        }
    }

    /** Double-chord tidal gantry spanning the original hoist, with a clear hook and two end trucks. */
    private void gantry(){
        for(int s:new int[]{-1,1}){
            for(int z=-8;z<=-4;z++)for(int d=6;d<=8;d++)put(d*s,0,z,OAK_PLANKS);
            for(int z:new int[]{-7,-4}){
                for(int y=1;y<=9;y++)put(7*s,y,z,y<=2?STONE_BRICKS:style.wood);
                for(int y=1;y<=2;y++)put(8*s,y,z,STONE_BRICKS);
                beam(6*s,9,z,Direction.Axis.X);
            }
            for(int z=-6;z<=-5;z++){
                beam(7*s,10,z,Direction.Axis.Z);
                beam(7*s,13,z,Direction.Axis.Z);
            }
            for(int z=-7;z<=-4;z++)put(7*s,14,z,z%2==0?WHITE_WOOL:style.cloth);
        }
        for(int z:new int[]{-7,-4})for(int x=-8;x<=8;x++){
            beam(x,10,z,Direction.Axis.X);
            beam(x,13,z,Direction.Axis.X);
            int phase=Math.floorMod(x,4);
            if(phase==0){
                put(x,11,z,style.wood);
                put(x,12,z,style.wood);
            }else put(x,phase==2?12:11,z,phase==2?style.cloth:OAK_PLANKS);
        }
        for(int z=-6;z<=-5;z++){
            beam(0,10,z,Direction.Axis.Z);
            put(0,11,z,style.cloth);
            for(int y=7;y<=9;y++)put(0,y,z,CHAIN);
            put(0,6,z,STONE_BRICKS);
        }
    }

    private void checkAccess(){
        for(int z=-8;z<=8;z++){
            int width=z==-8?3:1;
            for(int x=-width;x<=width;x++){
                BlockPos pos=new BlockPos(x,0,z);
                if(!parts.get(pos).is(OAK_PLANKS)||parts.containsKey(pos.above())
                    ||parts.containsKey(pos.above(2))||parts.containsKey(pos.above(3)))
                    throw new IllegalStateException("Blocked wharf passage "+pos);
            }
        }
        for(int x:new int[]{-2,2}){
            BlockPos pos=new BlockPos(x,1,-7);
            if(!parts.get(pos).is(BARREL)||parts.get(pos).getValue(BarrelBlock.FACING)!=UP
                ||parts.containsKey(pos.above())||!parts.get(pos.below()).is(OAK_PLANKS))
                throw new IllegalStateException("Invalid wharf bin "+pos);
        }
    }

    // Charge each placed part once. Logs and planks follow the town's timber substitution rule.
    private static Map<Item,Integer> tally(Region style,Map<BlockPos,BlockState> parts){
        Map<Item,Integer> bill=new LinkedHashMap<>();
        for(var block:parts.values()){
            // Never mix a species-specific charge with the generic plank charge: one stack
            // would otherwise be counted for both when checking the town's shortages.
            Item item=block.is(style.wood)?Items.OAK_LOG:
                block.is(BIRCH_PLANKS)||block.is(SPRUCE_PLANKS)?Items.OAK_PLANKS:block.getBlock().asItem();
            if(item==Items.AIR)throw new IllegalStateException("Unbillable wharf block "+block);
            bill.merge(item,1,Integer::sum);
        }
        return Collections.unmodifiableMap(bill);
    }
    /** Used by the smoke catalogue for every rotated, translated copy. */
    static void check(Region style,Works.Design design){
        Map<Item,Integer> cost=design.cost();
        if(design.refund()!=null||cost.size()>10||!cost.equals(tally(style,design.blocks()))
            ||cost.getOrDefault(Items.BARREL,0)!=2||cost.getOrDefault(Items.CRAFTING_TABLE,0)!=1
            ||cost.getOrDefault(Items.TORCH,0)!=2||cost.getOrDefault(Items.CHAIN,0)!=2)
            throw new AssertionError("Wrong wharf bill "+style);
    }
    static void check(Region style,Works.Design design,Works.Design previous){
        if(previous==null){check(style,design);return;}
        var additions=new LinkedHashMap<>(design.blocks());
        previous.blocks().forEach((b,state)->{
            if(additions.remove(b)!=state)throw new AssertionError("Replaced shipyard part "+b);
        });
        var cost=design.cost();
        if(additions.isEmpty()||design.refund()!=null||cost.size()>10||!cost.equals(tally(style,additions))
            ||cost.getOrDefault(Items.TORCH,0)!=2||cost.containsKey(Items.BARREL)
            ||cost.containsKey(Items.CRAFTING_TABLE)||cost.values().stream().mapToInt(Integer::intValue).sum()!=additions.size())
            throw new AssertionError("Wrong incremental shipyard bill "+style+" "+cost);
    }
    static String bill(){return "2 木桶、1 工作台、2 火把、2 铁链，另备木料、羊毛和当地屋面材料";}
    static String bill(int stage){
        return switch(stage){
            case 1 -> bill();
            case 2 -> "高炉、锻造台、2 火把，另备木料、羊毛、石砖和当地屋面材料";
            case 3 -> "织布机、制图台、2 火把、6 铁链，另备木料、羊毛和石砖";
            default -> throw new IllegalArgumentException("Invalid yard stage "+stage);
        };
    }
    private record Phase(Region style,int stage){}
    private static final Map<Phase,String> BILLS=new java.util.concurrent.ConcurrentHashMap<>();
    static String bill(Region style){return bill(style,1);}
    static String bill(Region style,int stage){
        return BILLS.computeIfAbsent(new Phase(style,stage),s->{
            StringJoiner line=new StringJoiner("、");
            design(s.style,s.stage).cost().forEach((item,count)->line.add(count+" "+name(item)));
            return line.toString();
        });
    }
    static String name(Item i){
        if(i==Items.OAK_LOG)return "原木";
        if(i==Items.OAK_PLANKS)return "木板";
        if(i==Items.OAK_SLAB)return "橡木台阶";
        if(i==Items.BARREL)return "木桶";
        if(i==Items.CRAFTING_TABLE)return "工作台";
        if(i==Items.BLAST_FURNACE)return "高炉";
        if(i==Items.SMITHING_TABLE)return "锻造台";
        if(i==Items.LOOM)return "织布机";
        if(i==Items.CARTOGRAPHY_TABLE)return "制图台";
        if(i==Items.CHAIN)return "铁链";
        if(i==Items.TORCH)return "火把";
        if(i==Items.WHITE_WOOL)return "白色羊毛";
        if(i==Items.BLUE_WOOL)return "蓝色羊毛";
        if(i==Items.GREEN_WOOL)return "绿色羊毛";
        if(i==Items.CYAN_WOOL)return "青色羊毛";
        if(i==Items.YELLOW_WOOL)return "黄色羊毛";
        if(i==Items.RED_WOOL)return "红色羊毛";
        if(i==Items.SPRUCE_STAIRS)return "云杉木楼梯";
        if(i==Items.DEEPSLATE_TILE_STAIRS)return "深板岩瓦楼梯";
        if(i==Items.WHITE_TERRACOTTA)return "白色陶瓦";
        if(i==Items.SMOOTH_SANDSTONE)return "平滑砂岩";
        if(i==Items.RED_SANDSTONE_SLAB)return "红砂岩台阶";
        if(i==Items.BRICK_STAIRS)return "红砖楼梯";
        if(i==Items.STONE_BRICKS)return "石砖";
        return i.getDescription().getString();
    }
}
