package br.com.llmcodereview.experiment.agent;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.LinkedHashMap;
import java.util.Map;
/** Only benchmark fields actually supplied at the selected context level. */
public final class AuthorizedEvidenceSources {
    private AuthorizedEvidenceSources() {}
    public static Map<String, String> from(JsonNode item, int context) {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("diff", item.path("diff_hunk").asText(""));
        if (context == 2 || context == 4 || context == 8)
            sources.put("issue", item.path("issue_title").asText("") + "\n" + item.path("issue_body").asText(""));
        if (context == 3 || context == 4 || context == 8)
            sources.put("pull_request", item.path("pr_title").asText("") + "\n" + item.path("pr_body").asText(""));
        if (context == 5 || context == 7 || context == 8) sources.put("before", item.path("snippet_before").asText(""));
        if (context == 6 || context == 7 || context == 8) sources.put("after", item.path("snippet_after").asText(""));
        return sources;
    }
}
