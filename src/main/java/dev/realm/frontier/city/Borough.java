package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.nbt.*;

final class Borough {
    static final Map<String,String> names=new LinkedHashMap<>();
    static {
        names.put("UNION","通用联合大厂");names.put("WAY","道路");names.put("HOUSE","住宅");names.put("FOOD","口粮田");names.put("SHOP","小作坊");
        names.put("LIVING","商住街区");names.put("RURAL","农林牧区");names.put("ACADEMY","学宫区");
        names.put("PORT","船厂与船坞");names.put("CIVIC","中枢区");names.put("DEFEND","军事区");
        names.put("INDUSTRY","工业区");names.put("BANK","河街");
        for(String row:"A01农庄|A02蔬菜农场|A03果园|A04经济作物种植园|A05药草园|A06温室|A07林场|A08牧牛场|A09牧羊场|A10养猪场|A11家禽场|A12马场|A13养蜂场|A14渔场|A15堆肥场|A16刷石场|B01风车磨坊|B02粮仓|B03面包房|B04屠宰场|B05乳品坊|B06酿酒坊|B07烟熏坊|B08公共食堂|B09酒馆|B10高级餐厅|B11集市|C01锯木厂|C02木器坊|C03石匠坊|C04砖窑|C05玻璃窑|C06炭窑|C07铁匠铺|C08铸造坊|C09制革坊|C10纺织坊|C11染坊|C12造纸坊|C13制箭坊|C14机械师工坊|D01大型采石场|D02水洗精炼厂|D03山岩磨选厂|D04高炉冶炼厂|D05金工联合厂|D06合金制造厂|D07双脊铁工场|D08有色金属联合厂|D09建材联合厂|D10大型木材加工厂|D11食品联合厂|D12精密机械厂|D13自动装配厂|D14动力总厂|D15魔力动力厂|E01中央仓库|E02快递员小屋|E03地区分仓|E04工厂收发货站|E05中央物流中心|E06蛙港集散站|E07马车驿站|E08铁路货运站|E09客运火车站|E10火车维修厂|E11港口货栈|E12商队营地|F01小型河埠|F02渔船码头|F03商业港口|F04大型货运港|F05小型造船厂|F06蒸汽造船厂|F07远洋造船厂|F08配套船坞|F09海军基地|F10灯塔|F11飞艇工坊|F12空港|G01悟道堂|G02修炼场|G03演法场|G04藏书阁|G05魔法学院|G06丹房|G07大型炼丹坊|G08炼器坊|G09符文工坊|G10晶核工坊|G11附魔塔|G12魔法研究院|G13观星台|G14护城阵塔|H01开拓者木屋|H02农家小院|H03工人长屋|H04联排住宅|H05沿街商宅|H06多层公寓|H07富裕市民宅邸|H08贵族庄园|H09领主府|H10王宫|H11医院|H12学校|H13大学|H14图书馆|H15公共浴场|H16墓园|H17神殿、教堂、祠堂|K01城镇道路、石板大道、乡间土路|K02桥梁、隧道、高架铁路|K03水井、引水渠、水塔|K04农田灌溉系统|K05城市广场、集市摊位|K06路灯、路牌、公告栏|K07城墙转角、护城河|K08工业高架传动与物流管廊|K09公园、庭院、纪念碑|I01村公所|I02市政厅|I03王国议政厅|I04地方总督府|I05建筑工小屋|I06工程总署|I07商会|I08外交使馆|I09国库|I10地图测绘院|I11冒险者公会|I12王国档案馆|J01民兵营地|J02正规军营|J03靶场|J04骑兵营|J05法师兵营|J06军需坊|J07军械库|J08攻城机械厂|J09军事学院|J10野战医院|J11城墙|J12城门楼|J13瞭望塔|J14边境要塞|J15大型城堡".split("[|]"))names.put(row.substring(0,3),row.substring(3));
    }
    static String resolve(String id,int n){
        return switch(id){
            case "LIVING"->List.of("H05","H04","H06","H03","H07","H08","H11","H12","K09").get(n%9);
            case "RURAL"->List.of("A01","B01","A07","A08","A09","A03","A02","A11","B03").get(n%9);
            case "ACADEMY"->List.of("G05","G13","G04","G02","G06","G11").get(n%6);
            case "CIVIC"->List.of("I01","H10","I03","K05","I10","H14").get(n%6);
            case "DEFEND"->List.of("J01","J02","J03","J15","J04","J08","J12","J13").get(n%8);
            case "INDUSTRY"->List.of("D14","A16","D03","D02","D05","D07","D08","D10","D11","D12").get(n%10);
            default->id;
        };
    }
    static Plant plant(String id){
        return switch(id){
            case "D14","D15"->Plant.POWER;case "A16"->Plant.QUARRY;
            case "D03"->Plant.MILL;case "D02"->Plant.WASH;case "D05"->Plant.PACK;
            case "D07"->Plant.IRONWORKS;default->null;
        };
    }
    static Zone zone(String id){
        if(plant(id)!=null)return Zone.MILL;
        return switch(id){
            case "WAY"->Zone.ROAD;case "HOUSE"->Zone.HOME;case "FOOD"->Zone.FIELD;
            case "SHOP"->Zone.MILL;case "PORT","F01","F05","F06","F07","F08"->Zone.WHARF;
            default->null;
        };
    }
    static boolean trade(String id){return zone(id)==null&&"CDEF".indexOf(id.charAt(0))>=0;}
    static boolean estate(String id){return !id.equals("BANK")&&zone(id)==null&&"AB".indexOf(id.charAt(0))>=0;}
    static int span(String id,boolean wide){
        if(id.equals("UNION"))return wide?UnionDesign.cols():UnionDesign.rows();
        if(plant(id)!=null)return wide?2:1;
        if(zone(id)!=null)return 1;
        if(trade(id))return wide?TradePlans.width(id):TradePlans.depth(id);
        return switch(id){
            case "H10","J15"->4;
            case "G05"->3;
            case "H05","H06","H08","H13","G12","G13","J02","J04","K05","A09","A10","A11","A12","B01"->2;
            case "A01","A07","A08"->wide?3:2;
            case "A02","A03","A04","A05","A06","H04","H09","H11","I02","I03","I06","G07","G08","J06","J09"->wide?2:1;
            case "H17","G03","J03","J05"->wide?1:2;
            case "J08","J14"->wide?3:2;
            default->1;
        };
    }
    static int cap(String id){
        return switch(id){case "WAY","FOOD","F01","F05"->1;case "F06"->2;default->3;};
    }
    static int unlock(String id){
        if(zone(id)==Zone.WHARF)return 2;
        return switch(id){case "H10","J15"->6;case "G05","G13","I03","H13"->4;
            case "D07"->2;case "UNION","D08","D09","D10","D11","D12","D13","E05","E06","J02","H06"->3;default->1;};
    }
    static int style(Town t){return switch(Architecture.Region.values()[t.region]){case RIVER->0;case PINE->1;case DUNE->2;case MEADOW->3;default->t.region;};}
    static Map<BlockPos,BlockState> draw(String id,int stage,BlockPos at,int width,int depth,int style){
        if(id.equals("UNION"))return UnionDesign.plan(at,style);
        var out=new LinkedHashMap<BlockPos,BlockState>(estate(id)?EstatePlans.plan(id,stage,at,width,depth,style):
            trade(id)?TradePlans.plan(id,stage,at,width,depth,style):
            WardPlans.plan(id.equals("BANK")?"K01_CANAL":id,stage,at,width,depth,style));
        if(estate(id))OrchardDesign.finish(id,stage,at,width,depth,style,out);
        else if(trade(id)){
            if(id.startsWith("E"))DepotDesign.finish(id,stage,at,width,depth,style,out);
            if(id.startsWith("F"))WaterfrontDesign.finish(id,stage,at,width,depth,style,out);
        }else if(id.startsWith("H")||id.startsWith("K")||id.equals("BANK"))StreetsDesign.finish(id,stage,at,width,depth,style,out);
        else if(id.startsWith("G"))ArtsDesign.finish(id,stage,at,width,depth,style,out);
        else CitadelDesign.finish(id,stage,at,width,depth,style,out);
        return out;
    }
}
