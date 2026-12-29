package mcc.live;

import com.simibubi.create.content.equipment.potatoCannon.PotatoProjectileEntity;
import com.simibubi.create.content.kinetics.crafter.MechanicalCrafterBlockEntity;
import com.simibubi.create.content.kinetics.crafter.RecipeGridHandler;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.task.AdvancementTask;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import java.util.*;
import static mcc.live.Arts.*;

/** The only shared proof is the chapter IV FTB precision-mechanism task. */
final class MechTrial {
    private static final long BLUEPRINT_QUEST = 0x420000000004000AL;
    private static final long PRECISION_TASK = 0x43000004000A0001L;
    private static final String PART = "create:precision_mechanism";
    private static final String CANNON = "create:potato_cannon";
    private static final String BUILT = "artCannonBuilt";
    private static final String HIT = "artCannonHit";
    private static final String PLAN = "artCorePlan";
    private static final String COST = "黄铜锭 16、精密构件 4、铁板 16、红石块 2、钻石 1";

    private final MechanicalCrafterBlockEntity input;
    private final MechanicalCrafterBlockEntity output;
    private final int slot, count;
    private boolean inserted, running;

    private MechTrial(ServerPlayer p, MechanicalCrafterBlockEntity input, MechanicalCrafterBlockEntity output) {
        this.input=input;
        this.output=output;
        slot=p.getInventory().selected;
        count=p.getMainHandItem().getCount();
    }

    // Never load a neighbouring chunk on behalf of a trial, or walk an unbounded/cyclic chain.
    private static MechanicalCrafterBlockEntity outlet(ServerPlayer p, MechanicalCrafterBlockEntity cell) {
        Set<MechanicalCrafterBlockEntity> seen = new HashSet<>();
        while (seen.size()<64 && seen.add(cell)) {
            if (!p.level().isLoaded(cell.getBlockPos().relative(cell.getTargetDirection()))) return null;
            var next=RecipeGridHandler.getTargetingCrafter(cell);
            if (next==null) return cell;
            cell=next;
        }
        return null;
    }

    private static CompoundTag snapshot(ServerPlayer p, MechanicalCrafterBlockEntity cell) {
        CompoundTag tag=new CompoundTag();
        cell.write(tag,p.registryAccess(),false);
        return tag;
    }

    // Create 6.0.10 replaces GroupedItems with the actual recipe result BEFORE entering CRAFTING.
    private static boolean contains(CompoundTag tag,String id) {
        var grid=tag.getCompound("GroupedItems").getList("Grid",Tag.TAG_COMPOUND);
        for (int i=0; i<grid.size(); i++) {
            var stack=grid.getCompound(i).getCompound("item");
            if (id.equals(stack.getString("id")) && (!stack.contains("count") || stack.getInt("count")>0)) return true;
        }
        return false;
    }

    static void interact(ServerPlayer p, PlayerInteractEvent.RightClickBlock e) {
        if (e.getUseBlock()==TriState.FALSE || e.getUseItem()==TriState.FALSE || !p.canInteractWithBlock(e.getPos(),1)
                || !(p.level().getBlockEntity(e.getPos()) instanceof MechanicalCrafterBlockEntity cell)
                || cell.isVirtual() || cell.isRemoved()) return;
        var hand=e.getItemStack();
        if (hand.is(Items.DIAMOND) && p.isShiftKeyDown()) {
            // Consume this explicit ritual interaction, never insert the diamond into the machine.
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
            if (cell.getSpeed()==0) { Mcc.tell(p,"神机核心 · 请先接通动力。"); return; }
            assemble(p);
            return;
        }
        if (data(p).getBoolean(BUILT) || !PART.equals(item(hand)) || p.isShiftKeyDown()
                || !cell.getInventory().isEmpty() || !"IDLE".equals(snapshot(p,cell).getString("Phase"))) return;
        var last=outlet(p,cell);
        if (last!=null && "IDLE".equals(snapshot(p,last).getString("Phase")))
            state(p).machine=new MechTrial(p,cell,last);
        // Create still handles the normal material insertion, recipe and output.
    }

    private static boolean intact(ServerPlayer p,MechanicalCrafterBlockEntity cell) {
        return !cell.isRemoved() && cell.getLevel()==p.level() && p.level().isLoaded(cell.getBlockPos())
                && p.level().getBlockEntity(cell.getBlockPos())==cell;
    }

