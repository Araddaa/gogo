package com.gogo.service;

import com.gogo.model.TarotCard;
import com.gogo.model.TarotCard.Pip;
import java.util.*;

/**
 * 실제 타로(라이더–웨이트 체계) 78장: 메이저 아르카나 22장 + 마이너 아르카나 56장(완드·컵·소드·펜타클 × 에이스~10, 시종·기사·여왕·왕).
 * 키워드는 전통적인 정방향/역방향 의미를 짧게 옮기고, 여행 풀이와 테마는 감감이 여행에 맞춰 붙인 것이다.
 * 테마 코드는 TravelRules.THEMES(NATURE, CITY, SEA, FOOD, CAFE, CULTURE, ACTIVITY, RELAX)를 쓴다.
 */
public final class TarotDeck {
    public static final String VERSION = "TAROT-RWS78-V1";
    public static final int SIZE = 78;
    private static final List<TarotCard> CARDS;
    private static final Map<String, TarotCard> BY_ID;

    private TarotDeck() {}

    public static List<TarotCard> all() { return CARDS; }
    public static TarotCard get(int index) { return CARDS.get(index); }
    public static Optional<TarotCard> byId(String id) { return Optional.ofNullable(BY_ID.get(id)); }

    private static final String[] ROMAN = {"0","I","II","III","IV","V","VI","VII","VIII","IX","X","XI","XII","XIII","XIV","XV","XVI","XVII","XVIII","XIX","XX","XXI"};

