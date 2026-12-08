package com.shaahil.resumeapi.ai.eval;

import com.shaahil.resumeapi.PostgresTestContainerConfig;
import com.shaahil.resumeapi.ai.chat.FollowUps;
import com.shaahil.resumeapi.ai.chat.PreChatResult;
import com.shaahil.resumeapi.ai.chat.PreChatRouter;
import com.shaahil.resumeapi.ai.chat.Route;
import com.shaahil.resumeapi.ai.ingest.IngestionService;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every suggested question must be one the assistant can answer: it must pass the similarity floor
 * and retrieve the chunk it was written for. Retrieval only, so it uses embeddings but no chat model.
 */
@Tag("eval")
@EnabledIfEnvironmentVariable(named = "OPENAI_API_KEY", matches = ".+",
        disabledReason = "Skipping eval: OPENAI_API_KEY is not set")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@SpringBootTest
@ActiveProfiles("test")
class SuggestionRetrievalEvalIT extends PostgresTestContainerConfig {

    @Autowired
    private IngestionService ingestionService;

    @Autowired
    private PreChatRouter router;

    @Autowired
    private FollowUps followUps;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeAll
    void ingestKnowledge() {
        String key = System.getenv("OPENAI_API_KEY");
        Assumptions.assumeTrue(key != null && !key.isBlank(),
                "Skipping eval: OPENAI_API_KEY is not set");
        jdbcTemplate.update("DELETE FROM vector_store");
        ingestionService.ingest();
    }

    @DynamicPropertySource
    static void registerOpenAiProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.ai.openai.api-key", () -> System.getenv("OPENAI_API_KEY"));
        registry.add("spring.ai.openai.embedding.model", () -> "text-embedding-3-small");
    }

    @Test
    void everySuggestionRetrievesTheChunkItWasWrittenFor() {
        List<String> misses = new ArrayList<>();
        followUps.bySourceKey().forEach((sourceKey, questions) -> questions.forEach(question -> {
            PreChatResult result = router.route(question);
            boolean retrieved = result.route() == Route.ANSWER_WITH_MODEL
                    && result.search() != null
                    && result.search().chunks().stream().anyMatch(chunk -> sourceKey.equals(chunk.key()));
            if (!retrieved) {
                misses.add(sourceKey + " <- \"" + question + "\" (route=" + result.route() + ")");
            }
        }));

        assertThat(misses).as("suggested questions that do not retrieve their own chunk").isEmpty();
    }

    @Test
    void everyStarterQuestionIsAnsweredByTheModel() {
        List<String> misses = new ArrayList<>();
        followUps.starters("").forEach(question -> {
            Route route = router.route(question).route();
            if (route != Route.ANSWER_WITH_MODEL) {
                misses.add(question + " (route=" + route + ")");
            }
        });

        assertThat(misses).as("starter questions that are not answered").isEmpty();
    }
}
