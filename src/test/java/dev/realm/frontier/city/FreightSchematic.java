package dev.realm.frontier.city;

import static dev.realm.frontier.city.FleetSchematic.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Build the machinery and its matching server wiring from the same local block coordinates. */
final class FreightSchematic {
    private FreightSchematic(){}
    private static void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static String xyz(BlockPos b){return b.getX()+","+b.getY()+","+b.getZ();}
    private static CompoundTag tag(String name){
        CompoundTag t=new CompoundTag();
        t.putString("id",name);
        return t;
    }

    static void writeShip(Map<BlockPos,CompoundTag> cells,CompoundTag sample,Path file,
                          SteamPlant.Layout plant,BlockPos helm,BlockPos assembler)throws Exception{
        var box=BoundingBox.encapsulatingPositions(cells.keySet()).orElseThrow();
        var origin=new BlockPos(box.minX(),box.minY(),box.minZ());
        var span=new BlockPos(box.getXSpan(),box.getYSpan(),box.getZSpan());
        var ext=new BlockPos(Math.max(-box.minX(),box.maxX()),box.maxY(),Math.max(-box.minZ(),box.maxZ()));
        var devices=new HashMap<BlockPos,CompoundTag>();
        StringBuilder diagram=new StringBuilder(xyz(ext)+","+xyz(helm)+","+xyz(assembler)+","+(ext.getZ()>90?15:9)+"\n");
        for(var p:plant.heaters()){
            require(cells.get(p).getString("Name").equals("realmfrontier:arcane_heater"),"heater "+p);
            diagram.append("heater,").append(xyz(p)).append('\n');
        }
        for(var e:cells.entrySet()){
            if(!e.getValue().getString("Name").equals("simulated:docking_connector"))continue;
            diagram.append("dock,").append(xyz(e.getKey())).append('\n');
        }
        for(var e:plant.nbt().entrySet()){
            var pos=e.getKey();
            String id=cells.get(pos).getString("Name");
            var data=tag(id.equals("simulated:analog_transmission")?"simulated:simple":id);
            e.getValue().forEach(data::putInt);
            if(!id.equals("create:steam_engine"))data.putBoolean("NeedsSpeedUpdate",true);
            if(id.equals("simulated:analog_transmission")){
                var cog=new CompoundTag();cog.putBoolean("NeedsSpeedUpdate",true);data.put("ExtraCogwheel",cog);
            }
            devices.put(pos,data);
        }
        int engines=0;
        for(var e:cells.entrySet()){
            var pos=e.getKey();
            var name=e.getValue().getString("Name");
            if(name.equals("simulated:red_portable_engine"))devices.put(pos,tag("simulated:portable_engine"));
            if(name.equals("create:powered_shaft")){
                var axis=pos.getX()>0?2:-2;
                var engine=pos.offset(-axis,0,0);
                require(cells.get(engine).getString("Name").equals("create:steam_engine"),"unpaired engine "+engine);
                // SteamEngineBlockEntity binds its own relative shaft. Do not restore an old network.
                engines++;
            }
        }
        require(engines==16,"shaft count");
        var stationKeys=new HashSet<String>();
        for(var c:plant.controls()){
            var props=cells.get(c.pos()).getCompound("Properties");
            String face=props.getString("facing");
            var direction=Objects.requireNonNull(Direction.byName(face));
            var target=c.pos().relative(direction);
            String expected=switch(c.action()){
                case "STOP" -> "create:clutch";
                case "REVERSE" -> "create:gearshift";
                case "SPEED" -> "simulated:analog_transmission";
                default -> throw new AssertionError(c);
            };
            require(cells.get(target).getString("Name").equals(expected),"wire "+c);
            require(props.getString("power").equals(c.inverted()?"15":"0"),"idle "+c);
            require(stationKeys.add(c.side()+c.drive()+c.action()),"duplicate port");
            props.putString("idle_high",Boolean.toString(c.inverted()));
            diagram.append("port,").append(xyz(c.pos())).append(',').append(face).append(',').append(c.drive())
                .append(',').append(c.action()).append(',').append(c.inverted()).append('\n');
        }
        require(stationKeys.size()==12,"each drive needs stop, reverse, speed");
        var entities=new ListTag();
        // Honey glue carries the whole ship on Simulated assembly. Create bearings see only their own super glue.
        for(int z=0;z<span.getZ()-1;z+=24)for(int y=0;y<span.getY()-1;y+=24)
            for(int x=0;x<span.getX()-1;x+=24){
                var start=new BlockPos(x,y,z);
                var size=new BlockPos(Math.min(25,span.getX()-x),Math.min(25,span.getY()-y),Math.min(25,span.getZ()-z));
                entities.add(glue(sample,"simulated:honey_glue",start,size,span));
            }
        var blades=new HashSet<BlockPos>();
        for(var g:plant.glue()){
            var size=g.max().subtract(g.min()).offset(1,1,1);
            entities.add(glue(sample,"create:super_glue",g.min().subtract(origin),size,span));
            for(var b:BlockPos.betweenClosed(g.min(),g.max())){
                if(!cells.containsKey(b))continue;
                require(cells.get(b).getString("Name").endsWith("_symmetric_sail")&&blades.add(b.immutable()),"rotor glue "+b);
            }
        }
        require(plant.glue().size()==4&&blades.size()==(ext.getZ()>90?408:306),"rotor sizes");
        require(cells.values().stream().filter(s->s.getString("Name").endsWith("_symmetric_sail")).count()==blades.size(),"loose blade");
        write(cells,sample,file,96L*1024*1024,devices,entities);
        var name=file.getFileName().toString().replace(".nbt",".csv");
        var wiring=file.resolveSibling("wiring").resolve(name);
        Files.createDirectories(wiring.getParent());
        Files.writeString(wiring,diagram);
        System.out.println("FREIGHT "+name+" rotors="+blades.size()+" heaters="+plant.heaters()+" auxiliaries="+plant.motors()+" pumps="+plant.pumps());
    }
    private static CompoundTag glue(CompoundTag sample,String type,BlockPos start,BlockPos size,BlockPos bounds){
        var b=glueBox(sample,size);
        var end=start.offset(size);
        require(start.getX()>=0&&start.getY()>=0&&start.getZ()>=0&&end.getX()<=bounds.getX()
            &&end.getY()<=bounds.getY()&&end.getZ()<=bounds.getZ(),"glue outside blueprint");
        double x=start.getX()+size.getX()*.5,z=start.getZ()+size.getZ()*.5;
        int y=start.getY();
        b.put("pos",doubles(x,y,z));
        b.put("blockPos",ints(BlockPos.containing(x,y,z)));
        b.getCompound("nbt").put("Pos",doubles(x,y,z));
        b.getCompound("nbt").putString("id",type);
        return b;
    }
}
