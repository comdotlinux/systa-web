package io.github.comdotlinux.stouch.ui;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.vaadin.browserless.SecuredBrowserlessApplicationContext;
import com.vaadin.browserless.BrowserlessUserContext;
import io.github.comdotlinux.CloudflareAccessFilter.Login;
import io.github.comdotlinux.Names;
import io.github.comdotlinux.People;
import io.github.comdotlinux.stouch.ControllerSession;
import com.vaadin.flow.signals.shared.SharedValueSignal;
import io.github.comdotlinux.stouch.EditLock;
import io.github.comdotlinux.stouch.LiveValues;
import io.github.comdotlinux.stouch.Weather;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.vaadin.browserless.TreeOnFailureExtension;

/**
 * Base of the view stories. The real {@link EditLock} runs; {@link ControllerSession} is replaced by a mock fed from a
 * {@link FakeController}, so its worker never starts and no test can reach the real heating controller. {@link Weather}
 * is a mock too, so no test fetches from Open-Meteo; the page gets {@link #weather} instead.
 */
@SpringBootTest
@ExtendWith(TreeOnFailureExtension.class)
abstract class BrowserlessStoryTest {

    @Autowired
    ApplicationContext spring;
    @Autowired
    SecuredBrowserlessApplicationContext<Authentication> app;
    @Autowired
    EditLock lock;
    @MockitoBean
    ControllerSession session;
    @MockitoBean
    Weather openMeteo;
    /** Never the real one: no test reaches the controller's service interface (UDP 7260). */
    @MockitoBean
    LiveValues liveValues;
    /** Cloudflare KV with the names: off and empty until a test says otherwise, so no test calls Cloudflare. */
    @MockitoBean
    Names names;
    /** The people of the house, through the Worker: nobody until a test says otherwise. */
    @MockitoBean
    People people;

    FakeController controller;
    /** Munich's weather as the page gets it; none until a test sets it. */
    final SharedValueSignal<Weather.Now> weather = new SharedValueSignal<>(Weather.Now.class);
    private final List<BrowserlessUserContext> users = new ArrayList<>();

    @BeforeEach
    void connectAFakeController() {
        controller = new FakeController().wireInto(session);
        when(openMeteo.now()).thenReturn(weather.asReadonly());
        when(names.of(anyString())).thenReturn(new Names.Lookup(null, false));
        when(people.list()).thenReturn(new People.Listing(People.Outcome.OK, List.of(), false));
        when(people.adminUntil()).thenAnswer(call -> Optional.of(Instant.now().plus(Duration.ofMinutes(15))));
        String leftOver = lock.holder().peek(); // the lock is a singleton shared by all tests
        if (leftOver != null) {
            lock.release(leftOver);
        }
    }

    @AfterEach
    void closeAllWindows() {
        users.forEach(BrowserlessUserContext::close);
    }

    /** A resident who may operate the heating (an elevated admin), with the page open in English. */
    Resident resident() {
        return resident(Locale.ENGLISH);
    }

    Resident resident(Locale language) {
        return person(language, "alice@example.com", "USER", "ADMIN");
    }

    /** Logged in through Cloudflare, not elevated: may view, and Admin area sends them to the admin login. */
    Resident viewer() {
        return person(Locale.ENGLISH, "bob@example.com", "USER");
    }

    /** On the home LAN without login: may only view. */
    Resident lanViewer() {
        return person(Locale.ENGLISH, "lan", "USER");
    }

    Resident person(Locale language, String name, String... roles) {
        var user = app.newUser(name, roles);
        users.add(user);
        return new Resident(new HeatingPage(user.newWindow()), language);
    }

    /** Logged in through Cloudflare, with the name their login provider sent (or null), as CloudflareAccessFilter. */
    Resident named(Locale language, String email, String providerName, String... roles) {
        var login = new PreAuthenticatedAuthenticationToken(email, null,
                AuthorityUtils.createAuthorityList(Stream.of(roles).map(r -> "ROLE_" + r).toList()));
        login.setDetails(new Login(providerName));
        var user = app.newUser(login);
        users.add(user);
        return new Resident(new HeatingPage(user.newWindow()), language);
    }

    /** An elevated admin whose admin login can run out while the page is open, as it does after 15 minutes. */
    static class AdminLogin extends TestingAuthenticationToken {

        private boolean ranOut;

        AdminLogin(String email) {
            super(email, null, "ROLE_USER", "ROLE_ADMIN");
        }

        void runsOut() {
            ranOut = true;
        }

        @Override
        public Collection<GrantedAuthority> getAuthorities() {
            return ranOut ? AuthorityUtils.createAuthorityList("ROLE_USER") : super.getAuthorities();
        }
    }

    Resident resident(AdminLogin login) {
        var user = app.newUser(login);
        users.add(user);
        return new Resident(new HeatingPage(user.newWindow()), Locale.ENGLISH);
    }

    /** A person in front of the heating page, in their own window. */
    static class Resident {

        final HeatingPage page;

        Resident(HeatingPage page, Locale language) {
            this.page = page;
            page.open(language);
        }

        void opensTheAdminArea() {
            page.clickAdminArea();
        }

        void closesTheAdminArea() {
            page.clickAdminArea();
        }

        /** In the admin area's Controller tab, opened first when it isn't. */
        void takesControl() {
            if (!page.showsAdminArea()) {
                opensTheAdminArea();
            }
            page.clickToggle();
        }

        void takesControlOnAStalePage() {
            page.clickToggleOnAStalePage();
        }

        void releasesControl() {
            page.clickToggle();
        }

        void readsNow() {
            page.clickReadNow();
        }

        void tapsTheScreenAt(int x, int y) {
            page.tapScreen(x, y);
        }

        void switchesLanguage() {
            page.switchLanguage();
        }

        void togglesTheme() {
            page.clickTheme();
        }

        void opensTheLog() {
            page.openLog();
        }

        /** Takes in what changed meanwhile, as a push would deliver it. */
        void looksAgain() {
            page.refresh();
        }

        /** Looks again until {@code shown} holds: for a change made in another window, which can arrive late. */
        void looksAgainUntil(java.util.function.BooleanSupplier shown) {
            page.refreshUntil(shown);
        }
    }
}
