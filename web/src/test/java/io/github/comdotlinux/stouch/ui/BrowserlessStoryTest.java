package io.github.comdotlinux.stouch.ui;

import com.vaadin.browserless.SecuredBrowserlessApplicationContext;
import com.vaadin.browserless.BrowserlessUserContext;
import io.github.comdotlinux.stouch.ControllerSession;
import io.github.comdotlinux.stouch.EditLock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.vaadin.browserless.TreeOnFailureExtension;

/**
 * Base of the view stories. The real {@link EditLock} runs; {@link ControllerSession} is replaced by a mock fed from a
 * {@link FakeController}, so its worker never starts and no test can reach the real heating controller.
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

    FakeController controller;
    private final List<BrowserlessUserContext> users = new ArrayList<>();

    @BeforeEach
    void connectAFakeController() {
        controller = new FakeController().wireInto(session);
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

    /** Logged in through Cloudflare, not elevated: may view, and Take control sends them to the admin login. */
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

    /** A person in front of the heating page, in their own window. */
    static class Resident {

        final HeatingPage page;

        Resident(HeatingPage page, Locale language) {
            this.page = page;
            page.open(language);
        }

        void takesControl() {
            page.clickToggle();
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
    }
}
