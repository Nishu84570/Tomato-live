package Tomato_live.ai;

import Tomato_live.support.SupportPrompt;
import Tomato_live.support.SupportToolRegistry;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Qualifier;

import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

import java.net.URI;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import java.time.Duration;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import java.util.concurrent.Semaphore;


@Component
public class AiProviderClient {

    private static final Logger log =

            LoggerFactory.getLogger(
                    AiProviderClient.class
            );


    private static final String GEMINI_BASE_URL =

            "https://generativelanguage.googleapis.com/v1beta/models/";


    private final HttpClient httpClient;

    private final JsonMapper jsonMapper;

    private final AiProperties properties;

    private final Semaphore concurrencyLimiter;


    public AiProviderClient(

            @Qualifier("tomatoAiHttpClient")
            HttpClient httpClient,

            JsonMapper jsonMapper,

            AiProperties properties

    ) {

        this.httpClient = httpClient;

        this.jsonMapper = jsonMapper;

        this.properties = properties;

        this.concurrencyLimiter = new Semaphore(

                Math.max(

                        1,

                        Math.min(

                                100,

                                properties.maxConcurrentRequests()
                        )
                )
        );
    }


    // =====================================================
    // SELECT TOOLS USING ACTUAL GEMINI FUNCTION CALLING
    // =====================================================

    public List<String> selectTools(

            String question,

            List<SupportToolRegistry.ToolDefinition>
                    availableTools

    ) {

        if (!properties.isAvailable()

                || availableTools.isEmpty()) {

            return List.of();
        }


        // Prevent excessive concurrent AI calls.

        if (!concurrencyLimiter.tryAcquire()) {

            log.debug(

                    "AI concurrency limit reached"
            );

            return List.of();
        }


        try {

            String model = properties.model();


            if (model == null

                    || !model.matches("[a-zA-Z0-9._-]+")) {

                log.warn(

                        "Invalid AI model configuration"
                );

                return List.of();
            }


            List<Map<String, Object>> declarations =

                    new ArrayList<>();


            List<String> allowedNames =

                    new ArrayList<>();


            for (var tool : availableTools) {

                declarations.add(

                        Map.of(

                                "name",

                                tool.name(),

                                "description",

                                tool.description()
                        )
                );


                allowedNames.add(tool.name());
            }


            // No customer IDs or order IDs are exposed
            // as model-controlled function arguments.

            Map<String, Object> payload = Map.of(

                    "systemInstruction",

                    Map.of(

                            "parts",

                            List.of(

                                    Map.of(

                                            "text",

                                            SupportPrompt.TOOL_SELECTION_PROMPT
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

                                                    SupportPrompt
                                                            .sanitizeQuestion(
                                                                    question
                                                            )
                                            )
                                    )
                            )
                    ),


                    "tools",

                    List.of(

                            Map.of(

                                    "functionDeclarations",

                                    declarations
                            )
                    ),


                    "toolConfig",

                    Map.of(

                            "functionCallingConfig",

                            Map.of(

                                    "mode",

                                    "ANY",

                                    "allowedFunctionNames",

                                    allowedNames
                            )
                    ),


                    "generationConfig",

                    Map.of(

                            "maxOutputTokens",

                            1024
                    )
            );


            String requestBody =

                    jsonMapper.writeValueAsString(payload);


            HttpRequest request = HttpRequest.newBuilder()

                    .uri(

                            URI.create(

                                    GEMINI_BASE_URL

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

                            HttpRequest.BodyPublishers

                                    .ofString(requestBody)
                    )

                    .build();


            HttpResponse<String> response =

                    httpClient.send(

                            request,

                            HttpResponse.BodyHandlers.ofString()
                    );


            if (response.statusCode() < 200

                    || response.statusCode() >= 300) {

                // Do not log API keys, private questions,
                // or provider response bodies.

                log.warn(

                        "AI provider returned HTTP {}",

                        response.statusCode()
                );

                return List.of();
            }


            GeminiResponse geminiResponse =

                    jsonMapper.readValue(

                            response.body(),

                            GeminiResponse.class
                    );


            return extractAllowedTools(

                    geminiResponse,

                    Set.copyOf(allowedNames)
            );


        } catch (InterruptedException exception) {

            Thread.currentThread().interrupt();

            return List.of();


        } catch (Exception exception) {

            log.warn(

                    "AI tool selection failed: {}",

                    exception.getClass().getSimpleName()
            );

            return List.of();


        } finally {

            concurrencyLimiter.release();
        }
    }


    // =====================================================
    // EXTRACT AND VALIDATE MODEL FUNCTION CALLS
    // =====================================================

    private List<String> extractAllowedTools(

            GeminiResponse response,

            Set<String> allowedNames

    ) {

        if (response == null

                || response.candidates() == null

                || response.candidates().isEmpty()) {

            return List.of();
        }


        Candidate candidate = response

                .candidates()

                .getFirst();


        if (candidate == null

                || candidate.content() == null

                || candidate.content().parts() == null) {

            return List.of();
        }


        Set<String> selectedTools =

                new LinkedHashSet<>();


        for (Part part : candidate.content().parts()) {

            if (part == null

                    || part.functionCall() == null) {

                continue;
            }


            FunctionCall call = part.functionCall();


            if (call.name() == null

                    || !allowedNames.contains(call.name())) {

                continue;
            }


            // These support tools take no model-supplied
            // arguments. Server binds the authorized order.

            if (call.args() != null

                    && !call.args().isEmpty()) {

                continue;
            }


            selectedTools.add(call.name());
        }


        return List.copyOf(selectedTools);
    }


    // =====================================================
    // GEMINI RESPONSE DTOS
    // =====================================================

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GeminiResponse(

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

            @JsonProperty("functionCall")
            FunctionCall functionCall

    ) {
    }


    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FunctionCall(

            String name,

            Map<String, Object> args

    ) {
    }
}