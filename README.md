# DevConnect API — Lab 01 (Group A)

- **Student:** Nandavarapu Krishna Chaitanya
- **Roll Number:** 25BCS10052
- **Group:** Group A
- **Starter Repository:** https://github.com/ayushsharmasst/DevConnect-2

A Spring Boot REST API for **DevConnect** (Group A), enabling developers to manage profiles, showcase skills, create projects, collaborate as project members, and search both developers and projects by skills.

## Technology Stack

- **Java:** 17 (configured in `pom.xml`; tested on OpenJDK 25 with `--release 17`)
- **Spring Boot:** 4.1.2 (`spring-boot-starter-webmvc`, `spring-boot-starter-data-jpa`, `spring-boot-starter-validation`)
- **ORM / Persistence:** Hibernate ORM / Spring Data JPA
- **Database:** PostgreSQL
- **Build Tool:** Apache Maven (Maven Wrapper `./mvnw` included)

## Prerequisites

- JDK 17 or higher
- PostgreSQL 14+ running locally on port `5432`
- `curl` or Postman for testing endpoints

## Database Setup

Create the PostgreSQL role and database expected by Group A's default configuration:

```sql
CREATE ROLE devconnect_a WITH LOGIN PASSWORD 'your_password';
CREATE DATABASE devconnecta OWNER devconnect_a;
```

Credentials are intentionally **not** hardcoded in `src/main/resources/application.properties`. Provide your local database password using either option below:

1. **Environment variables (recommended):**
   ```bash
   export DB_URL=jdbc:postgresql://localhost:5432/devconnecta
   export DB_USERNAME=devconnect_a
   export DB_PASSWORD=your_password
   ```
2. **Local properties file (gitignored):**
   Copy `src/main/resources/application-local.properties.example` to `src/main/resources/application-local.properties` and fill in your local PostgreSQL password.

Hibernate is configured with `spring.jpa.hibernate.ddl-auto=update`, so all tables (`developers`, `skills`, `developer_skills`, `projects`, `project_tech_stack`, `project_members`) are created/updated automatically on startup.

## Running the Application

```bash
# Run tests
DB_PASSWORD=your_password ./mvnw test

# Start the application on port 8080 (override with SERVER_PORT if needed)
DB_PASSWORD=your_password ./mvnw spring-boot:run
```

Verify the service is running:
- `GET http://localhost:8080/health`
- `GET http://localhost:8080/api/v1/status`

---

## Entity Relationships

- **Developer ↔ Skill (`@ManyToMany`)**: Joined via `developer_skills(developer_id, skill_id)`. Skills passed by name are matched case-insensitively in `skills` or created automatically with category `"General"`.
- **Project → Developer (`@ManyToOne`)**: Each project has an `owner` (`owner_id` foreign key to `developers.developer_id`).
- **Project ↔ Skill (`@ManyToMany`)**: Project `techStack` joined via `project_tech_stack(project_id, skill_id)`.
- **Project ↔ Developer via `ProjectMember` (`@OneToMany` / `@ManyToOne`)**: Stored in `project_members` with a unique constraint on `(developer_id, project_id)` and `ProjectMemberRole` (`OWNER`, `ADMIN`, `MENTOR`, `CONTRIBUTOR`).
- **`GET /api/v1/projects/developers/{id}`** queries both owned projects (`p.owner.developerId = :developerId`) and enrolled project memberships (`m.developer.developerId = :developerId`) using a `DISTINCT` `LEFT JOIN`.

---

## Developer API (`/api/v1/developers`)

| Method | Endpoint | Description | Success Status | Error Statuses |
|---|---|---|---|---|
| `POST` | `/api/v1/developers` | Create a new developer | `201 Created` | `400`, `409 Conflict` |
| `GET` | `/api/v1/developers` | Retrieve all developers | `200 OK` | — |
| `GET` | `/api/v1/developers/{id}` | Retrieve a developer by ID | `200 OK` | `404 Not Found` |
| `PUT` | `/api/v1/developers/{id}` | Full update of a developer | `200 OK` | `400`, `404`, `409` |
| `PATCH` | `/api/v1/developers/{id}` | Partial update of a developer | `200 OK` | `400`, `404`, `409` |
| `GET` | `/api/v1/developers/search?skill={skill}` | Search developers by skill (case-insensitive) | `200 OK` | — |

### Developer DTOs

- **Create (`CreateDeveloperRequestDTO`) / Full Update (`UpdateDeveloperRequestDTO`)**:
  - `name` *(String, required)*
  - `email` *(String, required, unique)*
  - `phoneNumber` *(String, required, unique; E.164 format on create e.g. `+919876543210`)*
  - `bio` *(String, required)*
  - `yearsOfExperience` *(Double, required on create, 0–60)*
  - `githubUrl` *(String, optional URL)*
  - `linkedInUrl` *(String, optional URL)*
  - `skills` *(List\<String\>, optional)*
- **Partial Update (`PatchDeveloperRequestDTO`)**:
  - Same editable fields, all optional. Omitted or `null` fields remain unchanged; use `PUT` to clear optional fields or perform a full replacement.
- **Response (`DeveloperResponseDTO`)**:
  - `id`, `name`, `email`, `bio`, `yearsOfExperience`, `githubUrl`, `linkedinUrl`, `skills` *(sorted `List<String>`)*, `activeProjectCount`, `createdAt`, `updatedAt`.
  - Server-managed fields (`id`, `createdAt`, `updatedAt`) are never client-writable, and `phoneNumber` and raw entity graphs are not exposed.

### Example Developer Request & Response

