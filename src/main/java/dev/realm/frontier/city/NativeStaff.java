package dev.realm.frontier.city;

import com.minecolonies.api.colony.*;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.entity.ai.JobStatus;
import com.minecolonies.api.entity.ai.statemachine.states.CitizenAIState;
import com.minecolonies.core.entity.citizen.EntityCitizen;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.crank.HandCrankBlockEntity;
import com.simibubi.create.content.kinetics.fan.EncasedFanBlockEntity;
import com.steven.realmcore.RealmSavedData;
import dev.realm.frontier.Panel;
import dev.realm.frontier.city.TownBook.Town;
import dev.realm.industry.WorkerBinding;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.bus.api.IEventBus;

/** Voluntary two-sided contract. The citizen belongs to MineColonies and is never added to Town.people. */
public final class NativeStaff {
    private NativeStaff(){}
    public static void register(IEventBus bus){NativeOffice.register(bus);}
    static final String KEY="RealmFactoryContract";
    private static final int RANGE=64;
    private static final Map<ServerPlayer,Offer> OFFERS=new WeakHashMap<>();
    private record Offer(UUID seal,int tile,BlockPos input,UUID nonce,long until){}
    record Ticket(UUID nonce,UUID seal,UUID owner,int tile,BlockPos input,BlockPos hut,int colony,int citizen) {
        CompoundTag write(){
            var d=new CompoundTag();
            d.putUUID("Contract",nonce);d.putUUID("Town",seal);d.putUUID("Owner",owner);
            d.putInt("Tile",tile);d.putInt("Colony",colony);d.putInt("Citizen",citizen);
            d.putLong("Desk",hut.asLong());d.putLong("In",input.asLong());
            return d;
        }
        static Ticket read(CompoundTag d){
            if(!d.hasUUID("Contract")||!d.hasUUID("Town")||!d.hasUUID("Owner")
                    ||!d.contains("Desk")||!d.contains("In")||!d.contains("Tile")
                    ||d.getInt("Colony")<=0||d.getInt("Citizen")<=0||!CivicRules.valid(d.getInt("Tile")))return null;
            return new Ticket(d.getUUID("Contract"),d.getUUID("Town"),d.getUUID("Owner"),d.getInt("Tile"),
                BlockPos.of(d.getLong("In")),BlockPos.of(d.getLong("Desk")),d.getInt("Colony"),d.getInt("Citizen"));
        }
    }

    static IColony authorized(ServerPlayer p,BlockPos pos){
        var w=p.serverLevel();
        if(w!=p.server.overworld()||!p.isAlive()||!p.mayBuild()||p.isSpectator()||p.isFakePlayer()
                ||!w.hasChunkAt(pos)||!w.getWorldBorder().isWithinBounds(pos)||!w.mayInteract(p,pos)
                ||p.distanceToSqr(pos.getCenter())>64)return null;
        var c=IColonyManager.getInstance().getColonyByPosFromWorld(w,pos);
        return c!=null&&c.getWorld()==w&&p.getUUID().equals(c.getPermissions().getOwner())
            &&c.getPermissions().hasPermission(p,Action.ACCESS_HUTS)
            &&c.getPermissions().hasPermission(p,Action.MANAGE_HUTS)?c:null;
    }

    private static IColony linked(ServerLevel w,UUID owner){
        var data=RealmSavedData.get(w.getServer());
        var binding=data.membership(owner).flatMap(m->data.kingdom(m.kingdomId()))
            .filter(k->k.founder().equals(owner)).flatMap(k->data.colonyBinding(k.firstTownId())).orElse(null);
        if(binding==null||binding.retired()||!binding.colony().dimension().equals(w.dimension().location().toString()))return null;
        var c=IColonyManager.getInstance().getColonyByWorld(binding.colony().colonyId(),w);
        if(c==null||c.getWorld()!=w||!owner.equals(c.getPermissions().getOwner())
                ||!c.getPermissions().hasPermission(c.getPermissions().getRank(owner),Action.MANAGE_HUTS))return null;
        var hall=c.getServerBuildingManager().getTownHall();
        var anchor=binding.townHall();
        return hall!=null&&hall.getPosition().equals(new BlockPos(anchor.x(),anchor.y(),anchor.z()))?c:null;
    }

    private static BarrelBlockEntity input(ServerLevel w,Town t,int i){
        var plot=t.plots.get(i);
        if(plot==null||plot.plant==null||plot.plant==Plant.POWER||plot.legacyPlant||!plot.built)return null;
        var pos=PlantMachines.input(t,i);
        return Works.free(w,pos)?PlantLogistics.barrel(w,t,pos):null;
    }

