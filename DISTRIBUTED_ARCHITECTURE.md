# 분산 환경 자동완성 시스템 아키텍처

## 현재 문제점 분석

### OptimizedTrie의 한계

```
현재 구조 (Single Server):
┌─────────────────┐
│   Web Server    │
│  ┌───────────┐  │
│  │  Trie     │  │ ← In-Memory
│  │  (100GB)  │  │
│  └───────────┘  │
└─────────────────┘

문제:
1. 수직 확장(Scale-up)만 가능 (메모리 한계)
2. Single Point of Failure
3. 데이터 업데이트 시 downtime
```

```
스케일 아웃 시도 (Naive Approach):
┌─────────┐  ┌─────────┐  ┌─────────┐
│ Server1 │  │ Server2 │  │ Server3 │
│ Trie A  │  │ Trie B  │  │ Trie C  │ ← 각자 다른 데이터!
└─────────┘  └─────────┘  └─────────┘
     ↑            ↑            ↑
     └────────────┴────────────┘
           Load Balancer

문제:
❌ 캐시 불일치 (Inconsistency)
❌ 검색 결과가 요청마다 다름
❌ 데이터 동기화 오버헤드
```

---

## 해결 방안 (6가지 패턴)

### 패턴 1: Consistent Hashing + Sharding (추천 ⭐⭐⭐⭐⭐)

**핵심 아이디어**: 쿼리(prefix)를 기준으로 샤드 분산

```
Architecture:

                    ┌──────────────┐
                    │ Load Balancer│
                    └───────┬──────┘
                            │
              ┌─────────────┼─────────────┐
              ↓             ↓             ↓
        ┌──────────┐  ┌──────────┐  ┌──────────┐
        │ Shard 0  │  │ Shard 1  │  │ Shard 2  │
        │          │  │          │  │          │
        │ a-h      │  │ i-p      │  │ q-z      │
        │ Trie     │  │ Trie     │  │ Trie     │
        └──────────┘  └──────────┘  └──────────┘

Routing Logic:
  hash("hello") % 3 = 1 → Shard 1
  hash("world") % 3 = 2 → Shard 2
```

#### 구현 상세

**ShardRouter.java**
```java
public class ShardRouter {
    private final List<TrieServiceClient> shards;
    private final ConsistentHash<TrieServiceClient> hashRing;

    public ShardRouter(List<String> shardUrls) {
        this.shards = shardUrls.stream()
            .map(url -> new TrieServiceClient(url))
            .collect(Collectors.toList());

        // Consistent hashing ring (Virtual nodes for balance)
        this.hashRing = new ConsistentHash<>(
            Hashing.murmur3_128(),
            shards,
            shard -> shard.getNodeId(),
            160  // Virtual nodes per shard
        );
    }

    public List<String> suggest(String prefix) {
        // 1. prefix의 첫 글자로 샤드 결정
        TrieServiceClient shard = hashRing.get(prefix);

        // 2. 해당 샤드에 요청
        return shard.suggest(prefix);
    }

    public void insert(String sentence, int weight) {
        // 모든 샤드에 삽입 (각 샤드가 전체 데이터 보유)
        // OR prefix별로 다른 샤드에 저장 (메모리 절약)
        TrieServiceClient shard = hashRing.get(sentence);
        shard.insert(sentence, weight);
    }
}
```

**장점:**
- ✅ 수평 확장 가능 (샤드 추가)
- ✅ 각 샤드는 독립적 (fault isolation)
- ✅ Consistent hashing으로 재분배 최소화
- ✅ 검색 속도 유지 (단일 샤드만 조회)

**단점:**
- ❌ 샤드 간 Top-K 병합 필요 (multi-shard query)
- ❌ Rebalancing 복잡도

**적용 시나리오:**
- 대규모 데이터 (100GB+)
- 높은 QPS (10K+)
- Prefix 분포가 균등한 경우

---

### 패턴 2: Redis + Serialized Trie (추천 ⭐⭐⭐⭐)

**핵심 아이디어**: Trie를 Redis Hash로 표현

