package io.github.comdotlinux;

import com.vaadin.browserless.SecuredBrowserlessApplicationContext;
import com.vaadin.browserless.SpringBrowserlessApplicationContext;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;

/**
 * Defines the browserless application context that all browserless tests share. Spring creates it once, together with
 * the Spring application context, and closes it when the Spring application context closes.
 */
@Configuration
class BrowserlessContextConfiguration {

    @Bean
    SecuredBrowserlessApplicationContext<Authentication> browserlessApplicationContext(
            ApplicationContext applicationContext) {
        // Scans the package of Application and its sub-packages for routes; each user gets its own Spring Security
        // authentication, installed while its windows are used
        return SpringBrowserlessApplicationContext.createSecured(applicationContext, Application.class);
    }
}
