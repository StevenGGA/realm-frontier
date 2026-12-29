package mcc.live;

import io.redspace.ironsspellbooks.api.magic.MagicData;
import mcc.e.UltimateRules;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import java.util.*;
import static io.redspace.ironsspellbooks.api.registry.AttributeRegistry.*;
import static mcc.live.Arts.*;

/** A single read of the actual loadout, shared by release, the character screen and /mcc bd.
 * Nothing here unlocks abilities or saves computed stats into the player's record. */
final class ArtBuild {
    private static final Map<String,String> WORDS=Map.ofEntries(
            Map.entry("fire","燃烧"), Map.entry("frost","寒霜"), Map.entry("shock","连锁雷"),
            Map.entry("leech","汲取"), Map.entry("break","破甲"), Map.entry("crit","会心"),
            Map.entry("echo","追击"), Map.entry("guard","护身"), Map.entry("haste","急速"),
            Map.entry("speed","疾行"), Map.entry("resist","坚守"), Map.entry("regen","再生"));
    private final Map<String,Double> gains=new LinkedHashMap<>(), reductions=new LinkedHashMap<>(), healing=new LinkedHashMap<>();
    private final Map<String,Map<String,Integer>> traits=new LinkedHashMap<>();
    final int art;
    final boolean magic;
    final double power, supportScale, maxLeech;
    final long cooldown;
    private static void put(Map<String,Double> pool,String name,double value){
        if(Double.isFinite(value)&&value>1e-7)pool.merge(name,value,Math::max);
    }
    void add(String name,double value){put(gains,name,value);}
    void support(String name,double value){put(healing,name,value);}
    void cool(String name,double value){put(reductions,name,value);}
    void effect(String name,String key,int level){
        if(!WORDS.containsKey(key))throw new IllegalArgumentException("Unknown MCC art effect "+key);
        if(level>0)traits.computeIfAbsent(key,k->new LinkedHashMap<>()).merge(name,Math.min(3,level),Math::max);
    }
    void buff(String name,String key,int level){effect(name,key,level);}
    int level(String key){
        var sources=traits.get(key);
        if(sources==null)return 0;
        int sum=0;
        for(int value:sources.values())sum+=value;
        return Math.min(3,sum);
    }
    private static double sum(Map<String,Double> pool){return pool.values().stream().mapToDouble(Double::doubleValue).sum();}
    static boolean magic(ServerPlayer p,int n,boolean sneak){
        return n>=6 || (n==4||n==5)&&(origin(p,10)||!origin(p,1)&&sneak);
    }
    /** Sent with the same snapshot as the damage card. Does not simulate a cast or spend anything. */
    static String detail(ServerPlayer p,int n){
        String cost=switch(n){
            case 1,2,3,4 -> "不耗法力。主手耐久物品耗 1 点，玻璃剑整把消耗。";
            case 5 -> "不耗法力、核心或弹药。";
            case 6 -> "不耗法力或藏剑。";
            case 7,8,9,10,11,12 -> "不耗法力。";
            default -> "";
        };
        return cost+switch(n){
            case 1 -> "持剑松键后闪避 0.2 秒，0.35 秒后斩击。沿地面最多突进 12 格，宽 3 格，遇墙止步。"
                    +"完美窗口 0.8～"+(origin(p,4)?"1.25":"1.1")+" 秒，必暴，倍率最高 1.8。";
            case 2 -> "8 秒内减伤 35%，移速 +20%，击退抗性 +90%。挥击横扫前方 120°，右键或潜行挥击践踏。"
                    +"共 6 次，每 1.1 秒一次。跳起落地震退 4 格内普通敌人。再按或到时重击准星处，不占次数。";
            case 3 -> "瞄准 12 格内可见敌人。2.4 秒内减伤 60%，每 0.6 秒结算一批，末批含收尾。"
                    +"瞄准 8 格内其他敌人可转火，至多 5 敌共享斩数，超距或被遮挡会落空。";
            case 4 -> "主手持弓弩。"+(origin(p,1)?"只用实箭，消耗 1 支普通箭。":origin(p,10)?"只用法箭，不耗箭。":
                    "松键时潜行用法箭，不耗箭。否则消耗 1 支普通箭。")
                    +"未满 1.5 秒只贯穿，满蓄后 0.5 秒对原目标延爆，按距发射点的距离重新计伤。";
            case 5 -> (origin(p,1)?"机械驱动。":origin(p,10)?"魔导驱动。":"入甲时潜行切魔导。")
                    +"8 秒减伤 25%，移速 +15%，击退抗性 +70%。100 动力，机炮 5，右键或潜行挥击肩炮 30。"
                    +"命中同敌叠至 4 层，肩炮消耗该敌标记。冲刺最远 6 格，冲刺和跳跃免费，各冷却 3 秒。再按弹出，防摔 3 秒。";
            case 6 -> "至少登记 3 种剑。第 1～4 秒各瞄准一次，右键或潜行分散，左键集火。"
                    +"飞行 0.45 秒，逃离落点、超出 36 格或被遮挡会躲过。4.5 秒锁定巨剑落点，第 5 秒砸下。";
            case 7 -> "5 秒内第 0.5、2、3.5 秒沿准星自动穿梭，每次最多 12 格。"
                    +"同敌最多中两次，入水或潮湿额外加伤一次，雨天不算。再按或到时在自身落雷，防摔 3 秒。";
            case 8 -> "0.8 秒锁定，冻结最多 3 秒，解冻后 3 秒免再冻。免控敌人可受寒裂减速 20%。"
                    +"再按可预定碎冰，施放后 1.3～1.8 秒为早碎窗口，未手动引爆则 3.8 秒碎冰。";
            case 9 -> "装备后本人或铁魔法召唤物击杀敌人得 1 魂。召唤物命中首领间隔不超 2 秒，每累计 3 秒得 1 魂。"
                    +"至多 3 魂，脱战 20 秒消散。起手耗尽，可零魂。0.75、2.25、3.75、5 秒按当前朝向出击，普通敌人减速 30% 持续 3 秒。";
            case 10 -> "起手锁定额外法力上限，不扣法力。3 秒内最多吸引 16 敌、吞 12 枚敌方箭、光灵箭或小火球。"
                    +"第 3 秒末跳与 7 格内终爆合并，超过 7 格只受持续伤害。再按提前引爆，保留已有层数。";
            case 11 -> "首星在脚下，8 秒内再按两次布阵。域内移速 +35%，铁魔法施法减速减轻 80%。普通敌人跨过首条连线减速 40% 持续 1 秒。"
                    +"闭合后 8.5、9、9.5 秒只轰击三角内，未闭合则 8.5 秒只轰击中心 5 格。";
            case 12 -> "起手锁定本人和至多 15 名友军。初盾和 15% 减伤持续 8 秒。再按把未到期治疗换成 6 秒盾。"
                    +"治疗与盾增幅最多 50%，按受益者生命上限计算，天眷按法力上限折算。多人同类护盾取高，减伤不叠加。";
            default -> "";
        };
    }
    ArtBuild(ServerPlayer p,int n,boolean magic){
        this.art=n;this.magic=magic;
        Expedition.arts(p,this);
        // R is already in U. Remove its transient modifier before applying ordinary equipment scaling.
        double spell=withoutCultivation(p,SPELL_POWER);
        if(magic){
            add("通用法强",spell);
            switch(n){
                case 6 -> add("御剑·召唤增幅",Math.min(.24,attr(p,SUMMON_DAMAGE)*.4));
                case 7 -> add("雷霆法强",attr(p,LIGHTNING_SPELL_POWER));
                case 8 -> add("冰霜法强",attr(p,ICE_SPELL_POWER));
                case 9 -> add("召唤增幅",attr(p,SUMMON_DAMAGE));
                case 12 -> {
                    double holy=attr(p,HOLY_SPELL_POWER);
                    add("神圣法强",holy);support("神圣法强",holy);
                }
            }
        }else{
            if(n==5)add("装甲",Math.min(.30,p.getArmorValue()*.015));
            else if(n==4&&Launchers.ranged(p.getMainHandItem()))add("实箭",.04*(Launchers.crossbow(p.getMainHandItem())?9:6));
            else {
                add("有效武器攻击",Math.min(.60,Math.max(0,Gear.effectiveAttack(p)-1)*.04));
                if(n==2)add("体魄",Math.min(.20,.05*Math.floor(withoutCultivation(p,Attributes.MAX_HEALTH)/10)));
            }
            if(origin(p,1))add("天厌·法强转化",.5*spell);
        }
        double cdr=Math.min(.5,attr(p,COOLDOWN_REDUCTION));
        cool("法术冷却折算",.5*cdr);
        fate(p);
        ArtGear.apply(p,n,magic,this);
        ArtPractice.apply(p,n,magic,this);
        power=UltimateRules.power(Mcc.rank(p),sum(gains));
        supportScale=1+Math.min(.50,sum(healing));
        // Suppress floating point crumbs before rounding up to whole game ticks.
        cooldown=UltimateRules.cooldownTicks(CD[n],Math.round(sum(reductions)*1e8)/1e8,0);
        maxLeech=Lights.healthBasis(p)*.25;
    }
    private static double withoutCultivation(ServerPlayer p,net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> key){
        var a=p.getAttribute(key);
        if(a==null)return 0;
        var growth=a.getModifier(Growth.source);
        if(growth==null)return attr(p,key);
        double base=1,total=1;
        for(var m:a.getModifiers())switch(m.operation()){
            case ADD_MULTIPLIED_BASE -> base+=m.amount();
            case ADD_MULTIPLIED_TOTAL -> total*=1+m.amount();
            default -> {}
        }
        return Math.max(0,attr(p,key)-growth.amount()*base*total);
    }
    private void fate(ServerPlayer p){
        var d=data(p);
        switch(Mcc.origin(p)){
            case "mcc:origin_02" -> {
                double cap=p.getAttributeValue(MAX_MANA);
                if(magic&&cap>0&&MagicData.getPlayerMagicData(p).getMana()>=.80*cap)add("沧溟·满潮",.05);
            }
            case "mcc:origin_03" -> {if(magic)cool("星之子·星辉",.01*Math.clamp(d.getInt("stars"),0,7));}
            case "mcc:origin_04" -> {if(art==4)effect("烛照·鹰眼","crit",1);}
            case "mcc:origin_05" -> {
                if(magic)cool("一念千机·心念",.03*Arrays.stream(d.getString("thoughts").split(","))
                    .filter(x->!x.isBlank()).distinct().limit(3).count());
            }
            case "mcc:origin_06" -> {if(art==6||art==9)effect("永恒回响","echo",1);}
            case "mcc:origin_07" -> {
                if(d.getLong("fireBuff")>time(p))add("黄泉借火·还阳",Math.min(.4,d.getFloat("firePower")));
            }
            // 烛照的拔刀窗口、凡骨和两仪的额外槽位、天眷的转化已由原系统提供。
        }
    }
    void activate(ServerPlayer p){
        for(String key:traits.keySet()){
            var type=switch(key){
                case "haste" -> MobEffects.DIG_SPEED;
                case "speed" -> MobEffects.MOVEMENT_SPEED;
                case "resist" -> MobEffects.DAMAGE_RESISTANCE;
                case "regen" -> MobEffects.REGENERATION;
                default -> null;
            };
            if(type!=null)p.addEffect(new MobEffectInstance(type,60+40*level(key),0,false,true,true));
        }
        if(Boolean.getBoolean("mcc.traceArts"))System.out.println("[MCC-BD] cast="+art+" "+headline()+" "+sources());
    }
    private static String percent(double n){return String.format(Locale.ROOT,"%.1f%%",n*100).replace(".0%","%");}
    private String headline(){
        return (magic?"术法":"物理")+String.format(Locale.ROOT,"  威力 %.2f  冷却 %.2f 秒",power,cooldown/20.)
           +(art==12?"  治疗与盾 +"+percent(supportScale-1):"");
    }
    private String sources(){
        List<String> labels=new ArrayList<>();
        gains.forEach((s,v)->labels.add(s+" +"+percent(v)));
        reductions.forEach((s,v)->labels.add(s+" 冷却−"+percent(v)));
        healing.forEach((s,v)->labels.add(s+" 治疗与盾+"+percent(v)));
        traits.forEach((k,v)->labels.add(String.join("、",v.keySet())+"·"+WORDS.get(k)+level(k)));
        if(art==6)labels.add("剑谱另计");
        if(sum(gains)>1)labels.add("增伤已达上限");
        if(sum(reductions)>.25)labels.add("冷却已达上限");
        return labels.isEmpty()?"当前无额外加成":String.join("　",labels);
    }
    private static void row(net.minecraft.nbt.ListTag rows,String icon,String label,String value,String detail){
        var t=new CompoundTag();
        t.putString("icon",icon);t.putString("label",label);t.putString("value",value);t.putString("detail",detail);
        rows.add(t);
    }
    private String effectTip(String key){
        int rank=level(key);
        return switch(key){
            case "fire" -> "同一目标每秒至多触发一次，点燃 "+(1+rank)+" 秒。"+(art==1||art==12?"本招没有后续终击。":"本招已点燃且收尾时仍在燃烧，终击增伤 "+rank*6+"%。");
            case "frost" -> "同一目标每秒至多触发一次，叠 "+rank+" 层寒霜，最多 3 层。"+(art==1||art==12?"本招没有后续终击。":"本招终击前每层增伤 6%。");
            case "shock" -> "每秒至多一次，0.5 秒后对 "+(5+rank)+" 格内另一个敌人造成结算基数的 "+(20+16*rank)+"% 伤害。";
            case "break" -> "同一目标每秒至多触发一次，降低 "+rank+" 点护甲，持续 3 秒，最多降低 6 点。";
            case "leech" -> "同一目标每秒至多触发一次，按该次伤害的 "+(4*rank)+"% 恢复。单次奥义最多恢复生命上限的 25%。";
            case "crit" -> art==1?"完美拔刀必暴，倍率提高 "+(rank*10)+" 个百分点。":"每目标每秒至多判定一次，"+(rank*10)+"% 概率额外造成 50% 伤害。";
            case "echo" -> (art==3||art==5?"收招后":art==4?"满蓄延爆后或未满蓄命中后":"有效命中后")+" 0.5 秒追击一次，造成结算基数的 "+(30+20*rank)+"% 伤害。离开落点 8 格外可躲过。";
            case "guard" -> "首次有效命中时获得 "+(1+rank)+" 秒抗性提升。";
            default -> "出招时获得 "+(3+rank*2)+" 秒"+WORDS.get(key)+"效果。";
        };
    }
    CompoundTag card(ServerPlayer p){
        var t=new CompoundTag();
        var rows=new net.minecraft.nbt.ListTag();
        t.putBoolean("magic",magic);
        t.putString("detail",detail(p,art));
        t.putDouble("power",power);t.putDouble("cd",cooldown/20.);
        t.putDouble("support",supportScale-1);
        t.putDouble("gains",sum(gains));
        t.putDouble("cuts",sum(reductions));
        t.putInt("crit",level("crit"));
        t.putInt("baseCD",CD[art]);
        if(art==6)t.putInt("kinds",(int)Math.min(28,SWORDS.stream().filter(data(p).getCompound("swordIds")::getBoolean).count()));
        traits.forEach((k,v)->row(rows,"effect/"+k,WORDS.get(k)+" "+level(k),String.join("、",v.keySet()),effectTip(k)));
        if(art==6)row(rows,"nav/art","剑谱","+"+Math.min(28,SWORDS.stream().filter(data(p).getCompound("swordIds")::getBoolean).count())+"%","独立计入飞剑伤害，最高 28%");
        gains.forEach((s,v)->row(rows,"nav/power",s,"威力 +"+percent(v),"威力加成合计最高 100%"));
        reductions.forEach((s,v)->row(rows,"nav/time",s,"冷却 -"+percent(v),"缩短冷却合计最高 25%"));
        healing.forEach((s,v)->row(rows,"effect/guard",s,"治疗与盾 +"+percent(v),"治疗与盾合计最高 50%"));
        t.put("rows",rows);
        return t;
    }
    static void describe(ServerPlayer p,CompoundTag view,boolean chat){
        for(int slot=1;slot<=(origin(p,9)?2:1);slot++){
            int n=skill(p,slot);
            if(n==0||!allowed(p,n)||!learned(p,n)){
                if(chat)Mcc.tell(p,"奥义槽 "+slot+" 暂无可用招式，按 I 选择已领悟的奥义。");
                continue;
            }
            var b=new ArtBuild(p,n,magic(p,n,p.isShiftKeyDown()));
            String extra=b.sources();
            if(n==6)extra=extra.replace("剑谱另计","剑谱 +"+Math.min(28,SWORDS.stream().filter(data(p).getCompound("swordIds")::getBoolean).count())+"%");
            if(n==1&&origin(p,4))extra+="　烛照·完美窗口延至 1.25 秒";
            if((n==4||n==5)&&!origin(p,1)&&!origin(p,10))extra+="　潜行切换术法驱动";
            if(chat){
                Mcc.tell(p,"§e"+NAME[n]+"§r　"+b.headline());Mcc.tell(p,extra);
            }else{
                view.putString("bdStats"+n,b.headline());
                view.putString("bdSources"+n,extra);
            }
        }
    }
}
