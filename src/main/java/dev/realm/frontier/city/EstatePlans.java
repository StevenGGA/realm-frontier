package dev.realm.frontier.city;

import com.simibubi.create.AllBlocks;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.neoforged.neoforge.event.EventHooks;

import static net.minecraft.world.level.block.Blocks.*;

/** Northwest anchor at feet level. Crops, saplings, bees and livestock are never built. */
final class EstatePlans {
    private static final int[] SIDES={-1,1};
    private final Map<BlockPos,BlockState> blocks=new LinkedHashMap<>();
    final String id;
    final int stage,width,depth,x,z;
    final BlockPos base;
    private final Block log,wall,tile,stair,eave,planks;

    private EstatePlans(String id,int stage,BlockPos base,int width,int depth,int style){
        this.id=id;this.stage=stage;this.base=base;this.width=width;this.depth=depth;
        x=width/2;z=depth/2;
        boolean alpine=style==1, sand=style==2;
        log=sand?STRIPPED_ACACIA_LOG:alpine?SPRUCE_LOG:DARK_OAK_LOG;
        wall=sand?SMOOTH_SANDSTONE:alpine?STRIPPED_SPRUCE_WOOD:WHITE_TERRACOTTA;
        tile=sand?RED_SANDSTONE:alpine?COBBLED_DEEPSLATE:DEEPSLATE_TILES;
        stair=sand?RED_SANDSTONE_STAIRS:alpine?COBBLED_DEEPSLATE_STAIRS:DEEPSLATE_TILE_STAIRS;
        eave=sand?RED_SANDSTONE_SLAB:alpine?COBBLED_DEEPSLATE_SLAB:DEEPSLATE_TILE_SLAB;
        planks=sand?ACACIA_PLANKS:alpine?SPRUCE_PLANKS:OAK_PLANKS;
    }

    private static boolean supported(String id,int stage,int width,int depth){
        return stage>=1&&stage<=3&&width>=9&&depth>=9&&id!=null&&id.matches("A(0[1-9]|1[0-6])|B(0[1-9]|1[01])");
    }

    static Map<BlockPos,BlockState> plan(String id,int stage,BlockPos base,int width,int depth,int style){
        if(!supported(id,stage,width,depth))return Map.of();
        var a=new EstatePlans(id,stage,base,width,depth,style);
        a.draw();
        // Attachments and floor covers must follow their supports, regardless of drawing order.
        var plan=new LinkedHashMap<BlockPos,BlockState>();
        a.blocks.entrySet().stream().sorted(Comparator.comparingInt(e->e.getKey().getY()))
            .forEach(e->plan.put(e.getKey(),e.getValue()));
        return plan;
    }

    static boolean work(ServerLevel w,TownBook.Town t,String id,int stage,BlockPos base,int width,int depth,int style,Villager worker){
        if(!supported(id,stage,width,depth)||worker==null||worker.level()!=w||!worker.isAlive()
            ||worker.isBaby()||worker.isSleeping()||worker.isPassenger()||!EventHooks.canEntityGrief(w,worker))return false;
        var p=worker.blockPosition();
        int dx=p.getX()-base.getX(),dz=p.getZ()-base.getZ();
        if(dx< -3||dx>=width+3||dz< -3||dz>=depth+3||Math.abs(p.getY()-base.getY())>6
            ||!w.hasChunksAt(base.below(),base.offset(width-1,1,depth-1)))return false;
        var depot=Works.depot(w,t);
        if(depot==null||!permitted(w,p)||!permitted(w,t.centre))return false;
        var a=new EstatePlans(id,stage,base,width,depth,style);
        return EstateWork.perform(a,w,t,depot,worker);
    }
    static boolean permitted(ServerLevel w,BlockPos pos){
        return Works.free(w,pos)&&!Works.protectsSpawn(w,pos);
    }
    BlockPos at(int i,int j,int k){return base.offset(i,j,k);}
    private void set(int i,int j,int k,Block b){set(i,j,k,b.defaultBlockState());}
    private void set(int i,int j,int k,BlockState s){
        if(i<0||i>=width||k<0||k>=depth||j< -1||j>20)throw new IllegalArgumentException(id+" outside plot "+i+","+j+","+k);
        blocks.put(at(i,j,k),s);
    }
    private void fill(int a,int y,int b,int c,int h,int d,Block block){
        for(int i=a;i<=c;i++)for(int k=b;k<=d;k++)for(int j=y;j<=h;j++)set(i,j,k,block);
    }
    private void post(int i,int k,int h){
        set(i,0,k,STONE_BRICKS);fill(i,1,k,i,h,k,log);
    }
    private void light(int i,int k){
        post(i,k,1);set(i,2,k,LANTERN);
    }
    private void draw(){
        // All houses share an open, level southern entry and an unblocked delivery threshold.
        fill(x-1,-1,depth-3,x+1,-1,depth-1,PACKED_MUD);
        switch(id){
            case "A01","A02","A03","A04","A05","A06" -> garden();
            case "A07" -> woodlot();
            case "A08","A09","A10","A11","A12" -> paddock();
            case "A13","A14","A15","A16" -> yard();
            case "B01" -> mill();
            default -> kitchen();
        }
        if(stage>=2)light(1,depth-1);
        if(stage>=3)light(width-2,depth-1);
    }

