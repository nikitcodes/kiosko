package pe.kiosko.catalog;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;

/**
 * CATALOG-SERVICE (puerto 8082).
 * @EnableCaching activa las anotaciones @Cacheable / @CacheEvict (ver ProductService).
 */
@SpringBootApplication
@EnableCaching
public class CatalogServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(CatalogServiceApplication.class, args);
    }
}
