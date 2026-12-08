package in.codingworks.jnotifier_gateway;

import in.codingworks.jnotifier_gateway.config.CorsConfig;
import in.codingworks.jnotifier_gateway.filter.RateLimitingGatewayFilter;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.cors.reactive.CorsWebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class CorsAndRateLimitTest {

    @Test
    void testCorsWebFilterAllowsConfiguredOriginsAndExposesHeaders() {
        CorsConfig corsConfig = new CorsConfig();
        CorsWebFilter filter = corsConfig.corsWebFilter();

        MockServerHttpRequest preflight = MockServerHttpRequest.options("http://localhost:8080/api/v1/public/jobs")
                .header(HttpHeaders.ORIGIN, "http://localhost:4242")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Content-Type,X-Client-Type")
                .build();
        MockServerWebExchange preflightExchange = MockServerWebExchange.from(preflight);
        WebFilterChain preflightChain = mock(WebFilterChain.class);

        filter.filter(preflightExchange, preflightChain).block();

        verify(preflightChain, never()).filter(any());
        assertThat(preflightExchange.getResponse().getHeaders().getAccessControlAllowOrigin())
                .isEqualTo("http://localhost:4242");
        assertThat(preflightExchange.getResponse().getHeaders().getAccessControlAllowCredentials())
                .isTrue();
        assertThat(preflightExchange.getResponse().getHeaders().getAccessControlAllowMethods())
                .contains(HttpMethod.GET, HttpMethod.POST, HttpMethod.PUT, HttpMethod.DELETE, HttpMethod.PATCH);

        MockServerHttpRequest adminRequest = MockServerHttpRequest.get("http://localhost:8080/api/v1/admin/jobs")
                .header(HttpHeaders.ORIGIN, "https://admin.jnotifier.codingworks.in")
                .build();
        MockServerWebExchange adminExchange = MockServerWebExchange.from(adminRequest);
        WebFilterChain adminChain = mock(WebFilterChain.class);
        when(adminChain.filter(any())).thenReturn(Mono.empty());

        filter.filter(adminExchange, adminChain).block();

        verify(adminChain, times(1)).filter(any());
        assertThat(adminExchange.getResponse().getHeaders().getAccessControlAllowOrigin())
                .isEqualTo("https://admin.jnotifier.codingworks.in");
        assertThat(adminExchange.getResponse().getHeaders().getAccessControlExposeHeaders())
                .contains("Retry-After", "X-RateLimit-Remaining");
    }

    @Test
    void testRateLimitingAllows20ReqPerSecAndRejects21stWith429() {
        RateLimitingGatewayFilter rateLimiter = new RateLimitingGatewayFilter(true, 20);
        assertThat(rateLimiter.getOrder()).isEqualTo(Ordered.HIGHEST_PRECEDENCE + 1);

        GatewayFilterChain chain = mock(GatewayFilterChain.class);
        when(chain.filter(any())).thenReturn(Mono.empty());

        // Warm up MockServerWebExchange and Bucket4j classes on a separate IP before burst
        MockServerWebExchange warmupExchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/public/jobs")
                        .header("X-Real-IP", "198.51.100.1")
                        .build());
        rateLimiter.filter(warmupExchange, chain).block();
        verify(chain, times(1)).filter(any());

        for (int i = 0; i < 20; i++) {
            MockServerHttpRequest request = MockServerHttpRequest.get("/api/v1/public/jobs")
                    .header("X-Forwarded-For", "203.0.113.10, 10.0.0.1")
                    .build();
            MockServerWebExchange exchange = MockServerWebExchange.from(request);

            rateLimiter.filter(exchange, chain).block();

            assertThat(exchange.getResponse().getStatusCode()).isNull();
        }

        verify(chain, times(21)).filter(any());

        // 21st request from same IP within the same second must return 429 Too Many Requests
        MockServerHttpRequest blockedRequest = MockServerHttpRequest.get("/api/v1/public/jobs")
                .header("X-Forwarded-For", "203.0.113.10")
                .build();
        MockServerWebExchange blockedExchange = MockServerWebExchange.from(blockedRequest);

        rateLimiter.filter(blockedExchange, chain).block();

        assertThat(blockedExchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(blockedExchange.getResponse().getHeaders().getFirst("Retry-After")).isEqualTo("1");
        String body = blockedExchange.getResponse().getBodyAsString().block();
        assertThat(body).isEqualTo("429 Too Many Requests.");
        verify(chain, times(21)).filter(any());

        // Different client IP has its own bucket and is allowed
        MockServerHttpRequest otherIpRequest = MockServerHttpRequest.get("/api/v1/public/jobs")
                .header("X-Real-IP", "198.51.100.5")
                .build();
        MockServerWebExchange otherIpExchange = MockServerWebExchange.from(otherIpRequest);

        rateLimiter.filter(otherIpExchange, chain).block();

        verify(chain, times(22)).filter(any());

        // OPTIONS preflight bypasses rate limiting
        MockServerHttpRequest optionsRequest = MockServerHttpRequest.method(HttpMethod.OPTIONS, "/api/v1/public/jobs")
                .header("X-Forwarded-For", "203.0.113.10")
                .build();
        MockServerWebExchange optionsExchange = MockServerWebExchange.from(optionsRequest);

        rateLimiter.filter(optionsExchange, chain).block();

        verify(chain, times(23)).filter(any());
    }
}
