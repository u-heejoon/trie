# N-gram 구현 명세

## 토큰화 전략 설계

### 1. 토큰화 규칙

```java
// 공백 기준 토큰화 옵션
public enum WhitespaceHandling {
    REMOVE,      // 공백 제거: "hello world" → "helloworld"
    KEEP,        // 공백 유지: "hello world" → "hello world"
    SPLIT_ONLY   // 공백으로만 분리: ["hello", "world"]
}

// 토큰화 단위
public enum TokenizationUnit {
    CHARACTER,   // 문자 단위: "hello" → ['h','e','l','l','o']
    WORD         // 단어 단위: "hello world" → ["hello", "world"]
}
```

### 2. N-gram 생성 예시

```
원본: "hello beautiful world"

=== Character-level (문자 기준) ===

Whitespace: REMOVE, n=3
  → "hellobeautifulworld"
  → Trigrams: ["hel", "ell", "llo", "lob", "obe", ...]

Whitespace: KEEP, n=3
  → "hello beautiful world"
  → Trigrams: ["hel", "ell", "llo", "lo ", "o b", " be", ...]

=== Word-level (단어 기준) ===

n=1 (Unigram)
  → ["hello", "beautiful", "world"]

n=2 (Bigram)
  → ["hello beautiful", "beautiful world"]

n=3 (Trigram)
  → ["hello beautiful world"]

minGram=1, maxGram=2
  → ["hello", "beautiful", "world", "hello beautiful", "beautiful world"]
```

## 데이터 구조 설계

### 핵심 아이디어

```
┌─────────────────────────────────────────────────────┐
│                  NgramIndex                         │
├─────────────────────────────────────────────────────┤
│                                                     │
│  sentenceStore: Map<Long, SentenceData>            │
│  ┌──────────────────────────────────────────┐      │
│  │ 1 → {text: "자전거", weight: 100}         │      │
│  │ 2 → {text: "전기자전거", weight: 80}      │      │
│  │ 3 → {text: "자동차", weight: 90}          │      │
│  └──────────────────────────────────────────┘      │
│                                                     │
│  ngramIndex: Map<String, Set<Long>>                │
│  ┌──────────────────────────────────────────┐      │
│  │ "자전" → {1, 2}                           │      │
│  │ "전거" → {1, 2}                           │      │
│  │ "전기" → {2}                              │      │
│  │ "자동" → {3}                              │      │
│  │ "동차" → {3}                              │      │
│  └──────────────────────────────────────────┘      │
│                                                     │
└─────────────────────────────────────────────────────┘

검색 "전기":
  1. ngramIndex.get("전기") → {2}
  2. sentenceStore.get(2) → "전기자전거"
  3. 반환: ["전기자전거"]
```

### 장점

✅ **메모리 효율**: ID(8 bytes) vs 문자열(수십~수백 bytes)
✅ **빠른 조회**: HashMap O(1)
✅ **중복 제거**: Set 자동 처리
✅ **확장 용이**: 메타데이터 추가 쉬움

---

## 클래스 설계

### 1. TokenizationConfig (설정 클래스)

```java
public class TokenizationConfig {
    private final TokenizationUnit unit;          // CHARACTER or WORD
    private final WhitespaceHandling whitespace;  // REMOVE, KEEP, SPLIT_ONLY
    private final int minGram;                    // 최소 N-gram 크기
    private final int maxGram;                    // 최대 N-gram 크기
    private final boolean decompose;              // 한글 자모 분해 여부

    // Builder pattern
    public static class Builder {
        private TokenizationUnit unit = TokenizationUnit.WORD;
        private WhitespaceHandling whitespace = WhitespaceHandling.SPLIT_ONLY;
        private int minGram = 2;
        private int maxGram = 3;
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

        public Builder decompose(boolean decompose) {
            this.decompose = decompose;
            return this;
        }

        public TokenizationConfig build() {
            return new TokenizationConfig(unit, whitespace, minGram, maxGram, decompose);
        }
    }
}
```

### 2. NgramExtractor (토큰 추출기)

