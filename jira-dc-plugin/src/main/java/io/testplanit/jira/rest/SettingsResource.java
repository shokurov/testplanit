package io.testplanit.jira.rest;

import com.atlassian.annotations.security.LicensedOnly;
import com.atlassian.jira.component.ComponentAccessor;
import com.atlassian.jira.permission.GlobalPermissionKey;
import com.atlassian.jira.security.GlobalPermissionManager;
import com.atlassian.jira.user.ApplicationUser;
import com.atlassian.plugin.spring.scanner.annotation.imports.ComponentImport;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.testplanit.jira.client.ConnectionTestResult;
import io.testplanit.jira.client.TestPlanItClient;
import io.testplanit.jira.settings.TestPlanItSettingsService;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * Admin-only settings endpoints. The stored API key is write-only: GET
 * exposes only whether a key is set. The @LicensedOnly platform annotation is
 * the coarse gate; the authoritative ADMINISTER check is done per request so
 * it is unit-testable.
 *
 * JiraAuthenticationContext is read via {@link ComponentAccessor}, not
 * {@code @ComponentImport} constructor injection: on this platform version,
 * that combination consistently produced "unsatisfied dependency" (Jersey/
 * HK2) regardless of {@code @Named} on the consuming class. ComponentAccessor
 * sidesteps that OSGi/DI wiring entirely. GlobalPermissionManager remains
 * constructor-injected.
 */
@Path("/settings")
@LicensedOnly
@Named
public class SettingsResource {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final GlobalPermissionManager globalPermissionManager;
    private final TestPlanItSettingsService settings;
    private final TestPlanItClient client;

    @Inject
    public SettingsResource(@ComponentImport GlobalPermissionManager globalPermissionManager,
                            TestPlanItSettingsService settings,
                            TestPlanItClient client) {
        this.globalPermissionManager = globalPermissionManager;
        this.settings = settings;
        this.client = client;
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public Response get() {
        Response guard = requireAdmin();
        if (guard != null) return guard;

        ObjectNode body = MAPPER.createObjectNode();
        String url = settings.getInstanceUrl();
        body.put("instanceUrl", url == null ? "" : url);
        body.put("apiKeySet", settings.getApiKey() != null);
        return Response.ok(body.toString()).build();
    }

    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response put(SettingsPayload payload) {
        Response guard = requireAdmin();
        if (guard != null) return guard;

        try {
            settings.save(payload == null ? null : payload.instanceUrl,
                    payload == null ? null : payload.apiKey);
        } catch (IllegalArgumentException e) {
            return failure(400, e.getMessage());
        }
        return success();
    }

    @POST
    @Path("/test")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response test(SettingsPayload payload) {
        Response guard = requireAdmin();
        if (guard != null) return guard;

        String url = payload == null ? null : payload.instanceUrl;
        if (url == null || url.isBlank()) {
            return failure(400, "Instance URL is required");
        }
        String key = payload.apiKey == null || payload.apiKey.isBlank()
                ? settings.getApiKey()
                : payload.apiKey.trim();
        if (key == null) {
            return failure(400, "API Key is required");
        }

        String normalized;
        try {
            normalized = TestPlanItSettingsService.normalizeInstanceUrl(url);
        } catch (IllegalArgumentException e) {
            return failure(400, e.getMessage());
        }

        ConnectionTestResult result = client.testConnection(normalized, key);
        ObjectNode body = MAPPER.createObjectNode();
        body.put("success", result.success());
        body.put("message", result.message());
        return Response.ok(body.toString()).build();
    }

    @DELETE
    @Produces(MediaType.APPLICATION_JSON)
    public Response delete() {
        Response guard = requireAdmin();
        if (guard != null) return guard;

        settings.clear();
        return success();
    }

    private Response requireAdmin() {
        ApplicationUser user = ComponentAccessor.getJiraAuthenticationContext().getLoggedInUser();
        if (user == null) {
            return failure(401, "Authentication required");
        }
        if (!globalPermissionManager.hasPermission(GlobalPermissionKey.ADMINISTER, user)) {
            return failure(403, "Jira administrator permission required");
        }
        return null;
    }

    private static Response success() {
        ObjectNode body = MAPPER.createObjectNode();
        body.put("success", true);
        return Response.ok(body.toString()).build();
    }

    private static Response failure(int status, String message) {
        ObjectNode body = MAPPER.createObjectNode();
        body.put("success", false);
        body.put("error", message);
        return Response.status(status).entity(body.toString())
                .type(MediaType.APPLICATION_JSON).build();
    }
}
