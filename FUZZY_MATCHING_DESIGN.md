# Fuzzy Matching (오타 허용 검색) 설계

## 문제 정의

### 현재 시스템의 한계

```
저장된 데이터: "자전거", "자동차", "전기자전거"

현재 (Exact Matching):
  "자전거" → ✅ 찾음
  "잦"     → ❌ 못 찾음 (오타)
  "잘"     → ❌ 못 찾음 (오타)
  "자넌거"  → ❌ 못 찾음 (오타)
  "ㅈㅈㄱ"  → ❌ 못 찾음 (초성 검색)

필요한 기능 (Fuzzy Matching):
  "잦"     → ✅ "자전거" (편집 거리 1)
  "잘"     → ✅ "자전거" (편집 거리 1)
  "자넌거"  → ✅ "자전거" (편집 거리 2)
  "ㅊㅈㄱ"  → ✅ "자전거" (초성 매칭)
  "jajeonkeo" → ✅ "자전거" (로마자 변환)
```

---

## 한글의 특수성

### 1. 한글 구조

```
한글 = 초성 + 중성 + (종성)

"자" = ㅊ(초성) + ㅏ(중성)
"전" = ㅈ(초성) + ㅓ(중성) + ㄴ(종성)
"거" = ㄱ(초성) + ㅓ(중성)

Unicode:
  '가' = 0xAC00
  '자' = 0xC790 = 0xAC00 + (14*21*28) + (0*28) + 0

계산식:
  초성 index = (code - 0xAC00) / (21 * 28)
  중성 index = ((code - 0xAC00) % (21 * 28)) / 28
  종성 index = (code - 0xAC00) % 28
```

### 2. 한글 오타 유형

#### A. 자모 단위 오타
```
"자전거" → "잦" (ㅈ→ㅈ, ㅏ→ㅏ, ㅈ→ㄷ 오타)
"자전거" → "잘" (ㅈ→ㅈ, ㅏ→ㅏ, ㅈ→ㄹ 오타)
"자전거" → "자넌거" (ㅓ→ㅓ, ㄴ→ㄴ, 하지만 "전"→"넌" 오타)
```

#### B. 초성 검색
```
"ㅈㅈㄱ" → "자전거"
"ㅍㄹㄱㄹ" → "프로그래밍"
```

#### C. 키보드 인접 오타
```
QWERTY 키보드:
  "ㅓ" 옆 "ㅕ" → "저" vs "져"
  "ㄴ" 옆 "ㅁ" → "전" vs "점"
```

---

## 해결 방법 (6가지 전략)

### 전략 1: Edit Distance (Levenshtein Distance) ⭐⭐⭐⭐⭐

**핵심 아이디어**: 문자열 간 최소 편집 횟수 계산

```
편집 연산:
1. Insertion (삽입): "자거" → "자전거" (비용 1)
2. Deletion (삭제): "자전거" → "자거" (비용 1)
3. Substitution (치환): "잦거" → "자전거" (비용 1)

Edit Distance("자전거", "잦거") = 1
Edit Distance("자전거", "자넌거") = 2
```

#### 구현 (동적 계획법)

```java
public class LevenshteinDistance {

    /**
     * 편집 거리 계산
     *
     * @param s1 문자열 1
     * @param s2 문자열 2
     * @return 최소 편집 횟수
     */
    public static int calculate(String s1, String s2) {
        int m = s1.length();
        int n = s2.length();

        // DP table
        int[][] dp = new int[m + 1][n + 1];

        // 초기화
        for (int i = 0; i <= m; i++) dp[i][0] = i;
        for (int j = 0; j <= n; j++) dp[0][j] = j;

        // DP
        for (int i = 1; i <= m; i++) {
            for (int j = 1; j <= n; j++) {
                if (s1.charAt(i - 1) == s2.charAt(j - 1)) {
                    dp[i][j] = dp[i - 1][j - 1];  // 같으면 비용 0
                } else {
                    dp[i][j] = 1 + Math.min(
                        dp[i - 1][j],      // Deletion
                        Math.min(
                            dp[i][j - 1],  // Insertion
                            dp[i - 1][j - 1]  // Substitution
                        )
                    );
                }
            }
        }

        return dp[m][n];
    }

    /**
     * 한글 자모 단위 편집 거리 (더 정확함)
     */
    public static int calculateJamo(String s1, String s2) {
        String jamo1 = KoreanUtils.decomposeToJamo(s1);
        String jamo2 = KoreanUtils.decomposeToJamo(s2);
        return calculate(jamo1, jamo2);
    }
}
```

