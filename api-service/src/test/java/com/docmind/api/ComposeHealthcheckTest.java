package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * Checks the compose file as data rather than by eye: every service that needs Postgres or Kafka
 * waits for it to be <em>healthy</em>, not merely started, and the infrastructure services define
 * the healthcheck that makes that possible.
 *
 * <p>It lives in this module because this is where a YAML parser is on the test classpath, and it
 * reads the file from the repository root. Surefire runs with the module directory as its working
 * directory, so the file is one level up.
 */
class ComposeHealthcheckTest {

    private static Map<String, Object> services;

    @BeforeAll
    @SuppressWarnings("unchecked")
    static void loadComposeFile() throws IOException {
        Path compose = Path.of(System.getProperty("user.dir")).resolve("../docker-compose.yml")
                .normalize();
        assertTrue(Files.exists(compose), "docker-compose.yml must be at the repository root: "
                + compose);
        try (InputStream stream = Files.newInputStream(compose)) {
            Map<String, Object> root = new Yaml().load(stream);
            assertNotNull(root, "the compose file must parse");
            services = (Map<String, Object>) root.get("services");
            assertNotNull(services, "the compose file must declare services");
        }
    }

    @Test
    void everyServiceIsDeclared() {
        assertEquals(List.of("api-service", "indexer-service", "kafka", "postgres"),
                services.keySet().stream().sorted().toList());
    }

    @Test
    @SuppressWarnings("unchecked")
    void infrastructureServicesSayWhenTheyAreReady() {
        for (String name : List.of("postgres", "kafka")) {
            Map<String, Object> service = (Map<String, Object>) services.get(name);
            Map<String, Object> healthcheck = (Map<String, Object>) service.get("healthcheck");
            assertNotNull(healthcheck, name + " must declare a healthcheck");
            assertNotNull(healthcheck.get("test"), name + " needs a test command");
            assertNotNull(healthcheck.get("retries"), name + " needs a retry budget");
            assertNotNull(healthcheck.get("start_period"),
                    name + " needs a start period, or the first checks fail while it boots");
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void theServicesWaitForAHealthyDependency() {
        for (String name : List.of("api-service", "indexer-service")) {
            Map<String, Object> service = (Map<String, Object>) services.get(name);
            Map<String, Object> dependsOn = (Map<String, Object>) service.get("depends_on");
            assertNotNull(dependsOn, name + " must declare depends_on");
            for (String dependency : List.of("postgres", "kafka")) {
                Map<String, Object> condition = (Map<String, Object>) dependsOn.get(dependency);
                assertNotNull(condition, name + " must depend on " + dependency
                        + " as a mapping, not a list: a list only orders the start");
                assertEquals("service_healthy", condition.get("condition"),
                        name + " must wait until " + dependency + " is healthy");
            }
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void theApplicationsReportTheirOwnLiveness() {
        for (String name : List.of("api-service", "indexer-service")) {
            Map<String, Object> service = (Map<String, Object>) services.get(name);
            Map<String, Object> healthcheck = (Map<String, Object>) service.get("healthcheck");
            assertNotNull(healthcheck, name + " should be checkable, so compose can wait on it");
            List<Object> test = (List<Object>) healthcheck.get("test");
            assertNotNull(test);
            assertTrue(String.join(" ", test.stream().map(String::valueOf).toList())
                            .contains("/dev/tcp/"),
                    name + " is checked with a port probe: the JRE image ships no curl or wget");
        }
    }
}
