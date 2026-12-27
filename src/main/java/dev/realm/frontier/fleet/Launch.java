package dev.realm.frontier.fleet;

import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import dev.realm.frontier.Frontier;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.simulated_team.simulated.content.blocks.physics_assembler.PhysicsAssemblerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.AABB;

/** Owner-confirmed assembly of complete shipyard hulls. Never repair, clear or rebuild a failed slip. */
final class Launch {
    private Launch(){}
    static String checked(ServerPlayer owner,BlockPos origin,Hulls.Design d){
        var w=owner.serverLevel();
        if(w!=owner.server.overworld()||!owner.server.isSameThread()||!Frontier.allowed(owner,origin)
            ||Sable.HELPER.getContaining(w,origin)!=null)return "船台权限或位置已变化";
        if(YardPlans.freight(d))return FreightLaunch.checked(owner,origin,d);
        var tool=BuiltInRegistries.ITEM.get(ResourceLocation.parse("create:super_glue"));
        ItemStack stack=ItemStack.EMPTY;
        for(var s:owner.getInventory().items)if(s.is(tool)&&s.isDamageableItem()){stack=s;break;}
        if(stack.isEmpty())return "主背包需要机械动力强力胶";
        var a=FleetPlans.size(d);
        var lo=origin.offset(-a.halfBeam(),0,-a.halfLength());
        var hi=origin.offset(a.halfBeam(),a.top(),a.halfLength());
        if(!w.hasChunksAt(lo.offset(-1,-4,-1),hi.offset(1,1,1)))return "请加载船坞及四周一格";
        if(!w.getEntities((Entity)null,AABB.encapsulatingFullBlocks(lo,hi).inflate(.05),e->true).isEmpty())
            return "船坞内有实体或胶盒，请先清空";
        var plan=FleetPlans.blocks(d);
        // A one-block air gap prevents side attachments or adjacent glue carrying the dock away.
        for(var b:BlockPos.betweenClosed(lo.offset(-1,-1,-1),hi.offset(1,1,1))){
            var want=plan.get(b.subtract(origin));
            var state=w.getBlockState(b);
            if(want==null){
                if(!state.isAir())return "需净空船体内外一格 · "+b.toShortString();
                continue;
            }
            if(!state.is(want.getBlock())||!Frontier.allowed(owner,b))
                return "船体不符或受保护 · "+b.toShortString();
            if(w.getBlockEntity(b) instanceof BarrelBlockEntity box&&(box.getLootTable()!=null||!box.isEmpty()))
                return "下水前请清空货桶 · "+b.toShortString();
        }
        for(int z=-a.halfLength();z<=a.halfLength();z++)for(int x=-a.halfBeam();x<=a.halfBeam();x++){
            var b=origin.offset(x,-2,z);
            int depth=d.id().equals("chao_sheng")?3:2;
            for(int y=0;y<depth;y++)if(!w.getBlockState(b.below(y)).is(net.minecraft.world.level.block.Blocks.WATER)
                ||!w.getFluidState(b.below(y)).isSource())return "船下需 "+depth+" 格深的静水";
        }
        var at=origin.offset(d.assembler());
        if(!(w.getBlockEntity(at) instanceof PhysicsAssemblerBlockEntity machine)
            ||w.getBlockEntity(origin.offset(d.helm()))==null)return "无法识别装配器或船舵";
        var container=SubLevelContainer.getContainer(w);
        if(container==null)return "物理世界尚未就绪";
        int previous=container.getAllSubLevels().size();
        var glue=new SuperGlueEntity(w,SuperGlueEntity.span(lo,hi));
        if(!w.addFreshEntity(glue))return "船台拒绝粘合";
        Fleet.stamp(machine,owner);
        Fleet.stamp(w.getBlockEntity(origin.offset(d.helm())),owner);
        try {
            machine.assembleOrDisassemble();
        } finally {
            if(!glue.isRemoved()&&!w.isEmptyBlock(at))glue.discard();
        }
        if(machine.getLastAssemblyException()!=null||!w.isEmptyBlock(at)||container.getAllSubLevels().size()!=previous+1)
            return "装配未确认。检查装配器和船台，勿重复造船";
        stack.hurtAndBreak(1,w,owner,item->{});
        return null;
    }
}
