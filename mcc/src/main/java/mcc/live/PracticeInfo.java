package mcc.live;

/** Passive effects are separate from the earned mastery bonus and from art links. */
final class PracticeInfo {
    private PracticeInfo() {}
    static String effect(int n,int level){
        return n<=52?MartialNumbers.describe(n,level):MysticNumbers.describe(n,level);
    }
    static String stages(int n){
        if(n<0||n>=100)throw new IllegalArgumentException("unknown book "+n);
        return "入门 → 小成 → 登堂 → 大成 → 圆满";
    }
}
