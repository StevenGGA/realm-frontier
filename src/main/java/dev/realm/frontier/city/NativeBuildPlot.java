package dev.realm.frontier.city;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import dev.realm.frontier.Frontier;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Coordinates in both input maps are world coordinates. Never places a block or takes an item. */
record NativeBuildPlot(BlockPos origin,BlockPos min,BlockPos max,Map<BlockPos,BlockState> blocks) {
    private static final int LIMIT=300_000;

    private static BlockPos low(BlockPos a,BlockPos b){
        return new BlockPos(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()));
    }
    private static BlockPos high(BlockPos a,BlockPos b){
        return new BlockPos(Math.max(a.getX(),b.getX()),Math.max(a.getY(),b.getY()),Math.max(a.getZ(),b.getZ()));
    }
    static BlockPos origin(Map<BlockPos,BlockState> plan){
        if(plan==null||plan.isEmpty()||plan.size()>LIMIT)throw new IllegalArgumentException("蓝图为空或过大");
        return plan.keySet().stream().reduce(NativeBuildPlot::low).orElseThrow().immutable();
    }

    static NativeBuildPlot inspect(ServerPlayer p,IColony c,Map<BlockPos,BlockState> next,Map<BlockPos,BlockState> previous){
        var w=p.serverLevel();
        BlockPos origin=origin(next);
        if(previous==null||previous.size()>LIMIT)throw new IllegalArgumentException("上一期蓝图无效");
        var lo=previous.keySet().stream().reduce(origin,NativeBuildPlot::low);
        var hi=previous.keySet().stream().reduce(next.keySet().stream().reduce(origin,NativeBuildPlot::high),NativeBuildPlot::high);
        long x=1L+hi.getX()-lo.getX(),y=1L+hi.getY()-lo.getY(),z=1L+hi.getZ()-lo.getZ();
        if(x>136||z>136||y>96||x*y*z>LIMIT||w.isOutsideBuildHeight(lo)||w.isOutsideBuildHeight(hi))
            throw new IllegalArgumentException("图纸超出世界高度或单张蓝图上限");
        var site=new NativeBuildPlot(origin,lo,hi,new LinkedHashMap<>());
        site.checkArea(p,c);
        for(var entry:next.entrySet()){
            BlockPos pos=entry.getKey();
            BlockState state=entry.getValue();
            if(state==null)throw new IllegalArgumentException("缺少方块状态");
            if(state.isAir()&&!previous.containsKey(pos))continue;
            if(!"minecraft".equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace())
                    ||state.is(Blocks.BEDROCK)||state.is(Blocks.BARRIER)||state.is(Blocks.STRUCTURE_VOID)
                    ||state.is(Blocks.LAVA)||state.is(Blocks.FIRE)||state.is(Blocks.SOUL_FIRE)
                    ||state.is(Blocks.TNT)||state.getBlock() instanceof net.minecraft.world.level.block.GameMasterBlock)
                throw new IllegalArgumentException("请使用普通原版建筑材料 · "+pos.toShortString());
            site.include(p,pos,state,previous.get(pos));
        }
        for(var entry:previous.entrySet()){
            var pos=entry.getKey();
            // Never dig pits on upgrades or instruct the builder to clear inventories or farmland.
            if(next.containsKey(pos)||pos.getY()==lo.getY()||protectedState(entry.getValue()))continue;
            site.include(p,pos,Blocks.AIR.defaultBlockState(),entry.getValue());
        }
        if(site.blocks.isEmpty()||site.blocks.values().stream().allMatch(BlockState::isAir))
            throw new IllegalArgumentException("图纸没有可施工的实体方块");
        return site;
    }

    // This path accepts no user-provided states, custom NBT or replacements. Leave even matching
    // parts out of the blueprint on retry so a working inventory cannot be reset by a builder.
    static NativeBuildPlot mill(ServerPlayer p,IColony c,BlockPos center){
        var w=p.serverLevel();
        var next=NativeMill.plan(center);
        var lo=origin(next);
        var hi=next.keySet().stream().reduce(lo,NativeBuildPlot::high);
        if(w.isOutsideBuildHeight(lo)||w.isOutsideBuildHeight(hi))throw new IllegalArgumentException("安装位置超出建筑高度");
        var site=new NativeBuildPlot(lo,lo,hi,new LinkedHashMap<>());
        site.checkArea(p,c);
        for(var cell:next.entrySet()){
            var pos=cell.getKey();
            if(!Frontier.allowed(p,pos))throw new IllegalArgumentException("设备区受保护 · "+pos.toShortString());
            var actual=w.getBlockState(pos);
            if(matches(actual,cell.getValue())){
                if(actual.hasBlockEntity()&&(w.getBlockEntity(pos)==null||w.getBlockEntity(pos).isRemoved()))
                    throw new IllegalArgumentException("已有设备未就绪 · "+pos.toShortString());
                continue;
            }
            if(!actual.isAir()||w.getBlockEntity(pos)!=null)
                throw new IllegalArgumentException("请先核对占位方块或设备朝向 · "+pos.toShortString());
            site.include(p,pos,cell.getValue(),null);
        }
        if(site.blocks.isEmpty())throw new IllegalArgumentException("手摇磨已装齐，无需再次派工");
        return site;
    }

    private void checkArea(ServerPlayer owner,IColony colony){
        var w=owner.serverLevel();
        var cm=IColonyManager.getInstance();
        var towns=TownBook.get(owner.server).towns.values();
        var buildings=colony.getServerBuildingManager().getBuildings().values();
        for(var job:colony.getWorkManager().getWorkOrders().values()){
            var at=job.getLocation();
            var box=job.getBoundingBox();
            if((at!=null&&at.getX()>=min.getX()&&at.getX()<=max.getX()&&at.getZ()>=min.getZ()&&at.getZ()<=max.getZ())
                    ||(box!=null&&box.maxX>=min.getX()&&box.minX<max.getX()+1
                    &&box.maxZ>=min.getZ()&&box.minZ<max.getZ()+1))
                throw new IllegalArgumentException("与原生工单 #"+job.getID()+" 重叠，请先完工或在市政厅取消");
        }
        // The MineColonies construction tape may be placed one column outside each edge.
        for(int x=min.getX()-1;x<=max.getX()+1;x++)for(int z=min.getZ()-1;z<=max.getZ()+1;z++){
            var at=new BlockPos(x,min.getY(),z);
            if(!w.hasChunkAt(at))throw new IllegalArgumentException("请先加载工地和外围一格 · "+at.toShortString());
            if(!w.getWorldBorder().isWithinBounds(at)||Works.protectsSpawn(w,at)||!w.mayInteract(owner,at)
                    ||cm.getColonyByPosFromWorld(w,at)!=colony)
                throw new IllegalArgumentException("工地及外围一格须完整位于本殖民地可建区 · "+at.toShortString());
            for(var t:towns){
                if(t.charter.overlaps(null,t,at)||Dock.protects(w,t,at))
                    throw new IllegalArgumentException("与自由镇或船坞重叠 · "+at.toShortString());
            }
            if(x<min.getX()||x>max.getX()||z<min.getZ()||z>max.getZ())continue;
            for(var hut:buildings){
                var hp=hut.getPosition();
                var test=new BlockPos(x,Math.clamp(hp.getY(),min.getY(),max.getY()),z);
                if(hp.getX()==x&&hp.getZ()==z||hut.isInBuilding(test))
                    throw new IllegalArgumentException("占用原生建筑范围 · "+hp.toShortString());
            }
        }
    }

    private void include(ServerPlayer owner,BlockPos pos,BlockState target,BlockState prior){
        if(!Frontier.allowed(owner,pos))throw new IllegalArgumentException("此处受保护 · "+pos.toShortString());
        var w=owner.serverLevel();
        var actual=w.getBlockState(pos);
        if(matches(actual,target)){
            // Keep the original inventory/NBT and live plant, not an empty schematic copy.
            if(!protectedState(actual)&&!target.isAir())blocks.put(pos.immutable(),target);
            return;
        }
        if(protectedState(actual)||w.getBlockEntity(pos)!=null)
            throw new IllegalArgumentException("不能移除容器、耕地、植物或液体 · "+pos.toShortString());
        if(!(Works.clear(actual)||pos.getY()==min.getY()&&natural(actual)||prior!=null&&matches(actual,prior)))
            throw new IllegalArgumentException("请先清理非图纸方块 · "+pos.toShortString());
        blocks.put(pos.immutable(),target);
    }

    private static boolean natural(BlockState s){
        return s.is(BlockTags.BASE_STONE_OVERWORLD)||s.is(Blocks.GRASS_BLOCK)||s.is(Blocks.DIRT)
            ||s.is(Blocks.COARSE_DIRT)||s.is(Blocks.ROOTED_DIRT)||s.is(Blocks.PODZOL)
            ||s.is(Blocks.SAND)||s.is(Blocks.RED_SAND)||s.is(Blocks.GRAVEL)||s.is(Blocks.MUD)
            ||s.is(Blocks.SANDSTONE)||s.is(Blocks.RED_SANDSTONE)||s.is(Blocks.CLAY);
    }

    private static boolean protectedState(BlockState s){
        return s.hasBlockEntity()||!s.getFluidState().isEmpty()||s.getBlock() instanceof AbstractCauldronBlock
            ||s.getBlock() instanceof CropBlock||s.getBlock() instanceof SaplingBlock||s.is(Blocks.FARMLAND)
            ||s.is(Blocks.SWEET_BERRY_BUSH)||s.is(Blocks.NETHER_WART)||s.is(Blocks.SUGAR_CANE);
    }

    /** Keep structural orientation, but allow fence connections, stair shape, crop growth and use. */
    static boolean matches(BlockState actual,BlockState wanted){
        if(actual==wanted)return true;
        if(!actual.is(wanted.getBlock()))return false;
        // A player can open a gate from either side. Vanilla reverses FACING without moving its hinges.
        if(actual.getBlock() instanceof net.minecraft.world.level.block.FenceGateBlock){
            var facing=net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
            if(actual.getValue(facing).getAxis()!=wanted.getValue(facing).getAxis())return false;
            actual=actual.setValue(facing,wanted.getValue(facing));
        }
        for(var prop:wanted.getProperties()){
            switch(prop.getName()){
                case "facing","axis","half","part","rotation","hinge","type","waterlogged","hanging" -> {
                    if(!actual.getValue(prop).equals(wanted.getValue(prop)))return false;
                }
            }
        }
        return true;
    }
}