```
Redis Data Structure:

Key Pattern: "trie:node:{nodeId}"
Value: Hash {
  "children": "a:node123,b:node456,c:node789"
  "finish": "true"
  "sentence": "hello world"
  "weight": "100"
  "topK": "[\"hello world\", \"hello there\"]"  ← 직렬화된 Top-K
}

Root Node:
  "trie:node:root" → {children: "h:node1,w:node2"}

Example:
  "trie:node:1" → {
    children: "e:node2",
    finish: false
  }
  "trie:node:2" → {
    children: "l:node3",
    finish: false
  }
  "trie:node:3" → {
    children: "l:node4",
    finish: false
  }
  "trie:node:4" → {
    children: "o:node5",
    finish: false
  }
  "trie:node:5" → {
    finish: true,
    sentence: "hello",
    weight: 50,
    topK: "[\"hello world\",\"hello there\"]"
  }
```

#### 구현 상세

**RedisTrieAdapter.java**
```java
public class RedisTrieAdapter {
    private final JedisCluster redis;
    private final String keyPrefix = "trie:node:";
    private final AtomicLong nodeIdGenerator = new AtomicLong(0);

    // ========================================
    // Insert
    // ========================================
    public void insert(String sentence, int weight) {
        String currentNodeId = "root";

        for (int i = 0; i < sentence.length(); i++) {
            char c = sentence.charAt(i);
            String nextNodeId = getOrCreateChild(currentNodeId, c);
            currentNodeId = nextNodeId;

            // Top-K 캐시 업데이트
            updateTopK(currentNodeId, sentence, weight);
        }

        // Mark as finish
        redis.hset(keyPrefix + currentNodeId, "finish", "true");
        redis.hset(keyPrefix + currentNodeId, "sentence", sentence);
        redis.hset(keyPrefix + currentNodeId, "weight", String.valueOf(weight));
    }

    private String getOrCreateChild(String parentId, char c) {
        String key = keyPrefix + parentId;
        String children = redis.hget(key, "children");

        if (children == null) {
            children = "";
        }

        // Parse children: "a:node1,b:node2"
        Map<Character, String> childMap = parseChildren(children);

        if (childMap.containsKey(c)) {
            return childMap.get(c);
        }

        // Create new node
        String newNodeId = "node" + nodeIdGenerator.incrementAndGet();
        childMap.put(c, newNodeId);

        // Update parent's children
        String newChildren = serializeChildren(childMap);
        redis.hset(key, "children", newChildren);

        return newNodeId;
    }

    // ========================================
    // Suggest
    // ========================================
    public List<String> suggest(String prefix) {
        String nodeId = navigate(prefix);

        if (nodeId == null) {
            return Collections.emptyList();
        }

        String key = keyPrefix + nodeId;
        String topKJson = redis.hget(key, "topK");

        if (topKJson != null) {
            // Deserialize cached Top-K
            return deserializeTopK(topKJson);
        }

        // Fallback: DFS collection (slow)
        return collectTopKDFS(nodeId);
    }

    private String navigate(String prefix) {
        String currentNodeId = "root";

        for (int i = 0; i < prefix.length(); i++) {
            char c = prefix.charAt(i);
            String key = keyPrefix + currentNodeId;
            String children = redis.hget(key, "children");

            if (children == null) return null;

            Map<Character, String> childMap = parseChildren(children);
            if (!childMap.containsKey(c)) return null;

            currentNodeId = childMap.get(c);
        }

        return currentNodeId;
    }

    // ========================================
    // Top-K Update (비동기 처리 권장)
    // ========================================
    private void updateTopK(String nodeId, String sentence, int weight) {
        String key = keyPrefix + nodeId;
        String topKJson = redis.hget(key, "topK");

        // Deserialize
        List<Entry> topK = deserializeEntries(topKJson);

        // Update
        updateTopKList(topK, sentence, weight, 10);

        // Serialize and save
        String newTopKJson = serializeEntries(topK);
        redis.hset(key, "topK", newTopKJson);
    }
}
```

#### Redis Cluster 구성

