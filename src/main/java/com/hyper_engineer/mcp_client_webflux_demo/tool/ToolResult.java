package com.hyper_engineer.mcp_client_webflux_demo.tool;

public class ToolResult {
    private boolean success = true;
    private Object output;

    public ToolResult() {}

    public boolean isSuccess() { return success; }
    public void setSuccess(boolean success) { this.success = success; }

    public Object getOutput() { return output; }
    public void setOutput(Object output) { this.output = output; }
}