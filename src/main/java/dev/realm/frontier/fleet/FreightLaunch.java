package dev.realm.frontier.fleet;

import com.mojang.logging.LogUtils;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity;
import dev.realm.frontier.Frontier;
import dev.realm.frontier.boiler.ArcaneHeating;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlockEntity;
import dev.simulated_team.simulated.content.blocks.physics_assembler.PhysicsAssemblerBlockEntity;
import dev.simulated_team.simulated.content.blocks.portable_engine.PortableEngineBlockEntity;
import dev.simulated_team.simulated.content.entities.honey_glue.HoneyGlueEntity;
import dev.simulated_team.simulated.content.entities.honey_glue.HoneyGlueMaxSizing;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One synchronous commit on the server thread. The shipyard owns the order and the origin. */
final class FreightLaunch {
    private FreightLaunch() {}
    private static final String UNCERTAIN = "原生装配未确认，未扣胶。检查船台和船体，切勿重复造船";
    private record Glue(boolean honey, AABB bounds) {}
    private record Wear(ItemStack stack, int amount) {}

    static String checked(ServerPlayer owner, BlockPos origin, Hulls.Design d) {
        ServerLevel w = owner.serverLevel();
        var container = SubLevelContainer.getContainer(w);
        if (container == null) return "物理世界尚未就绪";
        if (YardPlans.get(d.id()) != d) return "船图已变化，请重新核对工单";
        var type = ShipClass.of(d.id());
        var lo = origin.offset(YardPlans.min(d));
        var hi = origin.offset(YardPlans.max(d));
        var min = lo.offset(-1, -1, -1);
        var max = hi.offset(1, 1, 1);
        if (w.isOutsideBuildHeight(min.below(type.depth)) || w.isOutsideBuildHeight(max)
            || !w.hasChunksAt(min.below(type.depth), max)) return "请加载整座船坞和四周一格，并检查高度";

        var glue = readGlue(d, lo);
        int honey = type == ShipClass.STEAM ? 24 : 36;
        if (glue.size() != honey + 4 || glue.stream().filter(Glue::honey).count() != honey)
            return "原图分段胶盒不符或超出服务器蜂蜜胶范围";
        var bill = new ArrayList<Wear>();
        if (!reserve(owner, bill, "simulated:honey_glue", honey) || !reserve(owner, bill, "create:super_glue", 4))
            return "主背包需要" + type.glue() + "，可用多支合计";

        var clearance = AABB.encapsulatingFullBlocks(min, max);
        var channel = clearance.expandTowards(0, -type.depth, 0);
        for (var ship : container.getAllSubLevels())
            if (ship.boundingBox().intersects(channel)) return "请先移开船坞和下水区内的其他船体";
        // Even a very large, externally placed glue may overlap the slip from a distant section.
        // Walk the loaded entities once at commit, never on the yard tick or during construction.
        for (Entity e : w.getAllEntities()) {
            if (e.isRemoved()) continue;
            if (e.getBoundingBox().intersects(e instanceof ServerPlayer ? channel : clearance))
                return "请先清空船坞内实体和额外胶盒，并让玩家离开下水区";
        }
        var plan = YardPlans.blocks(d);
        var local = new BlockPos.MutableBlockPos();
        for (var p : BlockPos.betweenClosed(min, max)) {
            local.set(p.getX() - origin.getX(), p.getY() - origin.getY(), p.getZ() - origin.getZ());
            var want = plan.get(local);
            var state = w.getBlockState(p);
            if (want == null) {
                if (!state.isAir()) return "请清空船内外额外方块，四周留一格空气 · " + p.toShortString();
                continue;
            }
            if (!Frontier.allowed(owner, p)) return "船体受保护 · " + p.toShortString();
            if (!matches(state, want)) return "船图、朝向或开关不符，请恢复原位 · " + p.toShortString();
            if (state.hasBlockEntity()) {
                String issue = equipment(w, p, state);
                if (issue != null) return issue + " · " + p.toShortString();
            }
        }
        for (var column : BlockPos.betweenClosed(lo, hi.atY(lo.getY()))) {
            for (int i = 0; i < type.depth; i++) {
                var p = column.below(i + 2);
                var water = w.getBlockState(p);
                if (!water.is(Blocks.WATER) || !water.getFluidState().isSource())
                    return "船下需 " + type.depth + " 格深静水 · " + p.toShortString();
            }
        }
        var at = origin.offset(d.assembler());
        var helm = origin.offset(d.helm());
        if (!(w.getBlockEntity(at) instanceof PhysicsAssemblerBlockEntity machine)
            || !(w.getBlockEntity(helm) instanceof LecternBlockEntity wheel)) return "无法识别装配器或船舵";
        for (var be : List.<BlockEntity>of(machine, wheel)) {
            var data = be.getPersistentData();
            if (data.contains(Fleet.OWNER) && (!data.hasUUID(Fleet.OWNER) || !owner.getUUID().equals(data.getUUID(Fleet.OWNER))))
                return "船舵或装配器已盖有其他船主印记";
        }
        return assemble(owner, origin, d, machine, wheel, glue, bill, container);
    }

