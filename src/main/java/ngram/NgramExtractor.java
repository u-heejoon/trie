package ngram;

import java.util.*;

public class NgramExtractor {

    private final TokenizationConfig config;

    public NgramExtractor(TokenizationConfig config) {
        this.config = config;
    }

    /**
     * 문장에서 모든 N-gram 토큰 추출 (자모 분해만, 초성 제외)
     *
     * @param text 원본 텍스트
     * @return N-gram 집합
     */
    public Set<String> extract(String text) {
        if (text == null || text.isEmpty()) {
            return Collections.emptySet();
        }

        return switch (config.getUnit()) {
            case CHARACTER -> extractCharacterNgrams(text);
            case WORD -> extractWordNgrams(text);
            default -> throw new IllegalStateException("Unknown tokenization unit: " + config.getUnit());
        };
    }

    /**
     * 초성 N-gram만 추출 (초성 전용 인덱스용)
     */
    public Set<String> extractChosung(String text) {
        if (text == null || text.isEmpty() || !config.isDecompose()) {
            return Collections.emptySet();
        }

        String processed = preprocessText(text);
        String chosungOnly = KoreanUtils.extractChosung(processed);

        Set<String> ngrams = new HashSet<>();
        addNgrams(ngrams, chosungOnly);
        return ngrams;
    }

    /**
     * 검색어가 초성으로만 구성되어 있는지 확인
     */
    public boolean isChosungQuery(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        return KoreanUtils.isChosungOnly(preprocessText(text));
    }

    // ========================================
    // 문자 단위 N-gram
    // ========================================
    private Set<String> extractCharacterNgrams(String text) {
        String processed = preprocessText(text);

        Set<String> ngrams = new HashSet<>();

        if (config.isDecompose()) {
            // 완전 자모 분해 n-gram만 생성 (초성은 별도 인덱스)
            String decomposed = KoreanUtils.decomposeToJamo(processed);
            addNgrams(ngrams, decomposed);
        } else {
            addNgrams(ngrams, processed);
        }

        return ngrams;
    }

    /**
     * 문자열에서 n-gram을 추출하여 집합에 추가
     */
    private void addNgrams(Set<String> ngrams, String text) {
        for (int n = config.getMinGram(); n <= config.getMaxGram(); n++) {
            if (text.length() < n) continue;

            for (int i = 0; i <= text.length() - n; i++) {
                String ngram = text.substring(i, i + n);
                ngrams.add(ngram);
            }
        }
    }

    // ========================================
    // 단어 단위 N-gram
    // ========================================
    private Set<String> extractWordNgrams(String text) {
        List<String> words = tokenizeWords(text);

        if (words.isEmpty()) {
            return Collections.emptySet();
        }

        Set<String> ngrams = new HashSet<>();

        for (int n = config.getMinGram(); n <= config.getMaxGram(); n++) {
            if (words.size() < n) continue;

            for (int i = 0; i <= words.size() - n; i++) {
                String ngram = String.join(" ", words.subList(i, i + n));
                ngrams.add(ngram);
            }
        }

        return ngrams;
    }

    // ========================================
    // 텍스트 전처리
    // ========================================
    private String preprocessText(String text) {
        switch (config.getWhitespace()) {
            case REMOVE:
                return text.replaceAll("\\s+", "");
            case KEEP:
                return text;
            case SPLIT_ONLY:
                // 단어 단위에서만 의미 있음
                return text;
            default:
                return text;
        }
    }

    // ========================================
    // 단어 분리
    // ========================================
    private List<String> tokenizeWords(String text) {
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return Collections.emptyList();
        }

