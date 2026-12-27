package dev.realm.frontier.city;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltBlock;
import dev.realm.frontier.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import static dev.realm.frontier.city.PlantMachines.*;
import static dev.realm.frontier.city.TownBook.*;

/** One line, two lots. This controller has no recipe, item transfer or production tick.
 * It commissions the native filters once and couples the motor to the staffing switch. */
final class IronWorks {
    private static final String TUNED="CommissionedFoundry";
    private static final String OFF="FoundryBrake";
    private static final class Machine {
        static final Map<BlockPos,BlockState> DRIVE=IronDrive.layout();
        static final Map<BlockPos,BlockState> ROUTE=IronRoute.layout();
        static final Set<BlockPos> KEEP=clearance();
        private static Set<BlockPos> clearance(){
            var keep=new HashSet<>(DRIVE.keySet());
            ROUTE.forEach((b,s)->{
                if(!keep.add(b))throw new IllegalStateException("overlap "+b);
            });
            ROUTE.forEach((b,s)->{
                if(s.getBlock() instanceof BeltBlock||AllBlocks.DEPOT.has(s)||AllBlocks.BASIN.has(s)){
                    keep.add(b.above());
                    if(s.getBlock() instanceof BeltBlock)keep.add(b.above(2));
                }
            });
            for(int z=-4;z<=-2;z++)keep.add(new BlockPos(11,10,z));
            for(int y=2;y<=5;y++)for(int z=7;z<=8;z++)keep.add(new BlockPos(9,y,z));
            keep.add(new BlockPos(19,7,-3));keep.add(new BlockPos(6,5,5));
            return keep;
        }
    }
    static Map<Item,Integer> cost(int stage){
        var costs=new LinkedHashMap<Item,Integer>();
        // Same material bundles as other town architecture. Every machine is charged separately.
        if(stage==1){costs.put(Items.COBBLESTONE,576);costs.put(Items.STONE_BRICKS,128);costs.put(Items.SPRUCE_LOG,96);}
        if(stage==2){costs.put(Items.SPRUCE_PLANKS,192);costs.put(Items.BRICKS,128);costs.put(Items.GLASS,64);}
        if(stage==3){costs.put(Items.COPPER_INGOT,64);costs.put(Items.DEEPSLATE,96);costs.put(Items.LANTERN,12);}
        if(stage>=2){
            var plan=new PlantMachines.Plan(new LinkedHashMap<>(),costs,stage);
            (stage==2?Machine.DRIVE:Machine.ROUTE).forEach((b,s)->{
                if(AllBlocks.BRASS_BELT_FUNNEL.has(s))costs.merge(AllBlocks.BRASS_FUNNEL.asItem(),1,Integer::sum);
                else plan.add(stage,b.getX(),b.getY(),b.getZ(),s);
            });
        }
        return Collections.unmodifiableMap(costs);
    }
    private static final Map<Integer,Works.Design> plans=new HashMap<>();
    static Works.Design model(int stage){
        return plans.computeIfAbsent(stage,s->{
            var out=new LinkedHashMap<BlockPos,BlockState>();
            shell(stage).entrySet().stream().sorted(Comparator.comparingInt(e->e.getKey().getY()))
                .filter(e->!Machine.KEEP.contains(e.getKey())).forEach(e->out.put(e.getKey(),e.getValue()));
            if(stage>=2)out.putAll(Machine.DRIVE);
            if(stage==3)out.putAll(Machine.ROUTE);
            return new Works.Design(Collections.unmodifiableMap(out),cost(stage),stage==3?Items.BUCKET:null);
        });
    }
    private static Map<BlockPos,BlockState> shell(int stage){return IronHall.shell(stage);}
    static Works.Design design(Town t,int tile,Plot lot,int stage){
        var m=model(stage);
        var rot=Rotation.values()[lot.quarterTurns];
        var origin=t.origin(tile).above(lot.rise);
        Map<BlockPos,BlockState> result=new LinkedHashMap<>();
        m.blocks().forEach((b,state)->result.put(origin.offset(b.rotate(rot)),PlantBuilding.orient(state,rot)));
        return new Works.Design(Collections.unmodifiableMap(result),m.cost(),m.refund());
    }
    static boolean aligned(BlockState target,BlockState actual){
        if(target.getBlock()!=actual.getBlock())return false;
        if(AllBlocks.BASIN.has(target)||AllBlocks.CHUTE.has(target))return true;
        return PlantBuilding.aligned(target,actual);
    }
    private static final int[][] FILTERS={{19,2,7},{19,5,-3},{18,7,-3},{11,9,-2},{11,8,-3},{-6,10,4},{6,4,4}};
    static boolean commissioned(ServerLevel w,Town t,int i){
        if(!(w.getBlockEntity(input(t,i)) instanceof BarrelBlockEntity b&&b.getPersistentData().getBoolean(TUNED)))return false;
        for(var a:FILTERS){
            var part=w.getBlockEntity(at(t,i,a[0],a[1],a[2]));
            if(part==null||!part.getPersistentData().getBoolean(TUNED))return false;
        }
        return true;
    }
    static boolean calibrate(ServerLevel w,Town t,int i){
        var b=PlantLogistics.barrel(w,t,input(t,i));
        if(b==null||!IronRoute.tune(w,t,i))return false;
        for(var a:FILTERS){
            var part=w.getBlockEntity(at(t,i,a[0],a[1],a[2]));
            if(part==null)return false;
            part.getPersistentData().putBoolean(TUNED,true);part.setChanged();
        }
        b.getPersistentData().putBoolean(TUNED,true);b.setChanged();return true;
    }
    static void disengage(ServerLevel w,Town t,int i){
        var pos=drive(t,i);
        if(w.hasChunkAt(pos)&&w.getBlockEntity(pos) instanceof MotorEntity motor)motor.permitFoundry(t.owner,false);
    }
    static void checkDrive(ServerLevel w,Town t,int i,long now){
        if(!PlantBuilding.loaded(w,t,i,t.plots.get(i),3)){disengage(w,t,i);return;}
        if(!(w.getBlockEntity(drive(t,i)) instanceof MotorEntity m))return;
        var box=PlantLogistics.barrel(w,t,input(t,i));
        boolean allow=box!=null&&PlantBuilding.working(w,t,i);
        if(allow&&!commissioned(w,t,i))allow=now%20==0&&calibrate(w,t,i);
        m.permitFoundry(t.owner,allow&&!box.getPersistentData().getBoolean(OFF)&&NativeStaff.ready(w,t,i));
    }
    static void panel(ServerPlayer p,Panel ui,Town t,int i){
        var w=p.serverLevel();
        var box=PlantLogistics.barrel(w,t,input(t,i));var out=PlantLogistics.barrel(w,t,output(t,i));
        var waste=PlantLogistics.barrel(w,t,at(t,i,11,2,-2));
        if(box==null||out==null||waste==null||!PlantBuilding.working(w,t,i)){
            ui.info(Items.BARRIER,"检查厂房和工位","请靠近铁工场，检查传动、输送带及三处木桶。");return;
        }
        var pos=drive(t,i);
        var data=box.getPersistentData();
        ui.info(Items.COBBLESTONE,"圆石 · "+Works.stock(box,Items.COBBLESTONE),"进料斗 "+box.getBlockPos().toShortString()+"\n提升带送往左塔。石磨每攒满 8 份砂砾发一批，水洗概率出铁或燧石。");
        ui.info(Items.IRON_INGOT,"铁板 · "+Works.stock(out,Plant.item("create:iron_sheet")),"成品出口 "+out.getBlockPos().toShortString()+"\n燧石桶 "+waste.getBlockPos().toShortString()+" · "+Works.stock(waste,Items.FLINT)+" 件。\n未满九粒时压盆继续等料，满仓请清理。");
        ui.add(Frontier.CRYSTAL.get(),"传动 · "+rpm(w,t,i)+" RPM","装入背包中的正转晶核，建议 32 RPM。主机四倍增速，两侧各减半。空手右击主机可取回。\n"+pos.toShortString(),
            City.act(t,true,q->{
                if(!w.mayInteract(q,pos)||!PlantBuilding.working(w,t,i)||!(w.getBlockEntity(pos) instanceof MotorEntity m))return;
                for(var stack:q.getInventory().items)if(stack.is(Frontier.CRYSTAL.get())&&m.turbine(t.owner,stack,4)){
                    q.getInventory().setChanged();Factories.detail(q,t,i);return;
                }
                City.say(q,"检查晶核转向、主机占用与动力接入。");
            }));
        ui.add(Items.LEVER,data.getBoolean(OFF)?"接通动力":"切断动力","主轴停转后，已在溜槽内的物料仍可能下落。",City.act(t,true,q->{
            if(!w.mayInteract(q,pos)||PlantLogistics.barrel(w,t,input(t,i))!=box)return;
            data.putBoolean(OFF,!data.getBoolean(OFF));box.setChanged();
            // Apply the clutch before drawing the new RPM, including the first frame after a click.
            checkDrive(w,t,i,w.getGameTime());Factories.detail(q,t,i);
        }));
        ui.add(Items.COMPARATOR,commissioned(w,t,i)?"重设分选器":"等待校准","重新设置原料、砂砾、铁粒、燧石与铁板的筛选条件。",City.act(t,true,q->{
            if(!w.mayInteract(q,pos)||PlantLogistics.barrel(w,t,input(t,i))!=box||!PlantBuilding.working(w,t,i))return;
            City.say(q,calibrate(w,t,i)?"分选器已校准。":"请检查溜槽、压盆与黄铜漏斗。");
        }));
        NativeStaff.controls(p,ui,t,i);
    }
}
