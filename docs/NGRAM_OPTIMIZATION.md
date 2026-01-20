# N-gram 인덱스 최적화 문서

## 개요

한글 자모 분해 기반 N-gram 검색의 성능 최적화를 위해 적용한 기법들을 정리합니다.

---

## 1. minGram 조정 (2 → 3)

### 문제
- 한글 자모 분해 시 2-gram (`ㄱㅏ`, `ㄴㅏ` 등)은 너무 흔함
- 수만 개의 문장에 매칭되어 검색 성능 저하

### 해결
- `koreanJamo()` 설정의 기본값을 `gramRange(3, 4)`로 변경
- 더 의미있는 n-gram만 인덱싱

### 변경 파일
- `TokenizationConfig.java`: `koreanJamo()` 메서드 수정

### 효과
- n-gram 인덱스 크기 감소
- 매칭 후보 수 감소

---

## 2. 역인덱스 크기 제한

### 문제
- 흔한 n-gram은 수만 개의 문장 ID를 가짐
- 메모리 낭비 + 검색 시 과도한 순회

### 해결
- n-gram당 최대 문장 수 제한 (`maxPostingsPerNgram = 1000`)
- 제한 초과 시 더 이상 인덱싱하지 않음

### 변경 파일
- `NgramIndex.java`: `maxPostingsPerNgram` 필드 추가, `insert()` 메서드 수정

### 효과
- 메모리 사용량 제한
- 너무 흔한 n-gram은 검색에서 제외 (어차피 식별력 낮음)

---

## 3. IDF 가중치 적용

### 문제
- 모든 n-gram 매칭을 동등하게 취급
- 흔한 n-gram 매칭이 과대평가됨

### 해결
- IDF (Inverse Document Frequency) 가중치 적용
- `IDF = log(전체 문서 수 / 해당 n-gram 포함 문서 수)`
- 희귀한 n-gram 매칭에 더 높은 점수 부여

### 변경 파일
- `NgramIndex.java`: `search()` 메서드에서 `matchCounts` → `matchScores` (Double)로 변경

### 효과
- 검색 품질 향상
- 희귀한 n-gram이 더 중요하게 반영됨

---

## 4. 초성 전용 인덱스 분리

### 문제
- 기존: 자모 분해 n-gram + 초성 n-gram을 같은 인덱스에 저장
- 초성 검색 시 불필요한 자모 분해 인덱스도 탐색

### 해결
- 초성 전용 인덱스 (`chosungIndex`) 분리
- 검색어가 초성인지 판별 후 적절한 인덱스 선택

### 변경 파일
- `NgramExtractor.java`: `extractChosung()`, `isChosungQuery()` 메서드 추가
- `NgramIndex.java`: `chosungIndex` 필드 추가, `search()` 메서드에서 인덱스 선택 로직

### 효과
- 초성 검색 시 탐색 범위 감소
- 인덱스 선택 최적화

---

## 5. 검색 결과 캐싱 (LRU Cache)

### 문제
- 동일 검색어에 대해 매번 검색 수행
- 반복 검색 비용 낭비

### 해결
- LRU (Least Recently Used) 캐시 적용
- 최대 1000개 검색 결과 캐싱
- 데이터 변경(insert) 시 캐시 무효화

### 변경 파일
- `NgramIndex.java`: `searchCache` 필드 추가, `search()` 메서드에서 캐시 확인/저장

### 효과
- 반복 검색 시 즉시 응답
- 캐시 히트 시 O(1) 조회

---

## 최적화 전후 비교

| 항목 | 최적화 전 | 최적화 후 |
|------|----------|----------|
| minGram | 2 | 3 |
| n-gram당 최대 문장 수 | 무제한 | 1000 |
| 스코어링 | 단순 카운트 | IDF 가중치 |
| 초성 인덱스 | 통합 | 분리 |
| 캐싱 | 없음 | LRU 1000개 |

---

## 추가 최적화 가능 항목

1. **RoaringBitmap**: 문장 ID 집합을 압축 자료구조로 변경 (메모리 50%+ 절약)
2. **배치 Insert**: 벌크 삽입으로 락 경합 감소
3. **Trie 기반 n-gram 인덱스**: HashMap 대신 Trie 사용 (접두사 검색 지원)
4. **비동기 캐시**: ConcurrentHashMap + CacheLoader 사용
