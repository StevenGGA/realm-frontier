package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;
import dev.realm.frontier.Panel;
import dev.realm.frontier.fleet.*;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.simulated_team.simulated.content.blocks.physics_assembler.PhysicsAssemblerBlockEntity;
import java.lang.reflect.Method;
import java.util.*;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;

/** Isolated test only. The fixture ends at the quay. No test routine places, repairs,
 * moves or assembles a ship block. All hull changes go through the real shipyard. */
public final class DeepBuild {
    private static final int TILE = 14;
    private static final long BUDGET = 10_000_000L;
    private Hulls.Design design;
    private List<Map.Entry<BlockPos,BlockState>> cells;
    private Town town;
    private Plot plot;
    private Person builder;
    private BarrelBlockEntity depot;
    private BlockPos origin, gate, base;
    private UUID ship;
    private int phase, batches, wait, checked;
    private long clock, last = Long.MIN_VALUE, started, settleUntil;
    private Iterator<BlockPos> inspection;
    private Method matches, equipment;
    public BlockPos base() { return base; }
    public UUID ship() { return ship; }

    private static void log(String msg) { System.out.println("REALM_DEEP_BUILD " + msg); }
    private static void check(boolean ok, String msg) { if (!ok) throw new AssertionError("DeepBuild: " + msg); }

    public boolean tick(ServerPlayer p, BlockPos water, String id) {
        var server = p.server;
        var w = p.serverLevel();
        var name = server.getWorldData().getLevelName();
        check(Boolean.getBoolean("realm.smoke") && server instanceof IntegratedServer local && !local.isPublished()
            && server.isSameThread() && server.isSingleplayer() && server.getPlayerCount() == 1
            && server.isSingleplayerOwner(p.getGameProfile()) && w == server.overworld()
            && name.startsWith("Proof-") && server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize()
                .endsWith(java.nio.file.Path.of("smoke-game-dev4","saves",name)), "not a private smoke world");
        check(id.equals("lu_jiang") || id.equals("han_yue"), "unknown ship " + id);
        if (ship != null) return true;
        check(p.isAlive() && p.mayBuild() && !p.isCreative() && !p.isSpectator(), "survival owner required");
        if (last == w.getGameTime()) return false; // multiple client callbacks cannot buy another server tick
        last = w.getGameTime();
        if (design == null) {
            started = System.nanoTime();
            design = Objects.requireNonNull(YardPlans.get(id), "missing " + id);
            cells = List.copyOf(YardPlans.blocks(design).entrySet());
            origin = water.above(2).immutable();
            gate = water.west(14 + FleetPlans.size(design).halfBeam()).above();
            log(id + " drawing loaded cells=" + cells.size() + " quay=" + gate + " keel=" + origin);
            return false;
        }
        check(design.id().equals(id) && origin.equals(water.above(2)), "changed drawing or slip");
        if (phase == 0) {
            if (!w.hasChunksAt(gate.offset(-36,-1,-8),gate.offset(8,16,8))
                || !w.hasChunksAt(origin.offset(YardPlans.min(design)).offset(-1,-17,-1),
                    origin.offset(YardPlans.max(design)).offset(1,1,1))) {
                check(++wait < 400,"load the entire yard and slip including margin at " + gate);
                return false;
            }
            fixture(p);
            phase = 1; wait = 0;
            return false;
        }
        check(Works.depot(w,town) == depot && town.plots.get(TILE) == plot && Shipyard.owner(w,town) == p,
            "lost town registration/depot");
        var v = Residents.present(w,town,builder);
        if (v == null) {
            check(++wait < 160,"villager not ticking at " + gate);
            return false;
        }
        if (phase == 1) {
            if(Dock.pending(plot)){
                var job=plot.dock;
                var payments=Dock.needed(plot);
                if(depot.isEmpty())supply(payments);
                clock=Math.max(clock+20,job.next);
                int cursor=job.done;
                check(Dock.ready(w,town)&&Dock.work(w,town,builder,v,clock),"pier stopped "+job.note);
                if(cursor==job.done&&Dock.pending(plot)){
                    check(++wait<200,"pier path "+job.note);return false;
                }
                check(depot.isEmpty(),"surplus payment at pier "+cursor);
                if(!Dock.pending(plot)){
                    verifyPier(w);log("PASS resident pier before order stage="+plot.stage+" cells="+PierPlan.blocks(plot.stage,1,1).size());
                }
                return false;
            }
            action(p,"下单 · " + design.title() + " · ");
            var o = plot.ship;
            check(o != null && o.paused && o.pendingSurvey() && o.done == 0
                && o.id.equals(id) && o.origin.equals(origin), "wrong or rejected order: " + town.notice);
            phase = 2;
        } else if (phase == 2) {
            action(p,"派营造工");
            check(!plot.ship.paused && !plot.ship.manual && depot.isEmpty(), "resident order rejected");
            phase = 3;
        } else if (phase == 3) {
            construct(w,v);
        } else if (phase == 4) {
            if (w.getGameTime() >= settleUntil) inspect(w);
        } else if (phase == 5) {
            launch(p);
            return true;
        }
        return false;
    }