    // Ignore neighbour-derived rendering (fences, vault size, tank windows, stair corners).
    // Check orientation, control positions, lock states and water sources against the sealed plan.
    private static final Set<String> FIXED = Set.of("axis", "axis_along_first", "facing", "face", "idle_high",
        "power", "powered", "lit", "enabled", "extended", "waterlogged", "level", "type", "half", "has_book");
    private static boolean matches(BlockState actual, BlockState expected) {
        if (actual == expected) return true;
        if (!actual.is(expected.getBlock())) return false;
        for (var property : expected.getProperties())
            if (FIXED.contains(property.getName()) && !actual.getValue(property).equals(expected.getValue(property)))
                return false;
        return true;
    }

    private static String equipment(ServerLevel w, BlockPos pos, BlockState state) {
        var be = w.getBlockEntity(pos);
        if (be == null || be.isRemoved()) return "设备未就绪";
        // Never realize a pending loot table while inspecting an empty hold.
        if (be instanceof RandomizableContainerBlockEntity loot && loot.getLootTable() != null)
            return "货柜带有战利品表";
        if (be instanceof Container c && !c.isEmpty() || be instanceof LecternBlockEntity l && !l.getBook().isEmpty())
            return "请清空容器和讲台";
        if (be instanceof ItemVaultBlockEntity vault) {
            var storage = vault.getInventoryOfBlock();
            for (int i = 0; i < storage.getSlots(); i++)
                if (!storage.getStackInSlot(i).isEmpty()) return "请清空两舷物品仓库";
        }
        if (be instanceof DockingConnectorBlockEntity dock && (dock.isLocked() || dock.hasOtherConnector()
            || dock.powered || !dock.isRetracted() || !dock.inventory.isEmpty() || w.hasNeighborSignal(pos)))
            return "请清空并收回对接器，关闭青杆";
        if (be instanceof CargoGate.Gate && !w.hasNeighborSignal(pos)) return "请打开红杆锁闭卸货闸";
        if (be instanceof PortableEngineBlockEntity pump && (!pump.inventory.isEmpty() || pump.getCurrentBurnTime() != 0))
            return "请清空辅机，等燃料耗尽";
        if (be instanceof FluidTankBlockEntity tank && tank.getTankInventory().getFluidAmount() != 0)
            return "请排空锅炉储罐";
        if (state.is(ArcaneHeating.HEATER.get()) && ArcaneHeating.seconds(w, pos) != 0)
            return "请等魔力炉座熄火";
        if (be instanceof EngineTelegraph.Receiver r && (r.live()
            || state.getValue(EngineTelegraph.POWER) != EngineTelegraph.idle(state))) return "请将车钟复位到停机";
        if (be instanceof KineticBlockEntity drive && drive.getTheoreticalSpeed() != 0)
            return "请将机组完全停转";
        return null;
    }

    // YardPlans checks NBT types and integral bounds against the hull. Instantiate only the
    // two glue types, never load schematic UUIDs, owners or arbitrary entity data into a level.
    private static List<Glue> readGlue(Hulls.Design d, BlockPos lo) {
        var result = new LinkedHashSet<Glue>();
        var entities = YardPlans.glue(d);
        var offset = Vec3.atLowerCornerOf(lo);
        for (int i = 0; i < entities.size(); i++) {
            var entry = entities.getCompound(i);
            var nbt = entry.getCompound("nbt");
            boolean honey = nbt.getString("id").equals("simulated:honey_glue");
            var centre = offset.add(vector(entry, "pos"));
            var box = new AABB(centre.add(vector(nbt, "From")), centre.add(vector(nbt, "To")));
            if (honey && HoneyGlueMaxSizing.checkBBMax(box)) return List.of();
            if (!result.add(new Glue(honey, box))) return List.of();
        }
        return List.copyOf(result);
    }

