package Tomato_live.support;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;

import java.time.Instant;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import java.util.regex.Pattern;

@Service
public class SmartMathAssistant {

    private static final String NUMBER =
            "(-?\\d{1,15}(?:\\.\\d{1,8})?)";


    private static final String PREFIX =

            "(?:(?:explain|expalin|calculate|solve|evaluate|what is|find|samjhao|batao)\\s+)?";


    private static final Pattern BINARY_PATTERN =

            Pattern.compile(

                    "^" + PREFIX

                            + NUMBER

                            + "\\s*([+\\-*/%×÷])\\s*"

                            + NUMBER

                            + "\\s*[?=.]?$",

                    Pattern.CASE_INSENSITIVE
            );


    private static final Pattern PERCENTAGE_PATTERN =

            Pattern.compile(

                    "^" + PREFIX

                            + NUMBER

                            + "\\s*(?:%|percent)\\s+of\\s+"

                            + NUMBER

                            + "\\s*[?=.]?$",

                    Pattern.CASE_INSENSITIVE
            );


    // ==========================================
    // SOLVE STANDALONE CALCULATIONS
    // ==========================================

    public Optional<SmartSupportService.ChatResponse> tryAnswer(

            String question,

            SmartSupportMemory.LearningProfile profile

    ) {

        if (question == null || question.isBlank()) {

            return Optional.empty();
        }


        String text = question.strip()

                .toLowerCase(Locale.ROOT);


        boolean hinglish =

                "HINGLISH".equals(profile.language())

                ||

                containsHindiWords(text);


        boolean hindi =
                "HINDI".equals(profile.language());


        var percentageMatcher =

                PERCENTAGE_PATTERN.matcher(text);


        if (percentageMatcher.matches()) {

            BigDecimal percentage =

                    new BigDecimal(
                            percentageMatcher.group(1)
                    );


            BigDecimal value =

                    new BigDecimal(
                            percentageMatcher.group(2)
                    );


            return Optional.of(

                    percentage(

                            percentage,

                            value,

                            hinglish,

                            hindi
                    )
            );
        }


        var matcher =
                BINARY_PATTERN.matcher(text);


        if (!matcher.matches()) {

            return Optional.empty();
        }


        BigDecimal first =

                new BigDecimal(
                        matcher.group(1)
                );


        String operator =
                matcher.group(2);


        BigDecimal second =

                new BigDecimal(
                        matcher.group(3)
                );


        return Optional.of(

                solve(

                        first,

                        second,

                        operator,

                        hinglish,

                        hindi
                )
        );
    }


    // ==========================================
    // ARITHMETIC OPERATIONS
    // ==========================================

    private SmartSupportService.ChatResponse solve(

            BigDecimal first,

            BigDecimal second,

            String operator,

            boolean hinglish,

            boolean hindi

    ) {

        String a = format(first);

        String b = format(second);


        String answer;


        switch (operator) {

            case "+" -> {

                BigDecimal result =
                        first.add(second);


                answer =

                        "Addition\n\n"

                                + a + " + " + b

                                + " = " + format(result)

                                + "\n\n"

                                + translate(

                                        "Addition combines two numbers into their total.",

                                        "Addition mein dono numbers ko jodte hain.",

                                        "जोड़ में दोनों संख्याओं को मिलाकर उनका योग निकालते हैं।",

                                        hinglish,

                                        hindi
                                );
            }


            case "-" -> {

                BigDecimal result =
                        first.subtract(second);


                answer =

                        "Subtraction\n\n"

                                + a + " - " + b

                                + " = " + format(result)

                                + "\n\n"

                                + translate(

                                        "Subtraction finds the difference between two numbers.",

                                        "Subtraction mein pehle number se doosra number ghata dete hain.",

                                        "घटाव में पहली संख्या से दूसरी संख्या घटाते हैं।",

                                        hinglish,

                                        hindi
                                );
            }


            case "*", "×" -> {

                BigDecimal result =
                        first.multiply(second);


                answer =

                        "Multiplication\n\n"

                                + a + " × " + b

                                + " = " + format(result)

                                + "\n\n"

                                + translate(

                                        "Multiplication calculates the product of two numbers.",

                                        "Multiplication mein dono numbers ka product calculate karte hain.",

                                        "गुणा में दोनों संख्याओं का गुणनफल निकालते हैं।",

                                        hinglish,

                                        hindi
                                );
            }


            case "/", "÷" -> {

                if (second.signum() == 0) {

                    answer = translate(

                            "Division by zero is undefined in ordinary arithmetic.",

                            "Kisi bhi number ko zero se divide karna ordinary mathematics mein undefined hota hai.",

                            "सामान्य गणित में शून्य से भाग देना अपरिभाषित है।",

                            hinglish,

                            hindi
                    );


                } else {

                    BigDecimal result;

                    boolean rounded = false;


                    try {

                        result = first.divide(second);

                    } catch (ArithmeticException exception) {

                        result = first.divide(

                                second,

                                10,

                                RoundingMode.HALF_UP
                        );

                        rounded = true;
                    }


                    answer =

                            "Division\n\n"

                                    + a + " ÷ " + b

                                    + (rounded ? " ≈ " : " = ")

                                    + format(result)

                                    + "\n\n"

                                    + translate(

                                            "Division calculates how much one number contains of another.",

                                            "Division mein calculate karte hain ki ek number doosre number ke kitne parts ke barabar hai.",

                                            "भाग से पता चलता है कि एक संख्या दूसरी संख्या की कितनी गुना है।",

                                            hinglish,

                                            hindi
                                    );
                }
            }


            case "%" -> {

                return modulo(

                        first,

                        second,

                        hinglish,

                        hindi
                );
            }


            default -> {

                answer =

                        "Please provide a valid mathematical expression.";
            }
        }


        return response(answer);
    }


