package Tomato_live.support;

import Tomato_live.ai.AiProperties;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

import java.net.URI;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import java.time.Duration;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import java.util.concurrent.Semaphore;

@Component
public class SmartSupportModel {

    private static final String BASE_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/";

    private final HttpClient httpClient;

    private final JsonMapper jsonMapper;

    private final AiProperties properties;

    private final Semaphore limiter;


    public SmartSupportModel(

            @Qualifier("tomatoAiHttpClient")
            HttpClient httpClient,

            JsonMapper jsonMapper,

            AiProperties properties

    ) {

        this.httpClient = httpClient;

        this.jsonMapper = jsonMapper;

        this.properties = properties;

        this.limiter = new Semaphore(

                Math.max(
                        1,
                        Math.min(
                                100,
                                properties.maxConcurrentRequests()
                        )
                )
        );
    }


    public Optional<String> generate(

            String instruction,

            String prompt,

            int maxTokens

    ) {

        if (!properties.isAvailable()) {

            return Optional.empty();
        }


        String model = properties.model();


        if (
                model == null ||
                !model.matches("[a-zA-Z0-9._-]+")
        ) {

            return Optional.empty();
        }


        if (!limiter.tryAcquire()) {

            return Optional.empty();
        }


        try {

            Map<String, Object> body = Map.of(

                    "systemInstruction",

                    Map.of(

                            "parts",

                            List.of(
                                    Map.of(
                                            "text",
                                            instruction
                                    )
                            )
                    ),

                    "contents",

                    List.of(

                            Map.of(

                                    "role",
                                    "user",

                                    "parts",

                                    List.of(
                                            Map.of(
                                                    "text",
                                                    prompt
                                            )
                                    )
                            )
                    ),

                    "generationConfig",

                    Map.of(

                            "temperature", 0.4,

                            "maxOutputTokens",

                            Math.max(
                                    128,
                                    Math.min(4096, maxTokens)
                            )
                    )
            );


            HttpRequest request = HttpRequest.newBuilder()

                    .uri(
                            URI.create(
                                    BASE_URL
                                            + model
                                            + ":generateContent"
                            )
                    )

                    .timeout(

                            Duration.ofSeconds(

                                    Math.max(
                                            1,
                                            Math.min(
                                                    30,
                                                    properties.timeoutSeconds()
                                            )
                                    )
                            )
                    )

                    .header(
                            "Content-Type",
                            "application/json"
                    )

                    .header(
                            "x-goog-api-key",
                            properties.apiKey()
                    )

                    .POST(

                            HttpRequest.BodyPublishers.ofString(

                                    jsonMapper.writeValueAsString(body)
                            )
                    )

                    .build();


            HttpResponse<String> response = httpClient.send(

                    request,

                    HttpResponse.BodyHandlers.ofString()
            );


            if (
                    response.statusCode() < 200 ||
                    response.statusCode() >= 300
            ) {

                return Optional.empty();
            }


            ModelResponse result = jsonMapper.readValue(

                    response.body(),

                    ModelResponse.class
            );


            if (
                    result.candidates() == null ||
                    result.candidates().isEmpty()
            ) {

                return Optional.empty();
            }


            Candidate candidate =
                    result.candidates().getFirst();


            if (
                    candidate.content() == null ||
                    candidate.content().parts() == null
            ) {

                return Optional.empty();
            }


            StringBuilder text = new StringBuilder();


            for (Part part : candidate.content().parts()) {

                if (
                        part.text() != null &&
                        !Boolean.TRUE.equals(part.thought())
                ) {

                    text.append(part.text());
                }
            }


            String answer = text.toString().strip();


            return answer.isBlank()

                    ? Optional.empty()

                    : Optional.of(answer);


        } catch (InterruptedException exception) {

            Thread.currentThread().interrupt();

            return Optional.empty();


        } catch (Exception exception) {

            return Optional.empty();


        } finally {

            limiter.release();
        }
    }


    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ModelResponse(

            List<Candidate> candidates

    ) {
    }


    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Candidate(

            Content content

    ) {
    }


    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Content(

            List<Part> parts

    ) {
    }


    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Part(

            String text,

            Boolean thought

    ) {
    }
}