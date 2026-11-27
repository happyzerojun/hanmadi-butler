package com.hanmadi.butler.mcp;

import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** @Tool 메서드를 MCP 서버 도구로 등록한다. */
@Configuration
public class McpConfig {

    @Bean
    public ToolCallbackProvider butlerTools(ButlerMcpTools tools) {
        return MethodToolCallbackProvider.builder().toolObjects(tools).build();
    }
}
