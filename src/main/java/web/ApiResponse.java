package web;

import java.util.List;

public record ApiResponse(
        boolean success,
        String query,
        List<String> data,
        String executeTime,
        String error
) {
    public static ApiResponse ok(String query, List<String> data, String executeTime) {
        return new ApiResponse(true, query, data, executeTime, null);
    }

    public static ApiResponse ok(String query, String executeTime) {
        return new ApiResponse(true, query, null, executeTime, null);
    }

    public static ApiResponse error(String error) {
        return new ApiResponse(false, null, null, null, error);
    }

    public String toJson() {
        StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"success\":").append(success);

        if (query != null) {
            sb.append(",\"query\":\"").append(escapeJson(query)).append("\"");
        }

        if (data != null) {
            sb.append(",\"data\":[");
            for (int i = 0; i < data.size(); i++) {
                if (i > 0) sb.append(",");
                sb.append("\"").append(escapeJson(data.get(i))).append("\"");
            }
            sb.append("]");
        }

        if (executeTime != null) {
            sb.append(",\"executeTime\":\"").append(executeTime).append("\"");
        }

        if (error != null) {
            sb.append(",\"error\":\"").append(escapeJson(error)).append("\"");
        }

        sb.append("}");
        return sb.toString();
    }

    private static String escapeJson(String value) {
        return value.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }
}
