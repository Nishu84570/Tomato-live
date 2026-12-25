package Tomato_live.rewards;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.List;
import java.util.UUID;


public record QuizQuestion(

        UUID id,

        int position,

        String question,

        List<String> options,

        @JsonIgnore
        int correctIndex

) {

    public QuizQuestion {

        options = List.copyOf(options);
    }


    public PublicQuestion toPublicQuestion() {

        return new PublicQuestion(

                id,

                position,

                question,

                options
        );
    }


    public record PublicQuestion(

            UUID id,

            int position,

            String question,

            List<String> options

    ) {
    }
}