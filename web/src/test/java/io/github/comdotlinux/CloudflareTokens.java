package io.github.comdotlinux;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * JWTs as Cloudflare Access issues them, signed with a key made for the test run. As a configuration it replaces the
 * production decoder in every Spring test, so no test fetches Cloudflare's keys.
 */
@Configuration
public class CloudflareTokens {

    public static final String ISSUER = "https://kulkarni.cloudflareaccess.com";
    // the AUDs in application.properties
    public static final String VIEWER = "70965e045c389676457bc6204b17d5a168fe5c3e8a3b57549663a06e77d49d61";
    public static final String ADMIN = "8db89e488c8cc5ce511e2f2f489c3ab90fd88ca1ea6a7477c764323f980088fa";
    /** Another Access app of the same team: same keys, same issuer. */
    public static final String OTHER_APP = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    static final RSAKey KEY = generate();
    /** A key Cloudflare never used. */
    static final RSAKey FORGER = generate();

    /** The production validator on a decoder that trusts the test key. */
    public static JwtDecoder decoder(String... audiences) {
        try {
            var decoder = NimbusJwtDecoder.withPublicKey(KEY.toRSAPublicKey()).build();
            decoder.setJwtValidator(SecurityConfig.validator(ISSUER, audiences));
            return decoder;
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    @Bean
    @Primary
    JwtDecoder testCloudflareAccessJwt(@Value("${systa.access.aud}") String aud,
            @Value("${systa.access.admin-aud}") String adminAud) {
        return decoder(aud, adminAud);
    }

    public static String viewer(String email) {
        return token(KEY, ISSUER, VIEWER, email, Instant.now().plus(Duration.ofHours(24)));
    }

    public static String admin(String email) {
        return token(KEY, ISSUER, ADMIN, email, Instant.now().plus(Duration.ofHours(1)));
    }

    public static String token(RSAKey key, String issuer, String aud, String email, Instant expires) {
        var claims = new JWTClaimsSet.Builder().issuer(issuer).audience(aud).subject("sub-" + email)
                .claim("email", email).issueTime(Date.from(expires.minus(Duration.ofHours(25))))
                .notBeforeTime(Date.from(expires.minus(Duration.ofHours(25)))).expirationTime(Date.from(expires))
                .build();
        try {
            var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims);
            jwt.sign(new RSASSASigner(key));
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private static RSAKey generate() {
        try {
            return new RSAKeyGenerator(2048).keyID("test").generate();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }
}