#### Trie와 결합

```java
public class FuzzyTrie extends OptimizedTrie {

    /**
     * Fuzzy 검색 (편집 거리 허용)
     *
     * @param query 검색어
     * @param maxDistance 허용 편집 거리 (보통 1-2)
     * @param k Top-K 개수
     */
    public List<String> fuzzySearch(String query, int maxDistance, int k) {
        PriorityQueue<ScoredResult> heap = new PriorityQueue<>(
            Comparator.comparingInt((ScoredResult r) -> r.distance)
                .thenComparing(r -> -r.weight)  // 가중치 높은 순
        );

        // DFS로 모든 문장 탐색
        fuzzyDFS(this, query, maxDistance, heap, k);

        // 결과 추출
        List<String> results = new ArrayList<>();
        while (!heap.isEmpty()) {
            results.add(0, heap.poll().sentence);
        }

        return results;
    }

    private void fuzzyDFS(
        OptimizedTrie node,
        String query,
        int maxDistance,
        PriorityQueue<ScoredResult> heap,
        int k
    ) {
        if (node.isFinish()) {
            int distance = LevenshteinDistance.calculate(query, node.getSentence());

            if (distance <= maxDistance) {
                heap.offer(new ScoredResult(
                    node.getSentence(),
                    node.getWeight(node.getSentence()),
                    distance
                ));

                // Heap 크기 유지
                if (heap.size() > k) {
                    heap.poll();
                }
            }
        }

        // 모든 자식 탐색
        for (OptimizedTrie child : node.getChildren().values()) {
            fuzzyDFS(child, query, maxDistance, heap, k);
        }
    }

    private static class ScoredResult {
        final String sentence;
        final int weight;
        final int distance;

        ScoredResult(String sentence, int weight, int distance) {
            this.sentence = sentence;
            this.weight = weight;
            this.distance = distance;
        }
    }
}
```

**문제점**: 모든 노드를 탐색해야 함 (O(N) → 느림)

---

### 전략 2: BK-Tree (Burkhard-Keller Tree) ⭐⭐⭐⭐

**핵심 아이디어**: 편집 거리를 기반으로 트리 구성 → 검색 시 불필요한 노드 가지치기

```
BK-Tree 구조:

              "자전거"
             /   |   \
           1/   2|    \3
          /      |     \
       "자동차" "전기자전거" "오토바이"
       /  \
     1/    \2
    /       \
"자전기"   "자동문"

검색 "잦거" (편집 거리 1 허용):
  1. Root "자전거"와 거리 계산: d = 1 ✅
  2. 거리 1 이내 자식만 탐색 (d-1 ~ d+1)
  3. "자동차" 탐색 (거리 1 자식) → d = 2 ❌
  4. 결과: ["자전거"]
```

#### 구현

