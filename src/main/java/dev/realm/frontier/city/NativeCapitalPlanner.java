package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import java.util.*;

/** Districts choose specific plots without touching a level. All cells use the campaign grid's remapped ids. */
final class NativeCapitalPlanner {
    private NativeCapitalPlanner(){}
    record Site(int key,String id){}
    static final Map<String,String> TITLES=new LinkedHashMap<>();
    static {
        TITLES.put("LIVING","民居");TITLES.put("RURAL","农林牧");TITLES.put("LOCAL","仓储配送");
        TITLES.put("INDUSTRY","制造");TITLES.put("PORTS","港区");TITLES.put("ACADEMY","学宫");
        TITLES.put("CIVIC","市政");TITLES.put("DEFEND","守备");
    }
    private static List<String> candidates(String brush){
        return switch(brush){
            case "LIVING"->List.of("HOUSE","H01","HOUSE","B09","H04","H05","H11","K09");
            case "RURAL"->List.of("A07","A01","A08","A09","A10","A11","B03","A02","FOOD");
            case "LOCAL"->List.of("E01","E02","I05","E02","E04","E03");
            case "INDUSTRY"->List.of("D03","C01","D14","A16","D02","D05","C08","D07","UNION","SHOP");
            case "PORTS"->List.of("PORT","E11","F10","F03","F04","F08","F02");
            case "ACADEMY"->List.of("G01","G02","G04","G05","G13","G06","G11");
            case "CIVIC"->List.of("I05","I01","K05","I03","H10","I10","H14");
            case "DEFEND"->List.of("J13","J01","J02","J12","J03","J15","J06");
            default->throw new IllegalArgumentException("没有此分区");
        };
    }
    static int priority(String id,int stage){
        int rank=switch(id){
            case "I05"->1;case "A07"->2;case "HOUSE","H01"->3;case "E01","E05"->4;
            case "E02"->5;case "A01","FOOD"->6;case "D03"->7;case "WAY"->8;case "PORT"->9;
            case "UNION"->11;case "H10","I03","G05","G13"->16;
            default->NativePathPlanner.path(id)?0:10;
        };
        return stage*20+rank;
    }
    /** Keep the verified 127 anchors and occupied area. Two surplus shops and the freight
     * yard become working huts and a hand mill. E05 gets an actual warehouse core. */
    static List<Site> capital(){
        var plots=new ArrayList<Site>();int shops=0;
        for(var row:CapitalPlan.plots()){
            String id=row[0];
            if("SHOP".equals(id)){
                shops++;
                if(shops==1)id="E02";
                if(shops==2)id="I05";
            }
            if("E07".equals(id))id="D03";
            plots.add(new Site(cell(Integer.parseInt(row[1]),Integer.parseInt(row[2])),id));
        }
        return List.copyOf(plots);
    }
    static boolean fit(Site a,Set<Integer> occupied,int east,int south){
        if(a.key<0||a.key>=SIZE)return false;
        int left=x(a.key)/5,top=z(a.key)/5;
        int w=NativeHutPlanner.span(a.id,true),d=NativeHutPlanner.span(a.id,false);
        if(left+w-1>east||top+d-1>south)return false;
        for(int i=0;i<w;i++)for(int j=0;j<d;j++)
            if(occupied.contains(cell(left+i,top+j)))return false;
        return true;
    }
    static void claim(Site a,Set<Integer> cells){
        int left=x(a.key)/5,top=z(a.key)/5;
        int w=NativeHutPlanner.span(a.id,true),d=NativeHutPlanner.span(a.id,false);
        for(int i=0;i<w;i++)for(int j=0;j<d;j++)cells.add(cell(left+i,top+j));
    }
    static List<Site> zone(String type,int a,int b,Set<Integer> occupied,Collection<String> existing){
        if(a<0||b<0||a>=SIZE||b>=SIZE)throw new IllegalArgumentException("分区超出领地图");
        int x0=Math.min(x(a),x(b))/5,x1=Math.max(x(a),x(b))/5,z0=Math.min(z(a),z(b))/5,z1=Math.max(z(a),z(b))/5;
        var order=candidates(type);
        var counts=new HashMap<String,Integer>();
        for(String id:existing)counts.merge(id,1,Integer::sum);
        var blocked=new HashSet<>(occupied);var result=new ArrayList<Site>();
        for(int j=z0;j<=z1;j++)for(int i=x0;i<=x1;i++){
            int key=cell(i,j);
            if(blocked.contains(key))continue;
            Site chosen=null;int score=Integer.MAX_VALUE;
            for(int k=0;k<order.size();k++){
                var s=new Site(key,order.get(k));
                int n=counts.getOrDefault(s.id,0)*order.size()+k;
                if("INDUSTRY".equals(type)&&key==cell(x0,z0)&&x1-x0>=5&&z1-z0>=4&&s.id.equals("UNION"))n=-1;
                if(n<score&&fit(s,blocked,x1,z1)){chosen=s;score=n;}
            }
            if(chosen==null)continue;
            claim(chosen,blocked);result.add(chosen);counts.merge(chosen.id,1,Integer::sum);
        }
        return List.copyOf(result);
    }
}
