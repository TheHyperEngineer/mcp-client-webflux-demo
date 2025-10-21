package com.hyper_engineer.mcp_client_webflux_demo.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;

@Component
public class McpProtocolToolInvoker {

    private static final Logger log = LoggerFactory.getLogger(McpProtocolToolInvoker.class);

    private final ApplicationContext ctx;
    private final Object invocationTarget;

    public McpProtocolToolInvoker(ApplicationContext ctx) {
        this.ctx = ctx;
        this.invocationTarget = resolveInvocationTarget();
        if (this.invocationTarget == null) {
            log.error("No MCP invocation target found; tool invocation will fail until a client/transport is available.");
        } else {
            log.info("MCP invocation target resolved: {}", this.invocationTarget.getClass().getName());
        }
    }

    public Mono<Map<String, Object>> invokeTool(String toolName, Map<String, Object> parameters) {
        Map<String, Object> safeParams = parameters == null ? Map.of() : parameters;
        if (invocationTarget == null) {
            return Mono.just(Map.of("success", false, "error", "no-invocation-target"));
        }

        try {
            String targetClass = invocationTarget.getClass().getName();
            if (targetClass.contains("NamedClientMcpTransport")) {
                Object inner = extractInnerClientAggressive(invocationTarget);
                if (inner != null) {
                    log.info("Using extracted inner client from NamedClientMcpTransport: {}", inner.getClass().getName());
                    return tryInvokeOnTarget(inner, toolName, safeParams);
                } else {
                    log.info("No inner client found inside NamedClientMcpTransport; will attempt transport-level request/call methods on transport itself.");
                }
            }

            return tryInvokeOnTarget(invocationTarget, toolName, safeParams);
        } catch (Exception ex) {
            log.error("Error while invoking tool", ex);
            return Mono.just(Map.of("success", false, "error", ex.getMessage()));
        }
    }

    // ---------- NEW: resolveInvocationTarget implementation ----------
    private Object resolveInvocationTarget() {
        // 1) Prefer any known transport list entries (mcpHttpClientTransports etc.)
        for (String beanName : ctx.getBeanDefinitionNames()) {
            try {
                Object bean = ctx.getBean(beanName);
                if (bean instanceof List) {
                    for (Object item : (List<?>) bean) {
                        if (item == null) continue;
                        String cn = item.getClass().getName();
                        if (cn.contains("NamedClientMcpTransport") || cn.toLowerCase().contains("mcptransport") || cn.toLowerCase().contains("namedclient")) {
                            log.info("Found MCP transport element '{}' of type {}", beanName, item.getClass().getName());
                            Object inner = extractInnerClientIfPresent(item);
                            return inner == null ? item : inner;
                        }
                    }
                }
            } catch (Exception ignored) {}
        }

        // 2) Try to find any direct bean that looks like a client (but avoid app/spring infra)
        for (String beanName : ctx.getBeanDefinitionNames()) {
            try {
                Object bean = ctx.getBean(beanName);
                String cn = bean.getClass().getName().toLowerCase();
                if (cn.contains("mcpasyncclient") || cn.contains("mcpclient") || cn.contains("mcp")) {
                    if (!cn.startsWith("com.hyper_engineer") && !cn.startsWith("org.springframework")) {
                        log.info("Selecting direct MCP-like bean '{}' type {}", beanName, bean.getClass().getName());
                        return bean;
                    }
                }
            } catch (Exception ignored) {}
        }

        // 3) Inspect providers/wrappers for getClients/getClient(s)
        for (String beanName : ctx.getBeanDefinitionNames()) {
            try {
                Object bean = ctx.getBean(beanName);
                try {
                    Method m = bean.getClass().getMethod("getClients");
                    Object v = m.invoke(bean);
                    if (v instanceof Collection) {
                        for (Object item : (Collection<?>) v) {
                            if (item == null) continue;
                            String cn = item.getClass().getName().toLowerCase();
                            if (cn.contains("mcp") || cn.contains("namedclient") || cn.contains("mcpasync")) {
                                log.info("Found MCP client inside provider bean '{}' via getClients() -> {}", beanName, item.getClass().getName());
                                return item;
                            }
                        }
                    }
                } catch (NoSuchMethodException ignore) { /* not a provider */ }
            } catch (Exception ignored) {}
        }

        log.warn("No MCP-like invocation target found by resolver.");
        return null;
    }
    // ----------------------------------------------------------------

