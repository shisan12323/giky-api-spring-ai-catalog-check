package example;

import java.time.Duration;
import java.util.regex.Pattern;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import org.springframework.ai.mcp.McpToolNamePrefixGenerator;
import org.springframework.ai.mcp.SyncMcpToolCallbackProvider;
import org.springframework.ai.tool.ToolCallback;
import tools.jackson.databind.json.JsonMapper;

public final class CatalogCheck {
    private static final Pattern SLUG = Pattern.compile("[a-z0-9][a-z0-9-]{0,95}");
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final ToolCallback lookup;

    public static McpSyncClient documentedClient() {
        var transport = HttpClientStreamableHttpTransport.builder("https://gikyapi.com").endpoint("/mcp").build();
        return McpClient.sync(transport).requestTimeout(Duration.ofSeconds(8)).build();
    }

    public CatalogCheck(McpSyncClient initializedClient) {
        ToolCallback[] callbacks = SyncMcpToolCallbackProvider.builder()
                .mcpClients(initializedClient)
                .toolNamePrefixGenerator(McpToolNamePrefixGenerator.noPrefix())
                .toolFilter((connection, tool) -> tool.name().equals("get_model"))
                .build()
                .getToolCallbacks();
        if (callbacks.length != 1) {
            throw new IllegalStateException("Expected the documented get_model callback");
        }
        lookup = callbacks[0];
        var schema = JSON.readTree(lookup.getToolDefinition().inputSchema());
        boolean requiresSlug = false;
        for (var field : schema.path("required")) {
            requiresSlug |= "slug".equals(field.asString());
        }
        if (!requiresSlug || !"string".equals(schema.path("properties").path("slug").path("type").asString())) {
            throw new IllegalStateException("Unexpected get_model input schema");
        }
    }

    public String lookupModel(String slug) {
        if (slug == null || !SLUG.matcher(slug).matches()) {
            throw new IllegalArgumentException("Expected a model slug");
        }
        return lookup.call(JSON.createObjectNode().put("slug", slug).toString());
    }
}
