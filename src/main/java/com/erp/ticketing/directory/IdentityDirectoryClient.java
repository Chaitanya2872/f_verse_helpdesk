package com.erp.ticketing.directory;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;

/** Reads identity-service's {@code GET /internal/users/directory-sync}. */
@Component
public class IdentityDirectoryClient {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Account(String id, String name, String email, String department, boolean active,
                          List<String> roles, List<String> permissions) {
    }

    private final String baseUrl;
    private final String secret;

    public IdentityDirectoryClient(@Value("${app.security.revocation.identity-url:}") String baseUrl,
                                   @Value("${app.security.internal-service-secret:}") String secret) {
        this.baseUrl = baseUrl;
        this.secret = secret;
    }

    public List<Account> fetch() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) Duration.ofSeconds(3).toMillis());
        factory.setReadTimeout((int) Duration.ofSeconds(60).toMillis());
        // Built directly: the injected RestClient.Builder in this application is the load-balanced one.
        return RestClient.builder().requestFactory(factory).baseUrl(baseUrl).build()
                .get()
                .uri("/internal/users/directory-sync")
                .header("X-Internal-Service-Secret", secret)
                .retrieve()
                .body(new ParameterizedTypeReference<List<Account>>() {
                });
    }
}
