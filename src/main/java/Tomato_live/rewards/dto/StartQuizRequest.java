package Tomato_live.rewards.dto;

import Tomato_live.rewards.QuizDifficulty;

import jakarta.validation.constraints.NotNull;


public record StartQuizRequest(

        @NotNull(message = "Quiz difficulty is required")
        QuizDifficulty difficulty

) {
}