package com.withwon.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class AuthErrorResponseTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void writesAuthenticationRequiredResponse() throws Exception {
        AuthErrorResponseWriter responseWriter = mock(AuthErrorResponseWriter.class);
        JwtAuthenticationEntryPoint entryPoint = new JwtAuthenticationEntryPoint(responseWriter);
        MockHttpServletResponse response = new MockHttpServletResponse();

        entryPoint.commence(mock(HttpServletRequest.class), response,
                new BadCredentialsException("missing authentication"));

        verify(responseWriter).write(response, 401,
                "AUTHENTICATION_REQUIRED", "Authentication is required.");
    }

    @Test
    void writesAccessDeniedResponse() throws Exception {
        AuthErrorResponseWriter responseWriter = mock(AuthErrorResponseWriter.class);
        JwtAccessDeniedHandler accessDeniedHandler = new JwtAccessDeniedHandler(responseWriter);
        MockHttpServletResponse response = new MockHttpServletResponse();

        accessDeniedHandler.handle(mock(HttpServletRequest.class), response,
                new AccessDeniedException("insufficient authority"));

        verify(responseWriter).write(response, 403,
                "ACCESS_DENIED", "You do not have permission to access this resource.");
    }

    @Test
    void writesJsonErrorBodyWithUtf8ContentType() throws Exception {
        AuthErrorResponseWriter responseWriter = new AuthErrorResponseWriter(objectMapper);
        MockHttpServletResponse response = new MockHttpServletResponse();

        responseWriter.write(response, 401, "INVALID_ACCESS_TOKEN", "Invalid access token.");

        assertEquals(401, response.getStatus());
        assertEquals("UTF-8", response.getCharacterEncoding());
        org.junit.jupiter.api.Assertions.assertTrue(
                response.getContentType().startsWith("application/json"));
        JsonNode body = objectMapper.readTree(response.getContentAsString());
        assertEquals("INVALID_ACCESS_TOKEN", body.get("code").asText());
        assertEquals("Invalid access token.", body.get("message").asText());
    }
}
