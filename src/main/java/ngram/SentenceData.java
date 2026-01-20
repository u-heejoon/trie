package ngram;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 문장 메타데이터
 */
public class SentenceData {

    private final long id;
    private final String text;
    private final AtomicInteger weight;
    private final AtomicLong lastAccess;
    private final AtomicInteger queryCount;
    private final long createdAt;

    public SentenceData(long id, String text, int weight) {
        this.id = id;
        this.text = text;
        this.weight = new AtomicInteger(weight);
        this.lastAccess = new AtomicLong(System.currentTimeMillis());
        this.queryCount = new AtomicInteger(0);
        this.createdAt = System.currentTimeMillis();
    }

    /**
     * 가중치 업데이트
     */
    public void updateWeight(int newWeight) {
        this.weight.set(newWeight);
    }

    /**
     * 가중치 증가
     */
    public int incrementWeight() {
        return this.weight.incrementAndGet();
    }

    /**
     * 쿼리 카운트 증가 (검색될 때마다 호출)
     */
    public void incrementQueryCount() {
        this.queryCount.incrementAndGet();
        this.lastAccess.set(System.currentTimeMillis());
    }

    // ========================================
    // Getters
    // ========================================
    public long getId() {
        return id;
    }

    public String getText() {
        return text;
    }

    public int getWeight() {
        return weight.get();
    }

    public long getLastAccess() {
        return lastAccess.get();
    }

    public int getQueryCount() {
        return queryCount.get();
    }

    public long getCreatedAt() {
        return createdAt;
    }

    @Override
    public String toString() {
        return String.format("SentenceData{id=%d, text='%s', weight=%d, queryCount=%d}",
                id, text, weight.get(), queryCount.get());
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SentenceData)) return false;
        SentenceData that = (SentenceData) o;
        return id == that.id;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(id);
    }
}
