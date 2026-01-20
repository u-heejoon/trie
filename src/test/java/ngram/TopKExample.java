package ngram;

import java.util.List;

/**
 * Top-K 개수 설정 예제
 */
public class TopKExample {

    public static void main(String[] args) {
        System.out.println("=== Top-K 개수 설정 예제 ===\n");

        TokenizationConfig config = TokenizationConfig.wordUnigram();

        // ========================================
        // 예제 1: 생성자에서 기본 Top-K 설정
        // ========================================
        System.out.println("[ 예제 1: 기본 Top-K 설정 ]");

        NgramIndex index1 = new NgramIndex(config, 3);  // Top-3로 설정

        // 데이터 10개 삽입
        index1.insert("자전거", 100);
        index1.insert("전기 자전거", 95);
        index1.insert("접이식 자전거", 90);
        index1.insert("로드 자전거", 85);
        index1.insert("산악 자전거", 80);
        index1.insert("하이브리드 자전거", 75);
        index1.insert("미니벨로 자전거", 70);
        index1.insert("픽시 자전거", 65);
        index1.insert("BMX 자전거", 60);
        index1.insert("어린이 자전거", 55);

        System.out.println("총 데이터: " + index1.getSentenceCount() + "개");
        System.out.println("기본 Top-K: 3");
        System.out.println("\n검색: '자전거' (기본 설정 사용)");

        List<String> results = index1.search("자전거");  // Top-3만 반환
        System.out.println("결과 개수: " + results.size());
        for (int i = 0; i < results.size(); i++) {
            System.out.println("  " + (i + 1) + ". " + results.get(i));
        }
        System.out.println();

        // ========================================
        // 예제 2: 검색할 때마다 다른 개수 지정
        // ========================================
        System.out.println("[ 예제 2: 검색 시 개수 지정 ]");

        NgramIndex index2 = new NgramIndex(config);  // 기본값 10

        // 같은 데이터 삽입
        index2.insert("자전거", 100);
        index2.insert("전기 자전거", 95);
        index2.insert("접이식 자전거", 90);
        index2.insert("로드 자전거", 85);
        index2.insert("산악 자전거", 80);
        index2.insert("하이브리드 자전거", 75);
        index2.insert("미니벨로 자전거", 70);
        index2.insert("픽시 자전거", 65);
        index2.insert("BMX 자전거", 60);
        index2.insert("어린이 자전거", 55);

        // Top-5 검색
        System.out.println("검색: '자전거' → Top-5");
        List<String> top5 = index2.search("자전거", 5);
        System.out.println("결과: " + top5.size() + "개");
        top5.forEach(s -> System.out.println("  - " + s));
        System.out.println();

        // Top-3 검색
        System.out.println("검색: '자전거' → Top-3");
        List<String> top3 = index2.search("자전거", 3);
        System.out.println("결과: " + top3.size() + "개");
        top3.forEach(s -> System.out.println("  - " + s));
        System.out.println();

        // 전체 검색 (Top-20, 하지만 데이터는 10개만 있음)
        System.out.println("검색: '자전거' → Top-20 (하지만 데이터는 10개)");
        List<String> all = index2.search("자전거", 20);
        System.out.println("결과: " + all.size() + "개");
        all.forEach(s -> System.out.println("  - " + s));
        System.out.println();

        // ========================================
        // 예제 3: 다양한 상황에서의 Top-K
        // ========================================
        System.out.println("[ 예제 3: 상황별 Top-K ]");

        NgramIndex index3 = new NgramIndex(config, 5);  // 기본 5개

        index3.insert("hello world", 100);
        index3.insert("hello java", 90);
        index3.insert("hello python", 80);
        index3.insert("hello javascript", 70);
        index3.insert("hello cpp", 60);
        index3.insert("hello rust", 50);

        // 자동완성: 적은 개수
        System.out.println("자동완성 (Top-3):");
        index3.search("hello", 3).forEach(s -> System.out.println("  - " + s));
        System.out.println();

        // 검색 결과 페이지: 중간 개수
        System.out.println("검색 결과 페이지 (Top-5, 기본값):");
        index3.search("hello").forEach(s -> System.out.println("  - " + s));
        System.out.println();

        // 전체 결과: 많은 개수
        System.out.println("전체 결과 (Top-20):");
        index3.search("hello", 20).forEach(s -> System.out.println("  - " + s));
        System.out.println();

        // ========================================
        // 예제 4: Top-1 (가장 관련성 높은 것만)
        // ========================================
        System.out.println("[ 예제 4: Top-1 (최고 관련도만) ]");

        NgramIndex index4 = new NgramIndex(config, 1);  // Top-1만

        index4.insert("자전거 추천", 100);
        index4.insert("자전거 매장", 90);
        index4.insert("자전거 수리", 80);

        System.out.println("검색: '자전거' → 가장 관련성 높은 1개만");
        List<String> best = index4.search("자전거");
        System.out.println("  → " + best.get(0));
        System.out.println();

        // ========================================
        // 예제 5: 가중치 기반 랭킹 확인
        // ========================================
        System.out.println("[ 예제 5: 가중치 기반 랭킹 ]");

        NgramIndex index5 = new NgramIndex(config);

        // 가중치 역순으로 삽입 (순서 무관하게 가중치로 정렬되는지 확인)
        index5.insert("낮은 가중치", 10);
        index5.insert("중간 가중치", 50);
        index5.insert("높은 가중치", 100);
        index5.insert("아주 높은 가중치", 200);

        System.out.println("검색: '가중치' (가중치 높은 순으로 정렬)");
        List<String> ranked = index5.search("가중치", 10);
        for (int i = 0; i < ranked.size(); i++) {
            String sentence = ranked.get(i);
            int weight = index5.getWeight(sentence);
            System.out.println("  " + (i + 1) + ". " + sentence + " (weight: " + weight + ")");
        }
        System.out.println();
    }
}
