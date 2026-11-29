package com.chronos.facility.dao;

import com.chronos.facility.model.FacilityAsset;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface FacilityAssetRepository extends JpaRepository<FacilityAsset, String>, JpaSpecificationExecutor<FacilityAsset> {
	List<FacilityAsset> findAllByOrderByAssetCode();
	List<FacilityAsset> findByOrganizationIdInOrderByAssetCode(java.util.Collection<String> organizationIds);
	Optional<FacilityAsset> findByAssetCode(String assetCode);
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select asset from FacilityAsset asset where asset.id = :id")
	Optional<FacilityAsset> findActiveForUpdate(String id);
	@Query(value = "SELECT EXISTS (SELECT 1 FROM fm_asset WHERE asset_code = :code AND (CAST(:id AS varchar) IS NULL OR id <> :id))", nativeQuery = true)
	boolean assetCodeReserved(String code, String id);
	@Query(value = "SELECT EXISTS (SELECT 1 FROM fm_asset WHERE organization_id = :organization AND legacy_source_id = :sourceId)", nativeQuery = true)
	boolean legacyIdReserved(String organization, String sourceId);
	Optional<FacilityAsset> findByQrToken(String qrToken);
}
