# Developing resume-api

Notes for running, testing and evaluating the app on a developer machine.

## Run it locally

You need Java 21 and Docker.

**1. Start Postgres with pgvector**

```
docker run -d --name resume-pg -p 5433:5432 \
  -e POSTGRES_USER=resume -e POSTGRES_PASSWORD=<choose a password> -e POSTGRES_DB=resume_db \
  pgvector/pgvector:pg16
```

**2. Set the environment variables** (in the IntelliJ run configuration or your shell)

| Variable | Required | Purpose |
|---|---|---|
| `DB_USERNAME`, `DB_PASSWORD` | yes | Database login. No defaults, so nothing secret is committed |
| `OPENAI_API_KEY` | yes | Chat and embeddings |
| `POSTMAN_CLIENT_SECRET`, `BFF_ADMIN_CLIENT_SECRET`, `PITCHER_CLIENT_SECRET`, `AI_MODULE_CLIENT_SECRET`, `BFF_CLIENT_SECRET` | yes | Secrets for the OAuth2 clients created at startup |
| `DB_URL` | no | Defaults to `jdbc:postgresql://localhost:5433/resume_db` |
| `AI_INGEST_ON_STARTUP` | no | `true` loads the knowledge files at startup. Default `false` |
| `AUTH_ISSUER` | no | Defaults to `http://localhost:8080` |
| `SPRING_PROFILES_ACTIVE` | no | `local` turns on SQL and security TRACE logging. Leave it off in production |

**3. Start the app.** Flyway creates the tables on first start.

**4. Load the knowledge files.** Set `AI_INGEST_ON_STARTUP=true` for one start (or leave it on).
Each file has a content hash, so a restart skips unchanged files. A fresh database logs
`Knowledge ingestion: added=17, updated=0, unchanged=0, deleted=0`, and a restart logs `added=0`.

**5. Ask a question**

```
curl -s -u "bff:$BFF_CLIENT_SECRET" -d grant_type=client_credentials -d scope=ai:chat \
  http://localhost:8080/oauth2/token

curl -N -X POST http://localhost:8080/api/ai/chat \
  -H "Authorization: Bearer <access_token>" -H "Content-Type: application/json" \
  -d '{"question":"What Java experience do you have?"}'
```

## Production settings

The defaults in `application.yml` are the production ones: SQL logging and TRACE logging are off,
and the database address comes from `DB_URL`. The noisy logging lives in `application-local.yml`,
which only loads with `SPRING_PROFILES_ACTIVE=local`.

## Testing

```
./mvnw test
```

141 tests on 11 December 2026, none failing. The database tests run against a real Postgres with
pgvector started by Testcontainers, so Docker must be running. `ModularityTests` checks the module
boundaries.

**Live evaluation.** A set of 47 questions checks the real model against the real knowledge files:
answerable questions, years of experience, things not on my resume, false premises, private
questions, prompt injection and off-topic questions. Each answerable question runs three times,
and every check must pass on every run. Answers are checked for numbers outside the allowed list
and for style. On 12 December 2026 all 47 passed.

```
OPENAI_API_KEY=... ./mvnw -P eval verify -DskipTests=false
```

The report is written to `target/eval/`. It calls OpenAI, so it costs a few cents.
