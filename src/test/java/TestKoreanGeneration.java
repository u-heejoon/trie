import java.util.concurrent.ThreadLocalRandom;

public class TestKoreanGeneration {

    public static void main(String[] args) {
        System.out.println("=== 한글 문장 생성 테스트 ===\n");

        ThreadLocalRandom rnd = ThreadLocalRandom.current();

        System.out.println("[ 한글 문장 10개 샘플 ]");
        for (int i = 0; i < 10; i++) {
            String korean = randomKoreanSentence(rnd, 8, 20);
            System.out.println((i + 1) + ". \"" + korean + "\" (길이: " + korean.length() + ")");
        }

        System.out.println("\n[ 영어 문장 10개 샘플 ]");
        for (int i = 0; i < 10; i++) {
            String english = randomEnglishSentence(rnd, 8, 20);
            System.out.println((i + 1) + ". \"" + english + "\" (길이: " + english.length() + ")");
        }

        System.out.println("\n[ 한글 유니코드 범위 확인 ]");
        char start = (char) 0xAC00;  // 가
        char end = (char) 0xD7A3;    // 힣
        System.out.println("시작: '" + start + "' (0xAC00)");
        System.out.println("끝: '" + end + "' (0xD7A3)");
        System.out.println("총 개수: " + (0xD7A4 - 0xAC00) + "자");

        System.out.println("\n[ 랜덤 한글 5개 ]");
        for (int i = 0; i < 5; i++) {
            char ch = (char) (0xAC00 + rnd.nextInt(0xD7A4 - 0xAC00));
            System.out.println("  " + ch + " (0x" + Integer.toHexString(ch) + ")");
        }
    }

    private static String randomKoreanSentence(ThreadLocalRandom rnd, int minLen, int maxLen) {
        // 자주 쓰는 한글 글자들
        String commonKorean =
            "가나다라마바사아자차카타파하" +
            "거너더러머버서어저처커터퍼허" +
            "고노도로모보소오조초코토포호" +
            "구누두루무부수우주추쿠투푸후" +
            "기니디리미비시이지치키티피히" +
            "게네데레메베세에제체케테페헤" +
            "개내대래매배새애재채캐태패해" +
            "겨녀뎌려며벼셔여져쳐켜텨펴혀" +
            "교뇨됴료묘뵤쇼요죠쵸쿄툐표효" +
            "국눈둔문분순은인전천큰틀필힘" +
            "간난단란만반산안잔찬간탄판한" +
            "감남담람맘밤삼암잠참캄탐팜함" +
            "강낭당랑망방상앙장창강탕팡항" +
            "김님딤림밈빔심임짐침김팀핌힘";

        int len = rnd.nextInt(minLen, maxLen + 1);

        StringBuilder sb = new StringBuilder(len + 5);
        int i = 0;
        while (i < len) {
            int tokenLen = Math.min(rnd.nextInt(2, 7), len - i);
            for (int k = 0; k < tokenLen; k++) {
                char ch = commonKorean.charAt(rnd.nextInt(commonKorean.length()));
                sb.append(ch);
            }
            i += tokenLen;
            if (i < len) sb.append(' ');
        }
        return sb.toString();
    }

    private static String randomEnglishSentence(ThreadLocalRandom rnd, int minLen, int maxLen) {
        int len = rnd.nextInt(minLen, maxLen + 1);

        StringBuilder sb = new StringBuilder(len + 5);
        int i = 0;
        while (i < len) {
            int tokenLen = Math.min(rnd.nextInt(2, 7), len - i);
            for (int k = 0; k < tokenLen; k++) {
                char ch = (char) ('a' + rnd.nextInt(26));
                sb.append(ch);
            }
            i += tokenLen;
            if (i < len) sb.append(' ');
        }
        return sb.toString();
    }
}