    private static void stand(ServerPlayer p, BlockPos pos) {
        p.teleportTo(pos.getX()+.5,pos.getY(),pos.getZ()+.5);
    }

    private void fixture(ServerPlayer p) {
        var w = p.serverLevel();
        var book = TownBook.get(p.server);
        check(book.towns.isEmpty(),"existing settlement");
        var centre = gate.west(34);
        town = new Town(UUID.randomUUID(),p.getUUID(),centre,"远洋试造");
        plot = new Plot(Zone.WHARF);
        plot.quarterTurns = 1;
        plot.stage = ShipClass.of(design.id()).stage;
        plot.built = true;
        town.plots.put(TILE,plot);
        check(town.spot(TILE).equals(gate) && gate.east(10).below().equals(Landing.berth(w,gate,plot)),
            "expected clear east berth at " + gate.east(10).below());
        stand(p,centre.north(2));
        check(w.isEmptyBlock(centre) && w.setBlockAndUpdate(centre,Blocks.BARREL.defaultBlockState()),"depot " + centre);
        depot = (BarrelBlockEntity)w.getBlockEntity(centre);
        depot.getPersistentData().putUUID(Works.STAMP,town.seal);
        depot.setChanged();
        book.towns.put(town.seal,town);
        for (var e : Works.completed(town,TILE).blocks().entrySet()) {
            var at = e.getKey();
            if (!w.isEmptyBlock(at) || !w.setBlock(at,e.getValue(),Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE))
                throw mismatch(w,at,e.getValue(),"shore fixture");
        }
        Landing.commission(w,town,TILE);
        Dock.follow(w,town,TILE,plot);
        check(Works.intact(w,town,TILE,Zone.WHARF) && Dock.pending(plot),"shore yard " + gate);
        supply(Map.of(Items.WHITE_BED,1,Items.BREAD,3));
        var reason = Works.shelter(p,town);
        check(Works.campReady(w,town),"camp at " + centre + " / " + reason);
        reason = Residents.arrive(w,town,null);
        check(reason == null && town.living() == 1 && depot.isEmpty(),"registered settler / " + reason);
        builder = town.people.get(town.governor);
        check(builder.job == Job.BUILD && w.getEntity(builder.id) instanceof Villager,"builder registration");
        var worker = (Villager)w.getEntity(builder.id);
        if (!working(w.getDayTime(),builder.night)) w.setDayTime(3000);
        stand(p,gate.west(4).above());
        worker.teleportTo(gate.getX()+.5,gate.getY()+1,gate.getZ()+.5);
        book.setDirty();
        clock = w.getGameTime();
        log("fixture ready shore=" + plot.stage + " builder=" + builder.id + " pier commissioned");
    }

    private void action(ServerPlayer p, String title) {
        City.orders(p,town);
        try {
            choose(p,"已建 · ");
            choose(p,title);
        } finally { p.closeContainer(); }
    }

    private static void choose(ServerPlayer p, String prefix) {
        var menu = (Panel)p.containerMenu;
        for (int i = 0; i < menu.size(); i++) {
            if (!menu.icon(i).getHoverName().getString().startsWith(prefix)) continue;
            check(menu.clickMenuButton(p,i),"menu rejected " + prefix);
            return;
        }
        throw new AssertionError("missing menu entry " + prefix);
    }

