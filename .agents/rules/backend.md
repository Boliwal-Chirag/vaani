---
trigger: always_on
description: VAANI backend rules and development guidelines
---

# VAANI Backend Rules

- **Stack**: Java 21, Spring Boot, Spring Data JPA, Flyway, PostgreSQL, springdoc.
- **API Contract**: Source of truth for every request/response shape is `docs/API.md`. Match it exactly. Never change a shape; if something is wrong, tell me and stop.
- **Task Scope**: Read `docs/BACKEND_TASKS.md` only for the milestone I name. Do not work on other milestones.
- **Money Representation**: Money is long/int rupees. Never double/float.
- **Time & Clocks**: Use an injected `Clock` bean (Asia/Kolkata). Never call `LocalDateTime.now()` or `Instant.now()`.
- **LLM Handling**: The LLM output is untrusted. It returns names only. The backend resolves IDs and does all arithmetic.
- **Assistant Endpoints**: `/assistant/commands` never writes business data.
- **Layer Separation**: Keep `ai/` code separate from `service/` code.
- **Security**: API keys only from environment variables. Never hardcode.
- **Package Structure**: Package: `com.vaani`. Structure: `config`, `controller`, `service`, `ai`, `repository`, `entity`, `dto`, `exception`.
- **File & Dependency Restraint**: Do not modify files outside the task. Do not add libraries I didn't ask for.
- **Execution Safety**: Do not run the app or tests unless I ask. Show me commands first.
- **Response Format**: Keep replies short: list changed files and anything I must check. No long explanations.
