package Tomato_live.rewards;

import java.math.BigDecimal;


public enum QuizDifficulty {

    EASY(

            1,

            20,

            new BigDecimal("30.00")
    ),

    MEDIUM(

            10,

            100,

            new BigDecimal("60.00")
    ),

    HARD(

            50,

            500,

            new BigDecimal("100.00")
    );


    private final int minimumOperand;

    private final int maximumOperand;

    private final BigDecimal reward;


    QuizDifficulty(

            int minimumOperand,

            int maximumOperand,

            BigDecimal reward

    ) {

        this.minimumOperand = minimumOperand;

        this.maximumOperand = maximumOperand;

        this.reward = reward;
    }


    public int getMinimumOperand() {

        return minimumOperand;
    }


    public int getMaximumOperand() {

        return maximumOperand;
    }


    public BigDecimal getReward() {

        return reward;
    }
}