```java
public class BKTree {

    private static class Node {
        final String word;
        final int weight;
        final Map<Integer, Node> children;  // distance → child

        Node(String word, int weight) {
            this.word = word;
            this.weight = weight;
            this.children = new HashMap<>();
        }
    }

    private Node root;

    // ========================================
    // Insert
    // ========================================
    public void insert(String word, int weight) {
        if (root == null) {
            root = new Node(word, weight);
            return;
        }

        Node current = root;

        while (true) {
            int distance = LevenshteinDistance.calculate(current.word, word);

            if (distance == 0) {
                // 이미 존재 → 가중치 업데이트
                return;
            }

            Node child = current.children.get(distance);

            if (child == null) {
                // 새 노드 추가
                current.children.put(distance, new Node(word, weight));
                return;
            }

            current = child;
        }
    }

    // ========================================
    // Fuzzy Search
    // ========================================
    public List<String> search(String query, int maxDistance, int k) {
        if (root == null) return Collections.emptyList();

        PriorityQueue<ScoredResult> heap = new PriorityQueue<>(
            Comparator.comparingInt((ScoredResult r) -> r.distance)
                .thenComparing(r -> -r.weight)
        );

        searchRecursive(root, query, maxDistance, heap, k);

        // 결과 추출
        List<String> results = new ArrayList<>();
        while (!heap.isEmpty()) {
            results.add(0, heap.poll().word);
        }

        return results;
    }

    private void searchRecursive(
        Node node,
        String query,
        int maxDistance,
        PriorityQueue<ScoredResult> heap,
        int k
    ) {
        int distance = LevenshteinDistance.calculate(node.word, query);

        if (distance <= maxDistance) {
            heap.offer(new ScoredResult(node.word, node.weight, distance));
            if (heap.size() > k) {
                heap.poll();
            }
        }

        // 가지치기: distance-maxDistance ~ distance+maxDistance 범위만 탐색
        int minRange = Math.max(1, distance - maxDistance);
        int maxRange = distance + maxDistance;

        for (int d = minRange; d <= maxRange; d++) {
            Node child = node.children.get(d);
            if (child != null) {
                searchRecursive(child, query, maxDistance, heap, k);
            }
        }
    }

    private static class ScoredResult {
        final String word;
        final int weight;
        final int distance;

        ScoredResult(String word, int weight, int distance) {
            this.word = word;
            this.weight = weight;
            this.distance = distance;
        }
    }
}
```

**장점:**
- ✅ 가지치기로 검색 속도 향상 (평균 O(log N))
- ✅ 편집 거리 기반 최적화

**단점:**
- ❌ 트리 구조가 불균형할 수 있음
- ❌ 삽입 순서에 영향받음

---

### 전략 3: 한글 초성 검색 ⭐⭐⭐⭐⭐

**핵심 아이디어**: 한글을 자모로 분해하여 초성만 추출 → 별도 인덱스 구성

```
"자전거" → 초성: "ㅈㅈㄱ"
"프로그래밍" → 초성: "ㅍㄹㄱㄹㅁ"

Index:
  "ㅈㅈㄱ" → ["자전거"]
  "ㅍㄹㄱㄹㅁ" → ["프로그래밍"]
  "ㄱㅁㅍㅌ" → ["컴퓨터"]
```

#### 한글 유틸리티

```java
public class KoreanUtils {

    // 한글 초성 리스트
    private static final char[] CHOSUNG = {
        'ㄱ', 'ㄲ', 'ㄴ', 'ㄷ', 'ㄸ', 'ㄹ', 'ㅁ', 'ㅂ', 'ㅃ',
        'ㅅ', 'ㅆ', 'ㅇ', 'ㅈ', 'ㅉ', 'ㅊ', 'ㅋ', 'ㅌ', 'ㅍ', 'ㅎ'
    };

    // 한글 중성 리스트
    private static final char[] JUNGSUNG = {
        'ㅏ', 'ㅐ', 'ㅑ', 'ㅒ', 'ㅓ', 'ㅔ', 'ㅕ', 'ㅖ', 'ㅗ', 'ㅘ',
        'ㅙ', 'ㅚ', 'ㅛ', 'ㅜ', 'ㅝ', 'ㅞ', 'ㅟ', 'ㅠ', 'ㅡ', 'ㅢ', 'ㅣ'
    };

    // 한글 종성 리스트
    private static final char[] JONGSUNG = {
        ' ', 'ㄱ', 'ㄲ', 'ㄳ', 'ㄴ', 'ㄵ', 'ㄶ', 'ㄷ', 'ㄹ', 'ㄺ',
        'ㄻ', 'ㄼ', 'ㄽ', 'ㄾ', 'ㄿ', 'ㅀ', 'ㅁ', 'ㅂ', 'ㅄ', 'ㅅ',
        'ㅆ', 'ㅇ', 'ㅈ', 'ㅊ', 'ㅋ', 'ㅌ', 'ㅍ', 'ㅎ'
    };

    private static final int HANGUL_BASE = 0xAC00;
    private static final int CHOSUNG_COUNT = 19;
    private static final int JUNGSUNG_COUNT = 21;
    private static final int JONGSUNG_COUNT = 28;

    /**
     * 한글 여부 확인
     */
    public static boolean isHangul(char c) {
        return c >= 0xAC00 && c <= 0xD7A3;
    }

    /**
     * 초성만 추출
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
                // 이미 초성인 경우
                sb.append(c);
            } else {
                // 한글 아닌 경우 그대로
                sb.append(c);
            }
        }

        return sb.toString();
    }

    /**
     * 초성 문자 여부
     */
    public static boolean isChosung(char c) {
        for (char cho : CHOSUNG) {
            if (c == cho) return true;
        }
        return false;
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
     * 자모 매칭 (초성 검색)
     *
     * @param text "자전거"
     * @param query "ㅈㅈㄱ"
     * @return true
     */
    public static boolean matchesChosung(String text, String query) {
        String chosung = extractChosung(text);
        return chosung.contains(query);
    }
}
```

