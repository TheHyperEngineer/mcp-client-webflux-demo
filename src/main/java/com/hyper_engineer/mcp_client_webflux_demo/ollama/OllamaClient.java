package com.hyper_engineer.mcp_client_webflux_demo.ollama;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

@Component
public class OllamaClient {

    private final WebClient client;
    private final ObjectMapper mapper = new ObjectMapper();

    public OllamaClient(@Qualifier("ollama") WebClient ollamaWebClient) {
        this.client = ollamaWebClient;
    }

    public Mono<String> chat(Map<String, Object> payload) {
        Flux<String> ndjsonLines = client.post()
                .uri("/api/chat")
                .bodyValue(payload)
                .retrieve()
                .bodyToFlux(String.class);

        AtomicReference<StringBuilder> sbRef = new AtomicReference<>(new StringBuilder());

        return ndjsonLines
                .map(String::trim)
                .filter(line -> !line.isEmpty())
                .flatMap(line -> {
                    try {
                        Map<?, ?> json = mapper.readValue(line, Map.class);
                        return Mono.just(json);
                    } catch (JsonProcessingException e) {
                        return Mono.empty();
                    }
                })
                .handle((obj, sink) -> {
                    Object messageObj = null;
                    if (obj.containsKey("message")) {
                        messageObj = obj.get("message");
                        if (messageObj instanceof Map) {
                            Object content = ((Map<?, ?>) messageObj).get("content");
                            if (content != null) sink.next(content.toString());
                        }
                    } else if (obj.containsKey("content")) {
                        sink.next(obj.get("content").toString());
                    } else if (obj.containsKey("text")) {
                        sink.next(obj.get("text").toString());
                    } else if (obj.containsKey("choices")) {
                        Object choices = obj.get("choices");
                        if (choices instanceof Iterable) {
                            for (Object choice : (Iterable<?>) choices) {
                                if (choice instanceof Map) {
                                    Object msg = ((Map<?, ?>) choice).get("message");
                                    if (msg instanceof Map) {
                                        Object c = ((Map<?, ?>) msg).get("content");
                                        if (c != null) sink.next(c.toString());
                                    } else if (((Map<?, ?>) choice).get("content") != null) {
                                        sink.next(((Map<?, ?>) choice).get("content").toString());
                                    }
                                }
                            }
                        }
                    }
                })
                .collectList()
                .map(parts -> {
                    StringBuilder sb = new StringBuilder();
                    for (Object p : parts) {
                        sb.append(p.toString());
                        if (!p.toString().endsWith("\n")) sb.append(" ");
                    }
                    return sb.toString().trim();
                })
                .defaultIfEmpty("");
    }
}