    private void supply(Map<Item,Integer> cost) {
        check(depot.isEmpty(),"refusing to replace stock");
        int slot = 0;
        for (var e : cost.entrySet()) {
            for (int left = e.getValue(); left > 0;) {
                int amount = Math.min(left,e.getKey().getDefaultMaxStackSize());
                check(slot < depot.getContainerSize(),"depot overflow " + cost);
                depot.setItem(slot++,new ItemStack(e.getKey(),amount));
                left -= amount;
            }
        }
        depot.setChanged();
    }

    private void construct(ServerLevel w, Villager v) {
        var order = plot.ship;
        long deadline = System.nanoTime() + BUDGET;
        for (int step = 0; step < 8; step++) {
            clock = Math.max(clock+20,order.next);
            if (order.pendingSurvey()) {
                int before = order.scanned;
                Shipyard.tick(w,town,clock);
                check(order.scanned > before && order.done == 0 && depot.isEmpty(),"survey stopped " + order.note);
                if (order.surveyed) log("survey complete columns=" + order.scanned + " no stock taken");
            } else {
                int from = order.done;
                var batch = Shipyard.batch(cells,order);
                if (depot.isEmpty()) supply(batch.cost());
                check(Shipyard.ready(w,town),"bad batch " + from + " / " + Works.shortageExact(depot,batch));
                boolean worked = Shipyard.work(w,town,builder,v,clock);
                if (worked && order.done == from && v.distanceToSqr(gate.above().getCenter()) > 16) return;
                if (!worked || order.done != from + batch.blocks().size()) {
                    for (var e : batch.blocks().entrySet())
                        if (!w.isEmptyBlock(e.getKey())) throw mismatch(w,e.getKey(),e.getValue(),order.note);
                    var e = batch.blocks().entrySet().iterator().next();
                    throw mismatch(w,e.getKey(),e.getValue(),"batch " + from + " / " + order.note);
                }
                int buckets = batch.cost().getOrDefault(Items.WATER_BUCKET,0);
                if (buckets > 0) {
                    check(depot.countItem(Items.BUCKET) == buckets && buckets == 6,"empty bucket returns");
                    check(Works.trade(depot,Map.of(Items.BUCKET,buckets),null,0),"remove returned buckets");
                }
                check(depot.isEmpty(),"unpaid or surplus material at " + from);
                for (var e : batch.blocks().entrySet()) {
                    if (!w.getBlockState(e.getKey()).is(e.getValue().getBlock()))
                        throw mismatch(w,e.getKey(),e.getValue(),"paid batch " + from);
                }
                if (++batches % 64 == 0 || order.done == cells.size())
                    log("resident batches=" + batches + " cells=" + order.done + "/" + cells.size());
                if (order.done == cells.size()) {
                    check(order.paused && depot.isEmpty(),"completed order not sealed");
                    phase = 4;
                    settleUntil = w.getGameTime() + 12;
                    return;
                }
            }
            if (System.nanoTime() >= deadline) return;
        }
    }

    private AssertionError mismatch(ServerLevel w, BlockPos pos, BlockState expected, String why) {
        return new AssertionError(why + " at " + pos.toShortString() + " local=" + pos.subtract(origin).toShortString()
            + " expected=" + expected + " actual=" + w.getBlockState(pos));
    }

    // A diagnostic pass over a settled ship. Reuse the exact release predicates without
    // widening their visibility or calling the mutating launch entry a second time.
    private void inspect(ServerLevel w) {
        try {
            if (inspection == null) {
                var rules = Class.forName("dev.realm.frontier.fleet.FreightLaunch");
                matches = rules.getDeclaredMethod("matches",BlockState.class,BlockState.class);
                equipment = rules.getDeclaredMethod("equipment",ServerLevel.class,BlockPos.class,BlockState.class);
                matches.setAccessible(true);
                equipment.setAccessible(true);
                var lo = origin.offset(YardPlans.min(design)).offset(-1,-1,-1);
                var hi = origin.offset(YardPlans.max(design)).offset(1,1,1);
                var area = AABB.encapsulatingFullBlocks(lo,hi);
                for (var e : w.getAllEntities()) {
                    if (!e.isRemoved() && e.getBoundingBox().intersects(area))
                        throw new AssertionError("blocked slip " + e + " at " + e.blockPosition());
                }
                inspection = BlockPos.betweenClosed(lo,hi).iterator();
            }
            long deadline = System.nanoTime() + BUDGET;
            var plan = YardPlans.blocks(design);
            while (inspection.hasNext()) {
                var pos = inspection.next();
                var expected = plan.get(pos.subtract(origin));
                var actual = w.getBlockState(pos);
                if (expected == null) {
                    if (!actual.isAir()) throw mismatch(w,pos,Blocks.AIR.defaultBlockState(),"unplanned block");
                } else {
                    if (actual != expected && !(boolean)matches.invoke(null,actual,expected))
                        throw mismatch(w,pos,expected,"settled hull");
                    if (actual.hasBlockEntity()) {
                        String issue = (String)equipment.invoke(null,w,pos,actual);
                        if (issue != null) throw mismatch(w,pos,expected,issue);
                    }
                }
                if ((++checked & 511) == 0 && System.nanoTime() >= deadline) return;
            }
            phase = 5;
            log("settled slip checked=" + checked + " cells, next tick native launch");
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("release inspection",failure);
        }
    }