    private Object extractInnerClientIfPresent(Object transport) {
        // Try common getters: getClient, getDelegate, getInner, getTransport
        String[] getters = new String[] { "getClient", "getDelegate", "getInner", "getTransport", "client", "delegate", "inner", "transport" };
        for (String g : getters) {
            try {
                Method m = transport.getClass().getMethod(g);
                Object val = m.invoke(transport);
                if (isMcpLike(val)) {
                    log.info("Extracted inner MCP client via {} -> {}", g, val.getClass().getName());
                    return val;
                }
                // if val exposes request/call, treat as invocation target
                if (val != null) {
                    for (Method mm : val.getClass().getMethods()) {
                        if (mm.getName().equals("request") || mm.getName().startsWith("call")) {
                            log.info("Using extracted inner object via {} as invocation target: {}", g, val.getClass().getName());
                            return val;
                        }
                    }
                }
            } catch (NoSuchMethodException ignored) { /* not present */ }
            catch (Exception ex) { log.debug("Getter extraction {} failed: {}", g, ex.toString()); }
        }

        // Inspect declared fields (including private)
        for (Field f : transport.getClass().getDeclaredFields()) {
            try {
                f.setAccessible(true);
                Object val = f.get(transport);
                if (isMcpLike(val)) {
                    log.info("Extracted inner field '{}' of type {}", f.getName(), val.getClass().getName());
                    return val;
                }
            } catch (Exception ignored) {}
        }

        // Try provider-style getClients/getClientList
        try {
            Method m = transport.getClass().getMethod("getClients");
            Object v = m.invoke(transport);
            if (v instanceof Collection) {
                for (Object item : (Collection<?>) v) if (isMcpLike(item)) return item;
            }
        } catch (NoSuchMethodException ignored) {} catch (Exception ex) { log.debug("getClients failed: {}", ex.toString()); }

        return null;
    }

    private Object extractInnerClientAggressive(Object transport) {
        // Reuse extractInnerClientIfPresent plus an aggressive field probe
        Object r = extractInnerClientIfPresent(transport);
        if (r != null) return r;

        // Aggressive: inspect nested fields one level deep
        for (Field f : transport.getClass().getDeclaredFields()) {
            try {
                f.setAccessible(true);
                Object val = f.get(transport);
                if (val == null) continue;
                for (Field nf : val.getClass().getDeclaredFields()) {
                    try {
                        nf.setAccessible(true);
                        Object nv = nf.get(val);
                        if (isMcpLike(nv)) {
                            log.info("Aggressively extracted nested inner field '{}'->'{}' type {}", f.getName(), nf.getName(), nv.getClass().getName());
                            return nv;
                        }
                    } catch (Exception ignored) {}
                }
            } catch (Exception ignored) {}
        }
        return null;
    }

    private boolean isMcpLike(Object o) {
        if (o == null) return false;
        String cn = o.getClass().getName().toLowerCase();
        return cn.contains("mcp") || cn.contains("mcpasync") || cn.contains("mcpclient") || cn.contains("namedclient");
    }

