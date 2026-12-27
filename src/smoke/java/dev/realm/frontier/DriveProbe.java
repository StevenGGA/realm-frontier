package dev.realm.frontier;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import dev.realm.frontier.city.FreighterDrive;
import java.util.*;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import dev.simulated_team.simulated.content.blocks.nav_table.NavTableBlockEntity;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;

/** Same machinery as the two NBTs. Static test stand, not an assembled freighter. */
final class DriveProbe {
    private BlockPos hub;
    private int stage;
    private static void check(boolean ok,String s){if(!ok)throw new AssertionError("drive "+s);}
    private static void log(String s){System.out.println("REALM_PROOF DRIVE "+s);}
    void build(ServerPlayer p,BlockPos base)throws Exception{
        var w=p.serverLevel();
        var plan=new LinkedHashMap<BlockPos,String>();
        FreighterDrive.install(plan,8,6,1);
        hub=base.above().south(8);
        for(var e:plan.entrySet()){
            var b=base.offset(e.getKey());
            var state=BlockStateParser.parseForBlock(w.holderLookup(Registries.BLOCK),e.getValue(),false).blockState();
            check(w.isEmptyBlock(b)&&w.setBlockAndUpdate(b,state),"place "+b);
        }
        for(int x:new int[]{-6,6})ShipProbe.fuel(p,hub.offset(x,0,-8));
        log("110 cells, two independent lines fuelled at neutral");
    }
    private void lever(ServerPlayer p,int x,int side){
        var w=p.serverLevel();
        var b=hub.offset(x+side,1,-4);
        var state=w.getBlockState(b);
        ((LeverBlock)state.getBlock()).pull(state,w,b,p);
    }
    private void navigation(ServerPlayer p,int x,int side)throws Exception{
        var w=p.serverLevel();
        var table=hub.offset(x+side,0,-7);
        var target=table.south(12).below(2);
        check(w.isEmptyBlock(target)&&w.setBlockAndUpdate(target,Blocks.LODESTONE.defaultBlockState()),"lodestone");
        var state=BlockStateParser.parseForBlock(w.holderLookup(Registries.BLOCK),
            "simulated:navigation_table[facing=up]",false).blockState();
        check(w.isEmptyBlock(table)&&w.setBlockAndUpdate(table,state),"table");
        check(w.setBlockAndUpdate(table.south(),Blocks.REDSTONE_WIRE.defaultBlockState()),"wire");
        var compass=new ItemStack(Items.COMPASS);
        var hand=InteractionHand.OFF_HAND;
        check(p.getItemInHand(hand).isEmpty(),"test hand");
        p.setItemInHand(hand,compass);
        // Simulated tracks actual compass clicks separately from the vanilla lodestone component.
        var bound=compass.useOn(new UseOnContext(p,hand,new BlockHitResult(target.getCenter(),Direction.UP,target,false)));
        compass=p.getItemInHand(hand);
        check(bound.consumesAction()&&compass.has(DataComponents.LODESTONE_TRACKER),"binding "+bound);
        var hit=new BlockHitResult(table.getCenter(),Direction.UP,table,false);
        var result=w.getBlockState(table).useItemOn(compass,w,p,hand,hit);
        check(result.consumesAction()&&p.getItemInHand(hand).isEmpty(),"table compass "+result);
    }
    boolean sample(ServerPlayer p)throws Exception{
        var w=p.serverLevel();
        int[][] expected={{0,0},{32,32},{0,-32},{-32,0},{0,0},{32,-32},{0,0}};
        String[] mode={"idle","levers ahead","dual input / reverse","reverse / idle","released","two compass tables","wire cut"};
        var rpm=new ArrayList<Float>();
        for(int x:new int[]{-6,6}){
            var prop=(KineticBlockEntity)w.getBlockEntity(hub.offset(x,0,0));
            var engine=(KineticBlockEntity)w.getBlockEntity(hub.offset(x,0,-8));
            check(engine.getSpeed()==32,"engine speed "+engine.getSpeed());
            rpm.add(prop.getSpeed());
        }
        if(stage==5)for(int x:new int[]{-7,7}){
            var table=hub.offset(x,0,-7);
            var wanted=table.south(12).below(2).getCenter();
            var target=((NavTableBlockEntity)w.getBlockEntity(table)).getTargetPosition(true);
            int power=w.getBlockState(table.south()).getValue(BlockStateProperties.POWER);
            log("bound compass target="+target+" intended="+wanted+" power="+power);
            check(target!=null&&target.distanceTo(wanted)<.01&&power==15,"lodestone tracking");
        }
        log(mode[stage]+" engineRPM=32/32 propRPM="+rpm+" gear="+w.getBlockState(hub.offset(-6,0,-4))+
            (stage==5?" wire="+w.getBlockState(hub.offset(-7,0,-6)):""));
        for(int i=0;i<2;i++)check(rpm.get(i)==expected[stage][i],mode[stage]+" RPM "+rpm);
        switch(stage++){
            case 0 -> {lever(p,-6,-1);lever(p,6,-1);}
            case 1 -> {lever(p,-6,1);lever(p,6,-1);lever(p,6,1);}
            case 2 -> {lever(p,-6,-1);lever(p,6,1);}
            case 3 -> lever(p,-6,1);
            case 4 -> {navigation(p,-6,-1);navigation(p,6,1);}
            case 5 -> {for(int x:new int[]{-7,7})w.removeBlock(hub.offset(x,0,-6),false);}
            case 6 -> {log("PASS stationary rig with lever, nav table and wire removal");return true;}
            default -> throw new AssertionError();
        }
        return false;
    }
}
