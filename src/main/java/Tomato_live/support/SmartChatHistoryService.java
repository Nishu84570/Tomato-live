package Tomato_live.support;

import org.springframework.http.HttpStatus;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Transactional;

import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.OffsetDateTime;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

@Service
public class SmartChatHistoryService {

    private static final int CHAT_PAGE_SIZE = 50;

    private static final int MESSAGE_PAGE_SIZE = 100;

    private static final int MODEL_CONTEXT_SIZE = 12;


    private final JdbcTemplate jdbc;


    public SmartChatHistoryService(JdbcTemplate jdbc) {

        this.jdbc = jdbc;
    }


    // ==========================================
    // CREATE CONVERSATION
    // ==========================================

    @Transactional
    public Conversation create(

            UUID customerId,

            String firstQuestion

    ) {

        String title = generateTitle(firstQuestion);


        return jdbc.query(

                """
                INSERT INTO ai_chat_conversations (

                    customer_id,

                    title

                )

                VALUES (?, ?)

                RETURNING *
                """,

                CONVERSATION_MAPPER,

                customerId,

                title

        ).stream().findFirst()

                .orElseThrow();
    }


    // ==========================================
    // CONVERSATION HISTORY
    // ==========================================

    @Transactional(readOnly = true)
    public ConversationPage list(

            UUID customerId,

            int page

    ) {

        if (page < 0 || page > 10000) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Invalid conversation page"
            );
        }


        List<Conversation> result = jdbc.query(

                """
                SELECT *

                FROM ai_chat_conversations

                WHERE customer_id = ?

                ORDER BY

                    updated_at DESC,

                    id DESC

                LIMIT ?

                OFFSET ?
                """,

                CONVERSATION_MAPPER,

                customerId,

                CHAT_PAGE_SIZE + 1,

                (long) page * CHAT_PAGE_SIZE
        );


        boolean hasMore =
                result.size() > CHAT_PAGE_SIZE;


        List<Conversation> conversations =

                result.stream()

                        .limit(CHAT_PAGE_SIZE)

                        .toList();


        return new ConversationPage(

                conversations,

                page,

                hasMore
        );
    }


    // ==========================================
    // LOAD CONVERSATION
    // ==========================================

    @Transactional(readOnly = true)
    public ConversationDetails load(

            UUID customerId,

            UUID conversationId,

            Long beforeId

    ) {

        Conversation conversation =

                requireConversation(

                        customerId,

                        conversationId
                );


        List<ChatMessage> rows;


        if (beforeId == null) {

            rows = jdbc.query(

                    """
                    SELECT *

                    FROM ai_chat_messages

                    WHERE conversation_id = ?

                    ORDER BY id DESC

                    LIMIT ?
                    """,

                    MESSAGE_MAPPER,

                    conversationId,

                    MESSAGE_PAGE_SIZE + 1
            );

        } else {

            rows = jdbc.query(

                    """
                    SELECT *

                    FROM ai_chat_messages

                    WHERE conversation_id = ?

                      AND id < ?

                    ORDER BY id DESC

                    LIMIT ?
                    """,

                    MESSAGE_MAPPER,

                    conversationId,

                    beforeId,

                    MESSAGE_PAGE_SIZE + 1
            );
        }


        boolean hasMore =
                rows.size() > MESSAGE_PAGE_SIZE;


        List<ChatMessage> messages =

                new ArrayList<>(

                        rows.stream()

                                .limit(MESSAGE_PAGE_SIZE)

                                .toList()
                );


        Collections.reverse(messages);


        return new ConversationDetails(

                conversation,

                List.copyOf(messages),

                hasMore
        );
    }


    // ==========================================
    // BEGIN NEW CHAT TURN
    // ==========================================

    @Transactional
    public PendingTurn begin(

            UUID customerId,

            UUID conversationId,

            String question

    ) {

        Conversation conversation =

                lockConversation(

                        customerId,

                        conversationId
                );


        if (

                conversation.activeTurn() != null

                &&

                conversation.activeUntil() != null

                &&

                conversation.activeUntil()

                        .isAfter(Instant.now())

        ) {

            throw new ResponseStatusException(

                    HttpStatus.CONFLICT,

                    "A response is already being generated in this conversation."
            );
        }


        List<ChatMessage> recent = jdbc.query(

                """
                SELECT *

                FROM ai_chat_messages

                WHERE conversation_id = ?

                ORDER BY id DESC

                LIMIT ?
                """,

                MESSAGE_MAPPER,

                conversationId,

                MODEL_CONTEXT_SIZE
        );


        List<ChatMessage> ordered =

                new ArrayList<>(recent);


        Collections.reverse(ordered);


        List<SmartSupportService.ChatTurn> history =

                ordered.stream()

                        .map(message ->

                                new SmartSupportService.ChatTurn(

                                        message.role(),

                                        truncate(

                                                message.text(),

                                                1500
                                        )
                                )
                        )

                        .toList();


        ChatMessage previousAssistant = recent

                .stream()

                .filter(message ->

                        "assistant".equals(message.role())

                )

                .findFirst()

                .orElse(null);


        SmartSupportService.ChatRequest request =

                new SmartSupportService.ChatRequest(

                        question,

                        history,

                        previousAssistant == null

                                ? null

                                : previousAssistant.topic(),

                        previousAssistant == null

                                ? null

                                : previousAssistant.orderId(),

                        previousAssistant == null

                                ? null

                                : previousAssistant.attemptId(),

                        previousAssistant == null

                                ? null

                                : previousAssistant.questionNumber()
                );


        UUID turnId =
                UUID.randomUUID();


        ChatMessage userMessage = jdbc.query(

                """
                INSERT INTO ai_chat_messages (

                    conversation_id,

                    role,

                    content

                )

                VALUES (?, 'user', ?)

                RETURNING *
                """,

                MESSAGE_MAPPER,

                conversationId,

                question

        ).stream().findFirst()

                .orElseThrow();


        jdbc.update(

                """
                UPDATE ai_chat_conversations

                SET

                    active_turn = ?,

                    active_until =

                        clock_timestamp() + INTERVAL '3 minutes',

                    updated_at = clock_timestamp()

                WHERE id = ?

                  AND customer_id = ?
                """,

                turnId,

                conversationId,

                customerId
        );


        return new PendingTurn(

                turnId,

                conversationId,

                request,

                userMessage
        );
    }


    // ==========================================
    // SAVE AI RESPONSE
    // ==========================================

    @Transactional
    public ChatExchange finish(

            UUID customerId,

            PendingTurn turn,

            SmartSupportService.ChatResponse response

    ) {

        Conversation conversation =

                lockConversation(

                        customerId,

                        turn.conversationId()
                );


        if (!turn.turnId().equals(conversation.activeTurn())) {

            throw new ResponseStatusException(

                    HttpStatus.CONFLICT,

                    "This conversation request is no longer active."
            );
        }


        ChatMessage assistant = jdbc.query(

                """
                INSERT INTO ai_chat_messages (

                    conversation_id,

                    role,

                    content,

                    source,

                    topic,

                    order_id,

                    attempt_id,

                    question_number

                )

                VALUES (

                    ?,

                    'assistant',

                    ?,

                    ?,

                    ?,

                    ?,

                    ?,

                    ?

                )

                RETURNING *
                """,

                MESSAGE_MAPPER,

                turn.conversationId(),

                response.answer(),

                response.source(),

                response.topic(),

                response.orderId(),

                response.attemptId(),

                response.questionNumber()

        ).stream().findFirst()

                .orElseThrow();


        jdbc.update(

                """
                UPDATE ai_chat_conversations

                SET

                    active_turn = NULL,

                    active_until = NULL,

                    updated_at = clock_timestamp()

                WHERE id = ?

                  AND customer_id = ?

                  AND active_turn = ?
                """,

                turn.conversationId(),

                customerId,

                turn.turnId()
        );


        return new ChatExchange(

                turn.conversationId(),

                turn.userMessage(),

                assistant
        );
    }


    // ==========================================
    // RELEASE FAILED CHAT REQUEST
    // ==========================================

    @Transactional
    public void release(

            UUID customerId,

            PendingTurn turn

    ) {

        jdbc.update(

                """
                UPDATE ai_chat_conversations

                SET

                    active_turn = NULL,

                    active_until = NULL

                WHERE id = ?

                  AND customer_id = ?

                  AND active_turn = ?
                """,

                turn.conversationId(),

                customerId,

                turn.turnId()
        );
    }


    // ==========================================
    // DELETE CONVERSATION
    // ==========================================

    @Transactional
    public void delete(

            UUID customerId,

            UUID conversationId

    ) {

        int deleted = jdbc.update(

                """
                DELETE FROM ai_chat_conversations

                WHERE id = ?

                  AND customer_id = ?
                """,

                conversationId,

                customerId
        );


        if (deleted == 0) {

            throw new ResponseStatusException(

                    HttpStatus.NOT_FOUND,

                    "Conversation not found"
            );
        }
    }


    // ==========================================
    // OWNERSHIP VALIDATION
    // ==========================================

    private Conversation requireConversation(

            UUID customerId,

            UUID conversationId

    ) {

        return jdbc.query(

                """
                SELECT *

                FROM ai_chat_conversations

                WHERE id = ?

                  AND customer_id = ?
                """,

                CONVERSATION_MAPPER,

                conversationId,

                customerId

        ).stream().findFirst()

                .orElseThrow(() ->

                        new ResponseStatusException(

                                HttpStatus.NOT_FOUND,

                                "Conversation not found"
                        )
                );
    }


    // ==========================================
    // CONCURRENT CHAT PROTECTION
    // ==========================================

    private Conversation lockConversation(

            UUID customerId,

            UUID conversationId

    ) {

        return jdbc.query(

                """
                SELECT *

                FROM ai_chat_conversations

                WHERE id = ?

                  AND customer_id = ?

                FOR UPDATE
                """,

                CONVERSATION_MAPPER,

                conversationId,

                customerId

        ).stream().findFirst()

                .orElseThrow(() ->

                        new ResponseStatusException(

                                HttpStatus.NOT_FOUND,

                                "Conversation not found"
                        )
                );
    }


    // ==========================================
    // AUTOMATIC CHAT TITLE
    // ==========================================

    private String generateTitle(String question) {

        if (question == null || question.isBlank()) {

            return "New chat";
        }


        String title = question.strip()

                .replaceAll("\\s+", " ");


        if (title.length() > 65) {

            title = truncate(title, 62) + "...";
        }


        return title;
    }


    private String truncate(

            String value,

            int maximum

    ) {

        if (value == null) {

            return "";
        }


        if (value.length() <= maximum) {

            return value;
        }


        return value.substring(0, maximum);
    }


    // ==========================================
    // ROW MAPPERS
    // ==========================================

    private static final RowMapper<Conversation>
            CONVERSATION_MAPPER = (rs, rowNum) -> {

        OffsetDateTime activeUntil =

                rs.getObject(

                        "active_until",

                        OffsetDateTime.class
                );


        return new Conversation(

                rs.getObject("id", UUID.class),

                rs.getString("title"),

                rs.getObject(

                        "created_at",

                        OffsetDateTime.class

                ).toInstant(),

                rs.getObject(

                        "updated_at",

                        OffsetDateTime.class

                ).toInstant(),

                rs.getObject("active_turn", UUID.class),

                activeUntil == null

                        ? null

                        : activeUntil.toInstant()
        );
    };


    private static final RowMapper<ChatMessage>
            MESSAGE_MAPPER = (rs, rowNum) ->

            new ChatMessage(

                    rs.getLong("id"),

                    rs.getString("role"),

                    rs.getString("content"),

                    rs.getString("source"),

                    rs.getString("topic"),

                    rs.getObject("order_id", UUID.class),

                    rs.getObject("attempt_id", UUID.class),

                    rs.getObject(

                            "question_number",

                            Integer.class
                    ),

                    rs.getObject(

                            "created_at",

                            OffsetDateTime.class

                    ).toInstant()
            );


    // ==========================================
    // RESPONSE RECORDS
    // ==========================================

    public record Conversation(

            UUID id,

            String title,

            Instant createdAt,

            Instant updatedAt,

            UUID activeTurn,

            Instant activeUntil

    ) {
    }


    public record ConversationPage(

            List<Conversation> conversations,

            int page,

            boolean hasMore

    ) {
    }


    public record ChatMessage(

            long id,

            String role,

            String text,

            String source,

            String topic,

            UUID orderId,

            UUID attemptId,

            Integer questionNumber,

            Instant createdAt

    ) {
    }


    public record ConversationDetails(

            Conversation conversation,

            List<ChatMessage> messages,

            boolean hasMore

    ) {
    }


    public record PendingTurn(

            UUID turnId,

            UUID conversationId,

            SmartSupportService.ChatRequest request,

            ChatMessage userMessage

    ) {
    }


    public record ChatExchange(

            UUID conversationId,

            ChatMessage userMessage,

            ChatMessage assistantMessage

    ) {
    }
}