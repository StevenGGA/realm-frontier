package dev.realm.frontier.city;

import com.simibubi.create.AllBlocks;
import dev.realm.frontier.city.TownBook.Town;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.*;

/** One capability per physical vault. The belt receiver is a buffer, never part of stock. */
final class CentralStores {
    private static final int BULK=14,SHEETS=20;
    private static final int[] BAYS={BULK,SHEETS};

    // Both X-axis banks retain the old access blocks. Leave x=17 clear for service.
    static List<BlockPos> footprint(boolean tiered){
        if(!tiered)return List.of(new BlockPos(BULK,1,3),new BlockPos(SHEETS,1,3));
        var cells=new ArrayList<BlockPos>();
        bank(cells,8,9,3);
        bank(cells,18,5,2);
        return List.copyOf(cells);
    }
    private static void bank(List<BlockPos> cells,int start,int length,int side){
        for(int x=start;x<start+length;x++)for(int y=1;y<=side;y++)
            for(int z=4-side;z<=3;z++)cells.add(new BlockPos(x,y,z));
    }
    private static IItemHandler vault(ServerLevel w,Town t,int i,int x){
        var pos=PlantMachines.at(t,i,x,1,3);
        if(!w.hasChunkAt(pos)||!w.isPositionEntityTicking(pos)||!Works.free(w,pos)
            ||!AllBlocks.ITEM_VAULT.has(w.getBlockState(pos)))return null;
        return w.getCapability(Capabilities.ItemHandler.BLOCK,pos,Direction.UP);
    }
    private static BarrelBlockEntity receiver(ServerLevel w,Town t,int i){
        return PlantLogistics.barrel(w,t,PlantMachines.at(t,i,14,1,4));
    }
    static String summary(ServerLevel w,Town t,int i,BarrelBlockEntity input){
        boolean tiered=UnionFlow.tiered(t,i);
        var b=tiered?receiver(w,t,i):input;
        String line=tiered?"\n蓝桶 → 出货带 → 末端桶 → 分仓\n西仓收副产，东仓优先收铁板。":"\n蓝桶收货 → 侧翼两座机械动力仓库。";
        if(b==null)return line+"\n收货桶不可用。";
        var west=vault(w,t,i,BULK);
        var east=vault(w,t,i,SHEETS);
        String current=west==null||east==null?"仓库不可用":
            "现存铁板 "+stock(w,t,i,Plant.item("create:iron_sheet"))+" 件，仓位 "+west.getSlots()+" + "+east.getSlots()+" 格";
        return line+"\n累计入库 "+b.getPersistentData().getInt("StoredGoods")+" 件\n"+current+"\n接漏斗或货运接口取货。";
    }
    static int stock(ServerLevel w,Town t,int i,Item item){
        int total=0;
        for(int bay:BAYS){
            var h=vault(w,t,i,bay);if(h==null)continue;
            for(int s=0;s<h.getSlots();s++){
                var stack=h.getStackInSlot(s);
                if(stack.is(item))total+=stack.getCount();
            }
        }
        return total;
    }
    static int insert(Container b,int slot,IItemHandler h){
        var stack=b.getItem(slot);
        if(h==null||!PlantLogistics.plain(stack))return 0;
        int count=Math.min(16,stack.getCount());
        int accepted=count-ItemHandlerHelper.insertItemStacked(h,stack.copyWithCount(count),false).getCount();
        if(accepted>0)b.removeItem(slot,accepted);
        return accepted;
    }
    static int sort(Container b,IItemHandler bulk,IItemHandler sheets,Item plate){
        // A full bank leaves its goods in the buffer, without starving the other bank.
        for(int pass=0;pass<2;pass++)for(int j=0;j<b.getContainerSize();j++){
            if(b.getItem(j).is(plate)!=(pass==0))continue;
            int n=insert(b,j,pass==0?sheets:bulk);
            if(n>0)return n;
        }
        return 0;
    }
    private static int legacy(Container b,IItemHandler west,IItemHandler east){
        for(int j=0;j<b.getContainerSize();j++){
            int n=insert(b,j,west);
            if(n==0)n=insert(b,j,east);
            if(n>0)return n;
        }
        return 0;
    }
    static void deposit(ServerLevel w,Town t,int i,BarrelBlockEntity b){
        boolean tiered=UnionFlow.tiered(t,i);
        if((tiered&&receiver(w,t,i)!=b)||b.isEmpty())return;
        var west=vault(w,t,i,BULK);
        var east=vault(w,t,i,SHEETS);
        int accepted=tiered?sort(b,west,east,Plant.item("create:iron_sheet")):legacy(b,west,east);
        if(accepted<=0)return;
        var data=b.getPersistentData();
        data.putInt("StoredGoods",data.getInt("StoredGoods")+accepted);
        b.setChanged();
    }
}