```java
public class NgramExtractor {
    private final TokenizationConfig config;

    public NgramExtractor(TokenizationConfig config) {
        this.config = config;
    }

    /**
     * 문장에서 모든 N-gram 토큰 추출
     *
     * @param text "hello beautiful world"
     * @return Set of n-grams
     */
    public Set<String> extract(String text) {
        if (text == null || text.isEmpty()) {
            return Collections.emptySet();
        }

        switch (config.getUnit()) {
            case CHARACTER:
                return extractCharacterNgrams(text);
            case WORD:
                return extractWordNgrams(text);
            default:
                throw new IllegalStateException("Unknown unit: " + config.getUnit());
        }
    }

    // 문자 단위 N-gram
    private Set<String> extractCharacterNgrams(String text) {
        String processed = preprocessText(text);
        Set<String> ngrams = new HashSet<>();

        for (int n = config.getMinGram(); n <= config.getMaxGram(); n++) {
            for (int i = 0; i <= processed.length() - n; i++) {
                String ngram = processed.substring(i, i + n);
                ngrams.add(ngram);
            }
        }

        return ngrams;
    }

    // 단어 단위 N-gram
    private Set<String> extractWordNgrams(String text) {
        // 단어 분리
        List<String> words = tokenizeWords(text);
        Set<String> ngrams = new HashSet<>();

        for (int n = config.getMinGram(); n <= config.getMaxGram(); n++) {
            for (int i = 0; i <= words.size() - n; i++) {
                String ngram = String.join(" ", words.subList(i, i + n));
                ngrams.add(ngram);
            }
        }

        return ngrams;
    }

    // 텍스트 전처리
    private String preprocessText(String text) {
        switch (config.getWhitespace()) {
            case REMOVE:
                return text.replaceAll("\\s+", "");
            case KEEP:
                return text;
            case SPLIT_ONLY:
                return text;  // 단어 단위에서만 사용
            default:
                return text;
        }
    }

    // 단어 분리
    private List<String> tokenizeWords(String text) {
        String[] tokens = text.trim().split("\\s+");
        return Arrays.asList(tokens);
    }
}
```

### 3. SentenceData (문장 메타데이터)

```java
public class SentenceData {
    private final long id;
    private final String text;
    private final AtomicInteger weight;
    private final AtomicLong lastAccess;
    private final AtomicInteger queryCount;

    public SentenceData(long id, String text, int weight) {
        this.id = id;
        this.text = text;
        this.weight = new AtomicInteger(weight);
        this.lastAccess = new AtomicLong(System.currentTimeMillis());
        this.queryCount = new AtomicInteger(0);
    }

    public void updateWeight(int newWeight) {
        this.weight.set(newWeight);
    }

    public void incrementQueryCount() {
        this.queryCount.incrementAndGet();
        this.lastAccess.set(System.currentTimeMillis());
    }

    // Getters
    public long getId() { return id; }
    public String getText() { return text; }
    public int getWeight() { return weight.get(); }
    public long getLastAccess() { return lastAccess.get(); }
    public int getQueryCount() { return queryCount.get(); }
}
```

### 4. NgramIndex (메인 클래스)

