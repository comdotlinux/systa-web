// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.comdotlinux;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.vaadin.flow.signals.shared.SharedValueSignal;
import io.github.comdotlinux.stouch.ControllerSession;
import io.github.comdotlinux.stouch.ControllerSession.Phase;
import io.github.comdotlinux.stouch.EditLock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** What the deploy timer learns from {@value BusyEndpoint#PATH}, and that nobody else learns anything. */
class BusyEndpointTest {

    final SharedValueSignal<Phase> phase = new SharedValueSignal<>(Phase.IDLE);
    final SharedValueSignal<Boolean> retryPending = new SharedValueSignal<>(false);
    final SharedValueSignal<Long> readsIn = new SharedValueSignal<>(-1L);
    final ControllerSession session = mock(ControllerSession.class);
    final EditLock lock = new EditLock();
    final BusyEndpoint endpoint = new BusyEndpoint(session, lock);
    MockFilterChain chain;

    @BeforeEach
    void signals() {
        when(session.phase()).thenReturn(phase.asReadonly());
        when(session.retryPending()).thenReturn(retryPending.asReadonly());
        when(session.readsIn()).thenReturn(readsIn.asReadonly());
    }

    /** As the deploy script sends it: {@code curl http://127.0.0.1:8095/internal/busy} on the Pi. */
    static MockHttpServletRequest local() {
        var request = new MockHttpServletRequest("GET", BusyEndpoint.PATH);
        request.setRemoteAddr("127.0.0.1");
        request.setServerName("127.0.0.1");
        return request;
    }

    MockHttpServletResponse send(MockHttpServletRequest request) throws Exception {
        var response = new MockHttpServletResponse();
        chain = new MockFilterChain();
        endpoint.doFilter(request, response, chain);
        return response;
    }

    @Test
    void idle_when_nothing_runs_waits_or_holds_the_lock() throws Exception {
        var response = send(local());

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("text/plain;charset=UTF-8");
        assertThat(response.getContentAsString()).isEqualTo("idle");
        assertThat(chain.getRequest()).as("answered here, never passed on").isNull();
    }

    @Test
    void busy_while_a_reading_runs() throws Exception {
        for (Phase p : new Phase[] {Phase.CONNECTING, Phase.LOADING, Phase.READING}) {
            phase.set(p);
            assertThat(send(local()).getContentAsString()).as(p.name()).isEqualTo("busy");
        }
    }

    @Test
    void busy_while_a_countdown_or_a_retry_waits() throws Exception {
        readsIn.set(0L);
        assertThat(send(local()).getContentAsString()).isEqualTo("busy");
        readsIn.set(-1L);
        retryPending.set(true);
        assertThat(send(local()).getContentAsString()).isEqualTo("busy");
    }

    @Test
    void busy_while_someone_holds_the_lock_and_never_says_who() throws Exception {
        lock.acquire(ControllerSession.TOUR);

        assertThat(send(local()).getContentAsString()).isEqualTo("busy");
    }

    @Test
    void ipv6_loopback_is_local() throws Exception {
        var request = local();
        request.setRemoteAddr("0:0:0:0:0:0:0:1");
        request.setServerName("[::1]");

        assertThat(send(request).getContentAsString()).isEqualTo("idle");
    }

    @Test
    void anyone_not_on_loopback_gets_404() throws Exception {
        for (String from : new String[] {"192.168.0.12", "192.168.0.50", "10.0.0.1"}) {
            var request = local();
            request.setRemoteAddr(from);
            var response = send(request);
            assertThat(response.getStatus()).as(from).isEqualTo(404);
            assertThat(response.getContentAsString()).as(from).isEmpty();
            assertThat(chain.getRequest()).as(from).isNull();
        }
    }

    @Test
    void cloudflared_from_loopback_is_not_local() throws Exception {
        // what the tunnel adds; each one alone must be enough to refuse
        for (String header : new String[] {"Cf-Connecting-Ip", "Cf-Ray", "Cf-Access-Jwt-Assertion", "CF-Visitor",
                "X-Forwarded-For", "X-Forwarded-Proto", "Forwarded"}) {
            var request = local();
            request.addHeader(header, "x");
            assertThat(send(request).getStatus()).as(header).isEqualTo(404);
        }
    }

    @Test
    void a_public_host_name_from_loopback_is_not_local() throws Exception {
        var request = local();
        request.setServerName("wds3331.munich-tech.de");

        assertThat(send(request).getStatus()).isEqualTo(404);
    }

    @Test
    void only_get() throws Exception {
        var request = local();
        request.setMethod("POST");

        assertThat(send(request).getStatus()).isEqualTo(404);
    }

    @Test
    void other_paths_pass_on_untouched() throws Exception {
        for (String path : new String[] {"/", "/internal", "/internal/busy/", "/internal/busyx"}) {
            var request = local();
            request.setRequestURI(path);
            var response = send(request);
            assertThat(chain.getRequest()).as(path).isSameAs(request);
            assertThat(response.getContentAsString()).as(path).isEmpty();
        }
    }
}
