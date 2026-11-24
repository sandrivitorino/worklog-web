package com.worklog.worklog.config;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.net.InetSocketAddress;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Chamadas ao Gemini e ao GitHub acontecem dentro de transacoes (e, ao publicar, segurando a trava da linha).
 * Sem timeout, uma conexao travada prenderia a conexao do banco e a trava para sempre.
 */
class HttpTimeoutTest {

    @SpringBootTest
    @ActiveProfiles("test")
    @org.junit.jupiter.api.Nested
    class Configured {

        @Autowired
        Environment env;

        @Test
        void application_defines_connect_and_read_timeouts() {
            Duration connect = env.getProperty("spring.http.clients.connect-timeout", Duration.class);
            Duration read = env.getProperty("spring.http.clients.read-timeout", Duration.class);

            assertThat(connect).isNotNull().isLessThanOrEqualTo(Duration.ofSeconds(10));
            assertThat(read).isNotNull().isLessThanOrEqualTo(Duration.ofSeconds(60));
        }
    }

    @SpringBootTest(properties = "spring.http.clients.read-timeout=500ms")
    @ActiveProfiles("test")
    @org.junit.jupiter.api.Nested
    class Applied {

        @Autowired
        RestClient.Builder builder;

        HttpServer slow;

        @AfterEach
        void stop() {
            if (slow != null) slow.stop(0);
        }

        @Test
        void builder_used_by_the_clients_gives_up_on_a_hung_server() throws Exception {
            slow = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            slow.createContext("/", exchange -> {
                try {
                    Thread.sleep(5000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                exchange.sendResponseHeaders(200, -1);
                exchange.close();
            });
            slow.start();
            RestClient client = builder.baseUrl("http://127.0.0.1:" + slow.getAddress().getPort()).build();

            Instant start = Instant.now();
            assertThatThrownBy(() -> client.get().uri("/").retrieve().toBodilessEntity())
                    .isInstanceOf(ResourceAccessException.class);
            assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofSeconds(4));
        }
    }
}
