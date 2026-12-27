package dev.realm.frontier.fleet;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import org.slf4j.Logger;

/** Read only packaged, north-facing drawings. No world, inventory or kinetic network is cached. */
public final class YardPlans {
    private YardPlans(){}
    private static final Logger LOG=LogUtils.getLogger();
    private record Spec(String id,String rig,String title,String role){}
    private record Dial(String key,int value){}
    private record Plan(Hulls.Design design,BlockPos min,BlockPos max,ListTag glue,Map<BlockPos,Dial> dials,int drawingHash){}
    private static final List<Spec> SHIPS=List.of(
        new Spec("lu_jiang","lu_jiang","鹭江号","原款杂货轮"),
        new Spec("lu_jiang_silk","lu_jiang","鹭江号·锦帆商船","沿海货轮 · 双幅红帆"),
        new Spec("han_yue","han_yue","瀚岳号","原款集装箱船"),
        new Spec("han_yue_tea","han_yue","瀚岳号·南洋茶轮","远洋货轮 · 双桅吊杆"));
    private static final ResourceLocation POWERED_SHAFT=ResourceLocation.parse("create:powered_shaft");
    private static final ResourceLocation BLACK_SAIL=ResourceLocation.parse("simulated:black_symmetric_sail");
    private static final Map<String,Optional<Plan>> CACHE=new ConcurrentHashMap<>();

    public static boolean freight(Hulls.Design d){
        if(d!=null)for(var spec:SHIPS)if(spec.id.equals(d.id()))return true;
        return false;
    }
    /** An invalid resource disables just this model. A saved order can still be cancelled. */
    public static Hulls.Design get(String id){
        for(var spec:SHIPS)if(spec.id.equals(id))
            return CACHE.computeIfAbsent(id,key->{
                try{return Optional.of(read(spec));}
                catch(IOException|RuntimeException ex){
                    LOG.error("Unavailable shipyard drawing "+key,ex);
                    return Optional.empty();
                }
            }).map(Plan::design).orElse(null);
        return null;
    }
    public static List<Hulls.Design> freighters(){
        return SHIPS.stream().map(s->get(s.id)).filter(Objects::nonNull).toList();
    }
    private static Plan cached(Hulls.Design d){
        var plan=CACHE.get(d.id());
        return plan==null?null:plan.orElse(null);
    }
    /** Include control settings and glue in order compatibility without changing the original small hull seed. */
    public static int stampSeed(Hulls.Design d){
        Plan plan=cached(d);
        return plan==null?1:plan.drawingHash;
    }
    public static Map<BlockPos,BlockState> blocks(Hulls.Design d){
        return freight(d)?d.blocks():FleetPlans.blocks(d);
    }
    public static BlockPos min(Hulls.Design d){
        var p=cached(d);
        if(p!=null)return p.min;
        var s=FleetPlans.size(d);
        return new BlockPos(-s.halfBeam(),0,-s.halfLength());
    }
    public static BlockPos max(Hulls.Design d){
        var p=cached(d);
        if(p!=null)return p.max;
        var s=FleetPlans.size(d);
        return new BlockPos(s.halfBeam(),s.top(),s.halfLength());
    }
    /** Entities remain in schematic coordinates. Add origin + min(d) exactly once. */
    public static ListTag glue(Hulls.Design d){
        var p=cached(d);
        return p==null?new ListTag():p.glue.copy();
    }

    /** If a batch ends on this block it must also include the following free half. */
    public static boolean paired(BlockState s){
        return s.getBlock() instanceof BedBlock&&s.getValue(BedBlock.PART)==BedPart.FOOT;
    }
    public static Item material(BlockState s){
        if(s.is(Blocks.WATER))return Items.WATER_BUCKET;
        if(s.getBlock() instanceof BedBlock&&!paired(s))return Items.AIR;
        // These technical/painted variants have no independent survival item.
        var id=BuiltInRegistries.BLOCK.getKey(s.getBlock());
        String override=alternateItem(id);
        Item item=override==null?s.getBlock().asItem():item(override);
        if(item==Items.AIR)throw new IllegalArgumentException("No survival item for "+s);
        return item;
    }
    public static String alternateItem(ResourceLocation id){
        return POWERED_SHAFT.equals(id)?"create:shaft":BLACK_SAIL.equals(id)?"simulated:white_symmetric_sail":null;
    }
    private static Item item(String id){
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElseThrow();
    }

