package org.chenile.mcp.test;

import org.chenile.core.model.ChenileServiceDefinition;
import org.chenile.core.model.OperationDefinition;
import org.chenile.core.polymorph.ChenilePolymorphProvider;
import org.chenile.core.polymorph.ChenilePolymorphVariant;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.lang.reflect.Type;
import java.util.List;
import java.util.Map;

@Configuration
public class TestMcpTestConfig {

    @Bean
    public TestMcpService mcpTestService() {
        return new TestMcpService();
    }

    @Bean
    public McpCountingInterceptor mcpCountingInterceptor() {
        return new McpCountingInterceptor();
    }

    @Bean
    public FooBodyTypeSelector fooBodyTypeSelector() {
        return new FooBodyTypeSelector();
    }

    /**
     * For event ID e1 we will need the payload to be {@link E1Payload}
     * For event ID e2 we will need the payload to be {@link E2Payload}
     * This is captured in the combination of fixed values and the types.
     * @return
     */
    @Bean
    public ChenilePolymorphProvider testPolymorphProvider() {
        return new ChenilePolymorphProvider() {
            @Override
            public List<ChenilePolymorphVariant> getVariants(ChenileServiceDefinition serviceDefinition,
                                                             OperationDefinition operationDefinition) {
                return List.of(
                        new ChenilePolymorphVariant(
                                variantName(operationDefinition, "e1"),
                                "Event e1 variant",
                                Map.<String, Type>of("eventPayload", E1Payload.class),
                                Map.of(),
                                Map.of("eventPayload", "Payload for event e1"),
                                Map.of("eventId", "e1")
                        ),
                        new ChenilePolymorphVariant(
                                variantName(operationDefinition, "e2"),
                                "Event e2 variant",
                                Map.of(),
                                Map.of("eventPayload", """
                                        {
                                          "type": "object",
                                          "properties": {
                                            "value": {
                                              "type": "string"
                                            }
                                          }
                                        }
                                        """),
                                Map.of("eventPayload", "Payload for event e2"),
                                Map.of("eventId", "e2")
                        )
                );
            }
        };
    }
}