    // ==========================================
    // MODULO OPERATOR
    // ==========================================

    private SmartSupportService.ChatResponse modulo(

            BigDecimal first,

            BigDecimal second,

            boolean hinglish,

            boolean hindi

    ) {

        if (second.signum() == 0) {

            return response(

                    translate(

                            "The remainder operation is undefined when the divisor is zero.",

                            "Zero divisor ke saath modulo operation undefined hota hai.",

                            "शून्य भाजक होने पर शेषफल अपरिभाषित होता है।",

                            hinglish,

                            hindi
                    )
            );
        }


        BigDecimal quotient =

                first.divideToIntegralValue(second);


        BigDecimal remainder =

                first.remainder(second);


        String a = format(first);

        String b = format(second);

        String q = format(quotient);

        String r = format(remainder);


        String explanation = translate(

                "In programming, the % operator returns the remainder after division.",

                "Programming mein % operator division ke baad bacha hua remainder return karta hai.",

                "प्रोग्रामिंग में % ऑपरेटर भाग देने के बाद बचा हुआ शेषफल देता है।",

                hinglish,

                hindi
        );


        BigDecimal percentageResult =

                first.movePointLeft(2)
                        .multiply(second);


        String answer =

                explanation

                        + "\n\n"

                        + "Step 1: Integer quotient = "

                        + q

                        + "\n\n"

                        + "Step 2: "

                        + b + " × " + q

                        + " = "

                        + format(second.multiply(quotient))

                        + "\n\n"

                        + "Step 3: Remainder = "

                        + a + " - "

                        + format(second.multiply(quotient))

                        + " = " + r

                        + "\n\n"

                        + "Final answer: "

                        + a + " % " + b

                        + " = " + r

                        + "\n\n"

                        + translate(

                                "Note: If you meant percentage instead, ",

                                "Agar tum percentage ki baat kar rahe ho, to ",

                                "यदि आपका मतलब प्रतिशत से है, तो ",

                                hinglish,

                                hindi
                        )

                        + a + "% of " + b

                        + " = "

                        + format(percentageResult)

                        + ".";


        return response(answer);
    }


    // ==========================================
    // PERCENTAGE CALCULATION
    // ==========================================

    private SmartSupportService.ChatResponse percentage(

            BigDecimal percentage,

            BigDecimal value,

            boolean hinglish,

            boolean hindi

    ) {

        BigDecimal result =

                percentage.movePointLeft(2)

                        .multiply(value);


        String answer = translate(

                "Percentage means a value out of 100.",

                "Percentage ka matlab hota hai 100 mein se value.",

                "प्रतिशत का मतलब 100 में से मान होता है।",

                hinglish,

                hindi

        )

        + "\n\n"

        + format(percentage)

        + "% of "

        + format(value)

        + "\n\n"

        + "= ("

        + format(percentage)

        + " / 100) × "

        + format(value)

        + "\n\n"

        + "= "

        + format(result);


        return response(answer);
    }


    // ==========================================
    // HELPER METHODS
    // ==========================================

    private String translate(

            String english,

            String hinglishText,

            String hindiText,

            boolean hinglish,

            boolean hindi

    ) {

        if (hindi) {

            return hindiText;
        }


        return hinglish

                ? hinglishText

                : english;
    }


    private boolean containsHindiWords(String text) {

        return text.contains("samjhao")

                || text.contains("batao")

                || text.contains("kaise");
    }


    private String format(BigDecimal number) {

        return number.stripTrailingZeros()

                .toPlainString();
    }


    private SmartSupportService.ChatResponse response(

            String answer

    ) {

        return new SmartSupportService.ChatResponse(

                answer,

                "CALCULATED",

                "GENERAL",

                null,

                null,

                null,

                List.of(),

                Instant.now()
        );
    }
}