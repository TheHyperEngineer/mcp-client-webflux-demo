package com.hyper_engineer.mcp_client_webflux_demo.ollama;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.Map;

@Component
public class OllamaClient {

    private final ChatClient chatClient;

    public OllamaClient(ChatClient.Builder chatClientBuilder) {
        // Build a chat client configured from the application's ChatClient.Builder auto-configured beans.
        this.chatClient = chatClientBuilder.build();
    }

    /**
     * Send a simple user message built from the provided payload.
     * Expects payload to contain "messages" or "model"; we only use the text content here.
     * Returns Mono of the model content (plain text / markdown).
     */
    public Mono<String> chat(Map<String, Object> payload) {
        // Safely extract message text from payload
        Object messages = payload.get("messages");
        String userText = "";
        if (messages instanceof Object[] arr && arr.length > 0) {
            Object first = arr[0];
            if (first instanceof Map m && m.get("content") != null) {
                userText = String.valueOf(m.get("content"));
            }
        } else if (payload.get("prompt") != null) {
            userText = String.valueOf(payload.get("prompt"));
        }

        if (userText == null) userText = "";

        Prompt prompt = new Prompt(userText);
        return Mono.fromSupplier(() -> {
            ChatClient.CallResponseSpec res = chatClient.prompt(prompt).call();
            return res == null ? "" : res.content();
        });
    }
}