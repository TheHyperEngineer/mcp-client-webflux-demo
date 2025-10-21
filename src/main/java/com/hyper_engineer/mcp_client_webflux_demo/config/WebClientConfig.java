package com.hyper_engineer.mcp_client_webflux_demo.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.ExchangeStrategies;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;
import reactor.netty.tcp.TcpClient;

import java.time.Duration;

@Configuration
public class WebClientConfig {

    private static final Logger log = LoggerFactory.getLogger(WebClientConfig.class);

    @Bean
    @Qualifier("ollama")
    public WebClient ollamaWebClient(WebClient.Builder builder,
                                     @Value("${spring.ai.ollama.base-url:http://localhost:11434}") String ollamaBaseUrl) {
        log.info("Ollama baseUrl={}", ollamaBaseUrl);

        ExchangeStrategies strategies = ExchangeStrategies.builder()
                .codecs(cfg -> cfg.defaultCodecs().maxInMemorySize(16 * 1024 * 1024))
                .build();

        TcpClient tcp = TcpClient.create()
                .option(io.netty.channel.ChannelOption.CONNECT_TIMEOUT_MILLIS, 10_000)
                .doOnConnected(c -> c.addHandlerLast(new io.netty.handler.timeout.ReadTimeoutHandler(120))
                                     .addHandlerLast(new io.netty.handler.timeout.WriteTimeoutHandler(30)));

        HttpClient http = HttpClient.from(tcp);

        return builder
                .baseUrl(ollamaBaseUrl)
                .clientConnector(new org.springframework.http.client.reactive.ReactorClientHttpConnector(http))
                .exchangeStrategies(strategies)
                .build();
    }

    @Bean
    @Qualifier("mcp")
    public WebClient mcpWebClient(WebClient.Builder builder,
                                  @Value("${spring.ai.mcp.client.sse.connections.medical-mcp-server-webflux.url:http://localhost:8181}") String mcpBaseUrl) {
        log.info("MCP baseUrl={}", mcpBaseUrl);
        return builder
                .baseUrl(mcpBaseUrl)
                .build();
    }
}