    /** 번호, 이름, 영문, 정방향 키워드, 역방향 키워드, 정방향 여행 풀이, 역방향 여행 풀이, 정방향 테마, 역방향 테마. */
    private static final String[][] MAJOR = {
        {"바보","The Fool","새로운 시작·자유·모험","무모함·망설임","계획 없이 떠나도 좋은 때예요. 발길 닿는 대로 걸어보세요.","충동보다 한 번 더 확인하고, 가까운 곳부터 가볍게 떠나요.","ACTIVITY,NATURE","RELAX,NATURE"},
        {"마법사","The Magician","의지·재능·실현","산만함·헛된 재주","하고 싶은 걸 다 해볼 수 있는 여행. 체험 프로그램에 도전해 보세요.","일정을 욕심내지 말고 한 가지에 집중하는 여행이 좋아요.","ACTIVITY,CULTURE","CULTURE,CAFE"},
        {"여사제","The High Priestess","직관·신비·고요","숨은 뜻·단절","조용한 사찰이나 숲에서 마음의 소리를 들어보세요.","사람 많은 곳을 피해 혼자만의 시간을 가져요.","CULTURE,RELAX","NATURE,RELAX"},
        {"여황제","The Empress","풍요·자연·감각","과잉·정체","제철 음식과 꽃이 가득한 풍요로운 여행이에요.","욕심을 덜고 소박한 한 끼, 한 풍경이면 충분해요.","NATURE,FOOD","FOOD,RELAX"},
        {"황제","The Emperor","질서·계획·안정","경직·지나친 통제","탄탄한 계획으로 도시를 알차게 누비는 여행이에요.","계획표를 잠시 내려놓고 여유를 끼워 넣어요.","CITY,CULTURE","RELAX,CAFE"},
        {"교황","The Hierophant","전통·배움·가르침","틀을 깸·관습 거부","유서 깊은 궁궐·향교·박물관에서 배우는 여행이에요.","뻔한 명소 대신 나만의 골목을 찾아보세요.","CULTURE,CITY","CITY,CAFE"},
        {"연인","The Lovers","사랑·조화·선택","불균형·엇갈린 선택","소중한 사람과 노을을 함께 보는 여행이에요.","함께 가는 사람과 취향을 먼저 맞춰보세요.","SEA,CAFE","CAFE,RELAX"},
        {"전차","The Chariot","전진·승리·추진력","방향 상실·폭주","멀리, 시원하게! 드라이브와 액티비티가 기다려요.","속도를 늦추고 한 곳에 오래 머물러요.","ACTIVITY,CITY","RELAX,CITY"},
        {"힘","Strength","용기·인내·다정함","자신감 부족·조급함","정상까지 오르는 뿌듯한 산행이 어울려요.","무리하지 말고 둘레길 정도로 걸어요.","NATURE,ACTIVITY","NATURE,RELAX"},
        {"은둔자","The Hermit","성찰·고독·탐구","고립·외면","혼자 떠나는 산사와 숲길 여행이에요.","너무 숨지 말고 사람 냄새 나는 시장도 들러요.","NATURE,CULTURE","FOOD,CITY"},
        {"운명의 수레바퀴","Wheel of Fortune","전환점·행운·흐름","엇갈림·뜻밖의 변수","우연에 맡겨도 좋은 날. 예상 못 한 곳이 최고가 돼요.","계획이 틀어져도 괜찮아요. 가까운 대안을 준비해요.","CITY,ACTIVITY","RELAX,CAFE"},
        {"정의","Justice","균형·공정·판단","치우침·불공정","보고, 먹고, 쉬는 것이 고르게 들어간 여행이에요.","한쪽에 치우친 일정을 다시 맞춰보세요.","CULTURE,RELAX","NATURE,CULTURE"},
        {"매달린 사람","The Hanged Man","멈춤·새로운 관점·기다림","지연·헛된 희생","전망대나 케이블카에서 세상을 다른 눈으로 봐요.","미뤄 둔 여행, 이제는 떠날 때예요.","NATURE,RELAX","ACTIVITY,NATURE"},
        {"죽음","Death","끝과 시작·변화","변화를 거부함","익숙한 것과 작별하고 처음 가는 곳으로 떠나요.","늘 가던 곳이라도 새로운 방식으로 즐겨요.","SEA,CULTURE","CITY,CULTURE"},
        {"절제","Temperance","조화·치유·절제","과함·불균형","온천처럼 몸과 마음을 채우는 치유 여행이에요.","빡빡한 일정 사이에 쉼을 섞어요.","RELAX,NATURE","RELAX,CAFE"},
        {"악마","The Devil","욕망·집착·유혹","속박에서 벗어남","맛집·야경·쇼핑까지 마음껏 즐기는 여행이에요.","휴대폰을 내려놓고 자유로워지는 여행이에요.","FOOD,CITY","NATURE,SEA"},
        {"탑","The Tower","급변·깨달음·충격","피한 위기·작은 균열","절벽과 폭포처럼 압도적인 풍경이 기다려요.","큰 모험보다는 안전한 일정을 골라요.","NATURE,ACTIVITY","RELAX,CULTURE"},
        {"별","The Star","희망·영감·치유","실망·흐려진 믿음","밤하늘 별이 쏟아지는 곳에서 소원을 빌어요.","지친 마음을 달래줄 조용한 바다가 좋아요.","NATURE,SEA","SEA,RELAX"},
        {"달","The Moon","꿈·무의식·불안","혼란이 걷힘","달빛 아래 밤 산책과 야경 여행이에요.","안개가 걷히듯 또렷한 여행지가 기다려요.","SEA,CITY","CULTURE,NATURE"},
        {"태양","The Sun","기쁨·성공·활력","지친 활력·잠깐의 그늘","햇살 가득한 바다에서 마음껏 웃는 여행이에요.","그늘에서 잠깐 쉬어가요. 시원한 카페가 좋아요.","SEA,ACTIVITY","CAFE,RELAX"},
        {"심판","Judgement","부름·부활·결단","망설임·자기 의심","오래 마음에 품었던 그곳으로 떠날 때예요.","지난 여행을 돌아보고 다시 찾아가요.","CULTURE,SEA","CULTURE,RELAX"},
        {"세계","The World","완성·성취·일주","미완성·마무리 부족","크게 한 바퀴 도는 완성의 여행이에요.","아쉬움이 남았던 여행지를 마저 채워요.","CITY,NATURE","CULTURE,CITY"},
    };

