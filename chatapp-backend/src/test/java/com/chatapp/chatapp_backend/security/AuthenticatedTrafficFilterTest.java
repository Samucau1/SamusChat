package com.chatapp.chatapp_backend.security;

import com.chatapp.chatapp_backend.config.RateLimitConfig;
import com.chatapp.chatapp_backend.exception.ApiErrorWriter;
import org.junit.jupiter.api.*;
import org.springframework.mock.web.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthenticatedTrafficFilterTest {
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }
    @Test void accountsOnSameWifiHaveSeparateQuotasAndForgedHeadersDoNotChangeThem() throws Exception {
        var limits = new RateLimitConfig(); ReflectionTestUtils.setField(limits,"general",2L);
        var errors = mock(ApiErrorWriter.class);
        var filter = new AuthenticatedTrafficFilter(limits,errors);
        for (int i=0;i<3;i++) {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("a@example.test",null,java.util.List.of()));
            var request = new MockHttpServletRequest("GET","/api/servers"); request.setRemoteAddr("192.0.2.1");
            request.addHeader("X-Forwarded-For","192.0.2."+(i+10));
            var response = new MockHttpServletResponse(); var chain = new MockFilterChain(); filter.doFilter(request,response,chain);
            assertThat(chain.getRequest()!=null).isEqualTo(i<2);
            if(i==2) assertThat(Long.parseLong(response.getHeader("Retry-After"))).isPositive();
        }
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("b@example.test",null,java.util.List.of()));
        var request = new MockHttpServletRequest("GET","/api/servers"); request.setRemoteAddr("192.0.2.1");
        var chain = new MockFilterChain(); filter.doFilter(request,new MockHttpServletResponse(),chain);
        assertThat(chain.getRequest()).isNotNull();
        verify(errors,times(1)).write(any(),eq(429),anyString());
    }
}
