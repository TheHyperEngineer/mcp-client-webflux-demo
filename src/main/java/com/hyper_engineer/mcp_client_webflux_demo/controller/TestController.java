package com.hyper_engineer.mcp_client_webflux_demo.controller;

import com.hyper_engineer.mcp_client_webflux_demo.ollama.OllamaClient;
import com.hyper_engineer.mcp_client_webflux_demo.config.McpProtocolToolInvoker;
import com.hyper_engineer.mcp_client_webflux_demo.util.MarkdownHelper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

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

    @PostMapping("/ask")
    public Mono<Answer> ask(@RequestBody Question question) {
        log.info("Question from the user: {}", question.question());

        Map<String, Object> payload = new HashMap<>();
        payload.put("model", "mistral:latest");
        payload.put("messages", new Object[]{ Map.of("role", "user", "content", question.question()) });

        return ollamaClient.chat(payload)
                .map(content -> new Answer(MarkdownHelper.toHTML(content == null ? "" : content)))
                .doOnSuccess(a -> log.info("Returning answer for question"))
                .doOnError(ex -> log.warn("Ollama chat error: {}", ex.toString()))
                .onErrorResume(ex -> {
                    String fallback = "<p>Sorry, I could not get a response from the model: " + ex.getMessage() + "</p>";
                    return Mono.just(new Answer(fallback));
                });
    }

    /**
     * Invoke a named MCP tool using the MCP protocol adapter.
     * Example POST /test-tool/patientProfileWithDiseasesAndHistory
     * Body: { "parameters": { "patientId": "..." } }
     */
    @PostMapping("/test-tool/{toolName}")
    public Mono<Map<String, Object>> testTool(@PathVariable String toolName, @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> params = Map.of();
        if (body != null) {
            Object p = body.get("parameters");
            if (p instanceof Map) params = (Map<String, Object>) p;
            else if (!body.isEmpty()) params = body;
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

    public record Question(String question) {}
    public record Answer(String answer) {}
}