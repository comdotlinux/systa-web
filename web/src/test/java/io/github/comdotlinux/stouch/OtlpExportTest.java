// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.comdotlinux.stouch;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.registry.otlp.OtlpMeterRegistry;
import io.micrometer.registry.otlp.OtlpMetricsSender;
import io.opentelemetry.proto.collector.metrics.v1.ExportMetricsServiceRequest;
import java.lang.ref.Reference;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.micrometer.metrics.autoconfigure.MetricsAutoConfiguration;
import org.springframework.boot.micrometer.metrics.autoconfigure.export.otlp.OtlpMetricsExportAutoConfiguration;
import org.springframework.boot.micrometer.metrics.autoconfigure.jvm.JvmMetricsAutoConfiguration;
import org.springframework.boot.micrometer.metrics.autoconfigure.system.SystemMetricsAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.SystemEnvironmentPropertySource;

/**
 * The push to Grafana Cloud as the Pi does it: application.properties plus the env vars from OWNER-TODO.md. The
 * request goes to a recording sender instead of the network.
 */
class OtlpExportTest {

    final List<OtlpMetricsSender.Request> sent = new CopyOnWriteArrayList<>();

    final ApplicationContextRunner pi = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withConfiguration(AutoConfigurations.of(MetricsAutoConfiguration.class,
                    OtlpMetricsExportAutoConfiguration.class, JvmMetricsAutoConfiguration.class,
                    SystemMetricsAutoConfiguration.class))
            .withBean(OtlpMetricsSender.class, () -> sent::add);

    /** The env file's variables, bound the way Spring binds the process environment. */
    static ApplicationContextRunner withEnv(ApplicationContextRunner runner, Map<String, Object> env) {
        return runner.withInitializer(context -> context.getEnvironment().getPropertySources()
                .addFirst(new SystemEnvironmentPropertySource("test-systemEnvironment", env)));
    }

    @Test
    void without_the_env_file_nothing_is_pushed() {
        pi.run(context -> assertThat(context).doesNotHaveBean(OtlpMeterRegistry.class));
    }

    /** One pushed metric, read from the request's protobuf text form. */
    record Pushed(String name, String unit, int series, String text) {

        static final Pattern NAME = Pattern.compile("^\\s*name: \"([^\"]*)\"", Pattern.MULTILINE);
        static final Pattern UNIT = Pattern.compile("^\\s*unit: \"([^\"]*)\"", Pattern.MULTILINE);

        static Map<String, Pushed> of(String request) {
            return Arrays.stream(request.split("(?m)^\\s*metrics \\{")).skip(1).map(Pushed::parse)
                    .collect(Collectors.toMap(Pushed::name, Function.identity()));
        }

        static Pushed parse(String text) {
            Matcher name = NAME.matcher(text);
            Matcher unit = UNIT.matcher(text);
            return new Pushed(name.find() ? name.group(1) : "", unit.find() ? unit.group(1) : "",
                    text.split("data_points \\{", -1).length - 1, text);
        }
    }

    @Test
    void with_the_env_file_the_heating_values_and_a_few_jvm_series_are_pushed_with_the_token() throws Exception {
        withEnv(pi, Map.of("MANAGEMENT_OTLP_METRICS_EXPORT_ENABLED", "true",
                "MANAGEMENT_OTLP_METRICS_EXPORT_URL", "https://otlp.example.invalid/otlp/v1/metrics",
                "MANAGEMENT_OTLP_METRICS_EXPORT_HEADERS_AUTHORIZATION", "Basic dGVzdDp0ZXN0",
                "GIT_COMMIT", "0123abc")).run(context -> {
                    var registry = context.getBean(MeterRegistry.class);
                    var session = new ControllerSession(new EditLock(), "", Duration.ofHours(3), Duration.ZERO, "", registry);
                    session.gauges(HeatingValues.from(HeatingValuesTest.READING));
                    context.getBean(OtlpMeterRegistry.class).close(); // publishes once, to the recording sender
                    // gauges hold the session weakly: without this a GC before the push made them NaN (CI, 2026-12-07)
                    Reference.reachabilityFence(session);
                });

        assertThat(sent).hasSize(1);
        var request = sent.getFirst();
        assertThat(request.getAddress()).isEqualTo("https://otlp.example.invalid/otlp/v1/metrics");
        assertThat(request.getHeaders()).anySatisfy((name, value) -> {
            assertThat(name).isEqualToIgnoringCase("authorization");
            assertThat(value).isEqualTo("Basic dGVzdDp0ZXN0");
        });
        // the protobuf text form; since Micrometer 1.18 Request.toString() shows the raw bytes
        String text = ExportMetricsServiceRequest.parseFrom(request.getMetricsData()).toString();
        assertThat(text).containsPattern("key: \"service.name\"\\s+value \\{\\s+string_value: \"systa-web\"");
        // the image's GIT_COMMIT (Dockerfile.pi), shown in Grafana as service_version on target_info
        assertThat(text).containsPattern("key: \"service.version\"\\s+value \\{\\s+string_value: \"0123abc\"");
        var metrics = Pushed.of(text);

        var temperature = metrics.get("systa.temperature");
        assertThat(temperature.unit()).isEqualTo("celsius");
        assertThat(temperature.series()).isEqualTo(17);
        assertThat(temperature.text()).containsPattern("string_value: \"room\"").contains("as_double: 21.5");
        assertThat(metrics.get("systa.flow").unit()).isEqualTo("liters_per_minute");
        assertThat(metrics.get("systa.energy").unit()).isEqualTo("kilowatt_hours");
        assertThat(metrics.get("systa.pressure").unit()).isEqualTo("bar");
        assertThat(metrics.get("systa.reading.last").unit()).isEqualTo("seconds");
        assertThat(metrics).containsKeys("systa.boiler.on", "systa.boiler.operating.hours", "systa.boiler.starts",
                "jvm.memory.used", "jvm.memory.max", "jvm.threads.live", "process.uptime", "process.cpu.usage");
        // only the allowed meters: no GC, class loading, disk, file descriptors, ...
        assertThat(metrics.keySet()).allMatch(name -> name.startsWith("systa.") || name.startsWith("jvm.memory.")
                || List.of("jvm.threads.live", "process.uptime", "process.cpu.usage").contains(name));
        int series = metrics.values().stream().mapToInt(Pushed::series).sum();
        // 27 heating series; JVM memory used/committed/max per pool (8 here) and after GC, threads, CPU, uptime: 55
        assertThat(series).isBetween(27 + 4, 70);
    }
}
