# Repository Guidelines

## Project Structure

Kensei Points is a Java 21 Spring Boot Telegram bot for scoring karate bouts. Application code lives in `src/main/java/kensei/points/bot/`. `BotController` handles Telegram updates and keyboards, `Bout` holds the current score and selections, and `BotService` coordinates roster import, rankings, and score persistence. `ParticipantEntity` and `ParticipantRepository` map the PostgreSQL roster. Configuration lives in `src/main/resources/application.yaml`. Tests mirror the application package under `src/test/java/`.

## Build and Run

- `./mvnw test` runs the test suite.
- `./mvnw package` runs tests and creates the executable JAR under `target/`.
- `./mvnw spring-boot:run` starts the Telegram bot locally.

Set `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `BOT_TOKEN`, and `BOT_CREATOR_ID` through your environment or local IDE run configuration. Hibernate validates the schema on startup. Provision a `participants` table with `id SERIAL PRIMARY KEY`, `full_name VARCHAR(255) NOT NULL`, and `points INTEGER DEFAULT 0`. Enable inline mode for the Telegram bot and run one polling instance per token to avoid a 409 conflict. Keep tokens and database credentials out of commits.

## Coding Style

Use four-space indentation, PascalCase class names, and camelCase method and field names. Follow the existing Spring and Lombok patterns. Keep judge-facing messages in Ukrainian. Keep both score updates in the same transaction and preserve the fixed participant update order when changing persistence code. Follow the surrounding formatting. The Maven build has no separate formatting or linting step.

## Testing

Use JUnit Jupiter. Name new test classes after the class or behavior they cover, such as `BoutTest`. Run scoring tests alone with `./mvnw -Dtest=BoutTest test`. The Spring context test needs a configured PostgreSQL instance with the expected schema. Use a separate database for scenarios that write scores or import athletes.

## Commits and Pull Requests

Git history was unavailable in this checkout. Use short, imperative commit subjects, such as `Fix score rollback on Telegram edit failure`. In pull requests, describe the behavior change, link the issue if available, and list the checks you ran. Include a Telegram screenshot for visible keyboard or layout changes.
