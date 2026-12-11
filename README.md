# resume-api

The backend for my portfolio site. It answers visitors' questions about my experience
("chat with my resume"), and it is also the login server for the other services.

Java 21, Spring Boot 4.1.1, Spring Modulith 2.1.1, Spring AI 2.0.2, PostgreSQL with pgvector, Flyway.

## What it does

| Module | Status | What it does |
|---|---|---|
| `ai` | built | Retrieval-augmented chat over my knowledge files, streamed to the browser |
| `auth` | built | Its own OAuth2 authorization server (Spring Authorization Server) issuing JWT access tokens |
| `analytics` | built | Records outcome, latency, token use and estimated cost for every chat request |
| `contact` | planned | Contact form |
| `notification` | planned | Email notifications |

The chat endpoint is `POST /api/ai/chat`. It needs a token with the `ai:chat` scope and streams
server-sent events: `token`, `citations`, `suggestions`, then `done`.

## How a question is answered

1. The question is embedded and searched against the knowledge files stored in pgvector.
2. If the best match is below the similarity floor (0.10), the visitor gets a fixed "I only answer
   questions about my work" reply. No model call is made.
3. Otherwise the best chunks and the quick facts go to the chat model (`gpt-6-luna`), and the answer
   is streamed back with the chunk keys as citations.

The knowledge files live in `src/main/resources/knowledge/`. Every number the model may quote comes
from them.

## Testing

Unit and integration tests run against a real Postgres with pgvector (Testcontainers), and
`ModularityTests` checks the module boundaries. 141 tests passed on 11 December 2026.

A live evaluation of 47 questions checks the real model against the real knowledge files: answerable
questions, years of experience, things not on my resume, false premises, private questions, prompt
injection and off-topic questions. Each answerable question runs three times and every check must
pass every time. On 12 December 2026 all 47 passed.

How to run the app, the tests and the evaluation: [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md).

## What happens when things go wrong

- **The model is slow or fails.** A call that stays silent for 15 seconds is cut off. A failure
  before the first word is retried up to two times with a short backoff. A retry after the answer
  has started would repeat text, so it is not done.
- **Still failing.** The visitor gets a friendly "please try again, or use the contact form" reply.
  The stream always ends normally with `done`, so the browser never sees an error.
- **Too many questions from one visitor.** The answer is `429 Too Many Requests` with a
  `Retry-After` header.

## Limits and cost

| Guard | Setting | Behaviour |
|---|---|---|
| Per visitor, per minute | 10 | Rolling window, then `429` |
| Per visitor, per hour | 60 | Rolling window, then `429` |
| Daily cap, all visitors | 500 model calls per UTC day | Visitors get a "try again tomorrow" reply |

All three are in `application.yml` under `ai.limits`. Welcome and off-topic replies make no model
call, so they do not use the daily cap. The counts live in memory, which is right for one instance;
several instances would need Redis or a gateway to share them. The daily count also resets on restart.

**Cost.** The chat model is `gpt-6-luna` at $0.10 per million input tokens and $0.50 per million
output tokens (set in `analytics.pricing`). An answer is capped at 500 tokens. The prompt is the quick
facts plus the five best chunks, roughly 4,000 tokens by the size of the files, so one answer costs
under $0.001. At the daily cap of 500 calls that is about $0.33 a day at most. The real cost of every
request is stored in `chat_requests.estimated_cost_usd` and deleted after 90 days.

## Branches

`main` is production, `release` collects finished work, and every change is a `feature/*` branch
merged by pull request. Nothing is committed straight to `main` or `release`.
