package Tomato_live.rewards;

import Tomato_live.ai.AiProperties;

import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.*;

@Component
public class AiQuizGenerator {

    public static final int QUESTION_COUNT = 25;

    public static final String SOURCE =
            "LOCAL_VERIFIED";

    private final SecureRandom random =
            new SecureRandom();

    public AiQuizGenerator() {
    }

    // Compatibility with existing test constructors.
    @Deprecated
    public AiQuizGenerator(
            HttpClient ignoredClient,
            JsonMapper ignoredMapper,
            AiProperties ignoredProperties
    ) {
    }

    public GeneratedQuiz generate(
            LocalDate day,
            QuizDifficulty difficulty
    ) {

        return generate(
                day,
                difficulty,
                Set.of()
        );
    }

    public GeneratedQuiz generate(
            LocalDate day,
            QuizDifficulty difficulty,
            Set<String> previousQuestions
    ) {

        Objects.requireNonNull(day);
        Objects.requireNonNull(difficulty);

        Set<String> used =
                new HashSet<>(previousQuestions);

        List<Draft> drafts =
                new ArrayList<>();

        // Generate twenty unique arithmetic questions.

        while (drafts.size() < 20) {

            Draft draft = arithmetic(difficulty);

            if (used.add(draft.question())) {

                drafts.add(draft);
            }
        }

        // Choose five GK questions according to difficulty.

        List<Fact> facts = switch (difficulty) {

            case EASY -> EASY_GK;

            case MEDIUM -> MEDIUM_GK;

            case HARD -> HARD_GK;
        };

        int start = (int) Math.floorMod(
                day.toEpochDay() * 5,
                facts.size()
        );

        for (
                int i = 0;
                i < facts.size()
                        && drafts.size() < QUESTION_COUNT;
                i++
        ) {

            Fact fact = facts.get(
                    (start + i) % facts.size()
            );

            if (used.add(fact.question())) {

                drafts.add(
                        new Draft(
                                fact.question(),
                                fact.answer(),
                                List.of(
                                        fact.wrong1(),
                                        fact.wrong2(),
                                        fact.wrong3()
                                )
                        )
                );
            }
        }

        if (drafts.size() != QUESTION_COUNT) {

            throw new IllegalStateException(
                    "Unable to build 25 unique questions"
            );
        }

        // Shuffle questions and answer options.

        Collections.shuffle(drafts, random);

        List<QuizQuestion> questions =
                new ArrayList<>();

        for (int i = 0; i < drafts.size(); i++) {

            Draft draft = drafts.get(i);

            List<String> options =
                    new ArrayList<>(draft.wrong());

            options.add(draft.answer());

            Collections.shuffle(options, random);

            questions.add(
                    new QuizQuestion(
                            UUID.randomUUID(),
                            i + 1,
                            draft.question(),
                            options,
                            options.indexOf(draft.answer())
                    )
            );
        }

        return new GeneratedQuiz(
                SOURCE,
                List.copyOf(questions)
        );
    }


    // =============================================
    // ARITHMETIC GENERATOR
    // =============================================

    private Draft arithmetic(
            QuizDifficulty difficulty
    ) {

        int a, b, c, answer;

        String question;

        switch (difficulty) {

            case EASY -> {

                a = between(5, 45);
                b = between(1, 20);

                switch (random.nextInt(3)) {

                    case 0 -> {

                        question =
                                a + " + " + b + " = ?";

                        answer = a + b;
                    }

                    case 1 -> {

                        question =
                                Math.max(a, b)
                                        + " - "
                                        + Math.min(a, b)
                                        + " = ?";

                        answer = Math.abs(a - b);
                    }

                    default -> {

                        a = between(2, 12);
                        b = between(2, 12);

                        question =
                                a + " * " + b + " = ?";

                        answer = a * b;
                    }
                }
            }

            case MEDIUM -> {

                a = between(20, 99);
                b = between(11, 29);

                switch (random.nextInt(3)) {

                    case 0 -> {

                        question =
                                a + " * " + b + " = ?";

                        answer = a * b;
                    }

                    case 1 -> {

                        question =
                                (a * b) + " / " + b + " = ?";

                        answer = a;
                    }

                    default -> {

                        int percentage = List.of(
                                10, 20, 25, 50
                        ).get(random.nextInt(4));

                        int value = a * 20;

                        question =
                                percentage
                                        + "% of "
                                        + value
                                        + " = ?";

                        answer =
                                value * percentage / 100;
                    }
                }
            }

            case HARD -> {

                a = between(35, 150);
                b = between(12, 70);
                c = between(3, 15);

                switch (random.nextInt(3)) {

                    case 0 -> {

                        question =
                                "(" + a + " + " + b + ") * "
                                        + c + " = ?";

                        answer = (a + b) * c;
                    }

                    case 1 -> {

                        question =
                                a + " * " + b
                                        + " - " + c + " = ?";

                        answer = a * b - c;
                    }

                    default -> {

                        int value = a * 20;

                        question =
                                "25% of "
                                        + value
                                        + " + " + b
                                        + " = ?";

                        answer = value / 4 + b;
                    }
                }
            }

            default -> throw new IllegalArgumentException(
                    "Unknown difficulty"
            );
        }

        Set<String> wrong =
                new LinkedHashSet<>();

        while (wrong.size() < 3) {

            int delta = between(
                    1,
                    Math.max(10, answer / 8)
            );

            int candidate = random.nextBoolean()
                    ? answer + delta
                    : answer - delta;

            if (candidate >= 0 && candidate != answer) {

                wrong.add(
                        Integer.toString(candidate)
                );
            }
        }

        return new Draft(
                question,
                Integer.toString(answer),
                List.copyOf(wrong)
        );
    }

