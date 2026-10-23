# Production Deployment Guide — Mann Ki Aavaj

## 1. Activating the Production Profile (`prod`)

The application supports profile-based configuration. Activating the `prod` profile:
- Enforces strict validation of `SPRING_DATASOURCE_PASSWORD` and `JWT_SECRET` (fails fast at startup if missing, blank, or using insecure default keys).
- Disables automatic default admin seeding (`DefaultAdminInitializer`).
- Disables Swagger UI / OpenAPI docs by default (`app.swagger.enabled=false`).
- Sets production logging thresholds.

You can activate the `prod` profile through any of the following methods:

### Option A: Environment Variable (Recommended for Docker / Containers / Kubernetes / Systemd)
```bash
export SPRING_PROFILES_ACTIVE=prod
```

### Option B: Dockerfile
```dockerfile
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY target/Mann_Ki_Avaj_Backend-0.0.1-SNAPSHOT.jar app.jar
ENV SPRING_PROFILES_ACTIVE=prod
EXPOSE 8080 8085
ENTRYPOINT ["java", "-jar", "app.jar"]
```

### Option C: Systemd Service (`/etc/systemd/system/mann-ki-aawaj.service`)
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

### Option D: Java CLI Argument
```bash
java -Dspring.profiles.active=prod -jar Mann_Ki_Avaj_Backend-0.0.1-SNAPSHOT.jar
```

---

## 2. Seeded / Default Accounts Security Checklist

Before pointing production DNS or opening public traffic:
1. **Disable or change `admin@gmail.com` password**:
   - To disable the default admin:
     ```sql
     UPDATE admins SET active = 0 WHERE email = 'admin@gmail.com';
     UPDATE users SET active = 0 WHERE email = 'admin@gmail.com';
     ```
   - To update with your strong production password:
     Use BCrypt generator or standard reset endpoint.
2. Note that with `SPRING_PROFILES_ACTIVE=prod`, `DefaultAdminInitializer` is automatically bypassed (`@Profile("!prod")`).
