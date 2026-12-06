package io.github.comdotlinux;

import com.vaadin.flow.component.dependency.StyleSheet;
import com.vaadin.flow.component.page.AppShellConfigurator;
import com.vaadin.flow.component.page.Push;
import com.vaadin.flow.component.page.Inline;
import com.vaadin.flow.component.page.Viewport;
import com.vaadin.flow.server.AppShellSettings;
import com.vaadin.flow.server.PWA;
import com.vaadin.flow.shared.ui.Transport;
import com.vaadin.flow.theme.aura.Aura;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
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
        SpringApplication.run(Application.class, args);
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
