package py.bancoprueba.banking.transfers.framework.adapters.output.mssql;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.transfers.application.ports.output.ExchangeRateOutputPort;
import py.bancoprueba.banking.transfers.domain.vo.ExchangeRate;

/**
 * The rate in force, against a real SQL Server. The committed seed holds one rate from 2026-01-01T03:00Z, so these
 * tests load their rates (rolled back at the end) in 2098-2099, far from it, and ask for instants in those years.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class ExchangeRateMssqlAdapterTest {

	@Autowired
	private ExchangeRateOutputPort rates;

	@Autowired
	private JdbcTemplate jdbc;

	private UUID insertRate(String buy, String sell, String validFromUtc) {
		UUID id = UUID.randomUUID();
		jdbc.update(
				"INSERT INTO transfers.tbq_exchange_rates (id, base_currency, quote_currency, buy_rate, sell_rate, valid_from, created_at) VALUES (?, 'USD', 'PYG', ?, ?, ?, SYSUTCDATETIME())",
				id.toString(), new BigDecimal(buy), new BigDecimal(sell), Timestamp.valueOf(validFromUtc));
		return id;
	}

	@Test
	void aRateFromYesterdayWinsOverOneFromTomorrow() {
		UUID yesterday = insertRate("7300", "7400", "2098-06-14 03:00:00");
		insertRate("7500", "7600", "2098-06-16 03:00:00");

		ExchangeRate current = rates.currentAt(Instant.parse("2098-06-15T12:00:00Z")).orElseThrow();

		assertThat(current.id()).isEqualTo(yesterday);
		assertThat(current.buy()).isEqualByComparingTo("7300");
		assertThat(current.sell()).isEqualByComparingTo("7400");
		assertThat(current.validFrom()).isEqualTo(Instant.parse("2098-06-14T03:00:00Z"));
	}

	@Test
	void theMostRecentStartedRateWins() {
		insertRate("7300", "7400", "2098-06-10 03:00:00");
		UUID newer = insertRate("7310", "7410", "2098-06-12 03:00:00");

		assertThat(rates.currentAt(Instant.parse("2098-06-15T12:00:00Z")).orElseThrow().id()).isEqualTo(newer);
	}

	@Test
	void aRateLoadedThreeDaysAgoStillRules() {
		UUID old = insertRate("7300", "7400", "2098-06-12 03:00:00");

		assertThat(rates.currentAt(Instant.parse("2098-06-15T12:00:00Z")).orElseThrow().id()).isEqualTo(old);
	}

	@Test
	void theBoundaryIsInclusiveAndIsInUtc() {
		UUID before = insertRate("7300", "7400", "2099-11-20 03:00:00");
		UUID next = insertRate("7350", "7450", "2099-11-21 03:00:00");

		assertThat(rates.currentAt(Instant.parse("2099-11-21T02:30:00Z")).orElseThrow().id()).isEqualTo(before);
		assertThat(rates.currentAt(Instant.parse("2099-11-21T03:00:00Z")).orElseThrow().id()).isEqualTo(next);
		assertThat(rates.currentAt(Instant.parse("2099-11-21T03:00:00.001Z")).orElseThrow().id()).isEqualTo(next);
	}

	@Test
	void withNoRateStartedYetTheAnswerIsEmpty() {
		insertRate("7300", "7400", "2098-06-14 03:00:00");

		// Before the seed rate (2026-01-01T03:00Z) there is nothing at all.
		assertThat(rates.currentAt(Instant.parse("2026-01-01T02:59:59Z"))).isEmpty();
	}

	@Test
	void theSeedRateRulesFromItsInstant() {
		assertThat(rates.currentAt(Instant.parse("2026-01-01T03:00:00Z")).orElseThrow().id())
			.isEqualTo(UUID.fromString("dddddddd-0000-0000-0000-000000000001"));
	}

}