    private BlockState slope(int sign){
        return stair.defaultBlockState().setValue(StairBlock.FACING,sign<0?Direction.EAST:Direction.WEST);
    }
    // Gables face the street. Overhanging courses and the centre ridge are separate from the walls.
    private void roof(int cx,int half,int north,int south,int y,boolean skylight){
        for(int i=-half;i<=half;i++){
            int edge=half-Math.abs(i),h=y+edge/2;
            for(int k=north;k<=south;k++){
                if(skylight&&Math.abs(i)<half-1&&k>north&&k<south&&k%4!=0)set(cx+i,h,k,GLASS);
                else if(i!=0&&edge%2==0)set(cx+i,h,k,slope(i));
                else set(cx+i,h,k,tile);
            }
        }
        fill(cx,y+half/2+1,north,cx,y+half/2+1,south,eave);
    }

    private void shelter(int a,int b,int n,int s,int height){
        for(int i:new int[]{a,b})for(int k:new int[]{n,s})post(i,k,height-1);
        fill(a,height-1,n,b,height-1,n,log);fill(a,height-1,s,b,height-1,s,log);
        for(int k=n;k<=s;k++)fill(a-1,height,k,b+1,height,k,n==k?tile:eave);
        fill(a-1,height+1,n,b+1,height+1,n,eave);
        if(stage>1)for(int i=a+1;i<b;i++)if(Math.abs(i-x)>1)fill(i,0,n,i,1,n,wall);
    }
    int fieldRadius(){return Math.min(2,Math.min((width-5)/2,(depth-5)/2));}
    private boolean sideBeds(){return width>=15&&depth>=15;}
    /** Ditch centres shared with the large-farm layout. Beds never enter the street apron. */
    private List<BlockPos> plots(){
        var result=new ArrayList<BlockPos>();
        if(width>=48&&depth>=32){
            for(int i:new int[]{-1,1}){
                result.add(at(x+9*i,-1,z+i));
                if(stage>=2){
                    result.add(at(x+18*i,-1,z+2*i));
                    result.add(at(x+8*i,-1,z+9));
                }
                if(stage>=3){
                    result.add(at(x+18*i,-1,z+10));
                    result.add(at(x+10*i,-1,z-8));
                }
            }
        }else if(width>=32&&depth>=15){
            for(int side:SIDES)if(stage>1)result.add(at(x+9*side,-1,z));
        }
        return result;
    }
    List<BlockPos> beds(){
        List<BlockPos> points=new ArrayList<>();
        int r=fieldRadius();
        if(id.equals("A03")||id.equals("A04")){
            for(int s:SIDES)for(int n=0;n<(width>=32?stage*2:stage);n++){
                int i=x+s*(2+2*n);
                if(i<=0||i>=width-1)continue;
                for(int k=4;k<=depth-3;k++)points.add(at(i,0,k));
            }
        }else{
            for(int i=-r;i<=r;i++)for(int k=-r;k<=r;k++)
                if(i!=0||k!=0)points.add(at(x+i,0,z+k));
            if(sideBeds()&&width<32)for(int s:SIDES)for(int n=1;n<stage;n++)
                for(int k=-2;k<=2;k++)points.add(at(x+s*(3+n),0,z+k));
            for(var centre:plots()){
                int radius=stage==3?3:2;
                for(int i=-radius;i<=radius;i++)for(int k=-radius;k<=radius;k++){
                    if(i==0&&k==0||Math.abs(i)+Math.abs(k)>2*radius-1)continue;
                    points.add(centre.offset(i,1,k));
                }
            }
        }
        return points;
    }
    private static BlockState water(){
        return OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,SlabType.TOP)
            .setValue(BlockStateProperties.WATERLOGGED,true);
    }
    private void garden(){
        boolean berry=id.equals("A03"),cane=id.equals("A04"),wart=id.equals("A05"),glass=id.equals("A06");
        if(depth>=13){
            shelter(2,Math.min(width-3,12),1,3,3);
            if(width>=32)shelter(width-13,width-3,1,3,4);
            set(3,0,2,COMPOSTER);
            if(stage>=2)set(width-4,0,2,CRAFTING_TABLE);
        }
        if(!berry&&!cane){
            set(x,-1,z,wart?SOUL_SAND.defaultBlockState():water());
            if(sideBeds()&&width<32&&!wart&&stage>1)for(int s:SIDES)set(x+3*s,-1,z,water());
            if(!wart)for(var centre:plots())blocks.put(centre,water());
        }
        for(BlockPos root:beds()){
            int i=root.getX()-base.getX(),k=root.getZ()-base.getZ();
            if(cane)set(i+(i<x?1:-1),-1,k,water());
            set(i,-1,k,wart?SOUL_SAND.defaultBlockState():berry||cane?DIRT.defaultBlockState():
                FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE,7));
        }
        if(berry&&depth>=13){
            for(int i:new int[]{x-2,x+2}){
                post(i,3,2);post(i,depth-2,2);
                fill(i,3,3,i,3,depth-2,planks);
            }
        }
        if(glass){
            int r=Math.min(7,Math.min(x-1,width-x-2)),n=depth>=13?4:1,s=depth-2;
            for(int side:SIDES)for(int k=n;k<=s;k++){
                int i=x+r*side;
                if(k==n||k==s||k%4==0)post(i,k,3);
                else fill(i,0,k,i,3,k,GLASS);
            }
            roof(x,r,n,s,4,true);
        }
    }
    List<BlockPos> trees(){
        List<BlockPos> roots=new ArrayList<>();
        int n=Math.min(width,depth);
        if(width>=48&&depth>=32){
            for(int row=0;row<=stage;row++){
                int left=row==0?8:5+(row&1)*2, right=row==3?width-14:width-6;
                for(int i=left;i<=right;i+=7){
                    int k=5+row*6+Math.floorMod(i+2*row,3);
                    roots.add(at(i,0,k));
                }
            }
        }else if(n>=15){
            int edge=Math.min(5,(n-6)/2);
            for(int i:new int[]{edge,width-1-edge})for(int k:new int[]{edge,depth-1-edge})
                roots.add(at(i,0,k));
        }else roots.add(at(x,0,z));
        return roots;
    }
    private void woodlot(){
        for(var root:trees())blocks.put(root.below(),DIRT.defaultBlockState());
        if(depth>=15){
            shelter(2,Math.min(width-3,14),depth-4,depth-2,3);
            if(width>=32)shelter(width-12,width-3,depth-6,depth-2,4);
            set(3,0,depth-3,CRAFTING_TABLE);
            if(stage>=2)set(width-4,0,depth-3,STONECUTTER);
        }else{
            post(1,1,2);post(3,1,2);fill(0,3,0,4,3,1,eave);set(2,0,1,CRAFTING_TABLE);
        }
        for(int j=0;j<stage;j++)for(int k=1;k<=3-j;k++)
            set(1,j,k,SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS,Direction.Axis.Z));
    }
    int rail(){return depth-3;}
    private int inset(int i){
        if(width<32||depth<32)return 0;
        int edge=Math.min(i-1,width-2-i);
        return Math.max(0,7-edge)+(edge>=8&&Math.abs(i-x)>4?(int)Math.round(1+Math.sin(i*.45)):0);
    }
    private boolean footprint(int i,int k){
        if(i<1||i>width-2)return false;
        int cut=inset(i);
        return k>=1+cut&&k<=rail()-cut;
    }
    private boolean fence(int i,int k){
        if(!footprint(i,k))return false;
        for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)
            if(!footprint(i+dx,k+dz))return true;
        return false;
    }
    boolean inPen(BlockPos pos){
        int i=pos.getX()-base.getX(),k=pos.getZ()-base.getZ();
        return footprint(i,k)&&!fence(i,k);
    }
    List<BlockPos> fenceLine(){
        var result=new ArrayList<BlockPos>();
        for(int i=1;i<=width-2;i++)for(int k=1;k<=rail();k++)if(fence(i,k))result.add(at(i,0,k));
        return result;
    }
    private void paddock(){
        int end=rail();
        for(int i=1;i<=width-2;i++)for(int k=1;k<=end;k++)if(fence(i,k)){
            if(i==x&&k==end){set(i,0,k,OAK_FENCE_GATE);continue;}
            set(i,0,k,OAK_FENCE.defaultBlockState()
                .setValue(FenceBlock.NORTH,k>1&&fence(i,k-1)).setValue(FenceBlock.SOUTH,k<end&&fence(i,k+1))
                .setValue(FenceBlock.WEST,i>1&&fence(i-1,k)).setValue(FenceBlock.EAST,i<width-2&&fence(i+1,k)));
        }
        int top=id.equals("A12")?5:id.equals("A11")?3:4;
        boolean broad=width>=32&&depth>=32;
        int half=Math.min(Math.min(x-1,width-x-2),3+stage);
        int n=broad?6:2,last=Math.min(end-2,n+2+stage);
        for(int s:SIDES){
            int i=x+s*(half-1);
            post(i,n,top-1);post(i,last,top-1);
            fill(i,top-1,n,i,top-1,last,log);
        }
        fill(x-half+2,0,n,x+half-2,top-2,n,id.equals("A10")?STONE_BRICKS:wall);
        roof(x,half,n-1,last+1,top,false);
        if(depth>=13){
            int lo=broad?x-3:3;
            for(int i=lo;i<=lo+1;i++)set(i,-1,n+2,water());
            set(broad?x+2:width-4,0,n+2,switch(id){
                case "A09"->LOOM;case "A10"->COMPOSTER;case "A11"->OAK_SLAB;case "A12"->CAULDRON;default->BARREL;});
        }
    }
    List<BlockPos> stations(){
        var result=new ArrayList<BlockPos>();
        for(int i=0;i<stage;i++){
            int col=x+(i==0?0:i==1?-3:3);
            if(col>=2&&col<=width-3)result.add(at(col,0,3));
        }
        return result;
    }
    private void yard(){
        if(id.equals("A14")){
            int r=Math.min(x-2,3+stage);
            fill(x-r,-1,1,x+r,-1,depth-5,WATER);
            fill(x-2,-1,depth-5,x+2,-1,depth-3,planks);
            set(x-2,0,depth-3,BARREL);post(x+2,depth-3,1);
            if(stage>=2)set(x+2,2,depth-3,LANTERN);
            return;
        }
        shelter(1,width-2,1,4,4);
        for(var pos:stations()){
            int i=pos.getX()-base.getX();
            if(id.equals("A13")){
                set(i,0,3,CAMPFIRE);
                set(i,1,3,OAK_TRAPDOOR);
                set(i,2,3,BEEHIVE.defaultBlockState().setValue(BeehiveBlock.FACING,Direction.SOUTH));
                if(depth>=11)for(int d=5;d<=depth-3;d+=2){
                    set(i,-1,d,DIRT);set(i,0,d,d%3==0?POPPY:DANDELION);
                }
            }else if(id.equals("A15"))set(i,0,3,COMPOSTER);
            else {set(i,0,3,COBBLESTONE);set(i,1,3,ANDESITE);}
        }
    }
    private static boolean inside(int i,int j,int r){
        return Math.abs(i)<=r&&Math.abs(j)<=r&&Math.abs(i)+Math.abs(j)<=r+r/2;
    }
    private void mill(){
        int r=Math.min(5,Math.min(Math.min(x,width-x-1)-1,Math.min(z-1,depth-z-3)));
        r=Math.max(2,Math.min(r,stage+2));
        int hub=8+2*stage-(stage==3?1:0),top=hub+2;
        for(int y=-1;y<=top+r-1;y++){
            int rad=y<4?r:y==4?r+1:y<top?Math.max(2,r-1):r-(y-top);
            for(int i=-rad;i<=rad;i++)for(int k=-rad;k<=rad;k++){
                if(!inside(i,k,rad))continue;
                boolean deck=y==-1||y==4||y>=top;
                if(!deck&&inside(i,k,rad-1))continue;
                if(k==rad&&y>=0&&y<=2&&Math.abs(i)<=(r>=4?1:0))continue;
                if(y==4&&i==-1&&k==0&&r>=3)continue;
                boolean trim=y==3||y==top-1||Math.abs(i)==1&&Math.abs(k)==rad;
                boolean window=(i==0||k==0)&&(y==1||y==2||y==7||y==8||y==hub-1);
                set(x+i,y,z+k,y>=top?tile:deck?planks:trim?log:window?GLASS:y==0?STONE_BRICKS:wall);
            }
        }
        if(r>=3){
            fill(x-2,0,z,x-2,5,z,log);
            for(int y=0;y<=5;y++)set(x-1,y,z,LADDER.defaultBlockState().setValue(LadderBlock.FACING,Direction.EAST));
        }
        // Only the lower hand drive is a machine. The linen vanes are architectural.
        set(x,0,z-1,PlantMachines.gear(Direction.Axis.Z));
        set(x+1,0,z-1,AllBlocks.HAND_CRANK.getDefaultState().setValue(BlockStateProperties.FACING,Direction.EAST));
        set(x,1,z-1,AllBlocks.MILLSTONE.get());
        int front=z+r+1,reach=Math.min(Math.min(x,width-x-1),4+stage);
        for(int k=z;k<=front;k++)set(x,hub,k,log.defaultBlockState().setValue(RotatedPillarBlock.AXIS,Direction.Axis.Z));
        for(int[] vec:new int[][]{{1,0},{0,1},{-1,0},{0,-1}}){
            int a=vec[0],b=vec[1];
            for(int n=1;n<=reach;n++){
                int skew=n/3,i=x+a*n-b*skew,y=hub+n*b+a*skew;
                set(i,y,front,log);
                if(n%3==0)set(i+b,y-a,front,log);
                if(n>=2)for(int l=1;l<=Math.min(2,reach-skew);l++)
                    set(i-b*l,y+a*l,front,l==2&&n==reach-1?RED_TERRACOTTA:WHITE_WOOL);
            }
        }
        set(x,hub,front,CHISELED_STONE_BRICKS);
    }
    private void kitchen(){
        int half=Math.min(Math.min(x-1,width-x-2),3+stage);
        int deep=Math.min(Math.min(z-1,depth-z-2),3+stage);
        int h=3+stage+(id.equals("B02")?1:0);
        boolean market=id.equals("B11"),store=id.equals("B02");
        fill(x-half,-1,z-deep,x+half,-1,z+deep,planks);
        for(int i=-half;i<=half;i++)for(int k=-deep;k<=deep;k++){
            if(Math.abs(i)!=half&&Math.abs(k)!=deep)continue;
            if(Math.abs(k)==deep&&Math.abs(i)<=1)continue;
            boolean pillar=Math.abs(i)==half&&(Math.abs(k)==deep||k==0)||Math.abs(k)==deep&&Math.abs(i)==2;
            if(pillar)post(x+i,z+k,h-1);
            else if(!market)for(int y=0;y<h;y++)set(x+i,y,z+k,
                y==0?STONE_BRICKS:y==h-1?log:(y==1||y==2)&&(!store||i%2==0)?GLASS:store?planks:wall);
        }
        for(int s:SIDES)fill(x-half,h-1,z+s*deep,x+half,h-1,z+s*deep,log);
        roof(x,half+1,z-deep-1,z+deep+1,h,false);
        for(int s:SIDES){
            for(int k:new int[]{-deep,deep})for(int j=1;j<=(half+1)/2;j++){
                int r=half+1-2*j;
                fill(x-r,h+j-1,z+k,x+r,h+j-1,z+k,j==1?log:wall);
            }
            if(store){
                for(int j=0;j<stage;j++)set(x+2*s,j,z-1,BARREL);
                fill(x+2*s,0,z+1,x+2*s,stage-1,z+1,planks);
            }else if(market){
                for(int j=-deep+1;j<deep;j++){
                    set(x+2*s,0,z+j,planks);
                    set(x+2*s,3,z+j,j%2==0?WHITE_WOOL:s>0?RED_WOOL:GREEN_WOOL);
                }
            }
        }
        if(!store)set(x-2,0,z+1,BARREL);
        if(id.equals("B03")||id.equals("B07")){
            set(x+2,0,z-1,SMOKER.defaultBlockState().setValue(SmokerBlock.FACING,Direction.SOUTH));
            fill(x+2,1,z-1,x+2,h+half/2+2,z-1,BRICKS);
            set(x+2,0,z+1,id.equals("B03")?CRAFTING_TABLE:CAULDRON);
        }else if(!store&&!market){
            set(x+2,0,z-1,switch(id){
                case "B04"->STONECUTTER; case "B05","B06"->CAULDRON;
                case "B08","B10"->SMOKER;default->CRAFTING_TABLE;});
            for(int i=0;i<stage;i++)set(x+2,0,z+1+i,SPRUCE_SLAB);
            if(id.equals("B06")||id.equals("B09"))set(x-2,0,z-1,BARREL);
        }
        if(stage>=2)set(x-2,1,z+1,LANTERN);
    }
}
