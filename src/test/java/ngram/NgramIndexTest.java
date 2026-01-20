package ngram;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class NgramIndexTest {

    private NgramIndex index;

    @BeforeEach
    void setUp() {
        // 기본 설정 초기화
    }

    // ========================================
    // 단어 단위 테스트
    // ========================================

    @Test
    void testWordUnigram() {
        // 설정: 단어 단위 Unigram (1단어씩)
        TokenizationConfig config = new TokenizationConfig.Builder()
                .unit(TokenizationConfig.TokenizationUnit.WORD)
                .gramRange(1, 1)
                .build();

        index = new NgramIndex(config);

        // 데이터 삽입
        index.insert("hello beautiful world", 100);
        index.insert("beautiful morning", 80);
        index.insert("good morning world", 90);

        // 검색: "beautiful" → 2개 매칭
        List<String> results = index.search("beautiful");
        assertEquals(2, results.size());
        assertTrue(results.contains("hello beautiful world"));
        assertTrue(results.contains("beautiful morning"));

        // 검색: "morning" → 2개 매칭
        results = index.search("morning");
        assertEquals(2, results.size());
        assertTrue(results.contains("beautiful morning"));
        assertTrue(results.contains("good morning world"));

        // 검색: "hello" → 1개 매칭
        results = index.search("hello");
        assertEquals(1, results.size());
        assertEquals("hello beautiful world", results.get(0));
    }

    @Test
    void testWordBigram() {
        // 설정: 단어 단위 Bigram (2단어씩)
        TokenizationConfig config = new TokenizationConfig.Builder()
                .unit(TokenizationConfig.TokenizationUnit.WORD)
                .gramRange(2, 2)
                .build();

        index = new NgramIndex(config);

        index.insert("hello beautiful world", 100);
        index.insert("beautiful morning", 80);
        index.insert("good morning world", 90);

        // 검색: "beautiful world" → Bigram 정확히 매칭되지 않음
        // "hello beautiful world"의 bigrams: ["hello beautiful", "beautiful world"]
        List<String> results = index.search("beautiful world");
        // "beautiful world" → bigrams: ["beautiful world"]
        assertEquals(1, results.size());
        assertEquals("hello beautiful world", results.getFirst());

        // 검색: "morning world" → "good morning world"와 매칭
        results = index.search("morning world");
        assertEquals(1, results.size());
        assertEquals("good morning world", results.getFirst());
    }

    @Test
    void testWordFlexible() {
        // 설정: 단어 단위 1-3 gram (유연한 매칭)
        TokenizationConfig config = TokenizationConfig.wordFlexible();

        index = new NgramIndex(config);

        index.insert("hello beautiful world", 100);

        // "hello beautiful world"의 N-grams:
        // 1-gram: ["hello", "beautiful", "world"]
        // 2-gram: ["hello beautiful", "beautiful world"]
        // 3-gram: ["hello beautiful world"]

        // 검색: "beautiful" → unigram 매칭
        List<String> results = index.search("beautiful");
        assertEquals(1, results.size());

        // 검색: "hello world" → unigrams 2개 매칭
        results = index.search("hello world");
        assertEquals(1, results.size());
        assertEquals("hello beautiful world", results.get(0));
    }

    // ========================================
    // 문자 단위 테스트
    // ========================================

    @Test
    void testCharacterNgram() {
        // 설정: 문자 단위 Trigram (3글자씩)
        TokenizationConfig config = new TokenizationConfig.Builder()
                .unit(TokenizationConfig.TokenizationUnit.CHARACTER)
                .whitespace(TokenizationConfig.WhitespaceHandling.REMOVE)
                .gramRange(3, 3)
                .build();

        index = new NgramIndex(config);

        index.insert("hello", 100);
        index.insert("hello world", 80);

        // "hello" → "hello" (공백 제거)
        // Trigrams: ["hel", "ell", "llo"]

        // "hello world" → "helloworld"
        // Trigrams: ["hel", "ell", "llo", "low", "owo", "wor", "orl", "rld"]

        // 검색: "hel" → 2개 매칭
        List<String> results = index.search("hel");
        assertEquals(2, results.size());

        // 검색: "wor" → 1개 매칭
        results = index.search("wor");
        assertEquals(1, results.size());
        assertEquals("hello world", results.get(0));
    }

    @Test
    void testCharacterFlexible() {
        // 설정: 문자 단위 2-3 gram
        TokenizationConfig config = TokenizationConfig.characterFlexible();

        index = new NgramIndex(config);

        index.insert("hello", 100);

        // "hello" → 공백 제거 → "hello"
        // 2-grams: ["he", "el", "ll", "lo"]
        // 3-grams: ["hel", "ell", "llo"]

        // 검색: "he" → 매칭
        List<String> results = index.search("he");
        assertEquals(1, results.size());
        assertEquals("hello", results.get(0));

        // 검색: "ll" → 매칭
        results = index.search("ll");
        assertEquals(1, results.size());
        assertEquals("hello", results.get(0));
    }

    // ========================================
    // 한글 테스트
    // ========================================

    @Test
    void testKorean() {
        // 설정: 단어 단위 1-2 gram
        TokenizationConfig config = new TokenizationConfig.Builder()
                .unit(TokenizationConfig.TokenizationUnit.WORD)
                .gramRange(1, 2)
                .build();

        index = new NgramIndex(config);

        index.insert("자전거", 100);
        index.insert("전기 자전거", 80);
        index.insert("자동차", 90);

        // 검색: "자전거" → 2개 매칭
        List<String> results = index.search("자전거");
        assertEquals(2, results.size());

        // 검색: "전기" → 1개 매칭
        results = index.search("전기");
        assertEquals(1, results.size());
        assertEquals("전기 자전거", results.get(0));
    }

    @Test
    void testKoreanCharacterNgram() {
        // 설정: 문자 단위 2-3 gram
        TokenizationConfig config = new TokenizationConfig.Builder()
                .unit(TokenizationConfig.TokenizationUnit.CHARACTER)
                .whitespace(TokenizationConfig.WhitespaceHandling.REMOVE)
                .gramRange(2, 3)
                .build();

        index = new NgramIndex(config);

        index.insert("자전거", 100);
        index.insert("전기자전거", 80);

        // "자전거" → "자전거"
        // 2-grams: ["자전", "전거"]
        // 3-grams: ["자전거"]

        // "전기자전거" → "전기자전거"
        // 2-grams: ["전기", "기자", "자전", "전거"]
        // 3-grams: ["전기자", "기자전", "자전거"]

        // 검색: "자전" → 2개 매칭
        List<String> results = index.search("자전");
        assertEquals(2, results.size());

        // 검색: "전기" → 1개 매칭
        results = index.search("전기");
        assertEquals(1, results.size());
        assertEquals("전기자전거", results.getFirst());
    }

    // ========================================
    // 업데이트/삭제 테스트
    // ========================================

    @Test
    void testUpdateWeight() {
        TokenizationConfig config = TokenizationConfig.wordUnigram();
        index = new NgramIndex(config);

        index.insert("hello world", 100);
        assertEquals(100, index.getWeight("hello world"));

        // 가중치 업데이트
        index.updateWeight("hello world", 200);
        assertEquals(200, index.getWeight("hello world"));

        // 가중치 증가
        index.increaseWeight("hello world");
        assertEquals(201, index.getWeight("hello world"));
    }

    @Test
    void testRemove() {
        TokenizationConfig config = TokenizationConfig.wordUnigram();
        index = new NgramIndex(config);

        index.insert("hello world", 100);
        index.insert("beautiful world", 80);

        assertTrue(index.contains("hello world"));
        assertEquals(2, index.getSentenceCount());

        // 삭제
        index.remove("hello world");
        assertFalse(index.contains("hello world"));
        assertEquals(1, index.getSentenceCount());

        // 검색: "world" → 1개만 남음
        List<String> results = index.search("world");
        assertEquals(1, results.size());
        assertEquals("beautiful world", results.get(0));
    }

    // ========================================
    // 통계 테스트
    // ========================================

    @Test
    void testStatistics() {
        TokenizationConfig config = TokenizationConfig.wordFlexible();
        index = new NgramIndex(config);

        index.insert("hello beautiful world", 100);
        index.insert("good morning", 80);

        assertEquals(2, index.getSentenceCount());
        assertTrue(index.getNgramCount() > 0);

        index.printStats();
    }

    // ========================================
    // 한글 초성 검색 테스트
    // ========================================

    @Test
    void testKoreanChosungSearch() {
        // 설정: 한글 자모 분해 + Character 2-3 gram
        TokenizationConfig config = TokenizationConfig.koreanJamo();
        index = new NgramIndex(config);

        index.insert("자전거", 100);
        index.insert("전기자전거", 80);
        index.insert("자동차", 90);

        // 초성 검색: "ㅈㅈㄱ" → "자전거", "전기자전거" 매칭
        List<String> results = index.search("ㅈㅈㄱ");
        assertEquals(2, results.size());
        assertTrue(results.contains("자전거"));
        assertTrue(results.contains("전기자전거"));

        // 초성 검색: "ㅈㄷㅊ" → "자동차" 매칭
        results = index.search("ㅈㄷㅊ");
        assertEquals(1, results.size());
        assertEquals("자동차", results.get(0));

        // 초성 검색: "ㅈㄱ" → "자전거", "전기자전거" 매칭
        // ("자전거"의 초성 "ㅈㅈㄱ"에서 "ㅈㄱ" 2-gram이 추출되므로 둘 다 매칭)
        results = index.search("ㅈㄱ");
        assertEquals(2, results.size());
        assertTrue(results.contains("전기자전거"));
        assertTrue(results.contains("자전거"));
    }

    @Test
    void testKoreanMixedSearch() {
        // 설정: 한글 자모 분해
        TokenizationConfig config = TokenizationConfig.koreanJamo();
        index = new NgramIndex(config);

        index.insert("자전거", 100);
        index.insert("자동차", 90);

        // 완성형 한글로 검색: "자전" → 자모 분해되어 매칭
        // "자전"의 "ㅈㅏ"가 "자동차"의 "ㅈㅏ"와도 매칭되므로 2개 반환
        // 단, "자전거"가 더 많은 n-gram이 매칭되어 1위
        List<String> results = index.search("자전");
        assertEquals(2, results.size());
        assertEquals("자전거", results.getFirst());

        // 완성형 한글로 검색: "자" → 둘 다 매칭
        results = index.search("자");
        // "자"는 "ㅈㅏ"로 분해되어 2-gram으로 검색됨
        assertEquals(2, results.size());
    }

    @Test
    void testKoreanJamoDecomposition() {
        // 설정: 한글 자모 분해
        TokenizationConfig config = TokenizationConfig.koreanJamo();
        index = new NgramIndex(config);

        index.insert("한글", 100);

        // "한글" → 자모 분해 → "ㅎㅏㄴㄱㅡㄹ"
        // 2-grams: ["ㅎㅏ", "ㅏㄴ", "ㄴㄱ", "ㄱㅡ", "ㅡㄹ"]
        // 3-grams: ["ㅎㅏㄴ", "ㅏㄴㄱ", "ㄴㄱㅡ", "ㄱㅡㄹ"]
        // 초성: "ㅎㄱ"
        // 초성 2-grams: ["ㅎㄱ"]

        // 자모로 검색
        List<String> results = index.search("ㅎㅏ");
        assertEquals(1, results.size());

        // 초성으로 검색
        results = index.search("ㅎㄱ");
        assertEquals(1, results.size());
        assertEquals("한글", results.get(0));
    }

    // ========================================
    // Edge Cases
    // ========================================

    @Test
    void testEmptyQuery() {
        TokenizationConfig config = TokenizationConfig.wordUnigram();
        index = new NgramIndex(config);

        index.insert("hello world", 100);

        List<String> results = index.search("");
        assertEquals(0, results.size());

        results = index.search(null);
        assertEquals(0, results.size());
    }

    @Test
    void testDuplicateInsert() {
        TokenizationConfig config = TokenizationConfig.wordUnigram();
        index = new NgramIndex(config);

        index.insert("hello world", 100);
        index.insert("hello world", 200);  // 중복 삽입 → 가중치만 업데이트

        assertEquals(1, index.getSentenceCount());
        assertEquals(200, index.getWeight("hello world"));
    }

    @Test
    void testTopK() {
        TokenizationConfig config = TokenizationConfig.wordUnigram();
        index = new NgramIndex(config, 3);  // Top-3

        index.insert("hello world", 100);
        index.insert("hello beautiful world", 90);
        index.insert("hello java world", 80);
        index.insert("hello python world", 70);

        // 검색: "hello" → 4개 매칭, Top-3만 반환
        List<String> results = index.search("hello");
        assertEquals(3, results.size());

        // 가중치 순서 확인
        assertEquals("hello world", results.get(0));  // weight 100
    }
}