        String[] tokens = trimmed.split("\\s+");
        return Arrays.asList(tokens);
    }

    // ========================================
    // 한글 유틸리티 (간단 버전)
    // ========================================
    static class KoreanUtils {
        private static final char[] CHOSUNG = {
            'ㄱ', 'ㄲ', 'ㄴ', 'ㄷ', 'ㄸ', 'ㄹ', 'ㅁ', 'ㅂ', 'ㅃ',
            'ㅅ', 'ㅆ', 'ㅇ', 'ㅈ', 'ㅉ', 'ㅊ', 'ㅋ', 'ㅌ', 'ㅍ', 'ㅎ'
        };

        private static final char[] JUNGSUNG = {
            'ㅏ', 'ㅐ', 'ㅑ', 'ㅒ', 'ㅓ', 'ㅔ', 'ㅕ', 'ㅖ', 'ㅗ', 'ㅘ',
            'ㅙ', 'ㅚ', 'ㅛ', 'ㅜ', 'ㅝ', 'ㅞ', 'ㅟ', 'ㅠ', 'ㅡ', 'ㅢ', 'ㅣ'
        };

        private static final char[] JONGSUNG = {
            ' ', 'ㄱ', 'ㄲ', 'ㄳ', 'ㄴ', 'ㄵ', 'ㄶ', 'ㄷ', 'ㄹ', 'ㄺ',
            'ㄻ', 'ㄼ', 'ㄽ', 'ㄾ', 'ㄿ', 'ㅀ', 'ㅁ', 'ㅂ', 'ㅄ', 'ㅅ',
            'ㅆ', 'ㅇ', 'ㅈ', 'ㅊ', 'ㅋ', 'ㅌ', 'ㅍ', 'ㅎ'
        };

        // 초성 문자 범위 (ㄱ=0x3131 ~ ㅎ=0x314E)
        private static final int CHOSUNG_START = 0x3131;
        private static final int CHOSUNG_END = 0x314E;

        // 중성 문자 범위 (ㅏ=0x314F ~ ㅣ=0x3163)
        private static final int JUNGSUNG_START = 0x314F;
        private static final int JUNGSUNG_END = 0x3163;

        private static final int HANGUL_BASE = 0xAC00;
        private static final int JUNGSUNG_COUNT = 21;
        private static final int JONGSUNG_COUNT = 28;

        /**
         * 완성형 한글 여부 확인 (가-힣)
         */
        public static boolean isHangul(char c) {
            return c >= 0xAC00 && c <= 0xD7A3;
        }

        /**
         * 초성 문자 여부 확인 (ㄱ-ㅎ)
         */
        public static boolean isChosung(char c) {
            return c >= CHOSUNG_START && c <= CHOSUNG_END;
        }

        /**
         * 중성 문자 여부 확인 (ㅏ-ㅣ)
         */
        public static boolean isJungsung(char c) {
            return c >= JUNGSUNG_START && c <= JUNGSUNG_END;
        }

        /**
         * 자모 문자 여부 확인 (초성 또는 중성)
         */
        public static boolean isJamo(char c) {
            return isChosung(c) || isJungsung(c);
        }

        /**
         * 문자열이 초성으로만 구성되었는지 확인
         */
        public static boolean isChosungOnly(String text) {
            if (text == null || text.isEmpty()) {
                return false;
            }
            for (char c : text.toCharArray()) {
                if (!isChosung(c) && !Character.isWhitespace(c)) {
                    return false;
                }
            }
            return true;
        }

        /**
         * 한글을 자모로 완전 분해
         *
         * @param text "자전거"
         * @return "ㅈㅏㅈㅓㄴㄱㅓ"
         */
        public static String decomposeToJamo(String text) {
            StringBuilder sb = new StringBuilder();

            for (char c : text.toCharArray()) {
                if (isHangul(c)) {
                    int unicode = c - HANGUL_BASE;

                    int chosungIndex = unicode / (JUNGSUNG_COUNT * JONGSUNG_COUNT);
                    int jungsungIndex = (unicode % (JUNGSUNG_COUNT * JONGSUNG_COUNT)) / JONGSUNG_COUNT;
                    int jongsungIndex = unicode % JONGSUNG_COUNT;

                    sb.append(CHOSUNG[chosungIndex]);
                    sb.append(JUNGSUNG[jungsungIndex]);

                    if (jongsungIndex != 0) {
                        sb.append(JONGSUNG[jongsungIndex]);
                    }
                } else {
                    sb.append(c);
                }
            }

            return sb.toString();
        }

        /**
         * 한글에서 초성만 추출
         *
         * @param text "자전거"
         * @return "ㅈㅈㄱ"
         */
        public static String extractChosung(String text) {
            StringBuilder sb = new StringBuilder();

            for (char c : text.toCharArray()) {
                if (isHangul(c)) {
                    int unicode = c - HANGUL_BASE;
                    int chosungIndex = unicode / (JUNGSUNG_COUNT * JONGSUNG_COUNT);
                    sb.append(CHOSUNG[chosungIndex]);
                } else if (isChosung(c)) {
                    // 이미 초성 문자면 그대로 추가
                    sb.append(c);
                } else if (!Character.isWhitespace(c)) {
                    // 한글이 아닌 문자는 그대로 유지 (영문, 숫자 등)
                    sb.append(c);
                }
            }

            return sb.toString();
        }
    }
}
