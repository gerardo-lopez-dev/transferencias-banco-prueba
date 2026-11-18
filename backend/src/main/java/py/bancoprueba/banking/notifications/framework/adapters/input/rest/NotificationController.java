package py.bancoprueba.banking.notifications.framework.adapters.input.rest;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import py.bancoprueba.banking.notifications.application.usecases.ListCustomerNotificationsUseCase;
import py.bancoprueba.banking.notifications.framework.adapters.input.rest.response.NotificationResponse;
import py.bancoprueba.banking.shared.framework.security.CurrentCustomer;

@RestController
@RequestMapping("/api/v1/notifications")
class NotificationController {

	private static final String DEFAULT_SIZE = "20";

	private final ListCustomerNotificationsUseCase listNotifications;

	NotificationController(ListCustomerNotificationsUseCase listNotifications) {
		this.listNotifications = listNotifications;
	}

	/** The customer comes from the token; {@code size} is between 1 and 50 (400 otherwise). */
	@GetMapping
	List<NotificationResponse> list(@AuthenticationPrincipal Jwt jwt,
			@RequestParam(defaultValue = DEFAULT_SIZE) @Min(1) @Max(50) int size) {
		return listNotifications.list(CurrentCustomer.id(jwt), size).stream().map(NotificationResponse::from).toList();
	}

}
