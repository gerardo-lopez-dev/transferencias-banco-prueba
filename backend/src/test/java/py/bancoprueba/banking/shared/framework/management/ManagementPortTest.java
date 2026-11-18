package py.bancoprueba.banking.shared.framework.management;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.support.CommittedAccounts;
import py.bancoprueba.banking.support.CommittedAccounts.Account;
import py.bancoprueba.banking.transfers.application.usecases.TransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.TransferMoneyUseCase;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;

/**
 * RA4 (D2): Actuator is served on its own port. There, anonymous callers read health and the Prometheus text (with
 * the business metrics); on the API port there is no Actuator at all, not even health. {@code @AutoConfigureMetrics}
 * because {@code @SpringBootTest} turns metrics export off by default.
 */
@Import(TestcontainersConfiguration.class)
@AutoConfigureMetrics
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "management.server.port=0")
class ManagementPortTest {

	private final HttpClient http = HttpClient.newHttpClient();

	@LocalServerPort
	private int apiPort;

	@LocalManagementPort
	private int managementPort;

	@Autowired
	private TransferMoneyUseCase transferMoney;

	@Autowired
	private JdbcTemplate jdbc;

	private HttpResponse<String> get(int port, String path) throws IOException, InterruptedException {
		return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build(),
				HttpResponse.BodyHandlers.ofString());
	}

	@Test
	void managementPortIsNotTheApiPort() {
		assertThat(managementPort).isNotEqualTo(apiPort);
	}

	@Test
	void prometheusIsServedOnTheManagementPortWithoutATokenAndHasTheTransferMetrics() throws Exception {
		CommittedAccounts db = new CommittedAccounts(jdbc);
		UUID customer = db.customer();
		Account source = db.account(customer, "PYG", "1000000");
		Account destination = db.account(db.customer(), "PYG", "0");
		transferMoney.transfer(new TransferCommand(customer, new IdempotencyKey(UUID.randomUUID()),
				source.id(), destination.number(), "1000", "Alquiler"));

		HttpResponse<String> response = get(managementPort, "/actuator/prometheus");

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body()).contains("banking_transfers_total{", "status=\"COMPLETADA\"")
			.contains("banking_transfers_duration_seconds{", "quantile=\"0.95\"");
	}

	@Test
	void healthIsServedOnTheManagementPortWithoutDetails() throws Exception {
		HttpResponse<String> response = get(managementPort, "/actuator/health");

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body()).contains("\"status\":\"UP\"").doesNotContain("components");
	}

	@Test
	void theApiPortHasNoActuatorEndpoints() throws Exception {
		for (String path : new String[] { "/actuator/prometheus", "/actuator/health", "/actuator/info" }) {
			int status = get(apiPort, path).statusCode();
			// 401 (no token for a path outside the public ones) or 404: never the endpoint's content.
			assertThat(status).as(path).isIn(401, 404);
		}
	}

}