```
Redis Cluster (3 Master + 3 Replica):

┌──────────────┐   ┌──────────────┐   ┌──────────────┐
│  Master 1    │   │  Master 2    │   │  Master 3    │
│  Slots 0-5k  │   │  Slots 5k-10k│   │  Slots 10k-16k│
└──────┬───────┘   └──────┬───────┘   └──────┬───────┘
       │                  │                  │
┌──────┴───────┐   ┌──────┴───────┐   ┌──────┴───────┐
│  Replica 1   │   │  Replica 2   │   │  Replica 3   │
│  (Read Only) │   │  (Read Only) │   │  (Read Only) │
└──────────────┘   └──────────────┘   └──────────────┘

Key Distribution:
  "trie:node:root" → hash → Slot 1234 → Master 1
  "trie:node:node1" → hash → Slot 6789 → Master 2
```

**장점:**
- ✅ 모든 서버가 동일한 데이터 접근 (일관성)
- ✅ Redis의 고가용성 활용 (Sentinel/Cluster)
- ✅ 영속성 (RDB/AOF)
- ✅ 읽기 성능 (Replica 활용)

**단점:**
- ❌ 네트워크 I/O 오버헤드 (In-memory보다 느림)
- ❌ Redis 메모리 제한 (보통 수백GB 이내)
- ❌ Top-K 업데이트 비용 (직렬화/역직렬화)

**최적화 전략:**
```java
// 1. Local Cache + Redis (Cache-Aside Pattern)
public class HybridTrieService {
    private final RedisTrieAdapter redis;
    private final LoadingCache<String, List<String>> localCache;

    public List<String> suggest(String prefix) {
        // L1: Local cache (99% hit rate)
        return localCache.get(prefix, () -> {
            // L2: Redis
            return redis.suggest(prefix);
        });
    }
}

// 2. Pipelining (Network RTT 감소)
Pipeline pipeline = redis.pipelined();
for (String prefix : prefixes) {
    pipeline.hget(keyPrefix + prefix, "topK");
}
List<Object> results = pipeline.syncAndReturnAll();

// 3. Lua Script (Atomic operation)
String luaScript = """
    local nodeId = ARGV[1]
    local sentence = ARGV[2]
    local weight = ARGV[3]

    local topK = redis.call('HGET', 'trie:node:' .. nodeId, 'topK')
    -- Update logic in Lua
    redis.call('HSET', 'trie:node:' .. nodeId, 'topK', newTopK)
    return newTopK
""";
redis.eval(luaScript, 0, nodeId, sentence, weight);
```

---

### 패턴 3: Elasticsearch/Solr 활용 (추천 ⭐⭐⭐⭐⭐)

**핵심 아이디어**: 검색 엔진의 기존 기능 활용

```
Elasticsearch Mapping:

PUT /autocomplete
{
  "mappings": {
    "properties": {
      "sentence": {
        "type": "text",
        "analyzer": "standard",
        "fields": {
          "keyword": { "type": "keyword" },
          "prefix": {
            "type": "text",
            "analyzer": "edge_ngram_analyzer"  ← Prefix matching
          },
          "ngram": {
            "type": "text",
            "analyzer": "ngram_analyzer"  ← Partial matching
          }
        }
      },
      "weight": { "type": "integer" },
      "timestamp": { "type": "date" }
    }
  }
}

Analyzer 설정:
{
  "settings": {
    "analysis": {
      "analyzer": {
        "edge_ngram_analyzer": {
          "type": "custom",
          "tokenizer": "standard",
          "filter": ["lowercase", "edge_ngram_filter"]
        },
        "ngram_analyzer": {
          "type": "custom",
          "tokenizer": "standard",
          "filter": ["lowercase", "ngram_filter"]
        }
      },
      "filter": {
        "edge_ngram_filter": {
          "type": "edge_ngram",
          "min_gram": 1,
          "max_gram": 20
        },
        "ngram_filter": {
          "type": "ngram",
          "min_gram": 2,
          "max_gram": 3
        }
      }
    }
  }
}
```

#### 검색 쿼리