    static Town site(ServerLevel w,Ticket ticket){
        if(w!=w.getServer().overworld())return null;
        var t=TownBook.get(w.getServer()).towns.get(ticket.seal);
        if(t==null||!ticket.owner.equals(t.owner)||Works.depot(w,t)==null)return null;
        var b=input(w,t,ticket.tile);
        if(b==null||!b.getBlockPos().equals(ticket.input)
                ||!ticket.equals(Ticket.read(b.getPersistentData().getCompound(KEY))))return null;
        var drive=PlantMachines.drive(t,ticket.tile);
        return ticket.hut.distSqr(drive)<=RANGE*RANGE && Works.free(w,drive)?t:null;
    }

    static NativeOperator operator(ServerLevel w,Ticket ticket){
        if(!w.hasChunkAt(ticket.hut)||!w.isPositionEntityTicking(ticket.hut)
                ||!(w.getBlockEntity(ticket.hut) instanceof NativeOffice.Marker))return null;
        var c=linked(w,ticket.owner);
        if(c==null||!c.isActive()||c.getID()!=ticket.colony
                ||IColonyManager.getInstance().getColonyByPosFromWorld(w,ticket.hut)!=c)return null;
        if(!(c.getServerBuildingManager().getBuilding(ticket.hut) instanceof NativeOffice.Post hut)
                ||!hut.isBuilt()||hut.getBuildingLevel()<1||hut.getColony()!=c)return null;
        var person=c.getCitizenManager().getCivilian(ticket.citizen);
        if(person==null||person.getColony()!=c||person.isChild()||person.isAsleep()||person.isPaused()
                ||person.getCitizenDiseaseHandler().isSick()||person.getCitizenDiseaseHandler().isHurt()
                ||!(person.getJob() instanceof NativeOperator job)||!ticket.equals(job.ticket)
                ||job.getWorkBuilding()!=hut||job.getWorkModule()!=hut.getModule(NativeOffice.SLOT)
                ||!job.getWorkModule().hasAssignedCitizen(person))return null;
        var entity=person.getEntity().orElse(null);
        return entity!=null&&entity.level()==w&&entity.isAlive()&&!entity.isSleeping()&&!entity.isRemoved()
            &&!entity.isPassenger()&&w.isPositionEntityTicking(entity.blockPosition())?job:null;
    }

    private static boolean attending(ServerLevel w,Town t,Ticket ticket){
        if(site(w,ticket)!=t)return false;
        var job=operator(w,ticket);
        if(job==null||job.lastWork<0||job.lastWork>w.getGameTime()||w.getGameTime()-job.lastWork>20)return false;
        var citizen=job.getCitizen();
        return citizen.getEntity().orElse(null) instanceof EntityCitizen worker
            &&worker.getCitizenAI().getState()==CitizenAIState.WORKING&&citizen.isWorking()
            &&citizen.getJobStatus()==JobStatus.WORKING&&WorkerBinding.canReachPress(w,PlantMachines.drive(t,ticket.tile),worker);
    }

    /** Called on the server before each automatic batch. Only the physical crank supplies rotational force. */
    static boolean ready(ServerLevel w,Town t,int i){
        var b=input(w,t,i);
        if(b==null)return false;
        var data=b.getPersistentData();
        if(!data.contains(KEY))return true;
        var ticket=Ticket.read(data.getCompound(KEY));
        if(ticket==null||ticket.tile!=i||!attending(w,t,ticket))return false;
        var plot=t.plots.get(i);
        if(plot.stage==1){
            var spindle=PlantMachines.drive(t,i);
            if(!w.hasChunkAt(spindle)||!AllBlocks.HAND_CRANK.has(w.getBlockState(spindle))
                    ||!(w.getBlockEntity(spindle) instanceof HandCrankBlockEntity crank))return false;
            boolean reverse=plot.plant==Plant.WASH;
            if(reverse && crank.inUse>0 && w.getBlockEntity(PlantMachines.at(t,i,1,2,-2)) instanceof EncasedFanBlockEntity fan
                    && fan.getSpeed()!=0 && fan.getAirFlowDirection()!=null){
                reverse=fan.getAirFlowDirection()==fan.getAirflowOriginSide()?crank.backwards:!crank.backwards;
            }
            crank.turn(reverse);
        }
        return true;
    }

