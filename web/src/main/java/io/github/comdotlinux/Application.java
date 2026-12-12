package io.github.comdotlinux;

import com.vaadin.flow.component.dependency.StyleSheet;
import com.vaadin.flow.component.page.AppShellConfigurator;
import com.vaadin.flow.component.page.Push;
import com.vaadin.flow.component.page.Inline;
import com.vaadin.flow.component.page.Viewport;
import com.vaadin.flow.server.AppShellSettings;
import com.vaadin.flow.server.PWA;
import com.vaadin.flow.shared.ui.Transport;
import com.vaadin.flow.spring.SpringServlet;
import com.vaadin.flow.theme.aura.Aura;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.web.servlet.ServletRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@StyleSheet(Aura.STYLESHEET)
@StyleSheet("styles.css") // Your custom styles
// clicks as XHR requests: each carries the Cloudflare JWT, websocket frames carry no identity (SecurityConfig)
@Push(transport = Transport.WEBSOCKET_XHR)
@PWA(name = "Heating", shortName = "Heating", description = "Shared view of the house's Paradigma heating controller")
@Viewport("width=device-width, initial-scale=1, viewport-fit=cover")
public class Application implements AppShellConfigurator {

    public static void main(String[] args) {
        HeapDumps.tidy();
        SpringApplication.run(Application.class, args);
    }

    /**
     * Caps Atmosphere's push threads, unbounded by default: a burst of pushes to 20 viewers started a thread per send
     * and hit the Pi's thread limit (TasksMax=218, loadtest/README.md); with a cap the sends queue. Atmosphere reads
     * these only from the Vaadin servlet's init parameters, not from application properties or the servlet context.
     */
    @Bean
    static BeanPostProcessor atmosphereThreadLimits() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessBeforeInitialization(Object bean, String beanName) {
                if (bean instanceof ServletRegistrationBean<?> servlet && servlet.getServlet() instanceof SpringServlet) {
                    servlet.addInitParameter("org.atmosphere.cpr.broadcaster.maxProcessingThreads", "10");
                    servlet.addInitParameter("org.atmosphere.cpr.broadcaster.maxAsyncWriteThreads", "10");
                }
                return bean;
            }
        };
    }

    /**
     * Applies the stored dark scheme before the first paint; set later from the server, a reload flashes light.
     * Mirrors what {@code Page.setColorScheme(DARK)} writes. Also keeps Chromium's install prompt event, which fires
     * once and early, for the install hint's button (ScreenView).
     */
    @Override
    public void configurePage(AppShellSettings settings) {
        settings.addInlineWithContents(Inline.Position.PREPEND, """
                if (localStorage.getItem('systa.theme') === 'dark') {
                    document.documentElement.setAttribute('theme', 'dark');
                    document.documentElement.style.colorScheme = 'dark';
                }
                addEventListener('beforeinstallprompt', e => { e.preventDefault(); window.systaInstall = e; });
                addEventListener('appinstalled', () => window.systaInstall = null);""", Inline.Wrapping.JAVASCRIPT);
    }

}
