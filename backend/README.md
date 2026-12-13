# StreamSphere Backend

Backend API service for **StreamSphere**, built with **Java 25**, **Spring Boot 4.2.0**, **Maven**, **Spring Data JPA**, **Flyway**, and **PostgreSQL**.

---

## Architecture Decisions

- **Multi-Module Maven Layout**: `backend/` is organized into three Maven modules keeping package-by-feature organization (`auth`, `user`, `channel`, `video`, `engagement`, `playlist`, `search`, and `common`):
  - `streamsphere-common` (library JAR): Shared domain entities, JPA repositories, S3 storage port/adapter (`AwsS3StorageAdapter`), `S3ObjectKeyGenerator`, and `MediaMimeTypeResolver`. No WebMVC, Security, OAuth2, or Flyway dependencies.
  - `streamsphere-api` (executable Boot web JAR): HTTP controllers, Spring Security / JWT / OAuth2, upload/reconciliation orchestration, and sole Flyway migration ownership (`V1`–`V3`).
  - `streamsphere-worker` (executable non-web Boot JAR): Standalone background worker entrypoint (`WebApplicationType.NONE`) sharing `streamsphere-common` persistence and S3 infrastructure with `flyway.enabled=false` and Hibernate `ddl-auto: validate`.
- **Database Migrations via Flyway**: Schema changes are versioned explicitly in `streamsphere-api/src/main/resources/db/migration`. Both API and Worker run Hibernate with `ddl-auto: validate` and `open-in-view: false`.

---

## Project Structure

```text
backend/
├── compose.yaml                          # PostgreSQL 17 Docker service + persistent volume
├── .env.example                          # Environment variables template (copy to .env)
├── .gitignore
├── mvnw / mvnw.cmd                       # Maven Wrapper scripts
├── pom.xml                               # Multi-module Maven parent POM
├── streamsphere-common/
│   ├── pom.xml                           # JPA + Validation + AWS SDK v2 S3
│   └── src/
│       ├── main/java/com/streamsphere/backend/
│       │   ├── common/domain/BaseEntity.java
│       │   ├── user/                     # User entity & UserRepository
│       │   ├── channel/                  # Channel, Subscription & repositories
│       │   └── video/                    # Video/VideoAsset/Session entities, S3 port & adapter
│       └── test/java/com/streamsphere/backend/video/
├── streamsphere-api/
│   ├── pom.xml                           # Spring Web, Security, OAuth2, Flyway, PostgreSQL
│   └── src/
│       ├── main/
│       │   ├── java/com/streamsphere/backend/
│       │   │   ├── StreamSphereBackendApplication.java
│       │   │   ├── auth/                 # Auth API, services, security, OAuth2
│       │   │   ├── common/api/           # HealthController & GlobalExceptionHandler
│       │   │   └── video/                # Upload controllers, services & reconciliation
│       │   └── resources/
│       │       ├── application*.yml
│       │       └── db/migration/         # Flyway migrations (V1..V3)
│       └── test/java/com/streamsphere/backend/
└── streamsphere-worker/
    ├── pom.xml                           # Non-web Spring Boot + shared streamsphere-common
    └── src/
        ├── main/
        │   ├── java/com/streamsphere/backend/worker/
        │   │   └── StreamSphereWorkerApplication.java
        │   └── resources/
        │       └── application*.yml      # web-application-type=none, flyway.enabled=false
        └── test/java/com/streamsphere/backend/worker/
```

---

## Prerequisites

- **Java 25** (`java -version`)
- **Docker & Docker Compose** (Docker Desktop running for local PostgreSQL)
- Maven Wrapper (`./mvnw` / `mvnw.cmd`) is included—no global Maven install required.

---

## Environment Variables

Create your local environment file from the template before running Docker or Spring Boot:

```bash
cd backend
cp .env.example .env
```

| Variable | Purpose | Default / Example |
|---|---|---|
| `SERVER_PORT` | HTTP port for Spring Boot | `8080` |
| `SPRING_PROFILES_ACTIVE` | Active Spring profile | `dev` |
| `POSTGRES_DB` | PostgreSQL database name inside Docker | `streamsphere` |
| `POSTGRES_USER` | PostgreSQL superuser created by Docker | `streamsphere` |
| `POSTGRES_PASSWORD` | PostgreSQL password (required by `compose.yaml`) | `change_me_local_dev_only` |
| `POSTGRES_PORT` | Host port mapped to container `5432` | `5432` |
| `DB_HOST` | JDBC database host | `localhost` |
| `DB_PORT` | JDBC database port | `5432` |
| `DB_NAME` | JDBC database name (`dev` profile) | `streamsphere` |
| `DB_USER` | JDBC username | `streamsphere` |
| `DB_PASSWORD` | JDBC password | *(matches `.env`)* |
| `TEST_DB_NAME` | Database name for `test` profile | `streamsphere_test` |

Never commit `backend/.env` or real credentials.

---

## Running PostgreSQL with Docker Compose

From `StreamSphere/backend/`:

```bash
# Start PostgreSQL in the background
docker compose up -d

# Check container health
docker compose ps

# Stop PostgreSQL (keeps persisted data in the named volume)
docker compose stop

# Stop and remove containers (volume persists unless -v is passed)
docker compose down
```

---

## Running Spring Boot (API & Worker)

Load your `.env` variables from `StreamSphere/backend/`:

```bash
cd backend
set -a && source .env && set +a

# Build all modules and run API (runs Flyway migrations & serves HTTP on :8080)
./mvnw -pl streamsphere-api -am spring-boot:run

# Run the standalone non-web Worker (requires API/Flyway schema already migrated)
./mvnw -pl streamsphere-worker -am spring-boot:run
```

Or run the packaged JARs directly after `./mvnw -B clean package -DskipTests`:

```bash
java -jar streamsphere-api/target/streamsphere-api-0.0.1-SNAPSHOT.jar
java -jar streamsphere-worker/target/streamsphere-worker-0.0.1-SNAPSHOT.jar
```

---

## Testing the Health Endpoint

```bash
curl -s http://localhost:8080/api/v1/health
```

Expected JSON response:

```json
{
  "status": "UP",
  "service": "streamsphere-backend",
  "environment": "dev",
  "timestamp": "2026-12-11T17:05:00.123456Z"
}
```

Spring Boot Actuator health is also available at `GET /actuator/health`.

### Running Tests

```bash
# WebMvc slice test (no database required)
./mvnw -pl streamsphere-api -am test -Dtest=HealthControllerTest

# Full multi-module test suite (requires running PostgreSQL with TEST_DB_NAME)
./mvnw -B clean test
```

---

## Frontend–Backend Communication

- The **Next.js frontend** (`StreamSphere/src/`) runs independently on `http://localhost:3000`.
- The **Spring Boot backend** (`StreamSphere/backend/`) exposes versioned JSON endpoints under `/api/v1/...` on `http://localhost:8080`.
- In upcoming phases:
  - Next.js Server Components will call Spring Boot server-to-server (`fetch` against `BACKEND_API_URL`, avoiding browser CORS issues).
  - Client-side interactions (likes, playlists, autocomplete) will communicate either via Next.js Route Handler proxies or explicit CORS configuration (`WebMvcConfigurer`) in `common/config`.
