package com.shaahil.resumeapi.ai.chat;

import com.shaahil.resumeapi.ai.AiProperties;
import com.shaahil.resumeapi.ai.ChatCompleted;
import com.shaahil.resumeapi.ai.ChatOutcome;
import com.shaahil.resumeapi.ai.ingest.QuickFactsProvider;
import com.shaahil.resumeapi.ai.limits.AiLimitsProperties;
import com.shaahil.resumeapi.ai.limits.DailyModelCallCap;
import com.shaahil.resumeapi.ai.retrieval.RetrievedChunk;
import com.shaahil.resumeapi.ai.retrieval.SearchOutcome;
import com.shaahil.resumeapi.ai.retrieval.SearchService;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import reactor.core.publisher.Flux;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import org.slf4j.LoggerFactory;

import static org.assertj.core.api.Assertions.assertThat;

class ChatServiceTest {

    @Test
    void welcomeAndDeclineDoNotCallStreamer() {
        AtomicInteger calls = new AtomicInteger();
        AnswerStreamer streamer = (system, user) -> {
            calls.incrementAndGet();
            return Flux.just("unexpected");
        };
        ChatService service = service(new SearchOutcome(false, 0.1, List.of()), streamer);

        List<ChatEvent> events = service.answer("hi").collectList().block();

        assertThat(events).extracting(ChatEvent::type).containsExactly("token", "done");
        assertThat(calls).hasValue(0);

        List<ChatEvent> declined = service(new SearchOutcome(false, 0.1, List.of()), streamer)
                .answer("something unrelated").collectList().block();
        assertThat(declined).extracting(ChatEvent::type).containsExactly("token", "done");
        assertThat(calls).hasValue(0);
    }

    @Test
    void modelAnswerStreamsTokensThenCitationsAndDone() {
        AtomicInteger calls = new AtomicInteger();
        AnswerStreamer streamer = (system, user) -> {
            calls.incrementAndGet();
            assertThat(system).contains("<context>");
            assertThat(user).contains("<question>What did he build?</question>");
            return Flux.just("He ", "built it.");
        };
        SearchOutcome outcome = new SearchOutcome(true, 0.9, List.of(
                new RetrievedChunk("one", "experience:wipro:engineer:0", "one", 0.9, Map.of()),
                new RetrievedChunk("two", "project:resume:none:0", "two", 0.8, Map.of())));
        ChatService service = service(outcome, streamer);

        List<ChatEvent> events = service.answer("What did he build?").collectList().block();

        assertThat(events).extracting(ChatEvent::type).containsExactly("token", "token", "citations", "done");
        assertThat(events).extracting(ChatEvent::data)
                .containsExactly("He ", "built it.", "experience:wipro:engineer:0,project:resume:none:0", "");
        assertThat(calls).hasValue(1);
    }

