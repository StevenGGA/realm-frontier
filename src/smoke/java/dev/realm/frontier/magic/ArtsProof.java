package dev.realm.frontier.magic;

import dev.realm.frontier.Panel;
import dev.realm.frontier.magic.Practice.Art;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;

/** Integrated proof only. The selected slot and the player's own draft are never edited. */
public final class ArtsProof {
    private ArtsProof() {}
    private static final ResourceLocation SWORD = ResourceLocation.fromNamespaceAndPath("tconstruct", "sword");
    private static final String TCON = "slimeknights.tconstruct.library.";

    private static void check(boolean ok, String why) {
        if (!ok) throw new IllegalStateException("ARTS " + why);
    }

    private static Practice isolated(ServerPlayer p) {
        var server = p.server;
        String name = server.getWorldData().getLevelName();
        check(Boolean.getBoolean("realm.smoke") && server.isSameThread() && server.isSingleplayer()
            && !server.isPublished() && server.getPlayerCount() == 1 && server.isSingleplayerOwner(p.getGameProfile())
            && p.isAlive() && !p.isFakePlayer() && !p.isSpectator() && name.startsWith("Proof-")
            && name.equals("Proof-" + UUID.fromString(name.substring(6)))
            && server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize()
                .endsWith(Path.of("smoke-game-dev4","saves",name)), "requires isolated Proof owner");
        Practice path = Practice.of(p);
        check(path.selected() > 0 && path.knows(path.active()), "no learned spell selected");
        return path;
    }

    private static void click(ServerPlayer p, String prefix) {
        check(p.containerMenu instanceof Panel, "missing panel for " + prefix);
        Panel menu = (Panel)p.containerMenu;
        for (int i = 0; i < menu.size(); ++i) {
            if (menu.icon(i).getHoverName().getString().startsWith(prefix)) {
                check(menu.clickMenuButton(p,i), "rejected " + prefix);
                return;
            }
        }
        throw new IllegalStateException("ARTS missing " + prefix);
    }

    // The mod is optional on the compile classpath. Use its real populated tool factory at runtime.
    private static ItemStack sword() {
        var item = BuiltInRegistries.ITEM.getOptional(SWORD);
        if (item.isEmpty()) return new ItemStack(Items.IRON_SWORD);
        try {
            var id = Class.forName(TCON+"materials.definition.MaterialId");
            var variant = Class.forName(TCON+"materials.definition.MaterialVariant");
            Object iron = id.getConstructor(String.class,String.class).newInstance("tconstruct","iron");
            Object material = variant.getMethod("of",id,String.class).invoke(null,iron,"");
            var builder = Class.forName(TCON+"tools.helper.ToolBuildHandler");
            var tool = Class.forName(TCON+"tools.item.IModifiable");
            var sword = (ItemStack) builder.getMethod("createSingleMaterial",tool,variant)
                .invoke(null,item.get(),material);
            check(!sword.isEmpty() && sword.is(item.get()), "iron sword factory returned no tool");
            return sword;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("ARTS Tinkers sword construction",e);
        }
    }

    private static String materials(ItemStack sword) {
        if (sword.is(Items.IRON_SWORD)) return "vanilla";
        try {
            var tool = Class.forName(TCON+"tools.nbt.ToolStack");
            Object stack = tool.getMethod("copyFrom",ItemStack.class).invoke(null,sword);
            Object parts = tool.getMethod("getMaterials").invoke(stack);
            List<?> list = (List<?>)parts.getClass().getMethod("getList").invoke(parts);
            check(!list.isEmpty() && !((boolean) tool.getMethod("isBroken").invoke(stack)), "empty/broken tool");
            for (Object part : list) {
                Object id = part.getClass().getMethod("getId").invoke(part);
                check("tconstruct:iron".equals(id.toString()),"unexpected material " + id);
            }
            return "tconstruct:iron x" + list.size();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("ARTS validating Tinkers sword",e);
        }
    }

    private static void bindings(Practice path) {
        for (Art art : Art.values()) {
            check(path.bound(art) == path.selected() && path.form(art).equals(path.active()), "lost " + art);
        }
        check(!path.resting(), "still sheathed");
    }

    public static void prepare(ServerPlayer p) {
        Practice path = isolated(p);
        int slot = path.selected();
        Weave shape = path.active();
        var position = p.position();
        var inv = p.getInventory();
        int free = inv.getFreeSlot();
        check(free >= 0 && inv.countItem(Items.AMETHYST_SHARD) == 0, "need empty slot and no prior shards");
        ItemStack sample = sword();
        String metal = materials(sample);
        var held = p.getOffhandItem();
        try {
            for (Art art : Art.values()) {
                Magic.openArts(p);
                click(p,art.title);
            }
            bindings(path);
            Magic.openArts(p);
            click(p,"全部收功");
            check(path.resting(),"suspend");
            Magic.openArts(p);
            click(p,"恢复行功");
            bindings(path);
            p.setItemInHand(InteractionHand.OFF_HAND,sample);
            inv.setItem(free,new ItemStack(Items.AMETHYST_SHARD));
            Magic.openArts(p);
            click(p,"炼器 · 武器刻术");
            click(p,"刻术 · 副手");
            check(inv.getItem(free).isEmpty() && Temper.imprint(sample).equals(shape), "imprint or reagent debit");
            check(metal.equals(materials(sample)), "tool changed");
            inv.setItem(free,sample.copy());
        } finally {
            p.setItemInHand(InteractionHand.OFF_HAND,held);
            p.closeContainer();
            inv.setChanged();
            p.inventoryMenu.broadcastChanges();
        }
        check(path.selected()==slot && path.active().equals(shape) && position.equals(p.position()),"selected/position");
        System.out.println("REALM_PROOF ARTS prepared bindings=4 toggle=ok debit=1 sword="
            + BuiltInRegistries.ITEM.getKey(sample.getItem()) + " materials=" + metal + " slot=" + slot);
    }

