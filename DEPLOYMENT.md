# Production Deployment & Environment Guide — Mann Ki Aavaj

## 1. Environment Comparison: Local (dev) vs Server (prod)

The application strictly separates baseline framework settings, local development defaults, and production server environment variables across three properties files:
- `application.properties`: Common baseline settings, connection pool tuning, serialization, timeouts, and fallback defaults (`spring.profiles.default=dev`).
- `application-dev.properties`: Local-only safe defaults (local MySQL, dev JWT secret, enabled Swagger UI, local frontend origins).
- `application-prod.properties`: Zero default secrets. Requires all credentials via environment variables (`${ENV_VAR}`).

| Configuration / Variable | Local (dev) Default | Server (prod) Requirement | Description |
| :--- | :--- | :--- | :--- |
| **`SPRING_PROFILES_ACTIVE`** | `dev` (automatic default) | **`prod`** (REQUIRED) | Activates server profile; enforces fail-safe checks |
| **`SPRING_DATASOURCE_URL`** | `jdbc:mysql://localhost:3306/mann_ki_aawaj...` | **REQUIRED** (`${SPRING_DATASOURCE_URL}`) | Production database JDBC connection string |
| **`SPRING_DATASOURCE_USERNAME`** | `root` | **REQUIRED** (`${SPRING_DATASOURCE_USERNAME}`) | Production database user |
| **`SPRING_DATASOURCE_PASSWORD`** | `Root` | **REQUIRED** (`${SPRING_DATASOURCE_PASSWORD}`) | Strong production password (startup fails if "Root" or blank) |
| **`JWT_SECRET`** | 64-character dev key | **REQUIRED** (`${JWT_SECRET}`) | 256-bit+ secure random secret (startup fails if default or blank) |
| **`APP_BACKEND_BASE_URL`** | `http://localhost:8080` | **REQUIRED** (`${APP_BACKEND_BASE_URL}`) | Public API domain (e.g. `https://api.awaazmanki.com`) |
| **`SPRING_MAIL_PASSWORD`** | *(empty - mock/fallback)* | **REQUIRED** (`${SPRING_MAIL_PASSWORD}`) | Production SMTP password for email delivery |
| **`OPENAI_API_KEY`** | *(empty - mock/fallback)* | **REQUIRED** (`${OPENAI_API_KEY}`) | Production OpenAI API key for moderation/translation |
| **`SOCKET_IO_ALLOWED_ORIGIN`** | `http://localhost:5173...` | **REQUIRED** (`${SOCKET_IO_ALLOWED_ORIGIN}`) | CORS allowed origins for WebSockets (e.g. `https://awaazmanki.com`) |
| **Swagger UI / OpenAPI** | **Enabled** (`permitAll`) | **Disabled** (`hasRole('ADMIN')` + docs off) | Blocks public inspection of API routes in production |
| **Schema DDL Auto** | `validate` | `validate` | Validates entity-to-table mapping without schema alteration |
| `PORT` | `8080` | Optional (`${PORT}`) | HTTP server listening port |
| `SOCKET_IO_PORT` | `8085` | Optional (`${SOCKET_IO_PORT}`) | Real-time Socket.IO listening port |

---

## 2. How to Run Locally

For local development, no environment variables or CLI flags are required. The application automatically defaults to the `dev` profile.

### Prerequisites
- Java 21 JDK
- Local MySQL 8.0 running on port 3306 with database `mann_ki_aawaj` created.

### Execution
```bash
# From the mann-ki-awaj-backend directory:
mvn spring-boot:run
```
Or run the packaged JAR:
```bash
mvn clean package -DskipTests
java -jar target/Mann_Ki_Avaj_Backend-0.0.1-SNAPSHOT.jar
```
**Expected Console Output:**
```
Application started with active Spring Profile(s): [dev]
Server         : http://localhost:8080
Swagger UI     : http://localhost:8080/swagger-ui/index.html
```

---

## 3. How to Run on Server

In production, all secrets must be injected via environment variables. The server profile (`prod`) is activated via `SPRING_PROFILES_ACTIVE=prod`.

### Prerequisites
1. Copy `.env.example` to `.env` on your deployment server:
   ```bash
   cp .env.example .env
   chmod 600 .env
   ```
2. Populate the required production credentials in `.env`.

### Option A: Systemd Service (Recommended for Linux VMs)
Create `/etc/systemd/system/mann-ki-aawaj.service`:
```ini
[Unit]
Description=Mann Ki Aavaj Backend Service
After=network.target mysql.service

[Service]
User=mka
WorkingDirectory=/var/www/mann-ki-aawaj-backend
Environment="SPRING_PROFILES_ACTIVE=prod"
EnvironmentFile=/var/www/mann-ki-aawaj-backend/.env
ExecStart=/usr/bin/java -jar Mann_Ki_Avaj_Backend-0.0.1-SNAPSHOT.jar
Restart=always
RestartSec=10

[Install]
WantedBy=multi-user.target
```
Enable and start the service:
```bash
sudo systemctl daemon-reload
sudo systemctl enable mann-ki-aawaj
sudo systemctl start mann-ki-aawaj
```

### Option B: Docker Container
```dockerfile
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY target/Mann_Ki_Avaj_Backend-0.0.1-SNAPSHOT.jar app.jar
ENV SPRING_PROFILES_ACTIVE=prod
EXPOSE 8080 8085
ENTRYPOINT ["java", "-jar", "app.jar"]
```
Run with environment file:
```bash
docker run -d --name mka-backend --env-file .env -p 8080:8080 -p 8085:8085 mka-backend:latest
```

### Option C: Direct Java CLI
```bash
export $(cat .env | xargs)
java -Dspring.profiles.active=prod -jar target/Mann_Ki_Avaj_Backend-0.0.1-SNAPSHOT.jar
```

---

## 4. Fail-Fast Safety Validations (`ProductionSecurityValidator`)

When `SPRING_PROFILES_ACTIVE=prod`:
1. If any required placeholder (`SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `JWT_SECRET`, etc.) is missing, Spring Boot refuses to start during configuration initialization.
2. If `SPRING_DATASOURCE_PASSWORD` equals `Root` or is empty, startup is halted with:
   `FATAL SECURITY VIOLATION: Production profile ('prod') requires a secure, non-default SPRING_DATASOURCE_PASSWORD.`
3. If `JWT_SECRET` equals the default dev key or is empty, startup is halted with:
   `FATAL SECURITY VIOLATION: Production profile ('prod') requires a strong, unique JWT_SECRET environment variable.`
4. Default admin account auto-seeding (`DefaultAdminInitializer`) is permanently disabled (`@Profile("!prod")`).
