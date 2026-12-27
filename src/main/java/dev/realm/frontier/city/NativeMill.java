package dev.realm.frontier.city;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.millstone.MillstoneBlockEntity;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.state.BlockState;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;

/** Fixed, empty equipment for an existing native mill. All processing is owned by Create and vanilla. */
final class NativeMill {
    static final String ID="D03_MILL";
    static final String TITLE="山岩磨选厂 · 安装手摇磨";
    static final String BILL="整套需石磨、小齿轮、手摇曲柄、磨制安山岩各 1，漏斗、木桶各 2。交给建筑工小屋，缺件才补装。";
    private NativeMill(){}

    static BlockPos input(BlockPos center){return center.offset(2,4,-2);}
    static BlockPos output(BlockPos center){return center.offset(1,1,-2);}
    static BlockPos stone(BlockPos center){return center.offset(2,2,-2);}
    static BlockPos crank(BlockPos center){return center.offset(3,3,-2);}

    static Map<BlockPos,BlockState> plan(BlockPos center){
        Map<BlockPos,BlockState> parts=new LinkedHashMap<>();
        var barrel=Blocks.BARREL.defaultBlockState().setValue(FACING,Direction.SOUTH);
        var hopper=Blocks.HOPPER.defaultBlockState();
        parts.put(output(center),barrel);
        parts.put(stone(center).below(),hopper.setValue(HopperBlock.FACING,Direction.WEST));
        parts.put(crank(center).below(2),Blocks.POLISHED_ANDESITE.defaultBlockState());
        parts.put(stone(center),AllBlocks.MILLSTONE.getDefaultState());
        parts.put(crank(center).below(),AllBlocks.COGWHEEL.getDefaultState().setValue(AXIS,Direction.Axis.Y));
        parts.put(stone(center).above(),hopper.setValue(HopperBlock.FACING,Direction.DOWN));
        parts.put(crank(center),AllBlocks.HAND_CRANK.getDefaultState().setValue(FACING,Direction.UP));
        parts.put(input(center),barrel);
        return Collections.unmodifiableMap(parts);
    }

    static String problem(ServerLevel w,BlockPos center){
        for(var cell:plan(center).entrySet()){
            BlockPos b=cell.getKey();
            if(!w.hasChunkAt(b))return "请先加载设备区";
            var expected=cell.getValue();
            if(!NativeBuildPlot.matches(w.getBlockState(b),expected))
                return "缺件或方向不符 · "+expected.getBlock().getName().getString()+" "+b.toShortString();
            if(expected.hasBlockEntity()&&(w.getBlockEntity(b)==null||w.getBlockEntity(b).isRemoved()))
                return "设备方块实体未就绪 · "+b.toShortString();
        }
        return w.getBlockEntity(stone(center)) instanceof MillstoneBlockEntity?null:"石磨尚未就绪";
    }

    static String guide(ServerLevel w,BlockPos center){
        String issue=problem(w,center);
        String progress=issue!=null?issue:"石磨转速 "+Math.abs(((MillstoneBlockEntity)w.getBlockEntity(stone(center))).getSpeed())+" RPM";
        return progress+"\n从南面操作。把圆石放入上桶 "+input(center).toShortString()
            +"，空手按住曲柄 "+crank(center).toShortString()+"。\n砂砾由下漏斗送至左下桶 "+output(center).toShortString()
            +"。停机时检查漏斗是否被红石锁住、下桶是否已满。";
    }
}