    /** Return false when the proof ends or becomes invalid. Only one chain per player is watched. */
    boolean observe(ServerPlayer p) {
        if (!intact(p,input) || !intact(p,output) || learned(p,5) || data(p).getBoolean(BUILT)) return false;
        var stack=input.getInventory().getItem(0);
        if (!inserted) {
            var after=p.getInventory().getItem(slot);
            if (after.getCount()!=count-1 || !after.isEmpty() && !PART.equals(item(after))) return false;
            if (!PART.equals(item(stack)) && !contains(snapshot(p,input),PART)) return false;
            inserted=true;
            hint(p,"神机降世 · 精密构件已入机，等待合成土豆加农炮");
        }
        if (!running && PART.equals(item(stack))) return true;
        var result=snapshot(p,output);
        String phase=result.getString("Phase");
        if ("IDLE".equals(phase)) return false;
        if (!running && outlet(p,input)!=output) return false;
        running=true;
        if (!"CRAFTING".equals(phase)) return true;
        if (output.getSpeed()==0) return true;
        if (!contains(result,CANNON) || output.isVirtual() || outlet(p,input)!=output) return false;
        data(p).putBoolean(BUILT,true);
        data(p).putLong("artCannonAt",time(p));
        Mcc.sync(p);
        Mcc.tell(p,"神机降世 · 动力合成器制成土豆加农炮。用它命中敌人。");
        return false;
    }

    static void hitEnemy(ServerPlayer p, PotatoProjectileEntity projectile) {
        var d=data(p);
        if (projectile.getOwner()!=p || !d.getBoolean(BUILT) || d.getBoolean(HIT) || learned(p,5)
                || time(p)-projectile.tickCount<d.getLong("artCannonAt")) return;
        d.putBoolean(HIT,true);
        Mcc.tell(p,"神机降世 · 土豆加农炮试射成功。");
        status(p);
        Mcc.sync(p);
    }

    private static boolean issuePlan(ServerPlayer p) {
        var d=data(p);
        if (d.getBoolean(PLAN)) return true;
        if (!d.getBoolean(BUILT) || !d.getBoolean(HIT) || !FTBTeamsAPI.api().isManagerLoaded()) return false;
        var file=ServerQuestFile.getInstance().orElse(null);
        var team=FTBTeamsAPI.api().getManager().getTeamForPlayer(p).orElse(null);
        if (file==null || team==null) return false;
        var completed=file.getNullableTeamData(team.getId());
        var quest=file.getQuest(BLUEPRINT_QUEST);
        var task=file.getTask(PRECISION_TASK);
        if (completed==null || completed.isLocked() || quest==null || !(task instanceof AdvancementTask)
                || !quest.getTasks().contains(task) || !quest.areDependenciesComplete(completed)
                || !completed.isCompleted(quest) || !completed.isCompleted(task)) return false;
        d.putBoolean(PLAN,true);
        d.putLong("artCoreQuest",BLUEPRINT_QUEST);
        d.putUUID("artCoreTeam",team.getId());
        Mcc.tell(p,"§6神机核心图纸已登记 §f· FTB「细齿轮的去处」已完成。");
        Mcc.sync(p);
        return true;
    }

    static void status(ServerPlayer p) {
        var d=data(p);
        if (learned(p,5)) { Mcc.tell(p,"神机降世 · 核心已装配，每次变身有 100 动力，不耗实物弹药。"); return; }
        if (!d.getBoolean(BUILT)) Mcc.tell(p,"神机降世 · 接通动力，主手亲自将精密构件放入对应的空格，造出土豆加农炮。");
        else if (!d.getBoolean(HIT)) Mcc.tell(p,"神机降世 · 用土豆加农炮命中一名敌人。");
        else if (!issuePlan(p)) Mcc.tell(p,"神机降世 · 请完成 FTB 第四章「细齿轮的去处」，再查奥义或装配。");
        else Mcc.tell(p,"神机核心 · 主手持钻石潜行右键转动的动力合成器，消耗"+COST+"。");
    }

    private static void assemble(ServerPlayer p) {
        var d=data(p);
        if (learned(p,5) || !d.getBoolean(BUILT) || !d.getBoolean(HIT) || !issuePlan(p)) { status(p); return; }
        var inventory=p.getInventory();
        var ids=new ArrayList<String>();
        var counts=new ArrayList<Integer>();
        for (var stack:inventory.items) { ids.add(item(stack)); counts.add(stack.getCount()); }
        var cost=ArtChecks.coreCost(ids,counts,inventory.selected);
        if (cost.isEmpty()) { Mcc.tell(p,"神机核心 · 材料不足，未扣料。主背包和快捷栏需要"+COST+"。"); return; }
        // No event or network callback between checking all 5 ingredients and committing the plan.
        cost.forEach((slot,amount)->inventory.items.get(slot).shrink(amount));
        inventory.setChanged();
        learn(p,5);
        p.containerMenu.broadcastChanges();
        sound(p,p.position(),SoundEvents.ANVIL_USE,0.85f);
    }
}