    static void controls(ServerPlayer p,Panel ui,Town t,int i){
        var w=p.serverLevel();
        var box=input(w,t,i);
        if(box==null)return;
        var data=box.getPersistentData();
        if(data.contains(KEY)){
            var ticket=Ticket.read(data.getCompound(KEY));
            String state=ticket==null?"登记损坏":attending(w,t,ticket)?"已到岗":"等待到岗";
            String where=ticket==null?"请由领主解除旧登记。":
                "殖民地 #"+ticket.colony+" · 居民 #"+ticket.citizen+" · 工棚 "+ticket.hut.toShortString();
            ui.info(Items.BELL,"殖民地派驻 · "+state,where+"\n白天上工。休息、病伤、路途阻塞或区块未加载时暂停新批次。检查派驻工棚和市政厅绑定。");
            ui.add(Items.SHEARS,"撤销派驻 · 恢复自由镇模式","由镇领主在进料桶八格内操作。工棚失联时可在工棚另行解雇。",
                City.act(t,true,q->{
                    var current=input(q.serverLevel(),t,i);
                    if(current!=box||!touch(q,current)||!data.contains(KEY)
                            ||!Objects.equals(ticket,Ticket.read(data.getCompound(KEY))))return;
                    if(ticket!=null&&ticket.seal.equals(t.seal)&&ticket.owner.equals(t.owner)
                            &&ticket.tile==i&&ticket.input.equals(box.getBlockPos())
                            &&q.serverLevel().hasChunkAt(ticket.hut)){
                        var c=IColonyManager.getInstance().getColonyByPosFromWorld(q.serverLevel(),ticket.hut);
                        if(c!=null&&c==linked(q.serverLevel(),q.getUUID())&&c.getID()==ticket.colony
                                &&c.getPermissions().hasPermission(q,Action.MANAGE_HUTS)
                                &&q.serverLevel().mayInteract(q,ticket.hut)
                                &&c.getServerBuildingManager().getBuilding(ticket.hut) instanceof NativeOffice.Post post){
                            var person=c.getCitizenManager().getCivilian(ticket.citizen);
                            if(person!=null&&person.getJob() instanceof NativeOperator job&&ticket.equals(job.ticket))
                                release(post,person);
                        }
                    }
                    data.remove(KEY);current.setChanged();
                    City.say(q,"已恢复自由镇模式。若原工棚失联，请回工棚解除旧岗位。");Factories.detail(q,t,i);
                }));
            return;
        }
        ui.add(NativeOffice.BLOCK.get(),"选作派驻工厂 · 可选",
            "领主靠近进料桶点击。十分钟内在自己已绑定的殖民地放置并右击派驻工棚，选待业成年人。工棚离主轴最多 64 格。"
            +"\n工棚配方从上到下为三木板、圆石铁锭圆石、圆石工作台圆石。"
            +"\n一级工人摇手柄，二级起仍需链网动力。派驻后须本人到岗才开新批次。未派驻保持原有模式。",
            City.act(t,true,q->{
                if(input(q.serverLevel(),t,i)!=box||!touch(q,box)||data.contains(KEY)
                        ||!PlantBuilding.working(q.serverLevel(),t,i))return;
                if(linked(q.serverLevel(),t.owner)==null){
                    City.say(q,"请先在王国页绑定自己拥有的原生市政厅。没有原生殖民地也可正常经营自由镇。");return;
                }
                var nonce=UUID.randomUUID();
                data.putUUID("RealmFactoryOffer",nonce);box.setChanged();
                OFFERS.put(q,new Offer(t.seal,i,box.getBlockPos(),nonce,q.serverLevel().getGameTime()+12000));
                q.closeContainer();
                City.say(q,"已选择"+t.name+" #"+(i+1)+"，十分钟内右击自己殖民地的派驻工棚。主轴 "+PlantMachines.drive(t,i).toShortString());
            }));
    }

    private static boolean touch(ServerPlayer p,BarrelBlockEntity box){
        if(box!=null&&p.distanceToSqr(box.getBlockPos().getCenter())<=64&&box.canOpen(p)
                &&p.serverLevel().mayInteract(p,box.getBlockPos()))return true;
        City.say(p,"请站到有权限的进料桶八格内。");return false;
    }

    static boolean release(NativeOffice.Post post,ICitizenData citizen){
        var slot=post.getModule(NativeOffice.SLOT);
        if(!(citizen.getJob() instanceof NativeOperator job)||job.getWorkModule()!=slot
                ||!slot.hasAssignedCitizen(citizen)||!slot.removeCitizen(citizen))return false;
        post.markDirty();
        return true;
    }

