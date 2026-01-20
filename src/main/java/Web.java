import com.sun.net.httpserver.HttpServer;
import ngram.NgramIndex;
import ngram.TokenizationConfig;
import trie.OptimizedTrie;
import web.ApiResponse;
import web.HandlerTemplate;
import web.TimeFormatUtil;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;

public class Web {

    public static final int MAX_RESULTS = 20;
    private static final OptimizedTrie optimizedTrie = new OptimizedTrie(MAX_RESULTS);
    private static final NgramIndex ngram = new NgramIndex(TokenizationConfig.koreanJamo(), MAX_RESULTS);

    public static void main(String[] args) throws IOException {
        var address = new InetSocketAddress("0.0.0.0", 8080);
        var httpServer = HttpServer.create(address, 0);

        httpServer.setExecutor(Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors()));

        httpServer.createContext("/suggest", HandlerTemplate.wrapTimed(Web::handleSuggest));
        httpServer.createContext("/insert", HandlerTemplate.wrapTimed(Web::handleInsert));

        System.out.println("서버 시작: http://localhost:8080");
        httpServer.start();
    }

    private static ApiResponse handleSuggest(
            com.sun.net.httpserver.HttpExchange exchange,
            Map<String, String> params,
            long startTime
    ) {
        String query = params.get("query");

        if (query == null || query.isEmpty()) {
            return ApiResponse.error("query parameter is required");
        }

        var trieFuture = CompletableFuture.supplyAsync(() -> optimizedTrie.suggest(query));
        var ngramFuture = CompletableFuture.supplyAsync(() -> ngram.search(query));

        List<String> trieResult = trieFuture.join();

        List<String> result;
        if (trieResult.size() == MAX_RESULTS) {
            result = trieResult;
        } else {
            List<String> ngramResult = ngramFuture.join();
            LinkedHashSet<String> set = new LinkedHashSet<>(trieResult);
            for (String s : ngramResult) {
                if (set.size() >= MAX_RESULTS) break;
                set.add(s);
            }
            result = new ArrayList<>(set);
        }

        String elapsed = TimeFormatUtil.formatElapsed(System.nanoTime() - startTime);
        return ApiResponse.ok(query, result, elapsed);
    }

    private static ApiResponse handleInsert(
            com.sun.net.httpserver.HttpExchange exchange,
            Map<String, String> params,
            long startTime
    ) {
        String query = params.get("query");

        if (query == null || query.isEmpty()) {
            return ApiResponse.error("query parameter is required");
        }

        int weight = ThreadLocalRandom.current().nextInt(1, 100);

        var trieFuture = CompletableFuture.runAsync(() -> optimizedTrie.insert(query, weight));
        var ngramFuture = CompletableFuture.runAsync(() -> ngram.insert(query, weight));
        CompletableFuture.allOf(trieFuture, ngramFuture).join();

        String elapsed = TimeFormatUtil.formatElapsed(System.nanoTime() - startTime);
        return ApiResponse.ok(query, elapsed);
    }
}
