package ngram;

import java.util.List;

/**
 * N-gram Index 사용 예제
 */
public class NgramIndexExample {

    public static void main(String[] args) {
        System.out.println("=== N-gram Index 예제 ===\n");

        // ========================================
        // 예제 1: 단어 단위 Unigram
        // ========================================
        System.out.println("[ 예제 1: 단어 단위 Unigram ]");
        TokenizationConfig config1 = TokenizationConfig.wordUnigram();
        NgramIndex index1 = new NgramIndex(config1);

        index1.insert("hello beautiful world", 100);
        index1.insert("beautiful morning", 80);
        index1.insert("good morning world", 90);

        System.out.println("설정: " + config1);
        System.out.println("검색: 'beautiful'");
        List<String> results = index1.search("beautiful");
        results.forEach(s -> System.out.println("  - " + s));
        System.out.println();

        // ========================================
        // 예제 2: 단어 단위 Bigram
        // ========================================
        System.out.println("[ 예제 2: 단어 단위 Bigram ]");
        TokenizationConfig config2 = TokenizationConfig.wordBigram();
        NgramIndex index2 = new NgramIndex(config2);

        index2.insert("hello beautiful world", 100);
        index2.insert("beautiful morning", 80);
        index2.insert("good morning world", 90);

        System.out.println("설정: " + config2);
        System.out.println("검색: 'morning world'");
        results = index2.search("morning world");
        results.forEach(s -> System.out.println("  - " + s));
        System.out.println();

        // ========================================
        // 예제 3: 단어 단위 1-3 gram (유연한 매칭)
        // ========================================
        System.out.println("[ 예제 3: 단어 단위 1-3 gram ]");
        TokenizationConfig config3 = TokenizationConfig.wordFlexible();
        NgramIndex index3 = new NgramIndex(config3);

        index3.insert("hello beautiful world", 100);
        index3.insert("beautiful morning", 80);

        System.out.println("설정: " + config3);
        System.out.println("검색: 'hello world' (띄어쓰기 있음)");
        results = index3.search("hello world");
        results.forEach(s -> System.out.println("  - " + s));
        System.out.println();

        // ========================================
        // 예제 4: 문자 단위 2-3 gram
        // ========================================
        System.out.println("[ 예제 4: 문자 단위 2-3 gram ]");
        TokenizationConfig config4 = TokenizationConfig.characterFlexible();
        NgramIndex index4 = new NgramIndex(config4);

        index4.insert("hello", 100);
        index4.insert("hello world", 80);

        System.out.println("설정: " + config4);
        System.out.println("검색: 'wor'");
        results = index4.search("wor");
        results.forEach(s -> System.out.println("  - " + s));
        System.out.println();

        // ========================================
        // 예제 5: 한글 단어 단위
        // ========================================
        System.out.println("[ 예제 5: 한글 단어 단위 ]");
        TokenizationConfig config5 = new TokenizationConfig.Builder()
                .unit(TokenizationConfig.TokenizationUnit.WORD)
                .gramRange(1, 2)
                .build();
        NgramIndex index5 = new NgramIndex(config5);

        index5.insert("자전거", 100);
        index5.insert("전기 자전거", 80);
        index5.insert("자동차", 90);

        System.out.println("설정: " + config5);
        System.out.println("검색: '자전거'");
        results = index5.search("자전거");
        results.forEach(s -> System.out.println("  - " + s));
        System.out.println();

        System.out.println("검색: '전기'");
        results = index5.search("전기");
        results.forEach(s -> System.out.println("  - " + s));
        System.out.println();

        // ========================================
        // 예제 6: 한글 문자 단위
        // ========================================
        System.out.println("[ 예제 6: 한글 문자 단위 2-3 gram ]");
        TokenizationConfig config6 = new TokenizationConfig.Builder()
                .unit(TokenizationConfig.TokenizationUnit.CHARACTER)
                .whitespace(TokenizationConfig.WhitespaceHandling.REMOVE)
                .gramRange(2, 3)
                .build();
        NgramIndex index6 = new NgramIndex(config6);

        index6.insert("자전거", 100);
        index6.insert("전기자전거", 80);
        index6.insert("자동차", 90);

        System.out.println("설정: " + config6);
        System.out.println("검색: '자전' (부분 문자열)");
        results = index6.search("자전");
        results.forEach(s -> System.out.println("  - " + s));
        System.out.println();

        System.out.println("검색: '전기' (부분 문자열)");
        results = index6.search("전기");
        results.forEach(s -> System.out.println("  - " + s));
        System.out.println();

        // ========================================
        // 통계
        // ========================================
        System.out.println("[ 통계 정보 ]");
        index6.printStats();
        System.out.println();

        // ========================================
        // 예제 7: 커스텀 설정
        // ========================================
        System.out.println("[ 예제 7: 커스텀 설정 ]");
        TokenizationConfig config7 = new TokenizationConfig.Builder()
                .unit(TokenizationConfig.TokenizationUnit.CHARACTER)
                .whitespace(TokenizationConfig.WhitespaceHandling.KEEP)
                .gramRange(4, 5)
                .build();
        NgramIndex index7 = new NgramIndex(config7);

        index7.insert("hello world", 100);

        System.out.println("설정: " + config7);
        System.out.println("검색: 'lo w' (공백 포함)");
        results = index7.search("lo w");
        results.forEach(s -> System.out.println("  - " + s));
        System.out.println();

        // ========================================
        // 예제 8: 가중치 기반 랭킹
        // ========================================
        System.out.println("[ 예제 8: 가중치 기반 랭킹 ]");
        TokenizationConfig config8 = TokenizationConfig.wordUnigram();
        NgramIndex index8 = new NgramIndex(config8);

        index8.insert("자전거", 50);
        index8.insert("전기 자전거", 100);  // 높은 가중치
        index8.insert("접이식 자전거", 30);

        System.out.println("설정: " + config8);
        System.out.println("검색: '자전거' (가중치 순)");
        results = index8.search("자전거", 3);
        for (int i = 0; i < results.size(); i++) {
            String sentence = results.get(i);
            int weight = index8.getWeight(sentence);
            System.out.println("  " + (i + 1) + ". " + sentence + " (weight: " + weight + ")");
        }
        System.out.println();
    }
}