    private Mono<Map<String, Object>> tryInvokeOnTarget(Object target, String toolName, Map<String, Object> safeParams) {
        // Candidate two-arg methods
        String[] twoArgCandidates = new String[]{"callTool", "invokeTool", "toolCall", "toolInvoke", "call", "request", "send", "execute", "exchange"};
        for (String mname : twoArgCandidates) {
            Method m = findMethod(target.getClass(), mname, String.class, Map.class);
            if (m != null) {
                log.info("Invoking method '{}' on {}", mname, target.getClass().getName());
                try {
                    Object raw;
                    if ("request".equals(mname) || "execute".equals(mname) || "exchange".equals(mname) || "send".equals(mname)) {
                        raw = m.invoke(target, "tools/call", Map.of("name", toolName, "input", safeParams));
                    } else {
                        raw = m.invoke(target, toolName, safeParams);
                    }
                    return adaptRawResult(raw, toolName);
                } catch (Exception e) {
                    log.warn("Invocation of {} failed: {}", mname, e.toString());
                }
            }
        }

        // Single-arg Map methods
        for (Method m : target.getClass().getMethods()) {
            if (m.getParameterCount() == 1 && Map.class.isAssignableFrom(m.getParameterTypes()[0])) {
                try {
                    log.info("Trying single-arg Map method '{}' on {}", m.getName(), target.getClass().getName());
                    Object raw = m.invoke(target, Map.of("name", toolName, "input", safeParams));
                    return adaptRawResult(raw, toolName);
                } catch (Exception ignored) {}
            }
        }

        // Generic (String,Map) fallbacks
        for (Method m : target.getClass().getMethods()) {
            Class<?>[] pts = m.getParameterTypes();
            if (pts.length == 2 && pts[0] == String.class && Map.class.isAssignableFrom(pts[1])) {
                try {
                    log.info("Trying generic (String,Map) method '{}' on {}", m.getName(), target.getClass().getName());
                    Object raw = m.invoke(target, "tools/call", Map.of("name", toolName, "input", safeParams));
                    return adaptRawResult(raw, toolName);
                } catch (Exception ignored) {}
            }
        }

        String msg = "No supported invocation method found on invocation target: " + target.getClass().getName();
        log.error(msg);
        return Mono.just(Map.of("success", false, "error", msg));
    }

    private Method findMethod(Class<?> cls, String name, Class<?> p0, Class<?> p1) {
        for (Method m : cls.getMethods()) {
            if (!m.getName().equals(name)) continue;
            Class<?>[] pts = m.getParameterTypes();
            if (pts.length == 2 && p0.isAssignableFrom(pts[0]) && p1.isAssignableFrom(pts[1])) return m;
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private Mono<Map<String, Object>> adaptRawResult(Object raw, String toolName) {
        if (raw == null) return Mono.just(Map.of("result", "no-content"));
        if (raw instanceof Mono) {
            return ((Mono<?>) raw).timeout(Duration.ofSeconds(30)).flatMap(o -> Mono.just(convertToMapOrMerged(o))).onErrorResume(ex -> Mono.just(Map.of("error", ex.getMessage())));
        }
        if (raw instanceof Flux) {
            return ((Flux<?>) raw).collectList().timeout(Duration.ofSeconds(60)).map(this::mergeFluxElements).onErrorResume(ex -> Mono.just(Map.of("error", ex.getMessage())));
        }
        if (raw instanceof CompletableFuture) {
            return Mono.fromFuture((CompletableFuture<?>) raw).map(this::convertToMapOrMerged).onErrorResume(ex -> Mono.just(Map.of("error", ex.getMessage())));
        }
        return Mono.fromCallable(() -> convertToMapOrMerged(raw)).timeout(Duration.ofSeconds(30)).onErrorResume(ex -> Mono.just(Map.of("error", ex.getMessage())));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> convertToMapOrMerged(Object o) {
        if (o == null) return Map.of();
        if (o instanceof Map) return (Map<String, Object>) o;
        if (o instanceof List) return mergeFluxElements((List<?>) o);

        Map<String, Object> out = new HashMap<>();
        try {
            for (Method m : o.getClass().getMethods()) {
                if (m.getParameterCount() == 0 && m.getName().startsWith("get")) {
                    try {
                        Object v = m.invoke(o);
                        String key = m.getName().substring(3);
                        if (!key.isEmpty()) {
                            key = Character.toLowerCase(key.charAt(0)) + key.substring(1);
                            out.put(key, v);
                        }
                    } catch (Exception ignored) {}
                }
            }
        } catch (Exception ignored) {}
        if (!out.isEmpty()) return out;
        return Map.of("result", o.toString());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> mergeFluxElements(List<?> elements) {
        if (elements == null || elements.isEmpty()) return Map.of();
        boolean allMaps = elements.stream().allMatch(e -> e instanceof Map);
        if (allMaps) {
            Map<String, Object> merged = new LinkedHashMap<>();
            for (Object e : elements) merged.putAll((Map<String, Object>) e);
            return merged;
        }
        Map<String, Object> merged = new LinkedHashMap<>();
        for (Object e : elements) merged.putAll(convertToMapOrMerged(e));
        if (!merged.isEmpty()) return merged;
        return Map.of("items", elements);
    }
}