    private int between(int min, int max) {

        return min + random.nextInt(
                max - min + 1
        );
    }

    private record Draft(
            String question,
            String answer,
            List<String> wrong
    ) {
    }

    private record Fact(
            String question,
            String answer,
            String wrong1,
            String wrong2,
            String wrong3
    ) {
    }

    public record GeneratedQuiz(
            String source,
            List<QuizQuestion> questions
    ) {
    }


    // =============================================
    // EASY GENERAL KNOWLEDGE
    // =============================================

    private static final List<Fact> EASY_GK = List.of(

            new Fact(
                    "What is the capital of India?",
                    "New Delhi",
                    "Mumbai", "Kolkata", "Chennai"
            ),

            new Fact(
                    "Which planet is called the Red Planet?",
                    "Mars",
                    "Earth", "Venus", "Jupiter"
            ),

            new Fact(
                    "How many days are there in a leap year?",
                    "366",
                    "365", "364", "367"
            ),

            new Fact(
                    "What is the largest ocean?",
                    "Pacific Ocean",
                    "Atlantic Ocean",
                    "Indian Ocean",
                    "Arctic Ocean"
            ),

            new Fact(
                    "Which gas do humans need for respiration?",
                    "Oxygen",
                    "Helium", "Neon", "Hydrogen"
            ),

            new Fact(
                    "How many sides does a triangle have?",
                    "3",
                    "4", "5", "6"
            ),

            new Fact(
                    "Which animal is India's national animal?",
                    "Tiger",
                    "Lion", "Elephant", "Leopard"
            ),

            new Fact(
                    "Which planet is closest to the Sun?",
                    "Mercury",
                    "Venus", "Earth", "Mars"
            ),

            new Fact(
                    "What is the currency of India?",
                    "Rupee",
                    "Dollar", "Yen", "Euro"
            ),

            new Fact(
                    "Which organ pumps blood?",
                    "Heart",
                    "Liver", "Lungs", "Kidney"
            ),

            new Fact(
                    "Which country is home to the Eiffel Tower?",
                    "France",
                    "Italy", "Germany", "Spain"
            ),

            new Fact(
                    "Which is the largest land animal?",
                    "African elephant",
                    "Tiger", "Giraffe", "Horse"
            ),

            new Fact(
                    "How many hours are in one day?",
                    "24",
                    "12", "48", "36"
            ),

            new Fact(
                    "Which natural satellite orbits Earth?",
                    "Moon",
                    "Sun", "Mars", "Venus"
            ),

            new Fact(
                    "Which is the largest planet in our solar system?",
                    "Jupiter",
                    "Saturn", "Earth", "Neptune"
            )
    );


    // =============================================
    // MEDIUM GENERAL KNOWLEDGE
    // =============================================

