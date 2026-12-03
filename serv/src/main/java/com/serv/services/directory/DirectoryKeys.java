package com.serv.services.directory;

import com.serv.database.entities.DirectoryConfig;
import com.serv.database.repositories.DirectoryConfigRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;

/**
 * Keys of the phone directory. Each one comes from the environment when set (manual setup), otherwise from
 * the database: the server key is chosen by Venus when it pairs with the directory (see
 * DirectoryService.pair), the author key is generated once. Never logged, never sent to browsers.
 */
@Component
public class DirectoryKeys {

    /** Same minimum as the directory service. */
    static final int KEY_MIN_LENGTH = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final String environmentApiKey;
    private final String environmentAuthorKey;
    private final DirectoryConfigRepository configRepository;

    @Autowired
    public DirectoryKeys(@Value("${app.directory.api-key:}") String environmentApiKey,
                         @Value("${app.directory.author-key:}") String environmentAuthorKey,
                         DirectoryConfigRepository configRepository) {
        this.environmentApiKey = environmentApiKey == null ? "" : environmentApiKey.trim();
        this.environmentAuthorKey = environmentAuthorKey == null ? "" : environmentAuthorKey.trim();
        this.configRepository = configRepository;
    }

    /** A fixed server key, without database (tests of the HTTP client). */
    static DirectoryKeys fixed(String apiKey) {
        return new DirectoryKeys(apiKey, "", null);
    }

    /** True when DIRECTORY_API_KEY is set: no pairing, the key cannot be renewed from the dashboard. */
    public boolean apiKeyFromEnvironment() {
        return !environmentApiKey.isEmpty();
    }

    /** The key sent in X-Directory-Key ("" when there is none). */
    public String apiKey() {
        if (apiKeyFromEnvironment() || configRepository == null) return environmentApiKey;
        return stored().map(DirectoryConfig::getApiKey).orElse("");
    }

    public boolean hasApiKey() {
        return apiKey().length() >= KEY_MIN_LENGTH;
    }

    /** Key of the authors' pseudonyms ("" when there is none). Must never change once in use. */
    public String authorKey() {
        if (!environmentAuthorKey.isEmpty() || configRepository == null) return environmentAuthorKey;
        return stored().map(DirectoryConfig::getAuthorKey).orElse("");
    }

    public boolean hasAuthorKey() {
        return authorKey().length() >= KEY_MIN_LENGTH;
    }

    /** 32 random bytes, base64url (43 characters): the format the directory expects. */
    static String newKey() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private Optional<DirectoryConfig> stored() {
        return configRepository.findById(DirectoryConfig.SINGLE_ROW_ID);
    }
}
