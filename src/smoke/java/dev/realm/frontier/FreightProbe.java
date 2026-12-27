package dev.realm.frontier;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.block.propeller.BlockEntityPropeller;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.phys.Vec3;

/** Isolated reservoir, filename limited to offline test output. No programmatic thrust or steering. */
final class FreightProbe {
    final String id;
    private final boolean bearing;
    private final int half,width,off,shaft,depth,reach,side;
    private final Map<BlockPos,Block> parts=new HashMap<>();
    private BlockPos water,base,assembler;
    private int state,rows;
    private long since;
    private UUID uid;
    private Vec3 atRest,start;
    private double startZ=Double.NaN;
    private double speedZ;
    private void body(ServerLevel w,long ticks){
        var ship=(dev.ryanhcode.sable.sublevel.ServerSubLevel)Sable.HELPER.getContaining(w,base);
        double z=ship.logicalPose().position().z();
        if(Double.isNaN(startZ))startZ=z;
        speedZ=dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle.of(ship).getLinearVelocity().z();
        log(String.format(Locale.ROOT,"tick=%d mass=%.3f poseDeltaZ=%.9f comSpeedZ=%.9f",ticks,
            ship.getMassTracker().getMass(),z-startZ,speedZ));
    }
    FreightProbe(String id){
        bearing=id.endsWith("-bearing");
        if(bearing)id=id.substring(0,id.length()-8);
        this.id=id;
        boolean big=id.equals("han_yue");
        check(big||id.equals("lu_jiang"),"unknown plan");
        half=big?100:59;width=big?19:12;off=big?10:6;shaft=big?10:7;
        depth=big?20:12;side=width+10;reach=half+15;
    }
    private static void log(String s){System.out.println("REALM_PROOF FREIGHT "+s);}
    private static void check(boolean ok,String s){if(!ok)throw new AssertionError("freight "+s);}
    private void next(int n,long t){state=n;since=t;}
    private void camera(ServerPlayer p){
        double range=half==100?110:half*1.27;
        var pos=water.offset((int)range,(int)(half*.56),-(int)(range*.49));
        p.serverLevel().setBlockAndUpdate(pos.below(),Blocks.SPRUCE_PLANKS.defaultBlockState());
        p.fallDistance=0;p.teleportTo(pos.getX()+.5,pos.getY(),pos.getZ()+.5);p.setDeltaMovement(Vec3.ZERO);
        p.setYRot(64);p.setXRot(16);
    }
    private boolean fill(ServerLevel w){
        int extent=2*reach+1;
        for(int n=0;n<24&&rows<extent*(depth+1);n++,rows++){
            int z=rows%extent-reach,y=rows/extent-depth;
            for(int x=-side;x<=side;x++){
                boolean edge=Math.abs(x)==side||Math.abs(z)==reach;
                if(y==-depth){
                    for(int j=-depth;j<=(edge?0:-depth);j++){
                        var b=water.offset(x,j,z);
                        check(w.isEmptyBlock(b)&&w.setBlock(b,Blocks.PRISMARINE.defaultBlockState(),18),"reservoir "+b);
                    }
                }else if(!edge){
                    var b=water.offset(x,y,z);
                    check(w.isEmptyBlock(b)||w.getBlockState(b).is(Blocks.WATER),"water "+b);
                    w.setBlock(b,Blocks.WATER.defaultBlockState(),18);
                }
            }
        }
        return rows>=extent*(depth+1);
    }
    private void place(ServerLevel w)throws Exception{
        // This legacy probe retrofits two wooden propellers. Never operate it on a steam freighter.
        var source=Path.of("..","docs","freighters",id+".nbt");
        var root=NbtIo.readCompressed(source,NbtAccounter.create(96L*1024*1024));
        var palette=root.getList("palette",Tag.TAG_COMPOUND);
        for(var row:root.getList("blocks",Tag.TAG_COMPOUND)){
            var cell=(CompoundTag)row;
            var xyz=cell.getList("pos",Tag.TAG_INT);
            var rel=new BlockPos(xyz.getInt(0)-width,xyz.getInt(1),xyz.getInt(2)-half);
            var name=palette.getCompound(cell.getInt("state")).getString("Name");
            if(name.equals("simulated:physics_assembler"))assembler=rel;
            parts.put(rel,BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(name)).orElseThrow());
        }
        check(parts.size()==(half==59?14531:51532),"unexpected blueprint");
        var template=w.getStructureManager().readStructure(root);
        base=water.above(2);
        var dest=base.offset(-width,0,-half);
        check(template.placeInWorld(w,dest,dest,new StructurePlaceSettings().setIgnoreEntities(false),w.random,2),"template");
        log("placed "+id+" size="+template.getSize().toShortString()+" total="+parts.size());
    }
    private void audit(ServerLevel w){
        int losses=0,empty=0;
        for(var e:parts.entrySet()){
            var at=base.offset(e.getKey());
            if(!w.getBlockState(at).is(e.getValue())){
                if(++losses<=4)log("lost "+e+" got "+w.getBlockState(at));continue;
            }
            if(e.getValue()==Blocks.BARREL&&w.getBlockEntity(at) instanceof Container c&&c.isEmpty())empty++;
        }
        log("lost="+losses+" empty barrels="+empty);
        check(losses==0&&empty==(half==59?130:288),"inventory or hull losses");
    }
    private void locate(ServerLevel w,SubLevel body){
        var type=parts.get(assembler);
        for(var holder:body.getPlot().getLoadedChunks())for(var b:holder.getChunk().getBlockEntitiesPos())
            if(w.getBlockState(b).is(type)&&Sable.HELPER.getContaining(w,b)==body){
                base=b.subtract(assembler);return;
            }
        throw new AssertionError("missing assembler");
    }
    private Vec3 here(ServerLevel w){return Sable.HELPER.projectOutOfSubLevel(w,base.getCenter());}
    private static String fmt(Vec3 v){return String.format(Locale.ROOT,"(%.5f,%.5f,%.5f)",v.x,v.y,v.z);}
    private void height(ServerLevel w){
        double low=Double.MAX_VALUE;
        for(int x:new int[]{-off,off}){
            var at=base.offset(x,shaft,half);
            low=Math.min(low,Sable.HELPER.projectOutOfSubLevel(w,at.getCenter()).y-water.getY()-1);
        }
        var keel=here(w);
        double draft=water.getY()+1.5-keel.y;
        double trim=Sable.HELPER.projectOutOfSubLevel(w,base.north(half).getCenter()).y-keel.y;
        log(String.format(Locale.ROOT,"draft=%.4f bowTrim=%.4f minPropCentreAboveWater=%.4f",draft,trim,low));
        check(draft>0&&draft+Math.abs(trim)<depth-1&&low>1.5&&Math.abs(trim)<4,"draft, tilt, or prop clearance");
    }
    private void upgrade(ServerLevel w){
        var bearingBlock=BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("aeronautics:propeller_bearing")).orElseThrow();
        var sail=BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("create:white_sail")).orElseThrow();
        for(int x:new int[]{-off,off}){
            var rel=new BlockPos(x,shaft,half);
            var b=base.offset(rel);
            check(w.setBlockAndUpdate(b,bearingBlock.defaultBlockState().setValue(BlockStateProperties.FACING,Direction.SOUTH)),"bearing");
            parts.put(rel,bearingBlock);
            var hub=b.south();
            for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++){
                var at=hub.offset(i,j,0);
                var state=i==0&&j==0?Blocks.OAK_PLANKS.defaultBlockState():
                    sail.defaultBlockState().setValue(BlockStateProperties.FACING,Direction.SOUTH);
                check(w.isEmptyBlock(at)&&w.setBlockAndUpdate(at,state),"rotor "+at);
            }
            var box=SuperGlueEntity.span(hub.offset(-2,-2,0),hub.offset(2,2,0));
            check(w.addFreshEntity(new SuperGlueEntity(w,box)),"rotor glue");
            check(SuperGlueEntity.isGlued(w,hub,Direction.EAST,null)&&!SuperGlueEntity.isGlued(w,hub,Direction.NORTH,null),
                "rotor glue must end at disc");
        }
        log("retrofit on assembled ship, 2 x 24 sails, 2 independent rotor glue boxes");
    }
    private void startRotors(ServerLevel w)throws Exception{
        for(int x:new int[]{-off,off}){
            var rotor=(KineticBlockEntity)w.getBlockEntity(base.offset(x,shaft,half));
            var type=rotor.getClass();
            boolean running=(boolean)type.getMethod("isRunning").invoke(rotor);
            log("bearing x="+x+" rpm="+rotor.getSpeed()+" running="+running);
            if(!running)type.getMethod("setAssembleNextTick",boolean.class).invoke(rotor,true);
        }
    }
    boolean tick(ServerPlayer p,boolean reload)throws Exception{
        var w=p.serverLevel();
        var t=w.getGameTime();
        var container=SubLevelContainer.getContainer(w);
        check(reload==(state>=4),"unexpected phase");
        switch(state){
            case 0 -> {
                check(container.getAllSubLevels().isEmpty(),"expected fresh world");
                water=new BlockPos(p.getBlockX(),230,p.getBlockZ());
                for(int x=-side;x<=side+15;x+=16)for(int z=-reach;z<=reach+15;z+=16)w.getChunkAt(water.offset(x,0,z));
                log("reservoir "+id+" half-beam="+side+" half-length="+reach+" depth="+depth);
                next(1,t);
            }
            case 1 -> {
                if(!fill(w))return false;
                place(w);next(2,t);
            }
            case 2 -> {
                if(t-since<28)return false;
                audit(w);
                var be=w.getBlockEntity(base.offset(assembler));
                be.getClass().getMethod("assembleOrDisassemble").invoke(be);
                log("assembler="+be.getClass().getMethod("getLastAssemblyException").invoke(be)
                    +" bodies="+container.getAllSubLevels().size());
                check(container.getAllSubLevels().size()==1,"assembly");
                var body=container.getAllSubLevels().getFirst();
                uid=body.getUniqueId();locate(w,body);audit(w);
                log("assembled "+uid+" centre="+fmt(here(w)));
                next(3,t);
            }
            case 3 -> {
                if(t-since<180)return false;
                var speed=Sable.HELPER.getVelocity(w,base.getCenter());
                check(t-since<580,"unstable "+fmt(speed));
                if(speed.length()>.07)return false;
                height(w);audit(w);atRest=here(w);camera(p);next(4,t);return true;
            }
            case 4 -> {
                var body=container.getSubLevel(uid);
                if(body==null)return false;
                locate(w,body);audit(w);
                check(here(w).distanceTo(atRest)<.5,"reload drift");
                log("reopened "+uid+" pos="+fmt(here(w)));
                var dock=water.offset(side+1,12,0);
                w.setBlockAndUpdate(dock.below(),Blocks.SPRUCE_PLANKS.defaultBlockState());
                p.teleportTo(dock.getX()+.5,dock.getY(),dock.getZ()+.5);
                next(5,t);
            }
            case 5 -> {
                if(t-since<60)return false;
                height(w);
                if(bearing)upgrade(w);
                start=here(w);body(w,0);
                for(int x:new int[]{-off,off}){
                    ShipProbe.fuel(p,base.offset(x,shaft,half-8));
                    var lever=base.offset(x-1,shaft+1,half-4);
                    var s=w.getBlockState(lever);
                    ((LeverBlock)s.getBlock()).pull(s,w,lever,p);
                }
                log("coal x2 green levers x2");next(bearing?7:6,t);
            }
            case 7 -> {
                if(t-since<12)return false;
                startRotors(w);state=6;
            }
            case 6,8 -> {
                if(t-since<(bearing?80:40))return false;
                for(int x:new int[]{-off,off}){
                    var prop=(KineticBlockEntity)w.getBlockEntity(base.offset(x,shaft,half));
                    double thrust=((BlockEntityPropeller)prop).getScaledThrust();
                    if(bearing){
                        float sails=prop.getClass().getField("totalSailPower").getFloat(prop);
                        check(sails==24,"sail power "+sails+" assembly="+prop.getClass().getMethod("getLastAssemblyException").invoke(prop));
                    }
                    if(state==6&&x<0)log("shaftRPM="+prop.getSpeed()+" scaledThrust="+thrust+" delta="+fmt(here(w).subtract(start)));
                    check(prop.getSpeed()==32&&thrust<0,"prop RPM "+prop.getSpeed()+" thrust "+thrust);
                }
                if(state==6)body(w,t-since);
                state=8;
                if(t-since<315)return false;
                var v=Sable.HELPER.getVelocity(w,base.getCenter());
                var delta=here(w).subtract(start);body(w,t-since);
                log("tick="+(t-since)+" props=32/32 delta="+fmt(delta)+" velocity="+fmt(v));
                height(w);audit(w);
                check(delta.z<-.02&&v.z<-.001&&speedZ<-.001,"no measurable forward response");
                log("PASS "+id+" assembly, reload and native prop response bearing="+bearing);return true;
            }
        }
        return false;
    }
}
