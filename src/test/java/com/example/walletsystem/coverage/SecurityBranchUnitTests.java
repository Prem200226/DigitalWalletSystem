package com.example.walletsystem.coverage;

import com.example.walletsystem.security.JwtService;
import com.example.walletsystem.security.JwtAuthenticationFilter;
import com.example.walletsystem.security.CustomUserDetailsService;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class SecurityBranchUnitTests {

    @Test
    void jwtServiceRejectsNullBlankAndShortSecrets() {
        assertThatThrownBy(() -> new JwtService(null, 3600000))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new JwtService("   ", 3600000))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new JwtService("too-short", 3600000))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void jwtServiceGeneratesParsesAndExtractsClaims() {
        JwtService jwt = new JwtService("test-secret-key-that-must-be-at-least-32-characters", 3600000);
        String token = jwt.generateToken("coverage@example.com", 91L, "USER");

        assertThat(jwt.extractEmail(token)).isEqualTo("coverage@example.com");
        assertThat(jwt.extractRole(token)).isEqualTo("USER");
        assertThat(jwt.extractUserId(token)).isEqualTo(91L);
        assertThat(jwt.parseToken(token).getSubject()).isEqualTo("coverage@example.com");
    }

    @Test
    void jwtFilterHandlesMissingHeaderMalformedTokenAndValidToken() throws Exception {
        JwtService jwt = new JwtService("test-secret-key-that-must-be-at-least-32-characters", 3600000);
        CustomUserDetailsService details = mock(CustomUserDetailsService.class);
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwt, details);

        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);
        filter.doFilter(request, response, chain);
        verify(chain).doFilter(request, response);

        request.addHeader("Authorization", "Basic abc");
        filter.doFilter(request, response, chain);

        request.removeHeader("Authorization");
        request.addHeader("Authorization", "Bearer invalid.jwt.token");
        filter.doFilter(request, response, chain);

        request.removeHeader("Authorization");
        String token = jwt.generateToken("coverage@example.com", 91L, "USER");
        request.addHeader("Authorization", "Bearer " + token);
        org.springframework.security.core.userdetails.User user =
                new org.springframework.security.core.userdetails.User("coverage@example.com", "encoded", java.util.List.of());
        org.mockito.Mockito.when(details.loadUserByUsername(anyString())).thenReturn(user);
        filter.doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        SecurityContextHolder.clearContext();
    }
}
