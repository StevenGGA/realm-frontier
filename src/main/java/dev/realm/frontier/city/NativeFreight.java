package dev.realm.frontier.city;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.entity.ai.JobStatus;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.simibubi.create.content.kinetics.crank.HandCrankBlockEntity;
import com.simibubi.create.content.kinetics.millstone.MillstoneBlockEntity;
import dev.realm.frontier.Frontier;
import java.util.UUID;
import java.util.Comparator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import static dev.realm.frontier.city.NativeFreightCargo.*;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.requestable.Stack;
import com.minecolonies.api.colony.requestsystem.requestable.deliveryman.Pickup;
import com.minecolonies.core.colony.jobs.JobDeliveryman;
import dev.realm.frontier.Panel;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

/** Read request state directly from the native ledger, including requests made on behalf of a building. */
final class NativeFreight {
    private NativeFreight(){}

    private static List<IRequest<?>> pending(IColony c,IBuilding b){
        var result=new ArrayList<IRequest<?>>();
        for(var group:b.getOpenRequestsByRequestableType().values()){
            for(var id:group){
                var request=c.getRequestManager().getRequestForToken(id);
                if(request!=null)result.add(request);
            }
        }
        return result;
    }

    static String requests(IColony c,BlockPos hut){
        if(c==null||hut==null)return "等待指派小屋";
        IBuilding b=c.getServerBuildingManager().getBuilding(hut);
        if(b==null||b.getColony()!=c)return "请核对小屋";
        var all=pending(c,b);
        if(all.isEmpty())return "小屋当前无待办请求";
        var rows=new ArrayList<String>();
        for(var request:all){
            if(rows.size()==4)break;
            if(request.getRequest() instanceof Stack s)rows.add(s.getStack().getHoverName().getString()+" × "+s.getCount());
            else if(request.getRequest() instanceof Pickup)rows.add("等待快递员取件");
            else rows.add(request.getShortDisplayString().getString());
        }
        return "小屋请求 "+all.size()+" 项 · "+String.join("、",rows)+(all.size()>4?" …":"");
    }

    private static String network(IColony c){
        if(c==null)return "待建城";
        var warehouses=c.getServerBuildingManager().getWareHouses().stream()
            .filter(b->b.isBuilt()&&b.getBuildingLevel()>0&&!b.isDeconstructed()).toList();
        int hired=0,onMap=0;
        for(var person:c.getCitizenManager().getCitizens()){
            if(person.getJob() instanceof JobDeliveryman courier&&warehouses.contains(courier.findWareHouse())){
                hired++;
                if(!person.isPaused()&&!person.isAsleep()&&person.getEntity().isPresent())onMap++;
            }
        }
        return "已建仓库 "+warehouses.size()+" · 已分仓快递员 "+hired+" · 在场清醒 "+onMap;
    }

    static void overview(ServerPlayer p,Panel ui,IColony c){
        ui.info(Items.CHEST,"原生仓储与配送",network(c)+"\n先建原生仓库和快递员小屋并指派人员。建筑工通过原生材料请求领货。\n在 D03 的工单详情核对设备、工棚与配送。");
    }

