package com.chronos.facility.controller;

import com.chronos.commons.model.ResultData;
import com.chronos.facility.service.FacilityAssetLifecycleService;
import com.chronos.facility.service.FacilityAssetLifecycleService.MobileIntake;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class FacilityAssetMobileIntakeController {
	private final FacilityAssetLifecycleService service;

	public FacilityAssetMobileIntakeController(FacilityAssetLifecycleService service) {
		this.service = service;
	}

	@PostMapping(value = "/portal/facility/asset-intake", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@PreAuthorize("@iamAuthorization.has(authentication,'facility:asset:manage')")
	public ResultData<String> submit(@ModelAttribute MobileIntake form, @RequestParam MultipartFile file, Authentication actor) {
		return ResultData.<String>builder().code("200").msg("已提交入库审核").data(service.submitMobile(form, file, actor)).build();
	}
}
