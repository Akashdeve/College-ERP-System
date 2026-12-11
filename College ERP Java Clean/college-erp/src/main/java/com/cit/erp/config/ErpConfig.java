package com.cit.erp.config;

import com.cit.erp.core.ErpCore;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ErpConfig {

    @Bean(destroyMethod = "close")
    public ErpCore erpCore(
            @Value("${erp.data-dir:./data}") String dataDir,
            @Value("${erp.google.client-id:}") String googleClientId,
            @Value("${erp.google.client-secret:}") String googleClientSecret,
            @Value("${erp.secret-key:}") String secretKey) {
        ErpCore core = new ErpCore(Path.of(dataDir).toAbsolutePath().normalize(), googleClientId, googleClientSecret, secretKey);
        core.portal.startAutoSync();
        return core;
    }
}
