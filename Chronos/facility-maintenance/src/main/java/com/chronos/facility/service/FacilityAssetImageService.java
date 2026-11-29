package com.chronos.facility.service;

import com.chronos.file.dao.ManagedFileRepository;
import com.chronos.file.service.ManagedFileAccessPolicy;
import com.chronos.file.service.ManagedFileService;
import com.chronos.file.service.ManagedFileService.FileContent;
import com.chronos.file.storage.ManagedFileStorage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Base64;
import java.util.Locale;
import java.util.Set;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class FacilityAssetImageService {
	static final String CARD_IMAGE = "FACILITY_ASSET_IMAGE";
	static final String REQUEST_IMAGE = "FACILITY_ASSET_REQUEST_IMAGE";
	static final String MAINTENANCE_IMAGE = "FACILITY_ASSET_MAINTENANCE_IMAGE";
	static final int MAX_SIZE = 5 * 1024 * 1024;
	private static final Set<String> IMAGE_TYPES = Set.of("image/png", "image/jpeg");
	private final ManagedFileService files;
	private final ManagedFileRepository references;
	private final ManagedFileStorage storage;

	public FacilityAssetImageService(ManagedFileService files, ManagedFileRepository references, ManagedFileStorage storage) {
		this.files = files;
		this.references = references;
		this.storage = storage;
	}

	public record EmbeddedImage(String filename, String contentType, String data) { }

	String store(MultipartFile file, String type, String owner, Authentication actor) {
		if (file == null || file.isEmpty() || file.getSize() > MAX_SIZE) {
			throw new IllegalArgumentException("请选择不超过 5 MB 的 PNG 或 JPEG 图片");
		}
		String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
		if (!(name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg"))) {
			throw new IllegalArgumentException("资产图片仅支持 PNG 或 JPEG");
		}
		return files.uploadRestricted(file, type, owner, actor).id();
	}

	String importImage(EmbeddedImage image, String requestId, Authentication actor) {
		return store(new BytesImage(image.filename(), image.contentType(), decode(image)), REQUEST_IMAGE, requestId, actor);
	}

	static byte[] decode(EmbeddedImage image) {
		if (image == null || image.data() == null || image.data().length() > 4L * ((MAX_SIZE + 2) / 3)
				|| !IMAGE_TYPES.contains(image.contentType() == null ? "" : image.contentType())) {
			throw new IllegalArgumentException("导入图片必须为不超过 5 MB 的 PNG 或 JPEG");
		}
		return Base64.getDecoder().decode(image.data());
	}

	public FileContent readCard(String assetId, String fileId) {
		var file = active(fileId);
		boolean card = CARD_IMAGE.equals(file.getBusinessType()) && assetId.equals(file.getBusinessId());
		if (!card && !REQUEST_IMAGE.equals(file.getBusinessType())) throw new IllegalArgumentException("资产图片不存在");
		return content(file.getOriginalName(), file.getContentType(), file.getStorageKey());
	}

	public FileContent readMaintenance(String orderId, String fileId) {
		var file = active(fileId);
		if (!MAINTENANCE_IMAGE.equals(file.getBusinessType()) || !orderId.equals(file.getBusinessId())) {
			throw new IllegalArgumentException("维保照片不存在");
		}
		return content(file.getOriginalName(), file.getContentType(), file.getStorageKey());
	}

	public FileContent readRequest(String requestId, String fileId) {
		var file = active(fileId);
		if (!REQUEST_IMAGE.equals(file.getBusinessType()) || !requestId.equals(file.getBusinessId())) {
			throw new IllegalArgumentException("申请图片不存在");
		}
		return content(file.getOriginalName(), file.getContentType(), file.getStorageKey());
	}

	private com.chronos.file.model.ManagedFile active(String id) {
		if (id == null || id.isBlank()) throw new IllegalArgumentException("资产图片不存在");
		return references.findById(id).filter(file -> "ACTIVE".equals(file.getStatus()) && "BOUND".equals(file.getBindState())
				&& IMAGE_TYPES.contains(file.getContentType())).orElseThrow(() -> new IllegalArgumentException("资产图片不存在"));
	}

	private FileContent content(String name, String type, String key) {
		return new FileContent(name, type, storage.read(key));
	}

	private record BytesImage(String originalFilename, String contentType, byte[] bytes) implements MultipartFile {
		@Override public String getName() { return "file"; }
		@Override public String getOriginalFilename() { return originalFilename; }
		@Override public String getContentType() { return contentType; }
		@Override public boolean isEmpty() { return bytes.length == 0; }
		@Override public long getSize() { return bytes.length; }
		@Override public byte[] getBytes() { return bytes; }
		@Override public ByteArrayInputStream getInputStream() { return new ByteArrayInputStream(bytes); }
		@Override public void transferTo(java.io.File destination) throws IOException { Files.write(destination.toPath(), bytes); }
	}
}

@Component
class FacilityAssetImageFilePolicy implements ManagedFileAccessPolicy {
	@Override
	public boolean restricted(String businessType) {
		return FacilityAssetImageService.CARD_IMAGE.equals(businessType)
				|| FacilityAssetImageService.REQUEST_IMAGE.equals(businessType)
				|| FacilityAssetImageService.MAINTENANCE_IMAGE.equals(businessType);
	}

	@Override
	public boolean canRead(String username, String businessType, String businessId) {
		return false;
	}
}
