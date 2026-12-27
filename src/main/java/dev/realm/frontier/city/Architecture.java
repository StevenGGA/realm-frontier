package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

/** All local plans face south. Heights are relative to the first free block. */
final class Architecture {
    enum Region {
        MEADOW("河谷木骨","浅墙、深色椽架、双坡山花", OAK_LOG,BIRCH_PLANKS,SPRUCE_STAIRS,SPRUCE_PLANKS,SPRUCE_SLAB,RED_WOOL),
        PINE("寒岭松舍","陡坡雪檐、石烟囱、松木廊", SPRUCE_LOG,SPRUCE_PLANKS,DEEPSLATE_TILE_STAIRS,DEEPSLATE_TILES,DEEPSLATE_TILE_SLAB,GREEN_WOOL),
        RIVER("水乡瓦院","白壁、悬山翘角、朱柱廊", STRIPPED_ACACIA_LOG,WHITE_TERRACOTTA,DEEPSLATE_TILE_STAIRS,DEEPSLATE_TILES,DEEPSLATE_TILE_SLAB,RED_WOOL),
        DUNE("沙洲台院","退台、女墙、遮阳棚", STRIPPED_JUNGLE_LOG,SMOOTH_SANDSTONE,RED_SANDSTONE_STAIRS,RED_SANDSTONE,RED_SANDSTONE_SLAB,CYAN_WOOL),
        HARBOR("海湾商宅","横脊、蓝篷、明廊", STRIPPED_OAK_LOG,WHITE_TERRACOTTA,DARK_PRISMARINE_STAIRS,DARK_PRISMARINE,DARK_PRISMARINE_SLAB,BLUE_WOOL),
        HILL("丘陵砖舍","红陶屋面、拱券、石基", DARK_OAK_LOG,STONE_BRICKS,BRICK_STAIRS,BRICKS,BRICK_SLAB,YELLOW_WOOL);
        final String title,note;
        final Block wood,wall,slope,roof,cap,cloth;
        Region(String s,String n,Block a,Block b,Block c,Block d,Block e,Block f){
            title=s;note=n;wood=a;wall=b;slope=c;roof=d;cap=e;cloth=f;
        }
        static Region local(ServerLevel world,BlockPos at){
            var b=world.getBiome(at);
            String k=b.unwrapKey().map(x->x.location().getPath()).orElse("");
            if(k.matches(".*(desert|savanna|badlands).*"))return DUNE;
            if(k.matches(".*(snow|frozen|ice|taiga|peak|grove).*"))return PINE;
            if(k.matches(".*(river|swamp|jungle|bamboo|cherry).*"))return RIVER;
            if(k.matches(".*(ocean|beach|shore).*"))return HARBOR;
            if(k.matches(".*(hills|stony|windswept|dark_forest).*"))return HILL;
            return MEADOW;
        }
    }
    static final String[] TYPES={"街巷小宅","阁楼长屋","沿街商宅"};
    static final String[] LEVELS={"","开拓村","工商业镇","自治城"};
    static final String[] FACES={"南","西","北","东"};
    private record Key(Zone zone,int style,int type,int stage){}
    private static final Map<Key,Works.Design> CACHE=new java.util.concurrent.ConcurrentHashMap<>();
    private static final Rotation[] ROT={Rotation.NONE,Rotation.CLOCKWISE_90,Rotation.CLOCKWISE_180,Rotation.COUNTERCLOCKWISE_90};
    private static final int[][] MATERIALS={{},{32,64,64,8},{16,32,24,4},{24,48,48,4}};
    private final Map<BlockPos,BlockState> m=new LinkedHashMap<>();
    private Set<BlockPos> protectedCells=Set.of();
    private final Region p;
    private final int model;
    private final boolean mill;

    private Architecture(Key k){p=Region.values()[k.style];model=k.type;mill=k.zone==Zone.MILL;}
    private static void validate(Zone zone,int stage){
        if(stage<1||stage>3||((zone==Zone.FIELD||zone==Zone.ROAD)&&stage!=1))
            throw new IllegalArgumentException("Invalid "+zone+" building phase "+stage);
    }

