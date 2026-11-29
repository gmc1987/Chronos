package com.chronos.facility.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Asset registry fields carried through the approved acquisition snapshot. */
@Embeddable
@Getter
@Setter
@NoArgsConstructor
public class FacilityAssetDetails {
	@Column(name = "department_id", length = 64)
	private String departmentId;

	@Column(name = "custodian_position_id", length = 64)
	private String custodianPositionId;

	@Column(name = "custodian_employee_id", length = 64)
	private String custodianEmployeeId;

	@Column(name = "image_file_id", length = 64)
	private String imageFileId;

	@Size(max = 64)
	@Column(name = "venue_id", length = 64)
	private String venueId;

	@Size(max = 300)
	@Column(name = "location_remark", length = 300)
	private String locationRemark;

	@Size(max = 64)
	@Column(name = "legacy_source_id", length = 64)
	private String legacySourceId;

	@Size(max = 200)
	@Column(name = "department_name", length = 200)
	private String departmentName;

	@Size(max = 128)
	@Column(name = "custodian_name", length = 128)
	private String custodianName;

	@Size(max = 128)
	@Column(name = "custodian_position", length = 128)
	private String custodianPosition;

	@Size(max = 128)
	@Column(length = 128)
	private String brand;

	@Size(max = 128)
	@Column(name = "model_name", length = 128)
	private String modelName;

	@Size(max = 300)
	@Column(length = 300)
	private String specification;

	@PositiveOrZero
	@Digits(integer = 14, fraction = 2)
	@Column(name = "asset_value", precision = 16, scale = 2)
	private BigDecimal assetValue;

	@PositiveOrZero
	@Column(name = "warranty_years")
	private Integer warrantyYears;

	@PositiveOrZero
	@Column(name = "retirement_years")
	private Integer retirementYears;

	@Size(max = 1000)
	@Column(name = "legacy_image_reference", length = 1000)
	private String legacyImageReference;

	@Size(max = 1000)
	@Column(length = 1000)
	private String remark;

	@Column(name = "legacy_updated_at")
	private LocalDateTime legacyUpdatedAt;
}
