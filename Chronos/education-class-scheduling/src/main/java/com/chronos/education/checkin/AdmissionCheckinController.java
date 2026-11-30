package com.chronos.education.checkin;

import com.chronos.commons.model.ResultData;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequiredArgsConstructor
public class AdmissionCheckinController {
	private static final String PATH = "/admin/education/admissions/checkin";
	private static final String VIEW = "hasAnyAuthority('education:admission:view','education:admission:review','education:admission:enroll','education:admission:manage')";
	private static final String REVIEW = "hasAnyAuthority('education:admission:review','education:admission:manage')";
	private static final String ENROLL = "hasAnyAuthority('education:admission:enroll','education:admission:manage')";
	private final AdmissionCheckinService service;
	public record Batch(@NotBlank @Size(max=64) String schoolId, @NotBlank @Size(max=64) String batch) {}
	public record Note(@NotBlank @Size(max=1000) String note) {}
	public record Token(@NotBlank @Size(max=80) String token) {}
	public record Completion(@Size(max=64) String classId) {}

	@GetMapping(PATH)
	@PreAuthorize(VIEW)
	public ResultData<?> page(@RequestParam String schoolId, @RequestParam(defaultValue="") String status,
			@RequestParam(defaultValue="") String keyword, @RequestParam(defaultValue="0") int page,
			@RequestParam(defaultValue="10") int size, Authentication actor) {
		return ok(service.page(schoolId,status,keyword,page,size,actor));
	}

	@PostMapping(PATH + "/batch")
	@PreAuthorize(ENROLL)
	public ResultData<?> batch(@Valid @RequestBody Batch command, Authentication actor) {
		return ok(service.createBatch(command.schoolId(),command.batch(),actor));
	}

	@PostMapping(PATH + "/{id}/start")
	@PreAuthorize(ENROLL)
	public ResultData<?> start(@PathVariable String id, Authentication actor) {
		return ok(service.create(id,actor));
	}

	@PostMapping(PATH + "/{id}/request-documents")
	@PreAuthorize(REVIEW)
	public ResultData<?> request(@PathVariable String id, @Valid @RequestBody Note note, Authentication actor) {
		return ok(service.requestDocuments(id,note.note(),actor));
	}

	@GetMapping(PATH + "/{id}/documents")
	@PreAuthorize(REVIEW)
	public ResultData<?> documents(@PathVariable String id, Authentication actor) {
		return ok(service.documents(id,actor));
	}

	@GetMapping(PATH + "/{id}/documents/{fileId}")
	@PreAuthorize(REVIEW)
	public ResponseEntity<byte[]> document(@PathVariable String id, @PathVariable String fileId, Authentication actor) {
		var value = service.document(id,fileId,actor);
		return ResponseEntity.ok().contentType(MediaType.parseMediaType(value.contentType()))
				.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
						.filename(value.filename(),StandardCharsets.UTF_8).build().toString())
				.body(value.content());
	}

	@PostMapping(PATH + "/{id}/approve")
	@PreAuthorize(REVIEW)
	public ResultData<?> approve(@PathVariable String id, Authentication actor) {
		service.approve(id,actor);
		return ok(true);
	}

	@PostMapping(PATH + "/{id}/complete")
	@PreAuthorize(ENROLL)
	public ResultData<?> complete(@PathVariable String id, @Valid @RequestBody Completion command, Authentication actor) {
		return ok(service.complete(id,command.classId(),actor));
	}

	@PostMapping(PATH + "/retry")
	@PreAuthorize(ENROLL)
	public ResultData<?> retry(@Valid @RequestBody Batch command, Authentication actor) {
		return ok(service.retry(command.schoolId(),command.batch(),actor));
	}

	@PostMapping("/public/education/admission-checkin/instructions")
	public ResponseEntity<ResultData<String>> instructions(@Valid @RequestBody Token command) {
		return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL,"no-store").body(ok(service.instructions(command.token())));
	}

	@PostMapping(value="/public/education/admission-checkin/document", consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
	public ResultData<?> submit(@RequestParam String token, @RequestPart MultipartFile file) {
		service.submitDocument(token,file);
		return ok(true);
	}

	private static <T> ResultData<T> ok(T value) {
		return ResultData.<T>builder().code("200").msg("ok").data(value).build();
	}
}