    private static final List<Fact> MEDIUM_GK = List.of(

            new Fact(
                    "What is the capital of Odisha?",
                    "Bhubaneswar",
                    "Cuttack", "Puri", "Rourkela"
            ),

            new Fact(
                    "Which vitamin is produced in skin with sunlight exposure?",
                    "Vitamin D",
                    "Vitamin C", "Vitamin B12", "Vitamin K"
            ),

            new Fact(
                    "Who wrote India's national anthem?",
                    "Rabindranath Tagore",
                    "Premchand",
                    "Sarojini Naidu",
                    "Kalidasa"
            ),

            new Fact(
                    "Which element has the symbol Fe?",
                    "Iron",
                    "Fluorine", "Copper", "Lead"
            ),

            new Fact(
                    "Which is the smallest continent by land area?",
                    "Australia",
                    "Europe", "Africa", "Antarctica"
            ),

            new Fact(
                    "Which river flows through London?",
                    "Thames",
                    "Seine", "Danube", "Rhine"
            ),

            new Fact(
                    "What is the capital of Japan?",
                    "Tokyo",
                    "Osaka", "Kyoto", "Seoul"
            ),

            new Fact(
                    "Which part of a plant primarily performs photosynthesis?",
                    "Leaves",
                    "Roots", "Flowers", "Seeds"
            ),

            new Fact(
                    "Which country has the Great Pyramid of Giza?",
                    "Egypt",
                    "Greece", "Turkey", "Morocco"
            ),

            new Fact(
                    "What is the chemical formula of water?",
                    "H2O",
                    "CO2", "O2", "NaCl"
            ),

            new Fact(
                    "Who was the first person to walk on the Moon?",
                    "Neil Armstrong",
                    "Buzz Aldrin",
                    "Yuri Gagarin",
                    "John Glenn"
            ),

            new Fact(
                    "Which planet has the most prominent ring system?",
                    "Saturn",
                    "Mars", "Mercury", "Venus"
            ),

            new Fact(
                    "What is the SI unit of electric current?",
                    "Ampere",
                    "Volt", "Ohm", "Watt"
            ),

            new Fact(
                    "Which mountain is the highest above sea level?",
                    "Mount Everest",
                    "K2", "Kanchenjunga", "Denali"
            ),

            new Fact(
                    "In which year did India become independent?",
                    "1947",
                    "1950", "1942", "1935"
            )
    );


    // =============================================
    // HARD GENERAL KNOWLEDGE
    // =============================================

    private static final List<Fact> HARD_GK = List.of(

            new Fact(
                    "Which Indian constitutional article abolishes untouchability?",
                    "Article 17",
                    "Article 21", "Article 32", "Article 14"
            ),

            new Fact(
                    "Which gas is most abundant in Earth's atmosphere?",
                    "Nitrogen",
                    "Oxygen", "Argon", "Carbon dioxide"
            ),

            new Fact(
                    "What is the SI unit of frequency?",
                    "Hertz",
                    "Pascal", "Joule", "Tesla"
            ),

            new Fact(
                    "Which treaty established the European Union?",
                    "Maastricht Treaty",
                    "Treaty of Versailles",
                    "Treaty of Tordesillas",
                    "Treaty of Paris 1783"
            ),

            new Fact(
                    "Which country hosted the first modern Olympic Games in 1896?",
                    "Greece",
                    "France", "Italy", "Germany"
            ),

            new Fact(
                    "What is the atomic number of carbon?",
                    "6",
                    "8", "12", "14"
            ),

            new Fact(
                    "Who formulated the three laws of planetary motion?",
                    "Johannes Kepler",
                    "Isaac Newton",
                    "Galileo Galilei",
                    "Albert Einstein"
            ),

            new Fact(
                    "What is the capital of Kazakhstan?",
                    "Astana",
                    "Almaty", "Tashkent", "Bishkek"
            ),

            new Fact(
                    "Which cell organelle is the main site of ATP production in aerobic cells?",
                    "Mitochondrion",
                    "Ribosome", "Golgi apparatus", "Nucleus"
            ),

            new Fact(
                    "Which strait separates Europe and Africa?",
                    "Strait of Gibraltar",
                    "Bering Strait",
                    "Strait of Hormuz",
                    "Malacca Strait"
            ),

            new Fact(
                    "Which schedule of the Indian Constitution lists recognised languages?",
                    "Eighth Schedule",
                    "Sixth Schedule",
                    "Tenth Schedule",
                    "First Schedule"
            ),

            new Fact(
                    "Which scientist discovered penicillin?",
                    "Alexander Fleming",
                    "Louis Pasteur", "Robert Koch", "Edward Jenner"
            ),

            new Fact(
                    "Which element has the chemical symbol W?",
                    "Tungsten",
                    "Tin", "Silver", "Zinc"
            ),

            new Fact(
                    "Which organ produces insulin?",
                    "Pancreas",
                    "Liver", "Heart", "Spleen"
            ),

            new Fact(
                    "Which is the deepest ocean trench?",
                    "Mariana Trench",
                    "Java Trench",
                    "Puerto Rico Trench",
                    "Tonga Trench"
            )
    );
}