    static boolean eligible(ICitizenData person,ServerLevel w,BlockPos hut){
        if(person==null||person.isChild()||person.isPaused()||person.isAsleep()||person.getJob()!=null
                ||person.getCitizenDiseaseHandler().isSick()||person.getCitizenDiseaseHandler().isHurt())return false;
        var worker=person.getEntity().orElse(null);
        return worker!=null&&worker.isAlive()&&!worker.isRemoved()&&worker.level()==w&&!worker.isPassenger()
            &&worker.distanceToSqr(hut.getCenter())<=1024;
    }

    private static Town offered(ServerPlayer p,BlockPos hut,Offer offer){
        var w=p.serverLevel();
        if(offer==null||OFFERS.get(p)!=offer||offer.until<w.getGameTime())return null;
        var t=TownBook.get(p.server).towns.get(offer.seal);
        if(t==null||!t.owner.equals(p.getUUID())||Works.depot(w,t)==null)return null;
        var b=input(w,t,offer.tile);
        if(b==null||!b.getBlockPos().equals(offer.input)||!w.mayInteract(p,offer.input)||!b.canOpen(p)
                ||!b.getPersistentData().hasUUID("RealmFactoryOffer")
                ||!offer.nonce.equals(b.getPersistentData().getUUID("RealmFactoryOffer"))||b.getPersistentData().contains(KEY)
                ||!PlantBuilding.working(w,t,offer.tile))return null;
        var drive=PlantMachines.drive(t,offer.tile);
        return hut.distSqr(drive)<=RANGE*RANGE&&Works.free(w,drive)&&w.mayInteract(p,drive)?t:null;
    }

    private static boolean stillHere(ServerPlayer p,NativeOffice.Marker desk,IColony colony){
        var pos=desk.getBlockPos();
        return !desk.isRemoved()&&authorized(p,pos)==colony&&p.serverLevel().getBlockEntity(pos)==desk
            &&p.serverLevel().getBlockState(pos).is(NativeOffice.BLOCK.get());
    }

    private static void hire(ServerPlayer p,IColony colony,NativeOffice.Marker desk,NativeOffice.Post post,
                             Offer offer,ICitizenData citizen){
        var w=p.serverLevel();
        var pos=desk.getBlockPos();
        if(!stillHere(p,desk,colony)||linked(w,p.getUUID())!=colony||!colony.isActive()
                ||colony.getServerBuildingManager().getBuilding(pos)!=post||post.getColony()!=colony
                ||!post.isBuilt()||post.getBuildingLevel()<1||citizen.getColony()!=colony
                ||colony.getCitizenManager().getCivilian(citizen.getId())!=citizen||!eligible(citizen,w,pos)){
            City.say(p,"工棚、领地或居民状态有变化，请重新选择。");return;
        }
        Town t=offered(p,pos,offer);
        if(t==null){City.say(p,"选厂已过期、工厂失联或主轴太远，请回厂重新选择。");return;}
        var box=input(w,t,offer.tile);
        var slot=post.getModule(NativeOffice.SLOT);
        if(box==null||slot.isFull()||!slot.assignCitizen(citizen)){
            City.say(p,"派驻工棚已满或无法分配该居民。");return;
        }
        if(!(citizen.getJob() instanceof NativeOperator job)||job.getWorkModule()!=slot){
            slot.removeCitizen(citizen);City.say(p,"岗位登记未完成，请重新登记工棚。");return;
        }
        var ticket=new Ticket(offer.nonce,t.seal,t.owner,offer.tile,offer.input,pos,colony.getID(),citizen.getId());
        job.bind(ticket);
        box.getPersistentData().put(KEY,ticket.write());
        box.getPersistentData().remove("RealmFactoryOffer");
        box.setChanged();post.markDirty();OFFERS.remove(p);
        City.say(p,citizen.getName()+"已受聘，白天将步行前往"+t.name+" #"+(offer.tile+1)+"。");open(p,pos);
    }

