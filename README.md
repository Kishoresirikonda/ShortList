# ShortList

ShortList is an explainable **Resume Parser & Candidate Matching Engine** built with Spring Boot 3 and Java 21. Candidates and recruiters upload PDF, DOCX, or DOC resumes; ShortList safely validates and stores files on disk, extracts and structures resume data asynchronously in the background, and scores every parsed candidate against job requirements with a transparent, per-criterion breakdown.

---

## Architecture

```mermaid
flowchart LR
    UI["React SPA / API Client"] -->|"JWT + REST / Multipart"| Security["Spring Security + MDC Request Filter"]
    Security --> Auth["AuthController"]
    Security --> Jobs["JobController"]
    Security --> Resumes["ResumeController"]
    Security --> Matching["MatchingController"]

    Resumes -->|"Tika MIME Check + UUID Store"| Storage["LocalFileStorage (/app/uploads)"]
    Resumes -->|"Same TX: Resume PENDING + Outbox Row"| DB["PostgreSQL 16 + Flyway"]
    Outbox["OutboxPublisher (Scheduled)"] -->|"Poll Unsent Rows"| DB
    Outbox -->|"Key=resumeId, 3 Partitions"| Kafka["Kafka: resume.uploaded"]
    Kafka -->|"Idempotent @KafkaListener"| Parser["Tika AutoDetectParser + ResumeParser"]
    Parser -->|"raw_text, parsed_json, resume_skills"| DB
    Kafka -.->|"3 Retries (Exp Backoff) -> Mark FAILED"| DLT["Kafka: resume.uploaded.DLT"]

    Matching -->|"Score PARSED Resumes"| Scorer["Scoring Engine (Skills, Exp, Edu, TF-IDF)"]
    Scorer -->|"Upsert match_results"| DB
```

---

## Tech Stack

- **Backend**: Java 21, Spring Boot 3.4.3 (Web, Data JPA, Security, Validation, Actuator, Spring for Apache Kafka)
- **Messaging & Outbox**: Apache Kafka (KRaft mode, 3 partitions, `resume.uploaded` + `resume.uploaded.DLT` with exponential backoff) + PostgreSQL transactional outbox
- **Database & Migrations**: PostgreSQL 16, Flyway (`V1__init.sql`, `V3__skills_case_sensitive.sql`, `V4__jobs_min_education_level.sql`, `V5__outbox_events.sql`)
- **Authentication**: Stateless JWT (`jjwt` 0.12.6) + BCrypt password hashing
- **Document & Text Parsing**: Apache Tika 3.0.0 (`AutoDetectParser`), Aho-Corasick (`org.ahocorasick:ahocorasick` 0.6.3)
- **Observability & Docs**: Spring Actuator (`/actuator/health`, `/actuator/info`), SLF4J MDC `requestId`, OpenAPI / Swagger UI (dev profile)
- **Testing**: JUnit 5, MockMvc, Awaitility, PDFBox, Testcontainers (`postgres:16-alpine` + `apache/kafka-native`)
- **Packaging**: Multi-stage Docker (Maven JDK 21 build + JRE 21 Alpine non-root runtime) & Docker Compose

---

## Quick Start

### Option A: Docker Compose (Recommended)

```bash
cp .env.example .env
docker compose up --build
```

The application will be available at `http://localhost:8080` with PostgreSQL 16 and persistent volumes for database data and uploaded resumes.

### Option B: Local Development

1. Start PostgreSQL (or only the `postgres` service via Compose):
   ```bash
   docker compose up -d postgres
   ```
2. (Optional) Build and bundle the React UI from `../shortlist-ui`:
   ```bash
   ./scripts/build-ui.sh
   ```
3. Run the backend with the `dev` profile (enables Swagger UI at `/swagger-ui.html`, CORS for `http://localhost:5173`, fallback dev JWT secret, and optional demo account seeding):
   ```bash
   SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run
   ```

> **Note**: Outside the `dev` profile, `APP_JWT_SECRET` **must** be provided via environment variable and be at least 32 characters long, or startup will fail fast.

---

## Environment Variables