#### 초성 인덱스 통합

```java
public class ChosungIndex {

    private final OptimizedTrie chosungTrie;  // 초성 Trie
    private final Map<String, Set<String>> chosungToSentences;  // 초성 → 문장

    public ChosungIndex() {
        this.chosungTrie = new OptimizedTrie();
        this.chosungToSentences = new ConcurrentHashMap<>();
    }

    /**
     * 인덱싱 (초성 추출 후 저장)
     */
    public void index(String sentence, int weight) {
        String chosung = KoreanUtils.extractChosung(sentence);

        // 초성 Trie에 저장
        chosungTrie.insert(chosung, weight);

        // 역인덱스 구축
        chosungToSentences.computeIfAbsent(chosung, k -> ConcurrentHashMap.newKeySet())
            .add(sentence);
    }

    /**
     * 초성 검색
     *
     * @param query "ㅈㅈㄱ"
     * @return ["자전거"]
     */
    public List<String> search(String query, int k) {
        // 1. 쿼리가 초성인지 확인
        if (!isChosungQuery(query)) {
            return Collections.emptyList();
        }

        // 2. 초성 Trie에서 검색
        List<String> chosungResults = chosungTrie.suggest(query);

        // 3. 초성 → 원문 변환
        Set<String> sentences = new HashSet<>();
        for (String chosung : chosungResults) {
            Set<String> sents = chosungToSentences.get(chosung);
            if (sents != null) {
                sentences.addAll(sents);
            }
        }

        // 4. 가중치 기반 정렬
        return sentences.stream()
            .sorted(Comparator.comparingInt(s -> -getWeight(s)))
            .limit(k)
            .collect(Collectors.toList());
    }

    private boolean isChosungQuery(String query) {
        return query.chars().allMatch(c -> KoreanUtils.isChosung((char) c));
    }

    private int getWeight(String sentence) {
        // Global weight 조회
        return OptimizedTrie.GLOBAL_WEIGHT.getOrDefault(sentence, new AtomicInteger(0)).get();
    }
}
```

---

### 전략 4: N-gram 기반 Fuzzy Matching ⭐⭐⭐

**핵심 아이디어**: 쿼리와 문장의 N-gram 겹침 정도로 유사도 계산

```
"자전거" → Bigrams: ["자전", "전거"]
"잦거"   → Bigrams: ["잦거"]

Jaccard Similarity:
  교집합 / 합집합 = 0 / 3 = 0

Character-level Bigrams:
"자전거" → ["자전", "전거"]
"잦거"   → ["잦거"]

Better: 자모 분해 후 N-gram
"자전거" → "ㅈㅏㅈㅓㄴㄱㅓ" → Bigrams: ["ㅈㅏ", "ㅏㅈ", "ㅈㅓ", ...]
"잦거"   → "ㅈㅏㄷㄱㅓ" → Bigrams: ["ㅈㅏ", "ㅏㄷ", "ㄷㄱ", ...]

공통 bigrams: ["ㅈㅏ"]
Jaccard: 1 / (많은 수) = 낮은 유사도
```

#### 구현

