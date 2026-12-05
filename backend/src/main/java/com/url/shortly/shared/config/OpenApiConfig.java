package com.url.shortly.shared.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;

import org.springdoc.core.customizers.GlobalOperationCustomizer;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityScheme;

/**
 * Documents the two credentials the API understands: a bearer access token
 * and the refresh cookie. The cookie scheme name matches the default
 * {@code AUTH_REFRESH_COOKIE_NAME}.
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI shortlyOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Shortly API")
                        .version("v1")
                        .description("URL shortener platform API"))
                .components(new Components()
                        .addSecuritySchemes("bearerAuth", new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT"))
                        .addSecuritySchemes("refreshCookie", new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.COOKIE)
                                .name("SHORTLY_REFRESH"))
                        // RFC 9457 error body shared by every failure response (FR-20).
                        .addSchemas("ProblemDetail", new Schema<>()
                                .type("object")
                                .description("RFC 9457 problem detail")
                                .addProperty("type", new Schema<>()
                                        .type("string").example("about:blank"))
                                .addProperty("title", new Schema<>()
                                        .type("string").example("Invalid request"))
                                .addProperty("status", new Schema<>()
                                        .type("integer").example(400))
                                .addProperty("detail", new Schema<>()
                                        .type("string").example("email must not be blank"))
                                .addProperty("instance", new Schema<>()
                                        .type("string").example("/api/v1/links"))));
    }

    /**
     * Attaches a default RFC 9457 response to every operation so the reusable
     * ProblemDetail schema is actually referenced by the machine-readable
     * contract. Explicit status codes on operations are left untouched.
     */
    @Bean
    public GlobalOperationCustomizer errorResponseCustomizer() {
        return (operation, handlerMethod) -> addDefaultErrorResponse(operation);
    }

    private static Operation addDefaultErrorResponse(Operation operation) {
        if (operation.getResponses() == null
                || operation.getResponses().get("default") != null) {
            return operation;
        }

        ApiResponse error = new ApiResponse()
                .description("Error response (RFC 9457 problem detail)")
                .content(new Content().addMediaType(
                        MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                        new io.swagger.v3.oas.models.media.MediaType()
                                .schema(new Schema<>().$ref("#/components/schemas/ProblemDetail"))));

        operation.getResponses().addApiResponse("default", error);
        return operation;
    }
}