    private static final String KEY="RealmD03Route";
    private static final String SEAL="RealmD03Port";
    private static final String BILL="手动合成派驻工棚。首排 3 木板，中排圆石、铁锭、圆石，底排圆石、工作台、圆石。";
    static BlockPos desk(BlockPos center){return center.offset(-8,0,2);}
    private static BlockPos mill(BlockPos pos){return pos.offset(8,0,-2);}
    private static boolean live(IColony c,ServerLevel w,BlockPos pos){
        return c!=null&&c.getWorld()==w&&c.isActive()&&w.isPositionEntityTicking(pos)
            &&w.hasChunkAt(pos)&&IColonyManager.getInstance().getColonyByPosFromWorld(w,pos)==c;
    }
    private static NativeOffice.Marker marker(ServerLevel w,BlockPos pos){
        return w.hasChunkAt(pos)&&w.getBlockEntity(pos) instanceof NativeOffice.Marker m
            &&!m.isRemoved()&&m.getBlockState().is(NativeOffice.BLOCK.get())?m:null;
    }
    private static boolean own(CompoundTag route,IColony c){
        return route.hasUUID("Owner")&&route.hasUUID("Serial")&&route.getInt("Colony")==c.getID()
            &&route.getUUID("Owner").equals(c.getPermissions().getOwner());
    }
    private static boolean valid(CompoundTag route,BarrelBlockEntity barrel){
        var data=barrel.getPersistentData();
        return data.hasUUID(SEAL)&&route.hasUUID("Serial")&&data.getUUID(SEAL).equals(route.getUUID("Serial"));
    }
    private static boolean available(ServerLevel w,IColony c,BlockPos center){
        return live(c,w,desk(center))&&live(c,w,center)&&NativeDistrict.operationalMill(w,c,center);
    }
    // Refuse to transfer other inventories during a native pickup. Cobble belongs to
    // the current batch until the operator takes it. Carried items stay with the worker.
    static boolean reserved(NativeOffice.Post post){
        if(!(post.getColony().getWorld() instanceof ServerLevel w))return false;
        var m=marker(w,post.getPosition());
        return m!=null&&m.getPersistentData().contains(KEY);
    }
    private static NativeOffice.Post post(IColony c,BlockPos pos){
        return c.getServerBuildingManager().getBuilding(pos) instanceof NativeOffice.Post b
            &&b.getColony()==c&&b.isBuilt()&&b.getBuildingLevel()>0&&!b.isDeconstructed()?b:null;
    }
    private static String sign(ServerPlayer p,IColony c,BlockPos root){
        var w=p.serverLevel();BlockPos pos=desk(root);
        var m=marker(w,pos);
        if(m==null||NativeStaff.authorized(p,pos)!=c||!available(w,c,root)
            ||!c.getPermissions().hasPermission(p,Action.PLACE_HUTS)||!Frontier.allowed(p,pos))
            return "请站在本国工棚旁并确认 D03 原生设备已验收";
        if(m.getPersistentData().contains(KEY))return "工棚已登记线路";
        if(!(w.getBlockEntity(NativeMill.input(root)) instanceof BarrelBlockEntity in)
            ||!(w.getBlockEntity(NativeMill.output(root)) instanceof BarrelBlockEntity out)
            ||!in.canOpen(p)||!out.canOpen(p)||!Frontier.allowed(p,in.getBlockPos())||!Frontier.allowed(p,out.getBlockPos()))
            return "请核对两个木桶和使用权限";
        var b=post(c,pos);
        if(b==null)b=NativeOffice.initialize(w,c,m);
        if(b==null||b!=post(c,pos))return "未能登记原生工棚";
        var storage=m.getItemHandlerCap((net.minecraft.core.Direction)null);
        if(storage==null||!compatible(storage,Items.COBBLESTONE)||b.getContainers().stream().anyMatch(at->!at.equals(pos)))
            return "请清空工棚与附属库存，仅保留普通圆石";
        var slot=b.getModule(NativeOffice.SLOT);
        if(!slot.getAssignedCitizen().isEmpty()||slot.isFull()||!pending(c,b).isEmpty())
            return "工棚已有工作或请求，请先结清";
        ICitizenData worker=c.getCitizenManager().getCitizens().stream()
            .filter(a->a.getColony()==c&&NativeStaff.eligible(a,w,pos))
            .min(Comparator.comparingInt(ICitizenData::getId)).orElse(null);
        if(worker==null||!slot.assignCitizen(worker))return "工棚 32 格内需要清醒、健康的待业成年人";
        if(!(worker.getJob() instanceof NativeOperator job)||job.getWorkModule()!=slot||job.ticket!=null){
            slot.removeCitizen(worker);return "人手变动，未能指派工人";
        }
        var tag=new CompoundTag();
        tag.putUUID("Owner",p.getUUID());tag.putUUID("Serial",UUID.randomUUID());
        tag.putInt("Colony",c.getID());tag.putInt("Worker",worker.getId());
        m.getPersistentData().put(KEY,tag);
        for(var box:List.of(in,out)){
            box.getPersistentData().putUUID(SEAL,tag.getUUID("Serial"));box.setChanged();
        }
        m.setChanged();b.markDirty();
        return "已由 "+worker.getName()+" 操作 D03，真实库存随班次运送";
    }
    private static void toggle(ServerPlayer p,IColony c,NativeOffice.Marker m,UUID serial,boolean release,boolean pause){
        var w=p.serverLevel();var pos=m.getBlockPos();
        if(marker(w,pos)!=m||NativeStaff.authorized(p,pos)!=c)return;
        var state=m.getPersistentData().getCompound(KEY);
        if(!own(state,c)||!serial.equals(state.getUUID("Serial")))return;
        var b=post(c,pos);
        if(b==null)return;
        if(!release){
            state.putBoolean("Pause",pause);m.setChanged();
            City.say(p,pause?"暂停新批次，已领物料和在途订单继续交接":"恢复开工");open(p,c,pos);return;
        }
        if(!pending(c,b).isEmpty()){
            City.say(p,"等原生快递结单后再解除，缺料请求可在殖民地内处理");return;
        }
        var worker=c.getCitizenManager().getCivilian(state.getInt("Worker"));
        if(worker!=null&&worker.getJob() instanceof NativeOperator job&&job.getWorkBuilding()==b){
            if(job.ticket!=null||!NativeStaff.release(b,worker)){City.say(p,"工棚雇员已变动");return;}
        }
        m.getPersistentData().remove(KEY);m.setChanged();
        for(var at:List.of(NativeMill.input(mill(pos)),NativeMill.output(mill(pos)))){
            if(w.hasChunkAt(at)&&w.getBlockEntity(at) instanceof BarrelBlockEntity box&&valid(state,box)){
                box.getPersistentData().remove(SEAL);box.setChanged();
            }
        }
        City.say(p,"已解除，工棚与居民背包仍保留原有物品。");open(p,c,pos);
    }
    static void controls(ServerPlayer p,Panel ui,IColony c,BlockPos center){
        if(c==null)return;
        BlockPos pos=desk(center);
        ui.add(NativeOffice.BLOCK.get(),"D03 · 仓库与快递员",network(c)+"\n工棚放在 "+pos.toShortString()+"。留出西门通路。\n"+BILL,
            q->open(q,c,pos));
    }