    /** Call only for a just-committed placement. Never load a schematic block entity into the world. */
    public static void configure(ServerLevel w,BlockPos origin,Hulls.Design d,BlockPos local){
        Plan p=cached(d);
        if(p==null)return;
        Dial dial=p.dials.get(local);
        if(dial==null)return;
        var pos=origin.offset(local);
        if(!w.hasChunkAt(pos)||!w.getBlockState(pos).is(p.design.blocks().get(local).getBlock()))return;
        var be=w.getBlockEntity(pos);
        if(be==null||be.isRemoved())return;
        // Preserve only this live block's own defaults and bindings, never the drawing's NBT.
        var data=be.saveCustomOnly(w.registryAccess());
        data.putInt(dial.key,dial.value);
        if(!key(be.getBlockState()).equals("create:steam_engine"))data.putBoolean("NeedsSpeedUpdate",true);
        if(dial.key.equals("Signal")){
            var extra=data.getCompound("ExtraCogwheel");
            extra.putBoolean("NeedsSpeedUpdate",true);
            data.put("ExtraCogwheel",extra);
        }
        be.loadCustomOnly(data,w.registryAccess());
        be.setChanged();
        var state=be.getBlockState();
        w.sendBlockUpdated(pos,state,state,Block.UPDATE_CLIENTS);
    }
    private static String key(BlockState s){return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();}
    private static void check(boolean ok,String reason){if(!ok)throw new IllegalArgumentException(reason);}
    private static BlockPos xyz(ListTag v){
        check(v.size()==3,"Expected three integers");
        return new BlockPos(v.getInt(0),v.getInt(1),v.getInt(2));
    }
    private static <T extends Comparable<T>> BlockState with(BlockState s,Property<T> property,String value){
        return s.setValue(property,property.getValue(value).orElseThrow(()->
            new IllegalArgumentException("Invalid "+property.getName()+"="+value+" on "+s)));
    }
    private static BlockState decode(CompoundTag entry){
        var id=ResourceLocation.parse(entry.getString("Name"));
        var block=BuiltInRegistries.BLOCK.getOptional(id).orElseThrow(()->new IllegalArgumentException("Missing "+id));
        var state=block.defaultBlockState();
        var values=entry.getCompound("Properties");
        for(String k:values.getAllKeys()){
            var prop=block.getStateDefinition().getProperty(k);
            check(prop!=null&&values.contains(k,Tag.TAG_STRING),"Invalid property "+id+"."+k);
            state=with(state,prop,values.getString(k));
        }
        check(!state.isAir()&&(!state.is(Blocks.WATER)||state.getFluidState().isSource()),"Air or flowing water");
        check(!state.hasProperty(BlockStateProperties.LIT)||!state.getValue(BlockStateProperties.LIT),"Pre-lit "+id);
        check(!state.hasProperty(BlockStateProperties.WATERLOGGED)||!state.getValue(BlockStateProperties.WATERLOGGED),"Waterlogged "+id);
        check(!state.hasProperty(BlockStateProperties.SLAB_TYPE)||state.getValue(BlockStateProperties.SLAB_TYPE)!=SlabType.DOUBLE,"Double slab "+id);
        material(state); // Fail at load, not while paying for a partially constructed ship.
        return state;
    }
    private static Dial dial(String name,BlockState s,CompoundTag tag){
        String key=name.equals("simulated:analog_transmission")?"Signal":"ScrollValue";
        int n=tag.getInt(key);
        boolean valid;
        switch(name){
            case "create:steam_engine" -> valid=n==(s.getValue(BlockStateProperties.HORIZONTAL_FACING)==Direction.EAST?1:0);
            case "create:rotation_speed_controller" -> valid=s.getValue(BlockStateProperties.HORIZONTAL_AXIS)==Direction.Axis.Z
                ?n==-192:n==256||n==-256;
            case "aeronautics:propeller_bearing" -> valid=n==0;
            case "simulated:analog_transmission" -> valid=n==15&&s.getValue(BlockStateProperties.POWERED);
            default -> {
                check(!tag.contains("Signal")&&!tag.contains("ScrollValue"),"Unexpected setting on "+name);
                return null;
            }
        }
        check(valid&&tag.contains(key,Tag.TAG_INT),"Bad "+key+" on "+name);
        return new Dial(key,n);
    }

