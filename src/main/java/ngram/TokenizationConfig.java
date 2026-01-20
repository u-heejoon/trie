package ngram;

public class TokenizationConfig {

    public enum TokenizationUnit {
        CHARACTER,   // 문자 단위
        WORD         // 단어 단위
    }

    public enum WhitespaceHandling {
        REMOVE,      // 공백 제거
        KEEP,        // 공백 유지
        SPLIT_ONLY   // 공백으로만 분리 (단어 단위에서만 사용)
    }

    private final TokenizationUnit unit;
    private final WhitespaceHandling whitespace;
    private final int minGram;
    private final int maxGram;
    private final boolean decompose;  // 한글 자모 분해 여부

    private TokenizationConfig(
            TokenizationUnit unit,
            WhitespaceHandling whitespace,
            int minGram,
            int maxGram,
            boolean decompose
    ) {
        if (minGram < 1 || maxGram < minGram) {
            throw new IllegalArgumentException("Invalid gram range: [" + minGram + ", " + maxGram + "]");
        }

        this.unit = unit;
        this.whitespace = whitespace;
        this.minGram = minGram;
        this.maxGram = maxGram;
        this.decompose = decompose;
    }

    // Getters
    public TokenizationUnit getUnit() { return unit; }
    public WhitespaceHandling getWhitespace() { return whitespace; }
    public int getMinGram() { return minGram; }
    public int getMaxGram() { return maxGram; }
    public boolean isDecompose() { return decompose; }

    @Override
    public String toString() {
        return String.format("TokenizationConfig{unit=%s, whitespace=%s, gramRange=[%d,%d], decompose=%s}",
                unit, whitespace, minGram, maxGram, decompose);
    }

    // ========================================
    // Builder Pattern
    // ========================================
    public static class Builder {
        private TokenizationUnit unit = TokenizationUnit.WORD;
        private WhitespaceHandling whitespace = WhitespaceHandling.SPLIT_ONLY;
        private int minGram = 1;
        private int maxGram = 2;
        private boolean decompose = false;

        public Builder unit(TokenizationUnit unit) {
            this.unit = unit;
            return this;
        }

        public Builder whitespace(WhitespaceHandling whitespace) {
            this.whitespace = whitespace;
            return this;
        }

        public Builder gramRange(int min, int max) {
            this.minGram = min;
            this.maxGram = max;
            return this;
        }

        public Builder minGram(int min) {
            this.minGram = min;
            return this;
        }

        public Builder maxGram(int max) {
            this.maxGram = max;
            return this;
        }

        public Builder decompose(boolean decompose) {
            this.decompose = decompose;
            return this;
        }

        public TokenizationConfig build() {
            return new TokenizationConfig(unit, whitespace, minGram, maxGram, decompose);
        }
    }

    // ========================================
    // 편의 메서드 (자주 사용하는 설정)
    // ========================================

    /**
     * 단어 단위 Unigram (단일 단어 매칭)
     */
    public static TokenizationConfig wordUnigram() {
        return new Builder()
                .unit(TokenizationUnit.WORD)
                .gramRange(1, 1)
                .build();
    }

    /**
     * 단어 단위 Bigram (2단어 조합)
     */
    public static TokenizationConfig wordBigram() {
        return new Builder()
                .unit(TokenizationUnit.WORD)
                .gramRange(2, 2)
                .build();
    }

    /**
     * 단어 단위 1-3 gram (유연한 매칭)
     */
    public static TokenizationConfig wordFlexible() {
        return new Builder()
                .unit(TokenizationUnit.WORD)
                .gramRange(1, 3)
                .build();
    }

    /**
     * 문자 단위 Trigram (3글자 조합)
     */
    public static TokenizationConfig characterTrigram() {
        return new Builder()
                .unit(TokenizationUnit.CHARACTER)
                .whitespace(WhitespaceHandling.REMOVE)
                .gramRange(3, 3)
                .build();
    }

    /**
     * 문자 단위 2-3 gram (유연한 문자 매칭)
     */
    public static TokenizationConfig characterFlexible() {
        return new Builder()
                .unit(TokenizationUnit.CHARACTER)
                .whitespace(WhitespaceHandling.REMOVE)
                .gramRange(2, 3)
                .build();
    }

    /**
     * 한글 자모 분해 + Character 3-4 gram (기본)
     * - 2-gram은 너무 흔해서 검색 성능 저하
     * - 3-gram부터 의미있는 매칭
     */
    public static TokenizationConfig koreanJamo() {
        return koreanJamo(3, 4);
    }

    /**
     * 한글 자모 분해 + Character n-gram (커스텀 범위)
     */
    public static TokenizationConfig koreanJamo(int minGram, int maxGram) {
        return new Builder()
                .unit(TokenizationUnit.CHARACTER)
                .whitespace(WhitespaceHandling.REMOVE)
                .gramRange(minGram, maxGram)
                .decompose(true)
                .build();
    }
}
