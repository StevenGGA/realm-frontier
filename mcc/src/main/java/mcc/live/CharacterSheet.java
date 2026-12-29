package mcc.live;

import io.redspace.ironsspellbooks.api.magic.MagicData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import static io.redspace.ironsspellbooks.api.registry.AttributeRegistry.*;
import static mcc.live.Mcc.*;

/** Player-only view. Never copy a client-supplied stat, unlock, or item into the save. */
final class CharacterSheet {
    private static double bonus(ServerPlayer p,net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> type){
        var value=p.getAttribute(type);
        return value==null?0:value.getValue()-type.value().getDefaultValue();
    }
    private static net.minecraft.nbt.ListTag attributes(ServerPlayer p){
        var rows=new net.minecraft.nbt.ListTag();
        var slots=new java.util.HashMap<String,String>();
        for(var slot:net.minecraft.world.entity.EquipmentSlot.values()){
            if(slot==net.minecraft.world.entity.EquipmentSlot.BODY)continue;
            var stack=p.getItemBySlot(slot);
            if(stack.isEmpty())continue;
            stack.forEachModifier(slot,(a,m)->slots.put(a.value().getDescriptionId()+"/"+m.id(),slot.name()));
        }
        net.minecraft.core.registries.BuiltInRegistries.ATTRIBUTE.holders().forEach(holder->{
            var stat=p.getAttribute(holder);
            if(stat==null)return;
            var info=new CompoundTag();
            String key=holder.value().getDescriptionId();
            info.putString("key",key);
            info.putString("id",holder.key().location().toString());
            info.putDouble("base",stat.getBaseValue());
            info.putDouble("actual",stat.getValue());
            var sources=new net.minecraft.nbt.ListTag();
            for(var m:stat.getModifiers()){
                var source=new CompoundTag();
                source.putString("id",m.id().toString());
                source.putString("slot",slots.getOrDefault(key+"/"+m.id(),""));
                source.putString("op",m.operation().name());
                source.putDouble("amount",m.amount());
                sources.add(source);
            }
            info.put("mods",sources);rows.add(info);
        });
        return rows;
    }
    static CompoundTag read(ServerPlayer p){
        var out=new CompoundTag();
        out.putString("outfit",String.join("\n",Expedition.rows(p)));
        var w=Growth.load(data(p)).window();
        if(w!=null){
            var award=w.award();
            long end=w.startSecond()+mcc.b.CharacterRules.WINDOW_SECONDS;
            out.putLong("closing",Math.max(0,end*20-p.server.overworld().getGameTime()));
            out.putDouble("pendingX",award.xing());
            out.putDouble("pendingM",award.ming());
            out.putBoolean("matched",w.matchXing()||w.matchMing());
        }
        out.putString("weaponDetail",Gear.detail(p));
        for(int n=0;n<100;n++)out.putString("train"+n,Training.progress(p,n));
        out.putDouble("mana",Arts.origin(p,1)?0:MagicData.getPlayerMagicData(p).getMana());
        out.putDouble("cap",Arts.origin(p,1)?0:p.getAttributeValue(MAX_MANA));
        out.putDouble("regen",bonus(p,MANA_REGEN));
        out.putDouble("attack",Gear.sheetAttack(p));
        out.putDouble("speed",p.getAttributeValue(Attributes.ATTACK_SPEED));
        out.putDouble("defense",p.getAttributeValue(Attributes.ARMOR));
        out.putDouble("tough",p.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
        out.putDouble("move",p.getAttributeValue(Attributes.MOVEMENT_SPEED));
        out.putDouble("resist",p.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
        out.putDouble("spell",bonus(p,SPELL_POWER));
        out.putDouble("cast",bonus(p,CAST_TIME_REDUCTION));
        out.putDouble("cdr",bonus(p,COOLDOWN_REDUCTION));
        out.putDouble("summon",bonus(p,SUMMON_DAMAGE));
        out.putDouble("fire",bonus(p,FIRE_SPELL_POWER));
        out.putDouble("ice",bonus(p,ICE_SPELL_POWER));
        out.putDouble("shock",bonus(p,LIGHTNING_SPELL_POWER));
        out.putDouble("holy",bonus(p,HOLY_SPELL_POWER));
        out.putDouble("blood",bonus(p,BLOOD_SPELL_POWER));
        out.putDouble("ender",bonus(p,ENDER_SPELL_POWER));
        out.putDouble("base",mcc.b.CharacterRules.baseUltimate(rank(p)));
        out.putDouble("gearRank",Gear.threshold(p.getMainHandItem()));
        out.putDouble("raw",Gear.raw(p));
        out.putDouble("factor",mcc.c.GearRules.factor(rank(p),out.getDouble("gearRank")));
        out.putDouble("manaExtra",Arts.attr(p,MAX_MANA));
        out.putInt("souls",Arts.states.containsKey(p)?Arts.states.get(p).souls:0);
        out.put("attributes",attributes(p));
        out.putBoolean("sword",Arts.blade(p));
        out.putBoolean("hasArrow",p.getOffhandItem().is(net.minecraft.world.item.Items.ARROW)||p.getInventory().items.stream().anyMatch(a->a.is(net.minecraft.world.item.Items.ARROW)));
        out.putBoolean("bow",Launchers.ranged(p.getMainHandItem()));
        for(int slot=1;slot<=(Arts.origin(p,9)?2:1);slot++){
            int used=Arts.skill(p,slot);
            if(used>0)out.putLong("wait"+slot,Math.max(0,Arts.waitTicks(p,used,slot)));
        }
        for(int n=1;n<=12;n++){
            if(!Arts.allowed(p,n))continue;
            var build=new ArtBuild(p,n,ArtBuild.magic(p,n,p.isShiftKeyDown()));
            out.put("art"+n,build.card(p));
        }
        return out;
    }
}