```java
public class NgramFuzzyMatcher {

    private final int n;

    public NgramFuzzyMatcher(int n) {
        this.n = n;
    }

    /**
     * N-gram 추출
     */
    public Set<String> extractNgrams(String text) {
        // 자모 분해
        String jamo = KoreanUtils.decomposeToJamo(text);

        Set<String> ngrams = new HashSet<>();

        for (int i = 0; i <= jamo.length() - n; i++) {
            ngrams.add(jamo.substring(i, i + n));
        }

        return ngrams;
    }

    /**
     * Jaccard 유사도 계산
     */
    public double jaccardSimilarity(String s1, String s2) {
        Set<String> ngrams1 = extractNgrams(s1);
        Set<String> ngrams2 = extractNgrams(s2);

        // 교집합
        Set<String> intersection = new HashSet<>(ngrams1);
        intersection.retainAll(ngrams2);

        // 합집합
        Set<String> union = new HashSet<>(ngrams1);
        union.addAll(ngrams2);

        if (union.isEmpty()) return 0.0;

        return (double) intersection.size() / union.size();
    }

    /**
     * Cosine 유사도 (더 일반적)
     */
    public double cosineSimilarity(String s1, String s2) {
        Set<String> ngrams1 = extractNgrams(s1);
        Set<String> ngrams2 = extractNgrams(s2);

        // 빈도수 계산
        Map<String, Integer> freq1 = countFrequency(s1);
        Map<String, Integer> freq2 = countFrequency(s2);

        // 내적
        double dotProduct = 0.0;
        for (String ngram : freq1.keySet()) {
            if (freq2.containsKey(ngram)) {
                dotProduct += freq1.get(ngram) * freq2.get(ngram);
            }
        }

        // 크기
        double magnitude1 = Math.sqrt(freq1.values().stream().mapToInt(i -> i * i).sum());
        double magnitude2 = Math.sqrt(freq2.values().stream().mapToInt(i -> i * i).sum());

        if (magnitude1 == 0 || magnitude2 == 0) return 0.0;

        return dotProduct / (magnitude1 * magnitude2);
    }

    private Map<String, Integer> countFrequency(String text) {
        String jamo = KoreanUtils.decomposeToJamo(text);
        Map<String, Integer> freq = new HashMap<>();

        for (int i = 0; i <= jamo.length() - n; i++) {
            String ngram = jamo.substring(i, i + n);
            freq.put(ngram, freq.getOrDefault(ngram, 0) + 1);
        }

        return freq;
    }
}
```

---

### 전략 5: Elasticsearch Fuzzy Query ⭐⭐⭐⭐⭐

**핵심 아이디어**: Elasticsearch가 알아서 다 해줌 (가장 실용적)

```json
// Fuzzy Search
POST /autocomplete/_search
{
  "query": {
    "fuzzy": {
      "sentence": {
        "value": "잦거",
        "fuzziness": "AUTO",  // 자동 편집 거리 조정
        "prefix_length": 0,
        "max_expansions": 50
      }
    }
  },
  "size": 10
}

// 더 나은 방법: Multi-Match with Fuzziness
POST /autocomplete/_search
{
  "query": {
    "multi_match": {
      "query": "잦거",
      "fields": ["sentence", "sentence.ngram"],
      "fuzziness": "AUTO",
      "type": "best_fields"
    }
  },
  "size": 10
}

// 한글 초성 검색 (Custom Analyzer)
PUT /autocomplete
{
  "settings": {
    "analysis": {
      "tokenizer": {
        "chosung_tokenizer": {
          "type": "pattern",
          "pattern": "(.)"
        }
      },
      "filter": {
        "chosung_filter": {
          "type": "pattern_replace",
          "pattern": "[가-힣]",
          "replacement": "${chosung}"  // Custom logic needed
        }
      },
      "analyzer": {
        "chosung_analyzer": {
          "tokenizer": "chosung_tokenizer",
          "filter": ["chosung_filter"]
        }
      }
    }
  },
  "mappings": {
    "properties": {
      "sentence": {
        "type": "text",
        "fields": {
          "chosung": {
            "type": "text",
            "analyzer": "chosung_analyzer"
          }
        }
      }
    }
  }
}
```

