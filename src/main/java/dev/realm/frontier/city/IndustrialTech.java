package dev.realm.frontier.city;

import dev.realm.frontier.Panel;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;

/** Town knowledge follows the sealed depot. Only a material observation or a finished factory is evidence. */
final class IndustrialTech {
    private IndustrialTech() {}
    private static final String KEY="realmfrontier_industrial_tech";
    private static final int RINSING=1, PRESS=2, DRIVE=4, ALL=RINSING|PRESS|DRIVE;

    static int proof(String id) {
        return switch(id) {
            case "minecraft:gravel" -> RINSING;
            case "minecraft:iron_nugget" -> PRESS;
            case "create:iron_sheet" -> DRIVE;
            default -> 0;
        };
    }

    private static int proof(Item item) {
        if (item==null || item==Items.AIR) return 0;
        var id=BuiltInRegistries.ITEM.getKey(item);
        return id==null ? 0 : proof(id.toString());
    }

    private static int need(Plant kind) {
        return switch(kind) {
            case WASH -> RINSING;
            case PACK -> PRESS;
            case POWER,IRONWORKS -> DRIVE;
            case MILL, QUARRY -> 0;
            default -> -1;
        };
    }

    static boolean unlocks(int mask,Plant kind) {
        int required=need(kind);
        return required>=0 && (mask&required)==required;
    }

    static String requirement(Plant kind) {
        return switch(kind) {
            case MILL,QUARRY -> "建镇即掌握";
            case WASH -> "先用圆石磨出砂砾，或带砂砾回镇示范。";
            case PACK -> "先水洗砂砾淘取铁粒，或将铁锭拆成铁粒带回镇。";
            case POWER -> "先冲压铁锭做出铁板，或带机械动力的铁板回镇示范。";
            case IRONWORKS -> "将机械动力的铁板带回镇示范，镇级二级后可建。";
            default -> "旧厂型无法新建。";
        };
    }

    static int history(CompoundTag data,UUID town) {
        var study=data.getCompound(KEY);
        return study.hasUUID("Town") && town.equals(study.getUUID("Town")) ? study.getInt("Seen")&ALL : 0;
    }

    static boolean remember(CompoundTag data,UUID town,int proof) {
        int prior=history(data,town), next=prior|(proof&ALL);
        if (prior==next) return false;
        CompoundTag study=new CompoundTag();
        study.putUUID("Town",town);
        study.putInt("Seen",next);
        data.put(KEY,study);
        return true;
    }

    static int completed(TownBook.Town t) {
        int result=0;
        for (var lot:t.plots.values()) {
            if (lot.plant!=null && lot.built && !lot.legacyPlant && !lot.assembling()) result|=Math.max(0,need(lot.plant));
        }
        return result;
    }

    private static int samples(Container inventory) {
        int found=0;
        for(int slot=0;slot<inventory.getContainerSize() && found!=ALL;slot++) {
            var stack=inventory.getItem(slot);
            if(!stack.isEmpty())found|=proof(stack.getItem());
        }
        return found;
    }

    private static void save(BarrelBlockEntity depot,TownBook.Town t,int mask) {
        if (depot!=null && remember(depot.getPersistentData(),t.seal,mask))depot.setChanged();
    }

    /** Item-triggered: no periodic inventory polling and no forced chunk loads. */
    static void observe(ServerLevel w,TownBook.Town t,Item product) {
        int bits=proof(product);
        if(bits!=0)save(Works.depot(w,t),t,bits);
    }

    static boolean known(ServerLevel w,TownBook.Town t,Plant kind) {
        if(unlocks(0,kind))return true;
        var depot=Works.depot(w,t);
        int saved=depot==null?0:history(depot.getPersistentData(),t.seal);
        return unlocks(saved,kind) || unlocks(completed(t),kind);
    }

    /** Rebuild knowledge after a depot change from existing machines, current stock and the lord's inventory. */
    static void demonstrate(ServerPlayer p,TownBook.Town t) {
        if(!City.local(p,t))return;
        var depot=Works.depot(p.serverLevel(),t);
        if(depot==null || depot.getLootTable()!=null)return;
        int bits=completed(t)|samples(depot);
        if(t.owner.equals(p.getUUID()))bits|=samples(p.getInventory());
        save(depot,t,bits);
    }

    private static String process(Plant kind) {
        return switch(kind) {
            case QUARRY -> "选址时看岩层图。十种石料各地都有，圆石占四成。先攒一批圆石。";
            case MILL -> "一级石磨能把圆石磨成砂砾。二级新翼能粉碎含矿石料。";
            case WASH -> "用水洗砂砾，有机会得到铁粒。也能洗红沙淘金。";
            case PACK -> "九粒铁可合成铁锭，铁锭用动力冲压机轧成铁板。一级机器可用手摇曲柄带动。";
            case POWER -> "为厂区供能。升到二级可接入架空链网，三级还能通过蛙港转运包裹。";
            case IRONWORKS -> "镇级二级后选两块相邻空地，分三期备料。竣工后装入正转晶核，投入圆石即可在厂内生产铁板。";
            default -> "";
        };
    }

    static void open(ServerPlayer player,TownBook.Town t) {
        if(!City.local(player,t))return;
        demonstrate(player,t);
        Panel.open(player,"工业科技 · "+t.name,(p,ui)->{
            if(!City.local(p,t)){City.back(ui);return;}
            var depot=Works.depot(p.serverLevel(),t);
            if(depot==null) {
                ui.info(Items.BARRIER,"镇仓暂不可用","请核对镇仓封印与区块。接回镇仓后，可带实物重新登记。");
            } else {
                int mask=history(depot.getPersistentData(),t.seal)|completed(t);
                var types=PlantBuilding.types();
                long known=types.stream().filter(kind->unlocks(mask,kind)).count();
                ui.add(Items.WRITABLE_BOOK,"示范登记 · 已掌握 "+known+"/"+types.size(),
                    "生产线见到砂砾、铁粒或铁板时，本镇就记住对应工艺。领主可把实物带回来，或将材料放入镇仓再点这里。"
                    +"\n每样一件就够，保留原物。原生机械动力制作、采集或交易得来的材料也可以。"
                    +"\n三项工艺可分别示范。更换镇仓后，已完工工厂与现有材料都能帮助恢复记录。",
                    q->open(q,t));
                for(Plant kind:types) {
                    boolean done=unlocks(mask,kind);
                    ui.info(kind.icon(),(done?"已掌握 · ":"待示范 · ")+kind.title,
                        (done && need(kind)!=0 ? "已登记工艺。\n" : requirement(kind)+"\n")+process(kind));
                }
            }
            ui.info(Items.MAP,"镇级 "+Works.level(t)+" · "+Works.levelName(t),
                "常规工厂一级占一格，二级合并相邻地块，三级增加包裹运输。双脊铁工场要求镇级二级，开工即占两格。"
                +"\n道路、住宅、麦田和加工建筑各一处可升二级。再添一条路和一栋住宅，完成一次扩建，升三级。"
                +"\n"+Works.progress(t));
            ui.add(Items.ARROW,"返回工厂","查看选址、建造与线路。",Factories::open);
        });
    }
}
