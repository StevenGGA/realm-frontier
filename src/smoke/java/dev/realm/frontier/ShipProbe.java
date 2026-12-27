package dev.realm.frontier;

import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.schematics.SchematicExport;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.block.propeller.BlockEntityPropeller;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Disposable single-player harbor. Export the designs separately and launch the shipped schematics. */
final class ShipProbe {
    private UUID owner, vessel;
    private String world;
    private BlockPos water, pivot;
    private int stage, frames;
    private boolean oldHud;
    private long since, stableSince, drivenSince=-1;
    private Vec3 release, moored, start;
    private CompletableFuture<Boolean> task;
    private final FreightProbe freight=System.getProperty("realm.freight")==null?null:new FreightProbe(System.getProperty("realm.freight"));
    private final DriveProbe bench = new DriveProbe();
    private static void log(String s){System.out.println("REALM_PROOF SHIP "+s);}
    private static void check(boolean ok,String s){if(!ok)throw new AssertionError("ship "+s);}
    boolean step(Minecraft mc,String name,boolean reload) {
        if(task!=null){
            if(!task.isDone())return false;
            boolean done=task.join();task=null;
            if(done)return true;
        }
        if(mc.player==null||mc.level==null||mc.getSingleplayerServer()==null)return false;
        check(Boolean.getBoolean("realm.smoke")&&Boolean.getBoolean("realm.ship")&&name.startsWith("Proof-")
            &&mc.gameDirectory.toPath().toAbsolutePath().normalize().endsWith("smoke-game-dev4"),"test directory");
        var server=mc.getSingleplayerServer();
        UUID id=mc.player.getUUID();
        if(world==null){check(!reload,"first round");world=name;owner=id;}
        check(world.equals(name)&&owner.equals(id)&&!server.isPublished(),"wrong client or LAN");
        if(stage==3){
            mc.player.setYRot(freight==null?47:64);mc.player.setXRot(freight==null?19:16);
            if(frames++==0){oldHud=mc.options.hideGui;mc.options.hideGui=true;}
            if(frames<(freight==null?9:38))return false;
            try{Screenshot.grab(mc.gameDirectory,(freight==null?"beixi":freight.id)+"-"+world+".png",mc.getMainRenderTarget(),s->log("picture "+s.getString()));}
            finally{mc.options.hideGui=oldHud;}
            stage=4;
            return true;
        }
        task=server.submit(()->{
            check(server.isSingleplayer()&&!server.isPublished()&&server.getPlayerCount()==1
                &&name.equals(server.getWorldData().getLevelName()),"test world");
            var p=server.getPlayerList().getPlayer(id);
            check(p!=null&&!p.isFakePlayer()&&p.isAlive()&&server.isSingleplayerOwner(p.getGameProfile())
                &&p.serverLevel()==server.overworld(),"local owner");
            try{
                if(freight!=null){
                    if(freight.tick(p,reload)){
                        if(reload)return true;
                        stage=3;
                    }
                    return false;
                }
                return tick(p,reload);
            }catch(Exception e){throw new RuntimeException("stage="+stage,e);}
        });
        return false;
    }

