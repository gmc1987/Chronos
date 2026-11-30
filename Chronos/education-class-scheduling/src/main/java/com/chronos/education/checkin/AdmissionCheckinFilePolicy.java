package com.chronos.education.checkin;

import com.chronos.file.service.ManagedFileAccessPolicy;
import org.springframework.stereotype.Component;

@Component
class AdmissionCheckinFilePolicy implements ManagedFileAccessPolicy {
	@Override public boolean restricted(String type) { return AdmissionCheckinService.FILE_TYPE.equals(type); }
	@Override public boolean canRead(String username, String type, String id) { return false; }
}
