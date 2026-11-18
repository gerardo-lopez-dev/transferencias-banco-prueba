package py.bancoprueba.banking.authentication.framework.adapters.input.rest;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import py.bancoprueba.banking.authentication.application.usecases.LogInUseCase;
import py.bancoprueba.banking.authentication.framework.adapters.input.rest.request.LoginRequest;
import py.bancoprueba.banking.authentication.framework.adapters.input.rest.response.LoginResponse;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

	private final LogInUseCase logIn;

	AuthController(LogInUseCase logIn) {
		this.logIn = logIn;
	}

	@PostMapping("/login")
	LoginResponse login(@Valid @RequestBody LoginRequest request) {
		LogInUseCase.Result result = logIn.execute(request.username(), request.password());
		return new LoginResponse(result.token().value(), "Bearer", result.token().expiresIn(), result.username(),
				result.role());
	}

}
