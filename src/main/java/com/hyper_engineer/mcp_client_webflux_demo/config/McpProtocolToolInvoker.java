package com.hyper_engineer.mcp_client_webflux_demo.config;

import reactor.core.publisher.Mono;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Minimal stub implementation so your controller compiles and endpoints return something.
 * Replace with your real MCP adapter later.
 */
@Component
public class McpProtocolToolInvoker {

    /**
     * Invoke a named tool. This stub returns a simple echo map with the provided params.
     */
    public Mono<Map<String, Object>> invokeTool(String toolName, Map<String, Object> params) {
        return Mono.just(Map.of(
                "toolName", toolName,
                "echoParams", params,
                "invoked", true
        ));
    }
}