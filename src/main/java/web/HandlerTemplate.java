package web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.net.URLDecoder;

public abstract class HandlerTemplate {

    @FunctionalInterface
    public interface ApiHandler {
        ApiResponse handle(HttpExchange exchange, Map<String, String> params) throws Exception;
    }

    public static HttpHandler wrap(ApiHandler handler) {
        return exchange -> {
            ApiResponse response;
            try {
                var params = getQueryParams(exchange);
                long start = System.nanoTime();

                response = handler.handle(exchange, params);

                // 시간 측정이 안 된 경우 여기서 측정
                if (response.executeTime() == null) {
                    String elapsed = TimeFormatUtil.formatElapsed(System.nanoTime() - start);
                    response = new ApiResponse(
                            response.success(),
                            response.query(),
                            response.data(),
                            elapsed,
                            response.error()
                    );
                }
            } catch (Exception e) {
                e.printStackTrace();
                response = ApiResponse.error(e.getMessage());
            }

            sendJsonResponse(exchange, response);
        };
    }

    public static HttpHandler wrapTimed(TimedApiHandler handler) {
        return exchange -> {
            ApiResponse response;
            try {
                var params = getQueryParams(exchange);
                long start = System.nanoTime();

                response = handler.handle(exchange, params, start);

            } catch (Exception e) {
                e.printStackTrace();
                response = ApiResponse.error(e.getMessage());
            }

            sendJsonResponse(exchange, response);
        };
    }

    @FunctionalInterface
    public interface TimedApiHandler {
        ApiResponse handle(HttpExchange exchange, Map<String, String> params, long startTime) throws Exception;
    }

    private static void sendJsonResponse(HttpExchange exchange, ApiResponse response) throws IOException {
        int status = response.success() ? 200 : 400;
        byte[] body = response.toJson().getBytes(StandardCharsets.UTF_8);

        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(status, body.length);
        try (var os = exchange.getResponseBody()) {
            os.write(body);
        }
    }

    private static Map<String, String> getQueryParams(HttpExchange exchange) {
        Map<String, String> params = new HashMap<>();
        String query = exchange.getRequestURI().getQuery();

        if (query == null || query.isEmpty()) {
            return params;
        }

        for (String pair : query.split("&")) {
            String[] kv = pair.split("=", 2);
            params.put(
                    URLDecoder.decode(kv[0], StandardCharsets.UTF_8),
                    kv.length > 1 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : ""
            );
        }
        return params;
    }
}