    private static int engravedSlot(ServerPlayer p, Practice path) {
        var inv = p.getInventory();
        int free = -1;
        for (int i=0; i<inv.items.size(); ++i) {
            if (Temper.imprint(inv.getItem(i)).equals(path.active())) {
                check(free == -1,"duplicate engraved sword");
                free = i;
            }
        }
        check(free >= 0,"engraved sword missing");
        return free;
    }

    /** Invoke only our handlers with event fixtures. The zombie never joins the world. */
    public static void actions(ServerPlayer p) {
        Practice path = isolated(p);
        bindings(path);
        int slot = path.selected();
        Weave shape = path.active();
        var oldPos = p.position();
        var oldMotion = p.getDeltaMovement();
        boolean oldMarked = p.hurtMarked;
        var oldHand = p.getMainHandItem();
        var sample = p.getInventory().getItem(engravedSlot(p,path)).copy();
        int initial = path.energy();
        int step = Arts.cost(Art.STEP,shape), guard = Arts.cost(Art.WARD,shape), hit = Arts.cost(Art.STRIKE,shape);
        check(initial >= step + guard + hit, "insufficient energy for three triggers");
        var target = new Zombie(p.serverLevel());
        target.setPos(p.getX(), p.getY(), p.getZ());
        var source = p.damageSources();
        var blow = new LivingDamageEvent.Pre(p, new DamageContainer(source.mobAttack(target),5f));
        var struck = new LivingDamageEvent.Post(target, new DamageContainer(source.playerAttack(p),4f));
        Vec3 base = new Vec3(0,.42,0);
        Vec3 extra;
        boolean detached = false;
        try {
            p.setDeltaMovement(base);
            Arts.jump(new LivingEvent.LivingJumpEvent(p));
            extra = p.getDeltaMovement().subtract(base);
            check(extra.lengthSqr() > 1e-6 && extra.lengthSqr() <= .360001 && p.hurtMarked
                && path.energy() == initial-step, "jump impulse or energy " + extra);
            Arts.jump(new LivingEvent.LivingJumpEvent(p));
            check(path.energy() == initial-step && p.getDeltaMovement().subtract(base).equals(extra), "double jump");
            p.setDeltaMovement(oldMotion);
            p.hurtMarked = oldMarked;

            Arts.guard(blow);
            float reduced = blow.getNewDamage();
            check(reduced >= 2.25f && reduced < 5f && path.energy() == initial-step-guard, "guard reduction " + reduced);
            Arts.guard(blow);
            check(blow.getNewDamage() == reduced && path.energy() == initial-step-guard, "double guard");

            // Isolate the weapon from the identical arm binding. The selected spell stays live.
            path.unbind(Art.STRIKE);
            detached = true;
            p.setItemInHand(InteractionHand.MAIN_HAND, sample);
            var cooldown = Magic.session(p).arts;
            Arts.strike(struck,p,cooldown);
            Vec3 push = target.getDeltaMovement();
            check(push.lengthSqr() > 1e-6 && push.lengthSqr() <= 1 && target.hasImpulse
                && path.energy() == initial-step-guard-hit, "engraved melee impulse or energy " + push);
            check(path.bind(Art.STRIKE,shape),"restore arms");
            detached = false;
            p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            Arts.strike(struck,p,cooldown);
            check(target.getDeltaMovement().equals(push) && path.energy() == initial-step-guard-hit,
                "same hit retriggered bare arm");
        } finally {
            p.setDeltaMovement(oldMotion);
            p.hurtMarked = oldMarked;
            p.setItemInHand(InteractionHand.MAIN_HAND,oldHand);
            if (detached) path.bind(Art.STRIKE,shape);
        }
        bindings(path);
        check(path.selected()==slot && path.active().equals(shape) && oldPos.equals(p.position())
            && oldMotion.equals(p.getDeltaMovement()) && p.getMainHandItem()==oldHand,"action restoration");
        System.out.println("REALM_PROOF ARTS actions direct event fixtures jump_delta=" + extra
            + " guard=5->" + blow.getNewDamage() + " weapon_delta=" + target.getDeltaMovement()
            + " energy=" + initial + "->" + path.energy() + " retriggers=0");
    }

    public static void reload(ServerPlayer p) {
        Practice path = isolated(p);
        bindings(path);
        var inv = p.getInventory();
        int free = engravedSlot(p,path);
        ItemStack sample = inv.getItem(free);
        var expected = sword();
        check(sample.is(expected.getItem()) && materials(expected).equals(materials(sample)), "lost original parts");
        var held = p.getOffhandItem();
        int count = inv.countItem(Items.AMETHYST_SHARD);
        inv.setItem(free,ItemStack.EMPTY);
        try {
            p.setItemInHand(InteractionHand.OFF_HAND,sample);
            Magic.openArts(p);
            click(p,"炼器 · 武器刻术");
            click(p,"洗去器印 · 副手");
            check(Temper.imprint(sample).load() == 0 && inv.countItem(Items.AMETHYST_SHARD) == count, "removal/refund");
            check(materials(sample).equals(materials(expected)),"removal damaged materials");
        } finally {
            p.setItemInHand(InteractionHand.OFF_HAND,held);
            p.closeContainer();
            inv.setChanged();
            p.inventoryMenu.broadcastChanges();
        }
        System.out.println("REALM_PROOF ARTS reloaded bindings=4 imprint=ok removed=ok retained=" + materials(sample));
    }
}
