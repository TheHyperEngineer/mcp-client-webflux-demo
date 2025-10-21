package com.hyper_engineer.mcp_client_webflux_demo.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationContext;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
public class McpBeanDiagnostics {

    private static final Logger log = LoggerFactory.getLogger(McpBeanDiagnostics.class);
    private final ApplicationContext ctx;

    public McpBeanDiagnostics(ApplicationContext ctx) { this.ctx = ctx; }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        log.info("Listing candidate MCP-related beans:");
        for (String name : ctx.getBeanDefinitionNames()) {
            try {
                var bean = ctx.getBean(name);
                var cn = bean.getClass().getName().toLowerCase();
                if (cn.contains("mcp") || cn.contains("im.client") || cn.contains("mcpasync") || name.toLowerCase().contains("mcp")) {
                    log.info("  beanName='{}' type='{}'", name, bean.getClass().getName());
                }
            } catch (Exception e) {
                // ignore retrieval errors
            }
        }
    }
}