    static boolean handles(ServerLevel w,IColony c,NativeOffice.Marker m){
        return m.getPersistentData().contains(KEY)||available(w,c,mill(m.getBlockPos()));
    }
    static void open(ServerPlayer p,IColony c,BlockPos pos){
        Panel.open(p,"磨坊 · 原生配送",(q,ui)->{
            var w=q.serverLevel();var center=mill(pos);
            if(!q.getUUID().equals(c.getPermissions().getOwner())||c.getWorld()!=w)return;
            var m=marker(w,pos);
            ui.info(Items.CHEST,"中央仓与快递员",network(c)+"\n先建原生仓库和快递员小屋并分仓，仓内备普通圆石。操作员把砂砾交回工棚后，等待快递员收走。");
            ui.info(NativeOffice.BLOCK.get(),"工棚 · "+pos.toShortString(),BILL+"\n西门留通路，工棚需在本殖民地内。每批最多 8 个圆石。");
            if(m==null){ui.info(Items.BARRIER,"请先实地放置工棚","站到上述位置附近，放置派驻工棚后右键。");return;}
            if(NativeStaff.authorized(q,pos)!=c){
                ui.info(Items.BARRIER,"请靠近工棚","需有本国管理权限，站到工棚八格内。");return;
            }
            if(!m.getPersistentData().contains(KEY)){
                if(!available(w,c,center)){
                    ui.info(Items.BARRIER,"设备未验收或暂不可用",NativeMill.guide(w,center));return;
                }
                ui.add(Items.WRITABLE_BOOK,"登记工棚并指派一人","选择附近一名待业成年居民。工棚只存普通圆石和砂砾。\n工人会往返操作石磨，自动申请原料和送回成品。",s->{
                    City.say(s,sign(s,c,center));open(s,c,pos);
                });
                return;
            }
            var data=m.getPersistentData().getCompound(KEY);
            if(!own(data,c)){ui.info(Items.BARRIER,"旧领地登记","需由原领主核对");return;}
            var worker=c.getCitizenManager().getCivilian(data.getInt("Worker"));
            String status="工人不在岗";
            if(worker!=null&&worker.getJob() instanceof NativeOperator job&&job.getWorkBuilding()==post(c,pos)){
                status=worker.getName()+" · "+(w.getGameTime()-job.lastWork>60||job.lastWork<0?"等待到岗":job.freightStatus);
            }
            var handler=m.getItemHandlerCap((net.minecraft.core.Direction)null);
            String stock=handler==null?"工棚库存未就绪":"工棚实存 · 圆石 "+count(handler,Items.COBBLESTONE)+"，砂砾 "+count(handler,Items.GRAVEL);
            ui.info(Items.MINECART,status,stock+"\n"+requests(c,pos)+"\n累计投入圆石 "+data.getInt("Fed")+"，交工棚砂砾 "+data.getInt("Returned")+"。实际入仓请查原生仓库。");
            var id=data.getUUID("Serial");boolean paused=data.getBoolean("Pause");
            ui.add(Items.LEVER,paused?"恢复开工":"暂停新批次","已受理的配送和已领取的物品仍继续交接。",a->toggle(a,c,m,id,false,!paused));
            if(paused)ui.add(Items.SHEARS,"解除工棚与岗位","不拆设备和工棚。检查工人背包，有料请先等他交接。",a->toggle(a,c,m,id,true,true));
            ui.add(Items.CLOCK,"刷新状态","重新读取现场库存和原生请求。",a->open(a,c,pos));
        });
    }

