package ngram;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * N-gram 기반 역인덱스
 *
 * 구조:
 * 1. sentenceStore: {ID → SentenceData} - 문장 저장소
 * 2. ngramIndex: {N-gram → Set<ID>} - 역인덱스
 * 3. textToId: {문장 텍스트 → ID} - 빠른 조회
 */
public class NgramIndex {

    // ========================================
    // 데이터 구조
    // ========================================

    // ID 생성기
    private final AtomicLong idGenerator = new AtomicLong(0);

    // 문장 저장소: ID → 문장 데이터
    private final ConcurrentHashMap<Long, SentenceData> sentenceStore;

    // 역인덱스: N-gram → 문장 ID 집합
    private final ConcurrentHashMap<String, ConcurrentHashMap.KeySetView<Long, Boolean>> ngramIndex;

    // 빠른 조회: 문장 텍스트 → ID
    private final ConcurrentHashMap<String, Long> textToId;

    // N-gram 추출기
    private final NgramExtractor extractor;

    // 설정
    private final int defaultTopK;

    // ========================================
    // 생성자
    // ========================================

    public NgramIndex(TokenizationConfig config) {
        this(config, 10);
    }

    public NgramIndex(TokenizationConfig config, int defaultTopK) {
        this.sentenceStore = new ConcurrentHashMap<>();
        this.ngramIndex = new ConcurrentHashMap<>();
        this.textToId = new ConcurrentHashMap<>();
        this.extractor = new NgramExtractor(config);
        this.defaultTopK = defaultTopK;
    }

    // ========================================
    // Insert (인덱싱)
    // ========================================

    /**
     * 문장 인덱싱
     *
     * @param sentence 문장
     * @param weight 가중치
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

    // ========================================
    // Search (검색)
    // ========================================

    /**
     * 검색 (기본 Top-K)
     */
    public List<String> search(String query) {
        return search(query, defaultTopK);
    }

    /**
     * 검색
     *
     * @param query 검색어
     * @param k Top-K 개수
     * @return 검색 결과 (가중치 높은 순)
     */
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

        if (matchCounts.isEmpty()) {
            return Collections.emptyList();
        }

        // 후보가 너무 많으면 매칭 카운트 상위만 사용 (성능 최적화)
        final int maxCandidates = k * 10;
        Stream<Map.Entry<Long, Integer>> candidateStream = matchCounts.entrySet().stream();

        if (matchCounts.size() > maxCandidates) {
            // 매칭 카운트 기준 상위 후보만 선별
            candidateStream = matchCounts.entrySet().stream()
                    .sorted(Map.Entry.<Long, Integer>comparingByValue().reversed())
                    .limit(maxCandidates);
        }

        // 스코어 계산 및 정렬
        return candidateStream
                .map(entry -> {
                    Long id = entry.getKey();
                    Integer matchCount = entry.getValue();
                    SentenceData data = sentenceStore.get(id);

                    if (data == null) return null;

                    // 스코어 = 매칭 N-gram 수 + 가중치 + 최근성 + 인기도
                    double score = calculateScore(data, matchCount, queryNgrams.size());

                    return new ScoredResult(data.getText(), score, data);
                })
                .filter(Objects::nonNull)
                .sorted(Comparator.comparingDouble(ScoredResult::score).reversed())
                .limit(k)
                .peek(result -> result.data().incrementQueryCount())  // 쿼리 카운트 증가
                .map(ScoredResult::text)
                .collect(Collectors.toList());
    }

    // ========================================
    // Scoring (스코어 계산)
    // ========================================

    /**
     * 스코어 계산
     *
     * @param data 문장 데이터
     * @param matchCount 매칭된 N-gram 개수
     * @param queryNgramCount 쿼리 N-gram 총 개수
     * @return 최종 스코어
     */
    private double calculateScore(SentenceData data, int matchCount, int queryNgramCount) {
        // 1. 매칭 비율 (0.0 ~ 1.0)
        double matchRatio = (double) matchCount / queryNgramCount;

        // 2. 가중치 (로그 스케일)
        double weightScore = Math.log(data.getWeight() + 1);

        // 3. 최근성 (시간 감쇠)
        long elapsed = System.currentTimeMillis() - data.getLastAccess();
        double recencyScore = Math.exp(-elapsed / (24.0 * 3600 * 1000));  // 24시간 반감기

        // 4. 인기도 (쿼리 빈도)
        double popularityScore = Math.log(data.getQueryCount() + 1);

        // 5. 최종 스코어 (가중 합)
        return matchRatio * 10.0          // 매칭 비율 (가장 중요)
             + weightScore * 3.0          // 가중치
             + recencyScore * 2.0         // 최근성
             + popularityScore;     // 인기도
    }

    // ========================================
    // Update & Remove
    // ========================================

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
     * 가중치 증가
     */
    public void increaseWeight(String sentence) {
        Long id = textToId.get(sentence);
        if (id != null) {
            SentenceData data = sentenceStore.get(id);
            if (data != null) {
                data.incrementWeight();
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

                // 빈 집합이면 N-gram 엔트리 삭제
                if (ids.isEmpty()) {
                    ngramIndex.remove(ngram);
                }
            }
        }
    }

    /**
     * 문장 존재 여부 확인
     */
    public boolean contains(String sentence) {
        return textToId.containsKey(sentence);
    }

    /**
     * 가중치 조회
     */
    public int getWeight(String sentence) {
        Long id = textToId.get(sentence);
        if (id == null) return 0;

        SentenceData data = sentenceStore.get(id);
        return (data == null) ? 0 : data.getWeight();
    }

    // ========================================
    // Statistics (통계)
    // ========================================

    /**
     * 총 문장 수
     */
    public int getSentenceCount() {
        return sentenceStore.size();
    }

    /**
     * 총 N-gram 수 (unique)
     */
    public int getNgramCount() {
        return ngramIndex.size();
    }

    /**
     * 평균 N-gram per sentence
     */
    public double getAvgNgramsPerSentence() {
        if (sentenceStore.isEmpty()) return 0.0;

        long totalNgrams = ngramIndex.values().stream()
                .mapToLong(Set::size)
                .sum();

        return (double) totalNgrams / sentenceStore.size();
    }

    /**
     * 통계 출력
     */
    public void printStats() {
        System.out.println("=== N-gram Index Statistics ===");
        System.out.println("Total sentences: " + getSentenceCount());
        System.out.println("Unique N-grams: " + getNgramCount());
        System.out.println("Avg N-grams per sentence: " + String.format("%.2f", getAvgNgramsPerSentence()));
    }

    // ========================================
    // Clear
    // ========================================

    /**
     * 모든 데이터 삭제
     */
    public void clear() {
        sentenceStore.clear();
        ngramIndex.clear();
        textToId.clear();
        idGenerator.set(0);
    }

    // ========================================
    // 내부 클래스
    // ========================================

    /**
         * 검색 결과 (스코어 포함)
         */
        private record ScoredResult(String text, double score, SentenceData data) {
    }
}