    static void open(ServerPlayer p,BlockPos pos){
        var w=p.serverLevel();
        var c=authorized(p,pos);
        if(c==null||!(w.getBlockEntity(pos) instanceof NativeOffice.Marker desk)){
            City.say(p,"请在自己的殖民地内靠近工棚，需要工棚管理权。");return;
        }
        if(NativeFreight.handles(w,c,desk)){NativeFreight.open(p,c,pos);return;}
        Panel.open(p,"派驻工棚 · 殖民地 #"+c.getID(),(q,ui)->{
            if(!stillHere(q,desk,c)){ui.info(Items.BARRIER,"工棚不可用","请靠近原工棚并检查权限。");return;}
            var building=c.getServerBuildingManager().getBuilding(pos);
            if(building!=null&&!(building instanceof NativeOffice.Post)){
                ui.info(Items.BARRIER,"此处已有其他建筑","请另选位置。");return;
            }
            if(!(building instanceof NativeOffice.Post post)||!post.isBuilt()||post.getBuildingLevel()<1){
                ui.add(Items.WRITABLE_BOOK,"登记派驻工棚","一座工棚可派出一人。登记不会变更领地或自动招工。",actor->{
                    if(!stillHere(actor,desk,c))return;
                    if(NativeOffice.initialize(w,c,desk)==null){City.say(actor,"工棚登记失败，请检查领地和位置。");return;}
                    open(actor,pos);
                });
                return;
            }
            var assigned=post.getModule(NativeOffice.SLOT).getAssignedCitizen();
            if(!assigned.isEmpty()){
                var citizen=assigned.getFirst();
                var ticket=citizen.getJob() instanceof NativeOperator job?job.ticket:null;
                var town=ticket==null?null:site(w,ticket);
                String info=town==null?"工厂失联或暂无派驻，请检查区块。":
                    town.name+" #"+(ticket.tile+1)+" · "+(attending(w,town,ticket)?"已到岗":"等待到岗")
                        +"\n主轴 "+PlantMachines.drive(town,ticket.tile).toShortString();
                ui.info(Items.BELL,citizen.getName()+" · 派驻操作员",info+
                    "\n请保持通路、城镇和两端区块加载。白天工作，生病、进食、避险或休息时服从原生作息。");
                ui.add(Items.SHEARS,"解除岗位","同步解除在线工厂的派驻。失联工厂须由镇领主在进料桶旁另行撤销。",actor->{
                    if(!stillHere(actor,desk,c)||c.getServerBuildingManager().getBuilding(pos)!=post
                            ||!(citizen.getJob() instanceof NativeOperator job)||!Objects.equals(ticket,job.ticket))return;
                    var current=ticket==null?null:site(w,ticket);
                    if(!release(post,citizen)){City.say(actor,"岗位已变化，请重新检查。");return;}
                    if(current!=null&&current.owner.equals(actor.getUUID())&&ticket.hut.equals(pos)
                            &&ticket.colony==c.getID()&&ticket.citizen==citizen.getId()&&w.mayInteract(actor,ticket.input)){
                        var box=input(w,current,ticket.tile);
                        if(box!=null&&box.canOpen(actor)&&ticket.equals(Ticket.read(box.getPersistentData().getCompound(KEY)))){
                            box.getPersistentData().remove(KEY);box.setChanged();
                        }
                    }
                    City.say(actor,"已解除岗位，工人仍是原生殖民地居民。");open(actor,pos);
                });
                return;
            }
            if(linked(w,q.getUUID())!=c){
                ui.info(Items.BARRIER,"先绑定原生首城","领主手册 → 王国。需由同一人拥有首城、派驻工棚和自由镇。");return;
            }
            var offer=OFFERS.get(q);
            var town=offered(q,pos,offer);
            if(town==null){
                ui.info(Items.MAP,"请先在自由镇选厂","工厂详情 → 选作派驻工厂。十分钟内回这里。请选已完工、主轴在 64 格内的非动力厂。"
                    +"\n厂区须在殖民地外，沿途铺路，留出主轴手柄前的空位。");return;
            }
            ui.info(Items.SPYGLASS,town.name+" #"+(offer.tile+1)+" · "+town.plots.get(offer.tile).plant.title,
                "选择工棚 32 格内清醒健康的待业成年人。请确保去厂路上没有围墙或水沟，避免途经敌对区域。"
                +"\n派驻后须到岗才开新批次。一级可手摇，扩建后需接动力。");
            c.getCitizenManager().getCitizens().stream().filter(person->eligible(person,w,pos))
                .sorted(Comparator.comparingInt(ICitizenData::getId)).limit(Panel.MAX-1)
                .forEach(person->ui.add(Items.IRON_PICKAXE,person.getName()+" · #"+person.getId(),
                    "派驻至所选工厂。可随时在此解除岗位。",actor->hire(actor,c,desk,post,offer,person)));
        });
    }
}
