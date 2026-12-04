package com.url.shortly;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;

import com.url.shortly.shared.config.OpenApiConfig;
import com.url.shortly.shared.error.ApiExceptionHandler;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.responses.ApiResponses;
import jakarta.servlet.http.HttpServletRequest;

/** FR-20: machine-readable error schema and safe catch-all behaviour. */
class ErrorHandlingUnitTest {

    @Test
    @DisplayName("Every operation gets a default response referencing ProblemDetail")
    void openApiDefaultErrorResponse() {
        Operation operation = new Operation().responses(new ApiResponses());

        new OpenApiConfig().errorResponseCustomizer().customize(operation, null);

        assertThat(operation.getResponses().get("default"))
                .isNotNull()
                .extracting(response -> response.getContent()
                        .get("application/problem+json")
                        .getSchema().get$ref())
                .isEqualTo("#/components/schemas/ProblemDetail");
    }

    @Test
    @DisplayName("Security exceptions are rethrown from the catch-all, not turned into 500s")
    void catchAllRethrowsSecurityExceptions() {
        ApiExceptionHandler handler = new ApiExceptionHandler();
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRequestURI()).thenReturn("/api/v1/admin/users");

        assertThatThrownBy(() -> handler.unexpected(
                new AccessDeniedException("denied"), request))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("An illegal request URI falls back to a safe instance value")
    void illegalRequestUriDoesNotBreakTheErrorResponse() {
        ApiExceptionHandler handler = new ApiExceptionHandler();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/links");
        request.setRequestURI("/not a legal uri");

        var response = handler.unexpected(new RuntimeException("boom"), request);

        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getInstance().toString()).isEqualTo("/");
        assertThat(response.getBody().getProperties()).containsKey("incidentId");
    }
}
