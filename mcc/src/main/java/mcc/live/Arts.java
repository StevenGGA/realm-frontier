package mcc.live;

import com.google.gson.JsonParser;
import mcc.e.UltimateRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.entity.player.*;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import io.redspace.ironsspellbooks.entity.mobs.IMagicSummon;
import static io.redspace.ironsspellbooks.api.registry.AttributeRegistry.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Predicate;

/** Server-only inputs. A slot points at a learned art, never at a client-provided damage or time. */
public final class Arts {
    static final String[] ID = new String[13], NAME = new String[13];
    static final int[] CD = new int[13];
    static final Set<String> SWORDS = new HashSet<>();
    static {
        for (var file : List.of("ults", "swords")) {
            try (var in = new InputStreamReader(Objects.requireNonNull(
                    Arts.class.getResourceAsStream("/mccdata/" + file + ".json")), StandardCharsets.UTF_8)) {
                for (var row : JsonParser.parseReader(in).getAsJsonArray()) {
                    var obj = row.getAsJsonObject();
                    String id = obj.get("id").getAsString();
                    if (file.equals("swords")) { SWORDS.add(id); continue; }
                    int n = Integer.parseInt(id.substring(id.lastIndexOf('_') + 1));
                    ID[n] = id;
                    NAME[n] = obj.get("name").getAsString();
                    CD[n] = obj.get("cooldown").getAsInt();
                }
            } catch (IOException e) { throw new UncheckedIOException(e); }
        }
    }

    static final class State {
        final ArtChecks.SwordTrial sword = new ArtChecks.SwordTrial();
        final ArtChecks.SummonStreak summons = new ArtChecks.SummonStreak();
        MechTrial machine;
        long noFallUntil;
        final Deque<ArtHits.After> after = new ArrayDeque<>();
        final Map<Integer, Long> pressed = new HashMap<>();
        final Map<Integer, Cast> casts = new HashMap<>();
        final Deque<Long> melee = new ArrayDeque<>();
        final Set<UUID> snow = new HashSet<>();
        final Set<UUID> frozen = new HashSet<>();
        final Map<UUID,Long> iceImpacts = new HashMap<>();
        Trials.Storm storm;
        long pearlAt, lastSoul;
        Vec3 pearlTarget;
        int souls;
        BlockPos camp, rod;
        final List<BlockPos> stars = new ArrayList<>();
        int undead;
        boolean land;
        long lastTrialHit = -1;
    }

    static final class Cast {
        final int n;
        final long start;
        final double u;
        final ArtBuild build;
        final ArtHits hits=new ArtHits();
        final Vec3 origin;
        Vec3 end;
        final List<UUID> targets = new ArrayList<>();
        final Map<UUID,Integer> counts = new HashMap<>();
        final List<Vec3> points = new ArrayList<>();
        int kinds, step, pulses, bonus, manaLayers;
        final ArtChecks.Battery battery;
        long sprintAt,jumpAt;
        boolean sprinting,airborne;
        boolean watch, finish, spread, magic;
        double support;
        long next;
        double damage;
        Cast(ServerPlayer p, int n, ArtBuild build) {
            this.n = n; this.start = time(p); this.build=build; this.u=build.power; origin = p.position();
            battery=n==5?new ArtChecks.Battery():null;
        }
    }

    static final Map<ServerPlayer, State> states = new IdentityHashMap<>();
    static State state(ServerPlayer p) { return states.computeIfAbsent(p, k -> new State()); }
    static long time(ServerPlayer p) { return p.serverLevel().getGameTime(); }
    static CompoundTag data(ServerPlayer p) { return Mcc.data(p); }
    static boolean origin(ServerPlayer p, int n) { return Mcc.origin(p).equals("mcc:origin_" + (n < 10 ? "0" : "") + n); }
    static boolean learned(ServerPlayer p, int n) { return data(p).getBoolean(ID[n].substring(4)); }
    static boolean allowed(ServerPlayer p, int n) {
        return n > 0 && !(n > 5 && origin(p, 1)) && !(n <= 3 && origin(p, 10));
    }
    static void learn(ServerPlayer p, int n) {
        if (Mcc.ready(p) && allowed(p, n) && !learned(p, n)) Mcc.unlock(p, ID[n]);
    }
    static int number(String id) {
        for (int i = 1; i <= 12; i++) if (ID[i].equals(id)) return i;
        return 0;
    }
    static int skill(ServerPlayer p, int slot) { return number(data(p).getString("skill" + slot)); }
    static boolean slotOK(ServerPlayer p, int slot) {
        return Mcc.ready(p) && p.isAlive() && !p.isSpectator() && (slot == 1 || slot == 2 && origin(p, 9));
    }
    static String item(ItemStack stack) { return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(); }
    static boolean blade(ServerPlayer p) {
        var stack = p.getMainHandItem();
        return stack.is(ItemTags.SWORDS) || stack.canPerformAction(ItemAbilities.SWORD_SWEEP) || SWORDS.contains(item(stack));
    }
    static void hint(ServerPlayer p, String text) { p.displayClientMessage(Component.literal(text), true); }
    static long waitTicks(ServerPlayer p, int n, int slot) {
        var d = data(p);
        long until = Math.max(d.getLong("artSlotEnd" + slot), d.getLong("artEnd" + n));
        return Math.max(until, d.getLong("artNext")) - time(p);
    }

