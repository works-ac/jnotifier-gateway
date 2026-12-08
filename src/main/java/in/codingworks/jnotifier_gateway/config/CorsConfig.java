package in.codingworks.jnotifier_gateway.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsWebFilter;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
public class CorsConfig {

    @Value("${jnotifier.gateway.cors.allowed-origin-patterns:http://localhost:4242,http://localhost:4243,https://admin.jnotifier.devapps.codingworks.in,https://jnotifier.devapps.codingworks.in,https://admin.jnotifier.codingworks.in,https://jobnotifier.codingworks.in,https://www.thejobnotifier.in,https://thejobnotifier.in}")
    private List<String> allowedOriginPatterns = List.of(
            "http://localhost:4242",
            "http://localhost:4243",
            "https://admin.jnotifier.devapps.codingworks.in",
            "https://jnotifier.devapps.codingworks.in",
            "https://admin.jnotifier.codingworks.in",
            "https://jobnotifier.codingworks.in",
            "https://www.thejobnotifier.in",
            "https://thejobnotifier.in"
    );

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public CorsWebFilter corsWebFilter() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOriginPatterns(allowedOriginPatterns);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setExposedHeaders(List.of("Retry-After", "X-RateLimit-Remaining"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);

        return new CorsWebFilter(source);
    }
}