    /** 수트: 코드, 이름, 영문, 원소, 정방향 여행 결, 역방향 여행 결, 정방향 테마, 역방향 테마, ID 접두어. */
    private static final String[][] SUITS = {
        {"WANDS","완드","Wands","불","몸을 움직이는 활동적인 여행과 잘 맞아요.","무리한 일정보다 쉬어가는 자연 속 여행이 좋아요.","ACTIVITY,CITY","NATURE,RELAX","W"},
        {"CUPS","컵","Cups","물","바다와 물가에서 마음을 채우는 여행과 잘 맞아요.","감정을 가라앉힐 조용한 카페와 쉼이 좋아요.","SEA,CAFE","RELAX,CAFE","C"},
        {"SWORDS","소드","Swords","바람","보고 배우며 생각을 정리하는 여행과 잘 맞아요.","생각을 비우는 한적한 자연이 좋아요.","CULTURE,CITY","NATURE,RELAX","S"},
        {"PENTACLES","펜타클","Pentacles","땅","맛과 자연을 오감으로 누리는 여행과 잘 맞아요.","욕심을 덜고 소박한 로컬 맛집과 시장이 좋아요.","NATURE,FOOD","FOOD,CULTURE","P"},
    };

    /** 수트별 에이스~왕 14장의 정방향·역방향 키워드. */
    private static final String[][][] MINOR = {
        { // 완드
            {"영감·새 열정","미뤄진 시작"},{"계획·선택","두려움·망설임"},{"확장·기대","지연·좁은 시야"},{"축하·안정","흔들리는 기반"},{"경쟁·갈등","갈등 회피"},
            {"승리·인정","자만·인정 욕구"},{"방어·도전","지침·포기"},{"빠른 진행·소식","지연·서두름"},{"끈기·경계","피로·의심"},{"부담·책임","짐 내려놓기"},
            {"호기심·탐험","서두름·산만함"},{"모험·열정","성급함·무모함"},{"자신감·매력","질투·과시"},{"비전·리더십","독단·조급함"}},
        { // 컵
            {"새 감정·기쁨","억눌린 감정"},{"연결·동반자","어긋남·불균형"},{"우정·축하","과함·어울림 피로"},{"권태·무관심","새로운 관심"},{"상실·후회","회복·받아들임"},
            {"추억·향수","과거에 매임"},{"상상·많은 선택지","현실 직시"},{"떠남·새 길","머뭇거림"},{"만족·소원 성취","채워지지 않음"},{"행복·가족","어긋난 기대"},
            {"설렘·감성","감정 기복"},{"낭만·제안","변덕·환상"},{"공감·다정함","감정 소모"},{"포용·평온","감정 억누름"}},
        { // 소드
            {"명료함·돌파","혼란·흐려짐"},{"망설임·교착","결단"},{"슬픔·이별","치유·회복"},{"휴식·회복","다시 움직임"},{"갈등·승부","화해·물러섬"},
            {"떠남·전환","미련·제자리"},{"전략·혼자 하기","들킴·털어놓음"},{"갇힘·제약","해방·벗어남"},{"걱정·불면","불안이 걷힘"},{"끝·바닥","회복의 시작"},
            {"호기심·관찰","성급한 말"},{"돌진·결단력","무모함·충돌"},{"명확함·독립","차가움·고립"},{"판단·지성","권위적·냉정함"}},
        { // 펜타클
            {"새 기회·풍요","놓친 기회"},{"균형·유연함","과부하"},{"협력·솜씨","손발이 안 맞음"},{"안정·절약","인색함·집착"},{"결핍·어려움","회복·도움"},
            {"나눔·베풂","불균형한 나눔"},{"기다림·수확 준비","조급함"},{"숙련·몰입","완벽주의"},{"여유·자립","과소비"},{"유산·풍요로운 가정","흔들리는 기반"},
            {"배움·새 계획","게으름·미룸"},{"성실·꾸준함","정체·지루함"},{"돌봄·실속","자기 소홀"},{"풍요·안정","물질 집착"}},
    };
    private static final String[] RANK_NAME = {"에이스","2","3","4","5","6","7","8","9","10","시종","기사","여왕","왕"};
    private static final String[] RANK_EN = {"Ace","Two","Three","Four","Five","Six","Seven","Eight","Nine","Ten","Page","Knight","Queen","King"};
    private static final String[] RANK_NUMERAL = {"ACE","II","III","IV","V","VI","VII","VIII","IX","X","PAGE","KNIGHT","QUEEN","KING"};
    private static final String[] COURT = {"page","knight","queen","king"};