---

### 전략 6: 하이브리드 접근 (최종 추천) ⭐⭐⭐⭐⭐

**여러 전략을 조합하여 최적의 결과 생성**

```java
public class HybridFuzzyAutoComplete {

    private final OptimizedTrie exactTrie;          // 정확한 매칭
    private final ChosungIndex chosungIndex;        // 초성 검색
    private final BKTree bkTree;                     // Fuzzy matching
    private final NgramIndex ngramIndex;             // 부분 매칭

    /**
     * 통합 검색
     */
    public List<String> search(String query, int k) {
        Map<String, Double> scoreMap = new HashMap<>();

        // 1. 정확한 prefix 매칭 (가장 높은 점수)
        List<String> exactResults = exactTrie.suggest(query);
        for (String sentence : exactResults) {
            scoreMap.put(sentence, scoreMap.getOrDefault(sentence, 0.0) + 10.0);
        }

        // 2. 초성 검색 (한글 쿼리인 경우)
        if (isChosungQuery(query)) {
            List<String> chosungResults = chosungIndex.search(query, k * 2);
            for (String sentence : chosungResults) {
                scoreMap.put(sentence, scoreMap.getOrDefault(sentence, 0.0) + 7.0);
            }
        }

        // 3. Fuzzy 매칭 (편집 거리 2 이내)
        List<String> fuzzyResults = bkTree.search(query, 2, k * 2);
        for (String sentence : fuzzyResults) {
            int distance = LevenshteinDistance.calculate(query, sentence);
            double score = 5.0 / (distance + 1);  // 거리에 반비례
            scoreMap.put(sentence, scoreMap.getOrDefault(sentence, 0.0) + score);
        }

        // 4. N-gram 부분 매칭
        List<String> ngramResults = ngramIndex.search(query, k * 2);
        for (String sentence : ngramResults) {
            scoreMap.put(sentence, scoreMap.getOrDefault(sentence, 0.0) + 3.0);
        }

        // 5. 가중치 점수 추가
        for (String sentence : scoreMap.keySet()) {
            int weight = getWeight(sentence);
            double weightScore = Math.log(weight + 1);  // Log scale
            scoreMap.put(sentence, scoreMap.get(sentence) + weightScore);
        }

        // 6. 최종 정렬 및 Top-K 반환
        return scoreMap.entrySet().stream()
            .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
            .limit(k)
            .map(Map.Entry::getKey)
            .collect(Collectors.toList());
    }

    private boolean isChosungQuery(String query) {
        return query.chars().allMatch(c -> KoreanUtils.isChosung((char) c));
    }

    private int getWeight(String sentence) {
        AtomicInteger ai = OptimizedTrie.GLOBAL_WEIGHT.get(sentence);
        return (ai == null) ? 0 : ai.get();
    }
}
```

---

## 성능 최적화

### 1. 편집 거리 계산 최적화

```java
public class OptimizedLevenshtein {

    /**
     * 조기 종료 (Early termination)
     * 편집 거리가 threshold를 초과하면 즉시 종료
     */
    public static int calculateWithThreshold(String s1, String s2, int threshold) {
        int m = s1.length();
        int n = s2.length();

        // 길이 차이가 threshold보다 크면 바로 종료
        if (Math.abs(m - n) > threshold) {
            return threshold + 1;
        }

        // 단일 배열로 메모리 절약
        int[] prev = new int[n + 1];
        int[] curr = new int[n + 1];

        for (int j = 0; j <= n; j++) prev[j] = j;

        for (int i = 1; i <= m; i++) {
            curr[0] = i;
            int min = curr[0];

            for (int j = 1; j <= n; j++) {
                if (s1.charAt(i - 1) == s2.charAt(j - 1)) {
                    curr[j] = prev[j - 1];
                } else {
                    curr[j] = 1 + Math.min(prev[j], Math.min(curr[j - 1], prev[j - 1]));
                }
                min = Math.min(min, curr[j]);
            }

            // 현재 행의 최소값이 threshold 초과 → 조기 종료
            if (min > threshold) {
                return threshold + 1;
            }

            int[] temp = prev;
            prev = curr;
            curr = temp;
        }

        return prev[n];
    }
}
```

