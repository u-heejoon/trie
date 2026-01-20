package trie;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantReadWriteLock;

public class Trie {

    // 문장별 weight: AtomicInteger로 증가 비용/경합 감소
    private static final ConcurrentHashMap<String, AtomicInteger> GLOBAL_WEIGHT = new ConcurrentHashMap<>();

    // 자식 노드: 정렬 불필요 -> HashMap
    private final Map<Character, Trie> child = new HashMap<>();

    private boolean finish = false;

    // prefix 기준 Top-K 캐시
    private final int K;

    // weight desc, sentence asc
    private final Comparator<Entry> entryComparator = (a, b) -> {
        if (a.weight != b.weight) return Integer.compare(b.weight, a.weight);
        return a.sentence.compareTo(b.sentence);
    };

    // 정렬 컬렉션(Top-K)
    private final NavigableSet<Entry> top;

    // sentence -> Entry 인덱스 (removeIf 제거용)
    private final Map<String, Entry> topIndex;

    // 노드 단위 Read/Write Lock
    private final ReentrantReadWriteLock rwLock = new ReentrantReadWriteLock();

    public Trie() {
        this(10);
    }

    public Trie(int k) {
        this.K = k;
        this.top = new TreeSet<>(entryComparator);
        this.topIndex = new HashMap<>();
    }

    private static class Entry {
        final String sentence;
        final int weight;

        Entry(String sentence, int weight) {
            this.sentence = sentence;
            this.weight = weight;
        }

        // TreeSet remove는 comparator로 동등성 판단하지만, 안전을 위해 equals/hashCode도 정의
        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Entry)) return false;
            Entry e = (Entry) o;
            return weight == e.weight && Objects.equals(sentence, e.sentence);
        }

        @Override
        public int hashCode() {
            return Objects.hash(sentence, weight);
        }
    }

    // -------------------------
    // Insert
    // -------------------------
    public void insert(String sentence, int w) {
        if (sentence == null || sentence.isEmpty()) return;

        GLOBAL_WEIGHT.computeIfAbsent(sentence, s -> new AtomicInteger()).set(w);

        Trie cur = this;
        cur.updateTopWriteLocked(sentence); // 루트 갱신

        for (int i = 0; i < sentence.length(); i++) {
            char c = sentence.charAt(i);

            Trie next;
            cur.rwLock.writeLock().lock();
            try {
                next = cur.child.get(c);
                if (next == null) {
                    next = new Trie(this.K);
                    cur.child.put(c, next);
                }
            } finally {
                cur.rwLock.writeLock().unlock();
            }

            cur = next;
            cur.updateTopWriteLocked(sentence);
        }

        cur.rwLock.writeLock().lock();
        try {
            cur.finish = true;
        } finally {
            cur.rwLock.writeLock().unlock();
        }
    }

    // -------------------------
    // Weight 증가 (선택/확정 시)
    // -------------------------
    public void increaseWeight(String sentence) {
        if (sentence == null || sentence.isEmpty()) return;

        GLOBAL_WEIGHT.computeIfAbsent(sentence, s -> new AtomicInteger()).incrementAndGet();
        updatePath(sentence);
    }

    private void updatePath(String sentence) {
        Trie cur = this;
        cur.updateTopWriteLocked(sentence); // 루트 갱신

        for (int i = 0; i < sentence.length(); i++) {
            char c = sentence.charAt(i);

            Trie next;
            cur.rwLock.readLock().lock();
            try {
                next = cur.child.get(c);
            } finally {
                cur.rwLock.readLock().unlock();
            }

            if (next == null) return; // 등록되지 않은 문장

            cur = next;
            cur.updateTopWriteLocked(sentence);
        }
    }

    // -------------------------
    // Suggest
    // -------------------------
    public List<String> suggest(String prefix) {
        Trie node = navigate(prefix);
        if (node == null) return Collections.emptyList();

        node.rwLock.readLock().lock();
        try {
            List<String> res = new ArrayList<>(node.top.size());
            for (Entry e : node.top) res.add(e.sentence);
            return res;
        } finally {
            node.rwLock.readLock().unlock();
        }
    }

    // -------------------------
    // Find (정확 매칭)
    // -------------------------
    public boolean contains(String sentence) {
        Trie node = navigate(sentence);
        if (node == null) return false;

        node.rwLock.readLock().lock();
        try {
            return node.finish;
        } finally {
            node.rwLock.readLock().unlock();
        }
    }

    private Trie navigate(String s) {
        if (s == null) return null;

        Trie cur = this;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);

            Trie next;
            cur.rwLock.readLock().lock();
            try {
                next = cur.child.get(c);
            } finally {
                cur.rwLock.readLock().unlock();
            }

            if (next == null) return null;
            cur = next;
        }
        return cur;
    }

    // -------------------------
    // Top-K 갱신 (핵심 최적화)
    // -------------------------
    private void updateTopWriteLocked(String sentence) {
        AtomicInteger ai = GLOBAL_WEIGHT.get(sentence);
        int w = (ai == null) ? 0 : ai.get();

        rwLock.writeLock().lock();
        try {
            Entry old = topIndex.get(sentence);
            Entry neu = new Entry(sentence, w);

            if (old != null) {
                // 기존 엔트리 제거 후 신규 삽입 (O(logK))
                top.remove(old);
                top.add(neu);
                topIndex.put(sentence, neu);
            } else {
                // Top-K에 없던 문장: 자격이 되는 경우에만 삽입
                if (top.size() < K) {
                    top.add(neu);
                    topIndex.put(sentence, neu);
                } else {
                    Entry worst = top.last(); // 가장 낮은 우선순위
                    // neu가 worst보다 "좋으면" (comparator 상 더 앞에 오면) 교체
                    if (entryComparator.compare(neu, worst) < 0) {
                        top.pollLast();
                        topIndex.remove(worst.sentence);

                        top.add(neu);
                        topIndex.put(sentence, neu);
                    }
                    // 자격이 없으면 아무것도 안 함: 불필요한 churn 제거
                }
            }

            // 안전 차원(논리상 topIndex와 top은 항상 동일 크기 유지)
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public int getWeight(String sentence) {
        AtomicInteger ai = GLOBAL_WEIGHT.get(sentence);
        return (ai == null) ? 0 : ai.get();
    }
}