    static {
        List<TarotCard> cards = new ArrayList<>(SIZE);
        for (int n = 0; n < MAJOR.length; n++) {
            String[] m = MAJOR[n];
            cards.add(new TarotCard(cards.size(), String.format("M%02d", n), "MAJOR", "", "", n, ROMAN[n], m[0], m[1], m[2], m[3], m[4], m[5],
                themes(m[6]), themes(m[7]), "", List.of()));
        }
        for (int s = 0; s < SUITS.length; s++) {
            String[] suit = SUITS[s];
            for (int r = 0; r < 14; r++) {
                String[] words = MINOR[s][r];
                int number = r + 1;
                cards.add(new TarotCard(cards.size(), String.format("%s%02d", suit[8], number), "MINOR", suit[0], suit[1], number, RANK_NUMERAL[r],
                    suit[1] + " " + RANK_NAME[r], RANK_EN[r] + " of " + suit[2], words[0], words[1],
                    words[0] + "의 기운이에요. " + suit[4], words[1] + "의 흐름이에요. " + suit[5],
                    themes(suit[6]), themes(suit[7]), r >= 10 ? COURT[r - 10] : "", pips(number)));
            }
        }
        CARDS = List.copyOf(cards);
        Map<String, TarotCard> byId = new HashMap<>();
        for (TarotCard c : CARDS) byId.put(c.getId(), c);
        BY_ID = Map.copyOf(byId);
    }

    /** 원소 이름 (완드=불 등). 메이저는 빈 문자열. */
    public static String element(String suit) {
        for (String[] s : SUITS) if (s[0].equals(suit)) return s[3];
        return "";
    }

    private static List<String> themes(String csv) { return List.of(csv.split(",")); }

    /** 숫자 카드의 수트 기호 배치 (전통 카드처럼 두 줄·가운데 줄). 에이스는 크게 하나, 궁정 카드는 표식 아래 하나. */
    static List<Pip> pips(int number) {
        final double L = 30, C = 48, R = 66;
        List<Pip> out = new ArrayList<>();
        switch (number) {
            case 1 -> out.add(new Pip(C, 68, 50));
            case 2 -> { out.add(new Pip(C, 34, 24)); out.add(new Pip(C, 102, 24)); }
            case 3 -> { for (double y : new double[]{26, 68, 110}) out.add(new Pip(C, y, 24)); }
            case 4 -> { for (double y : new double[]{34, 102}) { out.add(new Pip(L, y, 24)); out.add(new Pip(R, y, 24)); } }
            case 5 -> { out.addAll(pips(4)); out.add(new Pip(C, 68, 21)); }
            case 6 -> { for (double y : new double[]{26, 68, 110}) { out.add(new Pip(L, y, 21)); out.add(new Pip(R, y, 21)); } }
            case 7 -> { out.addAll(pips(6)); out.add(new Pip(C, 47, 18)); }
            case 8, 9, 10 -> {
                for (double y : new double[]{24, 52, 84, 112}) { out.add(new Pip(L, y, 18)); out.add(new Pip(R, y, 18)); }
                if (number == 9) out.add(new Pip(C, 68, 18));
                if (number == 10) { out.add(new Pip(C, 38, 18)); out.add(new Pip(C, 98, 18)); }
            }
            default -> out.add(new Pip(C, 92, 34)); // 궁정 카드: 위쪽에 인물 표식, 아래에 수트 기호
        }
        return out;
    }
}
