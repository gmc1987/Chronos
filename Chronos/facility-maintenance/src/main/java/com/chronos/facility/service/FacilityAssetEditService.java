package com.chronos.facility.service;

import com.chronos.facility.dao.FacilityAssetRepository;
import com.chronos.facility.model.FacilityAsset;
import com.chronos.facility.model.FacilityAssetDetails;
import com.chronos.facility.service.FacilityAssetGovernanceService.AssetCommand;
import com.chronos.security.DirectoryDataScopeGuard;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class FacilityAssetEditService {
	private final FacilityAssetRepository assets;
	private final FacilityAssetGovernanceService governance;
	private final DirectoryDataScopeGuard scope;
	private final FacilityAssetOwnershipService ownership;
	private final FacilityAssetImageService images;
	private final FacilityAssetOperationGuard operations;

	public FacilityAssetEditService(FacilityAssetRepository assets, FacilityAssetGovernanceService governance,
			DirectoryDataScopeGuard scope, FacilityAssetOwnershipService ownership, FacilityAssetImageService images,
			FacilityAssetOperationGuard operations) {
		this.assets = assets;
		this.governance = governance;
		this.scope = scope;
		this.ownership = ownership;
		this.images = images;
		this.operations = operations;
	}

	@Transactional
	public FacilityAsset edit(String id, AssetCommand command, MultipartFile image, Authentication actor) {
		var current = assets.findActiveForUpdate(id).orElseThrow(() -> new IllegalArgumentException("资产不存在"));
		scope.requireOrganization(actor, current.getOrganizationId());
		operations.requireAvailable(id, false);
		var previous = current.getDetails();
		var details = command.details();
		if (details != null) {
			if (command.rowVersion() == null && details.getDepartmentId() == null && details.getCustodianPositionId() == null
					&& details.getCustodianEmployeeId() == null && previous != null) {
				// Older callers did not send directory IDs.
				details.setDepartmentId(previous.getDepartmentId());
				details.setCustodianPositionId(previous.getCustodianPositionId());
				details.setCustodianEmployeeId(previous.getCustodianEmployeeId());
			}
			ownership.apply(current.getOrganizationId(), previous, details);
			details.setImageFileId(previous == null ? null : previous.getImageFileId());
			details.setLegacyImageReference(previous == null ? null : previous.getLegacyImageReference());
		}
		var saved = governance.saveAsset(id, command);
		if (image != null) {
			String fileId = images.store(image, FacilityAssetImageService.CARD_IMAGE, id, actor);
			if (saved.getDetails() == null) saved.setDetails(new FacilityAssetDetails());
			saved.getDetails().setImageFileId(fileId);
		}
		return saved;
	}

	@Transactional(readOnly = true)
	public com.chronos.file.service.ManagedFileService.FileContent image(String id, Authentication actor) {
		var asset = assets.findById(id).orElseThrow(() -> new IllegalArgumentException("资产不存在"));
		scope.requireOrganization(actor, asset.getOrganizationId());
		return images.readCard(id, asset.getDetails() == null ? null : asset.getDetails().getImageFileId());
	}
}