```json
// Prefix Search
POST /autocomplete/_search
{
  "query": {
    "bool": {
      "should": [
        {
          "match": {
            "sentence.prefix": {
              "query": "hel",
              "boost": 3.0  ← Prefix 매칭 우선
            }
          }
        },
        {
          "match": {
            "sentence.ngram": {
              "query": "hel",
              "boost": 1.0
            }
          }
        }
      ]
    }
  },
  "sort": [
    { "weight": "desc" },
    { "_score": "desc" }
  ],
  "size": 10
}
```

#### Java Client

```java
public class ElasticsearchAutoComplete {
    private final RestHighLevelClient client;

    public void index(String sentence, int weight) {
        IndexRequest request = new IndexRequest("autocomplete")
            .source(Map.of(
                "sentence", sentence,
                "weight", weight,
                "timestamp", System.currentTimeMillis()
            ));

        client.index(request, RequestOptions.DEFAULT);
    }

    public List<String> suggest(String query, int size) {
        SearchRequest searchRequest = new SearchRequest("autocomplete");

        BoolQueryBuilder boolQuery = QueryBuilders.boolQuery()
            .should(QueryBuilders.matchQuery("sentence.prefix", query).boost(3.0f))
            .should(QueryBuilders.matchQuery("sentence.ngram", query).boost(1.0f));

        searchRequest.source()
            .query(boolQuery)
            .sort("weight", SortOrder.DESC)
            .sort("_score", SortOrder.DESC)
            .size(size);

        SearchResponse response = client.search(searchRequest, RequestOptions.DEFAULT);

        return Arrays.stream(response.getHits().getHits())
            .map(hit -> hit.getSourceAsMap().get("sentence").toString())
            .collect(Collectors.toList());
    }

    public void updateWeight(String sentence, int newWeight) {
        // Script를 사용한 atomic update
        UpdateRequest request = new UpdateRequest("autocomplete", docId)
            .script(new Script(
                ScriptType.INLINE,
                "painless",
                "ctx._source.weight = params.weight",
                Map.of("weight", newWeight)
            ));

        client.update(request, RequestOptions.DEFAULT);
    }
}
```

**장점:**
- ✅ 프로덕션 검증된 시스템
- ✅ 분산/고가용성 기본 제공
- ✅ Scoring/Ranking 엔진 내장
- ✅ N-gram 자동 처리
- ✅ 운영 도구 풍부 (Kibana 등)

**단점:**
- ❌ 추가 인프라 필요 (ES 클러스터)
- ❌ 리소스 사용량 높음
- ❌ Near-real-time (완전한 실시간 아님)

**적용 시나리오:**
- 중대형 서비스
- 이미 ES 사용 중인 경우
- 빠른 구현 필요

---

### 패턴 4: Hybrid (Local Cache + Central Store) (추천 ⭐⭐⭐⭐)

**핵심 아이디어**: 읽기는 로컬, 쓰기는 중앙 저장소 + 이벤트 전파

```
Architecture:

┌─────────────────────────────────────────────────────┐
│                  Kafka (Event Bus)                  │
└───────────┬─────────────────────────┬───────────────┘
            │                         │
            ↓                         ↓
    ┌──────────────┐          ┌──────────────┐
    │  Server 1    │          │  Server 2    │
    │ ┌──────────┐ │          │ ┌──────────┐ │
    │ │Local Trie│ │          │ │Local Trie│ │ ← 각자 전체 복사본
    │ └──────────┘ │          │ └──────────┘ │
    └──────────────┘          └──────────────┘
            ↓                         ↓
    ┌───────────────────────────────────────┐
    │     PostgreSQL (Source of Truth)      │
    │                                        │
    │  Table: sentences                      │
    │  ┌──────────────────────────────────┐ │
    │  │id | sentence    | weight | ...   │ │
    │  │ 1 | hello world | 100    | ...   │ │
    │  └──────────────────────────────────┘ │
    └────────────────────────────────────────┘

Data Flow:

1. Write:
   Client → Server → DB → Kafka Event → All Servers Update Local Trie

2. Read:
   Client → Server → Local Trie (In-Memory)
```

