package dev.realm.frontier.city;

import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.core.colony.jobs.JobBuilder;
import com.minecolonies.core.tileentities.TileEntityColonyBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.items.IItemHandler;

/** Disposable post-export island only. Provision materials in the builder hut.
 * All actual submission is done from the player's networked field confirmation. */
public final class FenceProof {
    private long start,submitted,reported;
    private int last,changes,carried;
    private boolean claimed;
    private static void check(boolean test,String msg){if(!test)throw new AssertionError("fence "+msg);}
    private static int count(IItemHandler inv){
        int n=0;
        for(int i=0;i<inv.getSlots();i++){
            var s=inv.getStackInSlot(i);
            if(s.is(Items.OAK_FENCE)||s.is(Items.OAK_FENCE_GATE))n+=s.getCount();
        }
        return n;
    }
    public int step(ServerPlayer p){
        var w=p.serverLevel();
        var c=IColonyManager.getInstance().getIColonyByOwner(w,p);
        check(c!=null&&c.isActive(),"colony not ready");
        var key=new NativeFieldsData.Owner(p.getUUID(),c.getID(),c.getServerBuildingManager().getTownHall().getPosition());
        var plot=NativeFieldsData.get(p.server).books.get(key).active();
        check(plot.use==NativeFieldsData.Use.PEN&&plot.size()==49,"wrong plot");
        var plan=NativeFieldsWork.drawing(plot);
        var b=(TileEntityColonyBuilding)w.getBlockEntity(new BlockPos(-6,-41,-10));
        var hut=b.getItemHandlerCap((net.minecraft.core.Direction)null);
        var worker=c.getCitizenManager().getCitizens().stream().filter(a->a.getJob() instanceof JobBuilder&&a.getEntity().isPresent()).findFirst().orElseThrow();
        int placed=(int)plan.entrySet().stream().filter(e->NativeBuildPlot.matches(w.getBlockState(e.getKey()),e.getValue())).count();
        long now=w.getGameTime();
        if(start==0){
            check(!plot.issued()&&placed==0&&(count(hut)==0||count(hut)==24)&&count(worker.getInventory())==0,"occupied");
            start=now;
            if(count(hut)==0)for(var supply:new ItemStack[]{new ItemStack(Items.OAK_FENCE,23),new ItemStack(Items.OAK_FENCE_GATE)}){
                for(int i=0;i<hut.getSlots()&&!supply.isEmpty();i++)supply=hut.insertItem(i,supply,false);
                check(supply.isEmpty(),"material provision");
            }
            check(count(hut)==24,"hut count");
            p.getAbilities().flying=true;p.onUpdateAbilities();p.fallDistance=0;
            p.connection.teleport(4.5,-36,19.5,180,35);
            w.setDayTime(1500);p.server.tickRateManager().setTickRate(38);
            System.out.println("REALM_FIELDS MATERIALS hut=23+1 placed=0");
            return 0;
        }
        if(!plot.issued()){
            check(now-start<2200,"no order after confirmation");
            for(var pos:plan.keySet()){
                var obstacles=w.getEntities((net.minecraft.world.entity.Entity)null,
                    new net.minecraft.world.phys.AABB(pos).expandTowards(0,1,0));
                if(!obstacles.isEmpty()){
                    if(now-reported>60){
                        System.out.println("REALM_FIELDS WAIT "+pos+" "+obstacles);
                        reported=now;
                    }
                    return -1;
                }
            }
            return -2;
        }
        if(submitted==0){submitted=now;check(placed==0,"instant build");}
        var job=c.getWorkManager().getWorkOrder(plot.order);
        if(job!=null&&job.isClaimed())claimed=true;
        int inv=count(worker.getInventory());
        carried=Math.max(carried,inv);
        if(placed>last){changes++;last=placed;}
        if(now-reported>=160){
            reported=now;
            System.out.println("REALM_FIELDS WORK t="+(now-submitted)+" id="+plot.order+" placed="+placed+" hut="+count(hut)+" carried="+inv+" "+NativeFieldsWork.status(p,c,plot));
        }
        check(now-submitted<4200,"stalled at "+placed);
        if(job!=null)return placed;
        check(placed==24&&changes>=3&&carried>0&&claimed,"incomplete or worker not seen "+placed+" "+changes+" "+carried);
        check(inv==0&&count(hut)==0,"inventory");
        check(NativeBuild.finished(w,c,plot.order,plot.path,plan),"incomplete drawing");
        p.server.tickRateManager().setTickRate(20);
        System.out.println("REALM_FIELDS FENCE PASS placed=24 spent=24 changes="+changes+" maxCarried="+carried+" id="+plot.order+" "+NativeFieldsWork.status(p,c,plot));
        return 25;
    }
}
