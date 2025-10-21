package com.hyper_engineer.mcp_client_webflux_demo.controller;

import com.hyper_engineer.mcp_client_webflux_demo.ollama.OllamaClient;
import com.hyper_engineer.mcp_client_webflux_demo.config.McpProtocolToolInvoker;
import com.hyper_engineer.mcp_client_webflux_demo.util.MarkdownHelper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@RestController
public class TestController {

    private final OllamaClient ollamaClient;
    private final McpProtocolToolInvoker toolInvoker;

    public TestController(OllamaClient ollamaClient, McpProtocolToolInvoker toolInvoker) {
        this.ollamaClient = ollamaClient;
        this.toolInvoker = toolInvoker;
    }

    /**
     * Accepts JSON { "question": "..." } and returns JSON { "answer": "<html...>" }.
     * The returned answer is HTML produced from Markdown (safe conversion done by MarkdownHelper).
     */
    @PostMapping(path = "/ask", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<Answer> ask(@RequestBody Question question) {
        log.info("Question from the user: {}", question.question());

        Map<String, Object> payload = new HashMap<>();
        payload.put("model", "mistral:latest");
        payload.put("messages", new Object[]{ Map.of("role", "user", "content", question.question()) });

        return ollamaClient.chat(payload)
                .map(content -> {
                    String md = content == null ? "" : content;
                    String html = MarkdownHelper.toHTML(md);
                    return new Answer(html);
                })
                .doOnSuccess(a -> log.info("Returning answer for question"))
                .doOnError(ex -> log.warn("Ollama chat error: {}", ex.toString()))
                .onErrorResume(ex -> {
                    String fallback = "<p>Sorry, I could not get a response from the model: " + escapeHtml(ex.getMessage()) + "</p>";
                    return Mono.just(new Answer(fallback));
                });
    }

    /**
     * Invoke a named MCP tool using the MCP protocol adapter.
     * Example: POST /test-tool/patientProfileWithDiseasesAndHistory
     * Body: { "parameters": { "patientId": "..." } }
     */
    @PostMapping(path = "/test-tool/{toolName}", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<Map<String, Object>> testTool(@PathVariable String toolName, @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> params = Collections.emptyMap();
        if (body != null && !body.isEmpty()) {
            Object p = body.get("parameters");
            if (p instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> cast = (Map<String, Object>) p;
                params = cast;
            } else {
                params = body;
            }
        }

        log.info("Invoking tool '{}' with params {}", toolName, params);

        return toolInvoker.invokeTool(toolName, params)
                .doOnNext(r -> log.info("Invoker returned (mapped): {}", r))
                .map(result -> Map.of("success", true, "output", result))
                .defaultIfEmpty(Map.of("success", false, "error", "invoker returned empty Mono"))
                .onErrorResume(ex -> {
                    log.warn("Tool invocation failed: {}", ex.toString());
                    return Mono.just(Map.of("success", false, "error", ex.getMessage()));
                });
    }

    // Simple HTML-escape for fallback messages
    private static String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#039;");
    }

    public record Question(String question) {}
    public record Answer(String answer) {}
}