package com.streamsphere.backend.video.api;

import com.streamsphere.backend.video.application.MultipartUploadService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/videos")
public class VideoMultipartUploadController {

    private final MultipartUploadService multipartUploadService;

    public VideoMultipartUploadController(MultipartUploadService multipartUploadService) {
        this.multipartUploadService = multipartUploadService;
    }

    @PostMapping("/multipart-uploads")
    public ResponseEntity<InitiateMultipartUploadResponse> initiateMultipartUpload(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody InitiateUploadRequest request
    ) {
        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());
        InitiateMultipartUploadResponse response =
                multipartUploadService.initiateMultipartUpload(authenticatedUserId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/{videoId}/multipart-upload/part-urls")
    public ResponseEntity<MultipartPartUrlsResponse> generatePartUrls(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID videoId,
            @Valid @RequestBody GenerateMultipartPartUrlsRequest request
    ) {
        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());
        return ResponseEntity.ok(multipartUploadService.generatePartUrls(authenticatedUserId, videoId, request));
    }

    @GetMapping("/{videoId}/multipart-upload/parts")
    public ResponseEntity<MultipartPartsResponse> listUploadedParts(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID videoId
    ) {
        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());
        return ResponseEntity.ok(multipartUploadService.listUploadedParts(authenticatedUserId, videoId));
    }

    @PostMapping("/{videoId}/multipart-upload/complete")
    public ResponseEntity<MultipartUploadCompleteResponse> completeMultipartUpload(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID videoId,
            @Valid @RequestBody(required = false) CompleteMultipartUploadRequest request
    ) {
        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());
        return ResponseEntity.ok(multipartUploadService.completeMultipartUpload(authenticatedUserId, videoId, request));
    }

    @PostMapping("/{videoId}/multipart-upload/abort")
    public ResponseEntity<MultipartUploadAbortResponse> abortMultipartUpload(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID videoId
    ) {
        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());
        return ResponseEntity.ok(multipartUploadService.abortMultipartUpload(authenticatedUserId, videoId));
    }
}