    // The tank wall and neutral telegraph must exist before their engines and transmissions.
    // A powered shaft that ticks before its engine exists turns back into an ordinary shaft.
    private static int phase(BlockState s,String name){
        if(s.is(Blocks.WATER))return 4;
        if(s.getBlock() instanceof BedBlock)return 3;
        return switch(name){
            case "create:powered_shaft" -> 2;
            case "create:steam_engine","simulated:analog_transmission","create:clutch","create:gearshift",
                 "minecraft:ladder","minecraft:lever","minecraft:lantern","simulated:physics_assembler",
                 "simulated:navigation_table" -> 1;
            default -> 0;
        };
    }
    private static Map<BlockPos,BlockState> order(Map<BlockPos,BlockState> raw,Map<BlockState,Integer> phases){
        var cells=new LinkedHashMap<BlockPos,BlockState>(raw.size()*4/3+1);
        var sequence=new ArrayList<>(raw.keySet());
        sequence.sort(Comparator.<BlockPos>comparingInt(b->phases.get(raw.get(b))).thenComparing(Comparator.naturalOrder()));
        for(var b:sequence){
            var s=raw.get(b);
            if(s.getBlock() instanceof BedBlock){
                if(!paired(s))continue;
                var head=b.relative(s.getValue(BlockStateProperties.HORIZONTAL_FACING));
                check(raw.get(head)==s.setValue(BedBlock.PART,BedPart.HEAD),"Unmatched bed at "+b);
                cells.put(b,s);
                cells.put(head,raw.get(head));
            }else cells.put(b,s);
        }
        check(cells.size()==raw.size(),"Orphan bed head");
        return Collections.unmodifiableMap(cells);
    }
    private static void checkGlue(ListTag glue,BlockPos span){
        check(glue.size()>4&&glue.size()<=128,"Glue count");
        int rotors=0;
        for(Tag t:glue){
            var e=(CompoundTag)t;
            var n=e.getCompound("nbt");
            if(n.getString("id").equals("create:super_glue"))rotors++;
            else check(n.getString("id").equals("simulated:honey_glue"),"Unexpected entity");
            var center=e.getList("pos",Tag.TAG_DOUBLE);
            var from=n.getList("From",Tag.TAG_DOUBLE);
            var to=n.getList("To",Tag.TAG_DOUBLE);
            check(center.size()==3&&center.equals(n.get("Pos"))&&from.size()==3&&to.size()==3
                &&!n.contains("Passengers")&&!n.contains("UUID"),"Invalid glue data");
            for(int i=0;i<3;i++){
                double lo=center.getDouble(i)+from.getDouble(i),hi=center.getDouble(i)+to.getDouble(i);
                int limit=i==0?span.getX():i==1?span.getY():span.getZ();
                check(lo>=0&&hi<=limit&&lo<hi&&lo==Math.rint(lo)&&hi==Math.rint(hi),"Invalid glue bounds");
            }
        }
        check(rotors==4,"Missing propeller glue");
    }
    private static Plan read(Spec spec)throws IOException{
        CompoundTag root;
        try(var in=YardPlans.class.getResourceAsStream("/shipyard/"+spec.id+".nbt")){
            if(in==null)throw new IOException("Missing drawing "+spec.id);
            root=NbtIo.readCompressed(in,NbtAccounter.create(96L*1024*1024));
        }
        var rig=FreightRig.read(spec.rig,spec.title);
        var span=xyz(root.getList("size",Tag.TAG_INT));
        var max=new BlockPos(rig.size().halfBeam(),rig.size().top(),rig.size().halfLength());
        // The aft rotors extend beyond the hull. Only the beam is symmetric about zero.
        var min=max.subtract(span).offset(1,1,1);
        check(min.getX()==-max.getX()&&min.getY()==0&&min.getZ()<0&&min.getZ()>=-max.getZ(),"Ship dimensions");
        var glue=root.getList("entities",Tag.TAG_COMPOUND);
        checkGlue(glue,span);
        var palette=root.getList("palette",Tag.TAG_COMPOUND);
        var rows=root.getList("blocks",Tag.TAG_COMPOUND);
        check(!palette.isEmpty()&&palette.size()<=1024&&rows.size()>0&&rows.size()<128000,"Ship size");
        var states=new BlockState[palette.size()];
        var names=new String[states.length];
        var phases=new IdentityHashMap<BlockState,Integer>();
        for(int i=0;i<states.length;i++){
            states[i]=decode(palette.getCompound(i));
            names[i]=key(states[i]);
            phases.put(states[i],phase(states[i],names[i]));
        }
        var raw=new HashMap<BlockPos,BlockState>(rows.size()*4/3+1);
        var dials=new HashMap<BlockPos,Dial>();
        int water=0,shafts=0;
        for(Tag t:rows){
            var e=(CompoundTag)t;
            int i=e.getInt("state");
            check(e.contains("state",Tag.TAG_INT)&&i>=0&&i<states.length,"Palette index");
            var at=xyz(e.getList("pos",Tag.TAG_INT)).offset(min);
            check(at.getX()>=min.getX()&&at.getX()<=max.getX()&&at.getY()>=0&&at.getY()<=max.getY()
                &&at.getZ()>=min.getZ()&&at.getZ()<=max.getZ(),"Position outside hull");
            check(raw.putIfAbsent(at,states[i])==null,"Duplicate cell");
            if(states[i].is(Blocks.WATER))water++;
            if(names[i].equals("create:powered_shaft"))shafts++;
            if(e.contains("nbt")){
                var setting=dial(names[i],states[i],e.getCompound("nbt"));
                if(setting!=null)dials.put(at,setting);
            }
        }
        check(dials.size()==30&&shafts==16&&water==6,"Engine room incomplete");
        check(raw.get(rig.helm()).is(Blocks.LECTERN)&&raw.get(rig.helm().east()).is(Blocks.LEVER)
            &&key(raw.get(rig.helm().east(2))).equals("simulated:navigation_table")
            &&key(raw.get(rig.assembler())).equals("simulated:physics_assembler"),"Bridge mismatch");
        for(var p:rig.heaters())check(key(raw.get(p)).equals("realmfrontier:arcane_heater"),"Heater mismatch");
        for(var p:rig.docks())check(key(raw.get(p)).equals("simulated:docking_connector"),"Dock mismatch");
        var design=new Hulls.Design(spec.id,spec.title,spec.role,order(raw,phases),rig.helm(),rig.assembler(),
            rig.heaters().get(0),rig.heaters().get(1));
        return new Plan(design,min,max,glue,Map.copyOf(dials),root.hashCode());
    }
}

