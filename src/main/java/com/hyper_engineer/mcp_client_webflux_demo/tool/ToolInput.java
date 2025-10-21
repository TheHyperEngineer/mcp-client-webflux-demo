package com.hyper_engineer.mcp_client_webflux_demo.tool;

import java.util.Map;

public class ToolInput {
    private String toolName;
    private Map<String, Object> parameters;

    public ToolInput() {}

    public ToolInput(String toolName, Map<String, Object> parameters) {
        this.toolName = toolName;
        this.parameters = parameters;
    }

    public String getToolName() { return toolName; }
    public void setToolName(String toolName) { this.toolName = toolName; }

    public Map<String, Object> getParameters() { return parameters; }
    public void setParameters(Map<String, Object> parameters) { this.parameters = parameters; }
}