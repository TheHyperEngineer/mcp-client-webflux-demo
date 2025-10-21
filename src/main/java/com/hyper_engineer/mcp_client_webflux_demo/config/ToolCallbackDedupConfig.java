package com.hyper_engineer.mcp_client_webflux_demo.config;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.resolution.ToolCallbackResolver;

@Configuration
public class ToolCallbackDedupConfig {

    @Bean
    public ToolCallbackResolver toolCallbackResolver(List<ToolCallbackProvider> providers) {
        Map<String, ToolCallback> unique = new LinkedHashMap<>();

        for (ToolCallbackProvider provider : providers) {
            Map<String, ToolCallback> callbacks = extractCallbacks(provider);
            if (callbacks == null) continue;
            for (Map.Entry<String, ToolCallback> e : callbacks.entrySet()) {
                String name = e.getKey();
                ToolCallback cb = e.getValue();
                if (!unique.containsKey(name)) {
                    unique.put(name, cb);
                } else {
                    int i = 1;
                    String alt;
                    do { alt = name + "_" + i++; } while (unique.containsKey(alt));
                    unique.put(alt, cb);
                }
            }
        }

        Map<String, ToolCallback> backing = Collections.unmodifiableMap(unique);

        InvocationHandler handler = (proxy, method, args) -> {
            String mname = method.getName();
            if ("resolve".equals(mname) && args != null && args.length == 1 && args[0] instanceof String) {
                return backing.get((String) args[0]); // may be null
            }
            if ("knownToolNames".equals(mname) && (args == null || args.length == 0)) {
                return backing.keySet();
            }
            if ("resolveToolCallback".equals(mname) && args != null && args.length == 1 && args[0] instanceof String) {
                return backing.get((String) args[0]);
            }
            if ("knownTools".equals(mname) && (args == null || args.length == 0)) {
                return backing.keySet();
            }
            Class<?> ret = method.getReturnType();
            if (Set.class.isAssignableFrom(ret)) return Collections.emptySet();
            return null;
        };

        Object proxy = Proxy.newProxyInstance(
                ToolCallbackResolver.class.getClassLoader(),
                new Class<?>[] { ToolCallbackResolver.class },
                handler);

        return (ToolCallbackResolver) proxy;
    }

    @SuppressWarnings("unchecked")
    private Map<String, ToolCallback> extractCallbacks(ToolCallbackProvider provider) {
        String[] candidateMethods = new String[] { "getToolCallbacks", "toolCallbacks", "callbacks", "getCallbacks", "provideToolCallbacks" };
        for (String mname : candidateMethods) {
            try {
                Method m = provider.getClass().getMethod(mname);
                Object res = m.invoke(provider);
                if (res instanceof Map) {
                    return (Map<String, ToolCallback>) res;
                }
            } catch (NoSuchMethodException ignored) {
            } catch (Exception ex) {
                // continue
            }
        }
        return Map.of();
    }
}