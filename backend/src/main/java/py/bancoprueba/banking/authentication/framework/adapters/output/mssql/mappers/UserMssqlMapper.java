package py.bancoprueba.banking.authentication.framework.adapters.output.mssql.mappers;

import java.time.ZoneOffset;

import py.bancoprueba.banking.authentication.domain.entity.User;
import py.bancoprueba.banking.authentication.domain.vo.Role;
import py.bancoprueba.banking.authentication.framework.adapters.output.mssql.data.UserData;

/** Maps the persistence model ({@link UserData}) to the domain {@link User}. */
public final class UserMssqlMapper {

	private UserMssqlMapper() {
	}

	public static User toDomain(UserData data) {
		return new User(data.getId(), data.getUsername(), data.getPasswordHash(), Role.valueOf(data.getRole()),
				data.getCustomerId(), data.isActive(), data.getFailedLogins(),
				data.getLockedUntil() == null ? null : data.getLockedUntil().toInstant(ZoneOffset.UTC));
	}

}
