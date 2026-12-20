package pe.kiosko.order;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * ORDER-SERVICE (puerto 8083). @EnableScheduling es necesario para que OutboxRelay
 * (@Scheduled) publique los eventos pendientes cada 500 ms.
 */
@SpringBootApplication
@EnableScheduling
public class OrderServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(OrderServiceApplication.class, args);
    }
}