#### 구현 상세

**HybridAutoCompleteService.java**
```java
@Service
public class HybridAutoCompleteService {
    private final OptimizedTrie localTrie;
    private final SentenceRepository db;
    private final KafkaTemplate<String, SentenceEvent> kafka;

    // ========================================
    // 초기화 (서버 시작 시)
    // ========================================
    @PostConstruct
    public void initialize() {
        log.info("Loading data from DB to local Trie...");

        // DB에서 모든 데이터 로드 (Batch)
        db.streamAll().forEach(sentence -> {
            localTrie.insert(sentence.getText(), sentence.getWeight());
        });

        log.info("Trie initialized with {} entries", db.count());
    }

    // ========================================
    // Write Path (Strong Consistency)
    // ========================================
    @Transactional
    public void insert(String sentence, int weight) {
        // 1. DB에 저장 (Source of Truth)
        Sentence entity = db.save(new Sentence(sentence, weight));

        // 2. 로컬 Trie 업데이트
        localTrie.insert(sentence, weight);

        // 3. Kafka 이벤트 발행 (다른 서버들에게 전파)
        SentenceEvent event = new SentenceEvent(
            SentenceEvent.Type.INSERT,
            sentence,
            weight
        );
        kafka.send("autocomplete-events", event);
    }

    @Transactional
    public void increaseWeight(String sentence) {
        // 1. DB 업데이트
        Sentence entity = db.findBySentence(sentence)
            .orElseThrow();
        entity.setWeight(entity.getWeight() + 1);
        db.save(entity);

        // 2. 로컬 Trie 업데이트
        localTrie.increaseWeight(sentence);

        // 3. Kafka 이벤트
        SentenceEvent event = new SentenceEvent(
            SentenceEvent.Type.INCREASE_WEIGHT,
            sentence,
            entity.getWeight()
        );
        kafka.send("autocomplete-events", event);
    }

    // ========================================
    // Read Path (Zero Latency)
    // ========================================
    public List<String> suggest(String prefix) {
        // 로컬 Trie에서 바로 조회 (No I/O)
        return localTrie.suggest(prefix);
    }

    // ========================================
    // Kafka Consumer (이벤트 수신)
    // ========================================
    @KafkaListener(topics = "autocomplete-events")
    public void handleEvent(SentenceEvent event) {
        switch (event.getType()) {
            case INSERT:
                localTrie.insert(event.getSentence(), event.getWeight());
                break;
            case INCREASE_WEIGHT:
                localTrie.increaseWeight(event.getSentence());
                break;
            case DELETE:
                // Implement delete logic
                break;
        }
    }
}
```

**장점:**
- ✅ 읽기 성능 최고 (In-memory, no network)
- ✅ 강한 일관성 (DB가 Source of Truth)
- ✅ 장애 복구 (DB에서 재구성)
- ✅ 확장 가능 (서버 추가 가능)

**단점:**
- ❌ 메모리 사용량 높음 (각 서버가 전체 복사본)
- ❌ 이벤트 전파 지연 (Eventual Consistency)
- ❌ Cold start 느림 (DB → Trie 로딩)

**최적화:**
```java
// 1. Incremental Loading (점진적 로딩)
@PostConstruct
public void initialize() {
    // Hot data만 먼저 로드
    db.findTop100KByWeightDesc().forEach(s -> {
        localTrie.insert(s.getText(), s.getWeight());
    });

    // 나머지는 백그라운드에서 로드
    CompletableFuture.runAsync(() -> {
        db.streamRest().forEach(s -> {
            localTrie.insert(s.getText(), s.getWeight());
        });
    });
}

// 2. Snapshot 기반 로딩 (Binary format)
public void saveSnapshot() {
    try (ObjectOutputStream oos = new ObjectOutputStream(
        new FileOutputStream("trie-snapshot.bin"))) {
        oos.writeObject(localTrie.serialize());
    }
}

@PostConstruct
public void loadSnapshot() {
    // Binary snapshot 로드 (훨씬 빠름)
    try (ObjectInputStream ois = new ObjectInputStream(
        new FileInputStream("trie-snapshot.bin"))) {
        localTrie.deserialize(ois.readObject());
    }
}
```

