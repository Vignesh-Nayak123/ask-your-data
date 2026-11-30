package com.askdata.config;

import java.net.http.HttpClient;
import java.time.Duration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import com.askdata.generator.English2SqlGenerator;
import com.askdata.generator.GatewaySqlGenerator;
import com.askdata.generator.SqlGenerator;
import com.askdata.generator.StubSqlGenerator;

/** Creates the one {@link SqlGenerator} named by the {@code askdata.generator} setting. */
@Configuration
public class GeneratorConfig {

    @Bean
    public SqlGenerator sqlGenerator(AskDataProperties props, RestClient.Builder builder) {
        return switch (props.generator()) {
            case "english2sql" -> new English2SqlGenerator(
                    restClient(builder, props.english2sql().baseUrl(), props.english2sql().timeoutSeconds()));
            case "gateway" -> {
                String apiKey = props.gateway().apiKey();
                if (apiKey != null && !apiKey.isBlank()) {
                    builder.defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey);
                }
                yield new GatewaySqlGenerator(
                        restClient(builder, props.gateway().baseUrl(), props.gateway().timeoutSeconds()),
                        props.gateway().model());
            }
            case "stub" -> new StubSqlGenerator();
            default -> throw new IllegalStateException(
                    "askdata.generator must be english2sql, gateway or stub, not: " + props.generator());
        };
    }

    private static RestClient restClient(RestClient.Builder builder, String baseUrl, int readTimeoutSeconds) {
        HttpClient http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(readTimeoutSeconds));
        return builder.baseUrl(baseUrl).requestFactory(factory).build();
    }
}
