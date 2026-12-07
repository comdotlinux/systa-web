package io.github.comdotlinux;

import static com.vaadin.flow.spring.security.VaadinSecurityConfigurer.vaadin;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer.AuthorizedUrl;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Cloudflare Access logs people in; {@link CloudflareAccessFilter} turns its JWT (or the home LAN address) into the
 * caller of each request. Spring Security and Vaadin only check that someone was let in.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /** Cloudflare's keys are fetched on the first JWT, not at startup, so the home LAN works without internet. */
    @Bean
    JwtDecoder cloudflareAccessJwt(@Value("${systa.access.team-domain}") String teamDomain,
            @Value("${systa.access.aud}") String aud, @Value("${systa.access.admin-aud}") List<String> adminAuds) {
        String issuer = "https://" + teamDomain;
        var decoder = NimbusJwtDecoder.withJwkSetUri(issuer + "/cdn-cgi/access/certs").build();
        decoder.setJwtValidator(validator(issuer, audiences(aud, adminAuds)));
        return decoder;
    }

    /**
     * Signature aside, what a Cloudflare Access JWT must have: our issuer, a valid exp/nbf, and one of our apps' AUDs
     * (every app of the team signs with the same keys). Blank AUDs are ignored; with none left no JWT passes.
     */
    /** The viewer AUD and the admin AUDs, for {@link #validator}. */
    static String[] audiences(String aud, List<String> adminAuds) {
        return Stream.concat(Stream.of(aud), adminAuds.stream()).toArray(String[]::new);
    }

    static OAuth2TokenValidator<Jwt> validator(String issuer, String... audiences) {
        Set<String> ours = Arrays.stream(audiences).filter(a -> a != null && !a.isBlank()).collect(Collectors.toSet());
        OAuth2TokenValidator<Jwt> audience = jwt -> jwt.getAudience() != null
                && jwt.getAudience().stream().anyMatch(ours::contains) ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "aud is not this app", null));
        return JwtValidators.createDefaultWithValidators(List.of(new JwtIssuerValidator(issuer), audience));
    }

    @Bean
    CloudflareAccessFilter cloudflareAccess(JwtDecoder decoder, @Value("${systa.access.admin-aud}") List<String> adminAuds,
            @Value("${systa.lan-cidr}") String lanCidr, ObjectProvider<DevRoles> dev) {
        DevRoles devRoles = dev.getIfAvailable();
        return new CloudflareAccessFilter(decoder, adminAuds, lanCidr, devRoles == null ? null : devRoles.roles());
    }

    @Bean
    FilterRegistrationBean<CloudflareAccessFilter> cloudflareAccessRegistration(CloudflareAccessFilter filter) {
        var registration = new FilterRegistrationBean<>(filter);
        // before springSecurityFilterChain (-100), so it sees every request, even one Spring Security would skip
        registration.setOrder(-101);
        return registration;
    }

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        // the identity comes from the filter's request attribute and is never saved in the HTTP session
        http.securityContext(context -> context.securityContextRepository(CloudflareAccessFilter.CONTEXTS));
        // the static sign-in page; before vaadin(), which ends with anyRequest
        http.authorizeHttpRequests(auth -> auth.requestMatchers(SignInPage.PATH, SignInPage.ALIAS).permitAll());
        return http.with(vaadin(), vaadin -> vaadin.anyRequest(AuthorizedUrl::authenticated)).build();
    }

    /** Loopback callers without a JWT get these roles; only in the dev profile. */
    record DevRoles(List<String> roles) {
    }

    @Configuration
    @Profile("dev") // never in production: every local request becomes a user with systa.dev-roles
    static class Dev {

        @Bean
        DevRoles devRoles(@Value("${systa.dev-roles:USER,ADMIN}") List<String> roles,
                @Value("${server.address:}") String address) throws UnknownHostException {
            if (address.isBlank() || !InetAddress.getByName(address).isLoopbackAddress()) {
                throw new IllegalStateException("The dev profile trusts every local request; server.address must be "
                        + "a loopback address, not '" + address + "'");
            }
            return new DevRoles(roles);
        }
    }
}
