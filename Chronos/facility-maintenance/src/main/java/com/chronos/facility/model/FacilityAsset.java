package com.chronos.facility.model;

import com.chronos.model.pojo.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDate;
import org.hibernate.annotations.SQLRestriction;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "fm_asset")
@SQLRestriction("deleted_at IS NULL")
public class FacilityAsset extends BaseEntity {
	@Column(name = "asset_code", nullable = false, unique = true, length = 64)
	private String assetCode;
	@Column(name = "asset_name", nullable = false, length = 200)
	private String assetName;
	@Column(nullable = false, length = 64)
	private String category;
	@Column(name = "serial_number", length = 128)
	private String serialNumber;
	@Column(name = "organization_id", length = 64)
	private String organizationId;
	@Column(nullable = false, length = 600)
	private String location;
	@org.hibernate.annotations.Formula("(select v.path from edu_asset_venue_option v where v.id = venue_id)")
	private String venuePath;
	@org.hibernate.annotations.Formula("(select v.code from edu_asset_venue_option v where v.id = venue_id)")
	private String venueCode;
	@Column(name = "qr_token", nullable = false, unique = true, length = 64)
	private String qrToken;
	@Column(nullable = false, length = 24)
	private String status = "IN_SERVICE";
	@Column(name = "asset_source", nullable = false, length = 64)
	private String source = "UNKNOWN";
	@Embedded
	private FacilityAssetDetails details;
	@Column(name = "purchase_date")
	private LocalDate purchaseDate;
	@Column(name = "warranty_expiry")
	private LocalDate warrantyExpiry;
	@Column(name = "next_maintenance_date")
	private LocalDate nextMaintenanceDate;
	@Column(name = "last_stocktake_result", length = 20, insertable = false, updatable = false)
	private String lastStocktakeResult;
	@Column(name = "last_stocktake_at", insertable = false, updatable = false)
	private java.time.Instant lastStocktakeAt;
	@Version
	@Column(name = "row_version", nullable = false)
	private Long rowVersion = 0L;
}
