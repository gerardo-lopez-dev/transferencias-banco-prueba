package py.bancoprueba.banking.transfers.framework.adapters.output.mssql.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import py.bancoprueba.banking.transfers.framework.adapters.output.mssql.data.IdempotencyKeyData;
import py.bancoprueba.banking.transfers.framework.adapters.output.mssql.data.IdempotencyKeyId;

public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKeyData, IdempotencyKeyId> {
}