    private static BlockState part(String id){
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(id)).orElseThrow().defaultBlockState();
    }
    private static Map<BlockPos,BlockState> boat(){
        var map=HarborDesign.boat();
        map.put(new BlockPos(0,1,0),part("simulated:physics_assembler")
            .setValue(BlockStateProperties.ATTACH_FACE,AttachFace.FLOOR));
        for(int x:new int[]{-2,2}){
            map.put(new BlockPos(x,1,5),part("simulated:red_portable_engine")
                .setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.SOUTH));
            map.put(new BlockPos(x,1,6),part("aeronautics:wooden_propeller")
                .setValue(BlockStateProperties.FACING,Direction.SOUTH));
        }
        return map;
    }
    private void print(ServerLevel level,String label,Map<BlockPos,BlockState> map,
                       BlockPos dry,BlockPos target,boolean glue)throws Exception {
        int x=999,y=999,z=999,X=-999,Y=-999,Z=-999;
        for(var e:map.entrySet()){
            BlockPos b=e.getKey();
            x=Math.min(x,b.getX());y=Math.min(y,b.getY());z=Math.min(z,b.getZ());
            X=Math.max(X,b.getX());Y=Math.max(Y,b.getY());Z=Math.max(Z,b.getZ());
            check(level.isEmptyBlock(dry.offset(b))&&level.setBlock(dry.offset(b),e.getValue(),2),"dry build "+b);
        }
        BlockPos a=dry.offset(x,y,z),b=dry.offset(X,Y,Z),dest=target.offset(x,y,z);
        if(glue)check(level.addFreshEntity(new SuperGlueEntity(level,SuperGlueEntity.span(a,b))),"glue");
        Path output=Path.of("exports").resolve(world);
        check(!Files.exists(output.resolve(label+".nbt")),"never overwrite");
        var result=SchematicExport.saveSchematic(output,label,false,level,a,b);
        check(result!=null&&Files.isRegularFile(result.file()),"export "+label);
        // Never accept an in-memory design in place of a missing or stale distributed file.
        Path shipped=Path.of("..","profiles","dev4","schematics",label+".nbt");
        Path playable=Path.of("..","game-dev4","schematics",label+".nbt");
        check(Files.mismatch(shipped,playable)==-1,"playable and export profiles disagree for "+label);
        var nbt=NbtIo.readCompressed(shipped,NbtAccounter.create(2L*1024*1024));
        var entities=nbt.getList("entities",Tag.TAG_COMPOUND);
        check(entities.size()==(glue?1:0)&&(!glue||"create:super_glue".equals(
            entities.getCompound(0).getCompound("nbt").getString("id"))),"unexpected entities "+label);
        var template=level.getStructureManager().readStructure(nbt);
        log("Create export "+result.file().getFileName()+" -> testing shipped file "+shipped
            +" size="+template.getSize().toShortString()+" blocks="+map.size()+" entities="+entities.size());
        check(nbt.getList("blocks",Tag.TAG_COMPOUND).size()==map.size(),"block count");
        check(template.placeInWorld(level,dest,dest,new StructurePlaceSettings().setIgnoreEntities(false),
            level.random,2),"read-back "+label);
        for(var e:map.entrySet()){
            BlockPos pos=target.offset(e.getKey());
            check(level.getBlockState(pos).is(e.getValue().getBlock()),"missing "+e+" got "+level.getBlockState(pos));
            if(e.getValue().is(Blocks.BARREL))check(level.getBlockEntity(pos) instanceof Container bin&&bin.isEmpty(),
                "preloaded barrel "+pos);
        }
    }
    private void setup(ServerPlayer p)throws Exception{
        var w=p.serverLevel();
        int elevation=88;
        for(int x=-25;x<=20;x++)for(int z=-31;z<=22;z++)
            elevation=Math.max(elevation,w.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,
                p.getBlockX()+x,p.getBlockZ()+z)+7);
        check(elevation+233<w.getMaxBuildHeight(),"insufficient test headroom");
        water=new BlockPos(p.getBlockX(),elevation,p.getBlockZ());
        for(int i=-26;i<=26;i+=8)for(int j=-32;j<=26;j+=8)w.getChunkAt(water.offset(i,0,j));
        for(BlockPos b:BlockPos.betweenClosed(water.offset(-25,-6,-31),water.offset(20,13,22)))
            check(w.isEmptyBlock(b),"test tank occupied");
        for(BlockPos b:BlockPos.betweenClosed(water.offset(-25,-6,-31),water.offset(20,-1,22))){
            int x=b.getX()-water.getX(),z=b.getZ()-water.getZ();
            boolean wall=x==-25||x==20||z==-31||z==22;
            var block=wall?Blocks.SPRUCE_PLANKS:b.getY()==water.getY()-6?
                (x%5==0&&z%5==0?Blocks.SEA_LANTERN:Blocks.PRISMARINE):Blocks.WATER;
            w.setBlock(b.immutable(),block.defaultBlockState(),2|16);
        }
        print(w,"harbor_01",HarborDesign.quay(),water.above(223),water.west(12),false);
        print(w,"beixi_01",boat(),water.above(195),water.above(),true);
        var camera=water.offset(11,8,-14);
        w.setBlockAndUpdate(camera.below(),Blocks.SPRUCE_PLANKS.defaultBlockState());
        p.teleportTo(camera.getX()+.5,camera.getY(),camera.getZ()+.5);
        p.setYRot(47);p.setXRot(19);
        var cargo=(Container)w.getBlockEntity(water.offset(-1,2,-3));
        check(cargo.isEmpty(),"nonempty cargo");
        cargo.setItem(0,new ItemStack(Items.COPPER_INGOT,7));cargo.setChanged();
        log("pool "+water.toShortString()+" empty blueprints, then 7 copper ingots");
    }
    private BlockPos findPivot(ServerLevel w,SubLevel ship){
        var c=ship.getPlot().getCenterBlock();
        var block=part("simulated:physics_assembler").getBlock();
        for(BlockPos b:BlockPos.betweenClosed(c.offset(-14,-7,-14),c.offset(14,7,14)))
            if(w.hasChunkAt(b)&&w.getBlockState(b).is(block))return b.immutable();
        throw new AssertionError("missing assembled helm near "+c);
    }
    private void inspect(ServerLevel w,SubLevel ship){
        check(ship!=null&&!ship.isRemoved()&&vessel.equals(ship.getUniqueId())
            &&SubLevelContainer.getContainer(w).getAllSubLevels().size()==1,"lost or split ship "+vessel);
        for(var e:boat().entrySet()){
            var b=pivot.below().offset(e.getKey());
            check(w.getBlockState(b).is(e.getValue().getBlock()),"lost "+e.getKey()+" "+e.getValue());
        }
        check(w.isEmptyBlock(water.offset(-1,2,-3))&&w.isEmptyBlock(water.offset(1,2,-3)),"duplicate cargo");
        var hold=(Container)w.getBlockEntity(pivot.offset(-1,0,-3));
        var stack=hold.getItem(0);
        check(stack.is(Items.COPPER_INGOT)&&stack.getCount()==7&&hold.countItem(Items.COPPER_INGOT)==7
            &&((Container)w.getBlockEntity(pivot.offset(1,0,-3))).isEmpty(),"lost or duplicated copper");
    }
    private Vec3 position(ServerLevel w){
        return Sable.HELPER.projectOutOfSubLevel(w,pivot.below().getCenter());
    }
    private void afloat(ServerLevel w,Vec3 centre){
        check(centre.y>water.getY()-1&&centre.y<water.getY()+.5,"not on water "+fmt(centre));
        Vec3 bow=Sable.HELPER.projectOutOfSubLevel(w,pivot.below().north(7).getCenter()).subtract(centre);
        Vec3 side=Sable.HELPER.projectOutOfSubLevel(w,pivot.below().east(3).getCenter()).subtract(centre);
        check(bow.z<-6.7&&Math.abs(bow.x)<1.5&&Math.abs(bow.y)<1.5&&side.x>2.8&&Math.abs(side.y)<.7,
            "not upright or not facing north, bow="+fmt(bow)+" side="+fmt(side));
        check(w.getBlockState(BlockPos.containing(centre.x,water.getY()-1,centre.z)).is(Blocks.WATER),
            "no clear water below hull");
    }
    // Server-side use of the actual block. No simulated mouse input, proximity or client raycast.
    static void fuel(ServerPlayer p,BlockPos pos){
        var w=p.serverLevel();
        var hand=InteractionHand.OFF_HAND;
        check(p.getItemInHand(hand).isEmpty(),"expected empty test offhand");
        p.setItemInHand(hand,new ItemStack(Items.COAL,1));
        try{
            var hit=new BlockHitResult(pos.getCenter().add(0,0,-.5),Direction.NORTH,pos,false);
            var result=w.getBlockState(pos).useItemOn(p.getItemInHand(hand),w,p,hand,hit);
            check(result.consumesAction()&&p.getItemInHand(hand).isEmpty(),"coal rejected at "+pos+" "+result);
        }finally{p.setItemInHand(hand,ItemStack.EMPTY);}
    }
    private void propulsion(ServerLevel w,boolean powered){
        for(int x:new int[]{-2,2}){
            BlockPos enginePos=pivot.offset(x,0,5), propPos=enginePos.south();
            var engine=(KineticBlockEntity)w.getBlockEntity(enginePos);
            var prop=(KineticBlockEntity)w.getBlockEntity(propPos);
            var actor=(BlockEntityPropeller)prop;
            check(engine.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING)==Direction.SOUTH
                &&actor.getBlockDirection()==Direction.SOUTH,"disconnected shaft x="+x);
            float rpm=engine.getSpeed(),shaft=prop.getSpeed();
            double force=actor.getScaledThrust();
            boolean lit=engine.getBlockState().getValue(BlockStateProperties.LIT);
            String reading="x="+x+" lit="+lit+" engineRPM="+rpm+" propRPM="+shaft+" scaledThrust="+force;
            if(powered){
                check(lit&&rpm>0&&rpm==shaft&&actor.isActive()&&Double.isFinite(force)&&force<0,
                    "no forward drive "+reading);
                if(drivenSince<0)log("drive "+reading);
            }else check(!lit&&rpm==0&&shaft==0&&!actor.isActive(),"unexpected power "+reading);
        }
    }
    private static String fmt(Vec3 v){
        return String.format(Locale.ROOT,"(%.3f,%.3f,%.3f)",v.x,v.y,v.z);
    }
    private boolean tick(ServerPlayer p,boolean reload)throws Exception{
        var w=p.serverLevel();
        var container=SubLevelContainer.getContainer(w);
        var t=w.getGameTime();
        check(reload==(stage>=4),"unexpected phase");
        switch(stage){
            case 0 -> {
                check(container.getAllSubLevels().isEmpty(),"expected fresh world");
                setup(p);stage=1;since=t;
            }
            case 1 -> {
                if(t-since<30)return false;
                var be=w.getBlockEntity(water.above(2));
                be.getClass().getMethod("assembleOrDisassemble").invoke(be);
                log("assembler "+be.getClass().getMethod("getLastAssemblyException").invoke(be)
                    +" sublevels="+container.getAllSubLevels().size());
                check(container.getAllSubLevels().size()==1,"assembly");
                var ship=container.getAllSubLevels().getFirst();
                vessel=ship.getUniqueId();pivot=findPivot(w,ship);
                inspect(w,ship);release=position(w);
                check(release.y>water.getY()+1,"expected dry launch");
                log("assembled "+vessel+" pos="+fmt(release));since=t;stage=2;
            }
            case 2 -> {
                if(t-since<100)return false;
                var here=position(w);
                var speed=Sable.HELPER.getVelocity(w,pivot.below().getCenter());
                check(t-since<320,"unstable pos="+fmt(here)+" velocity="+fmt(speed));
                if(speed.length()>.35||moored==null||here.distanceTo(moored)>.08){
                    moored=here;stableSince=t;return false;
                }
                if(t-stableSince<20)return false;
                afloat(w,here);
                check(release.y-here.y>1&&Math.abs(here.x-release.x)<.5&&Math.abs(here.z-release.z)<.5,
                    "unexpected release displacement "+fmt(here.subtract(release)));
                inspect(w,container.getSubLevel(vessel));
                propulsion(w,false);
                moored=here;
                log("float tick="+(t-since)+" stableTicks="+(t-stableSince)+" pos="+fmt(here)+" velocity="+fmt(speed));
                stage=3;
            }
            case 4 -> {
                if(container.getSubLevel(vessel)==null)return false;
                pivot=findPivot(w,container.getSubLevel(vessel));
                inspect(w,container.getSubLevel(vessel));
                propulsion(w,false);
                var here=position(w);
                afloat(w,here);
                check(here.distanceTo(moored)<.35,"shifted on reload "+fmt(here.subtract(moored)));
                if(start==null){
                    start=here;since=t;
                    log("reload "+vessel+" cargo=7 pos="+fmt(start));
                    return false;
                }
                if(t-since<30)return false;
                check(here.distanceTo(start)<.1,"drifting before ignition "+fmt(here.subtract(start)));
                start=here;
                for(int x:new int[]{-2,2})fuel(p,pivot.offset(x,0,5));
                log("both engines accepted one coal each via server block use");
                stage=5;since=t;
            }
            case 5 -> {
                if(t-since<20)return false;
                propulsion(w,true);
                if(drivenSince<0)drivenSince=t;
                var here=position(w);
                afloat(w,here);
                var delta=here.subtract(start);
                check(t-since<400&&delta.z<.25&&Math.abs(delta.x)<1&&Math.abs(delta.y)<.75,
                    "course tick="+(t-since)+" displacement="+fmt(delta));
                if(t-drivenSince<20||delta.z>-1.5)return false;
                var velocity=Sable.HELPER.getVelocity(w,pivot.below().getCenter());
                check(velocity.z<0,"no forward velocity "+fmt(velocity));
                log("coal x2 tick="+(t-since)+" displacement="+fmt(delta)+" velocity="+fmt(velocity));
                inspect(w,container.getSubLevel(vessel));
                log("PASS floating twin engine run, same vessel and 7 copper ingots after reload");
                bench.build(p,water.above(25));
                stage=6;since=t;
            }
            case 6 -> {
                if(t-since<38)return false;
                since=t;
                return bench.sample(p);
            }
            default -> throw new AssertionError("stage "+stage);
        }
        return false;
    }
}
