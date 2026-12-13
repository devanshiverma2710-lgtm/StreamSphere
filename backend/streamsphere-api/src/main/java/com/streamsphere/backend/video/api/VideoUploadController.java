package com.streamsphere.backend.video.api;

import com.streamsphere.backend.video.application.VideoUploadService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/videos")
public class VideoUploadController {

    private final VideoUploadService videoUploadService;

    public VideoUploadController(VideoUploadService videoUploadService) {
        this.videoUploadService = videoUploadService;
    }

    @PostMapping("/uploads")
    public ResponseEntity<InitiateUploadResponse> initiateUpload(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody InitiateUploadRequest request
    ) {
        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());
        InitiateUploadResponse response = videoUploadService.initiateUpload(authenticatedUserId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/{videoId}/upload-url")
    public ResponseEntity<RenewUploadUrlResponse> renewUploadUrl(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID videoId
    ) {
        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());
        return ResponseEntity.ok(videoUploadService.renewUploadUrl(authenticatedUserId, videoId));
    }

    @PostMapping("/{videoId}/upload-complete")
    public ResponseEntity<UploadCompleteResponse> completeUpload(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID videoId
    ) {
        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());
        return ResponseEntity.ok(videoUploadService.completeUpload(authenticatedUserId, videoId));
    }

    @PostMapping("/{videoId}/upload-abort")
    public ResponseEntity<UploadAbortResponse> abortUpload(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID videoId
    ) {
        UUID authenticatedUserId = UUID.fromString(jwt.getSubject());
        return ResponseEntity.ok(videoUploadService.abortUpload(authenticatedUserId, videoId));
    }
}