**`POST /api/v1/developers`**
```json
{
  "name": "Aarav Sharma",
  "email": "aarav.a@example.com",
  "phoneNumber": "+919876543210",
  "bio": "Backend engineer working with Spring Boot",
  "githubUrl": "https://github.com/aarav-a",
  "linkedInUrl": "https://linkedin.com/in/aarav-a",
  "yearsOfExperience": 4.5,
  "skills": ["Java", "Spring Boot", "PostgreSQL"]
}
```

**Response (`201 Created`)**
```json
{
  "id": 1,
  "name": "Aarav Sharma",
  "email": "aarav.a@example.com",
  "bio": "Backend engineer working with Spring Boot",
  "yearsOfExperience": 4.5,
  "githubUrl": "https://github.com/aarav-a",
  "linkedinUrl": "https://linkedin.com/in/aarav-a",
  "skills": ["Java", "PostgreSQL", "Spring Boot"],
  "activeProjectCount": 0,
  "createdAt": "2026-12-16T00:26:12.145",
  "updatedAt": "2026-12-16T00:26:12.145"
}
```

**`PATCH /api/v1/developers/1`**
```json
{
  "bio": "Backend architect focused on APIs",
  "yearsOfExperience": 5.5
}
```

---

## Project API (`/api/v1/projects`)

| Method | Endpoint | Description | Success Status | Error Statuses |
|---|---|---|---|---|
| `POST` | `/api/v1/projects` | Create a new project | `201 Created` | `400`, `404`, `409` |
| `GET` | `/api/v1/projects` | Retrieve all projects | `200 OK` | — |
| `GET` | `/api/v1/projects/{id}` | Retrieve a project by ID | `200 OK` | `404 Not Found` |
| `PUT` | `/api/v1/projects/{id}` | Full update of a project | `200 OK` | `400`, `404`, `409` |
| `PATCH` | `/api/v1/projects/{id}` | Partial update of a project | `200 OK` | `400`, `404`, `409` |
| `GET` | `/api/v1/projects/search?skill={skill}` | Search projects by skill in `techStack` (case-insensitive) | `200 OK` | — |
| `GET` | `/api/v1/projects/developers/{id}` | Retrieve projects owned by or involving a developer | `200 OK` | `404 Not Found` |

### Project DTOs

- **Create (`CreateProjectRequestDTO`) / Full Update (`UpdateProjectRequestDTO`)**:
  - `projectTitle` *(String, required; unique per owner)*
  - `description` *(String, required)*
  - `ownerId` *(Long, required; must reference an existing developer)*
  - `githubUrl` *(String, optional; unique when provided)*
  - `techStack` *(List\<String\>, optional)*
  - `memberIds` *(List\<Long\>, optional; each ID must reference an existing developer)*
- **Partial Update (`PatchProjectRequestDTO`)**:
  - All fields optional; omitted or `null` fields remain unchanged.
- **Response (`ProjectResponseDTO`)**:
  - `projectId`, `projectTitle`, `description`, `githubUrl`, `ownerId`, `ownerName`, `techStack` *(sorted `List<String>`)*, `memberIds` *(sorted `List<Long>`)*, `createdAt`.

### Example Project Request & Response

**`POST /api/v1/projects`**
```json
{
  "projectTitle": "DevConnect API",
  "description": "Developer collaboration platform backend",
  "ownerId": 1,
  "githubUrl": "https://github.com/devconnect/api-a",
  "techStack": ["Java", "Spring Boot"],
  "memberIds": [2]
}
```

**Response (`201 Created`)**
```json
{
  "projectId": 1,
  "projectTitle": "DevConnect API",
  "description": "Developer collaboration platform backend",
  "githubUrl": "https://github.com/devconnect/api-a",
  "ownerId": 1,
  "ownerName": "Aarav Sharma",
  "techStack": ["Java", "Spring Boot"],
  "memberIds": [2],
  "createdAt": "2026-12-16T00:26:15.203"
}
```

---

## Skill Search Behavior

- **Developers:** `GET /api/v1/developers/search?skill=java` executes a JPQL `SELECT DISTINCT d FROM Developer d JOIN d.skills s WHERE LOWER(s.name) = LOWER(:skillName)` query.
- **Projects:** `GET /api/v1/projects/search?skill=spring%20boot` executes a JPQL `SELECT DISTINCT p FROM Project p JOIN p.techStack s WHERE LOWER(s.name) = LOWER(:skillName)` query.
- Both return `200 OK` with `[]` when no matching records exist.

## Testing & Verification

Import `postman/DevConnect-GroupA.postman_collection.json` into Postman, or test with `curl`.

Verified end-to-end against local PostgreSQL (`devconnecta`):
- Spring Boot context test (`./mvnw test`) passed.
- Full Developer CRUD (`POST`, `GET`, `GET /{id}`, `PUT`, `PATCH`, `GET /search`) verified, including `404` on unknown IDs, `409` on duplicate email/phone, `200 []` on nonmatching skills, and untouched omitted fields on `PATCH`.
- Full Project CRUD (`POST`, `GET`, `GET /{id}`, `PUT`, `PATCH`, `GET /search`, `GET /developers/{id}`) verified, including `404` on unknown project/owner/member IDs, `409` on duplicate title-per-owner and duplicate GitHub URL, and `activeProjectCount` updates.
- Application stop/restart persistence verified directly against PostgreSQL.

## Scope Notes & Limitations

- Following Lab 01 (Lecture 6 DTO scope), authentication, pagination, DELETE endpoints, and a global `@RestControllerAdvice` handler are intentionally omitted; HTTP errors are returned directly via `ResourceNotFoundException` (`@ResponseStatus(NOT_FOUND)`) and `ResponseStatusException`.
- Auto-created skills default to category `"General"`.
