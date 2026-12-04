package co.ranikstore.persistence;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Arrays;
import java.util.regex.Pattern;

@SpringBootApplication(scanBasePackages = "co.ranikstore")
@EntityScan(basePackages = "co.ranikstore")
@EnableJpaRepositories(basePackages = "co.ranikstore")
public class PersistenceSpikeApplication {

    private static final Logger logger = LoggerFactory.getLogger(PersistenceSpikeApplication.class);
    private static final Pattern TOKEN_PATTERN = Pattern.compile("[A-Za-z0-9_-]{43}");
    private static final String MAINTENANCE_BACKUP_ARGUMENT = "--ranik.maintenance-backup";

    public static void main(String[] args) {
        if (Arrays.asList(args).contains(MAINTENANCE_BACKUP_ARGUMENT)) {
            runMaintenanceBackup(args);
            return;
        }
        var controlOutput = System.out;
        try {
            BufferedReader controlInput = new BufferedReader(
                    new InputStreamReader(System.in, StandardCharsets.UTF_8));
            String handshake = controlInput.readLine();
            String token = parseSessionToken(handshake);
            // Spring and embedded servers may write startup diagnostics to stdout.
            // Keep the child-process stdout exclusively for the Electron protocol.
            System.setOut(System.err);

            ConfigurableApplicationContext context = new SpringApplicationBuilder(PersistenceSpikeApplication.class)
                    .properties(Map.of("ranik.desktop.session-token", token))
                    .run(args);

            int port = ((ServletWebServerApplicationContext) context).getWebServer().getPort();
            controlOutput.println("READY " + port);
            controlOutput.flush();

            Thread controlThread = new Thread(() -> awaitShutdown(controlInput, context), "ranik-desktop-control");
            controlThread.setDaemon(true);
            controlThread.start();
        } catch (Exception exception) {
            System.err.println("No fue posible iniciar el backend de escritorio: " + exception.getMessage());
            System.exit(1);
        }
    }

    private static void runMaintenanceBackup(String[] args) {
        System.setOut(System.err);
        String[] springArguments = Arrays.stream(args)
                .filter(argument -> !MAINTENANCE_BACKUP_ARGUMENT.equals(argument))
                .toArray(String[]::new);
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(PersistenceSpikeApplication.class)
                .web(WebApplicationType.NONE)
                .properties(Map.of("spring.main.banner-mode", "off"))
                .run(springArguments)) {
            var result = context.getBean(co.ranikstore.backup.service.BackupService.class)
                    .runAutomaticIfDue();
            if (!"SUCCESS".equals(result.status())) {
                throw new IllegalStateException("La copia automática no terminó correctamente.");
            }
            logger.info("La copia automática local terminó correctamente.");
            if (result.errorSummary() != null) logger.warn("La copia automática terminó con una advertencia: {}", result.errorSummary());
        } catch (Exception exception) {
            logger.error("Falló la copia automática de Ranik Store.", exception);
            System.exit(1);
        }
    }

    private static String parseSessionToken(String handshake) throws IOException {
        if (handshake == null || !handshake.startsWith("SESSION ")) {
            throw new IOException("Falta el handshake de sesión de Electron.");
        }

        String token = handshake.substring("SESSION ".length()).trim();
        if (!TOKEN_PATTERN.matcher(token).matches()) {
            throw new IOException("El token de sesión tiene un formato inválido.");
        }
        return token;
    }

    private static void awaitShutdown(BufferedReader controlInput, ConfigurableApplicationContext context) {
        try {
            String command;
            while ((command = controlInput.readLine()) != null) {
                if ("SHUTDOWN".equals(command)) {
                    break;
                }
            }
        } catch (IOException exception) {
            System.err.println("Se perdió el canal local de control; cerrando Spring Boot.");
        } finally {
            context.close();
        }
    }
}