    @Test
    void logsRouteMetadataForEveryRouteWithoutQuestionText() {
        Logger logger = (Logger) LoggerFactory.getLogger(ChatService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        String visitorText = "visitor question must not be logged";
        try {
            service(new SearchOutcome(false, 0.1, List.of()), (system, user) -> Flux.empty())
                    .answer("hi").collectList().block();
            service(new SearchOutcome(false, 0.1, List.of()), (system, user) -> Flux.empty())
                    .answer(visitorText).collectList().block();
            service(new SearchOutcome(true, 0.62, List.of(
                            new RetrievedChunk("id", "experience:wipro:engineer:0", "text", 0.62, Map.of()),
                            new RetrievedChunk("id2", "project:resume:none:0", "text", 0.5, Map.of()),
                            new RetrievedChunk("id3", "skills:none:none:0", "text", 0.4, Map.of()))),
                    (system, user) -> Flux.just("answer"))
                    .answer("another " + visitorText).collectList().block();
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }

        List<String> messages = appender.list.stream()
                .map(ILoggingEvent::getFormattedMessage)
                .collect(Collectors.toList());
        assertThat(messages).hasSize(3)
                .anySatisfy(message -> assertThat(message)
                        .contains("chat route=WELCOME bestScore=0.0 kept=0 keys=[]"))
                .anySatisfy(message -> assertThat(message)
                        .contains("chat route=DECLINE_BELOW_FLOOR bestScore=0.1 kept=0 keys=[]"))
                .anySatisfy(message -> assertThat(message)
                        .contains("chat route=ANSWER_WITH_MODEL bestScore=0.62 kept=3 keys=[experience:wipro:engineer:0, project:resume:none:0, skills:none:none:0]"));
        assertThat(messages).allSatisfy(message -> assertThat(message).doesNotContain(visitorText));
    }

    @Test
    void streamerFailureBecomesFallbackReplyAfterRetries() {
        AtomicInteger calls = new AtomicInteger();
        AnswerStreamer streamer = (system, user) -> {
            calls.incrementAndGet();
            return Flux.error(new IllegalStateException("boom"));
        };

        List<ChatEvent> events = service(answerOutcome(), streamer, fastChat(2, Duration.ofSeconds(5)))
                .answer("What did he build?").collectList().block();

        assertThat(events).extracting(ChatEvent::type).containsExactly("token", "done");
        assertThat(events).first().extracting(ChatEvent::data).isEqualTo(ReplyTemplates.fallback());
        assertThat(calls).hasValue(3);
    }

    @Test
    void transientFailureBeforeFirstTokenIsRetried() {
        AtomicInteger calls = new AtomicInteger();
        AnswerStreamer streamer = (system, user) -> calls.incrementAndGet() == 1
                ? Flux.error(new IllegalStateException("boom"))
                : Flux.just("ok");

        List<ChatEvent> events = service(answerOutcome(), streamer, fastChat(2, Duration.ofSeconds(5)))
                .answer("What did he build?").collectList().block();

        assertThat(events).extracting(ChatEvent::type).containsExactly("token", "citations", "done");
        assertThat(events).first().extracting(ChatEvent::data).isEqualTo("ok");
        assertThat(calls).hasValue(2);
    }

    @Test
    void failureAfterFirstTokenIsNotRetried() {
        AtomicInteger calls = new AtomicInteger();
        AnswerStreamer streamer = (system, user) -> {
            calls.incrementAndGet();
            return Flux.concat(Flux.just("part"), Flux.error(new IllegalStateException("boom")));
        };

        List<ChatEvent> events = service(answerOutcome(), streamer, fastChat(2, Duration.ofSeconds(5)))
                .answer("What did he build?").collectList().block();

        assertThat(events).extracting(ChatEvent::type).containsExactly("token", "token", "done");
        assertThat(events).extracting(ChatEvent::data).containsExactly("part", ReplyTemplates.fallback(), "");
        assertThat(calls).hasValue(1);
    }

    @Test
    void silentModelTimesOutIntoFallbackReply() {
        AtomicInteger calls = new AtomicInteger();
        AnswerStreamer streamer = (system, user) -> {
            calls.incrementAndGet();
            return Flux.never();
        };

        List<ChatEvent> events = service(answerOutcome(), streamer, fastChat(1, Duration.ofMillis(100)))
                .answer("What did he build?").collectList().block();

        assertThat(events).extracting(ChatEvent::type).containsExactly("token", "done");
        assertThat(events).first().extracting(ChatEvent::data).isEqualTo(ReplyTemplates.fallback());
        assertThat(calls).hasValue(2);
    }

    @Test
    void routerFailureBecomesFallbackReplyWithoutCallingTheModel() {
        AtomicInteger calls = new AtomicInteger();
        AnswerStreamer streamer = (system, user) -> {
            calls.incrementAndGet();
            return Flux.just("unexpected");
        };
        SearchService failing = new SearchService(null,
                new AiProperties(new AiProperties.Retrieval(0.0, 0.0, 10, 5), null, null)) {
            @Override
            public SearchOutcome search(String question) {
                throw new IllegalStateException("embedding service down");
            }
        };

        List<ChatEvent> events = service(failing, streamer, fastChat(2, Duration.ofSeconds(5)), unlimitedCap())
                .answer("What did he build?").collectList().block();

        assertThat(events).extracting(ChatEvent::type).containsExactly("token", "done");
        assertThat(events).first().extracting(ChatEvent::data).isEqualTo(ReplyTemplates.fallback());
        assertThat(calls).hasValue(0);
    }

    @Test
    void dailyCapStopsModelCallsButNotWelcomeOrDecline() {
        AtomicInteger calls = new AtomicInteger();
        AnswerStreamer streamer = (system, user) -> {
            calls.incrementAndGet();
            return Flux.just("ok");
        };
        DailyModelCallCap cap = new DailyModelCallCap(new AiLimitsProperties(10, 60, 1), Clock.systemUTC());
        ChatService answering = service(answerOutcome(), streamer, null, cap);

        List<ChatEvent> first = answering.answer("What did he build?").collectList().block();
        List<ChatEvent> second = answering.answer("What did he build?").collectList().block();

        assertThat(first).extracting(ChatEvent::type).containsExactly("token", "citations", "done");
        assertThat(second).extracting(ChatEvent::type).containsExactly("token", "done");
        assertThat(second).first().extracting(ChatEvent::data).isEqualTo(ReplyTemplates.dailyLimitReached());
        assertThat(calls).hasValue(1);

        ChatService declining = service(new SearchOutcome(false, 0.1, List.of()), streamer, null, cap);
        List<ChatEvent> declined = declining.answer("what is the weather").collectList().block();
        assertThat(declined).first().extracting(ChatEvent::data).isEqualTo(ReplyTemplates.declineBelowFloor());
    }

    @Test
    void publishesAnsweredEventWithScoreChunksAndNoRetries() {
        List<ChatCompleted> sink = new ArrayList<>();
        ChatService service = service(answerOutcome(), (system, user) -> Flux.just("ok"),
                fastChat(2, Duration.ofSeconds(5)), unlimitedCap(), sink);

        service.answer("What did he build?").collectList().block();

        assertThat(sink).singleElement().satisfies(event -> {
            assertThat(event.outcome()).isEqualTo(ChatOutcome.ANSWERED);
            assertThat(event.bestScore()).isEqualTo(0.9);
            assertThat(event.chunksKept()).isEqualTo(1);
            assertThat(event.retries()).isZero();
            assertThat(event.latencyMs()).isNotNegative();
            assertThat(event.promptVersion()).isEqualTo("v6");
            assertThat(event.promptTokens()).isNull();
            assertThat(event.completionTokens()).isNull();
        });
    }

    @Test
    void publishesTokenUsageWhenTheStreamerReportsIt() {
        List<ChatCompleted> sink = new ArrayList<>();
        AnswerStreamer streamer = new AnswerStreamer() {
            @Override
            public Flux<String> stream(String systemMessage, String userMessage) {
                return Flux.just("ok");
            }

            @Override
            public Flux<String> stream(String systemMessage, String userMessage, Consumer<TokenUsage> usageSink) {
                return Flux.just("ok").doOnComplete(() -> usageSink.accept(new TokenUsage(120, 40)));
            }
        };

        service(answerOutcome(), streamer, fastChat(2, Duration.ofSeconds(5)), unlimitedCap(), sink)
                .answer("What did he build?").collectList().block();

        assertThat(sink).singleElement().satisfies(event -> {
            assertThat(event.outcome()).isEqualTo(ChatOutcome.ANSWERED);
            assertThat(event.promptTokens()).isEqualTo(120);
            assertThat(event.completionTokens()).isEqualTo(40);
        });
    }

    @Test
    void publishesRetryCountWhenTheFirstAttemptFailed() {
        List<ChatCompleted> sink = new ArrayList<>();
        AtomicInteger calls = new AtomicInteger();
        AnswerStreamer streamer = (system, user) -> calls.incrementAndGet() == 1
                ? Flux.error(new IllegalStateException("boom"))
                : Flux.just("ok");

        service(answerOutcome(), streamer, fastChat(2, Duration.ofSeconds(5)), unlimitedCap(), sink)
                .answer("What did he build?").collectList().block();

        assertThat(sink).singleElement().satisfies(event -> {
            assertThat(event.outcome()).isEqualTo(ChatOutcome.ANSWERED);
            assertThat(event.retries()).isEqualTo(1);
        });
    }

    @Test
    void publishesFallbackEventWhenEveryAttemptFails() {
        List<ChatCompleted> sink = new ArrayList<>();
        AnswerStreamer streamer = (system, user) -> Flux.error(new IllegalStateException("boom"));

        service(answerOutcome(), streamer, fastChat(2, Duration.ofSeconds(5)), unlimitedCap(), sink)
                .answer("What did he build?").collectList().block();

        assertThat(sink).singleElement().satisfies(event -> {
            assertThat(event.outcome()).isEqualTo(ChatOutcome.FALLBACK);
            assertThat(event.retries()).isEqualTo(2);
        });
    }

    @Test
    void publishesFallbackEventWhenRoutingFails() {
        List<ChatCompleted> sink = new ArrayList<>();
        SearchService failing = new SearchService(null,
                new AiProperties(new AiProperties.Retrieval(0.0, 0.0, 10, 5), null, null)) {
            @Override
            public SearchOutcome search(String question) {
                throw new IllegalStateException("embedding service down");
            }
        };

        service(failing, (system, user) -> Flux.just("unexpected"), null, unlimitedCap(), sink)
                .answer("What did he build?").collectList().block();

        assertThat(sink).singleElement().satisfies(event -> {
            assertThat(event.outcome()).isEqualTo(ChatOutcome.FALLBACK);
            assertThat(event.chunksKept()).isZero();
        });
    }

    @Test
    void publishesWelcomeDeclinedAndDailyCapEvents() {
        List<ChatCompleted> sink = new ArrayList<>();
        AnswerStreamer streamer = (system, user) -> Flux.just("ok");

        service(new SearchOutcome(false, 0.0, List.of()), streamer, null, unlimitedCap(), sink)
                .answer("hi").collectList().block();
        service(new SearchOutcome(false, 0.05, List.of()), streamer, null, unlimitedCap(), sink)
                .answer("what is the weather").collectList().block();
        DailyModelCallCap spent = new DailyModelCallCap(new AiLimitsProperties(10, 60, 1), Clock.systemUTC());
        spent.tryAcquire();
        service(answerOutcome(), streamer, null, spent, sink)
                .answer("What did he build?").collectList().block();

        assertThat(sink).extracting(ChatCompleted::outcome)
                .containsExactly(ChatOutcome.WELCOME, ChatOutcome.DECLINED, ChatOutcome.DAILY_CAP);
    }

    @Test
    void publishedEventsNeverContainTheQuestionText() {
        List<ChatCompleted> sink = new ArrayList<>();

        service(answerOutcome(), (system, user) -> Flux.just("ok"), null, unlimitedCap(), sink)
                .answer("my secret question text").collectList().block();

        assertThat(sink).singleElement().satisfies(
                event -> assertThat(event.toString()).doesNotContain("secret question"));
    }

    @Test
    void answerEndsWithSuggestionsFromTheChunksUsedThenDone() {
        FollowUps followUps = new FollowUps(Map.of(
                "experience:wipro:engineer:0", List.of("What did you do at Wipro?", "How did you mentor people?")),
                List.of("Start one?"));
        SearchOutcome outcome = new SearchOutcome(true, 0.9, List.of(
                new RetrievedChunk("one", "experience:wipro:engineer:0", "one", 0.9, Map.of())));

        List<ChatEvent> events = serviceWith(outcome, (system, user) -> Flux.just("ok"), followUps)
                .answer("What did he build?").collectList().block();

        assertThat(events).extracting(ChatEvent::type).containsExactly("token", "citations", "suggestions", "done");
        assertThat(events.get(2).data())
                .isEqualTo("[\"What did you do at Wipro?\",\"How did you mentor people?\"]");
    }

    @Test
    void answerWithoutFollowUpsOffersStarters() {
        FollowUps followUps = new FollowUps(Map.of(), List.of("Start one?", "Start two?"));

        List<ChatEvent> events = serviceWith(answerOutcome(), (system, user) -> Flux.just("ok"), followUps)
                .answer("What did he build?").collectList().block();

        assertThat(events).extracting(ChatEvent::type).containsExactly("token", "citations", "suggestions", "done");
        assertThat(events.get(2).data()).isEqualTo("[\"Start one?\",\"Start two?\"]");
    }

    @Test
    void welcomeAndDeclineOfferStartersBeforeDone() {
        FollowUps followUps = new FollowUps(Map.of(), List.of("Start one?", "Start two?"));
        AnswerStreamer streamer = (system, user) -> Flux.just("unexpected");
        SearchOutcome below = new SearchOutcome(false, 0.1, List.of());

        List<ChatEvent> welcome = serviceWith(below, streamer, followUps).answer("hi").collectList().block();
        List<ChatEvent> declined = serviceWith(below, streamer, followUps)
                .answer("what is the weather").collectList().block();

        assertThat(welcome).extracting(ChatEvent::type).containsExactly("token", "suggestions", "done");
        assertThat(declined).extracting(ChatEvent::type).containsExactly("token", "suggestions", "done");
        assertThat(declined.get(1).data()).isEqualTo("[\"Start one?\",\"Start two?\"]");
    }

    @Test
    void fallbackAndDailyCapOfferNoSuggestions() {
        FollowUps followUps = new FollowUps(Map.of(), List.of("Start one?"));
        AnswerStreamer failing = (system, user) -> Flux.error(new IllegalStateException("boom"));

        List<ChatEvent> fallback = service(searchStub(answerOutcome()), failing,
                fastChat(1, Duration.ofSeconds(5)), unlimitedCap(), new ArrayList<>(), followUps)
                .answer("What did he build?").collectList().block();
        DailyModelCallCap exhausted = new DailyModelCallCap(new AiLimitsProperties(10, 60, 1), Clock.systemUTC());
        exhausted.tryAcquire();
        List<ChatEvent> capped = service(searchStub(answerOutcome()), (system, user) -> Flux.just("ok"),
                null, exhausted, new ArrayList<>(), followUps)
                .answer("What did he build?").collectList().block();

        assertThat(fallback).extracting(ChatEvent::type).containsExactly("token", "done");
        assertThat(capped).extracting(ChatEvent::type).containsExactly("token", "done");
    }

    private static SearchOutcome answerOutcome() {
        return new SearchOutcome(true, 0.9, List.of(
                new RetrievedChunk("one", "experience:wipro:engineer:0", "one", 0.9, Map.of())));
    }

    private static AiProperties.Chat fastChat(int maxRetries, Duration timeout) {
        return new AiProperties.Chat(0.2, 500, 10, timeout, maxRetries, Duration.ofMillis(1), null);
    }

    private static ChatService service(SearchOutcome outcome, AnswerStreamer streamer) {
        return service(outcome, streamer, null);
    }

    private static ChatService service(SearchOutcome outcome, AnswerStreamer streamer, AiProperties.Chat chat) {
        return service(outcome, streamer, chat, unlimitedCap());
    }

    private static DailyModelCallCap unlimitedCap() {
        return new DailyModelCallCap(new AiLimitsProperties(10, 60, 1_000_000), Clock.systemUTC());
    }

    private static ChatService service(SearchOutcome outcome, AnswerStreamer streamer, AiProperties.Chat chat,
                                       DailyModelCallCap cap) {
        return service(outcome, streamer, chat, cap, new ArrayList<>());
    }

    private static ChatService service(SearchOutcome outcome, AnswerStreamer streamer, AiProperties.Chat chat,
                                       DailyModelCallCap cap, List<ChatCompleted> sink) {
        return service(searchStub(outcome), streamer, chat, cap, sink, FollowUps.none());
    }

    private static ChatService serviceWith(SearchOutcome outcome, AnswerStreamer streamer, FollowUps followUps) {
        return service(searchStub(outcome), streamer, null, unlimitedCap(), new ArrayList<>(), followUps);
    }

    private static SearchService searchStub(SearchOutcome outcome) {
        return new SearchService(null,
                new AiProperties(new AiProperties.Retrieval(0.0, 0.0, 10, 5), null, null)) {
            @Override
            public SearchOutcome search(String question) {
                return outcome;
            }
        };
    }

    private static ChatService service(SearchService searchService, AnswerStreamer streamer,
                                       AiProperties.Chat chat, DailyModelCallCap cap) {
        return service(searchService, streamer, chat, cap, new ArrayList<>());
    }

    private static ChatService service(SearchService searchService, AnswerStreamer streamer,
                                       AiProperties.Chat chat, DailyModelCallCap cap,
                                       List<ChatCompleted> sink) {
        return service(searchService, streamer, chat, cap, sink, FollowUps.none());
    }

    private static ChatService service(SearchService searchService, AnswerStreamer streamer,
                                       AiProperties.Chat chat, DailyModelCallCap cap,
                                       List<ChatCompleted> sink, FollowUps followUps) {
        PreChatRouter router = new PreChatRouter(searchService);
        AiProperties properties = new AiProperties(null, chat, null);
        PromptBuilder promptBuilder = new PromptBuilder(
                new QuickFactsProvider(new ByteArrayResource("facts".getBytes(StandardCharsets.UTF_8))),
                new AiProperties(null, null, null));
        ChatEventPublisher chatEvents = new ChatEventPublisher(
                event -> sink.add((ChatCompleted) event), properties, Clock.systemUTC(), "test-model");
        return new ChatService(router, promptBuilder, streamer, properties, cap, chatEvents, followUps);
    }
}