```java
public class NgramIndex {
    // ID 생성기
    private final AtomicLong idGenerator = new AtomicLong(0);

    // 문장 저장소: ID → 문장 데이터
    private final ConcurrentHashMap<Long, SentenceData> sentenceStore;

    // 역인덱스: N-gram → 문장 ID 집합
    private final ConcurrentHashMap<String, ConcurrentHashMap.KeySetView<Long, Boolean>> ngramIndex;

    // 빠른 조회용: 문장 텍스트 → ID
    private final ConcurrentHashMap<String, Long> textToId;

    // N-gram 추출기
    private final NgramExtractor extractor;

    // 설정
    private final int topK;

    public NgramIndex(TokenizationConfig config, int topK) {
        this.sentenceStore = new ConcurrentHashMap<>();
        this.ngramIndex = new ConcurrentHashMap<>();
        this.textToId = new ConcurrentHashMap<>();
        this.extractor = new NgramExtractor(config);
        this.topK = topK;
    }

    /**
     * 문장 인덱싱
     */
    public void insert(String sentence, int weight) {
        if (sentence == null || sentence.isEmpty()) {
            return;
        }

        // 이미 존재하는지 확인
        Long existingId = textToId.get(sentence);
        if (existingId != null) {
            // 가중치만 업데이트
            SentenceData data = sentenceStore.get(existingId);
            if (data != null) {
                data.updateWeight(weight);
            }
            return;
        }

        // 새 ID 생성
        long id = idGenerator.incrementAndGet();

        // 문장 저장
        SentenceData data = new SentenceData(id, sentence, weight);
        sentenceStore.put(id, data);
        textToId.put(sentence, id);

        // N-gram 추출 및 인덱싱
        Set<String> ngrams = extractor.extract(sentence);
        for (String ngram : ngrams) {
            ngramIndex.computeIfAbsent(ngram, k -> ConcurrentHashMap.newKeySet())
                .add(id);
        }
    }

    /**
     * 검색
     */
    public List<String> search(String query) {
        return search(query, topK);
    }

    public List<String> search(String query, int k) {
        if (query == null || query.isEmpty()) {
            return Collections.emptyList();
        }

        // 쿼리에서 N-gram 추출
        Set<String> queryNgrams = extractor.extract(query);

        if (queryNgrams.isEmpty()) {
            return Collections.emptyList();
        }

        // 각 N-gram에 매칭되는 문장 ID 수집
        Map<Long, Integer> matchCounts = new HashMap<>();

        for (String ngram : queryNgrams) {
            Set<Long> ids = ngramIndex.get(ngram);
            if (ids != null) {
                for (Long id : ids) {
                    matchCounts.put(id, matchCounts.getOrDefault(id, 0) + 1);
                }
            }
        }

        // 스코어 계산 및 정렬
        return matchCounts.entrySet().stream()
            .map(entry -> {
                Long id = entry.getKey();
                Integer matchCount = entry.getValue();
                SentenceData data = sentenceStore.get(id);

                if (data == null) return null;

                // 스코어 = 매칭 N-gram 수 + 가중치 + 최근성
                double score = calculateScore(data, matchCount, queryNgrams.size());

                return new ScoredResult(data.getText(), score, data);
            })
            .filter(Objects::nonNull)
            .sorted(Comparator.comparingDouble(ScoredResult::getScore).reversed())
            .limit(k)
            .peek(result -> result.getData().incrementQueryCount())
            .map(ScoredResult::getText)
            .collect(Collectors.toList());
    }

    /**
     * 스코어 계산
     */
    private double calculateScore(SentenceData data, int matchCount, int queryNgramCount) {
        // 매칭 비율
        double matchRatio = (double) matchCount / queryNgramCount;

        // 가중치 (로그 스케일)
        double weightScore = Math.log(data.getWeight() + 1);

        // 최근성 (시간 감쇠)
        long elapsed = System.currentTimeMillis() - data.getLastAccess();
        double recencyScore = Math.exp(-elapsed / (24.0 * 3600 * 1000));  // 24시간 반감기

        // 쿼리 빈도
        double popularityScore = Math.log(data.getQueryCount() + 1);

        // 최종 스코어 (가중 합)
        return matchRatio * 10.0
             + weightScore * 3.0
             + recencyScore * 2.0
             + popularityScore * 1.0;
    }

    /**
     * 가중치 업데이트
     */
    public void updateWeight(String sentence, int newWeight) {
        Long id = textToId.get(sentence);
        if (id != null) {
            SentenceData data = sentenceStore.get(id);
            if (data != null) {
                data.updateWeight(newWeight);
            }
        }
    }

    /**
     * 문장 삭제
     */
    public void remove(String sentence) {
        Long id = textToId.remove(sentence);
        if (id == null) return;

        SentenceData data = sentenceStore.remove(id);
        if (data == null) return;

        // 역인덱스에서 제거
        Set<String> ngrams = extractor.extract(sentence);
        for (String ngram : ngrams) {
            Set<Long> ids = ngramIndex.get(ngram);
            if (ids != null) {
                ids.remove(id);
                // 빈 집합이면 제거
                if (ids.isEmpty()) {
                    ngramIndex.remove(ngram);
                }
            }
        }
    }

    /**
     * 통계 정보
     */
    public int getSentenceCount() {
        return sentenceStore.size();
    }

    public int getNgramCount() {
        return ngramIndex.size();
    }

    // 내부 클래스
    private static class ScoredResult {
        private final String text;
        private final double score;
        private final SentenceData data;

        public ScoredResult(String text, double score, SentenceData data) {
            this.text = text;
            this.score = score;
            this.data = data;
        }

        public String getText() { return text; }
        public double getScore() { return score; }
        public SentenceData getData() { return data; }
    }
}
```

---

## 사용 예시

### 예시 1: 단어 단위 Bigram

```java
// 설정
TokenizationConfig config = new TokenizationConfig.Builder()
    .unit(TokenizationUnit.WORD)
    .whitespace(WhitespaceHandling.SPLIT_ONLY)
    .gramRange(2, 2)  // Bigram only
    .build();

NgramIndex index = new NgramIndex(config, 10);

// 인덱싱
index.insert("hello beautiful world", 100);
index.insert("beautiful morning", 80);
index.insert("good morning world", 90);

// 검색
List<String> results = index.search("beautiful");
// → ["hello beautiful world", "beautiful morning"]

results = index.search("morning world");
// → ["good morning world"]  (bigram "morning world" 매칭)
```

### 예시 2: 문자 단위 Trigram (공백 제거)

```java
TokenizationConfig config = new TokenizationConfig.Builder()
    .unit(TokenizationUnit.CHARACTER)
    .whitespace(WhitespaceHandling.REMOVE)
    .gramRange(3, 3)
    .build();

NgramIndex index = new NgramIndex(config, 10);

index.insert("자전거", 100);
index.insert("전기자전거", 80);

// "자전거" → "자전거" (공백 없음)
// Trigrams: ["자전거"]

// "전기자전거" → "전기자전거"
// Trigrams: ["전기자", "기자전", "자전거"]

List<String> results = index.search("자전");
// "자전" → Trigrams: ["자전"]
// 매칭: "전기자전거" (trigram "자전거" 중 "자전" 부분 매칭? No!)
// 실제로는 trigram이라 "자전" 단독으로는 매칭 안 됨

// 더 나은 설정: minGram=2, maxGram=3
```