---

### 패턴 5: CRDT (Conflict-free Replicated Data Type)

**핵심 아이디어**: 분산 환경에서 충돌 없이 병합 가능한 자료구조

```java
public class CRDTTrie {
    // Vector Clock for causality
    private final Map<String, Long> vectorClock;

    // Node with version
    private static class VersionedNode {
        final Map<Character, String> children;
        final long version;
        final String nodeId;

        // Merge two nodes
        VersionedNode merge(VersionedNode other) {
            if (this.version > other.version) return this;
            if (this.version < other.version) return other;

            // Same version: merge children
            Map<Character, String> mergedChildren = new HashMap<>(this.children);
            mergedChildren.putAll(other.children);
            return new VersionedNode(mergedChildren, this.version, this.nodeId);
        }
    }

    // Replicate to other nodes
    public void replicate(String targetNode, Update update) {
        // Send update with vector clock
        client.send(targetNode, update, vectorClock);
    }

    // Receive update from other node
    public void receiveUpdate(Update update, Map<String, Long> remoteClock) {
        // Check causality
        if (isHappenedBefore(remoteClock, vectorClock)) {
            // Apply update
            applyUpdate(update);
            mergeClock(remoteClock);
        }
    }
}
```

**장점:**
- ✅ Strong Eventual Consistency
- ✅ Offline 작업 가능
- ✅ 네트워크 파티션 허용

**단점:**
- ❌ 구현 복잡도 매우 높음
- ❌ 메타데이터 오버헤드
- ❌ 특정 연산 제한

**적용 시나리오:**
- Edge computing
- Multi-region replication

---

### 패턴 6: Serverless + CDN Edge Cache

**핵심 아이디어**: CloudFront/CloudFlare를 통한 지역별 캐싱

```
Architecture:

User → CloudFront (Edge Cache) → Lambda (Compute) → DynamoDB (Data)
       └─ 1-60분 TTL 캐싱

CloudFront Cache Behavior:
  Query String: "prefix"
  Cache Key: "autocomplete?prefix=hel"
  TTL: 5분
```

```java
// Lambda Function
public class AutoCompleteLambda implements RequestHandler<APIGatewayProxyRequestEvent, APIGatewayProxyResponseEvent> {

    private final DynamoDbClient dynamoDB;
    private final OptimizedTrie trie;  // Lazy loaded

    @Override
    public APIGatewayProxyResponseEvent handleRequest(APIGatewayProxyRequestEvent event, Context context) {
        String prefix = event.getQueryStringParameters().get("prefix");

        // Lambda warm start → Trie는 메모리에 유지
        if (trie == null) {
            loadTrieFromDynamoDB();
        }

        List<String> results = trie.suggest(prefix);

        return new APIGatewayProxyResponseEvent()
            .withStatusCode(200)
            .withHeaders(Map.of(
                "Cache-Control", "public, max-age=300",  // 5분 캐싱
                "Content-Type", "application/json"
            ))
            .withBody(toJson(results));
    }
}
```

**장점:**
- ✅ 글로벌 저지연 (Edge 캐싱)
- ✅ 자동 확장
- ✅ 운영 부담 낮음

**단점:**
- ❌ Cold start 문제
- ❌ Lambda 메모리 제한
- ❌ 비용 예측 어려움

---

## 권장 아키텍처 선택 가이드

### 소규모 서비스 (QPS < 1K, 데이터 < 10GB)

**추천: 패턴 4 (Hybrid Local Cache)**

```
┌─────────────────────────────────────────┐
│  Spring Boot Server (2-3대)             │
│  ┌────────────┐                         │
│  │Local Trie  │ ← In-Memory (10GB)      │
│  └────────────┘                         │
│        ↕                                 │
│  ┌────────────┐                         │
│  │PostgreSQL  │ ← Source of Truth       │
│  └────────────┘                         │
└─────────────────────────────────────────┘

예상 비용: $500/월
응답 시간: p99 < 10ms
```

