package com.hyper_engineer.mcp_client_webflux_demo.controller;

import com.hyper_engineer.mcp_client_webflux_demo.config.McpProtocolToolInvoker;
import com.hyper_engineer.mcp_client_webflux_demo.ollama.OllamaClient;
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
@RequestMapping("/chat")
public class ChatController {

    private final OllamaClient ollamaClient;
    private final McpProtocolToolInvoker toolInvoker;

    public ChatController(OllamaClient ollamaClient, McpProtocolToolInvoker toolInvoker) {
        this.ollamaClient = ollamaClient;
        this.toolInvoker = toolInvoker;
    }

    /**
     * Backward-compatible GET endpoint used by the simple frontend.
     * Example: GET /chat?query=Hello
     * Returns plain text (model content, unmodified). If you prefer HTML/Markdown rendering on the client,
     * use the POST /chat endpoint which returns JSON with HTML rendered from Markdown.
     */
    @GetMapping(produces = MediaType.TEXT_PLAIN_VALUE)
    public Mono<String> getChat(@RequestParam("query") String query) {
        log.info("GET /chat called with query (len={}): {}", query == null ? 0 : query.length(), sanitizePreview(query));
        var payload = new HashMap<String, Object>();
        payload.put("model", "mistral:latest");
        payload.put("messages", new Object[]{ Map.of("role", "user", "content", query) });

        return ollamaClient.chat(payload)
                .doOnNext(content -> log.debug("Model returned (len={}): {}", content == null ? 0 : content.length(), sanitizePreview(content)))
                .doOnError(ex -> log.warn("Ollama chat error (GET): {}", ex.toString()))
                .onErrorReturn("Sorry, I could not get a response from the model.");
    }

    /**
     * Preferred POST endpoint for richer clients.
     * Accepts: { "question": "..." }
     * Returns: { "answer": "<html rendered from markdown>" }
     */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<Answer> postChat(@RequestBody Question question) {
        String qText = question == null ? "" : question.question();
        log.info("POST /chat called with question (len={}): {}", qText == null ? 0 : qText.length(), sanitizePreview(qText));

        Map<String, Object> payload = new HashMap<>();
        payload.put("model", "mistral:latest");
        payload.put("messages", new Object[]{ Map.of("role", "user", "content", qText) });

        return ollamaClient.chat(payload)
                .map(content -> {
                    String md = content == null ? "" : content;
                    String html = MarkdownHelper.toHTML(md);
                    log.debug("Converted Markdown to HTML (len={}): {}", html.length(), sanitizePreview(html));
                    return new Answer(html);
                })
                .doOnSuccess(a -> log.info("Returning HTML answer for question (len={})", a.answer() == null ? 0 : a.answer().length()))
                .doOnError(ex -> log.warn("Ollama chat error (POST): {}", ex.toString()))
                .onErrorResume(ex -> {
                    String fallback = "<p>Sorry, I could not get a response from the model: " + escapeHtml(ex.getMessage()) + "</p>";
                    return Mono.just(new Answer(fallback));
                });
    }

    /**
     * Tool-invocation API under the same /chat route.
     * Example: POST /chat/tool/{toolName} with body { "parameters": { ... } }
     * Returns a JSON map describing success or error and the invoker output.
     */
    @PostMapping(path = "/tool/{toolName}", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<Map<String, Object>> invokeTool(@PathVariable String toolName, @RequestBody(required = false) Map<String, Object> body) {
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

        log.info("POST /chat/tool/{} called with params: {}", toolName, sanitizePreview(params.toString()));
        return toolInvoker.invokeTool(toolName, params)
                .doOnNext(r -> log.debug("Tool invoker returned: {}", sanitizePreview(String.valueOf(r))))
                .map(result -> Map.of("success", true, "output", result))
                .defaultIfEmpty(Map.of("success", false, "error", "invoker returned empty Mono"))
                .onErrorResume(ex -> {
                    log.warn("Tool invocation failed for '{}': {}", toolName, ex.toString());
                    return Mono.just(Map.of("success", false, "error", ex.getMessage()));
                });
    }

    // Small helpers

    private static String sanitizePreview(String s) {
        if (s == null) return "";
        String oneLine = s.replaceAll("[\\r\\n]+", " ");
        return oneLine.length() <= 200 ? oneLine : oneLine.substring(0, 200) + "...";
    }

    private static String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#039;");
    }

    // DTOs

    public record Question(String question) {}
    public record Answer(String answer) {}
}