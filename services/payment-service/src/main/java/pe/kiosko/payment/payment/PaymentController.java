package pe.kiosko.payment.payment;

import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pe.kiosko.payment.payment.PaymentService.PaymentView;

/** GET /api/payments (últimos 50) y GET /api/payments/order/{orderId}. Solo ADMIN. */
@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService payments;

    public PaymentController(PaymentService payments) {
        this.payments = payments;
    }

    @GetMapping
    public List<PaymentView> latest() {
        return payments.latest();
    }

    @GetMapping("/order/{orderId}")
    public PaymentView byOrder(@PathVariable UUID orderId) {
        return payments.byOrder(orderId);
    }
}
