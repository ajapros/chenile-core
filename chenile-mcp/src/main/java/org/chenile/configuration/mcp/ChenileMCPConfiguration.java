package org.chenile.configuration.mcp;


import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.json.jackson.JacksonMcpJsonMapper;
import io.modelcontextprotocol.server.transport.WebMvcStreamableServerTransportProvider;
import org.chenile.core.context.ContextContainer;
import org.chenile.core.entrypoint.ChenileEntryPoint;
import org.chenile.core.model.ChenileConfiguration;
import org.chenile.mcp.init.ChenileMCPInitializer;
import org.chenile.mcp.model.ChenilePolymorphProvider;
import org.chenile.mcp.transport.ChenileMcpHeaderExtractor;
import org.springframework.ai.mcp.server.common.autoconfigure.properties.McpServerStreamableHttpProperties;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.core.annotation.Order;

import java.util.Map;


@Configuration
public class ChenileMCPConfiguration {

    @Value("${chenile.mcp.enabled:true}") private boolean mcpEnabled;

    @Bean
    @DependsOn("httpAnnotationChenileServiceInitializer")
    public ChenileMCPInitializer chenileMCPInitializer(ChenileConfiguration chenileConfiguration,
                                                       Map<String, ChenilePolymorphProvider> polymorphProviderMap,
                                                       ChenileEntryPoint chenileEntryPoint,
                                                       ContextContainer contextContainer){
        return new ChenileMCPInitializer(mcpEnabled,chenileConfiguration,polymorphProviderMap,
                chenileEntryPoint,contextContainer);
    }

    @Bean
    public ChenileMcpHeaderExtractor chenileMcpHeaderExtractor() {
        return new ChenileMcpHeaderExtractor();
    }

    /**
     * Installs the Streamable HTTP WebMVC transport with {@link ChenileMcpHeaderExtractor}, so that the caller's
     * tenant, trajectory and authorization headers reach the Chenile exchange. It is built exactly as Spring AI's
     * own auto-configuration builds it, which backs off because this bean exists.
     */
    @Configuration
    @ConditionalOnClass(name = "io.modelcontextprotocol.server.transport.WebMvcStreamableServerTransportProvider")
    @ConditionalOnProperty(prefix = "spring.ai.mcp.server", name = "protocol", havingValue = "STREAMABLE")
    static class StreamableTransportConfiguration {
        @Bean
        public WebMvcStreamableServerTransportProvider webMvcStreamableServerTransportProvider(
                @Qualifier("mcpServerObjectMapper") ObjectMapper objectMapper,
                McpServerStreamableHttpProperties serverProperties,
                ChenileMcpHeaderExtractor chenileMcpHeaderExtractor) {
            return WebMvcStreamableServerTransportProvider.builder()
                    .jsonMapper(new JacksonMcpJsonMapper(objectMapper))
                    .mcpEndpoint(serverProperties.getMcpEndpoint())
                    .keepAliveInterval(serverProperties.getKeepAliveInterval())
                    .disallowDelete(serverProperties.isDisallowDelete())
                    .contextExtractor(chenileMcpHeaderExtractor)
                    .build();
        }
    }
}
