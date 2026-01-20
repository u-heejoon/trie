# N-gram 기반 자동완성 시스템 설계

## 목차
1. [개요](#개요)
2. [N-gram 자료구조 설명](#n-gram-자료구조-설명)
3. [시스템 아키텍처](#시스템-아키텍처)
4. [핵심 컴포넌트](#핵심-컴포넌트)
5. [성능 최적화 전략](#성능-최적화-전략)
6. [구현 계획](#구현-계획)

---

## 개요

### 목적
- **Trie의 한계 극복**: 기존 Trie는 prefix 매칭만 가능 (앞부분 일치)
- **중간 단어 검색**: N-gram을 통해 문장 중간의 단어로도 자동완성 가능
- **유연한 검색**: 부분 문자열 매칭으로 사용자 경험 향상

### 예시
```
저장된 문장: "hello beautiful world"

Trie만 사용:
  ✓ "hel" → "hello beautiful world"
  ✗ "beautiful" → 매칭 불가

Trie + N-gram:
  ✓ "hel" → "hello beautiful world"
  ✓ "beautiful" → "hello beautiful world"
  ✓ "wor" → "hello beautiful world"
```

---

## N-gram 자료구조 설명

### N-gram이란?
N-gram은 연속된 N개의 토큰(단어 또는 문자)으로 구성된 시퀀스입니다.

#### 토큰화 방식

**1. Word-level N-gram (단어 기반)**
```
문장: "hello beautiful world"

Unigram (1-gram): ["hello", "beautiful", "world"]
Bigram (2-gram):  ["hello beautiful", "beautiful world"]
Trigram (3-gram): ["hello beautiful world"]
```

**2. Character-level N-gram (문자 기반)**
```
단어: "hello"

Bigram:  ["he", "el", "ll", "lo"]
Trigram: ["hel", "ell", "llo"]
```

### 역인덱스 (Inverted Index) 구조

N-gram의 핵심은 **"토큰 → 문장 목록"** 매핑입니다.

```
역인덱스 예시:

"hello" → ["hello beautiful world", "hello there"]
"beautiful" → ["hello beautiful world", "beautiful day"]
"world" → ["hello beautiful world", "world peace"]

"hello beautiful" → ["hello beautiful world"]
"beautiful world" → ["hello beautiful world"]
```

---

## 시스템 아키텍처

### 전체 구조

```
┌─────────────────────────────────────────────────────────┐
│                  AutoCompleteSystem                     │
├─────────────────────────────────────────────────────────┤
│                                                           │
│  ┌──────────────┐              ┌──────────────┐         │
│  │ OptimizedTrie│              │ NgramIndex   │         │
│  │              │              │              │         │
│  │ • Prefix     │              │ • Partial    │         │
│  │   매칭       │              │   매칭       │         │
│  │ • 빠른 검색  │              │ • 중간 단어  │         │
│  │ • Top-K 캐싱 │              │ • 유연한 검색│         │
│  └──────────────┘              └──────────────┘         │
│         ↓                              ↓                 │
│  ┌─────────────────────────────────────────────┐        │
│  │         Result Merger & Ranker              │        │
│  │  • 결과 통합                                │        │
│  │  • 가중치 기반 랭킹                         │        │
│  │  • Top-K 선택                               │        │
│  └─────────────────────────────────────────────┘        │
│                        ↓                                 │
│              [ 최종 자동완성 결과 ]                     │
└─────────────────────────────────────────────────────────┘
```

### 검색 전략

1. **Prefix 검색**: 입력이 단어 시작 부분인 경우 → Trie 사용
2. **Partial 검색**: 중간 단어 매칭 필요 → N-gram 사용
3. **Hybrid 검색**: 두 결과를 합쳐서 최적의 Top-K 반환

---

## 핵심 컴포넌트

### 1. NgramIndex 클래스

#### 데이터 구조
```java
public class NgramIndex {
    // N-gram → 문장 목록 매핑
    private final ConcurrentHashMap<String, ConcurrentHashMap<String, AtomicInteger>> index;

    // 문장 → 메타데이터
    private final ConcurrentHashMap<String, SentenceMetadata> metadata;

    // 설정
    private final int minGram;  // 최소 N-gram 크기 (예: 2)
    private final int maxGram;  // 최대 N-gram 크기 (예: 3)
    private final boolean wordLevel;  // true: 단어 기반, false: 문자 기반

    // 캐시
    private final LRUCache<String, List<String>> queryCache;
}
```

#### 핵심 메서드
```java
// 문장 인덱싱
public void index(String sentence, int weight)

// N-gram 검색
public List<String> search(String query, int k)

// 가중치 업데이트
public void updateWeight(String sentence, int newWeight)

// 문장 삭제
public void remove(String sentence)
```

### 2. SentenceMetadata 클래스

문장의 메타정보를 저장하여 효율적인 랭킹을 지원합니다.

```java
private static class SentenceMetadata {
    final String sentence;
    final AtomicInteger weight;         // 전역 가중치
    final AtomicInteger queryCount;     // 검색된 횟수
    final AtomicLong lastAccessTime;    // 마지막 접근 시간
    final int termFrequency;            // 토큰 수 (IDF 계산용)

    // TF-IDF 스코어 계산
    double calculateScore(String query, int totalDocs) { ... }
}
```

### 3. TokenExtractor 유틸리티

문장에서 N-gram 토큰을 추출합니다.

```java
public class TokenExtractor {
    // 단어 레벨 N-gram 추출
    public static List<String> extractWordNgrams(String sentence, int n) {
        // "hello beautiful world" → ["hello", "beautiful", "world"]
        // n=2 → ["hello beautiful", "beautiful world"]
    }

    // 문자 레벨 N-gram 추출
    public static List<String> extractCharNgrams(String word, int n) {
        // "hello" → ["hel", "ell", "llo"]
    }

    // 하이브리드: 단어 추출 + 각 단어의 문자 N-gram
    public static Set<String> extractAllTokens(String sentence,
                                                int minGram,
                                                int maxGram) {
        // 모든 가능한 토큰 조합 생성
    }
}
```

### 4. ScoreCalculator 랭킹 엔진

검색 결과의 관련성 점수를 계산합니다.

```java
public class ScoreCalculator {
    // TF-IDF 기반 스코어
    public static double tfidfScore(
        String query,
        SentenceMetadata meta,
        int totalDocs
    ) {
        double tf = calculateTF(query, meta);
        double idf = calculateIDF(query, totalDocs);
        return tf * idf;
    }

    // 시간 감쇠 (최근 검색 우선)
    public static double timeDecayScore(long lastAccess) {
        long elapsed = System.currentTimeMillis() - lastAccess;
        return Math.exp(-elapsed / TIME_DECAY_FACTOR);
    }

    // 최종 스코어 (가중치 + TF-IDF + 시간)
    public static double finalScore(
        int weight,
        double tfidfScore,
        double timeScore
    ) {
        return WEIGHT_ALPHA * weight
             + TFIDF_BETA * tfidfScore
             + TIME_GAMMA * timeScore;
    }
}
```

---

## 성능 최적화 전략

### 1. 동시성 처리 (OptimizedTrie 패턴 적용)

**Copy-on-Write 인덱스 업데이트**
```java
// 읽기: Lock-free
Map<String, Set<String>> currentIndex = index.get(ngram);

// 쓰기: Synchronized + 새 Map 생성
synchronized (lock) {
    Map<String, Set<String>> newIndex = new HashMap<>(currentIndex);
    newIndex.put(sentence, metadata);
    index.put(ngram, newIndex);  // Volatile publish
}
```

**Version-based Caching**
```java
private final AtomicLong indexVersion = new AtomicLong(0);
private volatile CachedResult cachedResult;

public List<String> search(String query) {
    long currentVersion = indexVersion.get();
    if (cachedResult.version == currentVersion) {
        return cachedResult.results;  // 캐시 히트
    }
    // 캐시 미스 → 재계산
}
```

### 2. 메모리 효율성

**Bloom Filter 활용**
- 존재하지 않는 N-gram 빠르게 필터링
- 메모리 사용량: 10% 추가로 90% 불필요한 검색 제거

```java
private final BloomFilter<String> ngramFilter;

public List<String> search(String query) {
    Set<String> tokens = extractTokens(query);

    // Bloom filter로 사전 필터링
    tokens.removeIf(token -> !ngramFilter.mightContain(token));

    if (tokens.isEmpty()) return EMPTY_RESULT;

    // 실제 검색 수행
    return searchIndex(tokens);
}
```

**String Interning**
- 중복된 문자열 메모리 공유
- 특히 자주 등장하는 토큰에 효과적

```java
private final ConcurrentHashMap<String, String> stringPool;

private String intern(String s) {
    return stringPool.computeIfAbsent(s, k -> k);
}
```

### 3. 인덱스 파티셔닝

대용량 데이터를 위한 샤딩 전략:

```java
private final NgramIndex[] shards;
private final int shardCount;

private int getShardIndex(String ngram) {
    return Math.abs(ngram.hashCode()) % shardCount;
}

public void index(String sentence, int weight) {
    Set<String> tokens = extractTokens(sentence);

    // 각 토큰을 해당 샤드에 분산 저장
    for (String token : tokens) {
        int shardIdx = getShardIndex(token);
        shards[shardIdx].addToIndex(token, sentence, weight);
    }
}
```

### 4. 캐싱 전략

**LRU 쿼리 캐시**
```java
private final LinkedHashMap<String, List<String>> queryCache =
    new LinkedHashMap<>(CACHE_SIZE, 0.75f, true) {
        protected boolean removeEldestEntry(Map.Entry eldest) {
            return size() > CACHE_SIZE;
        }
    };
```

**적응형 캐싱 (Adaptive Caching)**
- 자주 검색되는 쿼리는 더 오래 캐시
- 히트율에 따라 캐시 크기 동적 조정

---

## 구현 계획

### Phase 1: 기본 N-gram 인덱스 구현

**파일: `NgramIndex.java`**

```java
public class NgramIndex {
    // 핵심 기능
    1. index(sentence, weight) - 문장 인덱싱
    2. search(query, k) - Top-K 검색
    3. updateWeight(sentence, newWeight) - 가중치 갱신
}
```

**구현 순서:**
1. ✅ 기본 데이터 구조 정의
2. ✅ 단어 레벨 N-gram 추출 로직
3. ✅ 역인덱스 구축 (ConcurrentHashMap)
4. ✅ 기본 검색 기능 (정확도 매칭)
5. ✅ Top-K 랭킹 (가중치 기반)

### Phase 2: 고급 검색 및 랭킹

**파일: `ScoreCalculator.java`, `TokenExtractor.java`**

```java
1. TF-IDF 스코어링 구현
2. 시간 감쇠 팩터 추가
3. 다중 토큰 매칭 (AND/OR 쿼리)
4. Fuzzy matching (편집 거리)
```

### Phase 3: 성능 최적화

**최적화 항목:**
1. ✅ Copy-on-Write 패턴 적용
2. ✅ Version-based 캐싱
3. ✅ Bloom Filter 통합
4. ✅ String Interning
5. ✅ 샤딩 (선택적)

### Phase 4: Trie 통합

**파일: `AutoCompleteSystem.java`**

```java
public class AutoCompleteSystem {
    private final OptimizedTrie trie;
    private final NgramIndex ngramIndex;

    public List<String> suggest(String input, int k) {
        // 1. Trie에서 prefix 검색
        List<String> trieResults = trie.suggest(input);

        // 2. N-gram에서 partial 검색
        List<String> ngramResults = ngramIndex.search(input, k);

        // 3. 결과 병합 및 중복 제거
        return mergeAndRank(trieResults, ngramResults, k);
    }

    private List<String> mergeAndRank(
        List<String> trieResults,
        List<String> ngramResults,
        int k
    ) {
        // 가중치 기반 통합 랭킹
        // Trie 결과에 높은 가중치 (prefix 매칭이 더 정확)
        // N-gram 결과는 보조적으로 사용
    }
}
```

### Phase 5: 테스트 및 벤치마크

**파일: `NgramIndexTest.java`, `PerformanceBenchmark.java`**

**테스트 항목:**
1. 기본 기능 테스트
   - 단순 인덱싱 및 검색
   - 가중치 업데이트
   - 중복 처리

2. 동시성 테스트
   - 멀티스레드 인덱싱
   - 동시 읽기/쓰기
   - Race condition 검증

3. 성능 벤치마크
   - 100만 문장 인덱싱 시간
   - 검색 응답 시간 (p50, p95, p99)
   - 메모리 사용량

4. 정확도 테스트
   - 검색 결과 관련성
   - Top-K 랭킹 품질

---

## 예상 성능 지표

### 목표 성능

| 지표 | 목표 | 근거 |
|------|------|------|
| 인덱싱 속도 | 10,000 문장/초 | ConcurrentHashMap 병렬 처리 |
| 검색 지연 시간 (p50) | < 10ms | 캐시 히트 + Bloom Filter |
| 검색 지연 시간 (p99) | < 50ms | 인덱스 조회 최적화 |
| 메모리 오버헤드 | 2-3배 | N-gram 인덱스 + 메타데이터 |
| 동시 요청 처리 | 1,000 QPS | Lock-free 읽기 |

### 메모리 사용량 추정

```
문장 수: 1,000,000
평균 문장 길이: 50자
평균 단어 수: 10개

Trie 메모리: ~100MB (문자 노드)
N-gram 메모리:
  - 2-gram: ~150MB (단어 쌍)
  - 3-gram: ~100MB (단어 트리플)
  - 역인덱스: ~200MB (포인터 + 메타데이터)

총 메모리: ~550MB (1M 문장 기준)
```

---

## 확장성 고려사항

### 1. 분산 인덱싱
- Kafka를 통한 인덱싱 큐
- 여러 인스턴스에 샤드 분산
- Redis를 통한 중앙 캐시

### 2. 실시간 업데이트
- Write-Ahead Log (WAL)
- 점진적 인덱스 업데이트
- Hot-swappable 인덱스

### 3. 다국어 지원
- 언어별 토큰화 전략
- Unicode normalization
- CJK (한중일) 특수 처리

---

## 참고 자료

### 알고리즘
- **TF-IDF**: Term Frequency-Inverse Document Frequency
- **Edit Distance**: Levenshtein Distance for fuzzy matching
- **Bloom Filter**: Space-efficient probabilistic data structure

### 기존 시스템 참고
- **Elasticsearch**: Inverted index architecture
- **Google Search**: N-gram based suggestions
- **Redis**: In-memory data structure patterns

---

## 결론

이 설계는 OptimizedTrie의 동시성 처리 패턴을 계승하면서, N-gram 기반 중간 단어 검색 기능을 추가합니다.

**핵심 장점:**
1. ✅ Prefix + Partial 매칭 모두 지원
2. ✅ 엔터프라이즈급 동시성 처리
3. ✅ 메모리 효율적인 인덱스 구조
4. ✅ 확장 가능한 아키텍처
5. ✅ 고성능 캐싱 및 최적화

**다음 단계:**
Phase 1부터 순차적으로 구현하며, 각 단계마다 테스트를 통해 검증합니다.