    private static Vec3 vector(CompoundTag tag, String key) {
        ListTag v = tag.getList(key, Tag.TAG_DOUBLE);
        return new Vec3(v.getDouble(0), v.getDouble(1), v.getDouble(2));
    }

    private static boolean reserve(ServerPlayer p, List<Wear> bill, String id, int need) {
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
        for (var stack : p.getInventory().items) {
            if (!stack.is(item) || !stack.isDamageableItem()) continue;
            int use = Math.min(need, stack.getMaxDamage() - stack.getDamageValue());
            if (use <= 0) continue;
            bill.add(new Wear(stack, use));
            need -= use;
            if (need == 0) return true;
        }
        return false;
    }

    private static String assemble(ServerPlayer owner, BlockPos origin, Hulls.Design d,
                                   PhysicsAssemblerBlockEntity machine, LecternBlockEntity wheel,
                                   List<Glue> glue, List<Wear> bill, SubLevelContainer container) {
        var w = owner.serverLevel();
        var previous = new HashSet<SubLevel>(container.getAllSubLevels());
        var temporary = new ArrayList<Entity>();
        var stamped = new HashMap<BlockPos, BlockEntity>();
        try {
            for (var g : glue) {
                Entity entity = g.honey ? new HoneyGlueEntity(w, g.bounds) : new SuperGlueEntity(w, g.bounds);
                temporary.add(entity);
                if (!w.addFreshEntity(entity) || entity.isRemoved()) return "船台拒绝放置胶盒，未扣胶";
            }
            for (var be : List.<BlockEntity>of(machine, wheel)) {
                if (!be.getPersistentData().contains(Fleet.OWNER)) {
                    stamped.put(be.getBlockPos(), be);
                    Fleet.stamp(be, owner);
                }
            }

            // Simulated searches and moves once, marks the primary assembler and re-creates the
            // glues in Sable's plot. Never synthesize a ship or move any blocks on a failed search.
            machine.assembleOrDisassemble();
            if (machine.getLastAssemblyException() != null || !w.isEmptyBlock(machine.getBlockPos()))
                return "原生装配器未完成，未扣胶。请检查装配器报错与服务器装配上限";
            var ships = container.getAllSubLevels();
            if (ships.size() != previous.size() + 1) return UNCERTAIN;
            var launched = ships.stream().filter(ship -> !previous.contains(ship)).findFirst().orElse(null);
            if (launched == null || launched.isRemoved()) return UNCERTAIN;
            for (var e : temporary)
                if (e instanceof SuperGlueEntity && !e.isRemoved()) return UNCERTAIN + " · 桨盘胶未转移";
            var base = BlockPos.containing(launched.logicalPose().transformPositionInverse(origin.getCenter()));
            var target = base.offset(d.assembler());
            var helm = base.offset(d.helm());
            if (Sable.HELPER.getContaining(w, target) != launched || Sable.HELPER.getContaining(w, helm) != launched
                || !(w.getBlockEntity(target) instanceof PhysicsAssemblerBlockEntity onBoard)
                || !(w.getBlockEntity(helm) instanceof LecternBlockEntity bridge)) return UNCERTAIN;
            Fleet.stamp(onBoard, owner);
            Fleet.stamp(bridge, owner);
            for (var e : YardPlans.blocks(d).entrySet()) {
                var p = base.offset(e.getKey());
                if (!w.isEmptyBlock(origin.offset(e.getKey())) || !w.hasChunkAt(p)
                    || !w.getBlockState(p).is(e.getValue().getBlock())) return UNCERTAIN + " · " + e.getKey().toShortString();
            }
        } catch (RuntimeException failure) {
            LogUtils.getLogger().error("Freighter assembly interrupted for {} at {}", d.id(), origin, failure);
            return UNCERTAIN;
        } finally {
            // Simulated copies used glue into the new plot. Only discard our exact source instances,
            // including surplus boxes over air and partially accepted placements.
            for (Entity e : temporary) if (!e.isRemoved()) e.discard();
            stamped.forEach((pos, be) -> {
                if (w.getBlockEntity(pos) == be) {
                    be.getPersistentData().remove(Fleet.OWNER);
                    be.setChanged();
                }
            });
        }
        for (var charge : bill) charge.stack.hurtAndBreak(charge.amount, w, owner, item -> {});
        return null;
    }
}
