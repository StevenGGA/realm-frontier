package dev.realm.frontier.fleet;

import dev.realm.frontier.boiler.ArcaneHeating;
import dev.ryanhcode.sable.Sable;
import dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlockEntity;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** The small wiring manifest is compared byte-for-byte with the NBT generator's output in FreighterTest.
 * It contains only hull-relative positions. No broadcast channels, absolute world coordinates or ship IDs. */
record FreightRig(String title,BlockPos helm,BlockPos assembler,FleetPlans.Size size,int draftLimit,
                  List<BlockPos> heaters,List<BlockPos> docks,List<Port> ports) {
    record Port(BlockPos pos,Direction face,TelegraphOrder.Drive drive,TelegraphOrder.Action action,boolean inverted){}
    private static class Manifest {
        static final List<FreightRig> ALL=List.of(read("lu_jiang","鹭江号"),read("han_yue","瀚岳号"));
    }
    static List<FreightRig> all(){return Manifest.ALL;}
    private static BlockPos xyz(String[] row,int i){
        return new BlockPos(Integer.parseInt(row[i]),Integer.parseInt(row[i+1]),Integer.parseInt(row[i+2]));
    }
    static FreightRig read(String file,String title){
        var in=FreightRig.class.getResourceAsStream("/shipping/"+file+".csv");
        if(in==null)throw new IllegalStateException("Missing wiring diagram "+file);
        try(var reader=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8))){
            var first=reader.readLine().split(",");
            var bounds=xyz(first,0);
            var heaters=new ArrayList<BlockPos>();
            var docks=new ArrayList<BlockPos>();
            var ports=new ArrayList<Port>();
            for(String line;(line=reader.readLine())!=null;){
                var row=line.split(",");
                if(row[0].equals("heater"))heaters.add(xyz(row,1));
                else if(row[0].equals("dock"))docks.add(xyz(row,1));
                else if(row[0].equals("port"))ports.add(new Port(xyz(row,1),Objects.requireNonNull(Direction.byName(row[4])),
                    TelegraphOrder.Drive.valueOf(row[5]),TelegraphOrder.Action.valueOf(row[6]),Boolean.parseBoolean(row[7])));
                else throw new IOException("unknown station "+line);
            }
            if(docks.size()!=2||docks.get(0).equals(docks.get(1))||heaters.size()<2||ports.size()<8||ports.stream().map(Port::pos).distinct().count()!=ports.size())
                throw new IOException("incomplete wiring "+file);
            return new FreightRig(title,xyz(first,3),xyz(first,6),new FleetPlans.Size(bounds.getX(),bounds.getZ(),bounds.getY()),
                Integer.parseInt(first[9]),List.copyOf(heaters),List.copyOf(docks),List.copyOf(ports));
        }catch(IOException err){throw new UncheckedIOException(err);}
    }

    boolean matches(ServerLevel w,BlockPos origin){
        var bridge=origin.offset(helm);
        var ship=Sable.HELPER.getContaining(w,bridge);
        if(ship==null)return false;
        for(var at:new BlockPos[]{origin,bridge,bridge.east(),bridge.east(2),origin.offset(assembler)})
            if(!w.hasChunkAt(at)||Sable.HELPER.getContaining(w,at)!=ship)return false;
        return w.getBlockState(bridge).is(Blocks.LECTERN)&&w.getBlockState(bridge.east()).is(Blocks.LEVER)
            &&w.getBlockEntity(bridge.east(2)) instanceof dev.simulated_team.simulated.content.blocks.nav_table.NavTableBlockEntity
            &&BuiltInRegistries.BLOCK.getKey(w.getBlockState(origin.offset(assembler)).getBlock()).toString().equals("simulated:physics_assembler")
            &&!w.isEmptyBlock(origin);
    }
    boolean automatic(ServerLevel w,BlockPos bridge){
        var s=w.getBlockState(bridge.east());
        return s.is(Blocks.LEVER)&&s.getValue(BlockStateProperties.POWERED);
    }
    int seconds(ServerLevel w,BlockPos origin){
        int min=Integer.MAX_VALUE;
        for(var p:heaters)min=Math.min(min,ArcaneHeating.seconds(w,origin.offset(p)));
        return min;
    }
    /** A physical mooring constraint must never fight the propellers. */
    String docking(ServerLevel w,BlockPos origin){
        var ship=Sable.HELPER.getContaining(w,origin.offset(helm));
        for(var off:docks){
            var p=origin.offset(off);
            String side=off.getX()<0?"左舷":"右舷";
            if(ship==null||!w.hasChunkAt(p)||Sable.HELPER.getContaining(w,p)!=ship
                ||!(w.getBlockEntity(p) instanceof DockingConnectorBlockEntity dock)||dock.isRemoved())
                return side+"对接器缺失或未加载";
            if(dock.isLocked()||dock.hasOtherConnector())return side+"已系泊 · 锁好红杆，关闭青杆离港";
            if(dock.powered||!dock.isRetracted()||w.hasNeighborSignal(p))return side+"对接器未收回";
        }
        return null;
    }
    boolean connected(ServerLevel w,BlockPos origin){return order(w,origin,null);}
    /** Validate all recipients before actuating any. Missing hardware cannot fall through to force drive. */
    boolean order(ServerLevel w,BlockPos origin,TelegraphOrder request){
        var ship=Sable.HELPER.getContaining(w,origin.offset(helm));
        if(ship==null)return false;
        var receivers=new EngineTelegraph.Receiver[ports.size()];
        boolean ready=true;
        for(int i=0;i<ports.size();i++){
            Port port=ports.get(i);
            var p=origin.offset(port.pos);
            var target=p.relative(port.face);
            if(!w.hasChunkAt(p)||Sable.HELPER.getContaining(w,p)!=ship
                ||!(w.getBlockEntity(p) instanceof EngineTelegraph.Receiver r)||r.isRemoved()
                ||r.getBlockState().getValue(EngineTelegraph.FACING)!=port.face
                ||EngineTelegraph.idle(r.getBlockState())!=TelegraphOrder.NEUTRAL.signal(port.drive,port.action,port.inverted)){
                ready=false;continue;
            }
            receivers[i]=r;
            var expected=switch(port.action){
                case STOP -> "create:clutch";
                case REVERSE -> "create:gearshift";
                case SPEED -> "simulated:analog_transmission";
            };
            if(!w.hasChunkAt(target)||Sable.HELPER.getContaining(w,target)!=ship
                ||!BuiltInRegistries.BLOCK.getKey(w.getBlockState(target).getBlock()).toString().equals(expected))ready=false;
        }
        if(request==null)return ready;
        var demand=ready?request:TelegraphOrder.NEUTRAL;
        // Close clutches before reversing an idle drive. Engage only after speed and direction are set.
        for(int phase=0;phase<3;phase++)for(int i=0;i<ports.size();i++){
            Port p=ports.get(i);
            int signal=demand.signal(p.drive,p.action,p.inverted);
            int when=p.action==TelegraphOrder.Action.STOP?(signal==15?0:2):1;
            if(when==phase&&receivers[i]!=null)receivers[i].command(signal);
        }
        return ready;
    }
}
