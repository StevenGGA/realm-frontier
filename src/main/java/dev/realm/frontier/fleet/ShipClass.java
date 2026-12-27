package dev.realm.frontier.fleet;

/** Yard entitlement is independent of the drive and of a cosmetic refit. */
public enum ShipClass {
    LOCAL(1,2,"小型","芦影号、赤砚号"),
    COASTAL(1,3,"小型","潮生号"),
    STEAM(2,10,"中型","鹭江号、锦帆"),
    OCEAN(3,16,"大型","瀚岳号、南洋茶轮");

    public final int stage,depth;
    public final String size,ships;
    ShipClass(int stage,int depth,String size,String ships){
        this.stage=stage;this.depth=depth;this.size=size;this.ships=ships;
    }
    public static ShipClass of(String id){
        return switch(id){
            case "lu_ying","chi_yan" -> LOCAL;
            case "chao_sheng" -> COASTAL;
            case "lu_jiang","lu_jiang_silk" -> STEAM;
            case "han_yue","han_yue_tea" -> OCEAN;
            default -> null;
        };
    }
    public boolean accepts(int completed){return completed>=stage&&completed<=3;}
    public String glue(){
        return stage==1?"强力胶 1 耐久":"强力胶 4 耐久、蜂蜜胶 "+(stage==2?24:36)+" 耐久";
    }
    public String label(){return stage+" 级船厂 · "+size+" · 静水深 "+depth+" 格";}
}