    private static void idle(NativeOperator job,AbstractEntityCitizen worker,String why){
        job.freightStatus=why;
        job.getCitizen().setWorking(false);
        job.getCitizen().setJobStatus(JobStatus.IDLE);
        worker.getNavigation().stop();
    }
    private static boolean readyCourier(IColony c){
        for(var person:c.getCitizenManager().getCitizens()){
            if(person.isPaused()||!(person.getJob() instanceof JobDeliveryman courier))continue;
            var warehouse=courier.findWareHouse();
            if(warehouse!=null&&warehouse.isBuilt()&&warehouse.getBuildingLevel()>0&&!warehouse.isDeconstructed())return true;
        }
        return false;
    }
    private static void issue(ServerLevel w,NativeOffice.Post b,NativeOffice.Marker m,CompoundTag tag,
                              NativeOperator job,IItemHandler store,boolean pickup){
        long now=w.getGameTime();
        tag.putLong("Next",now+200);m.setChanged();
        if(pickup){
            // Use the exact same pathway as the "call courier" button. The first
            // argument is a pickup scheduling weight, not an amount to mint.
            boolean filed=b.createPickupRequest(64,true);
            job.freightStatus=filed?"已叫快递员取砂砾":"已有取件请求";
        }else{
            if(!hasRoom(store,Items.COBBLESTONE,BATCH)){
                job.freightStatus="工棚没有空位";return;
            }
            b.createRequest(new Stack(new ItemStack(Items.COBBLESTONE),BATCH,1),true);
            job.freightStatus="已申请圆石 · 等待配送";
        }
    }

