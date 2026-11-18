package py.bancoprueba.banking.transfers.framework.adapters.output.mssql.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import py.bancoprueba.banking.transfers.framework.adapters.output.mssql.data.TransferData;

public interface TransferRepository extends JpaRepository<TransferData, UUID> {
}