    private static ItemStack tool(ServerPlayer p, String id) {
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
        check(item != Items.AIR && p.getInventory().countItem(item) == 0,"unexpected tool " + id);
        int slot = p.getInventory().getFreeSlot();
        check(slot >= 0,"no free glue slot");
        var stack = new ItemStack(item);
        check(stack.isDamageableItem(),"glue is not damageable " + id);
        p.getInventory().setItem(slot,stack);
        return stack;
    }

    private void verifyPier(ServerLevel w) {
        check(plot.dock!=null&&plot.dock.stage==plot.stage&&!plot.dock.invalid&&plot.dock.lost.isEmpty(),"invalid pier");
        for(var e:PierPlan.blocks(plot.stage,1,1).entrySet()){
            var pos=gate.offset(e.getKey());
            if(!w.getBlockState(pos).is(e.getValue().getBlock()))throw mismatch(w,pos,e.getValue(),"pier");
        }
    }

    private void launch(ServerPlayer p) {
        var w = p.serverLevel();
        var container = Objects.requireNonNull(SubLevelContainer.getContainer(w));
        var before = new HashSet<UUID>();
        for (var level : container.getAllSubLevels()) before.add(level.getUniqueId());
        var honey = tool(p,"simulated:honey_glue");
        var glue = tool(p,"create:super_glue");
        var at = origin.offset(design.assembler());
        var machine = (PhysicsAssemblerBlockEntity)w.getBlockEntity(at);
        long now = System.nanoTime();
        log("BEGIN native assembly " + design.id() + " at " + at);
        action(p,design.title() + " · 组装下水");
        var created = container.getAllSubLevels().stream()
            .filter(l -> !before.contains(l.getUniqueId())).toList();
        check(plot.ship == null && created.size() == 1 && w.isEmptyBlock(at),
            "native launch refused: assembler=" + at + " reason=" + machine.getLastAssemblyException()
                + " new sublevels=" + created.size() + " state=" + w.getBlockState(at) + " owner=" + town.notice);
        var level = created.getFirst();
        var mapped = BlockPos.containing(level.logicalPose().transformPositionInverse(origin.getCenter()));
        for (var offset : List.of(design.assembler(),design.helm())) {
            var pos = mapped.offset(offset);
            var be = w.getBlockEntity(pos);
            check(Sable.HELPER.getContaining(w,pos) == level && be != null
                && p.getUUID().equals(be.getPersistentData().getUUID("RealmHelmOwner")), "owner stamp " + pos);
        }
        check(glue.getDamageValue() == 4 && honey.getDamageValue() == YardPlans.glue(design).size()-4,
            "wrong glue wear honey=" + honey.getDamageValue() + " super=" + glue.getDamageValue());
        check(Works.intact(w,town,TILE,Zone.WHARF) && Works.depot(w,town) == depot && depot.isEmpty(),
            "assembly took the quay or changed stock");
        verifyPier(w);
        base = mapped;
        ship = level.getUniqueId();
        log("PASS " + design.id() + " paid resident assembly batches=" + batches + " base=" + base + " ship=" + ship
            + " assemblyMs=" + (System.nanoTime()-now)/1_000_000 + " totalMs=" + (System.nanoTime()-started)/1_000_000);
    }
}
