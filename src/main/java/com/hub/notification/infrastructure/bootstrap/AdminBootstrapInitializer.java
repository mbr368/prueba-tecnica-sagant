package com.hub.notification.infrastructure.bootstrap;

import com.hub.notification.domain.ApiKey;
import com.hub.notification.domain.ApiKeyRepository;
import com.hub.notification.domain.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.time.LocalDateTime;

@Component
public class AdminBootstrapInitializer implements ApplicationListener<ApplicationReadyEvent> {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrapInitializer.class);

    private static final String CHARACTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
    private static final int KEY_LENGTH = 32;
    private static final String PREFIX = "nhub_";

    private final ApiKeyRepository apiKeyRepository;
    private final PasswordEncoder passwordEncoder;

    public AdminBootstrapInitializer(ApiKeyRepository apiKeyRepository, PasswordEncoder passwordEncoder) {
        this.apiKeyRepository = apiKeyRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        LocalDateTime now = LocalDateTime.now();
        boolean hasAdmin = apiKeyRepository.hasActiveAdminKey(now);

        if (!hasAdmin) {
            String rawKey = generateSecureKey();
            String encryptedKey = passwordEncoder.encode(rawKey);

            // Guardamos la llave de Bootstrap con validez de 1 día (24 horas)
            ApiKey bootstrapKey = new ApiKey(
                null,
                encryptedKey,
                Role.ADMIN,
                now,
                now.plusDays(1)
            );
            apiKeyRepository.save(bootstrapKey);

            printBootstrapBanner(rawKey);
        } else {
            log.info("Inicializacion de seguridad: se detecto una clave ADMIN activa existente. No se requiere bootstrap.");
        }
    }

    private String generateSecureKey() {
        SecureRandom random = new SecureRandom();
        StringBuilder sb = new StringBuilder(PREFIX);
        for (int i = 0; i < KEY_LENGTH; i++) {
            int index = random.nextInt(CHARACTERS.length());
            sb.append(CHARACTERS.charAt(index));
        }
        return sb.toString();
    }

    private void printBootstrapBanner(String rawKey) {
        log.warn("=========================================================================");
        log.warn("        B O O T S T R A P    S E C U R I T Y    I N I T I A L I Z E R     ");
        log.warn("=========================================================================");
        log.warn(" No se encontro ninguna API Key de administrador activa en el sistema.  ");
        log.warn(" Generando llave de administracion inicial (validez de 24 horas):        ");
        log.warn("                                                                         ");
        log.warn("    API KEY:  {} ", rawKey);
        log.warn("                                                                         ");
        log.warn(" Por favor, guarde esta llave en un lugar seguro. Solo se mostrara esta ");
        log.warn(" unica vez durante el arranque del servidor.                             ");
        log.warn("=========================================================================");
    }
}
