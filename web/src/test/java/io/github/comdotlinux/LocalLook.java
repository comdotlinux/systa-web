// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.comdotlinux;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.TreeSet;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Starts the real app for a look at the page in a browser on the laptop, logged in without Cloudflare: the test
 * classpath brings {@link CloudflareTokens}' decoder, and a filter adds the JWT that cloudflared would send. Everybody
 * who reaches the port is that person, so it runs on loopback only, and never with a real controller in reach. No test
 * uses it. The command is in {@code web/AGENTS.md}.
 */
class LocalLook {

    public static void main(String[] args) {
        String controller = System.getenv("STOUCH_TARGET_IP"); // without it the app looks for the real one
        if (controller == null || !CloudflareAccessFilter.loopback(controller)) {
            throw new IllegalStateException("Set STOUCH_TARGET_IP=127.0.0.1: a look must never reach the real heating");
        }
        SpringApplication.from(Application::main).with(Cloudflared.class).run(args);
    }

    /** Without any annotation, so that no component scan finds it: only {@link #main} brings it in. */
    static class Cloudflared {

        @Bean
        static FilterRegistrationBean<OncePerRequestFilter> cloudflared(
                @Value("${systa.look.email:anna@example.com}") String email, @Value("${server.address:}") String address) {
            if (!CloudflareAccessFilter.loopback(address)) {
                throw new IllegalStateException("Every request here is logged in; server.address must be a loopback IP "
                        + "address, not '" + address + "'");
            }
            var registration = new FilterRegistrationBean<OncePerRequestFilter>(new OncePerRequestFilter() {
                @Override
                protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                        FilterChain chain) throws ServletException, IOException {
                    chain.doFilter(request.getHeader(CloudflareAccessFilter.HEADER) != null ? request
                            : withJwt(request, jwt(request.getRequestURI(), email)), response);
                }
            });
            registration.setOrder(-106); // before Spring's request context (-105), where People finds the JWT
            return registration;
        }

        /** On the admin sign-in paths the JWT of that path's admin app, elsewhere the viewer app's. */
        private static String jwt(String path, String email) {
            return !CloudflareAccessFilter.ELEVATE_PATHS.contains(path) ? CloudflareTokens.viewer(email)
                    : CloudflareTokens.admin(CloudflareTokens.ADMIN_BY_PATH.getOrDefault(path, CloudflareTokens.ADMIN), email);
        }

        private static HttpServletRequest withJwt(HttpServletRequest request, String jwt) {
            return new HttpServletRequestWrapper(request) {
                @Override
                public String getHeader(String name) {
                    return CloudflareAccessFilter.HEADER.equalsIgnoreCase(name) ? jwt : super.getHeader(name);
                }

                @Override
                public Enumeration<String> getHeaders(String name) {
                    return CloudflareAccessFilter.HEADER.equalsIgnoreCase(name)
                            ? Collections.enumeration(List.of(jwt)) : super.getHeaders(name);
                }

                @Override
                public Enumeration<String> getHeaderNames() {
                    var names = new TreeSet<>(Collections.list(super.getHeaderNames()));
                    names.add(CloudflareAccessFilter.HEADER);
                    return Collections.enumeration(names);
                }
            };
        }
    }
}
