package trie;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public class OptimizedTrie {

    // ========================================
    // Configuration
    // ========================================
    private static final int DEFAULT_K = 10;
    private static final int CACHE_DEPTH_THRESHOLD = 4;

    // ========================================
    // Global State
    // ========================================
    private static final ConcurrentHashMap<String, AtomicInteger> GLOBAL_WEIGHT = new ConcurrentHashMap<>();

    // ========================================
    // Shared Resources
    // ========================================
    private static final Comparator<Entry> SHARED_COMPARATOR = (a, b) -> {
        if (a.weight != b.weight) return Integer.compare(b.weight, a.weight);
        return a.sentence.compareTo(b.sentence);
    };

    private static final List<String> EMPTY_RESULT = Collections.emptyList();

    // ⭐ 빈 Map 공유 (메모리 절약)
    private static final Map<Character, OptimizedTrie> EMPTY_CHILDREN = Collections.emptyMap();

    // ========================================
    // Node State
    // ========================================
    private final int depth;
    private final int K;

    // ⭐ Copy-on-Write children
    private volatile Map<Character, OptimizedTrie> children = EMPTY_CHILDREN;
    private final Object childrenLock = new Object();

    private volatile boolean finish = false;
    private volatile String sentence = null;

    private final TopKCache cache;

    // ========================================
    // Top-K Cache with Version-based Snapshot
    // ========================================
    private static class TopKCache {
        private final int capacity;
        private final NavigableSet<Entry> top;
        private final Map<String, Entry> index;

        private final AtomicLong version = new AtomicLong(0);
        private volatile long snapVersion = -1;
        private volatile List<String> snapshot = EMPTY_RESULT;

        private final Object lock = new Object();

        TopKCache(int capacity) {
            this.capacity = capacity;
            this.top = new TreeSet<>(SHARED_COMPARATOR);
            this.index = new HashMap<>();
        }

        void update(String sentence, int weight) {
            synchronized (lock) {
                Entry old = index.get(sentence);

                if (old != null && old.weight == weight) {
                    return;
                }

                if (old == null && top.size() >= capacity) {
                    Entry worst = top.last();
                    if (weight < worst.weight) {
                        return;
                    }
                    if (weight == worst.weight && sentence.compareTo(worst.sentence) > 0) return;
                }

                Entry neu = new Entry(sentence, weight);

                if (old != null) {
                    top.remove(old);
                    top.add(neu);
                    index.put(sentence, neu);
                } else {
                    if (top.size() < capacity) {
                        top.add(neu);
                        index.put(sentence, neu);
                    } else {
                        Entry worst = top.last();
                        if (SHARED_COMPARATOR.compare(neu, worst) < 0) {
                            top.pollLast();
                            index.remove(worst.sentence);
                            top.add(neu);
                            index.put(sentence, neu);
                        }
                    }
                }

                version.incrementAndGet();
            }
        }

        List<String> getTopK() {
            long v = version.get();

            if (snapVersion == v) {
                return snapshot;
            }

            synchronized (lock) {
                v = version.get();

                if (snapVersion == v) {
                    return snapshot;
                }

                if (top.isEmpty()) {
                    snapshot = EMPTY_RESULT;
                } else {
                    List<String> newSnapshot = new ArrayList<>(top.size());
                    for (Entry e : top) {
                        newSnapshot.add(e.sentence);
                    }
                    snapshot = Collections.unmodifiableList(newSnapshot);
                }

                snapVersion = v;
            }

            return snapshot;
        }
    }

    // ========================================
    // Entry
    // ========================================
    private static class Entry {
        final String sentence;
        final int weight;

        Entry(String sentence, int weight) {
            this.sentence = sentence;
            this.weight = weight;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Entry)) return false;
            Entry e = (Entry) o;
            return weight == e.weight && sentence.equals(e.sentence);
        }

        @Override
        public int hashCode() {
            return 31 * sentence.hashCode() + weight;
        }
    }

    // ========================================
    // Constructor
    // ========================================
    public OptimizedTrie() {
        this(DEFAULT_K, 0);
    }

    public OptimizedTrie(int k) {
        this(k, 0);
    }

    private OptimizedTrie(int k, int depth) {
        this.K = k;
        this.depth = depth;

        this.cache = (depth <= CACHE_DEPTH_THRESHOLD) ? new TopKCache(k) : null;
    }

    // ========================================
    // Insert
    // ========================================
    public void insert(String sentence, int weight) {
        if (sentence == null || sentence.isEmpty()) return;

        GLOBAL_WEIGHT.computeIfAbsent(sentence, s -> new AtomicInteger()).set(weight);

        OptimizedTrie current = this;
        if (current.cache != null) {
            current.cache.update(sentence, weight);
        }

        for (int i = 0; i < sentence.length(); i++) {
            char c = sentence.charAt(i);
            current = current.getOrCreateChild(c);

            if (current.cache != null) {
                current.cache.update(sentence, weight);
            }
        }

        current.finish = true;
        current.sentence = sentence;
    }

    // ⭐ Copy-on-Write with optimization
    private OptimizedTrie getOrCreateChild(char c) {
        // Fast path: volatile read (lock-free)
        Map<Character, OptimizedTrie> currentChildren = children;
        OptimizedTrie child = currentChildren.get(c);

        if (child != null) {
            return child;
        }

        // Slow path: creation
        synchronized (childrenLock) {
            // Re-check after acquiring lock
            currentChildren = children;
            child = currentChildren.get(c);

            if (child != null) {
                return child;
            }

            // Create new child
            OptimizedTrie neu = new OptimizedTrie(this.K, this.depth + 1);

            // ⭐ Copy-on-Write: 새 Map 생성
            Map<Character, OptimizedTrie> newChildren;
            if (currentChildren.isEmpty()) {
                // 첫 자식: 작은 HashMap
                newChildren = new HashMap<>(4);
            } else {
                // 복사 후 추가
                newChildren = new HashMap<>(currentChildren);
            }
            newChildren.put(c, neu);

            // Volatile publish
            children = newChildren;

            return neu;
        }
    }

    // ========================================
    // Weight 증가
    // ========================================
    public void increaseWeight(String sentence) {
        if (sentence == null || sentence.isEmpty()) return;

        int newWeight = GLOBAL_WEIGHT.computeIfAbsent(sentence, s -> new AtomicInteger())
                .incrementAndGet();

        updatePath(sentence, newWeight);
    }

    private void updatePath(String sentence, int weight) {
        OptimizedTrie current = this;

        if (current.cache != null) {
            current.cache.update(sentence, weight);
        }

        for (int i = 0; i < sentence.length(); i++) {
            char c = sentence.charAt(i);
            OptimizedTrie next = current.children.get(c);

            if (next == null) return;

            current = next;

            if (current.cache != null) {
                current.cache.update(sentence, weight);
            }
        }
    }

    // ========================================
    // Suggest
    // ========================================
    public List<String> suggest(String prefix) {
        OptimizedTrie node = navigate(prefix);
        if (node == null) return EMPTY_RESULT;

        if (node.cache != null) {
            return node.cache.getTopK();
        }

        return collectTopKRealtime(node);
    }

    private List<String> collectTopKRealtime(OptimizedTrie node) {
        PriorityQueue<Entry> heap = new PriorityQueue<>(
                Math.max(K + 1, 11),
                Comparator.comparingInt((Entry e) -> e.weight)
                        .thenComparing(e -> e.sentence, Comparator.reverseOrder())
        );

        dfsCollect(node, heap);

        if (heap.isEmpty()) return EMPTY_RESULT;

        List<Entry> sorted = new ArrayList<>(heap);
        sorted.sort(SHARED_COMPARATOR);

        List<String> result = new ArrayList<>(sorted.size());
        for (Entry e : sorted) {
            result.add(e.sentence);
        }

        return result;
    }

    private void dfsCollect(OptimizedTrie node, PriorityQueue<Entry> heap) {
        if (node.finish && node.sentence != null) {
            int weight = getWeight(node.sentence);
            heap.offer(new Entry(node.sentence, weight));
            if (heap.size() > K) {
                heap.poll();
            }
        }

        for (OptimizedTrie child : node.children.values()) {
            dfsCollect(child, heap);
        }
    }

    // ========================================
    // Contains
    // ========================================
    public boolean contains(String sentence) {
        OptimizedTrie node = navigate(sentence);
        return node != null && node.finish;
    }

    private OptimizedTrie navigate(String s) {
        if (s == null) return null;

        OptimizedTrie current = this;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            current = current.children.get(c);
            if (current == null) return null;
        }
        return current;
    }

    // ========================================
    // Utility
    // ========================================
    public int getWeight(String sentence) {
        AtomicInteger ai = GLOBAL_WEIGHT.get(sentence);
        return (ai == null) ? 0 : ai.get();
    }

    public static void clearWeights() { GLOBAL_WEIGHT.clear(); }

}