package com.mka;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import com.mka.config.MusicStorageProperties;
import com.mka.config.MusicUploadProperties;

@SpringBootApplication
@EnableConfigurationProperties({MusicStorageProperties.class, MusicUploadProperties.class})
@EnableJpaAuditing
@org.springframework.scheduling.annotation.EnableScheduling
@org.springframework.scheduling.annotation.EnableAsync
public class MannKiAavajApplication {

    @jakarta.annotation.PostConstruct
    public void init() {
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"));
    }

    public static void main(String[] args) {
        SpringApplication app = new SpringApplication(MannKiAavajApplication.class);
        app.addInitializers(new com.mka.config.ProductionSecurityValidator());
        org.springframework.context.ConfigurableApplicationContext context = app.run(args);
        String port = context.getEnvironment().getProperty("server.port", "8080");

        String[] activeProfiles = context.getEnvironment().getActiveProfiles();
        String profilesStr = activeProfiles.length > 0
                ? String.join(", ", activeProfiles)
                : (context.getEnvironment().getDefaultProfiles().length > 0
                        ? String.join(", ", context.getEnvironment().getDefaultProfiles())
                        : "dev");
        org.slf4j.LoggerFactory.getLogger(MannKiAavajApplication.class)
                .info("Application started with active Spring Profile(s): [{}]", profilesStr);

        System.out.printf("""
              ====================================================
                MANN KI AAVAJ BACKEND STARTED SUCCESSFULLY
              ====================================================

             Application    : Mann Ki Aavaj (Voice of the Heart)
             Active Profile : %s
             Server         : http://localhost:%s
             Swagger UI     : http://localhost:%s/swagger-ui/index.html
             OpenAPI Doc    : http://localhost:%s/v3/api-docs

              ====================================================
             %n""", profilesStr, port, port, port);
    }
}
