package py.bancoprueba.banking.authentication.adapters.web;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import py.bancoprueba.banking.authentication.application.LogIn;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

	private final LogIn logIn;

	AuthController(LogIn logIn) {
		this.logIn = logIn;
	}

	@PostMapping("/login")
	LoginResponse login(@Valid @RequestBody LoginRequest request) {
		LogIn.Result result = logIn.execute(request.username(), request.password());
		return new LoginResponse(result.token().value(), "Bearer", result.token().expiresIn(), result.username(),
				result.role());
	}

}