    /** Invoked only by the registered native job's WORKING tick, never a town-wide production loop. */
    static boolean work(ServerLevel w,NativeOperator job,AbstractEntityCitizen worker){
        if(!(job.getWorkBuilding() instanceof NativeOffice.Post b))return false;
        var pos=b.getPosition();var m=marker(w,pos);
        if(m==null||!m.getPersistentData().contains(KEY))return false;
        var state=m.getPersistentData().getCompound(KEY);
        var c=b.getColony();var a=job.getCitizen();
        long now=w.getGameTime();
        if(job.lastWork>=0&&now>=job.lastWork&&now-job.lastWork<4)return true;
        job.lastWork=now;
        var root=mill(pos);
        if(!own(state,c)||!available(w,c,root)||post(c,pos)!=b||!b.getModule(NativeOffice.SLOT).hasAssignedCitizen(a)
            ||a.getEntity().orElse(null)!=worker||a.getId()!=state.getInt("Worker")||a.isChild()||a.isPaused()||a.isAsleep()
            ||worker.isSleeping()||!worker.isAlive()||worker.isPassenger()||a.getCitizenDiseaseHandler().isSick()||a.getCitizenDiseaseHandler().isHurt()){
            idle(job,worker,"请检查人员、设备或工单");return true;
        }
        var owner=w.getServer().getPlayerList().getPlayer(state.getUUID("Owner"));
        if(owner==null||owner.serverLevel()!=w||!c.getPermissions().hasPermission(owner,Action.MANAGE_HUTS)){
            idle(job,worker,"等领主回到主世界");return true;
        }
        var store=m.getItemHandlerCap((net.minecraft.core.Direction)null);
        var stone=NativeMill.stone(root);
        if(store==null||b.getContainers().stream().anyMatch(at->!at.equals(pos))
            ||!(w.getBlockEntity(NativeMill.input(root)) instanceof BarrelBlockEntity input)
            ||!(w.getBlockEntity(NativeMill.output(root)) instanceof BarrelBlockEntity output)
            ||!valid(state,input)||!valid(state,output)
            ||!(w.getBlockEntity(stone) instanceof MillstoneBlockEntity press)
            ||!(w.getBlockEntity(stone.above()) instanceof HopperBlockEntity top)
            ||!(w.getBlockEntity(stone.below()) instanceof HopperBlockEntity bottom)
            ||!(w.getBlockEntity(NativeMill.crank(root)) instanceof HandCrankBlockEntity crank)){
            idle(job,worker,"收发点已变，请检查设备并重新登记");return true;
        }
        var hand=a.getInventory();
        var in=new InvWrapper(input);var out=new InvWrapper(output);
        if(!compatible(in,Items.COBBLESTONE)||!compatible(new InvWrapper(top),Items.COBBLESTONE)
            ||!compatible(press.inputInv,Items.COBBLESTONE)||!compatible(out,Items.GRAVEL)
            ||!compatible(new InvWrapper(bottom),Items.GRAVEL)||!compatible(press.outputInv,Items.GRAVEL)){
            idle(job,worker,"石磨专线里有其他物品");return true;
        }
        int raw=count(store,Items.COBBLESTONE),product=count(store,Items.GRAVEL);
        int feeding=count(hand,Items.COBBLESTONE),returning=count(hand,Items.GRAVEL);
        int loaded=state.getInt("Load"),finished=state.getInt("Result");
        if(feeding!=loaded||returning!=finished){
            idle(job,worker,"工人背包和领取记录不一致，暂停并核对");return true;
        }
        boolean busy=!input.isEmpty()||!output.isEmpty()&&output.countItem(Items.GRAVEL)>=BATCH
            ||!top.isEmpty()||!bottom.isEmpty()||!press.inputInv.getStackInSlot(0).isEmpty()||!press.outputInv.getStackInSlot(0).isEmpty();
        boolean cooled=now>=state.getLong("Next");
        boolean needsTrip=raw==0&&feeding==0&&returning==0&&!busy&&output.isEmpty();
        boolean ordered=needsTrip&&(!pending(c,b).isEmpty()||b.getOpenRequestsByRequestableType().values().stream().anyMatch(ids->!ids.isEmpty()));
        boolean network=needsTrip&&cooled&&!ordered&&readyCourier(c);
        var task=next(feeding,returning,raw,product,busy,output.countItem(Items.GRAVEL),ordered,!state.getBoolean("Pause"),network,cooled);
        if(task==Task.WAIT){
            idle(job,worker,state.getBoolean("Pause")?"已暂停":ordered?"在途或缺料，请查原生请求":!cooled?"等待交接":"缺在岗快递员或仓库");return true;
        }
        a.setWorking(true);a.setJobStatus(JobStatus.WORKING);
        boolean atDesk=task==Task.REQUEST||task==Task.PICKUP||task==Task.LOAD||task==Task.DROP;
        var target=switch(task){
            case TURN->NativeMill.crank(root);
            case COLLECT->output.getBlockPos();
            case FEED->input.getBlockPos();
            default->pos;
        };
        double dx=worker.getX()-target.getX()-.5,dz=worker.getZ()-target.getZ()-.5;
        if(dx*dx+dz*dz>5||Math.abs(worker.getEyeY()-target.getY()-.5)>3){
            job.freightStatus=atDesk?"前往工棚":"前往石磨";
            if(now>=job.nextMove){
                var stand=atDesk?pos.north(2):root.offset(2,1,-1);
                worker.getNavigation().moveTo(stand.getX()+.5,stand.getY(),stand.getZ()+.5,1);
                job.nextMove=now+28;
            }
            return true;
        }
        worker.getNavigation().stop();
        worker.getLookControl().setLookAt(target.getX()+.5,target.getY()+.5,target.getZ()+.5);
        if(task==Task.REQUEST||task==Task.PICKUP){
            issue(w,b,m,state,job,store,task==Task.PICKUP);return true;
        }
        if(task==Task.TURN){
            if(!press.inputInv.getStackInSlot(0).isEmpty()&&hasRoom(out,Items.GRAVEL,1)){
                crank.turn(false);worker.swing(InteractionHand.MAIN_HAND);job.freightStatus="正在手摇石磨";
            }else job.freightStatus="检查漏斗、出料和堵塞";
            return true;
        }
        if(task==Task.FEED&&!input.canOpen(owner)||task==Task.COLLECT&&!output.canOpen(owner)){
            idle(job,worker,"请核对木桶的锁");return true;
        }
        java.util.function.Consumer<ItemStack> drop=s->Containers.dropItemStack(w,worker.getX(),worker.getY(),worker.getZ(),s);
        int n=switch(task){
            case LOAD->carry(store,hand,Items.COBBLESTONE,BATCH,drop);
            case FEED->carry(hand,in,Items.COBBLESTONE,loaded,drop);
            case COLLECT->carry(out,hand,Items.GRAVEL,BATCH,drop);
            case DROP->carry(hand,store,Items.GRAVEL,finished,drop);
            default->0;
        };
        if(n==0){job.freightStatus="目的库存无空位";return true;}
        switch(task){
            case LOAD->state.putInt("Load",n);
            case FEED->{state.putInt("Load",loaded-n);state.putInt("Fed",state.getInt("Fed")+n);}
            case COLLECT->state.putInt("Result",n);
            case DROP->{state.putInt("Result",finished-n);state.putInt("Returned",state.getInt("Returned")+n);}
            default->{}
        }
        worker.swing(InteractionHand.MAIN_HAND);
        job.freightStatus="交接 "+n+" 件";
        m.setChanged();b.markDirty();a.markDirty(0);return true;
    }
}