### 2. 캐싱

```java
public class CachedFuzzySearch {

    // 편집 거리 캐시
    private final LoadingCache<Pair<String, String>, Integer> distanceCache;

    // 검색 결과 캐시
    private final LoadingCache<String, List<String>> resultCache;

    public CachedFuzzySearch() {
        this.distanceCache = Caffeine.newBuilder()
            .maximumSize(100_000)
            .expireAfterWrite(1, TimeUnit.HOURS)
            .build(pair -> LevenshteinDistance.calculate(pair.first, pair.second));

        this.resultCache = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(10, TimeUnit.MINUTES)
            .build(query -> doFuzzySearch(query));
    }

    public int getDistance(String s1, String s2) {
        return distanceCache.get(new Pair<>(s1, s2));
    }

    public List<String> search(String query) {
        return resultCache.get(query);
    }
}
```

---

## 실전 구현 계획

### Phase 1: 기본 Fuzzy (1주)

```java
✅ LevenshteinDistance 구현
✅ FuzzyTrie 구현 (편집 거리 1-2 허용)
✅ 성능 테스트
```

### Phase 2: 한글 초성 (1주)

```java
✅ KoreanUtils 구현 (자모 분해/조합)
✅ ChosungIndex 구현
✅ 기존 시스템과 통합
```

### Phase 3: BK-Tree (1주)

```java
✅ BKTree 구현
✅ 성능 비교 (FuzzyTrie vs BKTree)
✅ 최적화
```

### Phase 4: 하이브리드 (1주)

```java
✅ 여러 전략 통합
✅ 스코어링 시스템
✅ A/B 테스트
```

---

## 성능 예상

| 방법 | 정확도 | 속도 | 메모리 | 복잡도 |
|------|--------|------|--------|--------|
| Exact Match | ⭐⭐ | ⭐⭐⭐⭐⭐ | ⭐⭐⭐⭐ | ⭐⭐⭐⭐⭐ |
| Fuzzy Trie | ⭐⭐⭐ | ⭐⭐ | ⭐⭐⭐⭐ | ⭐⭐⭐ |
| BK-Tree | ⭐⭐⭐⭐ | ⭐⭐⭐⭐ | ⭐⭐⭐ | ⭐⭐ |
| N-gram Similarity | ⭐⭐⭐ | ⭐⭐⭐ | ⭐⭐ | ⭐⭐⭐ |
| Chosung Index | ⭐⭐⭐⭐ | ⭐⭐⭐⭐⭐ | ⭐⭐⭐⭐ | ⭐⭐⭐⭐ |
| Elasticsearch | ⭐⭐⭐⭐⭐ | ⭐⭐⭐⭐ | ⭐⭐ | ⭐⭐⭐⭐⭐ |
| Hybrid | ⭐⭐⭐⭐⭐ | ⭐⭐⭐ | ⭐⭐⭐ | ⭐⭐ |

---

## 결론

**최종 추천 아키텍처:**

```
통합 검색 시스템

┌─────────────────────────────────────────┐
│         Query Router                    │
│  (쿼리 타입 분석)                       │
└────────┬────────────────────────────────┘
         │
    ┌────┴─────┬─────────┬──────────┐
    ↓          ↓         ↓          ↓
┌────────┐┌─────────┐┌────────┐┌─────────┐
│Exact   ││Chosung  ││BK-Tree ││N-gram   │
│Trie    ││Index    ││        ││Index    │
└────────┘└─────────┘└────────┘└─────────┘
    │          │         │          │
    └──────────┴─────────┴──────────┘
                 ↓
         ┌──────────────┐
         │Score Merger  │
         │& Ranker      │
         └──────────────┘
                 ↓
         [ Top-K Results ]
```

**구현 우선순위:**
1. **Phase 1**: 편집 거리 + BK-Tree (영문/한글 모두)
2. **Phase 2**: 한글 초성 검색
3. **Phase 3**: 하이브리드 통합
4. **Later**: Elasticsearch 마이그레이션 (대규모 시)