    public static void equip(ServerPlayer p, String fullUltId, int slot) {
        int n = number(fullUltId);
        if (!slotOK(p, slot) || !allowed(p, n) || !learned(p, n)) { Mcc.tell(p, "未领悟、驱动不符或槽位不可用。"); return; }
        if (skill(p, 3 - slot) == n) { Mcc.tell(p, "另一槽已装备此招。"); return; }
        if (busy(p)) {
            Mcc.tell(p, "请结束施放并脱战 10 秒再换招。"); return;
        }
        data(p).putString("skill" + slot, ID[n]);
        Mcc.sync(p);
        Mcc.tell(p, "奥义 " + slot + " · " + NAME[n] + "，剩余冷却 " + Math.max(0, (waitTicks(p,n,slot)+19)/20) + " 秒");
    }
    static boolean busy(ServerPlayer p){
        var s=states.get(p);
        return data(p).getLong("artCombatEnd")>time(p)||s!=null&&(!s.casts.isEmpty()||!s.pressed.isEmpty());
    }

    public static void status(ServerPlayer p) {
        for (int slot = 1; slot <= (origin(p, 9) ? 2 : 1); slot++) {
            int n = skill(p, slot);
            Mcc.tell(p, "奥义 " + slot + " · " + (n == 0 ? "空" : NAME[n] + "  " + Math.max(0,(waitTicks(p,n,slot)+19)/20) + " 秒"));
        }
        if (allowed(p,1) && !learned(p,1)) Mcc.tell(p, "天地一线 · 盾挡近战后 2 秒内用剑反击同敌 " + data(p).getInt("artCounters") + "/3，或一次剑扫命中 3 名敌人（主目标也计入）。");
        if (allowed(p,2) && !learned(p,2)) Mcc.tell(p,"法天象地 · 下界近战猎杀 "+Integer.bitCount(data(p).getInt("artHunts"))+"/3，备好金块，持岩浆膏在玄武岩三角洲或下界要塞潜行右键方块淬体。");
        if (allowed(p,3) && !learned(p,3)) Mcc.tell(p,"刹那千击 · 5 秒内近战有效命中 6 次，期间不受伤。");
        if (!learned(p,4)) Mcc.tell(p,"落日贯城 · 30 格外用弓弩射中标靶正中，或远射击杀敌人 "+data(p).getInt("artSnipes")+"/3。");
        MechTrial.status(p);
        if (allowed(p,6) && !learned(p,6)) Mcc.tell(p,"万剑归宗 · 持剑右键书架，登记 "+data(p).getInt("swords")+"/3 种，再成功施放召唤利剑。");
        if (allowed(p,7) && !learned(p,7)) Mcc.tell(p,"九霄神雷 · 雷暴中用充能核心将避雷针变成雷霆之杖，或在下界要塞安放避雷针，带 4 红石粉，持烈焰棒右键该针。");
        if (allowed(p,8) && !learned(p,8)) Mcc.tell(p,"千里冰封 · 积雪群系中站在冰面用雪球命中 3 名不同敌人，或用冰霜法术完全冻结 3 名不同敌人。");
        if (allowed(p,9) && !learned(p,9)) Mcc.tell(p,"百鬼渡河 · 灵魂沙峡谷放置燃烧的灵魂营火，在其 16 格内击杀 3 名亡灵。");
        if (allowed(p,10) && !learned(p,10)) Mcc.tell(p,"归墟 · 末地用末影珍珠传送至少 24 格，落地存活 5 秒后打开末影箱。");
        if (allowed(p,11) && !learned(p,11)) Mcc.tell(p,"星海无岸 · 探索末地城，在紫珀块上以 3 根末地烛组成边长 4 至 12 格的三角形，站到中心。");
        if (allowed(p,12) && !learned(p,12)) Mcc.tell(p,"万家灯火 · 首间正式住宅入住后，于夜间在有建设权限的领地亲手放置火把。");
        if (learned(p,4) || learned(p,5)) Mcc.tell(p,"通用奥义 · 普通角色潜行开始施放选魔法驱动。");
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void block(LivingShieldBlockEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !e.getBlocked() || e.getBlockedDamage() <= 0 || !Mcc.ready(p)) return;
        var src = e.getDamageSource();
        if (src.getDirectEntity() instanceof LivingEntity foe && src.getEntity() == foe && foe != p
                && !src.is(DamageTypeTags.IS_PROJECTILE) && !src.is(DamageTypes.INDIRECT_MAGIC)
                && !src.is(DamageTypes.MAGIC) && !p.isAlliedTo(foe) && !Mcc.casting()) {
            if (!allowed(p,1) || learned(p,1)) return;
            state(p).sword.block(foe.getUUID(),time(p));
            hint(p, "§e格挡成功！§f 2 秒内用剑反击同一目标");
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void sweep(SweepAttackEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !Mcc.ready(p)) return;
        state(p).sword.attack(e.getTarget().getUUID(),time(p),e.isSweeping() && blade(p));
    }

    @SubscribeEvent
    public static void dealt(LivingDamageEvent.Post e) {
        if (e.getNewDamage() <= 0) return;
        var victim = e.getEntity();
        if (victim instanceof ServerPlayer hurt && Mcc.ready(hurt)) {
            data(hurt).putLong("artCombatEnd",time(hurt)+200);
            state(hurt).melee.clear();
        }
        var src = e.getSource();
        if(src.getEntity() instanceof IMagicSummon summon && summon.getSummoner() instanceof ServerPlayer owner)
            Trials.summonHit(owner,victim);
        if (!(src.getEntity() instanceof ServerPlayer p) || !Mcc.ready(p) || p == victim || p.isAlliedTo(victim)) return;
        data(p).putLong("artCombatEnd",time(p)+200);
        Trials.damage(p,victim,src);
        if (Mcc.casting() || src.getDirectEntity() != p || !src.is(DamageTypes.PLAYER_ATTACK)
                || victim instanceof net.minecraft.world.entity.player.Player || victim instanceof net.minecraft.world.entity.npc.Npc
                || victim instanceof net.minecraft.world.entity.decoration.ArmorStand || victim instanceof IMagicSummon
                || victim instanceof OwnableEntity own && own.getOwnerUUID()!=null
                || victim.getType().getDescriptionId().startsWith("entity.minecolonies.")
                || !blade(p) || learned(p, 1) || !allowed(p,1)) return;
        State s = state(p);
        UUID id = victim.getUUID();
        if (s.sword.counter(id,time(p))) {
            int count = Math.min(3, data(p).getInt("artCounters") + 1);
            data(p).putInt("artCounters", count);
            System.out.println("[MCC] counter "+p.getScoreboardName()+" count="+count);
            if (count >= 3) learn(p,1);
            else Mcc.tell(p, "一剑破敌 · 反击 " + count + "/3");
        }
        if (s.sword.sweep(id,time(p),src)) {
            System.out.println("[MCC] sweep "+p.getScoreboardName()+" distinct=3");
            learn(p,1);
        }
    }

    public static void input(ServerPlayer p, int slot, boolean down) {
        if (!slotOK(p,slot)) return;
        int n = skill(p,slot);
        if (!allowed(p,n) || !learned(p,n)) { if (down) hint(p,"该槽未装备可用的奥义"); return; }
        State s = state(p);
        long now = time(p);
        if (s.casts.containsKey(n)) {
            if (down) Techniques.again(p,s.casts.get(n));
            return;
        }
        if (n != 1 && n != 4 && !down) return;
        long cd = waitTicks(p,n,slot);
        if (cd > 0) { if (down) hint(p,NAME[n] + " · 冷却 " + (cd+19)/20 + " 秒"); s.pressed.remove(n); return; }
        double held = 0;
        if (p.isSleeping() || p.isPassenger()) { s.pressed.remove(n); hint(p,"当前无法行动"); return; }
        if (n == 1 || n == 4) {
            if (n == 1 && !blade(p) || n == 4 && !(Launchers.ranged(p.getMainHandItem()))) {
                s.pressed.remove(n); hint(p,n == 1 ? "请主手持剑" : "请主手持弓弩"); return;
            }
            if (down) {
                if (s.pressed.putIfAbsent(n,now) == null) sound(p,p.position(),SoundEvents.BEACON_ACTIVATE,0.65f);
                return;
            }
            Long start = s.pressed.remove(n);
            if (start == null) return;
            held = (now-start)/20.0;
        }
        if (form(n) && s.casts.keySet().stream().anyMatch(Arts::form)) { hint(p,"已有形态生效"); return; }
        boolean magic = ArtBuild.magic(p,n,p.isShiftKeyDown());
        Cast c = new Cast(p,n,new ArtBuild(p,n,magic));
        c.magic = magic;
        c.damage = held;
        if (!Techniques.prepare(p,c)) return;
        long end = now + c.build.cooldown;
        data(p).putLong("artEnd"+n,end);
        data(p).putLong("artSlotEnd"+slot,end);
        data(p).putLong("artNext",now+60);
        data(p).putLong("artCombatEnd", now+200);
        s.casts.put(n,c);
        c.build.activate(p);
        s.pressed.clear();
        System.out.println("[MCC] release "+p.getScoreboardName()+" "+ID[n]+" tick="+now+" held="+held+" U="+c.u+" cooldownUntil="+end);
        Mcc.sync(p);
        var weapon = p.getMainHandItem();
        if (n <= 4 && !weapon.isEmpty()) {
            if (item(weapon).equals("twilightforest:glass_sword")) weapon.shrink(1);
            else weapon.hurtAndBreak(1,p,EquipmentSlot.MAINHAND);
        }
        if (n == 1) line(p,c,held);
        else Techniques.begin(p,c);
        Techniques.openScene(p,c);
    }

    static boolean form(int n) { return n == 2 || n == 5 || n == 7; }
    static double attr(ServerPlayer p, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> key) {
        var a = p.getAttribute(key);
        return a == null ? 0 : Math.max(0,a.getValue()-key.value().getDefaultValue());
    }
    static boolean hostile(ServerPlayer p, LivingEntity e) {
        return e != p && e.isAlive() && !e.isSpectator() && !p.isAlliedTo(e) && !Mcc.protectedTarget(p,e)
                && !(e instanceof OwnableEntity own && own.getOwnerUUID() != null) && !(e instanceof IMagicSummon)
                && (e instanceof Enemy || e instanceof Mob m && m.getTarget() == p);
    }
    static boolean clear(ServerPlayer p, Vec3 a, Vec3 b) {
        return p.level().clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p)).getType() == HitResult.Type.MISS;
    }
    static List<LivingEntity> foes(ServerPlayer p, Vec3 pos, double radius, int limit, Predicate<LivingEntity> test) {
        return p.level().getEntitiesOfClass(LivingEntity.class, new AABB(pos,pos).inflate(radius),
                e -> hostile(p,e) && e.distanceToSqr(pos) <= radius*radius && test.test(e)
                    && clear(p,pos.add(0,0.8,0),e.getEyePosition()))
                .stream().sorted(Comparator.comparingDouble(e -> e.distanceToSqr(pos))).limit(limit).toList();
    }
    static boolean hit(ServerPlayer p, Cast c, LivingEntity e, double amount) {
        return c.hits.strike(p,c,e,amount,false);
    }
    static void sound(ServerPlayer p, Vec3 v, SoundEvent sound, float pitch) {
        p.level().playSound(null,v.x,v.y,v.z,sound,SoundSource.PLAYERS,0.9f,pitch);
    }
    static void dust(ServerPlayer p, ParticleOptions pt, Vec3 v, int n, double spread) {
        p.serverLevel().sendParticles(pt,v.x,v.y,v.z,n,spread,spread,spread,0.015);
    }
    static void ray(ServerPlayer p, ParticleOptions pt, Vec3 a, Vec3 b, int steps) {
        for (int i=0;i<=steps;i++) dust(p,pt,a.lerp(b,i/(double)steps),1,0.025);
    }
    static void ring(ServerPlayer p, ParticleOptions pt, Vec3 center, double radius, int steps) {
        for (int i=0;i<steps;i++) {
            double t=i*2*Math.PI/steps;
            dust(p,pt,center.add(radius*Math.cos(t),0.2,radius*Math.sin(t)),1,0.02);
        }
    }

    private static void line(ServerPlayer p, Cast c, double held) {
        c.damage = UltimateRules.line(c.u,held,origin(p,4),1.5+.1*c.build.level("crit"));
        Vec3 dir = Vec3.directionFromRotation(0,p.getYRot());
        c.end = c.origin;
        for (int i=1; i<=48; i++) {
            Vec3 off = dir.scale(i*0.25);
            BlockPos block = BlockPos.containing(c.origin.add(off));
            AABB box = p.getBoundingBox().move(off);
            if (!p.level().isLoaded(block) || !p.level().getWorldBorder().isWithinBounds(box)
                    || !p.level().noCollision(p,box) || !p.level().getFluidState(block).isEmpty()) break;
            if (!p.level().noCollision(p,box.move(0,-0.4,0))
                    && !p.level().getBlockState(block.below()).is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)
                    && !p.level().getBlockState(block).is(net.minecraft.tags.BlockTags.FIRE)) c.end = c.origin.add(off);
        }
        Vec3 from = c.origin.add(0,0.95,0), to = c.end.add(0,0.95,0);
        p.level().getEntitiesOfClass(LivingEntity.class,new AABB(from,to).inflate(1.5),e -> hostile(p,e)
                && e.position().subtract(c.origin).dot(dir)>=0 && e.position().subtract(c.origin).dot(dir)<=12
                && (e.getBoundingBox().inflate(1.5,0.4,1.5).contains(from)
                    || e.getBoundingBox().inflate(1.5,0.4,1.5).clip(from,to).isPresent())
                && clear(p,from,e.getEyePosition())).stream().sorted(Comparator.comparingDouble(p::distanceToSqr))
                .limit(8).forEach(e -> c.targets.add(e.getUUID()));
        if (!c.end.equals(c.origin)) p.connection.teleport(c.end.x,c.end.y,c.end.z,p.getYRot(),p.getXRot());
        ray(p,ParticleTypes.END_ROD,from,to,22);
        sound(p,c.origin,SoundEvents.PLAYER_ATTACK_SWEEP,0.7f);
        hint(p,c.damage > c.u*4.81 ? "§6◆ 完美拔刀 ◆" : held < 0.8 ? "快拔" : "满蓄");
    }

    @SubscribeEvent
    public static void evade(LivingIncomingDamageEvent e) {
        if (e.getSource().getDirectEntity() instanceof LivingEntity attacker && IceControl.frozen(attacker)
                && !e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) { e.setCanceled(true); return; }
        if (e.getEntity() instanceof ServerPlayer p && states.containsKey(p)) {
            Cast c = state(p).casts.get(1);
            if (c != null && time(p)-c.start < 4 && !e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) e.setCanceled(true);
            double reduction=0;
            for(Cast active:state(p).casts.values())
                reduction=Math.max(reduction,ArtChecks.reduction(active.n,time(p)-active.start,active.finish));
            if (reduction > 0 && !e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) e.setAmount((float)(e.getAmount()*(1-reduction)));
        }
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !Mcc.ready(p)) return;
        if (!states.containsKey(p) && p.level().dimension()!=net.minecraft.world.level.Level.END) return;
        if (!p.isAlive()) { cleanup(p); return; }
        State s = state(p);
        long now = time(p);
        s.sword.expire(now);
        if (s.pressed.containsKey(4)) {
            long elapsed = now - s.pressed.get(4);
            if (elapsed > 600) s.pressed.remove(4);
            else if (elapsed == 30) { hint(p,"§6落日贯城 · 满弦"); sound(p,p.position(),SoundEvents.AMETHYST_BLOCK_CHIME,1.5f); }
        }
        Trials.tick(p,s);
        ArtHits.advance(p,s);
        for (var active : List.copyOf(s.casts.values())) {
            if (active.n != 1 && Techniques.tick(p, active, (int)(now-active.start))) {
                active.hits.finish(p,active);
                s.casts.remove(active.n);
                FormMotion.end(p,active);
            }
        }
        if (s.pressed.containsKey(1)) {
            long elapsed = now-s.pressed.get(1);
            if (!blade(p) || elapsed > 600) s.pressed.remove(1);
            else if (elapsed == 16) {
                hint(p,"§6✦ 天地一线 · 松键 ✦");
                sound(p,p.position(),SoundEvents.AMETHYST_BLOCK_CHIME,1.8f);
                dust(p,ParticleTypes.FLASH,p.getEyePosition().add(p.getLookAngle()),1,0);
            } else if (elapsed%4 == 0) ring(p,ParticleTypes.ENCHANT,p.position(),0.85,8);
        }
        Cast c = s.casts.get(1);
        if (c != null && now-c.start >= 7) {
            s.casts.remove(1);
            BladeSignals.emit(p,c,3,c.origin,c.end);
            sound(p,c.end,SoundEvents.TRIDENT_RETURN,1.65f);
            int hits=0;
            for (UUID id : c.targets) if (p.serverLevel().getEntity(id) instanceof LivingEntity target
                    && clear(p,c.origin.add(0,0.95,0),target.getEyePosition()) && ArtImpact.strike(p,c,target,c.damage,c.origin,.92)) hits++;
            System.out.println("[MCC] line "+p.getScoreboardName()+" tick="+now+" baseDamage="+c.damage+" selected="+c.targets.size()+" accepted="+hits);
            hint(p,"§f天地一线 · "+(c.damage>4.81*c.u?"§6完美拔刀":"斩击")+" §f命中 "+hits+" 名敌人");
        }
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void death(LivingDeathEvent e) { Trials.death(e); }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void place(BlockEvent.EntityPlaceEvent e) { Trials.place(e); }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void pearl(EntityTeleportEvent.EnderPearl e) { Trials.pearl(e); }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void launch(EntityJoinLevelEvent e) { Trials.launch(e); }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void impact(ProjectileImpactEvent e) { Trials.impact(e); }
    @SubscribeEvent public static void chest(PlayerContainerEvent.Open e) { Trials.chest(e); }

    private static boolean action(ServerPlayer p, boolean right) {
        if (!states.containsKey(p)) return false;
        var acts=state(p).casts;
        if (acts.containsKey(6)) acts.get(6).spread=right;
        Cast c=acts.getOrDefault(2,acts.get(5));
        if (c==null || c.finish || time(p)-c.start>=160) return false;
        Techniques.action(p,c,right || p.isShiftKeyDown());
        return true;
    }
    @SubscribeEvent(priority=EventPriority.HIGH)
    public static void attack(AttackEntityEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && action(p,false)) e.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.HIGH)
    public static void strike(PlayerInteractEvent.LeftClickBlock e) {
        if (e.getEntity() instanceof ServerPlayer p && action(p,false)) e.setCanceled(true);
    }
    private static boolean right(PlayerInteractEvent e) {
        return e.getEntity() instanceof ServerPlayer p && action(p,true);
    }
    @SubscribeEvent public static void rightEntity(PlayerInteractEvent.EntityInteract e) {
        if (right(e)) { e.setCancellationResult(InteractionResult.SUCCESS); e.setCanceled(true); }
    }
    @SubscribeEvent public static void rightItem(PlayerInteractEvent.RightClickItem e) {
        if (right(e)) { e.setCancellationResult(InteractionResult.SUCCESS); e.setCanceled(true); }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void rightBlock(PlayerInteractEvent.RightClickBlock e) {
        if (right(e)) { e.setCancellationResult(InteractionResult.SUCCESS); e.setCanceled(true); return; }
        if (!e.isCanceled() && e.getEntity() instanceof ServerPlayer p) Trials.use(p,e);
    }
    @SubscribeEvent public static void jump(LivingEvent.LivingJumpEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && states.containsKey(p)) FormMotion.jump(p,state(p));
    }
    @SubscribeEvent public static void landing(LivingFallEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && states.containsKey(p)
                && state(p).noFallUntil>time(p)) e.setCanceled(true);
    }
    static void cleanup(ServerPlayer p) {
        IceControl.leave(p);
        var s=states.remove(p);
        if (s!=null) for (Cast c:s.casts.values()) FormMotion.end(p,c);
    }
    @SubscribeEvent public static void protect(LivingDamageEvent.Pre e) { Lights.protect(e); }
    @SubscribeEvent public static void clock(ServerTickEvent.Post e) { Lights.advance(); IceControl.advance(); ArtHits.expire(); }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent e) {
        if (e.getLevel().isClientSide()) return;
        ArtHits.leave(e.getEntity());
        Lights.leave(e.getEntity());
        IceControl.leave(e.getEntity());
        if (e.getEntity() instanceof ServerPlayer p) cleanup(p);
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent e) { states.clear(); Lights.clear(); IceControl.stop(); ArtHits.stop(); }
}