| Variable | Default (Dev / Compose) | Required in Prod | Description |
| :--- | :--- | :--- | :--- |
| `SPRING_PROFILES_ACTIVE` | `dev` (Compose) / unset | Recommended (`prod`) | Active Spring profile (`dev` enables Swagger UI, `localhost:5173` CORS, demo seeding) |
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://localhost:5432/shortlist` | Yes | PostgreSQL JDBC URL |
| `SPRING_DATASOURCE_USERNAME` | `shortlist` | Yes | Database username |
| `SPRING_DATASOURCE_PASSWORD` | `shortlist_secret` | Yes | Database password |
| `APP_JWT_SECRET` | Dev fallback only | **Yes (>= 32 chars)** | HMAC-SHA256 signing key for JWT tokens |
| `APP_JWT_EXPIRATION_MS` | `86400000` (24h) | No | JWT token lifetime in milliseconds |
| `SHORTLIST_STORAGE_DIR` | `./uploads` (`/app/uploads` in Docker) | No | Directory where uploaded resumes are stored under UUID filenames |
| `SPRING_KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` (`kafka:9092` in Docker) | Yes | Kafka broker bootstrap servers |
| `DEMO_RECRUITER_EMAIL` | `recruiter@shortlist.dev` | No | Demo recruiter email (used only in `dev`) |
| `DEMO_RECRUITER_PASSWORD` | _(empty)_ | No | If set in `dev`, seeds the demo recruiter and sample job |
| `DEMO_CANDIDATE_EMAIL` | `candidate@shortlist.dev` | No | Demo candidate email (used only in `dev`) |
| `DEMO_CANDIDATE_PASSWORD` | _(empty)_ | No | If set in `dev`, seeds the demo candidate |

---

## API Reference

All error responses use the standard format:
```json
{
  "message": "Description of the error",
  "status": 400,
  "timestamp": "2026-12-20T08:30:00Z"
}
```

| Method & Path | Role / Access | Request Body / Params | Response Example |
| :--- | :--- | :--- | :--- |
| `POST /api/auth/register` | Public | `{"email":"rec@co.com","password":"...","role":"RECRUITER"}` | `{"id":1,"email":"rec@co.com","role":"RECRUITER"}` |
| `POST /api/auth/login` | Public | `{"email":"rec@co.com","password":"..."}` | `{"token":"eyJ...","role":"RECRUITER"}` |
| `GET /api/jobs` | Authenticated | — | `[{"id":1,"title":"Backend Engineer",...}]` |
| `GET /api/jobs/{id}` | Authenticated | — | `{"id":1,"title":"Backend Engineer","minExperienceYears":2.0,"minEducationLevel":0,"requiredSkills":["Java"],"preferredSkills":["Docker"]}` |
| `POST /api/jobs` | `RECRUITER` | `{"title":"...","description":"...","minExperienceYears":2.0,"minEducationLevel":2,"requiredSkills":["Java"],"preferredSkills":["Docker"]}` | `201 Created` with job DTO |
| `PUT /api/jobs/{id}` | `RECRUITER` (owner) | Same as `POST /api/jobs` | `200 OK` with updated job DTO |
| `DELETE /api/jobs/{id}` | `RECRUITER` (owner) | — | `204 No Content` |
| `POST /api/resumes` | Authenticated | Multipart `file` (PDF/DOCX/DOC, max 5 MB) | `202 Accepted`: `{"id":1,"status":"PENDING"}` |
| `GET /api/resumes` | `RECRUITER` (all) / `CANDIDATE` (own) | — | `[{"id":1,"originalFilename":"cv.pdf","status":"PARSED","candidateName":"Aarav Sharma","years":4.0,"skills":["Java"],"failureReason":null}]` |
| `GET /api/resumes/{id}` | `RECRUITER` / owner | — | Same object as list item |
| `DELETE /api/resumes/{id}` | `RECRUITER` / owner | — | `204 No Content` (removes disk file, `resumes`, `resume_skills`, and `match_results`) |
| `POST /api/jobs/{id}/match` | `RECRUITER` (owner) | — | `200 OK`: `{"processed":3}` |
| `GET /api/jobs/{id}/rankings` | `RECRUITER` (owner) | — | `[{"resumeId":1,"candidateName":"Aarav Sharma","totalScore":87.5,"breakdown":{"requiredSkills":{"score":45.0,"matched":["Java"],"missing":[]},"preferredSkills":{"score":15.0,"matched":["Docker"],"missing":[]},"experience":{"score":20.0,"candidateYears":4.0,"required":2.0},"education":{"score":10.0},"textSimilarity":{"score":7.5}}}]` |
| `GET /actuator/health` | Public | — | `{"status":"UP"}` |
| `GET /actuator/info` | Authenticated | — | `{"app":{"name":"ShortList",...}}` |