### 중규모 서비스 (QPS 1K-10K, 데이터 10-100GB)

**추천: 패턴 2 (Redis) + 패턴 4 (Hybrid)**

```
┌──────────────┐  ┌──────────────┐  ┌──────────────┐
│  Server 1    │  │  Server 2    │  │  Server 3    │
│ ┌──────────┐ │  │ ┌──────────┐ │  │ ┌──────────┐ │
│ │L1 Cache  │ │  │ │L1 Cache  │ │  │ │L1 Cache  │ │ ← Caffeine (1GB)
│ └─────┬────┘ │  │ └─────┬────┘ │  │ └─────┬────┘ │
└───────┼──────┘  └───────┼──────┘  └───────┼──────┘
        └─────────────────┼─────────────────┘
                          ↓
                  ┌──────────────┐
                  │Redis Cluster │ ← L2 Cache (100GB)
                  │  3M + 3R     │
                  └──────────────┘
                          ↓
                  ┌──────────────┐
                  │  PostgreSQL  │ ← Source of Truth
                  └──────────────┘

예상 비용: $2K-5K/월
응답 시간: p99 < 20ms
```

### 대규모 서비스 (QPS > 10K, 데이터 > 100GB)

**추천: 패턴 3 (Elasticsearch) OR 패턴 1 (Sharding)**

```
Option A: Elasticsearch

┌──────────────────────────────────────────┐
│     Elasticsearch Cluster                │
│  ┌──────┐  ┌──────┐  ┌──────┐           │
│  │Node 1│  │Node 2│  │Node 3│  ... x10  │
│  └──────┘  └──────┘  └──────┘           │
└──────────────────────────────────────────┘
          ↑
  ┌───────┴────────┐
  │ Application    │
  │ (Stateless)    │
  └────────────────┘

예상 비용: $10K-50K/월
응답 시간: p99 < 50ms
QPS: 50K+


Option B: Sharded Trie

┌────────────────────────────────────────┐
│         Consistent Hash Router         │
└─────┬────────┬────────┬────────┬───────┘
      ↓        ↓        ↓        ↓
  ┌──────┐┌──────┐┌──────┐┌──────┐
  │Shard1││Shard2││Shard3││Shard4│ ... x20
  └──────┘└──────┘└──────┘└──────┘
  Each: 5GB Trie in-memory

예상 비용: $15K-30K/월
응답 시간: p99 < 10ms
QPS: 100K+
```

---

## 구현 우선순위

### Phase 1: MVP (2주)
```
✅ PostgreSQL에 데이터 저장
✅ 단일 서버에서 Trie in-memory 운영
✅ 서버 재시작 시 DB에서 로딩
✅ 기본 Insert/Suggest API
```

### Phase 2: Scale Out (2주)
```
✅ Redis 도입 (L2 Cache)
✅ 로컬 캐시 추가 (Caffeine)
✅ 서버 2-3대로 확장
✅ Kafka로 이벤트 전파
```

### Phase 3: Enterprise (1개월)
```
✅ Elasticsearch 마이그레이션
   OR Sharding 구현
✅ Monitoring (Prometheus + Grafana)
✅ A/B Testing 인프라
✅ Multi-region deployment
```

---

## 결론

**단계별 전략:**

1. **시작**: Hybrid (Local Cache + PostgreSQL)
   - 빠르게 구현 가능
   - 운영 부담 낮음
   - QPS 5K까지 충분

2. **성장**: Redis + Local Cache
   - 메모리 한계 극복
   - 다중 서버 일관성 확보
   - QPS 20K까지 확장

3. **대규모**: Elasticsearch OR Sharding
   - 프로덕션 검증된 솔루션
   - 무제한 확장 가능
   - QPS 100K+ 처리

**핵심 원칙:**
- ✅ 읽기는 빠르게 (In-memory or Cache)
- ✅ 쓰기는 정확하게 (DB as Source of Truth)
- ✅ 단계적 확장 (Over-engineering 금지)
