package mcc.live;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import static mcc.live.Mcc.*;

/** Free test-season reselection. The draft exists only for this connected player. */
final class Reselection {
    private record Draft(String mode, UUID token, String start, String origin) {}
    private static final Map<ServerPlayer, Draft> drafts = new WeakHashMap<>();

    private static boolean available(ServerPlayer p) {
        if (!data(p).getBoolean("kitIssued")) {
            tell(p,"请先腾出背包空位，领取首次行囊后再重选。");
            return false;
        }
        if (Arts.busy(p) || Fates.busy(p)) {
            tell(p,"请结束施放并脱战后再重选。");
            return false;
        }
        return true;
    }

    static boolean handle(ServerPlayer p, String[] args) {
        var d=data(p);
        switch (args[0]) {
            case "reselect", "reset" -> {
                String mode;
                if (args[0].equals("reselect") && args.length==1) mode="both";
                else if (args[0].equals("reset") && args.length==2 &&
                        (args[1].equals("origin") || args[1].equals("start"))) mode=args[1];
                else {
                    tell(p,"免费重选  /mcc reselect  ·  /mcc reset origin  ·  /mcc reset start");
                    return true;
                }
                if (!available(p)) return true;
                Draft draft=new Draft(mode,UUID.randomUUID(),d.getString("start"),origin(p));
                drafts.put(p,draft);
                var view=d.copy();
                view.putString("editMode",mode);
                view.putString("editToken",draft.token().toString());
                PacketDistributor.sendToPlayer(p,new Bridge.State(view));
                return true;
            }
            case "cancelEdit", "confirmEdit" -> {
                Draft draft=drafts.get(p);
                if (draft==null || args.length<2 || !draft.token().toString().equals(args[1])) return true;
                drafts.remove(p);
                if (args[0].equals("cancelEdit")) return true;
                if (args.length!=4 || !available(p)) return true;
                String start=Bridge.id("start",Bridge.num(args,2,1,7));
                String fate=Bridge.id("origin",Bridge.num(args,3,1,10));
                if (!draft.start().equals(d.getString("start")) || !draft.origin().equals(origin(p))
                        || (draft.mode().equals("origin") && !start.equals(draft.start()))
                        || (draft.mode().equals("start") && !fate.equals(draft.origin()))) {
                    tell(p,"选择已过期，请重新打开重选界面。");
                    return true;
                }
                if (!fate.equals(draft.origin())) Fates.reselect(p,fate);
                d.putString("start",start);
                sync(p);
                tell(p,"§e重选完成。§f已保留修为与物品，起装不重复发放。");
                System.out.println("[MCC] reselected "+p.getScoreboardName()+" "+draft.mode()+" "+start+" "+fate);
                return true;
            }
            default -> {return false;}
        }
    }

    static void reconcileSlots(ServerPlayer p) {
        var d=data(p);
        for (int slot=1; slot<=2; slot++) {
            for (boolean legacy:new boolean[]{false,true}) {
                String id=d.getString((legacy?"legacy":"book")+slot);
                boolean enabled=slot==1 || origin(p).equals(legacy?Practice.FG:Practice.YY);
                if (!id.isEmpty() && (!enabled || !Practice.permitted(p,id)))
                    Practice.replace(p,legacy,slot,"");
            }
            int skill=Arts.skill(p,slot);
            if (!Arts.slotOK(p,slot) || !Arts.allowed(p,skill) || !Arts.learned(p,skill)) d.remove("skill"+slot);
        }
    }
}