---

## Scoring Model

Weights are configured under `shortlist.scoring` in `application.yml` and validated at startup to sum to `100`:

| Criterion | Weight | Formula |
| :--- | :---: | :--- |
| **Required Skills** | `45` | `45 * matchedRequired / totalRequired` (`45.0` if job has none) |
| **Preferred Skills** | `15` | `15 * matchedPreferred / totalPreferred` (`15.0` if job has none) |
| **Experience** | `20` | `20 * min(1, candidateYears / max(minYears, 0.01))` (`20.0` when `minYears == 0`; `null` years = `0`) |
| **Education** | `10` | `10.0` if `candidateLevel >= job.minEducationLevel` or `required == 0`, else `10 * candidateLevel / required` |
| **Text Similarity** | `10` | `10 * cosine(TF-IDF(jobDescription + skills), TF-IDF(resumeRawText))` with smoothed IDF across all `PARSED` resumes + job text, clamped to `[0, 1]` |

Each component is rounded to 1 decimal place (`HALF_UP`), and `totalScore` is the exact sum of the five rounded components.

---

## Parsing Pipeline & Known Limitations

1. **Upload Validation & Storage**: Tika inspects raw file magic bytes/containers (rejecting renamed executables with `415`) before writing under a random UUID filename.
2. **Transactional Outbox & Kafka Consumer**: `ResumeService.upload` writes both the `PENDING` resume row and an `outbox_events` row in the same database transaction. `OutboxPublisher` publishes pending events to `resume.uploaded` (3 partitions, key = `resumeId`), and `ResumeUploadedConsumer` runs idempotently (skipping already `PARSED` resumes). Transient failures retry 3 times with exponential backoff via `DefaultErrorHandler` + `DeadLetterPublishingRecoverer` to `resume.uploaded.DLT` before marking the resume `FAILED`.
3. **Structured Parsing (`com.shortlist.parsing`)**:
   - `TextNormalizer`: Normalizes bullets, en/em dashes, whitespace, and hyphenated line breaks.
   - `SectionSplitter`: Splits `HEADER`, `SUMMARY`, `EXPERIENCE`, `EDUCATION`, `SKILLS`, `PROJECTS`, `CERTIFICATIONS`.
   - `ContactExtractor`: Regex extraction for emails, `+91`/10-digit Indian and international phones, and top-5-line name detection (with prettified filename fallback).
   - `SkillExtractor`: Cached Aho-Corasick trie over `skills` + `skill_aliases` with boundary checks, `+`/`#` protection (`C` vs `C++`/`C#`), longer-hit containment filtering (`Spring` vs `Spring Boot`), and `case_sensitive` enforcement (`C`, `R`, `Go`, `D`, `Rust`).
   - `ExperienceExtractor`: Parses date ranges (including `Present`/`Current`/`Now`), merges overlapping intervals, excludes `EDUCATION`, and computes `months / 12` to 1 decimal.
   - `EducationExtractor`: Maps highest qualification (`0` None, `1` Diploma, `2` Bachelor, `3` Master, `4` PhD).

### Known Limitations
- **Scanned / Image-Only PDFs**: OCR (e.g., Tesseract) is not bundled; PDFs without selectable text produce empty extracted text and are marked `FAILED` with a descriptive reason.
- **Two-Column PDFs**: Tika's stream extraction may interleave left and right columns on multi-column layouts, which can shift line order in `HEADER` or mix section text.
- **Ambiguous Short Skill Tokens**: Skills like `C`, `R`, `Go`, and `Rust` are matched case-sensitively (`skills.case_sensitive = true`), so lowercase occurrences in resumes will not be matched.

---

## Running Tests

### Unit Tests (No Docker Required)
```bash
./mvnw test "-Dtest=ResumeParserUnitTest,ScoringComponentsUnitTest,SecurityStartupUnitTest"
```

### Full Test Suite & Verification (Requires Docker for Testcontainers Postgres)
```bash
./mvnw verify
```

---

## Future Work

- OCR fallback (Tesseract) for scanned image-based PDFs.
- Layout-aware PDF extraction for multi-column resumes.
- Synonym/embedding-based semantic similarity alongside TF-IDF.
- Pagination and filtering on `/api/resumes` and `/api/jobs/{id}/rankings`.
- Candidate notifications and CSV/PDF export of ranked shortlists.
