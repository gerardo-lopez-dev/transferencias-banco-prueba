package py.bancoprueba.banking.authentication.framework.adapters.output;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import py.bancoprueba.banking.authentication.domain.entity.User;
import py.bancoprueba.banking.authentication.framework.adapters.output.mssql.data.UserData;
import py.bancoprueba.banking.authentication.framework.adapters.output.mssql.mappers.UserMssqlMapper;

class UserMssqlMapperTest {

	@Test
	void mapsTheThrottleColumns() throws Exception {
		UserData data = newData();
		ReflectionTestUtils.setField(data, "id", UUID.randomUUID());
		ReflectionTestUtils.setField(data, "username", "cliente1");
		ReflectionTestUtils.setField(data, "passwordHash", "hash");
		ReflectionTestUtils.setField(data, "role", "OPERADOR");
		ReflectionTestUtils.setField(data, "active", true);
		ReflectionTestUtils.setField(data, "failedLogins", 7);
		ReflectionTestUtils.setField(data, "lockedUntil", LocalDateTime.of(2026, 11, 19, 12, 0, 30));

		User user = UserMssqlMapper.toDomain(data);

		assertThat(user.failedLogins()).isEqualTo(7);
		assertThat(user.lockedUntil()).isEqualTo(Instant.parse("2026-11-19T12:00:30Z"));
	}

	@Test
	void noWaitMapsToNull() throws Exception {
		UserData data = newData();
		ReflectionTestUtils.setField(data, "role", "OPERADOR");

		User user = UserMssqlMapper.toDomain(data);

		assertThat(user.failedLogins()).isZero();
		assertThat(user.lockedUntil()).isNull();
	}

	private static UserData newData() throws Exception {
		var constructor = UserData.class.getDeclaredConstructor();
		constructor.setAccessible(true);
		return constructor.newInstance();
	}

}