    /** Cache only the local south-facing template. Never mutate the town or sample a chunk. */
    static Works.Design plan(Zone zone,int style,int type,int stage,int quarterTurns,BlockPos at){
        validate(zone,stage);
        Key key=new Key(zone,Math.floorMod(style,Region.values().length),Math.floorMod(type,TYPES.length),stage);
        Works.Design local=CACHE.computeIfAbsent(key,k->new Architecture(k).draw(k));
        Rotation rot=ROT[Math.floorMod(quarterTurns,4)];
        Map<BlockPos,BlockState> out=new LinkedHashMap<>();
        local.blocks().forEach((v,s)->out.put(at.offset(v.rotate(rot)),s.rotate(rot)));
        return new Works.Design(Collections.unmodifiableMap(out),local.cost(),local.refund());
    }
    private Works.Design draw(Key k){
        switch(k.zone){
            case ROAD -> lane();
            case WHARF -> { return Wharf.design(p,k.stage); }
            case FIELD -> farm();
            case HOME,MILL -> {
                shell();
                if(k.stage>=2){protectedCells=Set.copyOf(m.keySet());extend();}
                if(k.stage>=3){protectedCells=Set.copyOf(m.keySet());tower();}
            }
        }
        // Install foundations first. All doors, beds, lights, ladders and crops must have support.
        Map<BlockPos,BlockState> out=new LinkedHashMap<>();
        m.entrySet().stream().sorted(Comparator.comparingInt(e->e.getKey().getY()))
            .forEach(e->out.put(e.getKey(),e.getValue()));
        return new Works.Design(Collections.unmodifiableMap(out),cost(k.zone,k.stage),k.zone==Zone.FIELD?Items.BUCKET:null);
    }
    private static Map<Item,Integer> cost(Zone zone,int stage){
        Map<Item,Integer> c=new LinkedHashMap<>();
        if(zone==Zone.ROAD){
            c.put(Items.COBBLESTONE,48);c.put(Items.OAK_LOG,4);
        }else if(zone==Zone.FIELD){
            c.put(Items.DIRT,24);c.put(Items.WHEAT_SEEDS,24);c.put(Items.WATER_BUCKET,1);c.put(Items.OAK_PLANKS,16);
        }else{
            int[] n=MATERIALS[stage];
            c.put(Items.OAK_LOG,n[0]);c.put(Items.OAK_PLANKS,n[1]);c.put(Items.COBBLESTONE,n[2]);c.put(Items.GLASS,n[3]);
            if(zone==Zone.HOME)c.put(Items.WHITE_BED,2);
            else {c.put(Items.CRAFTING_TABLE,1);c.put(Items.FURNACE,1);}
        }
        c.put(Items.TORCH,2);
        return Collections.unmodifiableMap(c);
    }
    static String bill(Zone zone,int stage){
        validate(zone,stage);
        if(zone==Zone.WHARF)return Wharf.bill(stage);
        if(zone==Zone.ROAD)return "48 圆石、4 原木、2 火把";
        if(zone==Zone.FIELD)return "24 泥土、24 小麦种子、1 水桶、16 木板、2 火把，返空桶";
        int[] n=MATERIALS[stage];
        return n[0]+" 原木、"+n[1]+" 木板、"+n[2]+" 圆石、"+n[3]+" 玻璃、2 火把、"+
            (zone==Zone.HOME?"2 白床":"1 工作台、1 熔炉");
    }
    private void at(int x,int y,int z,BlockState s){
        if(Math.abs(x)>8||Math.abs(z)>8||y<0||y>14)throw new IllegalStateException("Plot overflow");
        BlockPos b=new BlockPos(x,y,z);
        if(protectedCells.contains(b))throw new IllegalStateException("Retrofit intersects old building "+b);
        m.put(b,s);
    }
    private void at(int x,int y,int z,Block b){at(x,y,z,b.defaultBlockState());}
    private void beam(int x,int y,int z,Direction.Axis axis){at(x,y,z,p.wood.defaultBlockState().setValue(RotatedPillarBlock.AXIS,axis));}
    private void stair(int x,int y,int z,Block b,Direction d){
        at(x,y,z,b.defaultBlockState().setValue(StairBlock.FACING,d));
    }
    private void corbel(int x,int y,int z,Direction d){
        at(x,y,z,p.slope.defaultBlockState().setValue(StairBlock.FACING,d).setValue(StairBlock.HALF,Half.TOP));
    }
    private void light(int x,int y,int z,Direction outward){
        at(x,y,z,WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING,outward));
    }
    private void door(int x,int z,Direction outside){
        // Vanilla placement looks inwards when the player stands outside the building.
        var door=OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING,outside.getOpposite());
        at(x,1,z,door);at(x,2,z,door.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER));
    }
    private void bed(int x,int z){
        var head=WHITE_BED.defaultBlockState().setValue(BedBlock.FACING,NORTH);
        at(x,1,z,head.setValue(BedBlock.PART,BedPart.FOOT));
        at(x,1,z-1,head.setValue(BedBlock.PART,BedPart.HEAD));
    }
    private void facilities(int left,int right,int z){
        if(mill){
            at(left,1,z,CRAFTING_TABLE);
            at(right,1,z,FURNACE.defaultBlockState().setValue(FurnaceBlock.FACING,SOUTH));
        }else{bed(left,z);bed(right,z);}
    }
    private void greenery(int x,int z){
        Block leaf=switch(p){case PINE->SPRUCE_LEAVES;case RIVER->CHERRY_LEAVES;case DUNE->ACACIA_LEAVES;default->OAK_LEAVES;};
        var persistent=leaf.defaultBlockState().setValue(LeavesBlock.PERSISTENT,true);
        at(x,0,z,persistent);at(x,1,z,persistent);at(x,0,z+1,persistent);
    }
    private void post(int x,int z){
        at(x,0,z,COBBLESTONE);at(x,1,z,p.wood);at(x,2,z,p.wood);
        at(x,3,z,TORCH);
    }
    private void lane(){
        for(int n=-8;n<=8;n++)for(int w=-1;w<=1;w++){
            Block pavement=w==0?COBBLESTONE_SLAB:STONE_BRICK_SLAB;
            at(w,0,n,pavement);at(n,0,w,pavement);
        }
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)
            at(x,0,z,Math.abs(x)+Math.abs(z)==1?STONE_BRICK_SLAB:COBBLESTONE_SLAB);
        post(-2,-2);post(2,2);
    }
    private void farm(){
        for(int i=-3;i<=3;i++){
            at(-3,0,i,OAK_SLAB);at(3,0,i,OAK_SLAB);at(i,0,3,OAK_SLAB);at(i,0,-3,OAK_SLAB);
        }
        for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++){
            if(x==0&&z==0)continue;
            at(x,0,z,FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE,7));at(x,1,z,WHEAT);
        }
        at(0,0,0,OAK_SLAB.defaultBlockState().setValue(SlabBlock.WATERLOGGED,true));
        // Four entrances let workers approach the crop from adjoining streets.
        for(int i=-4;i<=4;i++)if(Math.abs(i)>=2){
            at(i,0,4,OAK_FENCE);at(i,0,-4,OAK_FENCE);at(4,0,i,OAK_FENCE);at(-4,0,i,OAK_FENCE);
        }
        post(4,-4);post(-4,4);
    }
    private void shell(){
        int top=model==1?7:4;
        for(int x=-3;x<=3;x++)for(int z=-4;z<=2;z++){
            boolean across=z==2||z==-4;
            boolean wall=Math.abs(x)==3||across;
            at(x,0,z,wall?COBBLESTONE:OAK_PLANKS);
            if(!wall)continue;
            int lateral=across?Math.abs(x):Math.abs(z+1);
            boolean pillar=lateral==3||lateral==1;
            for(int y=1;y<=top;y++){
                if(pillar)at(x,y,z,p.wood);
                else if(y==top||y==4)beam(x,y,z,across?Direction.Axis.X:Direction.Axis.Z);
                else if((y==2||y==5)&&lateral==2)at(x,y,z,GLASS);
                else at(x,y,z,p.wall);
            }
        }
        if(mill){
            for(int x=-1;x<=1;x++)for(int y=1;y<=3;y++)m.remove(new BlockPos(x,y,2));
            for(int x:new int[]{-1,1})corbel(x,3,2,x<0?WEST:EAST);
        }else door(0,2,SOUTH);
        facilities(-2,2,-1);
        if(model==1)loft();
        facade();
        if(p==Region.DUNE)terrace(top);
        else pitch(top,p==Region.RIVER||p==Region.HARBOR||model==1);
        // A masonry flue goes through the rear wall, never through a bed or an occupied room.
        if(mill||p==Region.HILL||p==Region.PINE){
            int chimney=top+(p==Region.DUNE?3:5);
            for(int y=1;y<=chimney;y++)at(-2,y,-4,STONE_BRICKS);
            at(-2,chimney+1,-4,COBBLESTONE_WALL);
            at(-2,chimney+2,-4,STONE_BRICK_SLAB);
        }
        greenery(4,-3);greenery(-3,6);
    }
    private void loft(){
        // Keep z=1 open across the whole room so the left bed can be reached without climbing.
        for(int z=-3;z<=-1;z++)for(int x=-2;x<=2;x++)
            if(x!=-1)at(x,4,z,OAK_PLANKS);
        for(int j=0;j<4;j++){
            for(int y=1;y<=j;y++)at(-1,y,-j,OAK_PLANKS);
            stair(-1,j+1,-j,OAK_STAIRS,NORTH);
        }
        for(int x=0;x<=2;x++)at(x,5,-1,OAK_FENCE);
        at(-2,5,-1,OAK_FENCE);
        for(int x=-2;x<=2;x++)beam(x,4,3,Direction.Axis.X);
        for(int x:new int[]{-2,2})at(x,5,3,p.wood);
        for(int x=-1;x<=1;x++)at(x,5,3,OAK_FENCE);
        at(0,5,2,GLASS);
    }
    private void facade(){
        boolean market=model==2;
        boolean canopy=market||mill||p==Region.DUNE||p==Region.HARBOR;
        for(int x=-3;x<=3;x++){
            at(x,0,3,Math.abs(x)<2?OAK_PLANKS:STONE_BRICKS);
            if(Math.abs(x)<2)stair(x,0,4,COBBLESTONE_STAIRS,NORTH);
            beam(x,3,3,Direction.Axis.X);
            if(canopy)at(x,3,4,x%2==0?p.cloth:WHITE_WOOL);
            else stair(x,3,4,p.slope,NORTH);
        }
        for(int sign:new int[]{-1,1}){
            int x=sign*3;
            at(x,1,3,p.wood);at(x,2,3,p.wood);
            if(p==Region.HILL||p==Region.RIVER)corbel(sign*2,2,3,sign<0?WEST:EAST);
        }
        light(3,2,4,SOUTH);light(0,3,-3,SOUTH);
        for(int z=5;z<=8;z++)at(0,0,z,STONE_BRICK_SLAB);
        if(market){
            // The counter stays west of the path to the later tower.
            for(int x=-3;x<=-2;x++){
                at(x,0,5,p.wood);at(x,1,5,x==-3?p.cloth:WHITE_WOOL);
                at(x,3,5,x==-3?WHITE_WOOL:p.cloth);
            }
            at(-3,2,5,OAK_FENCE);
            at(-3,0,4,STONE_BRICKS);at(-2,0,4,OAK_PLANKS);
        }
    }

    /** Continuous ridge with solid purlins below it. Leave the southeast corner for the tower. */
    private void pitch(int top,boolean across){
        boolean steep=p==Region.PINE;
        for(int i=-4;i<=4;i++)for(int j=-4;j<=4;j++){
            int x=across?j:i,z=(across?i:j)-1;
            int span=Math.abs(i),rise=4-span+(steep&&span<=1?1:0);
            if(Math.abs(j)==4&&span==4)continue;
            if(Math.abs(j)==3&&span<4){
                for(int k=1;k<rise;k++){
                    if(i==0)at(x,top+k,z,k==2?GLASS:p.wood);
                    else if(k==rise-1)beam(x,top+k,z,across?Direction.Axis.Z:Direction.Axis.X);
                    else at(x,top+k,z,p.wall);
                }
            }
            boolean edge=Math.abs(j)==4;
            if(i==0){
                beam(x,top+rise-1,z,across?Direction.Axis.X:Direction.Axis.Z);
                at(x,top+rise,z,p.roof);
                at(x,top+rise+1,z,edge&&p==Region.RIVER?p.roof:p.cap);
            }else{
                Direction up=across?(i<0?SOUTH:NORTH):(i<0?EAST:WEST);
                if(steep&&span==1)at(x,top+rise-1,z,p.roof);
                if(edge&&rise>0)at(x,top+rise-1,z,p.wood);
                stair(x,top+rise,z,edge&&p==Region.MEADOW?OAK_STAIRS:p.slope,up);
                if(p==Region.RIVER&&span==4&&Math.abs(j)==3)at(x,top+1,z,p.cap);
            }
        }
    }
    private void terrace(int top){
        for(int x=-3;x<=3;x++)for(int z=-4;z<=2;z++){
            at(x,top+1,z,SMOOTH_SANDSTONE);
            if(Math.abs(x)==3||z==-4||z==2)at(x,top+2,z,(x+z)%2==0?p.cap:p.roof);
        }
        for(int x=-1;x<=1;x++)for(int z=-3;z<=0;z++){
            if(x!=0&&(z==-3||z==0)){at(x,top+2,z,p.wood);at(x,top+3,z,p.wood);}
            at(x,top+4,z,x==0?WHITE_WOOL:p.cloth);
        }
    }
    private void extend(){
        // A lower annex joins under the eave, leaving the earlier wall wholly intact.
        for(int x=-8;x<=-4;x++)for(int z=-4;z<=2;z++){
            boolean side=x==-8||x==-4;
            boolean end=z==-4||z==2;
            at(x,0,z,side||end?COBBLESTONE:OAK_PLANKS);
            if(side||end){
                boolean upright=side&&end;
                at(x,1,z,upright?p.wood:p.wall);
                at(x,2,z,upright?p.wood:(side?z==0||z==-2:x!=-6)?GLASS:p.wall);
            }
            at(x,3,z,p.roof);
            if(p==Region.DUNE){
                if(x!=-4&&(end||x==-8))at(x,4,z,p.cap);
            }else if(x==-6){
                beam(x,4,z,Direction.Axis.Z);at(x,5,z,p.cap);
            }else if(!side)stair(x,4,z,p.slope,x==-7?EAST:WEST);
        }
        door(-6,2,SOUTH);facilities(-7,-5,-1);
        for(int x=-8;x<=-4;x++){
            at(x,0,3,OAK_PLANKS);
            at(x,3,3,x%2==0?p.cloth:WHITE_WOOL);
        }
        for(int x:new int[]{-8,-4}){at(x,1,3,p.wood);at(x,2,3,p.wood);}
        light(-8,2,4,SOUTH);light(-6,2,-3,SOUTH);
        stair(-6,0,4,OAK_STAIRS,NORTH);
        for(int z=5;z<=8;z++)at(-6,0,z,STONE_BRICK_SLAB);
        for(int z=4;z<=7;z++)at(-8,0,z,OAK_FENCE);
        greenery(-7,6);
    }
    private void tower(){
        for(int x=4;x<=8;x++)for(int z=3;z<=7;z++){
            boolean edge=x==4||x==8||z==3||z==7;
            boolean post=(x==4||x==8)&&(z==3||z==7);
            at(x,0,z,edge?COBBLESTONE:OAK_PLANKS);
            if(edge)for(int y=1;y<=7;y++)at(x,y,z,post?p.wood:y==4||y==7?STONE_BRICKS:
                (y==2||y==6)&&(x==6||z==5)?GLASS:p.wall);
            if(!edge&&!(x==5&&z==4))at(x,4,z,OAK_PLANKS);
            at(x,8,z,p.roof);
            if(!edge)at(x,9,z,p.roof);
            if(edge&&(x+z)%2==1)at(x,9,z,p==Region.DUNE?p.wall:p.cap);
        }
        for(int y=1;y<=5;y++)at(5,y,4,LADDER.defaultBlockState().setValue(LadderBlock.FACING,SOUTH));
        door(4,5,WEST);stair(3,0,5,OAK_STAIRS,EAST);
        at(2,0,5,STONE_BRICK_SLAB);at(1,0,5,STONE_BRICK_SLAB);
        facilities(6,7,5);
        light(5,2,6,NORTH);light(5,6,6,NORTH);
        at(6,10,5,p.wood);at(6,11,5,p.wood);at(6,12,5,p.wood);
        at(5,12,5,p.cloth);at(4,12,5,p.cloth);at(5,11,5,p.cloth);
        for(int x=-5;x<=3;x++)if(Math.abs(x)>1)at(x,0,8,OAK_FENCE);
    }
}
