package dev.realm.frontier;

import dev.realm.frontier.FirstDay.Bag;
import dev.realm.frontier.FirstDay.Crystal;
import dev.realm.frontier.city.City;
import dev.realm.frontier.magic.StudyStatus;
import dev.realm.frontier.magic.StudyStatus.Stage;

/** Server-independent checks. Text describes a suggestion, never a claim that a grant or build occurred. */
public final class FirstDayTest {
    private static int checks;

    private static void contains(String hint, String expected) {
        if (!hint.contains(expected) || hint.codePointCount(0, hint.length()) > 80)
            throw new AssertionError("Expected concise " + expected + " in " + hint);
        ++checks;
    }

    public static void main(String[] args) {
        var empty = new StudyStatus(Stage.EMPTY, 0, 0);
        var none = new Crystal(0,false,false);
        var blank = new Crystal(0,true,false);
        var newPlayer = new Bag(false, 0, false, false, false, none);
        var caster = new Bag(false, 1, true, true, false, none);
        contains(FirstDay.practice(newPlayer, empty), "砍一块原木");
        contains(FirstDay.practice(new Bag(true, 0, false, false, false, none), empty), "开料");
        contains(FirstDay.practice(new Bag(false, 4, false, false, false, none), empty), "上下放");
        contains(FirstDay.practice(new Bag(false, 1, true, false, false, none), empty), "随身合成格");
        contains(FirstDay.practice(caster, empty), "中心");
        contains(FirstDay.practice(caster, new StudyStatus(Stage.TRIAL, 5, 0)), "5/8");
        contains(FirstDay.practice(caster, new StudyStatus(Stage.DRAFT, 0, 0)), "试演");
        contains(FirstDay.practice(caster, new StudyStatus(Stage.OVER_LIMIT, 0, 0)), "擦去");
        contains(FirstDay.practice(newPlayer, new StudyStatus(Stage.READY, 8, 0)), "收录并选用");
        contains(FirstDay.practice(newPlayer, new StudyStatus(Stage.LIBRARY, 8, 0)), "术库");
        contains(FirstDay.industry(none, 16), "木桶");
        contains(FirstDay.industry(new Crystal(0,false,true), -16), "紫水晶碎片");
        contains(FirstDay.industry(blank, -8), "调速");
        contains(FirstDay.industry(blank, -16), "刻录至空白晶体");
        contains(FirstDay.industry(new Crystal(16,false,false), 0), "右击谐振动力座");
        for (int slow : new int[]{-8,8}) {
            var low = new Crystal(slow,false,false);
            contains(FirstDay.industry(low, 0), slow+" RPM");
            contains(FirstDay.industry(low, slow), "引炁炉座供热 5 分钟");
            contains(FirstDay.industry(low, 16), "空白晶体");
            contains(FirstDay.industry(new Crystal(slow,true,true), -24), "刻录至空白晶体");
            for (int drive : new int[]{-32,-24,-16,16,24,32}) {
                if (Crystal.prefer(slow,drive)!=drive || Crystal.prefer(drive,slow)!=drive)
                    throw new AssertionError("mixed crystal order " + slow + "/" + drive);
                contains(FirstDay.industry(new Crystal(drive,true,false), slow), drive+" RPM 晶体右击谐振动力座");
            }
        }

        // Mask bits correspond to registered plots, not assumed inventory or unloaded block states.
        for (int mask = 0; mask < 32; mask++) {
            boolean road = (mask & 1) != 0, home = (mask & 2) != 0, crop = (mask & 4) != 0;
            boolean mill = (mask & 8) != 0, wharf = (mask & 16) != 0;
            String expected = !road ? "修路" : !crop ? "麦田" : !mill ? "加工棚" :
                !home ? "住宅" : !wharf ? "河埠货亭" : "beixi_01.nbt";
            contains(FirstDay.townHint(new City.Guide(null,17,road,home,crop,mill,wharf,false,true,false)), expected);
            contains(FirstDay.townHint(new City.Guide(null,17,road,home,crop,mill,wharf,true,true,false)), "工单与生产");
        }
        contains(FirstDay.townHint(new City.Guide(null,5,false,false,false,false,false,false,false,false)), "旧镇");
        contains(FirstDay.townHint(new City.Guide(null,17,false,false,false,false,false,false,false,false)), "白床");
        contains(FirstDay.townHint(new City.Guide(null,17,false,false,false,false,false,false,false,true)), "迎新");
        System.out.println("FirstDayTest OK " + checks + " guidance decisions");
    }
}
