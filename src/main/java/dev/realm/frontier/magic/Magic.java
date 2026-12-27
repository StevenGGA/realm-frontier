package dev.realm.frontier.magic;

import dev.realm.frontier.Panel;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import static net.minecraft.world.entity.ai.attributes.Attributes.BLOCK_INTERACTION_RANGE;
import static net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH;

public final class Magic {
    static final String MOD = "realmfrontier";
    static final String TOSS = "realmfrontier_thrower";
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD);
    public static final DeferredItem<Item> WAND = ITEMS.register("flow_wand", FlowWand::new);
    private static final ResourceLocation FOCUS = ResourceLocation.fromNamespaceAndPath(MOD, "focus");
    private static final ResourceLocation BODY = ResourceLocation.fromNamespaceAndPath(MOD, "body");

    private Magic() {}

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        modBus.addListener(Magic::network);
        IEventBus bus = NeoForge.EVENT_BUS;
        bus.addListener(Magic::tick);
        bus.addListener(Magic::battle);
        bus.addListener(Magic::impact);
        bus.addListener(Magic::toss);
        bus.addListener(Magic::logout);
        bus.addListener(Magic::dimension);
        bus.addListener(Arts::jump);
        bus.addListener(Arts::guard);
        bus.addListener(Arts::wake);
        bus.addListener(Relay::interact);
        bus.addListener(Relay::tick);
    }

    private static void network(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(Scroll.TYPE, Scroll.CODEC, (packet, context) -> {
            if (context.player() instanceof ServerPlayer p && holding(p)) {
                Channel channel = session(p).channel;
                if (channel != null) channel.scroll(p, packet.away());
            }
        });
    }

    public static void page(ServerPlayer p, Panel ui) { MagicMenu.page(p, ui); }
    public static void openArts(ServerPlayer p) { Arts.open(p); }
    public static int motorRPM(ServerPlayer p) { return Practice.of(p).motorRPM(); }
    public static void inspire(ServerPlayer p, int townType, String townName) {
        if (p.isFakePlayer() || !p.isAlive() || p.isSpectator() || townType < 0 || townType >= Tradition.values().length) return;
        Tradition craft = Tradition.values()[townType];
        if (Practice.of(p).hear(craft)) {
            p.sendSystemMessage(Component.literal(townName + " · 学到「" + craft.name + "」。在悟道 → 异乡见闻中查看工匠的难题。"));
        }
    }

    static void tell(ServerPlayer p, String message) {
        p.displayClientMessage(Component.literal(message), true);
    }

    static boolean holding(ServerPlayer p) {
        return p.isAlive() && !p.isSpectator() && p.isUsingItem() && p.getUseItem().is(WAND.get());
    }

    // Tethers never survive a player change. Values retain no player, level or entity references.
    private static final Map<ServerPlayer, Session> SESSIONS = new WeakHashMap<>();
    static final class Session {
        Channel channel;
        Lesson lesson;
        Vec3 position;
        int steps;
        int lastHit = -40;
        int nextGrab;
        final Arts.Cooldowns arts = new Arts.Cooldowns();
        int still;
    }
    static Session session(ServerPlayer p) { return SESSIONS.computeIfAbsent(p, ignored -> new Session()); }
    static boolean claimed(ServerPlayer player, Entity target) {
        for (var entry : SESSIONS.entrySet()) {
            ServerPlayer other = entry.getKey();
            Channel channel = entry.getValue().channel;
            if (other != null && other != player && channel != null && channel.matches(target) && holding(other)) return true;
        }
        return false;
    }
    private static void toss(ItemTossEvent event) {
        if (event.getPlayer() instanceof ServerPlayer p) event.getEntity().getPersistentData().putUUID(TOSS, p.getUUID());
    }
    private static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) SESSIONS.remove(p);
    }
    private static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) SESSIONS.remove(p);
    }
    private static void impact(ProjectileImpactEvent event) {
        if (event.getProjectile().getOwner() instanceof ServerPlayer p) {
            Session session = SESSIONS.get(p);
            if (session != null && session.channel != null && session.channel.matches(event.getProjectile())) {
                session.channel = null;
            }
        }
    }

    private static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p.isFakePlayer()) return;
        if (!p.isAlive() || p.isSpectator()) {
            SESSIONS.remove(p);
            return;
        }
        Session s = session(p);
        if (!holding(p)) {
            s.channel = null;
            if (p.tickCount % 4 == 0) Practice.of(p).recover();
        }
        if (p.tickCount % 20 != 1) return;

        Practice path = Practice.of(p);
        Vec3 pos = p.position();
        double moved = s.position == null ? 0 : s.position.subtract(pos).horizontalDistance();
        boolean quiet = s.position != null && s.position.distanceToSqr(pos) < .0025 &&
            p.onGround() && p.isShiftKeyDown() && !p.isPassenger() && !p.isUsingItem()
            && !p.isSleeping() && !p.getAbilities().flying && p.hurtTime == 0;
        s.still = quiet ? s.still + 1 : 0;
        if (s.still >= 3) {
            Arts.digest(p, path, 2);
            s.still = 0;
        }
        s.position = pos;
        if (p.onGround() && !p.isPassenger() && !p.getAbilities().flying) {
            boolean careful = p.isShiftKeyDown() && moved >= 0.18 && moved <= 2.5;
            boolean sprint = p.isSprinting() && moved >= 2.0 && moved <= 9.5;
            if (careful || sprint) {
                s.steps = careful ? Math.max(0, s.steps) + 1 : Math.min(0, s.steps) - 1;
                if (Math.abs(s.steps) == 3) {
                    train(p, path, careful, 1);
                    s.steps = 0;
                }
            }
        }
        applyBenefits(p, path);
    }

    private static void battle(LivingDamageEvent.Post event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || !p.isAlive() || p.isFakePlayer()
                || p.isSpectator() || !(event.getEntity() instanceof Enemy) || event.getNewDamage() < 1) return;
        Session s = session(p);
        Arts.strike(event, p, s.arts);
        if (p.tickCount - s.lastHit < 40) return;
        boolean ranged = event.getSource().getDirectEntity() instanceof Projectile && p.distanceToSqr(event.getEntity()) >= 64;
        boolean melee = event.getSource().getDirectEntity() == p && p.distanceToSqr(event.getEntity()) <= 36;
        if (!ranged && !melee) return;
        s.lastHit = p.tickCount;
        train(p, Practice.of(p), ranged, 2);
    }

    private static void train(ServerPlayer p, Practice path, boolean mind, int points) {
        boolean advanced = path.train(mind, points);
        path.accumulate(mind, points);
        if (!advanced) return;
        applyBenefits(p, path);
        tell(p, mind ? "性 · " + path.focus() + "  掌控距离 " + path.range() + " 格，可用 " + path.maxSide() + "×" + path.maxSide() + " 术盘"
                     : "命 · " + path.body() + "  最大生命 +1，气海上限 " + path.maxEnergy());
    }

    static void applyBenefits(ServerPlayer p, Practice path) {
        modify(p, BLOCK_INTERACTION_RANGE, FOCUS, path.focus() * 0.125);
        modify(p, MAX_HEALTH, BODY, path.body());
    }

    private static void modify(ServerPlayer p, Holder<Attribute> attribute, ResourceLocation key, double amount) {
        var instance = p.getAttribute(attribute);
        if (instance == null) return;
        var old = instance.getModifier(key);
        if (old == null && amount == 0 || old != null && old.amount() == amount) return;
        if (amount == 0) instance.removeModifier(key);
        else instance.addOrUpdateTransientModifier(new AttributeModifier(key, amount, AttributeModifier.Operation.ADD_VALUE));
    }
}