### 예시 3: 유연한 범위 (1-3 gram)

```java
TokenizationConfig config = new TokenizationConfig.Builder()
    .unit(TokenizationUnit.WORD)
    .gramRange(1, 3)  // Unigram, Bigram, Trigram
    .build();

NgramIndex index = new NgramIndex(config, 10);

index.insert("hello beautiful world", 100);

// N-grams 생성:
// 1-gram: ["hello", "beautiful", "world"]
// 2-gram: ["hello beautiful", "beautiful world"]
// 3-gram: ["hello beautiful world"]

List<String> results = index.search("beautiful");
// → ["hello beautiful world"] (unigram "beautiful" 매칭)

results = index.search("hello world");
// → ["hello beautiful world"]
// (unigram "hello", "world" 매칭, 2개 매칭 → 높은 점수)
```

### 예시 4: 한글 자모 분해

```java
TokenizationConfig config = new TokenizationConfig.Builder()
    .unit(TokenizationUnit.CHARACTER)
    .whitespace(WhitespaceHandling.REMOVE)
    .gramRange(2, 3)
    .decompose(true)  // 자모 분해
    .build();

NgramIndex index = new NgramIndex(config, 10);

index.insert("자전거", 100);

// "자전거" → "ㅈㅏㅈㅓㄴㄱㅓ"
// 2-grams: ["ㅈㅏ", "ㅏㅈ", "ㅈㅓ", "ㅓㄴ", "ㄴㄱ", "ㄱㅓ"]
// 3-grams: ["ㅈㅏㅈ", "ㅏㅈㅓ", "ㅈㅓㄴ", "ㅓㄴㄱ", "ㄴㄱㅓ"]

List<String> results = index.search("잦");
// "잦" → "ㅈㅏㄷ"
// 2-grams: ["ㅈㅏ", "ㅏㄷ"]
// 매칭: "ㅈㅏ" (공통)
// → ["자전거"] (부분 매칭)
```

---

## 성능 분석

### 메모리 사용량

```
데이터: 1,000,000 문장, 평균 50자, 평균 10단어

=== Word-level Bigram ===
  - 문장당 평균 9 bigrams
  - 총 9M bigrams (unique ~1M)
  - sentenceStore: 1M * 100 bytes = 100MB
  - ngramIndex: 1M * (평균 50 bytes + 9 * 8 bytes) = 122MB
  - 총: ~220MB

=== Character-level Trigram (공백 제거) ===
  - 문장당 평균 48 trigrams
  - 총 48M trigrams (unique ~10K 한글 + 조합)
  - sentenceStore: 100MB
  - ngramIndex: 10K * (평균 10 bytes + 평균 1000 IDs * 8 bytes) = 80MB
  - 총: ~180MB

결론: ID 기반 구조로 메모리 효율 향상!
```

### 검색 성능

```
쿼리: "beautiful world"
Config: Word-level, 1-3 gram

1. N-gram 추출: O(query length) = O(2) = 상수
   → Unigrams: ["beautiful", "world"]
   → Bigram: ["beautiful world"]

2. 역인덱스 조회: O(3) HashMap lookups = O(1)

3. 스코어 계산: O(매칭된 문장 수) = O(10-100) 보통

4. 정렬: O(k log k) = O(10 log 10) = 상수

총: O(1) ~ O(100) → 매우 빠름!
```

---

## 구현 체크리스트

### Phase 1: 기본 구조 (1-2일)
- [ ] TokenizationConfig 클래스
- [ ] WhitespaceHandling, TokenizationUnit enum
- [ ] NgramExtractor 클래스 (문자/단어 단위)
- [ ] SentenceData 클래스
- [ ] NgramIndex 클래스 (insert, search)

### Phase 2: 고급 기능 (1-2일)
- [ ] 한글 자모 분해 (decompose 옵션)
- [ ] 스코어링 개선 (TF-IDF 등)
- [ ] 캐싱 (LRU)
- [ ] 통계 API

### Phase 3: 테스트 (1일)
- [ ] 단위 테스트
- [ ] 성능 테스트
- [ ] 메모리 프로파일링

---

## 다음 단계

1. **즉시 구현**: 기본 NgramIndex (Word-level, 1-3 gram)
2. **통합**: OptimizedTrie와 결합
3. **최적화**: 캐싱, Bloom Filter 등
