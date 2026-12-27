package dev.realm.frontier.city;

import com.simibubi.create.content.kinetics.chainConveyor.ChainConveyorBlockEntity;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.packagePort.PackagePortTarget.ChainConveyorFrogportTarget;
import com.simibubi.create.content.logistics.packagePort.frogport.FrogportBlockEntity;
import com.simibubi.create.content.logistics.packager.PackagerBlockEntity;
import com.simibubi.create.content.logistics.packager.PackagingRequest;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.apache.commons.lang3.mutable.MutableBoolean;
import static dev.realm.frontier.city.TownBook.*;
import static dev.realm.frontier.city.PlantMachines.*;

/** Only the two short lifts within each building are ours. All long hauls use actual Create parcels. */
final class FrogLine {
    private FrogLine(){}
    static String address(Town t,int i){return "YC-"+t.seal.toString().substring(0,8)+"-"+i;}
    static BlockPos motor(Town t,int i){return drive(t,i);}
    static ChainConveyorBlockEntity chain(ServerLevel w,Town t,int i){
        BlockPos pos=at(t,i,0,12,0);
        return w.hasChunkAt(pos)&&w.getBlockEntity(pos) instanceof ChainConveyorBlockEntity b?b:null;
    }
    static FrogportBlockEntity port(ServerLevel w,Town t,int i){
        BlockPos pos=at(t,i,0,9,1);
        return w.hasChunkAt(pos)&&w.getBlockEntity(pos) instanceof FrogportBlockEntity f?f:null;
    }
    static boolean linked(ServerLevel w,Town t,int i){
        var f=port(w,t,i);var c=chain(w,t,i);
        return f!=null&&f.acceptsPackages&&address(t,i).equals(f.addressFilter)
            &&f.target instanceof ChainConveyorFrogportTarget target&&target.relativePos.equals(offset(f))
            &&c!=null&&!c.connections.isEmpty();
    }
    private static BlockPos offset(FrogportBlockEntity f){
        return BlockPos.of(f.getPersistentData().getLong("FrogTarget"));
    }
    private static boolean compatible(FrogportBlockEntity f,String id){
        return f!=null&&(f.addressFilter.isBlank()||id.equals(f.addressFilter))&&
            (f.target==null||f.target instanceof ChainConveyorFrogportTarget x&&x.relativePos.equals(offset(f)));
    }
    private static void bind(ServerLevel w,FrogportBlockEntity f,String id){
        if(f.target!=null)f.target.deregister(f,w,f.getBlockPos());
        f.acceptsPackages=true;f.addressFilter=id;
        f.target=new ChainConveyorFrogportTarget(offset(f),0f,(BlockPos)null,false);
        f.target.setup(f,w,f.getBlockPos());f.target.register(f,w,f.getBlockPos());f.notifyUpdate();
    }
    static boolean eligible(ServerLevel w,Town t,int i){
        var plot=t.plots.get(i);
        return plot!=null&&plot.plant!=null&&plot.plant!=Plant.IRONWORKS&&plot.stage>=2&&PlantBuilding.working(w,t,i)&&chain(w,t,i)!=null;
    }
    private record Node(int site,BlockPos pos,ChainConveyorBlockEntity wheel){}
    private record Edge(Node a,Node b,int cost){}
    private static int root(int[] group,int i){
        while(group[i]!=i)i=group[i];return i;
    }
    static int links(ServerLevel w,Town t){
        int n=0;
        for(int i:t.plots.keySet())if(eligible(w,t,i))for(int x:new int[]{0,17})
            if(w.getBlockEntity(at(t,i,x,12,0)) instanceof ChainConveyorBlockEntity c)n+=c.connections.size();
        return n/2;
    }
    // Each double plot has a roof wheel on both halves. The same physical chain runs shafts and parcels.
    static void integrate(ServerLevel w,Town t){
        var depot=Works.depot(w,t);if(depot==null)return;
        List<Node> nodes=new ArrayList<>();
        for(int i:t.plots.keySet()){
            if(!eligible(w,t,i))continue;
            var plug=chain(w,t,i);
            var f=port(w,t,i);
            if(t.plots.get(i).stage==3&&f!=null){
                var rel=plug.getBlockPos().subtract(f.getBlockPos());
                if(!f.getPersistentData().contains("FrogTarget")){
                    f.getPersistentData().putLong("FrogTarget",rel.asLong());f.setChanged();
                }
                if(f.target==null&&compatible(f,address(t,i)))bind(w,f,address(t,i));
            }
            for(int x:new int[]{0,17}){
                var p=at(t,i,x,12,0);
                if(w.getBlockEntity(p) instanceof ChainConveyorBlockEntity b)nodes.add(new Node(i,p,b));
            }
        }
        int size=nodes.size();
        if(size<2)return;
        int[] groups=new int[size];for(int j=0;j<size;j++)groups[j]=j;
        List<Edge> edges=new ArrayList<>();
        for(int j=0;j<size;j++)for(int k=0;k<j;k++){
            Node a=nodes.get(j),b=nodes.get(k);BlockPos delta=b.pos.subtract(a.pos);
            if(a.wheel.connections.contains(delta)&&b.wheel.connections.contains(delta.multiply(-1))){
                groups[root(groups,j)]=root(groups,k);continue;
            }
            if(a.wheel.connections.contains(delta)||b.wheel.connections.contains(delta.multiply(-1))
                    ||delta.distSqr(BlockPos.ZERO)>=1024)continue;
            int rise=UnionFlow.tiered(t,a.site)||UnionFlow.tiered(t,b.site)?3:4;
            if(Math.abs(delta.getY())>rise)continue;
            edges.add(new Edge(a,b,ChainConveyorBlockEntity.getChainCost(delta)));
        }
        // Keep each building's shafts paired before spending chain on the next process.
        edges.sort(Comparator.comparingInt((Edge e)->e.a.site==e.b.site?0:UnionFlow.priority(t,e.a.site,e.b.site))
            .thenComparingInt(Edge::cost));
        for(var e:edges){
            var a=e.a;var b=e.b;var av=a.wheel;var bv=b.wheel;
            int ja=root(groups,nodes.indexOf(a)),jb=root(groups,nodes.indexOf(b));
            if(ja==jb||av.connections.size()>=4||bv.connections.size()>=4)continue;
            BlockPos d=b.pos.subtract(a.pos);
            boolean clear=true;
            for(int n=1;n<17;n++){
                BlockPos pos=a.pos.offset(Math.round(d.getX()*n/17f),Math.round(d.getY()*n/17f),Math.round(d.getZ()*n/17f));
                if(!w.hasChunkAt(pos)||!w.isEmptyBlock(pos)||!Works.free(w,pos)){clear=false;break;}
            }
            if(!clear)continue;
            if(!Works.tradeBundle(depot,Map.of(Items.CHAIN,e.cost),List.of()))break;
            av.prepareStats();bv.prepareStats();
            boolean added=bv.addConnectionTo(a.pos);
            if(!added||!av.addConnectionTo(b.pos)){
                if(added)bv.removeConnectionTo(a.pos);
                Works.tradeBundle(depot,Map.of(),List.of(new ItemStack(Items.CHAIN,e.cost)));continue;
            }
            groups[ja]=jb;
            t.log(w.getGameTime(),"架线 · #"+(a.site+1)+" ↔ #"+(b.site+1)+" · 铁链 ×"+e.cost);
            TownBook.get(w.getServer()).setDirty();
        }
    }
    static boolean accepts(Town t,int i,Item item){
        var p=t.plots.get(i);return p!=null&&p.plant!=null&&(p.plant==Plant.POWER||p.plant.accepts(item));
    }
    static PackagerBlockEntity pack(ServerLevel w,Town t,int i,boolean out){
        var pos=at(t,i,out?4:-4,1,2);
        if(!w.hasChunkAt(pos)||!(w.getBlockEntity(pos) instanceof PackagerBlockEntity b))return null;
        return pos.relative(b.getBlockState().getValue(BlockStateProperties.FACING).getOpposite()).equals(out?output(t,i):input(t,i))?b:null;
    }
    static boolean route(ServerLevel w,Town t,int i,int j){
        if(!linked(w,t,i)||!linked(w,t,j)||rpm(w,t,i)==0||rpm(w,t,j)==0)return false;
        var a=chain(w,t,i);
        return a.getSpeed()!=0&&chain(w,t,j).getSpeed()!=0&&a.routingTable.entriesByDistance.stream().anyMatch(e->address(t,j).equals(e.port()));
    }
    private static void record(BarrelBlockEntity b,String key,int n){
        var d=b.getPersistentData();d.putInt(key,d.getInt(key)+n);b.setChanged();
    }
    static int send(ServerLevel w,Town t,int i,int target,BarrelBlockEntity source,int slot,BarrelBlockEntity sink,int limit){
        if(limit<=0||!route(w,t,i,target)||w.getBlockEntity(output(t,i))!=source||w.getBlockEntity(input(t,target))!=sink)return 0;
        var p=pack(w,t,i,true);
        if(p==null||p.animationTicks!=0||!p.heldBox.isEmpty()||!p.queuedExitingPackages.isEmpty()
            ||p.targetInventory.getInventory()==null||!chain(w,t,i).canAcceptMorePackages())return 0;
        var sample=source.getItem(slot);
        if(!PlantLogistics.plain(sample))return 0;
        // A request targets the whole backing barrel. The native packager is the
        // sole extractor even when two partial stacks fill one consignment.
        int n=Math.min(PressShop.stock(source,sample.getItem()),limit);
        if(n<=0||!accepts(t,target,sample.getItem()))return 0;
        var req=PackagingRequest.create(sample.copyWithCount(1),n,address(t,target),0,new MutableBoolean(true),0,w.random.nextInt(Integer.MAX_VALUE),null);
        p.attemptToSend(new ArrayList<>(List.of(req)));
        int sent=n-req.getCount();
        if(sent>0)record(source,"FrogSent",sent);
        return sent;
    }
    static void tick(ServerLevel w,Town t,int i){
        if(!linked(w,t,i)||chain(w,t,i).getSpeed()==0||rpm(w,t,i)==0)return;
        var f=port(w,t,i);
        var p=pack(w,t,i,true);
        if(p!=null&&p.animationTicks==0&&!p.heldBox.isEmpty()){
            ItemStack box=p.inventory.extractItem(0,1,true);
            if(PackageItem.isPackage(box)&&PackageItem.getAddress(box).startsWith("YC-"+t.seal.toString().substring(0,8)+"-")
                    &&ItemHandlerHelper.insertItem(f.inventory,box.copy(),true).isEmpty()
                    &&ItemHandlerHelper.insertItem(f.inventory,box.copy(),false).isEmpty()){
                p.inventory.extractItem(0,1,false);f.notifyUpdate();f.tryPullingFromOwnAndAdjacentInventories();
            }
        }
        var recv=pack(w,t,i,false);
        if(recv==null||recv.animationTicks!=0||!(w.getBlockEntity(input(t,i)) instanceof BarrelBlockEntity in))return;
        for(int k=0;k<f.inventory.getSlots();k++){
            ItemStack box=f.inventory.extractItem(k,1,true);
            if(!PackageItem.isPackage(box)||!address(t,i).equals(PackageItem.getAddress(box)))continue;
            var items=PackageItem.getContents(box);int n=0;ItemStack sample=ItemStack.EMPTY;
            for(int s=0;s<items.getSlots();s++){
                var stack=items.getStackInSlot(s);
                if(stack.isEmpty())continue;
                if(!accepts(t,i,stack.getItem())||!sample.isEmpty()&&!ItemStack.isSameItemSameComponents(sample,stack)){n=0;break;}
                sample=stack;
                n+=stack.getCount();
            }
            if(n==0||PlantLogistics.room(w,t,i,sample)<n||!recv.inventory.insertItem(0,box.copy(),true).isEmpty())continue;
            if(recv.inventory.insertItem(0,box.copy(),false).isEmpty()){
                f.inventory.extractItem(k,1,false);f.notifyUpdate();record(in,"FrogReceived",n);
            }
            break;
        }
    }
}
