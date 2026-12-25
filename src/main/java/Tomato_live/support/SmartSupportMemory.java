package Tomato_live.support;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class SmartSupportMemory {

    private final JdbcTemplate jdbc;


    public SmartSupportMemory(JdbcTemplate jdbc) {

        this.jdbc = jdbc;
    }


    // ==========================================
    // LEARN FROM CUSTOMER PREFERENCES
    // ==========================================

    public LearningProfile learn(

            UUID customerId,

            String message

    ) {

        String text = message == null

                ? ""

                : message.toLowerCase(Locale.ROOT);


        String language =
                detectLanguage(text);


        String style =
                detectStyle(text);


        int feedback =

                contains(

                        text,

                        "samajh nahi",

                        "samaj nahi",

                        "samjh nahi",

                        "samja nahi",

                        "did not understand",

                        "didn't understand",

                        "not understood",

                        "still confused",

                        "wrong answer",

                        "not correct",

                        "समझ नहीं"

                )

                ? 1

                : 0;


        if (

                !"AUTO".equals(language)

                ||

                !"AUTO".equals(style)

                ||

                feedback > 0

        ) {

            jdbc.update(

                    """
                    INSERT INTO ai_learning_memory (

                        customer_id,

                        preferred_language,

                        explanation_style,

                        feedback_count

                    )

                    VALUES (?, ?, ?, ?)

                    ON CONFLICT (customer_id)

                    DO UPDATE SET

                        preferred_language =

                            CASE

                                WHEN EXCLUDED.preferred_language = 'AUTO'

                                THEN ai_learning_memory.preferred_language

                                ELSE EXCLUDED.preferred_language

                            END,


                        explanation_style =

                            CASE

                                WHEN EXCLUDED.explanation_style = 'AUTO'

                                THEN ai_learning_memory.explanation_style

                                ELSE EXCLUDED.explanation_style

                            END,


                        feedback_count =

                            ai_learning_memory.feedback_count

                            + EXCLUDED.feedback_count,


                        updated_at = clock_timestamp()
                    """,

                    customerId,

                    language,

                    style,

                    feedback
            );
        }


        return getProfile(customerId);
    }


    // ==========================================
    // READ SAVED MEMORY
    // ==========================================

    public LearningProfile getProfile(UUID customerId) {

        return jdbc.query(

                """
                SELECT

                    preferred_language,

                    explanation_style,

                    feedback_count

                FROM ai_learning_memory

                WHERE customer_id = ?
                """,

                (rs, rowNum) -> new LearningProfile(

                        rs.getString("preferred_language"),

                        rs.getString("explanation_style"),

                        rs.getInt("feedback_count")
                ),

                customerId

        ).stream()

                .findFirst()

                .orElse(

                        new LearningProfile(

                                "AUTO",

                                "AUTO",

                                0
                        )
                );
    }


    // ==========================================
    // ENRICH CONVERSATION CONTEXT
    // ==========================================

    public SmartSupportService.ChatRequest enrichRequest(

            SmartSupportService.ChatRequest request,

            LearningProfile profile

    ) {

        List<SmartSupportService.ChatTurn> history =

                new ArrayList<>();


        history.add(

                new SmartSupportService.ChatTurn(

                        "user",

                        "My saved learning preferences: "

                                + profile.instruction()
                )
        );


        if (request.history() != null) {

            int offset = Math.max(

                    0,

                    request.history().size() - 11
            );


            for (

                    int i = offset;

                    i < request.history().size();

                    i++

            ) {

                var turn =
                        request.history().get(i);


                if (turn != null) {

                    history.add(turn);
                }
            }
        }


        return new SmartSupportService.ChatRequest(

                request.question(),

                List.copyOf(history),

                request.topic(),

                request.orderId(),

                request.attemptId(),

                request.questionNumber()
        );
    }


    // ==========================================
    // LANGUAGE PREFERENCES
    // ==========================================

    private String detectLanguage(String text) {

        if (contains(

                text,

                "in hinglish",

                "hinglish mein",

                "hinglish mai",

                "use hinglish",

                "hinglish me"

        )) {

            return "HINGLISH";
        }


        if (contains(

                text,

                "in hindi",

                "hindi mein",

                "hindi mai",

                "hindi me",

                "हिंदी में"

        )) {

            return "HINDI";
        }


        if (contains(

                text,

                "in english",

                "english mein",

                "english mai",

                "simple english",

                "use english"

        )) {

            return "ENGLISH";
        }


        return "AUTO";
    }


    // ==========================================
    // EXPLANATION PREFERENCES
    // ==========================================

    private String detectStyle(String text) {

        if (contains(

                text,

                "different approach",

                "different method",

                "another method",

                "alternative method",

                "another approach",

                "samajh nahi",

                "samaj nahi",

                "samjh nahi",

                "samja nahi",

                "did not understand",

                "didn't understand",

                "dusre method",

                "doosre method",

                "दूसरे तरीके"

        )) {

            return "ALTERNATIVE";
        }


        if (contains(

                text,

                "simple example",

                "simple words",

                "simple english",

                "simpler",

                "easy way",

                "easy language",

                "beginner friendly",

                "basic se",

                "simple tarike",

                "simple way"

        )) {

            return "SIMPLE";
        }


        if (contains(

                text,

                "step by step",

                "step-by-step",

                "in detail",

                "detailed explanation",

                "detail mein",

                "deep explanation"

        )) {

            return "DETAILED";
        }


        if (contains(

                text,

                "short answer",

                "briefly",

                "in short",

                "concise answer",

                "short mein"

        )) {

            return "SHORT";
        }


        return "AUTO";
    }


    private boolean contains(

            String text,

            String... keywords

    ) {

        for (String keyword : keywords) {

            if (text.contains(keyword)) {

                return true;
            }
        }

        return false;
    }


    // ==========================================
    // ADAPTIVE LEARNING PROFILE
    // ==========================================

    public record LearningProfile(

            String language,

            String style,

            int feedbackCount

    ) {

        public String instruction() {

            String languageInstruction = switch (language) {

                case "HINDI" ->

                        "Respond in simple Hindi.";

                case "HINGLISH" ->

                        "Respond in natural Hinglish.";

                case "ENGLISH" ->

                        "Respond in simple English.";

                default ->

                        "Match the customer's current language.";
            };


            String styleInstruction = switch (style) {

                case "SIMPLE" ->

                        "Use beginner-friendly explanations and simple examples.";

                case "DETAILED" ->

                        "Explain step by step with clear reasoning.";

                case "SHORT" ->

                        "Give concise but useful answers.";

                case "ALTERNATIVE" ->

                        "Avoid repeating a previous failed explanation. "

                                + "Use another method, analogy or simpler example.";

                default ->

                        "Adapt the explanation to the customer's understanding.";
            };


            return languageInstruction

                    + " "

                    + styleInstruction;
        }
    }
}